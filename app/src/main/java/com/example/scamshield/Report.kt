package com.example.scamshield

import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One-tap reporting to the official Indian channels:
 *  - 1930 helpline and cybercrime.gov.in: if money was lost or a cybercrime happened
 *  - Sanchar Saathi → Chakshu: to report the suspected fraud call / SMS / WhatsApp itself
 * Also builds a ready-to-paste report text with the details the portals ask for.
 */
object Report {
    const val HELPLINE = "1930"
    const val CYBERCRIME_URL = "https://cybercrime.gov.in"
    const val SANCHAR_SAATHI_URL = "https://sancharsaathi.gov.in"
    const val SEBI_URL = "https://www.sebi.gov.in"
    const val MAHARERA_URL = "https://maharera.maharashtra.gov.in"

    fun dialIntent(): Intent =
        Intent(Intent.ACTION_DIAL, Uri.parse("tel:$HELPLINE")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun webIntent(url: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun pending(c: Context, intent: Intent, requestCode: Int): PendingIntent =
        PendingIntent.getActivity(c, requestCode, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Text with the details the reporting portals ask for (date/time, medium, sender, what was said). */
    fun buildText(medium: String, from: String, r: ScamResult, said: String): String {
        val time = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH).format(Date())
        val flags = r.reasons.joinToString("; ") { it.substringBefore("  (") }
        return buildString {
            appendLine("Suspected fraud communication (detected by ScamShield)")
            appendLine("Date and time: $time")
            appendLine("Medium: $medium")
            if (from.isNotBlank()) appendLine("From: $from")
            appendLine("Scam risk (AI): ${r.score}% – ${r.level}")
            if (flags.isNotEmpty()) appendLine("Warning signs: $flags")
            if (said.isNotBlank()) appendLine("What was said: \"${said.take(500)}\"")
        }.trim()
    }

    fun copyToClipboard(c: Context, text: String) {
        val cm = c.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("ScamShield report", text))
    }
}
