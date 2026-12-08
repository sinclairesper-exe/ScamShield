package com.example.scamshield

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Reads the text of incoming notifications (WhatsApp, SMS, Telegram, Instagram, email…)
 * and checks it with the on-phone AI model.
 *
 * The user must allow it once in: Settings → Notification access → ScamShield.
 * Everything stays on the phone; no message is saved or uploaded.
 */
class NotificationScanService : NotificationListenerService() {

    override fun onCreate() {
        super.onCreate()
        ScamDetector.init(this)
        Verifier.init(this)
        Alerts.ensureChannels(this)
    }

    override fun onListenerConnected() {
        GuardBus.messageStatus = "✅ Message scanning is ON"
        GuardBus.publish()
    }

    override fun onListenerDisconnected() {
        GuardBus.messageStatus = "Message scanning is OFF"
        GuardBus.publish()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return              // ignore our own alerts
        val n = sbn.notification
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return   // music, downloads…
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return   // "5 new messages"

        val extras = n.extras
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        MessageScanner.scan(this, sbn.packageName, sender, text)
    }
}

/**
 * The message check itself – used by the notification reader and by the demo buttons.
 * The last five lines of a chat are still scored together. They can raise this message only when
 * this line has a strong red flag of its own.
 */
object MessageScanner {

    /** Last 5 messages per chat, so the AI sees the conversation, not just one line. */
    private val history = HashMap<String, ArrayDeque<String>>()
    /** Highest alert already shown per chat, so we don't keep buzzing for the same chat. */
    private val alertedLevel = HashMap<String, Pair<String, Long>>()
    /** After this long a chat may alert again (so one old false alarm can't silence a real scam later). */
    private const val ALERT_MEMORY_MS = 12 * 3_600_000L
    /** SEBI / RERA numbers, company names and senders already checked online. */
    private val lookedUp = HashSet<String>()

    private const val MAX_CHATS = 200
    private const val MAX_LOOKED_UP = 500

    const val EXTRA_REPORT_NUMBER = "report_number"
    const val EXTRA_CHECK_TEXT = "check_text"

    private val knownApps = mapOf(
        "com.whatsapp" to "WhatsApp",
        "com.whatsapp.w4b" to "WhatsApp Business",
        "org.telegram.messenger" to "Telegram",
        "com.google.android.apps.messaging" to "Messages",
        "com.android.mms" to "Messages",
        "com.instagram.android" to "Instagram",
        "com.facebook.orca" to "Messenger",
        "com.google.android.gm" to "Gmail",
        "com.truecaller" to "Truecaller",
    )

    /** Forgets the demo chats so a demo button can be pressed again. */
    @Synchronized
    fun resetDemo() {
        history.keys.removeAll { it.startsWith("demo.") }
        alertedLevel.keys.removeAll { it.startsWith("demo.") }
    }

    @Synchronized
    fun scan(c: Context, pkg: String, sender: String, text: String, appLabel: String? = null) {
        // A blank notification is not a new score. A short one still is: "OTP bata do" is only 11
        // characters, and dropping it left the previous message's percentage on the meter.
        if (!RiskMeter.acceptsForScoring(text)) return
        val app = appLabel ?: knownApps[pkg] ?: pkg
        val chatKey = "$pkg|$sender"
        // The listener runs for days: forget old chats so memory doesn't grow without limit.
        if (history.size > MAX_CHATS && chatKey !in history) { history.clear(); alertedLevel.clear() }
        if (lookedUp.size > MAX_LOOKED_UP) lookedUp.clear()

        val chat = history.getOrPut(chatKey) { ArrayDeque() }
        if (chat.lastOrNull() == text) return                    // same message re-posted
        chat.addLast(text)
        while (chat.size > 5) chat.removeFirst()
        val chatText = chat.joinToString(" ")

        // 1. This line, and the same line with the recent chat. Earlier lines raise the score
        //    only when this line has a strong red flag. A harmless follow-up keeps its own score.
        val single = ScamDetector.analyze(text)
        val together = ScamDetector.analyze(chatText)
        var r = ScamDetector.withChatContext(single, together)
        // 2. Stranger check: not in contacts, first contact, money topic, group / link lure
        val who = UnknownSender.inspect(c, sender)
        val first = who.unknown && UnknownSender.firstContact(c, pkg, sender)
        r = UnknownSender.adjust(who, first, r, chatText)
        // 3. Number check: number type, numbers the user marked, reviewed scam list
        r = NumberCheck.adjust(c, r, who.number, chatText)
        // 3b. Scam radar: +10 only for a message that already has real scam signals and matches the trend.
        //     The radar only ever counts the result from BEFORE this boost (no feedback loop).
        val beforeBoost = r
        r = TrendAlerts.boost(c, r, chatText)
        // 4. Normal OTP / bank alert / order SMS from a business sender → not a scam
        //    (unless the community list or the user flagged the sender: score 85+ stays).
        if (TransactionalSms.isService(pkg, sender, text) && r.score < 85) {
            r = r.copy(score = minOf(r.score, 15), level = "LOW",
                reasons = listOf("✅ Normal service SMS (OTP / bank alert / order update) from a business sender"))
        }
        // One cut-off for the number the meter will show, so the colour and the word match the percentage.
        r = r.copy(level = ScamDetector.levelFor(r.score, r.usedAi))
        lookupOnline(c, app, sender, chatText, who.number)

        GuardBus.lastMessage = "$app • $sender:\n$text"
        GuardBus.messageResult = r
        GuardBus.messageOfficial = emptyList()
        GuardBus.publish()

        if (r.level == "LOW") return
        val now = System.currentTimeMillis()
        val already = alertedLevel[chatKey]?.takeIf { now - it.second < ALERT_MEMORY_MS }?.first
        if (already == "HIGH" || already == r.level) return
        alertedLevel[chatKey] = r.level to now
        // Feeds the Scam radar: only a genuine HIGH that has strong red flags (not just OTP / pin / urgent words),
        // using the score before the radar boost, once per chat per scam type per day.
        if (!pkg.startsWith("demo.")) TrendRepo.recordMatch(c, chatText, beforeBoost, chatKey)

        val flags = r.reasons.joinToString("\n") { "• " + it.substringBefore("  (") }
        val loud = r.level == "HIGH"
        val source = "$app message"
        GuardBus.lastReport = Report.buildText(source, sender, r, chatText)
        GuardBus.publish()
        val familyNote = FamilyAlert.maybeSend(c, chatKey, source, r)
        val checks = Verifier.check(chatText)
        val promo = UnknownSender.isPromo(chatText)
        Alerts.show(
            context = c,
            id = chatKey.hashCode(),
            title = when {
                loud -> "⚠️ Likely SCAM message – $app (${r.score}%)"
                who.unknown -> "⚠️ Unknown sender – be careful – $app (${r.score}%)"
                else -> "⚠️ Suspicious message – $app (${r.score}%)"
            },
            shortText = "From $sender. Don't pay or share OTP. / पैसे या OTP न दें।",
            longText = "From $sender on $app:\n\"${text.take(160)}\"\n\n" +
                "Don't pay, invest or share OTP before verifying. " +
                "पहले जाँच करें, पैसे, निवेश या OTP न दें। " +
                (if (promo) "For plots / flats check the RERA number, for investments the SEBI number. " else "") +
                "Report on 1930 or cybercrime.gov.in." +
                (if (flags.isNotEmpty()) "\n\nRed flags:\n$flags" else "") +
                (if (checks.isNotEmpty()) "\n\n" + checks.joinToString("\n") else "") +
                (familyNote?.let { "\n\n$it" } ?: ""),
            loud = loud,
            familyText = if (loud && familyNote == null) FamilyAlert.message(source, r) else null,
            actions = actionsFor(c, chatKey.hashCode(), who.number, chatText, promo, r.signals > 0 || r.score >= 85),
        )
    }

