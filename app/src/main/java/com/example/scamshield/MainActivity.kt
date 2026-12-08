package com.example.scamshield

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.Toast
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var riskText: TextView
    private lateinit var riskFill: View
    private lateinit var riskGap: View
    private lateinit var reasonsText: TextView
    private lateinit var transcriptText: TextView
    private lateinit var msgStatusText: TextView
    private lateinit var msgRiskText: TextView
    private lateinit var msgRiskFill: View
    private lateinit var msgRiskGap: View
    private lateinit var msgText: TextView
    private lateinit var verifyText: TextView
    private lateinit var reportNowBtn: Button
    private lateinit var reportPreview: TextView
    private lateinit var familyStatus: TextView
    /** Details of what is currently shown, used by "Copy report details" when no alert happened yet. */
    private var currentReport = ""
    private var currentReportTime = 0L
    /** Caller number and live official-register results for what is shown on screen. */
    private var shownCaller = ""
    private var shownOfficial: List<String> = emptyList()
    /** Numbers / names already looked up for the demo or typed text shown on screen. */
    private val screenLookedUp = HashSet<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        EdgeToEdge.pad(findViewById(R.id.rootScroll))   // Android 15+ draws edge-to-edge
        ScamDetector.init(this)

        statusText = findViewById(R.id.statusText)
        riskText = findViewById(R.id.riskText)
        riskFill = findViewById(R.id.riskFill)
        riskGap = findViewById(R.id.riskGap)
        reasonsText = findViewById(R.id.reasonsText)
        transcriptText = findViewById(R.id.transcriptText)
        msgStatusText = findViewById(R.id.msgStatusText)
        msgRiskText = findViewById(R.id.msgRiskText)
        msgRiskFill = findViewById(R.id.msgRiskFill)
        msgRiskGap = findViewById(R.id.msgRiskGap)
        msgText = findViewById(R.id.msgText)
        verifyText = findViewById(R.id.verifyText)
        reportNowBtn = findViewById(R.id.reportNowBtn)
        reportPreview = findViewById(R.id.reportPreview)
        familyStatus = findViewById(R.id.familyStatus)

        Verifier.init(this)
        setupFamilyAlert()
        setupVerifyBox()
        setupReporting()
        setupNumberCheck()
        setupCommunity()
        setupMessageDemo()

        askPermissions()

        // Scam radar: local scam trends from the news
        TrendScorer.init(this)
        TrendJobService.schedule(this)
        findViewById<Button>(R.id.radarBtn).setOnClickListener { startActivity(Intent(this, ScamRadarActivity::class.java)) }
        Thread { try { TrendAlerts.check(this) } catch (e: Exception) { } ; runOnUiThread { refreshRadarSummary() } }.start()

        findViewById<Button>(R.id.msgAccessBtn).setOnClickListener {
            // Opens the system screen where the user allows ScamShield to read notifications
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        findViewById<Button>(R.id.analyzeBtn).setOnClickListener {
            val text = findViewById<EditText>(R.id.manualInput).text.toString()
            shownCaller = ""
            shownOfficial = emptyList()
            screenLookedUp.clear()
            val raw = ScamDetector.analyze(text)
            val boosted = TrendAlerts.boost(this, raw, text)
            show(text, boosted.copy(level = ScamDetector.levelFor(boosted.score, boosted.usedAi)))
            lookupForScreen(text, "")
        }
    }

    /** One line under the Scam radar button: the most serious scam in the user's city right now. */
    private fun refreshRadarSummary() {
        val view = findViewById<TextView>(R.id.radarSummary)
        findViewById<TextView>(R.id.tipOfDay).text = "💡 " + TrendTips.tipOfDay(TrendRepo.lang(this), java.time.LocalDate.now().toEpochDay().toInt())
        Thread {
            val top = try { TrendRepo.trends(this, Scope.CITY).firstOrNull() } catch (e: Exception) { null }
            val city = UserLocation.city(this)
            val line: CharSequence = if (top == null) "✅ No scams reported in $city right now."
                else {
                    // the level word is a coloured badge (same colours as the radar list); the word itself is still there
                    val lv = top.score.level
                    val sb = android.text.SpannableStringBuilder(" ${lv.label} ")
                    sb.setSpan(android.text.style.BackgroundColorSpan(lv.color), 0, sb.length, 0)
                    sb.setSpan(android.text.style.ForegroundColorSpan(lv.textColor), 0, sb.length, 0)
                    sb.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, sb.length, 0)
                    if (top.isNew) {
                        val n = sb.length
                        sb.append(" NEW ")
                        sb.setSpan(android.text.style.BackgroundColorSpan(ScamRadar.NEW_BLUE), n + 0, sb.length, 0)
                        sb.setSpan(android.text.style.ForegroundColorSpan(android.graphics.Color.WHITE), n, sb.length, 0)
                        sb.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), n, sb.length, 0)
                    }
                    sb.append(" in $city: ${ScamRadar.cardFor(top.kind, TrendRepo.lang(this), top).name}" +
                        (if (top.sample) " (offline sample)" else "") + " – tap the radar for how to stay safe.")
                    sb
                }
            runOnUiThread { if (!isFinishing) view.text = line }
        }.start()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAlertIntent(intent)
    }

    /** Buttons on a message alert: "Report to everyone" and "Check SEBI / RERA". */
    private fun handleAlertIntent(intent: Intent?) {
        val number = intent?.getStringExtra(MessageScanner.EXTRA_REPORT_NUMBER)
        val check = intent?.getStringExtra(MessageScanner.EXTRA_CHECK_TEXT)
        intent?.removeExtra(MessageScanner.EXTRA_REPORT_NUMBER)
        intent?.removeExtra(MessageScanner.EXTRA_CHECK_TEXT)
        if (intent?.getBooleanExtra(EXTRA_FOCUS_CHECK, false) == true) {
            // "Check a message" on a Scam radar safety card → the paste-and-check box
            intent.removeExtra(EXTRA_FOCUS_CHECK)
            val box = findViewById<EditText>(R.id.manualInput)
            scrollTo(box)
            box.requestFocus()
            Toast.makeText(this, "Paste the message here and tap Check this text.", Toast.LENGTH_LONG).show()
            return
        }
        if (!number.isNullOrBlank()) {
            findViewById<EditText>(R.id.numberInput).setText(number)
            val out = findViewById<TextView>(R.id.numberResult)
            scrollTo(out)
            share("number", number, notScam = false, out)
        } else if (!check.isNullOrBlank()) {
            findViewById<EditText>(R.id.verifyInput).setText(check.take(120))
            scrollTo(findViewById(R.id.verifyResult))
            runVerify(check)
        }
    }

    private fun scrollTo(v: View) = v.post {
        v.requestRectangleOnScreen(android.graphics.Rect(0, 0, v.width, v.height), false)
    }

    private var runVerify: (String) -> Unit = {}

    // ---------------- Message demo + contacts check ----------------
    private fun setupMessageDemo() {
        val demos = mapOf(
            R.id.msgDemoPlotBtn to ("+91 90000 00007" to "Namaste sir, NA plots near the new Navi Mumbai airport at only Rs 4 lakh. " +
                "Price will double in 1 year. Only 3 plots left, pay Rs 25,000 token amount today on UPI to book."),
            R.id.msgDemoGroupBtn to ("+44 7700 900123" to "Hello! I am the assistant of a stock market expert. Join our VIP " +
                "WhatsApp group for free daily stock tips, 30% profit every week guaranteed: chat.whatsapp.com/AbCdEf123"),
            R.id.msgDemoFriendBtn to ("Aarav" to "Hey, are we still meeting at 6 for the project? Bring the laptop charger please."),
        )
        demos.forEach { (id, pair) ->
            findViewById<Button>(id).setOnClickListener {
                MessageScanner.resetDemo()
                MessageScanner.scan(this, "demo.whatsapp", pair.first, pair.second, appLabel = "WhatsApp (demo)")
                renderMessages()
                scrollTo(msgRiskText)
            }
        }
        val contactsBtn = findViewById<Button>(R.id.contactsBtn)
        fun refresh() {
            contactsBtn.text = if (UnknownSender.hasContactsPermission(this))
                "✅ Contacts check is ON (unknown senders are confirmed in your contacts)"
            else "Allow contacts check (optional – confirms a sender is not saved)"
        }
        refresh()
        contactsBtn.setOnClickListener {
            if (!UnknownSender.hasContactsPermission(this))
                requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQ_CONTACTS)
            refresh()
        }
    }

    override fun onResume() {
        super.onResume()
        GuardBus.listener = { runOnUiThread { renderFromBus() } }
        renderFromBus()
        refreshCallerCheck()
        refreshRadarSummary()
        handleAlertIntent(intent)
    }

    override fun onPause() {
        GuardBus.listener = null
        super.onPause()
    }

    private fun renderFromBus() {
        renderMessages()
    }

    private fun messageAccessGranted(): Boolean =
        Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains(packageName) == true

    private fun renderMessages() {
        msgStatusText.text =
            if (messageAccessGranted()) "✅ Message scanning is ON"
            else "Message scanning is OFF – tap the button and allow ScamShield"
        if (GuardBus.lastMessage.isEmpty()) {
            bindMeter(msgRiskText, msgRiskFill, msgRiskGap, null, RiskMeter.Source.MESSAGE)
            msgText.text = "No messages scanned yet."
            return
        }
        val r = GuardBus.messageResult
        bindMeter(msgRiskText, msgRiskFill, msgRiskGap, r, RiskMeter.Source.MESSAGE)
        val checks = (if (r.level != "LOW") Verifier.check(GuardBus.lastMessage) else emptyList()) +
            GuardBus.messageOfficial
        msgText.text = GuardBus.lastMessage + "\n\n" + explain(r) +
            if (checks.isEmpty()) "" else "\n\n" + checks.joinToString("\n")
    }

    /**
     * Red flags explain a warning. On a LOW result we say it looks normal: a genuine message can
     * mention "OTP" or "police" (delivery OTP, passport verification) and the AI judges the context.
     */
    private fun explain(r: ScamResult): String = when {
        r.reasons.isEmpty() && r.level == "LOW" -> "✅ No scam signs found."
        r.level == "LOW" ->
            "✅ Looks normal. Noticed: " + r.reasons.joinToString(", ") { it.substringBefore("  (") } +
                " – but the AI judged the overall conversation as normal."
        r.reasons.isEmpty() -> "⚠️ The AI finds this suspicious (no specific red-flag phrase matched)."
        else -> "Why – red flags heard:\n" + r.reasons.joinToString("\n") { "• $it" }
    }

    private var lastShown = ScamResult(0, "LOW", emptyList())
    /** The text [lastShown] belongs to. A late official-register reply must not paint an older message. */
    private var lastShownText = ""

    private fun bindMeter(text: TextView, fill: View, gap: View, result: ScamResult?, source: RiskMeter.Source) {
        val view = RiskMeter.present(result, TrendRepo.lang(this), source)
        text.text = view.line
        text.setBackgroundColor(view.color)
        text.setTextColor(view.textColor)
        val shown = view.fill.coerceIn(0, 100)
        val f = fill.layoutParams as LinearLayout.LayoutParams
        val g = gap.layoutParams as LinearLayout.LayoutParams
        f.weight = shown.toFloat()
        g.weight = (100 - shown).toFloat()
        fill.layoutParams = f
        gap.layoutParams = g
        fill.setBackgroundColor(view.color)
    }

    private fun show(transcript: String, r: ScamResult) {
        lastShown = r
        lastShownText = transcript
        val checked = transcript.isNotBlank()
        bindMeter(riskText, riskFill, riskGap, if (checked) r else null, RiskMeter.Source.TYPED)
        reasonsText.text = if (checked) explain(r) else "No warning signs yet."
        // SEBI / RERA checks and the report button appear only for MEDIUM / HIGH risk.
        // Use the same cut-off as the meter, so a stale level word cannot open the report button.
        val risky = checked && ScamDetector.levelFor(r.score, r.usedAi) != "LOW"
        val callerLine = if (shownCaller.isBlank()) emptyList() else
            listOf("📞 Caller: ${NumberCheck.classify(shownCaller).number} – ${NumberCheck.classify(shownCaller).label}")
        val checks = callerLine + (if (risky) Verifier.check(transcript) else emptyList()) +
            (if (shownOfficial.isEmpty()) emptyList() else listOf("Official registers (live):") + shownOfficial)
        verifyText.text = checks.joinToString("\n")
        verifyText.visibility = if (checks.isEmpty()) View.GONE else View.VISIBLE
        reportNowBtn.visibility = if (risky) View.VISIBLE else View.GONE
        if (risky) {
            currentReport = Report.buildText("Typed text", shownCaller, r, transcript)
            currentReportTime = System.currentTimeMillis()
        }
        transcriptText.text = transcript
    }

    // ---------------- Family alert ----------------
    private fun setupFamilyAlert() {
        val nameBox = findViewById<EditText>(R.id.familyName)
        val phoneBox = findViewById<EditText>(R.id.familyPhone)
        val autoSwitch = findViewById<Switch>(R.id.familySwitch)
        nameBox.setText(FamilyAlert.name(this))
        phoneBox.setText(FamilyAlert.phone(this))
        autoSwitch.isChecked = FamilyAlert.autoSms(this)
        refreshFamilyStatus()

        autoSwitch.setOnCheckedChangeListener { _, on ->
            if (on && !FamilyAlert.canSendSms(this)) requestPermissions(arrayOf(Manifest.permission.SEND_SMS), 2)
        }
        findViewById<Button>(R.id.familySaveBtn).setOnClickListener {
            FamilyAlert.save(this, nameBox.text.toString(), phoneBox.text.toString(), autoSwitch.isChecked)
            refreshFamilyStatus()
            Toast.makeText(this, "Family contact saved", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.familyTestBtn).setOnClickListener {
            FamilyAlert.save(this, nameBox.text.toString(), phoneBox.text.toString(), autoSwitch.isChecked)
            if (!FamilyAlert.hasContact(this)) {
                familyStatus.text = "Enter a 10-digit mobile number first."
                return@setOnClickListener
            }
            val text = "ScamShield test: this is how a scam alert from me will look. No action needed. / यह एक टेस्ट मैसेज है।"
            if (FamilyAlert.canSendSms(this)) {
                familyStatus.text = if (FamilyAlert.send(this, text)) "✅ Test SMS sent to ${FamilyAlert.phone(this)}"
                                    else "❌ Could not send the SMS (check SIM / balance)."
            } else {
                startActivity(FamilyAlert.composeIntent(this, text))   // no SMS permission: open SMS app
            }
        }
    }

    private fun refreshFamilyStatus() {
        familyStatus.text = when {
            !FamilyAlert.hasContact(this) -> "No family contact saved yet."
            FamilyAlert.autoSms(this) && FamilyAlert.canSendSms(this) ->
                "✅ ON – ${FamilyAlert.name(this).ifBlank { "family" }} (${FamilyAlert.phone(this)}) gets an SMS on HIGH risk."
            FamilyAlert.autoSms(this) -> "⚠️ Allow the SMS permission so ScamShield can send the alert."
            else -> "Saved. Automatic SMS is off – alerts will show a \"Tell family\" button instead."
        }
    }

    // ---------------- SEBI / RERA check ----------------
    private fun setupVerifyBox() {
        val input = findViewById<EditText>(R.id.verifyInput)
        val result = findViewById<TextView>(R.id.verifyResult)
        fun run(text: String) {
            if (text.isBlank()) {
                result.text = "Type a SEBI number, RERA number or company name."
                return
            }
            result.text = "⏳ Checking the official SEBI / MahaRERA registers…"
            val offline = Verifier.check(text, manual = true)
            background({
                CommunityList.describe(this, CommunityList.guessType(text), text) +
                    OfficialLookup.lookupAll(text, nameFallback = true)
            }) { lines ->
                result.text = (lines + offline).distinct().joinToString("\n")
                    .ifBlank { "Nothing to check – type a registration number or company name." }
            }
        }
        runVerify = { run(it) }
        findViewById<Button>(R.id.verifyBtn).setOnClickListener { run(input.text.toString()) }
        mapOf(R.id.exSebiReal to "INZ000031633", R.id.exReraReal to "P52100011522",
              R.id.exSebiFake to "INA999999901", R.id.exReraRevoked to "P51800007086").forEach { (id, value) ->
            findViewById<Button>(id).setOnClickListener { input.setText(value); run(value) }
        }
        findViewById<Button>(R.id.verifyShareBtn).setOnClickListener {
            val t = input.text.toString().trim()
            share(CommunityList.guessType(t), t, notScam = false, result)
        }
        findViewById<Button>(R.id.verifyWrongBtn).setOnClickListener {
            val t = input.text.toString().trim()
            share(CommunityList.guessType(t), t, notScam = true, result)
        }
        findViewById<Button>(R.id.sebiBtn).setOnClickListener { startActivity(Report.webIntent(Report.SEBI_URL)) }
        findViewById<Button>(R.id.reraBtn).setOnClickListener { startActivity(Report.webIntent(Report.MAHARERA_URL)) }
    }

    /** Runs [work] on a background thread (network) and shows the answer with [done] on the screen. */
    private fun background(work: () -> List<String>, done: (List<String>) -> Unit) {
        Thread {
            val out = try { work() } catch (e: Exception) { listOf("⚠️ Check failed: ${e.message}") }
            runOnUiThread { if (!isFinishing) done(out) }
        }.start()
    }

    /** Live official-register check for the demo / typed text on screen (each number or name once). */
    private fun lookupForScreen(text: String, caller: String) {
        val ex = Verifier.extract(text)
        val fresh = Verifier.Extracted(
            ex.sebiNos.filter { screenLookedUp.add(it) }, ex.reraNos.filter { screenLookedUp.add(it) },
            ex.otherRera.filter { screenLookedUp.add(it) }, ex.companies.filter { screenLookedUp.add(it.uppercase()) })
        if (fresh.isEmpty) return
        background({ OfficialLookup.lookup(fresh, caller) }) { lines ->
            // The user may have checked a different message while this lookup was running.
            if (lastShownText != text) return@background
            shownOfficial = lines.distinct()
            show(text, lastShown)
        }
    }

    // ---------------- Scam-number check ----------------
    private fun setupNumberCheck() {
        val input = findViewById<EditText>(R.id.numberInput)
        val result = findViewById<TextView>(R.id.numberResult)
        fun check(n: String) {
            val local = NumberCheck.describe(this, n)
            result.text = local.joinToString("\n")
            refreshReported()
            if (n.isNotBlank()) background({ CommunityList.describe(this, "number", n) }) { lines ->
                result.text = (lines + local).joinToString("\n")
            }
        }
        findViewById<Button>(R.id.numberShareBtn).setOnClickListener {
            share("number", input.text.toString().ifBlank { GuardBus.lastCaller }, notScam = false, result)
        }
        findViewById<Button>(R.id.numberWrongBtn).setOnClickListener {
            share("number", input.text.toString(), notScam = true, result)
        }
        findViewById<Button>(R.id.numberCheckBtn).setOnClickListener { check(input.text.toString()) }
        findViewById<Button>(R.id.numberReportBtn).setOnClickListener {
            val n = input.text.toString()
            if (n.isBlank()) { result.text = "Type a phone number first."; return@setOnClickListener }
            NumberCheck.report(this, n)
            Toast.makeText(this, "Marked as scam. ScamShield will warn you if it calls or messages again.",
                Toast.LENGTH_LONG).show()
            check(n)
        }
        findViewById<Button>(R.id.numberUnreportBtn).setOnClickListener {
            NumberCheck.unreport(this, input.text.toString())
            check(input.text.toString())
        }
        mapOf(R.id.exNumBank to "1601000001", R.id.exNumMobile to "+91 9000000001",
              R.id.exNumForeign to "+855 12 345 678").forEach { (id, value) ->
            findViewById<Button>(id).setOnClickListener { input.setText(value); check(value) }
        }
        findViewById<Button>(R.id.suspectSearchBtn).setOnClickListener {
            val n = input.text.toString().ifBlank { GuardBus.lastCaller }
            if (n.isNotBlank()) Report.copyToClipboard(this, NumberCheck.normalize(n))
            Toast.makeText(this, if (n.isBlank()) "Opening the suspect search" else "Number copied – paste it in the search box",
                Toast.LENGTH_LONG).show()
            startActivity(Report.webIntent(NumberCheck.SUSPECT_SEARCH_URL))
        }
        findViewById<Button>(R.id.suspectReportBtn).setOnClickListener {
            startActivity(Report.webIntent(NumberCheck.REPORT_SUSPECT_URL))
        }
        findViewById<Button>(R.id.callerCheckBtn).setOnClickListener { requestCallerRole() }
        refreshReported()
    }

    // ---------------- Community scam list ----------------
    private fun setupCommunity() {
        val btn = findViewById<Button>(R.id.communityRefreshBtn)
        refreshCommunityStatus(null)
        background({ listOf(CommunityList.refreshVerified(this)) }) { refreshCommunityStatus(it.first()) }
        btn.setOnClickListener {
            findViewById<TextView>(R.id.communityStatus).text = "⏳ Downloading the reviewed list…"
            background({ listOf(CommunityList.refreshVerified(this, force = true)) }) { refreshCommunityStatus(it.first()) }
        }
    }

    private fun refreshCommunityStatus(extra: String?) {
        findViewById<TextView>(R.id.communityStatus).text = listOfNotNull(
            if (CommunityList.liveEnabled) "✅ Live reports: ON (shared with all ScamShield users)"
            else "⚙️ Live reports: not set up yet – add the Firebase details (community/README.md)",
            "📋 Reviewed list: " + CommunityList.verifiedInfo(this),
            extra,
        ).joinToString("\n")
    }

    /**
     * "Report to everyone" / "Not a scam": asks first, because a report warns every user –
     * a false report could hurt an innocent person or business.
     */
    private fun share(type: String, value: String, notScam: Boolean, out: TextView) {
        if (value.isBlank()) {
            out.text = "Type the number or name first."
            return
        }
        val what = if (type == "number") NumberCheck.classify(value).number else value
        val msg = if (notScam) "Tell all ScamShield users that \"$what\" is NOT a scam?\n\nOnly do this if you know it is genuine."
            else "Report \"$what\" to all ScamShield users as a scam?\n\nOnly report what you are sure about. " +
                "False reports can hurt innocent people. A warning appears only after $THRESHOLD_TEXT."
        android.app.AlertDialog.Builder(this)
            .setTitle(if (notScam) "Not a scam" else "Report to everyone")
            .setMessage(msg)
            .setPositiveButton(if (notScam) "Yes, it's genuine" else "Report") { _, _ ->
                out.text = "⏳ Sending…"
                if (!notScam && type == "number") NumberCheck.report(this, value)
                if (notScam && type == "number") NumberCheck.unreport(this, value)
                background({ listOf(CommunityList.report(this, type, value, notScam)) }) { lines ->
                    out.text = lines.joinToString("\n")
                    refreshReported()
                    Toast.makeText(this, lines.first().take(80), Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private val THRESHOLD_TEXT get() = "${CommunityList.THRESHOLD} different users report it"

    private fun refreshReported() {
        val list = NumberCheck.reported(this)
        findViewById<TextView>(R.id.reportedList).text =
            if (list.isEmpty()) "No numbers marked as scam yet." else "Marked as scam on this phone: " + list.joinToString(", ")
    }

    /** Android shares incoming numbers only with the app chosen as "Caller ID & spam app". */
    private fun callerRoleHeld(): Boolean = Build.VERSION.SDK_INT >= 29 &&
        getSystemService(android.app.role.RoleManager::class.java)
            .isRoleHeld(android.app.role.RoleManager.ROLE_CALL_SCREENING)

    private fun requestCallerRole() {
        if (Build.VERSION.SDK_INT < 29) {
            Toast.makeText(this, "Needs Android 10 or newer", Toast.LENGTH_LONG).show(); return
        }
        val rm = getSystemService(android.app.role.RoleManager::class.java)
        if (!rm.isRoleAvailable(android.app.role.RoleManager.ROLE_CALL_SCREENING)) {
            Toast.makeText(this, "This phone doesn't allow a caller-ID app", Toast.LENGTH_LONG).show(); return
        }
        if (rm.isRoleHeld(android.app.role.RoleManager.ROLE_CALL_SCREENING)) {
            Toast.makeText(this, "Caller check is already ON", Toast.LENGTH_SHORT).show(); return
        }
        @Suppress("DEPRECATION")
        startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_CALL_SCREENING), REQ_ROLE)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_ROLE) refreshCallerCheck()
    }

    private fun refreshCallerCheck() {
        val on = callerRoleHeld()
        findViewById<TextView>(R.id.callerCheckStatus).text =
            if (on) "✅ Caller check is ON – incoming numbers are checked (calls are never blocked)."
            else "Caller check is OFF – tap the button and choose ScamShield as Caller ID & spam app."
        findViewById<Button>(R.id.callerCheckBtn).visibility = if (on) View.GONE else View.VISIBLE
        findViewById<TextView>(R.id.lastCallerText).text =
            if (GuardBus.lastCaller.isBlank()) "" else {
                val i = NumberCheck.classify(GuardBus.lastCaller)
                "Last incoming call: ${i.number} – ${i.label}" +
                    if (NumberCheck.isReported(this, GuardBus.lastCaller)) " ⛔ marked as scam" else ""
            }
    }

    // ---------------- One-tap report ----------------
    private fun setupReporting() {
        findViewById<Button>(R.id.call1930Btn).setOnClickListener { startActivity(Report.dialIntent()) }
        findViewById<Button>(R.id.cybercrimeBtn).setOnClickListener { startActivity(Report.webIntent(Report.CYBERCRIME_URL)) }
        findViewById<Button>(R.id.chakshuBtn).setOnClickListener { startActivity(Report.webIntent(Report.SANCHAR_SAATHI_URL)) }
        findViewById<Button>(R.id.copyReportBtn).setOnClickListener { copyReport() }
        reportNowBtn.setOnClickListener {
            copyReport()
            findViewById<View>(R.id.reportSection).let { section ->
                (section.parent.parent as? android.widget.ScrollView)?.smoothScrollTo(0, section.top)
            }
        }
    }

    private fun copyReport() {
        // the most recent warning: from a check or demo on this screen, or from a message alert
        val text = if (GuardBus.lastReportTime > currentReportTime) GuardBus.lastReport else currentReport
        if (text.isBlank()) {
            Toast.makeText(this, "No warning yet – nothing to report.", Toast.LENGTH_SHORT).show()
            return
        }
        Report.copyToClipboard(this, text)
        reportPreview.text = text
        reportPreview.visibility = View.VISIBLE
        Toast.makeText(this, "Report details copied – paste them into the reporting form", Toast.LENGTH_LONG).show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshFamilyStatus()
        if (requestCode == REQ_CONTACTS) findViewById<Button>(R.id.contactsBtn).text =
            if (UnknownSender.hasContactsPermission(this)) "✅ Contacts check is ON (unknown senders are confirmed in your contacts)"
            else "Allow contacts check (optional – confirms a sender is not saved)"
    }

    companion object {
        const val EXTRA_FOCUS_CHECK = "focus_check"
        private const val REQ_ROLE = 4
        private const val REQ_CONTACTS = 5
    }

    private fun askPermissions() {
        // Only needed on Android 13+ (API 33); older versions show notifications without asking.
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }
}
