package com.example.scamshield

import android.content.Context

/**
 * Scam-number check: what kind of number is calling or messaging, and does it fit who they claim to be?
 *
 * Official Indian numbering rules (TRAI / DoT):
 *   1600ABCXXX – government service / transactional calls
 *   1601ABCXXX – banks and financial institutions regulated by RBI, SEBI, IRDAI, PFRDA
 *                (commercial banks had to move to the 1600 series from 1 Jan 2026)
 *   140XXXXXXX – promotional / telemarketing calls only
 * So a "bank" or "police / government" caller using an ordinary mobile number, or calling from abroad,
 * is itself a warning sign.
 *
 * Plus a personal list: numbers the user reported as scams on this phone.
 * There is no public downloadable list of fraud numbers – the government's suspect search on
 * cybercrime.gov.in needs a captcha – so the tool copies the number and opens that page instead.
 */
object NumberCheck {
    const val SUSPECT_SEARCH_URL = "https://cybercrime.gov.in/suspect-search"
    const val REPORT_SUSPECT_URL = "https://cybercrime.gov.in/cyber_suspect"

    enum class Kind { GOVT_1600, FINANCIAL_1601, TELEMARKETING_140, TOLL_FREE, MOBILE, LANDLINE,
        INTERNATIONAL, SENDER_ID, UNKNOWN }

    data class Info(val number: String, val kind: Kind, val label: String)

    private const val PREFS_KEY = "reported_numbers"

    /** Words showing the caller claims to be a bank / regulator / police / government. */
    private val CLAIMS_AUTHORITY = Regex(
        "\\bbank\\b|\\brbi\\b|\\bsebi\\b|\\bpolice\\b|\\bcbi\\b|customs|\\bcourt\\b|income tax|\\btrai\\b|" +
            "government|\\bkyc\\b|cyber ?(cell|crime)|enforcement directorate|narcotics|credit card|" +
            "बैंक|पुलिस|सरकार|सीबीआई|कस्टम्स|आरबीआई|साइबर क्राइम",
        RegexOption.IGNORE_CASE)

    /** Keeps "+" and digits; returns e.g. "+919876543210", "1601234567", or letters for SMS sender IDs. */
    fun normalize(raw: String): String {
        val t = raw.trim()
        if (t.any { it.isLetter() }) return t.uppercase()
        val plus = t.startsWith("+")
        val digits = t.filter { it.isDigit() }
        return if (plus) "+$digits" else digits
    }

    /** Indian local form (no country code, no leading 0) or "" if not an Indian number. */
    private fun indianLocal(n: String): String = when {
        n.startsWith("+91") -> n.removePrefix("+91")
        n.startsWith("+") -> ""
        n.length == 12 && n.startsWith("91") -> n.removePrefix("91")
        n.length == 11 && n.startsWith("0") -> n.removePrefix("0")
        else -> n
    }

    fun classify(raw: String): Info {
        val n = normalize(raw)
        if (n.isBlank()) return Info(n, Kind.UNKNOWN, "No number")
        if (n.any { it.isLetter() }) return Info(n, Kind.SENDER_ID, "Business SMS sender name")
        if (n.startsWith("+") && !n.startsWith("+91"))
            return Info(n, Kind.INTERNATIONAL, "International number (from outside India)")
        val l = indianLocal(n)
        return when {
            l.length == 10 && l.startsWith("1600") -> Info(n, Kind.GOVT_1600, "Official 1600-series government service number")
            l.length == 10 && l.startsWith("1601") -> Info(n, Kind.FINANCIAL_1601, "Official 1601-series bank / financial institution number")
            l.startsWith("140") -> Info(n, Kind.TELEMARKETING_140, "140-series telemarketing (promotional) number")
            l.startsWith("1800") || l.startsWith("1860") -> Info(n, Kind.TOLL_FREE, "Toll-free number")
            l.length == 10 && l[0] in "6789" -> Info(n, Kind.MOBILE, "Ordinary mobile number")
            l.length in 8..10 -> Info(n, Kind.LANDLINE, "Landline / other number")
            else -> Info(n, Kind.UNKNOWN, "Unrecognised number")
        }
    }

    // ---------------------------------------------------------------- personal "reported" list

    private fun key(raw: String): String {
        val n = normalize(raw)
        return if (n.any { it.isLetter() }) n else OfficialLookup.last10(n).ifBlank { n }
    }

    private fun prefs(c: Context) = c.getSharedPreferences(AppPrefs.NAME, Context.MODE_PRIVATE)

    fun reported(c: Context): Set<String> = prefs(c).getStringSet(PREFS_KEY, emptySet()).orEmpty()

    fun isReported(c: Context, raw: String) = raw.isNotBlank() && key(raw) in reported(c)

    fun report(c: Context, raw: String) {
        if (raw.isBlank()) return
        prefs(c).edit().putStringSet(PREFS_KEY, reported(c) + key(raw)).apply()
    }

