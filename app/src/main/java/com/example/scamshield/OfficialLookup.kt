package com.example.scamshield

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Live checks against the OFFICIAL public registers (needs internet):
 *
 *  - SEBI "Recognised Intermediaries" register (sebi.gov.in) – the same search the SEBI website uses.
 *      13 = Investment Adviser (INA…), 14 = Research Analyst (INH…), 30 = Stock Broker (INZ…),
 *      33 = Portfolio Manager (INP…), 23 = Mutual Fund
 *  - MahaRERA project search (maharera.maharashtra.gov.in) – registered AND revoked projects.
 *
 * Results are cached for the session. Call these functions from a background thread.
 * Wording is neutral: "not found" can also mean a typo, so the advice always says what to verify.
 */
object OfficialLookup {
    private const val SEBI_URL = "https://www.sebi.gov.in/sebiweb/ajax/other/getintmfpiinfo.jsp"
    private const val RERA_URL = "https://www.maharera.maharashtra.gov.in/projects-search-result"
    private const val UA = "Mozilla/5.0 (Linux; Android 14) ScamShield-Demo/0.8"

    private val SEBI_CATEGORIES = linkedMapOf(
        13 to "Investment Adviser", 14 to "Research Analyst", 30 to "Stock Broker",
        33 to "Portfolio Manager", 23 to "Mutual Fund",
    )

    data class SebiRecord(val name: String, val regNo: String, val phone: String, val email: String,
                          val validity: String, val category: String)

    data class ReraRecord(val regNo: String, val project: String, val promoter: String,
                          val district: String, val updated: String, val revoked: Boolean)

    private val cache = ConcurrentHashMap<String, List<String>>()

    // ------------------------------------------------------------------ public API

    /**
     * Looks up everything [Verifier.extract] found in [text]. If [nameFallback] is true and nothing
     * was found (manual "Check" box), the whole text is searched as a company / project name.
     * [callerNumber]: if known, compared with the phone number SEBI has on record.
     */
    fun lookupAll(text: String, nameFallback: Boolean = false, callerNumber: String = "",
                  context: android.content.Context? = null): List<String> {
        val ex = Verifier.extract(text)
        val out = ArrayList(lookup(ex, callerNumber, context))
        if (nameFallback && out.isEmpty()) {
            val q = text.trim().take(60)
            if (q.length >= 3) {
                out += sebiByName(q, callerNumber)
                out += reraByName(q)
            }
        }
        return out
    }

    /** Looks up already-extracted numbers / names. */
    fun lookup(ex: Verifier.Extracted, callerNumber: String = "", c: android.content.Context? = null): List<String> {
        val out = ArrayList<String>()
        // Community scam list: was this SEBI no. / RERA no. / company reported by other users?
        if (c != null) {
            for (no in ex.sebiNos) out += community(c, "sebi", no)
            for (no in ex.reraNos) out += community(c, "rera", no)
            for (name in ex.companies) out += community(c, "company", name)
        }
        for (no in ex.sebiNos) out += sebiByNumber(no, callerNumber)
        for (no in ex.reraNos) out += reraByNumber(no)
        for (no in ex.otherRera) out += "🔎 RERA no. $no is not a MahaRERA number. Check it on the RERA website " +
            "of the state where the property is."
        for (name in ex.companies) out += sebiByName(name, callerNumber)
        return out
    }

    /** Only the community lines that say something (skips "no reports yet" / "not set up"). */
    private fun community(c: android.content.Context, type: String, value: String): List<String> =
        CommunityList.describe(CommunityList.lookup(c, type, value), "it")
            .filter { it.startsWith("🚫") || it.startsWith("👥 Reported") || it.startsWith("👥 ") && it.contains("user report") }
            .map { "[$value] $it" }

    fun sebiByNumber(regNo: String, callerNumber: String = ""): List<String> = cached("sebiNo:$regNo:$callerNumber") {
        val cats = when (regNo.getOrNull(2)) {
            'A' -> listOf(13); 'H' -> listOf(14); 'Z' -> listOf(30); 'P' -> listOf(33)
            else -> SEBI_CATEGORIES.keys.toList()
        }
        val found = cats.flatMap { searchSebi(it, regNo = regNo) }
        if (found.isEmpty())
            listOf("❌ SEBI no. $regNo is NOT in SEBI's official register (checked just now on sebi.gov.in). " +
                "Genuine advisers and brokers are listed there – treat this as a serious red flag.")
        else found.take(1).map { describeSebi(it, callerNumber) }
    }

