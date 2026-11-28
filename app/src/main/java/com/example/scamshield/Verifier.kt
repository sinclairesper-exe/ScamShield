package com.example.scamshield

import android.content.Context

/**
 * SEBI / RERA check for investment and property offers.
 *
 *  1. Finds registration numbers and company names in what was said or written
 *     (a simple information-extraction step) – see [extract]:
 *       SEBI:     INA… (investment adviser), INH… (research analyst), INZ… (stock broker),
 *                 INP… (portfolio manager)  →  "IN" + letter + 9 digits
 *       MahaRERA: P + 11 digits (project), A + 11 digits (agent); other states: "RERA no. …"
 *       Company:  capitalised name ending in Capital / Securities / Investments / Realty / …
 *  2. [check] gives instant offline advice (e.g. "SEBI mentioned but no SEBI number given").
 *  3. [OfficialLookup] then checks the numbers / names LIVE in SEBI's and MahaRERA's official registers.
 *  It never says a company is fake – it reports what the official register says and what to verify.
 */
object Verifier {
    /** What was found in a piece of text. */
    data class Extracted(val sebiNos: List<String>, val reraNos: List<String>,
                         val otherRera: List<String>, val companies: List<String>) {
        val isEmpty get() = sebiNos.isEmpty() && reraNos.isEmpty() && otherRera.isEmpty() && companies.isEmpty()
    }

    private val SEBI_NO = Regex("\\bIN[AHZP]\\s?\\d{9}\\b", RegexOption.IGNORE_CASE)
    private val MAHARERA_NO = Regex("\\b[PA]\\s?\\d{11}\\b", RegexOption.IGNORE_CASE)
    private val RERA_GENERIC = Regex(
        "(?:rera|रेरा)\\s*(?:no\\.?|number|नंबर|registration(?:\\s+no\\.?|\\s+number)?)\\s*(?:is|hai|है)?\\s*[:\\-]?\\s*([A-Za-z0-9/\\-]{6,40})",
        RegexOption.IGNORE_CASE)
    private val COMPANY = Regex(
        "\\b([A-Z][A-Za-z&]+(?:\\s+[A-Z][A-Za-z&]+){0,3}\\s+(?:Capital|Securities|Investments?|Ventures|Realty|" +
            "Developers|Infra|Wealth|Finance|Financial|Trading|Advisors|Advisers|Advisory|Fund|Builders|" +
            "Properties|Estates?|Markets?))(?:\\s+(?:Pvt\\.?\\s+)?Ltd\\.?)?\\b")
    private val SEBI_CLAIM = Regex("\\bsebi\\b|सेबी", RegexOption.IGNORE_CASE)
    private val PROPERTY = Regex("\\bplots?\\b|\\bland\\b|\\brera\\b|रेरा|प्लॉट|token amount|booking amount|\\bregistry\\b|रजिस्ट्री",
        RegexOption.IGNORE_CASE)
    private val INVESTMENT = Regex("invest|trading|returns?\\b|profit|stock|share market|crypto|bitcoin|\\btips\\b|निवेश|मुनाफा|मुनाफ़ा",
        RegexOption.IGNORE_CASE)

    /** Kept for compatibility: the demo list was replaced by live official lookups ([OfficialLookup]). */
    @Suppress("UNUSED_PARAMETER")
    fun init(context: Context) {}

    private fun clean(s: String) = s.replace(" ", "").uppercase()

    /** Words that start a sentence but are not part of a company name ("Join Sunrise Wealth…"). */
    private val LEADING = setOf("join", "from", "contact", "call", "invest", "with", "in", "i", "our", "the",
        "sir", "madam", "hello", "hi", "this", "is", "am", "we", "at", "by", "via", "dear", "namaste", "and")

    private fun trimCompany(raw: String): String {
        val words = raw.trim().split(" ").filter { it.isNotEmpty() }.toMutableList()
        while (words.size > 2 && words.first().lowercase() in LEADING) words.removeAt(0)
        return words.joinToString(" ")
    }

    fun extract(text: String): Extracted {
        val sebiNos = SEBI_NO.findAll(text).map { clean(it.value) }.distinct().toList()
        val reraNos = MAHARERA_NO.findAll(text).map { clean(it.value) }.distinct().toList()
        val otherRera = RERA_GENERIC.findAll(text).map { clean(it.groupValues[1]) }
            .filter { n -> n.any { it.isDigit() } && reraNos.none { it == n } && !MAHARERA_NO.matches(n) }
            .distinct().toList()
        val companies = COMPANY.findAll(text).map { trimCompany(it.value) }.distinct().toList()
        return Extracted(sebiNos, reraNos, otherRera, companies)
    }

    /**
     * Instant offline advice (no internet): mainly what is MISSING.
     * The numbers and names themselves are checked live by [OfficialLookup.lookupAll].
     */
    fun check(text: String, manual: Boolean = false): List<String> {
        val ex = extract(text)
        val out = ArrayList<String>()
        if (ex.sebiNos.isEmpty() && SEBI_CLAIM.containsMatchIn(text))
            out += "⚠️ SEBI is mentioned but no SEBI registration number (INA / INH / INZ …) was given. " +
                "Ask for it: genuine advisers share it immediately."
        else if (ex.sebiNos.isEmpty() && ex.companies.isEmpty() && INVESTMENT.containsMatchIn(text) && !manual)
            out += "ℹ️ Investment offer: ask for a SEBI registration number and verify it before paying."
        if (ex.reraNos.isEmpty() && ex.otherRera.isEmpty() && PROPERTY.containsMatchIn(text))
            out += "⚠️ Property deal but no RERA number given. Every registered project has one: ask for it " +
                "and check it before paying any token or booking amount."
        return out
    }
}
