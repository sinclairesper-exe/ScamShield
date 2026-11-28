package com.example.scamshield

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Community scam list – "when one person spots a scam, every ScamShield user is warned".
 *
 * Two layers:
 *  1. LIVE reports (Firebase Realtime Database). Any user can tap "Report to everyone" or "Not a scam".
 *     Each phone gets an anonymous ID and has ONE vote per item, so a single person can't inflate a count.
 *     A warning is shown only after [THRESHOLD] different users reported it AND reports clearly beat
 *     "not a scam" votes. Wording is always "reported by N users", never "this IS a scam".
 *  2. REVIEWED list (a JSON file on GitHub). The maintainer checks the live reports (and news / police
 *     alerts) with community/review.py and publishes confirmed scams. Every phone downloads it.
 *
 * Privacy: nothing is stored as plain text in the public part. Every number / name becomes a one-way
 * code (SHA-256 hash), e.g. "n_3f9a…". A phone can check "has THIS number been reported?" but nobody can
 * download a list of phone numbers. The plain value goes to a private node only the maintainer can read.
 *
 * Network calls: call [lookup], [report] and [refreshVerified] from a background thread.
 */
object CommunityList {

    // ======================= SET THESE AFTER CREATING YOUR FIREBASE PROJECT =======================
    // (see community/README.md). While empty, live reports are off and only the reviewed list works.
    /** Realtime Database URL, e.g. "https://scamshield-demo-default-rtdb.asia-southeast1.firebasedatabase.app" */
    const val FIREBASE_DB_URL = "https://scamshield-c1efd-default-rtdb.asia-southeast1.firebasedatabase.app"
    /** Web API key from Project settings → General, e.g. "AIzaSy…" */
    const val FIREBASE_API_KEY = "" // REDACTED before upload: put your Firebase web API key here (see README note); not committed
    /** Raw URL of the reviewed list on GitHub, e.g.
     *  "https://raw.githubusercontent.com/<your-username>/scamshield-list/main/verified_scams.json" */
    const val VERIFIED_LIST_URL = ""
    // ==============================================================================================

    const val THRESHOLD = 3
    private const val PREFS = "community"
    private const val VERIFIED_FILE = "verified_scams.json"
    private const val CACHE_MS = 10 * 60 * 1000L
    private const val VERIFIED_REFRESH_MS = 6 * 60 * 60 * 1000L

    val liveEnabled get() = FIREBASE_DB_URL.isNotBlank() && FIREBASE_API_KEY.isNotBlank()

    data class VerifiedEntry(val id: String, val type: String, val label: String, val note: String)

    data class Verdict(val scam: Int, val wrong: Int, val verified: VerifiedEntry?, val online: Boolean) {
        /** True when the tool should warn: reviewed scam, or enough independent reports. */
        val flagged get() = verified != null || (scam >= THRESHOLD && scam > 2 * wrong)
    }

    // ------------------------------------------------------------------ IDs (shared with review.py)

    /** Types: "number", "company", "sebi", "rera". */
    fun normalize(type: String, value: String): String = when (type) {
        "number" -> {
            val n = NumberCheck.normalize(value)
            if (n.any { it.isLetter() }) n.uppercase()
            else if (n.startsWith("+") && !n.startsWith("+91")) n.filter { it.isDigit() }   // keep country code
            else OfficialLookup.last10(n).ifBlank { n.filter { it.isDigit() } }
        }
        "company" -> value.lowercase()
            .replace(Regex("[^a-z0-9\\u0900-\\u097F]+"), " ")
            .split(" ").filter { it.isNotBlank() && it !in COMPANY_FILLER }.joinToString(" ")
        else -> value.uppercase().filter { it.isLetterOrDigit() }
    }

    private val COMPANY_FILLER = setOf("pvt", "private", "ltd", "limited", "llp", "the", "co", "company", "india")