    fun sebiByName(name: String, callerNumber: String = ""): List<String> = cached("sebiName:${name.lowercase()}:$callerNumber") {
        for (cat in SEBI_CATEGORIES.keys) {
            val found = searchSebi(cat, name = name).distinctBy { it.regNo }   // brokers repeat per exchange
            if (found.isNotEmpty()) {
                val shown = found.take(3)
                val more = if (found.size > 3) " (+${found.size - 3} more on sebi.gov.in)" else ""
                return@cached shown.map { describeSebi(it, callerNumber) } +
                    listOfNotNull(if (more.isNotEmpty()) "ℹ️ Several SEBI matches for \"$name\"$more – compare the exact name." else null)
            }
        }
        listOf("❓ No SEBI-registered adviser, analyst, broker, portfolio manager or mutual fund found for " +
            "\"$name\" (checked just now). Check the spelling on sebi.gov.in – if it is still not there, " +
            "do not invest through them.")
    }

    fun reraByNumber(regNo: String): List<String> = cached("rera:$regNo") {
        val registered = searchRera(regNo, revoked = false)
        if (registered.isNotEmpty()) return@cached registered.take(1).map { describeRera(it) }
        val revoked = searchRera(regNo, revoked = true)
        if (revoked.isNotEmpty()) return@cached revoked.take(1).map { describeRera(it) }
        listOf("❌ RERA no. $regNo is not in MahaRERA's records (registered or revoked), checked just now. " +
            "Ask for the correct number and verify it before paying any token or booking amount.")
    }

    fun reraByName(name: String): List<String> = cached("reraName:${name.lowercase()}") {
        val found = searchRera(name, revoked = false)
        if (found.isEmpty()) listOf("❓ No MahaRERA-registered project found for \"$name\".")
        else found.take(2).map { describeRera(it) } +
            listOfNotNull(if (found.size > 2) "ℹ️ ${found.size} MahaRERA projects match \"$name\" – compare the registration number." else null)
    }

    // ------------------------------------------------------------------ descriptions

    private fun describeSebi(r: SebiRecord, callerNumber: String): String {
        val phone = last10(r.phone)
        var line = "✅ In SEBI's official register: ${r.name} – ${r.category}, reg. ${r.regNo}" +
            (if (r.validity.isNotBlank()) ", valid ${r.validity}" else "") + "." +
            (if (phone.isNotBlank()) " Registered phone: $phone." else "") +
            " Scammers often copy real names and numbers, so only trust contact details that match this record."
        val caller = last10(callerNumber)
        if (caller.isNotBlank() && phone.isNotBlank() && caller != phone) {
            line += "\n⚠️ The number contacting you ($caller) is NOT the phone SEBI has on record ($phone) – " +
                "possible impersonation."
        }
        return line
    }

    private fun describeRera(r: ReraRecord): String =
        if (r.revoked)
            "⛔ MahaRERA: ${r.regNo}" + (if (r.project.isNotBlank()) " (${r.project} by ${r.promoter})" else "") +
                " – this project's registration has been REVOKED (cancelled). MahaRERA advises not to book or " +
                "buy any units in it. Do not pay any amount."
        else
            "✅ MahaRERA: ${r.regNo} is a registered project – ${r.project} by ${r.promoter}, ${r.district}" +
                (if (r.updated.isNotBlank()) " (last updated ${r.updated})" else "") +
                ". Still pay only to the company's escrow account, never to a personal account."

    // ------------------------------------------------------------------ SEBI