    fun unreport(c: Context, raw: String) {
        prefs(c).edit().putStringSet(PREFS_KEY, reported(c) - key(raw)).apply()
    }

    // ---------------------------------------------------------------- combine with what was said

    /** Warning lines about the number itself, using what the caller / sender said as context. */
    fun reasons(c: Context, raw: String, said: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val info = classify(raw)
        val out = ArrayList<String>()
        if (isReported(c, raw)) out += "⛔ You reported this number (${info.number}) as a scam before"
        val claims = CLAIMS_AUTHORITY.containsMatchIn(said)
        when (info.kind) {
            Kind.MOBILE -> if (claims) out += "📵 Claims to be a bank / police / government but uses an ordinary " +
                "mobile number. Banks and government offices now call from 1600 / 1601-series numbers"
            Kind.INTERNATIONAL -> out += if (claims) "🌍 Claims to be an Indian bank / authority but the call or " +
                "message is from abroad (${info.number})" else "🌍 International number (${info.number})"
            Kind.TELEMARKETING_140 -> if (claims) out += "📢 Uses a 140-series number, which is only for " +
                "promotional calls – not for bank or government service calls"
            else -> {}
        }
        return out
    }

    /** Plain-language result for the "Check a phone number" box. */
    fun describe(c: Context, raw: String): List<String> {
        val info = classify(raw)
        if (info.kind == Kind.UNKNOWN && info.number.isBlank()) return listOf("Type a phone number first.")
        val out = ArrayList<String>()
        if (isReported(c, raw)) out += "⛔ You reported ${info.number} as a scam. Don't answer or share anything."
        out += when (info.kind) {
            Kind.GOVT_1600 -> "✅ ${info.label}. Only government offices get 1600 numbers. " +
                "Still, never share OTP / PIN on any call."
            Kind.FINANCIAL_1601 -> "✅ ${info.label} (RBI / SEBI / IRDAI / PFRDA regulated). " +
                "Still, a bank never asks for OTP, PIN or CVV."
            Kind.TELEMARKETING_140 -> "📢 ${info.label}. Only for advertisements – a real bank / police / " +
                "government service call never comes from 140."
            Kind.TOLL_FREE -> "ℹ️ ${info.label}. Check it is listed on the company's official website."
            Kind.MOBILE -> "📵 ${info.label}. Banks, RBI, police and government offices now call from 1600 / 1601 " +
                "numbers – if this caller claims to be one of them, it is a warning sign."
            Kind.LANDLINE -> "ℹ️ ${info.label}. Verify by calling the organisation on the number from its official website."
            Kind.INTERNATIONAL -> "🌍 ${info.label}. Indian police, banks and government offices don't call from abroad. " +
                "Many WhatsApp job / trading scams use foreign numbers."
            Kind.SENDER_ID -> "ℹ️ ${info.label} (e.g. XX-HDFCBK). Real bank SMS come from such IDs, not from mobile numbers."
            Kind.UNKNOWN -> "❓ ${info.label}."
        }
        out += "🔎 Government fraud database: tap \"Search cybercrime.gov.in\" – the number is copied, " +
            "paste it there (it needs a captcha, so the tool can't search it for you)."
        return out
    }

    /** True for the official 1600 / 1601 series. */
    fun isOfficialSeries(raw: String) = classify(raw).kind.let { it == Kind.GOVT_1600 || it == Kind.FINANCIAL_1601 }

    /**
     * Combines the AI result with the number check: number warnings are added to the reasons, a number the
     * user reported is always HIGH, and an "authority on a mobile / foreign number" mismatch raises the score.
     */
    fun adjust(c: Context, r: ScamResult, raw: String, said: String): ScamResult {
        if (raw.isBlank() || said.isBlank()) return r
        // Community list: reviewed scam list (always on the phone) + live reports fetched earlier
        val community = CommunityList.cachedVerdict(c, "number", raw)?.takeIf { it.flagged }
        val extra = reasons(c, raw, said) +
            (community?.let { CommunityList.describe(it, "this number").filter { l -> l.startsWith("🚫") || l.startsWith("👥 Reported") } }
                ?: emptyList())
        if (extra.isEmpty()) return r
        var score = r.score
        if (isReported(c, raw)) score = maxOf(score, 95)
        if (community?.verified != null) score = maxOf(score, 95)
        else if (community != null) score = maxOf(score, 85)
        if (extra.any { it.startsWith("📵") || it.startsWith("🌍 Claims") || it.startsWith("📢") })
            score = minOf(99, score + 15)
        val level = when { score >= 70 -> "HIGH"; score >= 40 -> "MEDIUM"; else -> "LOW" }
        return r.copy(score = score, level = level, reasons = extra + r.reasons,
            flagged = r.flagged || isReported(c, raw) || community != null)
    }
}
