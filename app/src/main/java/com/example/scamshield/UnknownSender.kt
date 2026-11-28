package com.example.scamshield

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import java.security.MessageDigest

/**
 * Extra care for messages from people who are NOT in the user's contacts.
 *
 * WhatsApp / SMS show an unsaved sender as a phone number (or "~ Name" for a WhatsApp profile name),
 * a saved one as the contact name. Ads for cheap plots, "VIP stock tips" groups, part-time jobs and
 * loan offers almost always come from such strangers, often as the very first message.
 *
 * ScamShield cannot open WhatsApp itself (it is end-to-end encrypted): it only sees the notification.
 */
object UnknownSender {

    /**
     * Money / property / investment / job PITCHES that strangers use to start scams.
     * Only full phrases, not single everyday words: "pay", "share", "offer", "job" or "earn"
     * (which also matched inside "learn") made normal chats from unsaved group members look risky.
     */
    private val PROMO = Regex(
        "\\bplots?\\b|\\bbhk\\b|\\bproperty (deal|offer|investment)|\\bvilla\\b|na plot|\\binvest(ment|ing)?\\b|stock tips?|" +
            "trading (tips?|signals?|group|account|profit)|\\bipo\\b|\\bcrypto|bitcoin|\\bforex\\b|" +
            "\\bloan (offer|approved|sanctioned)|instant loan|part.?time (job|work)|work from home|" +
            "\\bearn(ing)? (upto |up to )?(rs\\.?|₹|\\d|money|daily|per|extra)|(daily|weekly|monthly|passive) income|" +
            "\\blottery\\b|\\bprize\\b|lucky draw|booking amount|token amount|registration fee|" +
            "(profit|returns?) (of )?\\d+ ?%|\\d+ ?% (profit|returns?)|" +
            "प्लॉट|ज़मीन|जमीन|निवेश|मुनाफ|कमाई|नौकरी|लोन|jameen|zameen|munafa|kamai|paisa double",
        RegexOption.IGNORE_CASE)

    /**
     * Pushes the user into a VIP / WhatsApp / Telegram group, a link, a payment link or an app.
     * A plain "join the group" (college, hackathon team…) is no longer counted.
     */
    private val LURE = Regex(
        "join (our |my |the |this )?((vip|premium|free|paid) (whatsapp |telegram )?|(whatsapp|telegram) )(group|channel)|" +
            "chat\\.whatsapp\\.com|whatsapp\\.com/channel|t\\.me/|telegram (group|channel|link)|click (the |this |on )?link|" +
            "bit\\.ly|tinyurl|upi://|pay\\.?link|paytm\\.me|razorpay\\.me|rzp\\.io|download (the |our |this )?app|" +
            "\\.apk\\b|install (the |our |this )?app|ग्रुप ज्वाइन|लिंक पर क्लिक",
        RegexOption.IGNORE_CASE)

    data class Info(val unknown: Boolean, val number: String, val confirmedByContacts: Boolean)

    /** Reads the sender shown in a notification title, e.g. "+91 98200 00000", "~ Priya", "Mom", "Group: +91 98…". */
    fun inspect(c: Context, title: String): Info {
        val t = title.trim()
        val number = Regex("\\+?\\d[\\d \\-()]{7,}\\d").find(t)?.value?.trim().orEmpty()
        val tilde = t.startsWith("~") || t.contains(": ~")
        if (number.isBlank()) return Info(tilde, "", false)          // a saved name, or "~ profile name"
        // A number is shown → not saved. If allowed, double-check in the phone's contacts.
        if (hasContactsPermission(c)) {
            val saved = inContacts(c, number)
            return Info(!saved, number, true)
        }
        return Info(true, number, false)
    }

    fun hasContactsPermission(c: Context) =
        c.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private fun inContacts(c: Context, number: String): Boolean = try {
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        c.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup._ID), null, null, null)
            ?.use { it.count > 0 } ?: false
    } catch (e: Exception) { false }

    /** True the first time this sender ever messages this phone (remembered as a hash, not the number). */
    fun firstContact(c: Context, appPackage: String, sender: String): Boolean {
        val key = MessageDigest.getInstance("SHA-256").digest("$appPackage|$sender".toByteArray())
            .take(8).joinToString("") { "%02x".format(it) }
        val p = c.getSharedPreferences(CallGuardService.PREFS, Context.MODE_PRIVATE)
        val seen = p.getStringSet("seen_senders", emptySet()).orEmpty()
        if (key in seen) return false
        p.edit().putStringSet("seen_senders", (seen + key).toList().takeLast(2000).toSet()).apply()
        return true
    }

    fun isPromo(text: String) = PROMO.containsMatchIn(text)
    fun isLure(text: String) = LURE.containsMatchIn(text)

    /**
     * Stricter scoring for strangers: an unknown sender + money/property/investment topic is at least
     * MEDIUM (a warning is shown), a lure (group invite, payment link, app download) pushes it further.
     */
    fun adjust(info: Info, first: Boolean, r: ScamResult, text: String): ScamResult {
        val promo = isPromo(text)
        val lure = isLure(text)
        if (!info.unknown && !lure) return r
        val reasons = ArrayList<String>()
        var score = r.score
        if (info.unknown) {
            reasons += "📵 Unknown sender – not in your contacts" +
                (if (info.number.isNotBlank()) " (${info.number})" else "") +
                (if (info.confirmedByContacts) " – checked in your contacts" else "")
            if (promo) {
                reasons += if (first) "🆕 First message from a stranger is about money / property / investment"
                           else "💰 Stranger is talking about money / property / investment"
                score = maxOf(score + 10, if (first) 50 else 45)
            }
        }
        if (lure) {
            reasons += "🔗 Pushes you to join a group, click a link, pay by link or install an app"
            score = if (info.unknown) maxOf(score + 15, 60) else score + 10
        }
        score = score.coerceAtMost(99)
        val level = when { score >= 70 -> "HIGH"; score >= 40 -> "MEDIUM"; else -> "LOW" }
        return r.copy(score = score, level = level, reasons = reasons + r.reasons)
    }
}