    private fun searchSebi(intmId: Int, regNo: String = "", name: String = ""): List<SebiRecord> {
        val body = "nextValue=1&next=s&intmId=$intmId&contPer=&name=${enc(name)}&regNo=${enc(regNo)}" +
            "&email=&location=&exchange=&affiliate=&alp=&language=2&model=&esgCategory=&doDirect=-1&intmIds="
        val html = http(SEBI_URL, post = body)
        if (html.contains("No record(s) available")) return emptyList()
        val category = SEBI_CATEGORIES[intmId].orEmpty()
        val records = html.split("card-table-left").drop(1).mapNotNull { block ->
            val fields = Regex("<div class='title'><span>(.*?)</span></div><div class='value[^']*'><span>(.*?)</span>",
                RegexOption.DOT_MATCHES_ALL).findAll(block)
                .associate { unescape(it.groupValues[1]).trim() to unescape(it.groupValues[2]).trim() }
            val reg = fields["Registration No."] ?: return@mapNotNull null
            SebiRecord(fields["Name"].orEmpty(), reg, fields["Telephone"].orEmpty(), fields["E-mail"].orEmpty(),
                fields["Validity"].orEmpty(), category)
        }
        // Neither "no records" nor any readable record: the page changed or is an error page.
        // Report "couldn't check" instead of wrongly saying the number is NOT registered.
        if (records.isEmpty()) throw java.io.IOException("Unrecognised SEBI response")
        return records
    }

    // ------------------------------------------------------------------ MahaRERA

    private fun searchRera(query: String, revoked: Boolean): List<ReraRecord> {
        val url = "$RERA_URL?project_type=${if (revoked) 1 else 0}&project_name=${enc(query)}"
        val html = http(url)
        // Searching a revoked project by its number shows a notice instead of a result list
        if (revoked && html.contains("This project is revoked"))
            return listOf(ReraRecord(query.trim().uppercase(), "", "", "", "", revoked = true))
        if (!html.contains("Showing Final")) {
            if (html.contains("Unable to find", ignoreCase = true)) return emptyList()   // genuine "no records"
            throw java.io.IOException("Unrecognised MahaRERA response")              // error / changed page
        }
        val rec = Regex(
            "<p class=\"p-0\"># (P\\d{11})</p>\\s*<h4 class=\"title4\"><strong>(.*?)</strong></h4>\\s*" +
                "<p class=\"darkBlue bold \">(.*?)</p>(.*?)(?=<p class=\"p-0\"># P\\d{11}|</section>)",
            RegexOption.DOT_MATCHES_ALL)
        val found = rec.findAll(html).map { m ->
            val rest = m.groupValues[4]
            fun field(label: String) = Regex("<div class=\"greyColor\">$label</div>\\s*<p>(.*?)</p>")
                .find(rest)?.groupValues?.get(1)?.let { unescape(it).trim() }.orEmpty()
            ReraRecord(m.groupValues[1], unescape(m.groupValues[2]).trim(), unescape(m.groupValues[3]).trim(),
                field("District"), field("Last Modified"), revoked)
        }.toList()
        // Results were shown but none could be read: the page layout changed.
        if (found.isEmpty()) throw java.io.IOException("Unrecognised MahaRERA result list")
        return found
    }

    // ------------------------------------------------------------------ helpers

    private fun cached(key: String, block: () -> List<String>): List<String> {
        cache[key]?.let { return it }
        return try {
            val result = block()
            cache[key] = result      // only successful lookups are cached
            result
        } catch (e: Exception) {
            listOf("⚠️ Couldn't reach the official website right now (${e.javaClass.simpleName}). " +
                "Check your internet, or check manually on sebi.gov.in / maharera.maharashtra.gov.in.")
        }
    }

    private fun http(url: String, post: String? = null): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", UA)
            if (post != null) {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                conn.outputStream.use { it.write(post.toByteArray(Charsets.UTF_8)) }
            }
            if (conn.responseCode !in 200..299) throw java.io.IOException("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun unescape(s: String): String = s
        .replace(Regex("<[^>]+>"), "")
        .replace(Regex("&#(\\d+);")) { it.groupValues[1].toInt().toChar().toString() }
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")

    /** Last 10 digits of a phone number ("00007738942481" → "7738942481"), or "" if too short. */
    fun last10(raw: String): String {
        val d = raw.filter { it.isDigit() }
        return if (d.length >= 10 && d.takeLast(10).any { it != '0' }) d.takeLast(10) else ""
    }
}