    /** One-way code used as the public key, e.g. "n_3f9a2c…" (24 hex characters). */
    fun idFor(type: String, value: String): String {
        val norm = normalize(type, value)
        if (norm.isBlank()) return ""
        val hash = MessageDigest.getInstance("SHA-256").digest("$type:$norm".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return type.first() + "_" + hash.take(24)
    }

    /** Guesses what the user typed in the "Check" box. */
    fun guessType(text: String): String {
        val t = text.trim()
        return when {
            Regex("^IN[AHZP]\\s?\\d{9}$", RegexOption.IGNORE_CASE).matches(t) -> "sebi"
            Regex("^[PA]\\s?\\d{11}$", RegexOption.IGNORE_CASE).matches(t) -> "rera"
            t.count { it.isDigit() } >= 8 && t.none { it.isLetter() } -> "number"
            else -> "company"
        }
    }

    // ------------------------------------------------------------------ reviewed list (GitHub)

    @Volatile private var verified: Map<String, VerifiedEntry>? = null
    @Volatile private var verifiedVersion = ""

    private fun file(c: Context) = File(c.filesDir, VERIFIED_FILE)

    private fun parseVerified(json: String): Pair<String, Map<String, VerifiedEntry>> {
        val o = JSONObject(json)
        val arr = o.getJSONArray("entries")
        val map = HashMap<String, VerifiedEntry>()
        for (i in 0 until arr.length()) {
            val e = arr.getJSONObject(i)
            val id = e.getString("id")
            map[id] = VerifiedEntry(id, e.optString("type"), e.optString("label"), e.optString("note"))
        }
        return o.optString("version") to map
    }

    /** Loads the downloaded list, or the copy shipped inside the app. */
    private fun verifiedList(c: Context): Map<String, VerifiedEntry> {
        verified?.let { return it }
        val json = try {
            if (file(c).exists()) file(c).readText()
            else c.assets.open(VERIFIED_FILE).bufferedReader().use { it.readText() }
        } catch (e: Exception) { null }
        val (ver, map) = try { json?.let { parseVerified(it) } ?: ("" to emptyMap()) }
                         catch (e: Exception) { "" to emptyMap() }
        verifiedVersion = ver
        verified = map
        return map
    }

    fun verifiedInfo(c: Context): String {
        val n = verifiedList(c).size
        return "$n reviewed entries" + (if (verifiedVersion.isNotBlank()) " (list of $verifiedVersion)" else "")
    }

    /** Downloads the newest reviewed list from GitHub (at most every 6 hours unless [force]). */
    fun refreshVerified(c: Context, force: Boolean = false): String {
        if (VERIFIED_LIST_URL.isBlank()) return "Reviewed list: using the copy inside the app (GitHub link not set)."
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!force && System.currentTimeMillis() - prefs.getLong("verified_at", 0) < VERIFIED_REFRESH_MS)
            return "Reviewed list is up to date: " + verifiedInfo(c)
        return try {
            val json = http("GET", "$VERIFIED_LIST_URL?t=${System.currentTimeMillis() / 60000}")
            val (ver, map) = parseVerified(json)       // check it is valid before saving
            file(c).writeText(json)
            verified = map
            verifiedVersion = ver
            prefs.edit().putLong("verified_at", System.currentTimeMillis()).apply()
            "✅ Reviewed list updated: " + verifiedInfo(c)
        } catch (e: Exception) {
            "⚠️ Couldn't download the reviewed list (${e.message}). Using " + verifiedInfo(c)
        }
    }

    // ------------------------------------------------------------------ live reports (Firebase)

    private val cache = ConcurrentHashMap<String, Pair<Long, Verdict>>()

    /** Instant answer without internet: reviewed list + recently fetched live counts. Safe on the main thread. */
    fun cachedVerdict(c: Context, type: String, value: String): Verdict? {
        val id = idFor(type, value)
        if (id.isBlank()) return null
        val v = verifiedList(c)[id]
        val live = cache[id]?.second
        if (v == null && live == null) return null
        return Verdict(live?.scam ?: 0, live?.wrong ?: 0, v, live?.online ?: false)
    }

    /** Full check (network). */
    fun lookup(c: Context, type: String, value: String, fresh: Boolean = false): Verdict? {
        val id = idFor(type, value)
        if (id.isBlank()) return null
        val v = verifiedList(c)[id]
        if (!liveEnabled) return Verdict(0, 0, v, false)
        cache[id]?.let { (t, verdict) ->
            if (!fresh && System.currentTimeMillis() - t < CACHE_MS) return verdict.copy(verified = v)
        }
        return try {
            val body = http("GET", "$FIREBASE_DB_URL/reports/$id.json")
            var scam = 0
            var wrong = 0
            if (body.trim() != "null") {
                val o = JSONObject(body)
                scam = o.optJSONObject("scam")?.length() ?: 0
                wrong = o.optJSONObject("wrong")?.length() ?: 0
            }
            Verdict(scam, wrong, v, true).also { cache[id] = System.currentTimeMillis() to it }
        } catch (e: Exception) {
            Verdict(0, 0, v, false)
        }
    }