    /** Max 3 buttons on a notification: Report to everyone, Check SEBI / RERA, Call 1930. */
    private fun actionsFor(c: Context, id: Int, number: String, text: String, promo: Boolean,
                           realSignals: Boolean): List<Notification.Action> {
        val out = ArrayList<Notification.Action>()
        fun act(icon: Int, label: String, pi: PendingIntent) =
            Notification.Action.Builder(Icon.createWithResource(c, icon), label, pi).build()
        // "Report to everyone" is only offered when the warning rests on real scam signals (not a vague AI feeling)
        if (number.isNotBlank() && realSignals) {
            val i = Intent(c, MainActivity::class.java).putExtra(EXTRA_REPORT_NUMBER, number)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            out += act(android.R.drawable.ic_menu_share, "Report to everyone",
                PendingIntent.getActivity(c, id * 10 + 5, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        if (promo) {
            val i = Intent(c, MainActivity::class.java).putExtra(EXTRA_CHECK_TEXT, text.take(300))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            out += act(android.R.drawable.ic_menu_search, "Check SEBI / RERA",
                PendingIntent.getActivity(c, id * 10 + 6, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        out += act(android.R.drawable.ic_menu_call, "Call 1930", Report.pending(c, Report.dialIntent(), id * 10 + 1))
        return out.take(3)
    }

    /** Live check of the sender in the community list and of SEBI / RERA numbers or companies (background). */
    private fun lookupOnline(c: Context, app: String, sender: String, text: String, senderNumber: String) {
        val ex = Verifier.extract(text)
        val fresh = Verifier.Extracted(
            ex.sebiNos.filter { lookedUp.add(it) }, ex.reraNos.filter { lookedUp.add(it) },
            ex.otherRera.filter { lookedUp.add(it) }, ex.companies.filter { lookedUp.add(it.uppercase()) })
        val checkSender = senderNumber.isNotBlank() && lookedUp.add("num:" + NumberCheck.normalize(senderNumber))
        if (fresh.isEmpty && !checkSender) return
        val ctx = c.applicationContext
        Thread {
            val senderLines = if (!checkSender) emptyList() else
                CommunityList.lookup(ctx, "number", senderNumber)?.takeIf { it.flagged }
                    ?.let { CommunityList.describe(it, "this sender") } ?: emptyList()
            val lines = senderLines + OfficialLookup.lookup(fresh, senderNumber, ctx)
            if (lines.isEmpty()) return@Thread
            GuardBus.messageOfficial = lines
            GuardBus.publish()
            val bad = lines.any { it.startsWith("❌") || it.startsWith("⛔") || it.startsWith("⚠️ The number") || it.startsWith("❓") ||
                it.contains("🚫") || it.contains("👥 Reported") }
            Alerts.show(
                context = ctx, id = ("official|$sender").hashCode(),
                title = if (bad) "❌ $app message: official check doesn't match" else "🔎 $app message: official check",
                shortText = lines.first().take(120),
                longText = "From $sender on $app\n\n" + lines.joinToString("\n") +
                    "\n\nSource: sebi.gov.in / maharera.maharashtra.gov.in / ScamShield community list (live)",
                loud = bad,
            )
        }.start()
    }
}
