package com.example.scamshield

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager

/**
 * Family alert: when a HIGH-risk scam message is detected, a trusted family member
 * gets an automatic SMS, so they can call and break the scammer's hold.
 * (Scammers keep victims isolated for hours or days; a family member calling breaks that.)
 *
 * The SMS contains only the risk score and red flags – never the conversation itself.
 */
object FamilyAlert {
    private const val KEY_NAME = "family_name"
    private const val KEY_PHONE = "family_phone"
    private const val KEY_AUTO = "family_auto_sms"
    private const val COOLDOWN_MS = 15 * 60 * 1000L   // max one SMS per chat every 15 minutes

    private val lastSent = HashMap<String, Long>()

    private fun prefs(c: Context) = c.getSharedPreferences(AppPrefs.NAME, Context.MODE_PRIVATE)

    fun name(c: Context) = prefs(c).getString(KEY_NAME, "").orEmpty()
    fun phone(c: Context) = prefs(c).getString(KEY_PHONE, "").orEmpty()
    fun autoSms(c: Context) = prefs(c).getBoolean(KEY_AUTO, false)
    fun hasContact(c: Context) = phone(c).count { it.isDigit() } >= 10

    fun save(c: Context, name: String, phone: String, auto: Boolean) {
        prefs(c).edit()
            .putString(KEY_NAME, name.trim())
            .putString(KEY_PHONE, phone.filter { it.isDigit() || it == '+' })
            .putBoolean(KEY_AUTO, auto)
            .apply()
    }

    fun canSendSms(c: Context) =
        c.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    /** Short bilingual SMS text (no conversation content). */
    fun message(source: String, r: ScamResult): String {
        val flags = r.reasons.take(3).joinToString(", ") { it.substringBefore("  (") }
        return "ScamShield alert: my phone detected a likely SCAM $source (AI ${r.score}%)." +
            (if (flags.isNotEmpty()) " Signs: $flags." else "") +
            " Please call me now. / धोखाधड़ी की आशंका, कृपया मुझे तुरंत फोन करें। (automatic message)"
    }

    /**
     * A family member is only texted automatically for a HIGH result that rests on real scam signs: a strong red flag
     * (a request for an OTP / PIN, digital-arrest talk, guaranteed returns…) or a sender number that was already flagged.
     * A HIGH that is only the AI's feeling, or only everyday words (OTP, pin, urgent, parcel…), never sends an SMS.
     */
    fun worthAutoSms(r: ScamResult) = r.level == "HIGH" && (r.signals >= TrendAlerts.MIN_SIGNALS || r.flagged)

    /**
     * Sends the SMS automatically if the user turned it on, the risk is HIGH and the cooldown passed.
     * Returns a note for the alert ("Family informed: Mom"), or null if nothing was sent.
     */
    fun maybeSend(c: Context, key: String, source: String, r: ScamResult): String? {
        if (!worthAutoSms(r) || !autoSms(c) || !hasContact(c) || !canSendSms(c)) return null
        val now = System.currentTimeMillis()
        if (now - (lastSent[key] ?: 0L) < COOLDOWN_MS) return null
        return if (send(c, message(source, r))) {
            lastSent[key] = now
            "👪 Family informed by SMS: ${name(c).ifBlank { phone(c) }}"
        } else null
    }

    /** Sends an SMS to the family contact. Returns true if handed to the phone's SMS system. */
    fun send(c: Context, text: String): Boolean = try {
        val sms: SmsManager = if (Build.VERSION.SDK_INT >= 31) {
            c.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION") SmsManager.getDefault()
        }
        sms.sendMultipartTextMessage(phone(c), null, sms.divideMessage(text), null, null)
        true
    } catch (e: Exception) {
        false
    }

    /** Opens the SMS app with the message ready (used when automatic SMS is off). */
    fun composeIntent(c: Context, text: String): Intent =
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + phone(c)))
            .putExtra("sms_body", text)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