    /** Plain-language lines for a verdict. */
    fun describe(v: Verdict?, what: String): List<String> {
        if (v == null) return emptyList()
        val out = ArrayList<String>()
        v.verified?.let {
            out += "🚫 On ScamShield's REVIEWED scam list: ${it.label}" + (if (it.note.isNotBlank()) " – ${it.note}" else "")
        }
        when {
            !v.online && v.verified == null ->
                out += if (liveEnabled) "👥 Community reports: couldn't connect right now."
                       else "👥 Community reports: not set up yet (see community/README.md)."
            !v.online -> {}
            v.flagged && v.verified == null ->
                out += "👥 Reported as a scam by ${v.scam} ScamShield users" +
                    (if (v.wrong > 0) " (${v.wrong} said it is not)" else "") + ". Be very careful with $what."
            v.scam > 0 && v.scam < THRESHOLD ->
                out += "👥 ${v.scam} user report(s) so far – not enough to confirm (needs $THRESHOLD different users)."
            v.wrong > 0 && v.scam <= 2 * v.wrong ->
                out += "👥 ${v.scam} scam report(s), ${v.wrong} user(s) said it is NOT a scam – unclear, verify yourself."
            v.scam == 0 && v.verified == null -> out += "👥 No community reports for $what yet."
        }
        return out
    }

    fun describe(c: Context, type: String, value: String): List<String> =
        describe(lookup(c, type, value), label(type))

    private fun label(type: String) = when (type) {
        "number" -> "this number"; "sebi" -> "this SEBI number"; "rera" -> "this RERA number"; else -> "this company"
    }

    /**
     * Adds this phone's vote. [notScam] = true for the "Not a scam" button (it also removes this phone's
     * scam vote, and the other way round), so each phone counts once.
     */
    fun report(c: Context, type: String, value: String, notScam: Boolean = false): String {
        if (!liveEnabled) return "Community reports are not set up yet – add your Firebase details in CommunityList.kt."
        val id = idFor(type, value)
        if (id.isBlank()) return "Nothing to report – type a number or name first."
        return try {
            val (token, uid) = auth(c)
            val q = "?auth=$token"
            // Created once; the security rules refuse later overwrites, so a failure here is normal.
            tryHttp("PUT", "$FIREBASE_DB_URL/reports/$id/type.json$q", JSONObject.quote(type))
            tryHttp("PUT", "$FIREBASE_DB_URL/values/$id.json$q", JSONObject.quote(value.trim().take(80)))
            val (add, remove) = if (notScam) "wrong" to "scam" else "scam" to "wrong"
            http("PUT", "$FIREBASE_DB_URL/reports/$id/$add/$uid.json$q", "{\".sv\":\"timestamp\"}")
            tryHttp("DELETE", "$FIREBASE_DB_URL/reports/$id/$remove/$uid.json$q")
            val v = lookup(c, type, value, fresh = true)
            (if (notScam) "✅ Thanks – your \"not a scam\" vote was added. " else "✅ Thanks – your report was shared with all ScamShield users. ") +
                (v?.let { "Now: ${it.scam} scam report(s), ${it.wrong} \"not a scam\" vote(s)." } ?: "")
        } catch (e: Exception) {
            "⚠️ Couldn't send the report (${e.message}). Check the internet and the Firebase setup."
        }
    }

    // ------------------------------------------------------------------ anonymous sign-in

    /** Anonymous Firebase account for this install: returns (ID token, user ID). */
    private fun auth(c: Context): Pair<String, String> {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val token = p.getString("id_token", "") ?: ""
        val uid = p.getString("uid", "") ?: ""
        if (token.isNotBlank() && System.currentTimeMillis() < p.getLong("expires", 0)) return token to uid
        val refresh = p.getString("refresh_token", "") ?: ""
        val o = if (refresh.isNotBlank()) {
            JSONObject(http("POST", "https://securetoken.googleapis.com/v1/token?key=$FIREBASE_API_KEY",
                "grant_type=refresh_token&refresh_token=$refresh", form = true)).let {
                JSONObject().put("idToken", it.getString("id_token")).put("refreshToken", it.getString("refresh_token"))
                    .put("localId", it.getString("user_id")).put("expiresIn", it.optString("expires_in", "3600"))
            }
        } else {
            JSONObject(http("POST", "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$FIREBASE_API_KEY",
                "{\"returnSecureToken\":true}"))
        }
        val newToken = o.getString("idToken")
        val newUid = o.getString("localId")
        val seconds = o.optString("expiresIn", "3600").toLongOrNull() ?: 3600
        p.edit().putString("id_token", newToken).putString("uid", newUid)
            .putString("refresh_token", o.getString("refreshToken"))
            .putLong("expires", System.currentTimeMillis() + (seconds - 120) * 1000).apply()
        return newToken to newUid
    }

    // ------------------------------------------------------------------ HTTP

    private fun tryHttp(method: String, url: String, body: String? = null) {
        try { http(method, url, body) } catch (e: Exception) { /* expected for write-once fields */ }
    }

    private fun http(method: String, url: String, body: String? = null, form: Boolean = false): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type",
                    if (form) "application/x-www-form-urlencoded" else "application/json")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
