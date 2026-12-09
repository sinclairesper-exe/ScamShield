package com.example.scamshield

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.os.Build
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Scam radar – local scam trends from the news.
 *
 *  1. COLLECT  every ~2 h (TrendJobService): Google News RSS searches for the user's city, state and
 *              India (newspapers, TV channel sites, police / I4C / RBI items all show up there).
 *              Offline sample stories are bundled so the radar always works without internet.
 *  2. TAG      each story on the phone: scam kind, city, state, money lost, number of victims,
 *              targets elderly, impersonates police/CBI/RBI, on TV, official advisory, new method.
 *  3. DEDUPE   the same incident reported by many outlets becomes ONE incident (more sources).
 *  4. SCORE    a separate 0–99 "trend threat score" per scam kind at city / state / India level
 *              (TrendScorer: AI base → red flags → boosts), including how risky the matching
 *              calls / messages of app users nearby were.
 *  5. ALERT    calmly, at most once per scam (re-alert only if the level rises) – TrendAlerts.
 */

// ------------------------------------------------------------------------------------------------
// Data
// ------------------------------------------------------------------------------------------------

data class NewsSource(val name: String, val url: String, val tv: Boolean, val official: Boolean)

class Incident(
    val id: String,
    var kind: String,
    var title: String,
    var city: String,
    var state: String,
    var firstSeen: Long,
    var lastUpdate: Long,
    var victims: Int,
    var victimsYesterday: Int,
    var totalLoss: Long,
    var maxSingleLoss: Long,
    var targetsVulnerable: Boolean,
    var impersonates: Boolean,
    var famousVictim: Boolean,
    var newMethod: Boolean,
    var officialAdvisory: Boolean,
    var trick: String,
    val sources: MutableList<NewsSource> = mutableListOf(),
    val headlines: MutableList<String> = mutableListOf(),
    var sample: Boolean = false,
) {
    val onTv get() = sources.any { it.tv }

    fun toJson() = JSONObject().apply {
        put("id", id); put("kind", kind); put("title", title); put("city", city); put("state", state)
        put("firstSeen", firstSeen); put("lastUpdate", lastUpdate); put("victims", victims)
        put("victimsYesterday", victimsYesterday); put("totalLoss", totalLoss); put("maxSingleLoss", maxSingleLoss)
        put("vulnerable", targetsVulnerable); put("impersonates", impersonates); put("famous", famousVictim)
        put("newMethod", newMethod); put("official", officialAdvisory); put("trick", trick)
        put("headlines", JSONArray(headlines))
        put("sources", JSONArray(sources.map {
            JSONObject().put("name", it.name).put("url", it.url).put("tv", it.tv).put("official", it.official)
        }))
    }

    companion object {
        fun fromJson(o: JSONObject, now: Long = System.currentTimeMillis()): Incident {
            // sample files give ages in hours instead of timestamps
            val first = if (o.has("ageHours")) now - (o.getDouble("ageHours") * 3_600_000).toLong() else o.optLong("firstSeen", now)
            val last = if (o.has("updatedHoursAgo")) now - (o.getDouble("updatedHoursAgo") * 3_600_000).toLong() else o.optLong("lastUpdate", first)
            val src = o.optJSONArray("sources") ?: JSONArray()
            val heads = o.optJSONArray("headlines") ?: JSONArray()
            return Incident(
                o.getString("id"), o.getString("kind"), o.getString("title"), o.optString("city"), o.optString("state"),
                first, last, o.optInt("victims", 1), o.optInt("victimsYesterday", 0),
                o.optLong("totalLoss"), o.optLong("maxSingleLoss"), o.optBoolean("vulnerable"), o.optBoolean("impersonates"),
                o.optBoolean("famous"), o.optBoolean("newMethod"), o.optBoolean("official"), o.optString("trick"),
                MutableList(src.length()) { i ->
                    val s = src.getJSONObject(i)
                    NewsSource(s.getString("name"), s.optString("url"), s.optBoolean("tv"), s.optBoolean("official"))
                },
                MutableList(heads.length()) { heads.getString(it) }.ifEmpty { mutableListOf(o.getString("title")) },
            )
        }
    }
}

/** Matching calls / messages that ScamShield users got (risk score from the call/message model). */
data class UserSignal(val kind: String, val city: String, val state: String, val users: Int,
                      val avgScore: Int, val highRisk: Int, val lastAt: Long)

enum class Scope(val mult: Int, val label: String) { CITY(1, "City"), STATE(3, "State"), INDIA(10, "India") }

/**
 * [color] = the badge background, [textColor] = the text on it (both checked for contrast ≥ 4.5 : 1 in the unit tests).
 * The badge always carries the level WORD too, so colour is never the only cue.
 */
enum class TrendLevel(val rank: Int, val label: String, val color: Int, val textColor: Int = 0xFFFFFFFF.toInt()) {
    LOW(0, "Low", 0xFF2E7D32.toInt()),                                    // green
    MEDIUM(1, "Medium", 0xFFF9A825.toInt(), 0xFF212121.toInt()),          // amber, dark text
    HIGH(2, "High", 0xFFEF6C00.toInt(), 0xFF212121.toInt()),              // orange, dark text
    CRITICAL(3, "Critical", 0xFFC62828.toInt());                          // red

    companion object {
        fun of(score: Int) = when {
            score >= 85 -> CRITICAL
            score >= 70 -> HIGH
            score >= 40 -> MEDIUM
            else -> LOW
        }
    }
}

const val NEW_SCAM_WINDOW_MS = 48 * 3_600_000L

/**
 * A scam the news calls new, or an unknown kind with at least one report from the last 2 days.
 *
 * Every unknown story shares one card. Version 0.2 marked the whole card new by setting
 * [Incident.newMethod] for every [TrendCatalog.OTHER] story, which also added score points and a
 * TV signal, so ordinary fraud stayed "new" for as long as the radar kept it. Version 0.4 stopped
 * that. Version 0.5 added this 2-day window but judged the card by its oldest report, so one older
 * ordinary story hid a fresh new scam and the card stopped appearing. A report counts on its own:
 * an old unknown story by itself is not new, and a known kind is not new unless the news says so.
 */
fun isNewScam(incidents: List<Incident>, kind: ScamKind, now: Long): Boolean {
    if (incidents.any { it.newMethod }) return true
    if (kind.id != TrendCatalog.OTHER.id) return false
    return incidents.any { now - it.firstSeen < NEW_SCAM_WINDOW_MS }
}

/** One scam kind in one area (e.g. "fake KYC calls in Pune") = all its incidents + user signals. */
class Trend(val kind: ScamKind, val scope: Scope, val area: String,
            val incidents: List<Incident>, val signals: List<UserSignal>) {
    val newsVictims get() = incidents.sumOf { it.victims }
    val userHighRisk get() = signals.sumOf { it.highRisk }
    val victims get() = newsVictims + userHighRisk
    val victimsYesterday get() = incidents.sumOf { it.victimsYesterday }
    val totalLoss get() = incidents.sumOf { it.totalLoss }
    val maxSingleLoss get() = incidents.maxOfOrNull { it.maxSingleLoss } ?: 0
    val cities get() = incidents.map { it.city }.filter { it.isNotBlank() }.toSet()
    val sources get() = incidents.flatMap { it.sources }.distinctBy { it.name + it.url }
    val firstSeen get() = incidents.minOfOrNull { it.firstSeen } ?: System.currentTimeMillis()
    val lastActivity get() = maxOf(incidents.maxOfOrNull { it.lastUpdate } ?: 0, signals.maxOfOrNull { it.lastAt } ?: 0)
    val text get() = incidents.sortedByDescending { it.victims }.take(5).flatMap { it.headlines.take(2) }.joinToString(". ")
    val sample get() = incidents.all { it.sample }
    /** A scam the news itself calls new, or an unknown kind with a report in the last 2 days. */
    val isNew get() = isNewScam(incidents, kind, System.currentTimeMillis())
    lateinit var score: TrendScore
}

data class TrendScore(val score: Int, val level: TrendLevel, val why: List<String>, val steps: List<String>, val usedAi: Boolean)

// ------------------------------------------------------------------------------------------------
// Places: city → state table (nearest-city fallback when the phone can't name the city)
// ------------------------------------------------------------------------------------------------

object Places {
    data class City(val name: String, val state: String, val lat: Double, val lon: Double, val alt: List<String> = emptyList())

    val cities = listOf(
        City("Mumbai", "Maharashtra", 19.07, 72.88, listOf("मुंबई", "bombay")),
        City("Navi Mumbai", "Maharashtra", 19.03, 73.03, listOf("नवी मुंबई")),
        City("Thane", "Maharashtra", 19.22, 72.98, listOf("ठाणे")),
        City("Pune", "Maharashtra", 18.52, 73.86, listOf("पुणे", "pimpri", "chinchwad", "wakad", "hinjewadi", "hinjawadi", "kothrud", "hadapsar")),
        City("Nagpur", "Maharashtra", 21.15, 79.09, listOf("नागपुर")),
        City("Nashik", "Maharashtra", 20.00, 73.79, listOf("नाशिक")),
        City("Aurangabad", "Maharashtra", 19.88, 75.34, listOf("chhatrapati sambhajinagar", "संभाजीनगर")),
        City("Kolhapur", "Maharashtra", 16.70, 74.24, listOf("कोल्हापुर")),
        City("Delhi", "Delhi", 28.61, 77.21, listOf("दिल्ली", "new delhi")),
        City("Noida", "Uttar Pradesh", 28.54, 77.39, listOf("नोएडा", "greater noida")),
        City("Ghaziabad", "Uttar Pradesh", 28.67, 77.45, listOf("गाजियाबाद")),
        City("Lucknow", "Uttar Pradesh", 26.85, 80.95, listOf("लखनऊ")),
        City("Kanpur", "Uttar Pradesh", 26.45, 80.33, listOf("कानपुर")),
        City("Varanasi", "Uttar Pradesh", 25.32, 82.97, listOf("वाराणसी")),
        City("Gurugram", "Haryana", 28.46, 77.03, listOf("gurgaon", "गुरुग्राम")),
        City("Faridabad", "Haryana", 28.41, 77.32, listOf("फरीदाबाद")),
        City("Chandigarh", "Chandigarh", 30.73, 76.78, listOf("चंडीगढ़")),
        City("Jaipur", "Rajasthan", 26.91, 75.79, listOf("जयपुर")),
        City("Ahmedabad", "Gujarat", 23.02, 72.57, listOf("अहमदाबाद")),
        City("Surat", "Gujarat", 21.17, 72.83, listOf("सूरत")),
        City("Vadodara", "Gujarat", 22.31, 73.18, listOf("वडोदरा", "baroda")),
        City("Indore", "Madhya Pradesh", 22.72, 75.86, listOf("इंदौर")),
        City("Bhopal", "Madhya Pradesh", 23.26, 77.41, listOf("भोपाल")),
        City("Patna", "Bihar", 25.59, 85.14, listOf("पटना")),
        City("Kolkata", "West Bengal", 22.57, 88.36, listOf("कोलकाता", "calcutta")),
        City("Bengaluru", "Karnataka", 12.97, 77.59, listOf("bangalore", "बेंगलुरु")),
        City("Mysuru", "Karnataka", 12.30, 76.64, listOf("mysore")),
        City("Hyderabad", "Telangana", 17.39, 78.49, listOf("हैदराबाद", "cyberabad", "secunderabad")),
        City("Chennai", "Tamil Nadu", 13.08, 80.27, listOf("चेन्नई", "madras")),
        City("Coimbatore", "Tamil Nadu", 11.02, 76.96),
        City("Kochi", "Kerala", 9.93, 76.27, listOf("cochin", "ernakulam")),
        City("Thiruvananthapuram", "Kerala", 8.52, 76.94, listOf("trivandrum")),
        City("Visakhapatnam", "Andhra Pradesh", 17.69, 83.22, listOf("vizag")),
        City("Bhubaneswar", "Odisha", 20.30, 85.82),
        City("Guwahati", "Assam", 26.14, 91.74),
        City("Ranchi", "Jharkhand", 23.34, 85.31, listOf("रांची")),
        City("Raipur", "Chhattisgarh", 21.25, 81.63, listOf("रायपुर")),
        City("Dehradun", "Uttarakhand", 30.32, 78.03, listOf("देहरादून")),
        City("Ludhiana", "Punjab", 30.90, 75.86),
        City("Goa", "Goa", 15.49, 73.83, listOf("panaji", "panjim")),
        City("Saharanpur", "Uttar Pradesh", 29.97, 77.55, listOf("सहारनपुर")),
        City("Meerut", "Uttar Pradesh", 28.98, 77.71, listOf("मेरठ")),
        City("Agra", "Uttar Pradesh", 27.18, 78.01, listOf("आगरा")),
        City("Prayagraj", "Uttar Pradesh", 25.44, 81.85, listOf("allahabad", "प्रयागराज")),
        City("Bareilly", "Uttar Pradesh", 28.37, 79.43, listOf("बरेली")),
        City("Gorakhpur", "Uttar Pradesh", 26.76, 83.37, listOf("गोरखपुर")),
        City("Gandhinagar", "Gujarat", 23.22, 72.65, listOf("गांधीनगर")),
        City("Rajkot", "Gujarat", 22.30, 70.80, listOf("राजकोट")),
        City("Belagavi", "Karnataka", 15.85, 74.50, listOf("belgaum")),
        City("Hubballi", "Karnataka", 15.36, 75.12, listOf("hubli")),
        City("Mangaluru", "Karnataka", 12.91, 74.86, listOf("mangalore")),
        City("Solapur", "Maharashtra", 17.66, 75.91, listOf("सोलापुर")),
        City("Sangli", "Maharashtra", 16.85, 74.56, listOf("सांगली")),
        City("Jodhpur", "Rajasthan", 26.24, 73.02, listOf("जोधपुर")),
        City("Udaipur", "Rajasthan", 24.59, 73.71, listOf("उदयपुर")),
        City("Kota", "Rajasthan", 25.18, 75.84, listOf("कोटा")),
        City("Jabalpur", "Madhya Pradesh", 23.18, 79.95, listOf("जबलपुर")),
        City("Gwalior", "Madhya Pradesh", 26.22, 78.18, listOf("ग्वालियर")),
        City("Madurai", "Tamil Nadu", 9.93, 78.12),
        City("Tiruchirappalli", "Tamil Nadu", 10.79, 78.70, listOf("trichy")),
        City("Vijayawada", "Andhra Pradesh", 16.51, 80.65),
        City("Tirupati", "Andhra Pradesh", 13.63, 79.42),
        City("Warangal", "Telangana", 17.97, 79.60),
        City("Kozhikode", "Kerala", 11.26, 75.78, listOf("calicut")),
        City("Amritsar", "Punjab", 31.63, 74.87, listOf("अमृतसर")),
        City("Jalandhar", "Punjab", 31.33, 75.58),
        City("Cuttack", "Odisha", 20.46, 85.88),
        City("Jamshedpur", "Jharkhand", 22.80, 86.20),
        City("Srinagar", "Jammu and Kashmir", 34.08, 74.80, listOf("श्रीनगर")),
        City("Jammu", "Jammu and Kashmir", 32.73, 74.86, listOf("जम्मू")),
        City("Shimla", "Himachal Pradesh", 31.10, 77.17),
        City("Siliguri", "West Bengal", 26.72, 88.43),
    )
    /** Every state / union territory (a story names a state even when its city is not in the table above). */
    private val stateNames = mapOf(
        "Andhra Pradesh" to listOf("आंध्र प्रदेश"), "Assam" to listOf("असम"), "Bihar" to listOf("बिहार"), "Chhattisgarh" to listOf("छत्तीसगढ़"),
        "Goa" to emptyList(), "Gujarat" to listOf("गुजरात"), "Haryana" to listOf("हरियाणा"), "Himachal Pradesh" to listOf("हिमाचल"),
        "Jharkhand" to listOf("झारखंड"), "Karnataka" to listOf("कर्नाटक"), "Kerala" to listOf("केरल"), "Madhya Pradesh" to listOf("मध्य प्रदेश", "मध्यप्रदेश"),
        "Maharashtra" to listOf("महाराष्ट्र"), "Odisha" to listOf("ओडिशा", "orissa"), "Punjab" to listOf("पंजाब"), "Rajasthan" to listOf("राजस्थान"),
        "Tamil Nadu" to listOf("तमिलनाडु"), "Telangana" to listOf("तेलंगाना"), "Uttar Pradesh" to listOf("उत्तर प्रदेश", "उत्तरप्रदेश"),
        "Uttarakhand" to listOf("उत्तराखंड"), "West Bengal" to listOf("पश्चिम बंगाल"), "Delhi" to listOf("दिल्ली"), "Chandigarh" to listOf("चंडीगढ़"),
        "Jammu and Kashmir" to listOf("जम्मू-कश्मीर", "जम्मू कश्मीर", "j&k"),
    )
    val states = (cities.map { it.state } + stateNames.keys).distinct()

    fun nearest(lat: Double, lon: Double): City = cities.minBy {
        val dx = (it.lon - lon) * cos(Math.toRadians(lat)); val dy = it.lat - lat
        dx * dx + dy * dy
    }

    fun stateOf(city: String) = cities.firstOrNull { it.name.equals(city, true) }?.state.orEmpty()

    private fun cityAt(text: String): Pair<City, Int>? = cities.mapNotNull { c ->
        val at = (listOf(c.name) + c.alt).mapNotNull { name ->
            if (name.first().code < 128) Regex("\\b${Regex.escape(name)}\\b", RegexOption.IGNORE_CASE).find(text)?.range?.first
            else text.indexOf(name).takeIf { it >= 0 }   // Devanagari: no word boundaries
        }.minOrNull()
        at?.let { c to it }
    }.minByOrNull { it.second }

    private fun stateAt(text: String): Pair<String, Int>? = states.mapNotNull { st ->
        (listOf(st) + stateNames[st].orEmpty()).mapNotNull { n ->
            if (n.first().code < 128) Regex("\\b${Regex.escape(n)}\\b", RegexOption.IGNORE_CASE).find(text)?.range?.first
            else text.indexOf(n).takeIf { it >= 0 }
        }.minOrNull()?.let { st to it }
    }.minByOrNull { it.second }

    /** The city named FIRST in the text (a headline names its own city first: "Pune man … by Mumbai caller"). */
    fun findCity(text: String): City? = cityAt(text)?.first

    fun findState(text: String): String? = stateAt(text)?.first

    /**
     * Where a story happened: (city, state). A state named before the city, when the city is in another state
     * ("Odisha police arrest 3 in Delhi"), wins and the city stays unknown.
     */
    fun locate(text: String): Pair<City?, String?> {
        val c = cityAt(text); val st = stateAt(text)
        return when {
            c != null && (st == null || st.first == c.first.state || c.second <= st.second) -> c.first to c.first.state
            st != null -> null to st.first
            else -> null to null
        }
    }

    /** Another city in the same state (for the offline samples' "elsewhere in your state" story). */
    fun neighbour(city: String, state: String) = cities.firstOrNull { it.state == state && it.name != city }?.name ?: city
}

// ------------------------------------------------------------------------------------------------
// Tagging a news story (on the phone, no server)
// ------------------------------------------------------------------------------------------------

object NewsTagger {
    private val TV = listOf("ndtv", "aaj tak", "aajtak", "abp", "india today", "zee", "republic", "tv9", "news18", "times now",
        "cnn", "wion", "mirror now", "news nation", "india tv", "abp majha", "tv9 marathi", "lokmat news18", "saam tv", "dd news",
        "jai maharashtra", "news24", "bharat24", "youtube")
    private val OFFICIAL = listOf("pib", "press information bureau", "rbi", "reserve bank", "police", "i4c", "cybercrime.gov.in",
        "ministry of home", "cert-in", "sebi", "dot", "sanchar saathi")
    private fun r(s: String) = Regex(s, RegexOption.IGNORE_CASE)

    /** Does the outlet's name contain one of [names]? Short names (zee, rbi, dot…) must be whole words, so "Hyderabad" is not RBI. */
    private fun named(source: String, names: List<String>) = names.any { n ->
        if (n.length > 4) source.contains(n, true) else Regex("\\b${Regex.escape(n)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(source)
    }

    private val money = r("(?:rs\\.?|₹|inr|rupees)\\s*([\\d,]+(?:\\.\\d+)?)\\s*(lakh|lakhs|lac|crore|crores|cr|l)?\\b|([\\d.]+)\\s*(lakh|lakhs|lac|crore|crores|cr|लाख|करोड़)")
    private val victimsRe = r("(\\d[\\d,]*)\\s+(?:[\\p{L}'’-]+\\s+){0,2}?(?:people|persons|victims|residents|citizens|senior citizens|students|women|men|investors|users|customers|complaints|cases|लोगों|लोग|logon|log)")
    private val vulnerable = r("senior citizen|elderly|retired|pensioner|सेवानिवृत्त|रिटायर्ड|\\b[6-9]\\d[- ]year[- ]old|student|women|woman|homemaker|बुज़ुर्ग|बुजुर्ग|छात्र|महिला")
    private val famous = r("\\b(actor|actress|cricketer|mla|mp|minister|celebrity|former judge|singer|ias officer)\\b")
    private val advisory = r("advisory|warns|warning|alert issued|cautions|beware|चेतावनी|सावधान|अलर्ट")
    private val newMethod = r("new (trick|modus operandi|method|type|scam)|novel|first[- ]of[- ]its[- ]kind|नया तरीका|नए तरीके|naya tarika")
    private val scamWord = r("scam|fraud|dupe[ds]?\\b|duping|cheat|con(ned)?\\b|swindl|thug|phishing|extort|sextortion|honey ?trap|impersonat|posing as|digital(ly)? arrest|fake(?! news)|cyber ?(crime|criminal|slavery)|\\blos(e|es|t|ing)\\b.{0,30}(rs\\.?|₹|lakh|crore|money)|ठगी|धोखाधड़ी|ठग|झांसा|साइबर अपराध|डिजिटल अरेस्ट|गंवा|thagi")
    /** Victim verbs and family stems the old list missed. Precision is the model's job, and the threat gate's. */
    private val scamStem = r("हड़प|लूट|फँस|फंस|चूना|शिकार|डूब|उड़ा|\\btheg\\b|\\bthag\\b|ganwaye|ganvaye|\\bganwa\\w*|hadap|doob\\w*|\\bjhansa\\b|\\blure\\b|paise gaye|\\bgayab\\b|saaf kar|uda li|vanish(?:es|ed)?|fleeced|siphon|morphed|blackmail|ओटीपी|\\botp\\b|केवाईसी|\\bkyc\\b|सिम\\s*बंद|\\bsim\\b.{0,30}\\b(?:block|band|swap)|sim swap|सिम स्वैप|एनीडेस्क|\\banydesk\\b|सेक्सटॉर्शन|क्यूआर|लोन\\s*ऐप|loan\\s*app|सट्ट|\\bsatta\\b|\\bbharti\\b|मैट्रिमोनि|deepfake|डीपफेक|part[- ]?time|पार्ट\\s*टाइम|भर्ती|हैक|\\bhack(?:ed|ing)?\\b|फर्जी|नकली|वर्चुअल अरेस्ट|virtual arrest|voice clone|cloned voice|nakli awaz|banawati awaz|नकली आवाज|customer care|कस्टमर केयर|\\bhelpdesk\\b|care team|wedding card|शादी का कार्ड|shaadi card|\\bapk\\b|swap(?:ped)?(?:\\s+\\w+){0,4}\\s+sim\\b|taken[- ]over chat|\\blure[ds]?\\b|\\bnakli\\b|gawaye|kat gaye|kat gayi|swaha|\\bkbc\\b|lottery|sextort\\w*|income-?tax|whatsapp|telegram|chit fund|screen[- ]?share|customs|कस्टम्स|parcel|पार्सल|survey link|fill(?: the)? survey|rating task|review task|trading app|ट्रेडिंग ऐप|bonus call|\\bbima\\b|सर्वेक्षण|still out.{0,30}(?:rs\\.?|₹|lakhs?|money)|अब भी बाहर|ab bhi.{0,20}bahar")
    private val foreignMoney = r("[$£€]|\\busd\\b|\\bdollars?\\b")
    private val indian = r("\\b(india|indian|rs\\.?|inr|lakh|crore)\\b|₹")

    private const val MAX_SINGLE_LOSS = 500_000_000L
    private val notALoss = r("(recover|refund|freez|froze|seiz|return|restor|save|block|rescue|वापस|बरामद|जब्त)\\w*\\W+(?:\\w+\\W+){0,2}$")

    /** Every rupee amount in the text, except money that was recovered / refunded / frozen / seized (that is not the loss). */
    fun rupees(text: String): List<Long> = money.findAll(text).filter { !notALoss.containsMatchIn(text.substring(maxOf(0, it.range.first - 30), it.range.first)) }.mapNotNull { m ->
        val num = (m.groupValues[1].ifBlank { m.groupValues[3] }).replace(",", "").toDoubleOrNull() ?: return@mapNotNull null
        val unit = (m.groupValues[2].ifBlank { m.groupValues[4] }).lowercase()
        val mult = when {
            unit.startsWith("cr") || unit == "करोड़" -> 1e7
            unit.startsWith("l") || unit == "लाख" -> 1e5
            else -> 1.0
        }
        (num * mult).toLong().takeIf { it in 100 until MAX_SINGLE_LOSS }   // ₹50 crore+ in one headline is a statistic ("Telangana lost ₹50 crore"), not a victim
    }.toList()

    private val rescued = r("rescu|freed|released|trafficked|मुक्त|रेस्क्यू|बचाए")

    fun victims(text: String): Int = if (rescued.containsMatchIn(text)) 1 else victimsRe.findAll(text)
        .mapNotNull { it.groupValues[1].replace(",", "").toIntOrNull() }.filter { it in 1..100000 }.maxOrNull() ?: 1

    /**
     * A story the radar should even look at. Victim verbs and the main scam-family stems pass.
     * A foreign-money story with no India cue still does not. Arrest, investment or OTP by
     * themselves are not in this list; a real loss verb or a family stem is.
     */
    fun isScamStory(text: String) =
        (scamWord.containsMatchIn(text) || scamStem.containsMatchIn(text)) &&
            !(foreignMoney.containsMatchIn(text) && !indian.containsMatchIn(text))

    fun tag(title: String, desc: String, source: String, link: String, now: Long, fallbackCity: String, fallbackState: String): Incident {
        val text = "$title. $desc"
        val kind = TrendCatalog.classify(text)
        val (city, state) = Places.locate(text)
        val amounts = rupees(text)
        val src = NewsSource(source, link, named(source, TV), named(source, OFFICIAL))
        return Incident(
            id = "n" + (kind.id + (city?.name ?: "") + title.lowercase().take(60)).hashCode().toUInt().toString(16),
            kind = kind.id, title = title,
            city = city?.name ?: "",
            state = state ?: "",
            firstSeen = now, lastUpdate = now,
            victims = victims(text), victimsYesterday = 0,
            totalLoss = amounts.maxOrNull() ?: 0, maxSingleLoss = amounts.maxOrNull() ?: 0,   // a headline gives one loss figure: never add them up
            targetsVulnerable = vulnerable.containsMatchIn(text),
            impersonates = kind == TrendCatalog.DIGITAL_ARREST || Regex("posing as|fake (cbi|police|rbi)|खुद को .{0,25}(अधिकारी|पुलिस|सीबीआई)", RegexOption.IGNORE_CASE).containsMatchIn(text),
            famousVictim = famous.containsMatchIn(text),
            newMethod = newMethod.containsMatchIn(text),   // score and the TV signal only when the story says so. An unknown kind is a new-scam card via isNewScam, and only while a report is under 48 hours old.
            officialAdvisory = src.official || advisory.containsMatchIn(text),
            trick = desc.take(220).ifBlank { title },
            sources = mutableListOf(src), headlines = mutableListOf(title),
        ).also { if (it.city.isBlank() && fallbackCity.isNotBlank() && text.contains(fallbackCity, true)) { it.city = fallbackCity; it.state = fallbackState } }
    }

    private val generic = setOf("scam", "fraud", "loses", "lose", "lakh", "lakhs", "crore", "crores", "digital", "arrest", "arrested", "cyber",
        "fake", "duped", "cheated", "from", "with", "after", "police", "online", "rupees", "money", "case", "held", "gets", "says")

    private fun devanagari(s: String) = s.any { it in '\u0900'..'\u097F' }

    /**
     * Same incident in many outlets → one incident. Same scam kind (an unknown "other" fits any), compatible city
     * (equal, or one unknown), and then: same link, or the headlines share 3+ rare words, or the same rupee
     * amount (±3 %) with at least a few shared words – or in another script (Hindi vs English share no words).
     */
    fun sameIncident(a: Incident, b: Incident): Boolean {
        if (a.kind != b.kind && a.kind != TrendCatalog.OTHER.id && b.kind != TrendCatalog.OTHER.id) return false
        if (a.city.isNotBlank() && b.city.isNotBlank() && !a.city.equals(b.city, true)) return false
        if (a.sources.any { s -> b.sources.any { it.url.isNotBlank() && it.url == s.url } }) return true
        fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}\\u0900-\\u097F]+")).filter { it.length > 3 && it !in generic }.toSet()
        val wa = words(a.title); val wb = words(b.title)
        val jac = if (wa.isEmpty() || wb.isEmpty()) 0.0 else (wa intersect wb).size.toDouble() / (wa union wb).size
        val ma = a.maxSingleLoss; val mb = b.maxSingleLoss
        val sameMoney = ma >= 100_000 && mb >= 100_000 && Math.abs(ma - mb) <= 0.03 * maxOf(ma, mb)
        val crossScript = devanagari(a.title) != devanagari(b.title)
        if (ma >= 100_000 && mb >= 100_000 && !sameMoney) return false     // two different losses are two different victims
        val shared = (wa intersect wb).size
        return (shared >= 3 && jac >= 0.35) || (sameMoney && (jac >= 0.12 || crossScript))
    }
}

// ------------------------------------------------------------------------------------------------
// Trend threat score (0–99), separate from the call/message scam-risk score
// ------------------------------------------------------------------------------------------------

object TrendScorer {
    private var model: ScamModel? = null

    fun init(c: Context) {
        if (model != null) return
        model = try { ScamModel.load(c.applicationContext, "trend_model.json") } catch (e: Exception) { null }
    }

    /** For JVM tests, which cannot read the app's assets. */
    internal fun setModel(m: ScamModel?) { model = m }

    /** Probability (0–1) that a story is an active scam threat; 0.6 if the model is missing (keep it). */
    fun threat(text: String): Double = model?.predict(text) ?: 0.6

    /**
     * Extra points for the scam kinds that cost people in India the most (I4C 2025 loss share).
     * Investment is the top step. A single small story stays under High: the bump is at most 8,
     * and [score] does not let this step cross 85.
     */
    private fun lossSharePrior(kind: String, text: String): Pair<Int, String>? = when {
        kind == "investment" -> 8 to "Investment or trading scam — the largest share of cyber-fraud losses in India"
        creditThreat.containsMatchIn(text) -> 4 to "Credit or debit card scam"
        sextThreat.containsMatchIn(text) -> 2 to "Sextortion"
        ecomThreat.containsMatchIn(text) -> 1 to "Online shopping or fake customer-care scam"
        else -> null
    }

    private val creditThreat = Regex("credit card|debit card|क्रेडिट कार्ड|डेबिट कार्ड", RegexOption.IGNORE_CASE)
    private val sextThreat = Regex("sextortion|honey ?trap|सेक्सटॉर्शन|अश्लील वीडियो", RegexOption.IGNORE_CASE)
    private val ecomThreat = Regex("e-?commerce|\\bolx\\b|used car|online shopping|ऑनलाइन शॉपिंग|पुरानी कार", RegexOption.IGNORE_CASE)

    fun score(t: Trend): TrendScore {
        val text = t.text
        val steps = mutableListOf<String>()
        val why = mutableListOf<String>()

        // Step 2 first (it is the fallback score): red-flag rules → "Why this alert"
        var rulePoints = 0
        for (f in TrendCatalog.newsFlags) {
            val m = f.patterns.firstNotNullOfOrNull { it.find(text) } ?: continue
            rulePoints += f.points
            why += "${f.label} (\"${m.value}\")"
        }

        // Step 1: the news model says how likely this is a real incident people could fall for,
        // not an arrest roundup, a market story or an awareness camp. A sure incident starts
        // in Medium (base at most 45). High and Critical still come from the evidence below,
        // so one headline cannot become Critical on its own.
        val ai = model
        var s = if (ai != null && text.isNotBlank()) ai.predict(text).let { p -> (10 + (p - 0.5) * 70).roundToInt().coerceIn(0, 45).also { steps += "AI news model: ${(p * 100).roundToInt()}% sure → base $it" } }
                else rulePoints.coerceAtMost(60).also { steps += "Red-flag rules (AI model unavailable): $it" }
        if (ai != null && rulePoints > 0) steps += "Red flags found: ${why.size} (explain the alert, not scored)"

        fun add(points: Int, reason: String) { s += points; steps += "+$points $reason"; why += reason }
        fun atLeast(min: Int, reason: String) { if (s < min) { steps += "→ at least $min: $reason"; s = min } else steps += "✓ $reason (already ≥ $min)"; why += reason }

        // Step 3: boosts. Victim thresholds ×3 for a state, ×10 for India.
        val m = t.scope.mult
        val v = t.victims
        val people = "$v people affected" + if (t.userHighRisk > 0) " (incl. ${t.userHighRisk} risky calls/messages to app users)" else ""
        when {
            v >= 200 * m -> atLeast(85, people)
            v >= 50 * m -> { add(30, people); atLeast(70, "50+ people (×$m for ${t.scope.label.lowercase()})") }
            v >= 10 * m -> { add(20, people); atLeast(50, "10+ people (×$m for ${t.scope.label.lowercase()})") }
            v >= 3 * m -> add(10, people)
        }
        if (t.victimsYesterday > 0 && t.newsVictims >= 2 * t.victimsYesterday) add(10, "Victims doubled since yesterday (${t.victimsYesterday} → ${t.newsVictims})")
        val avgLoss = if (t.newsVictims > 0) t.totalLoss / t.newsVictims else 0
        if (avgLoss > 100_000) add(15, "Average loss above ₹1 lakh per person")
        if (t.incidents.any { it.targetsVulnerable }) add(10, "Targets elderly people, students or women")
        val needCities = when (t.scope) { Scope.CITY -> 2; Scope.STATE -> 3; Scope.INDIA -> 5 }
        if (t.cities.size >= needCities) add(10, "Seen in ${t.cities.size} cities")
        if (t.incidents.any { it.newMethod }) add(10, "New method")

        // App users nearby: how risky were the matching calls / messages they got?
        val users = t.signals.sumOf { it.users }
        if (users > 0) {
            val avg = t.signals.sumOf { it.avgScore * it.users } / users
            when {
                avg >= 85 && users >= 10 -> atLeast(85, "$users app users nearby got matching calls/messages, avg scam risk $avg%")
                avg >= 70 -> { add(20, "$users app users nearby got matching calls/messages, avg scam risk $avg%"); atLeast(70, "avg scam risk of users' calls ≥ 70%") }
                avg >= 40 -> add(10, "$users app users nearby got matching calls/messages, avg scam risk $avg%")
            }
        }

        // TV-worthy is judged on ONE incident (otherwise any big area would collect all five signals from different stories):
        // on a TV channel's news with 3+ victims, or 3 of the 5 TV signals.
        if (t.incidents.any { it.onTv && it.victims >= 3 }) atLeast(85, "On TV news with 3+ victims")
        val tvSignals = t.incidents.map { i ->
            listOfNotNull(
                "Money (₹10 lakh+ one victim / ₹1 crore+ total)".takeIf { i.maxSingleLoss >= 1_000_000 || i.totalLoss >= 10_000_000 },
                "Many (50+ in a city)".takeIf { i.victims >= 50 },
                "Mighty (pretends to be CBI / police / RBI, or a famous victim)".takeIf { i.impersonates || i.famousVictim },
                "New trick".takeIf { i.newMethod },
                "Official advisory / arrests".takeIf { i.officialAdvisory },
            )
        }.maxByOrNull { it.size } ?: emptyList()
        if (tvSignals.size >= 3) atLeast(85, "TV-worthy: ${tvSignals.size} of 5 signals – " + tvSignals.joinToString(", ") { it.substringBefore(" (") })

        // I4C 2025: investment and trading were 77% of reported cyber-fraud losses, credit-card
        // fraud 7%, sextortion 4%, online shopping 3%, digital arrest 8%. Digital arrest already
        // rises when the story names the elderly or a fake officer. This prior lifts the kinds
        // that those rules were treating like any other cyber story. It stops at 84, so it
        // cannot by itself make the level Critical.
        if (ai != null && s < 84) {
            val prior = lossSharePrior(t.kind.id, text)
            if (prior != null) {
                val bump = minOf(prior.first, 84 - s)
                if (bump > 0) add(bump, prior.second)
            }
        }

        s = s.coerceIn(0, 99)
        steps += "= $s / 99"
        return TrendScore(s, TrendLevel.of(s), why.distinct(), steps, ai != null)
    }
}

// ------------------------------------------------------------------------------------------------
// Where the user is: GPS → city/state on the phone (Geocoder, else nearest city in the table)
// ------------------------------------------------------------------------------------------------

object UserLocation {
    private const val PREFS = "scam_radar"
    fun city(c: Context) = prefs(c).getString("city", null) ?: "Pune"
    fun state(c: Context) = prefs(c).getString("state", null) ?: Places.stateOf(city(c)).ifBlank { "Maharashtra" }
    fun source(c: Context) = prefs(c).getString("loc_source", "default")!!
    fun set(c: Context, city: String, state: String, source: String) =
        prefs(c).edit().putString("city", city).putString("state", state).putString("loc_source", source).apply()

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Suppress("DEPRECATION", "MissingPermission")
    private fun freshFix(lm: android.location.LocationManager, providers: List<String>): android.location.Location? {
        if (providers.isEmpty()) return null
        val latch = java.util.concurrent.CountDownLatch(1)
        var got: android.location.Location? = null
        val l = object : android.location.LocationListener {
            override fun onLocationChanged(loc: android.location.Location) { got = loc; latch.countDown() }
            @Deprecated("old API levels need it") override fun onStatusChanged(p: String?, status: Int, extras: android.os.Bundle?) {}
            override fun onProviderEnabled(p: String) {}
            override fun onProviderDisabled(p: String) {}
        }
        try {
            providers.forEach { lm.requestSingleUpdate(it, l, android.os.Looper.getMainLooper()) }
            latch.await(12, java.util.concurrent.TimeUnit.SECONDS)
        } catch (e: Exception) { /* no fix: the caller tells the user to pick a city */ }
        finally { try { lm.removeUpdates(l) } catch (e: Exception) { } }
        return got
    }

    /** Reads the last known GPS / network fix and turns it into a city + state. Call from a background thread. */
    @Suppress("DEPRECATION", "MissingPermission")
    fun detect(c: Context): Boolean {
        val lm = c.getSystemService(android.location.LocationManager::class.java) ?: return false
        val loc = try {
            val on = lm.getProviders(true).filter { it != android.location.LocationManager.PASSIVE_PROVIDER }
            // a "last known" place older than 5 minutes (or none at all) is replaced by one fresh fix (waits up to 12 s);
            // if no fresh fix comes, the old place is better than none
            val last = on.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
            last?.takeIf { System.currentTimeMillis() - it.time < 5 * 60_000L } ?: freshFix(lm, on) ?: last
        } catch (e: SecurityException) { null } ?: return false
        var city: String? = null; var state: String? = null
        try {
            if (android.location.Geocoder.isPresent()) {
                val a = android.location.Geocoder(c, Locale.ENGLISH).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()
                state = a?.adminArea
                val name = a?.locality ?: a?.subAdminArea
                city = name?.let { n -> Places.findCity(n)?.name ?: n }
            }
        } catch (e: Exception) { /* no network for the geocoder – use the table */ }
        if (city == null || state == null) {
            val near = Places.nearest(loc.latitude, loc.longitude)
            city = city ?: near.name; state = state ?: near.state
        }
        set(c, city, state, "gps")
        return true
    }
}

// ------------------------------------------------------------------------------------------------
// Reading a Google News RSS file (DOM parser: the same code runs on the phone and in the JVM tests)
// ------------------------------------------------------------------------------------------------

data class RssItem(val title: String, val desc: String, val source: String, val link: String, val date: Long)

object RssParser {
    private val tags = Regex("<[^>]+>")
    private val spaces = Regex("\\s+")

    private fun decode(s: String) = s.replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

    /** Throws (SAXException) if [input] is not XML at all, e.g. Google's "Sorry…" web page. An empty feed gives an empty list. */
    fun parse(input: java.io.InputStream): List<RssItem> {
        val f = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) } catch (e: Exception) { /* not supported on every XML parser */ }
        val doc = f.newDocumentBuilder().parse(org.xml.sax.InputSource(input))
        val items = doc.getElementsByTagName("item")
        val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.ENGLISH)
        return List(items.length) { i ->
            val item = items.item(i) as org.w3c.dom.Element
            fun field(name: String) = item.getElementsByTagName(name).item(0)?.textContent.orEmpty().trim()
            val rawTitle = field("title")
            val src = field("source").ifBlank { rawTitle.substringAfterLast(" - ", "") }
            // Google writes the title as "Headline - Source"
            val title = decode(rawTitle).trim().removeSuffix(" - $src").trim()
            // the description is only "<a>Headline</a> Source" – keep whatever is left after taking both out
            var desc = decode(decode(field("description")).replace(tags, " ")).replace(spaces, " ").trim()
            if (desc.startsWith(title)) desc = desc.removePrefix(title)
            desc = desc.trim().removeSuffix(src).trim()
            val date = try { fmt.parse(field("pubDate"))?.time ?: 0L } catch (e: Exception) { 0L }
            RssItem(title, desc, src, field("link"), date)
        }.filter { it.title.isNotBlank() }
    }
}

// ------------------------------------------------------------------------------------------------
// Store: live stories from the news + bundled offline samples + users' matching calls
// ------------------------------------------------------------------------------------------------

object TrendRepo {
    private const val PREFS = "scam_radar"
    private const val FILE = "trend_incidents.json"
    private const val SIGNALS = "user_signals"
    private const val OWN_USERS_CAP = 3
    private const val TAG_VERSION = 3

    fun lang(c: Context) = prefs(c).getString("lang", TrendCatalog.EN)!!
    fun setLang(c: Context, l: String) = prefs(c).edit().putString("lang", l).apply()
    fun useSamples(c: Context) = prefs(c).getBoolean("samples", true)
    fun setUseSamples(c: Context, on: Boolean) = prefs(c).edit().putBoolean("samples", on).apply()
    /** Exhibition "demo mode": add the sample stories (they include a Critical one) on top of the real news. Off by default. */
    fun demoMix(c: Context) = prefs(c).getBoolean("demo_mix", false)
    fun setDemoMix(c: Context, on: Boolean) = prefs(c).edit().putBoolean("demo_mix", on).apply()
    fun lastRefresh(c: Context) = prefs(c).getLong("last_refresh", 0)
    fun lastRefreshInfo(c: Context) = prefs(c).getString("last_refresh_info", "")!!
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun live(c: Context): MutableList<Incident> {
        val f = File(c.filesDir, FILE)
        // stories saved by an older tagger (before 0.4) were tagged with rules that were wrong: throw them away, the news is fetched again
        if (prefs(c).getInt("tag_version", 0) != TAG_VERSION) {
            f.delete()
            val e = prefs(c).edit().putInt("tag_version", TAG_VERSION).putLong("last_refresh", 0).putString("last_refresh_info", "").remove("critical_city")
            prefs(c).all.keys.filter { it.startsWith("alerted_") }.forEach { e.remove(it) }   // old alerts were scored by the old rules
            e.apply()
        }
        if (!f.exists()) return mutableListOf()
        return try {
            val a = JSONArray(f.readText())
            MutableList(a.length()) { Incident.fromJson(a.getJSONObject(it)) }
        } catch (e: Exception) { mutableListOf() }
    }

    @Synchronized
    private fun save(c: Context, list: List<Incident>) =
        File(c.filesDir, FILE).writeText(JSONArray(list.map { it.toJson() }).toString())

    /** Bundled sample stories; "@home" = the user's city, "@near" = another city in the user's state. */
    fun samples(c: Context): Pair<List<Incident>, List<UserSignal>> {
        val city = UserLocation.city(c); val state = UserLocation.state(c)
        val near = Places.neighbour(city, state)
        val raw = c.assets.open("scam_trends_sample.json").bufferedReader().use { it.readText() }
            .replace("@home", city).replace("@near", near).replace("@state", state)
        val root = JSONObject(raw)
        val inc = root.getJSONArray("incidents")
        val now = System.currentTimeMillis()
        val incidents = List(inc.length()) { Incident.fromJson(inc.getJSONObject(it), now).apply { sample = true } }
        val sig = root.getJSONArray("userSignals")
        val signals = List(sig.length()) {
            val o = sig.getJSONObject(it)
            UserSignal(o.getString("kind"), o.getString("city"), o.getString("state"), o.getInt("users"),
                o.getInt("avgScore"), o.getInt("highRisk"), now - (o.getDouble("hoursAgo") * 3_600_000).toLong())
        }
        return incidents to signals
    }

    // ---- This phone's own HIGH-risk messages that match a scam kind (feeds the trend score) ----
    /** Only a genuine HIGH with a strong red flag counts, and a chat counts once per scam type per day. */
    internal fun qualifies(r: ScamResult) = r.level == "HIGH" && r.signals >= TrendAlerts.MIN_SIGNALS

    /**
     * Adds one signal to [list] unless this chat already counted for this scam type in the last 24 h.
     * [r] must be the result BEFORE the radar boost, so the radar never counts its own +10. Returns true if added.
     */
    internal fun addSignal(list: JSONArray, kind: String, r: ScamResult, chatId: String, city: String, state: String, now: Long): Boolean {
        if (!qualifies(r)) return false
        val chat = chatId.hashCode().toString()           // only a hash: no sender names or numbers are stored
        for (i in 0 until list.length()) {
            val o = list.getJSONObject(i)
            if (o.optString("chat") == chat && o.optString("kind") == kind && now - o.getLong("at") < 86_400_000L) return false
        }
        list.put(JSONObject().put("kind", kind).put("score", r.score).put("at", now).put("chat", chat)
            .put("city", city).put("state", state))
        return true
    }

    @Synchronized
    fun recordMatch(c: Context, text: String, r: ScamResult, chatId: String) {
        if (!qualifies(r)) return
        val kind = TrendCatalog.classify(text)
        if (kind == TrendCatalog.OTHER) return
        val a = try { JSONArray(prefs(c).getString(SIGNALS, "[]")) } catch (e: Exception) { JSONArray() }
        if (!addSignal(a, kind.id, r, chatId, UserLocation.city(c), UserLocation.state(c), System.currentTimeMillis())) return
        val keep = JSONArray(); val from = maxOf(0, a.length() - 200)
        for (i in from until a.length()) keep.put(a.get(i))
        prefs(c).edit().putString(SIGNALS, keep.toString()).apply()
    }

    private fun ownSignals(c: Context): List<UserSignal> {
        val a = try { JSONArray(prefs(c).getString(SIGNALS, "[]")) } catch (e: Exception) { return emptyList() }
        return groupOwn(a, System.currentTimeMillis())
    }

    /** This phone's recorded signals of the last 7 days, grouped by scam type and city. */
    internal fun groupOwn(a: JSONArray, now: Long): List<UserSignal> {
        val week = now - 7 * 86_400_000L
        return List(a.length()) { a.getJSONObject(it) }.filter { it.getLong("at") > week }
            .groupBy { it.getString("kind") + "|" + it.getString("city") }.map { (_, g) ->
                // one phone is one user: it can never alone look like the "10+ app users" that make a scam Critical
                UserSignal(g[0].getString("kind"), g[0].getString("city"), g[0].getString("state"), minOf(g.size, OWN_USERS_CAP),
                    g.sumOf { it.getInt("score") } / g.size, g.count { it.getInt("score") >= 70 }, g.maxOf { it.getLong("at") })
            }
    }

    // ---- Collect news (Google News RSS: newspapers, TV channel sites, police / I4C / RBI) ----
    /** The six searches the radar runs: the user's city, state, India-wide, official advisories, and one in Hindi. */
    internal fun queries(city: String, state: String): List<Pair<String, String>> = listOf(
        "$city cyber fraud" to "en", "$city scam police" to "en", "$state cyber crime scam" to "en",
        "digital arrest scam India" to "en", "cyber fraud advisory I4C OR cybercrime.gov.in OR RBI" to "en",
        "साइबर ठगी ${Places.cities.firstOrNull { it.name == city }?.alt?.firstOrNull { it.first().code > 127 } ?: city}" to "hi",
    )

    fun refresh(c: Context): String {
        TrendScorer.init(c)
        val city = UserLocation.city(c); val state = UserLocation.state(c)
        val now = System.currentTimeMillis()
        val list = live(c)
        // keep "yesterday's" victim counts for the "doubled since yesterday" boost
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(now)
        if (prefs(c).getString("snapshot_day", "") != today) {
            list.forEach { it.victimsYesterday = it.victims }
            prefs(c).edit().putString("snapshot_day", today).apply()
        }
        var fetched = 0; var kept = 0; var errors = 0
        val qs = queries(city, state)
        for ((i, q) in qs.withIndex()) {
            if (i > 0) try { Thread.sleep(600) } catch (e: InterruptedException) { break }   // Google answers HTTP 503 to rapid-fire searches
            val items = try { fetchRss(q.first, q.second) } catch (e: Exception) {
                errors++
                // no network at all (airplane mode, no Wi-Fi): do not wait for the other five searches to time out too
                if (e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException) break
                continue
            }
            val (f, k) = ingest(list, items, city, state, now)
            fetched += f; kept += k
        }
        val fresh = list.filter { now - it.lastUpdate < MAX_AGE_MS }.sortedByDescending { it.lastUpdate }.take(150)
        save(c, fresh)
        val info = when {
            fetched == 0 && errors > 0 -> "Couldn't reach the news (no internet?) – showing saved and offline stories"
            fetched == 0 -> "The news search returned nothing for your area right now – showing saved and offline stories"
            else -> "Read $fetched news items, $kept about scams → ${fresh.size} incidents after removing duplicates" +
                    if (errors > 0) " ($errors of ${qs.size} searches failed)" else ""
        }
        // "Updated …" is the time of the last REAL update: a failed try must not hide how old the news is, nor stop the next try
        val e = prefs(c).edit().putString("last_refresh_info", info)
        if (fetched > 0) e.putLong("last_refresh", now)
        e.apply()
        return info
    }

    private val scamArrestName = Regex("digital(?:ly)? arrest|virtual arrest|डिजिटल अरेस्ट|वर्चुअल अरेस्ट", RegexOption.IGNORE_CASE)
    private val enforcementCue = Regex("\\barrest(?:ed|s)?\\b|\\bwere held\\b|\\bheld in\\b|\\bheld for\\b|\\bbust(?:ed|s)?\\b|\\bseiz\\w*\\b|\\battaches\\b|\\battached\\b|\\bcustody\\b|charge sheet|\\brescued?\\b|गिरफ्तार|जब्त|कुर्क|हिरासत|रिहा|बचाए|अरेस्ट", RegexOption.IGNORE_CASE)
    private val recoveryCue = Regex("\\brefund(?:ed|s)?\\b|\\brecovered\\b|\\breturned\\b|money back|paise wapas|wapas kiya|\\bgave\\b.{0,40}\\bback\\b|\\bhanded\\b.{0,30}\\bback\\b|वापस|लौटा|lautaya|lautaaya", RegexOption.IGNORE_CASE)
    private val victimCue = Regex("\\b(?:duped|duping|loses|lost|cheated|conned|swindl\\w*|extort\\w*)\\b|ठगी|ठगे|ठगा|गंवा|चूना|झांसा|शिकार|\\b(?:thagi|thage|ganva\\w*|jhansa|shikaar|shikar)\\b|मांग|भेज|रख लि|रखे|रखा|रक्ख|\\brakh\\b|\\bmaang\\b|\\btheg\\b|\\bthag\\b|ganwa|\\bmorphed\\b|\\bblackmail\\b|\\bdoob\\b|\\bgayab\\b|saaf kar|uda li|सिम\\s*बंद|sim swap|सिम स्वैप|\\bsim\\b.{0,30}\\b(?:block|band|swap)|swap(?:ped)?(?:\\s+\\w+){0,4}\\s+sim\\b|customer care|कस्टमर केयर|\\bhelpdesk\\b|बैलेंस\\s*\\d|\\bbalance\\b.{0,20}\\d|\\b(?:kept|took|paid|pay|sent|send)\\b.{0,40}(?:rs\\.?|₹|\\d)|(?:rs\\.?|₹)\\s*\\d.{0,40}\\b(?:paid|pay|sent|send|kept|took)\\b", RegexOption.IGNORE_CASE)
    private val scamVerbCue = Regex("\\b(?:scam|fraud|cheat\\w*|fake)\\b|ठगी|थगी|फर्जी|नकली|\\bnakli\\b|\\bthagi\\b", RegexOption.IGNORE_CASE)
    private val amountCue = Regex("(?:rs\\.?|₹)\\s*\\d|\\d[\\d,]*\\s*(?:रुपये|रुपए|rupaye|rupay)(?!\\p{L})", RegexOption.IGNORE_CASE)
    /** A scam word or a known family (OTP, KYC, a task, a trading trick, digital arrest). */
    private val fraudContext = Regex("\\b(?:scam|fraud|fake|thagi|jhansa|nakli|cheat\\w*)\\b|ठगी|थगी|फर्जी|नकली|झांसा|ठग|\\botp\\b|ओटीपी|\\bkyc\\b|केवाईसी|\\btask\\b|digital(?:ly)? arrest|virtual arrest|डिजिटल अरेस्ट|वर्चुअल अरेस्ट|customer care|कस्टमर केयर|भर्ती|\\bbharti\\b|\\bapk\\b|\\bhack(?:ed|ing)?\\b|हैक|loan\\s*app|लोन\\s*ऐप|सट्ट|\\bsatta\\b|anydesk|एनीडेस्क|deepfake|डीपफेक|voice clone|cloned voice|nakli awaz|banawati awaz|नकली आवाज|part[- ]?time|पार्ट\\s*टाइम|\\bsim\\b|सिम|whatsapp|telegram|\\bkbc\\b|lottery|sextort\\w*|income-?tax|chit fund|\\bchit\\b|customs|कस्टम्स|parcel|पार्सल|ट्रेडिंग ऐप|screen[- ]?share|double return|survey link|fill(?: the)? survey|rating task|review task|trading app|bonus call|\\bbima\\b|सर्वेक्षण", RegexOption.IGNORE_CASE)
    /** Cheated, duped, a lure. These are a victim on their own. */
    private val cheatWord = Regex("\\b(?:duped|duping|cheated|lure[ds]?|conned|swindl\\w*)\\b|झांसा|\\bjhansa\\b|ठगे|ठगा|ठगी\\s*का\\s*शिकार", RegexOption.IGNORE_CASE)
    /** Duped, lured, or ठगे. An arrest report that only says "cheating" is not this. */
    private val personalCheat = Regex("\\b(?:duped|duping|cheated|lure[ds]?)\\b|झांसा|\\bjhansa\\b|ठगे|ठगा", RegexOption.IGNORE_CASE)
    /** A loss word. "Lost" or "डूबे" still needs a scam beside it, unless it is a lure. */
    private val bareLoss = Regex("\\b(?:loses|lost|losing|lose|sank|sunk|paid|sent)\\b|डूब|doob\\w*|\\bgayab\\b|गायब|पैसे\\s*गए|paise gaye|गंवा|\\bganwa\\w*|gawaye|kat gaye|kat gayi|kaat gaye|swaha|लूट|हड़प|\\btheg\\b|hadap", RegexOption.IGNORE_CASE)
    private val feeWord = Regex("registration fee|रजिस्ट्रेशन\\s*(?:फीस|शुल्क)|पंजीकरण\\s*शुल्क|शुल्क\\s*मांग", RegexOption.IGNORE_CASE)
    /** Money moving: a demand to pay, or a balance that fell. Not a market "lost". */
    private val balanceDrop = Regex("बैलेंस\\s*\\d|\\bbalance\\b.{0,20}\\d", RegexOption.IGNORE_CASE)
    private val sumWord = Regex("(?:rs\\.?|₹)\\s*\\d|\\d[\\d,]*\\s*(?:रुपये|रुपए|rupaye|rupay|lakh|lakhs|crore|crores|लाख|करोड़)|\\b(?:lakh|lakhs|crore|crores)\\b|लाख|करोड़", RegexOption.IGNORE_CASE)
    private val crowdWord = Regex("हजारों|हज़ारों|\\bthousands\\b|\\bdozens\\b|\\d+\\s+(?:[\\p{L}]+\\s+){0,2}?(?:people|persons|customers|investors|victims|users|लोग\\w*|ग्राहक\\w*|निवेशक\\w*|log\\w*)", RegexOption.IGNORE_CASE)
    private val marketCue = Regex("sensex|\\bnifty\\b|शेयर बाजार|सूचकांक|stock market|share market|market cap|\\bindices\\b|\\bindex\\b|बाजार|bazaar|sensex gira", RegexOption.IGNORE_CASE)
    private val cropCue = Regex("बाढ़|फसल|चक्रवात|\\bfloods?\\b|\\bcyclones?\\b|\\bcrops?\\b|\\bmonsoon\\b|खेत", RegexOption.IGNORE_CASE)
    private val missingCue = Regex("लापता|गुमशुदा|missing (?:person|girl|boy|man|woman|youth)|युवक.{0,24}गायब|लड़की.{0,24}गायब|\\b(?:ladka|ladki|yuva).{0,30}\\bgayab\\b", RegexOption.IGNORE_CASE)
    private val lokAdalat = Regex("लोक\\s*अदालत|lok adalat|\\bcompensation\\b", RegexOption.IGNORE_CASE)
    /** A refund or compensation lure is a scam, not a court order. */
    private val trapCue = Regex("झांसा|\\bjhansa\\b|\\blure[ds]?\\b", RegexOption.IGNORE_CASE)
    private val arrestCue = Regex("गिरफ्तार|giraftaar|giraftar|\\barrest(?:ed|s)?\\b|\\bbusted\\b|(?:gang|गिरोह).{0,30}(?:held|caught|nabbed|पकड़)", RegexOption.IGNORE_CASE)
    private val courtCue = Regex("अदालत|कोर्ट|सुप्रीम|supreme court|\\bcourt\\b", RegexOption.IGNORE_CASE)
    private val refundScam = Regex("income-?tax.{0,40}refund|refund.{0,24}(?:mail|email|e-mail|call|message|sms)|screen[- ]?share|anydesk|any desk", RegexOption.IGNORE_CASE)
    private val takingCue = Regex("हड़प|\\btheg\\b|\\bthag\\b|\\bdoob\\b|\\bgayab\\b|saaf kar|uda li|vanish|fleeced|siphon|भेज|मांग|गंवा|चूना|hadap|ganwa|\\b(?:paid|pay|sent|send|kept|took|add)\\b", RegexOption.IGNORE_CASE)
    private val announceActor = Regex("regulator|\\btrai\\b|\\brbi\\b|\\bsebi\\b|\\bdot\\b|\\bcompan(?:y|ies)\\b|vendor|\\bfirm\\b|\\bbanks?\\b|\\btelecom\\b|नियामक|ट्राई|सेबी|कंपनी|कम्पनी|वेंडर|बैंक|दूरसंचार", RegexOption.IGNORE_CASE)
    private val announceAction = Regex("warns? users|warning users|\\bwarnings?\\b|\\badvis(?:e|es|ed|ory)\\b|told to|\\bto add\\b|rolls? out|rolled out|new feature|\\balert(?:s|ing|ed)?\\b|helpline|\\bproposal\\b|\\brules?\\b|\\bdeadline\\b|चेतावनी|आगाह|सलाह|कहा गया|नया फीचर|अलर्ट|हेल्पलाइन|प्रस्ताव|नियम|समय[- ]?सीमा|जोड़ दी|jod di", RegexOption.IGNORE_CASE)
    private val studyCue = Regex("अध्ययन|सर्वेक्षण|सर्वे(?!\\s*task)|survey(?!\\s+task)|खुलासा|\\bkhulasa\\b|आंकड़|\\bstatistics\\b|\\bstatistical\\b|report finds|report says|रिपोर्ट के अनुसार|रिपोर्ट बता|जागरूकता|\\bawareness\\b", RegexOption.IGNORE_CASE)
    private val returnedCue = Regex("\\breturn(?:ed|s)?\\b|\\b(?:refunded|recovered)\\b|money back|\\bhanded\\b.{0,30}\\bback\\b|वापस|लौटा|lautay\\w*|dilaya|दिलाया|दिलवाया|\\brefund\\b.{0,30}\\bvictims?\\b|\\bvictims?\\b.{0,30}\\brefund\\b", RegexOption.IGNORE_CASE)
    private val rescueCue = Regex("\\brescued?\\b|बचाए|बचाया|बचा लि|bachaye|bacha li\\w*|compound se", RegexOption.IGNORE_CASE)
    private val verdictCue = Regex("\\bsentenced\\b|\\bconvicted\\b|\\bverdict\\b|सजा सुना|फैसला|मुआवज", RegexOption.IGNORE_CASE)
    private val priceCue = Regex("सोने का भाव|gold price|gold rate|\\bbullion\\b", RegexOption.IGNORE_CASE)
    /**
     * Quiet background, used only while the model is unsure (30–50%).
     * Study and statistics wording, not the word survey. Compensation uses the
     * stem मुआवज so मुआवजा and मुआवजे both match. Layoff and छंटनी are not here:
     * a placement scam after a job loss is still a victim story.
     */
    private val backgroundCue = Regex("अध्ययन|आंकड़|\\bstatistics\\b|\\bstatistical\\b|report finds|report says|रिपोर्ट के अनुसार|उपभोक्ता\\s*(?:अदालत|फोरम|कमीशन)|consumer\\s*(?:court|forum|commission)|मुआवज|सजा सुना|\\bsentenced\\b|\\bconvicted\\b|सोने का भाव|gold price|gold rate|\\bbullion\\b|1930.{0,50}(?:वापस|वापसी|refund|returned|मिल गए)", RegexOption.IGNORE_CASE)
    private val policyActor = Regex("regulator|\\btrai\\b|\\brbi\\b|\\bsebi\\b|\\bdot\\b|company|vendor|\\bfirm\\b|नियामक|ट्राई|सेबी|कंपनी|वेंडर", RegexOption.IGNORE_CASE)
    private val policyAction = Regex("\\brules?\\b|\\bdeadline\\b|\\bproposal\\b|\\badvisory\\b|\\bupdate\\b|\\bextended\\b|नियम|समय सीमा|प्रस्ताव|अपडेट", RegexOption.IGNORE_CASE)

    /**
     * 0.50 or more is a yes. From 0.30 up to 0.50, keep a story only when it shows a victim
     * and money, and it is not a raid, a rescue or a refund. "Digital arrest" is a scam name,
     * so that phrase is removed before the raid check. Mirrors ml/news/decide.py.
     */
    /** A sum left someone's hands, not a study total or a refunded figure. */
    private fun amountWasLost(text: String) =
        amountCue.containsMatchIn(text) && takingCue.containsMatchIn(text)

    /**
     * A victim of a scam. "Lost", "डूबे" or "gayab" count only next to a scam word
     * or a known family. "Duped" and "ठगे" are enough on their own.
     */
    private fun victimWithFraud(text: String): Boolean {
        if (cheatWord.containsMatchIn(text) || amountWasLost(text) || balanceDrop.containsMatchIn(text)) return true
        if (!fraudContext.containsMatchIn(text)) return false
        return bareLoss.containsMatchIn(text) || crowdWord.containsMatchIn(text) ||
            feeWord.containsMatchIn(text)
    }

    private val personWord = Regex("\\b(?:man|woman|farmer|victim|he|she|his|her|caller|person|shopkeeper|couple)\\b|आदमी|महिला|किसान|पीड़ित|उसने|उसकी|दुकानदार|दंपति|दम्पति", RegexOption.IGNORE_CASE)
    private val payVerb = Regex("\\b(?:lost|paid|pay|sent|send|cost)\\b|भेज|गंवा|kat gaye|पैसे\\s*गए|paise gaye|paise kat|still out|अब भी बाहर|ab bhi", RegexOption.IGNORE_CASE)
    /** A person's sum. "Rs 5 lakh crore" is an index total, not one victim. */
    private val personAmount = Regex("(?:rs\\.?|₹)\\s*\\d+(?!\\d)(?:\\.\\d+)?(?:\\s*lakh)?(?!\\s*crore)|\\d+(?!\\d)(?:\\s*लाख)?\\s*(?:रुपये|रुपए|rupaye)(?!\\s*करोड़)|\\d+\\s*lakh(?!\\s*crore)|\\b\\d+\\s*k\\b", RegexOption.IGNORE_CASE)
    private val indexName = Regex("sensex|nifty|निफ्टी|midcap|मिडकैप|सूचकांक|शेयर बाजार|market cap|\\bindices\\b|\\bindex\\b|wealth wiped", RegexOption.IGNORE_CASE)
    private val lureOrFakeApp = Regex("\\blure[ds]?\\b|झांसा|\\bjhansa\\b|fake app|trading app|फर्जी ऐप|नकली ऐप|nakli app|फर्जी ट्रेडिंग|नकली ट्रेडिंग", RegexOption.IGNORE_CASE)
    private val robberyCue = Regex("लूट|लुट|\\brobbery\\b|\\brobbed\\b|cash[- ]van|\\btheft\\b|चोरी|डकैती", RegexOption.IGNORE_CASE)
    private val businessLoss = Regex("(?:\\b(?:firm|company|shop|factory|mill)\\b|दुकान|कंपनी|कारखाना).{0,60}(?:\\blost\\b|\\bloses\\b|\\bloss\\b|घाटा|नुकसान)", RegexOption.IGNORE_CASE)
    private val warner = Regex("police|\\bbank\\b|\\bsebi\\b|regulator|पुलिस|बैंक|सेबी|नियामक|\\brbi\\b|\\btrai\\b", RegexOption.IGNORE_CASE)
    private val warnWord = Regex("\\bwarn(?:s|ed|ing)?\\b|\\balert(?:s|ed)?\\b|चेतावनी|\\badvisory\\b|सलाह", RegexOption.IGNORE_CASE)
    private val indexVerb = Regex("fell|slid|slipped|plunged|wiped|erased|\\bdown\\b|gira|गिरा|गिर|gir gaya|girne|डूब|doob|\\blos(?:e|es|t|ing)\\b", RegexOption.IGNORE_CASE)
    /** Findings, not a survey link or a rating task. */
    private val findings = Regex("survey finds|survey shows|survey of|survey says|study finds|study shows|study says|study of|सर्वे में|सर्वेक्षण में|अध्ययन के|अध्ययन में|report finds|report says|report on|रिपोर्ट के अनुसार|रिपोर्ट में|खुलासा|data shows|\\bstatistics\\b|upi fraud.{0,40}(?:cases|rose|up|jump|बढ़)|mutual fund.{0,40}(?:loss|lost|गिरा)|म्यूचुअल फंड|यूपीआई.{0,40}(?:ठगी|बढ़|मामले|आंकड़)", RegexOption.IGNORE_CASE)

    /** Someone was cheated, or a person lost or paid a sum. Beats every background frame. */
    private fun lakhCrore(text: String) =
        Regex("lakh crore|लाख करोड़", RegexOption.IGNORE_CASE).containsMatchIn(text)

    /** A person lost or paid a sum in a scam. Not "investors lost lakh crore", not "duped 200 people". */
    private fun freshVictimLoss(text: String): Boolean {
        if (indexMove(text) && !lureOrFakeApp.containsMatchIn(text)) return false
        val namedSum = personAmount.containsMatchIn(text) ||
            Regex("\\blakhs?\\b|लाख", RegexOption.IGNORE_CASE).containsMatchIn(text)
        if (policeArrestFrame(text) && !(personWord.containsMatchIn(text) && namedSum && !lakhCrore(text))) return false
        if (moneyGivenBack(text) && !Regex("\\blost\\b|\\bpaid\\b|\\bduped\\b|ठगे|गंवा|kat gaye|still out|अब भी बाहर|ab bhi", RegexOption.IGNORE_CASE).containsMatchIn(text)) return false
        val alertLoss = warner.containsMatchIn(text) && warnWord.containsMatchIn(text) &&
            personWord.containsMatchIn(text) && payVerb.containsMatchIn(text) && namedSum && !lakhCrore(text)
        if (alertLoss) return true
        if (personWord.containsMatchIn(text) &&
            Regex("still out|अब भी बाहर|ab bhi", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
            namedSum && !lakhCrore(text)) return true
        val cleaned = Regex("nobody paid|no one paid|no fee|kisi ne nahi|कोई शुल्क नहीं", RegexOption.IGNORE_CASE).replace(text, " ")
        if (!fraudContext.containsMatchIn(cleaned) && !personalCheat.containsMatchIn(cleaned) && !trapCue.containsMatchIn(cleaned)) return false
        val sum = personAmount.containsMatchIn(cleaned) ||
            Regex("\\bsavings\\b|बचत|\\blakhs?\\b|लाख", RegexOption.IGNORE_CASE).containsMatchIn(cleaned)
        if (personalCheat.containsMatchIn(cleaned) && personAmount.containsMatchIn(cleaned) && !lakhCrore(cleaned)) return true
        if (personWord.containsMatchIn(cleaned) && payVerb.containsMatchIn(cleaned) && sum && !lakhCrore(cleaned)) return true
        if (personWord.containsMatchIn(cleaned) && personAmount.containsMatchIn(cleaned) && !lakhCrore(cleaned)) return true
        if (!policeArrestFrame(text) &&
            Regex("हजारों|हज़ारों|\\bthousands\\b|\\bdozens\\b", RegexOption.IGNORE_CASE).containsMatchIn(cleaned) &&
            Regex("ठगे|ठगा|\\b(?:duped|cheated|lured)\\b|पैसे\\s*गए", RegexOption.IGNORE_CASE).containsMatchIn(cleaned)) return true
        if (!policeArrestFrame(text) &&
            Regex("ठगे|ठगा|\\b(?:duped|cheated|lured)\\b", RegexOption.IGNORE_CASE).containsMatchIn(cleaned) &&
            Regex("लाख|lakh|रुपये|rs\\.?|₹", RegexOption.IGNORE_CASE).containsMatchIn(cleaned) && !lakhCrore(cleaned)) return true
        if (amountWasLost(cleaned) && !lakhCrore(cleaned) && !policeArrestFrame(text)) return true
        if (fraudContext.containsMatchIn(cleaned) && personAmount.containsMatchIn(cleaned) &&
            !policeArrestFrame(text) && !indexMove(text) &&
            !(Regex("\\d+\\s*crore|करोड़", RegexOption.IGNORE_CASE).containsMatchIn(cleaned) && !personWord.containsMatchIn(cleaned))) return true
        if (Regex("lost money|पैसे\\s*गए|paise gaye|kat gaye|paise kat", RegexOption.IGNORE_CASE).containsMatchIn(cleaned)) return true
        return Regex("डूब|doob|\\blost\\b", RegexOption.IGNORE_CASE).containsMatchIn(cleaned) &&
            Regex("crore|lakh|रुपये|rupaye|rs\\.?|₹", RegexOption.IGNORE_CASE).containsMatchIn(cleaned) &&
            !lakhCrore(cleaned)
    }

    /** Sensex, Nifty, midcap, or wealth wiped. A gold price inside a scam story is not this. */
    private fun indexMove(text: String): Boolean {
        if (indexName.containsMatchIn(text) && indexVerb.containsMatchIn(text)) return true
        return Regex("lakh crore|लाख करोड़", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
            Regex("investor|निवेशक", RegexOption.IGNORE_CASE).containsMatchIn(text) &&
            indexVerb.containsMatchIn(text)
    }

    /** Police actually arrested someone. A threat, a warrant, or digital arrest is not this. */
    private fun policeArrestFrame(text: String): Boolean {
        var body = scamArrestName.replace(text, " ")
        body = Regex("fake arrest|threatened with arrest|arrest warrant|गिरफ्तारी की धमकी|arrest ki dhamki", RegexOption.IGNORE_CASE).replace(body, " ")
        return arrestCue.containsMatchIn(body)
    }

    /** Money that was handed back, not a refund call, a refund mail, or a lure. */
    private fun moneyGivenBack(text: String): Boolean {
        if (trapCue.containsMatchIn(text) || personalCheat.containsMatchIn(text) || refundScam.containsMatchIn(text)) return false
        if (Regex("वापस.{0,16}(?:नहीं|नही)|(?:not|never|nahi).{0,24}(?:refund|return|वापस)", RegexOption.IGNORE_CASE).containsMatchIn(text)) return false
        val body = Regex("double return|high-?return", RegexOption.IGNORE_CASE).replace(text, " ")
        return returnedCue.containsMatchIn(body) || lokAdalat.containsMatchIn(text)
    }

    /** A court order to pay compensation, not a victim who also has a hearing. */
    private fun compensationOrder(text: String): Boolean {
        val money = Regex("मुआवज|\\bcompensation\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
        val bench = Regex("अदालत|कोर्ट|\\bcourt\\b|forum|फोरम|आदेश|\\bordered\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
        return money && bench
    }

    /**
     * Old news: an index move, a findings line, police made an arrest, a rescue,
     * money already handed back, or a vendor note. A new victim loss is not this.
     */
    private fun followUp(text: String): Boolean {
        if (freshVictimLoss(text) || trapCue.containsMatchIn(text)) return false
        if (indexMove(text) || findings.containsMatchIn(text) || policeArrestFrame(text)) return true
        if (cropCue.containsMatchIn(text) || missingCue.containsMatchIn(text) || priceCue.containsMatchIn(text)) return true
        if (compensationOrder(text) || verdictCue.containsMatchIn(text)) return true
        if (courtCue.containsMatchIn(text) &&
            Regex("remarks|observed|\\bsaid\\b|टिप्पणी|ने कहा|hearing", RegexOption.IGNORE_CASE).containsMatchIn(text)) return true
        if (moneyGivenBack(text) || rescueCue.containsMatchIn(text)) return true
        if (robberyCue.containsMatchIn(text) && !fraudContext.containsMatchIn(text) && !personalCheat.containsMatchIn(text)) return true
        if (businessLoss.containsMatchIn(text) && !fraudContext.containsMatchIn(text) && !personalCheat.containsMatchIn(text)) return true
        if (warner.containsMatchIn(text) && warnWord.containsMatchIn(text)) return true
        val framed = announceActor.containsMatchIn(text) && announceAction.containsMatchIn(text)
        val tip = Regex("\\bpatch(?:es)?\\b|safety tip|\\bhelpline\\b|हेल्पलाइन|\\bproposal\\b|प्रस्ताव|alert feature", RegexOption.IGNORE_CASE).containsMatchIn(text)
        return framed || tip
    }

    /** A victim lost money to a scam. A raid or a real refund still does not. */
    internal fun describesVictim(text: String): Boolean {
        if (freshVictimLoss(text)) return true
        val body = scamArrestName.replace(text, " ")
        if (victimWithFraud(body)) return true
        if (enforcementCue.containsMatchIn(body) || recoveryCue.containsMatchIn(body)) return false
        if (fraudContext.containsMatchIn(body) && victimCue.containsMatchIn(body)) return true
        return scamVerbCue.containsMatchIn(body) && amountCue.containsMatchIn(body)
    }

    /** A regulator or a company announcing a rule, with nobody losing money. */
    private fun policyWithoutLoss(text: String): Boolean {
        if (!(policyActor.containsMatchIn(text) && policyAction.containsMatchIn(text))) return false
        if (amountCue.containsMatchIn(text) || victimCue.containsMatchIn(text)) return false
        return !(scamVerbCue.containsMatchIn(text) && amountCue.containsMatchIn(text))
    }

    /**
     * Below 0.30 is a no. A market, crop, missing-person, refund, study, rescue,
     * verdict, or vendor note is a no, unless a scam word and a victim are both
     * there. Then a victim is a yes. Then 0.50 or more is a yes. Mirrors decide.py.
     */
    internal fun countsAsThreat(text: String, p: Double): Boolean {
        // An index fall beats "investors lose lakh crore" even when the model is sure.
        if (indexMove(text) && !lureOrFakeApp.containsMatchIn(text)) return false
        // A real scam loss stays even when this model scores it under 0.30.
        if (freshVictimLoss(text)) return true
        if (p < 0.30) return false
        if (followUp(text)) return false
        if (victimWithFraud(text)) return true
        if (p >= 0.50) return true
        if (backgroundCue.containsMatchIn(text) || policyWithoutLoss(text)) return false
        return describesVictim(text)
    }

    private val victimWord = Regex("dupe|lose|loses|lost|cheated|conned|trapped|swindl|ठगी|गंवा|शिकार", RegexOption.IGNORE_CASE)
    private const val MAX_AGE_MS = 14 * 86_400_000L

    /**
     * Tags every story, drops the ones that are not an active scam threat, and merges duplicates into [list].
     * Pure (no Android, no network) so it can be tested with saved RSS files. Returns (stories read, stories kept).
     */
    internal fun ingest(list: MutableList<Incident>, items: List<RssItem>, city: String, state: String, now: Long,
                        threat: (String) -> Double = TrendScorer::threat): Pair<Int, Int> {
        var fetched = 0; var kept = 0
        for (it in items) {
            fetched++
            val text = "${it.title}. ${it.desc}"
            if (!NewsTagger.isScamStory(text)) continue
            // a date in the future (bad feed) counts as "now"; a story older than the window is ignored
            val date = if (it.date > 0) minOf(it.date, now) else now
            if (now - date > MAX_AGE_MS) continue
            // 0.50 is a clear yes. Between 0.30 and 0.50, keep only a story that
            // names a victim and an amount, and that is not a raid, a rescue or a refund.
            if (!countsAsThreat(text, threat(text))) continue
            val inc = NewsTagger.tag(it.title, it.desc, it.source, it.link, date, city, state)
            // an unknown kind of story must report a victim (money lost / people duped), not an arrest, a hackathon or an awareness drive
            if (inc.kind == TrendCatalog.OTHER.id && inc.totalLoss == 0L && inc.victims <= 1
                && !victimWord.containsMatchIn(text) && !describesVictim(text)) continue
            kept++
            val same = list.firstOrNull { o -> NewsTagger.sameIncident(o, inc) }
            if (same == null) list += inc else {
                if (same.sources.none { s -> s.name == inc.sources[0].name }) same.sources += inc.sources[0]
                if (inc.title !in same.headlines) same.headlines += inc.title
                same.victims = maxOf(same.victims, inc.victims)
                same.maxSingleLoss = maxOf(same.maxSingleLoss, inc.maxSingleLoss)
                same.totalLoss = maxOf(same.totalLoss, inc.totalLoss)
                same.targetsVulnerable = same.targetsVulnerable || inc.targetsVulnerable
                same.impersonates = same.impersonates || inc.impersonates
                same.officialAdvisory = same.officialAdvisory || inc.officialAdvisory
                if (same.city.isBlank() && inc.city.isNotBlank()) { same.city = inc.city; same.state = inc.state }
                else if (same.state.isBlank()) same.state = inc.state
                if (same.kind == TrendCatalog.OTHER.id) same.kind = inc.kind
                same.firstSeen = minOf(same.firstSeen, inc.firstSeen)
                same.lastUpdate = maxOf(same.lastUpdate, inc.lastUpdate)
            }
        }
        return fetched to kept
    }

    private fun fetchRss(query: String, hl: String): List<RssItem> {
        val q = URLEncoder.encode("$query when:7d", "UTF-8")
        val url = if (hl == "hi") "https://news.google.com/rss/search?q=$q&hl=hi&gl=IN&ceid=IN:hi"
                  else "https://news.google.com/rss/search?q=$q&hl=en-IN&gl=IN&ceid=IN:en"
        var lastError: Exception = java.io.IOException("no answer")
        for (attempt in 0..1) {
            if (attempt > 0) Thread.sleep(2000)
            val con = URL(url).openConnection() as HttpURLConnection
            try {
                con.connectTimeout = 8000; con.readTimeout = 8000
                con.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) ScamShield")
                val code = con.responseCode
                // 429 / 503 = Google asks us to slow down ("Sorry..." web page, not RSS): wait and try once more
                if (code == 429 || code == 503) { lastError = java.io.IOException("HTTP $code"); continue }
                if (code != 200) throw java.io.IOException("HTTP $code")
                return RssParser.parse(con.inputStream).take(25)   // not XML (a block page) → throws
            } catch (e: java.io.IOException) { lastError = e }
            catch (e: org.xml.sax.SAXException) { lastError = e }
            finally { con.disconnect() }
        }
        throw lastError
    }


    // ---- Build trends for the radar ----
    fun trends(c: Context, scope: Scope, withSamples: Boolean = true): List<Trend> {
        TrendScorer.init(c)
        val city = UserLocation.city(c); val state = UserLocation.state(c)
        val live = live(c)
        fun inArea(cityOf: String, stateOf: String) = when (scope) {
            Scope.CITY -> cityOf.equals(city, true)
            Scope.STATE -> stateOf.equals(state, true) || Places.stateOf(cityOf).equals(state, true)
            Scope.INDIA -> true
        }
        val area = when (scope) { Scope.CITY -> city; Scope.STATE -> state; Scope.INDIA -> "India" }
        var inc = live.filter { inArea(it.city, it.state) }
        var sig = ownSignals(c).filter { inArea(it.city, it.state) }
        // Offline samples only fill a gap: they are never mixed into real news numbers (so "21 people" is never half real, half sample)
        if (withSamples && ((inc.isEmpty() && useSamples(c)) || demoMix(c))) {
            val (si, ss) = samples(c)
            inc = inc + si.filter { inArea(it.city, it.state) }
            sig += ss.filter { inArea(it.city, it.state) }
        }
        return inc.groupBy { it.kind }.map { (kind, list) ->
            Trend(TrendCatalog.byId(kind), scope, area, list, sig.filter { it.kind == kind }).also { it.score = TrendScorer.score(it) }
        }.sortedByDescending { it.score.score }
    }

    fun trend(c: Context, kind: String, scope: Scope) = trends(c, scope).firstOrNull { it.kind.id == kind }
}

// ------------------------------------------------------------------------------------------------
// Calm alerts + the +10 boost for calls / messages while a Critical scam is active in the city
// ------------------------------------------------------------------------------------------------

object TrendAlerts {
    private const val CH_CALM = "trend_calm"
    private const val CH_CRITICAL = "trend_critical"
    private const val PREFS = "scam_radar"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun channels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_CALM, "Scam radar – local heads-up", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_CRITICAL, "Scam radar – critical (TV-worthy) scams", NotificationManager.IMPORTANCE_HIGH))
    }

    /** At most this many calm (non-Critical) alerts in any 6 hours, most serious first, so a phone never gets a burst of notifications. */
    private const val MAX_PER_WINDOW = 2
    private const val WINDOW_MS = 6 * 3_600_000L

    /**
     * Decide and send alerts. Returns a short summary (for the screen).
     * Only REAL news counts. The offline sample stories are shown on screen but never send an alert, and never
     * switch on the +10 for messages, unless [demo] is set (the "Demo: send the alerts now" button).
     */
    fun check(c: Context, demo: Boolean = false): String {
        channels(c)
        val now = System.currentTimeMillis()
        val byScope = Scope.values().associateWith { TrendRepo.trends(c, it, withSamples = demo) }
        // remember which scam kinds are Critical in the user's city (for the +10 on calls / messages): real news only
        prefs(c).edit().putStringSet("critical_city", TrendRepo.trends(c, Scope.CITY, withSamples = false)
            .filter { it.score.level == TrendLevel.CRITICAL }.map { it.kind.id }.toSet()).apply()

        val kinds = byScope.values.flatten().map { it.kind.id }.distinct()
        val due = kinds.mapNotNull { kind ->
            // most-local area wins; a wider area is used only if its level is higher
            val candidates = Scope.values().mapNotNull { s -> byScope.getValue(s).firstOrNull { it.kind.id == kind } }
                .filter { alertable(it, now) }
            val pick = candidates.maxWithOrNull(compareBy<Trend> { it.score.level.rank }.thenBy { -it.scope.ordinal }) ?: return@mapNotNull null
            // one alert per scam; again only if the level rises
            pick.takeIf { it.score.level.rank > prefs(c).getInt("alerted_$kind", -1) }
        }.sortedByDescending { it.score.score }
        val sent = mutableListOf<String>()
        if (now - prefs(c).getLong("alert_window", 0) > WINDOW_MS) prefs(c).edit().putLong("alert_window", now).putInt("alert_count", 0).apply()
        val budget = if (demo) due.size else MAX_PER_WINDOW - prefs(c).getInt("alert_count", 0)
        // Critical = instant alert: it is never held back by the budget
        val (critical, calm) = due.partition { it.score.level == TrendLevel.CRITICAL }
        for (pick in critical + calm.take(maxOf(0, budget))) {
            prefs(c).edit().putInt("alerted_${pick.kind.id}", pick.score.level.rank).putInt("alert_count", prefs(c).getInt("alert_count", 0) + 1).apply()
            notify(c, pick)
            sent += "${pick.kind.id}@${pick.area}"
        }
        return if (sent.isEmpty()) "No new alerts" else "Alerted: " + sent.joinToString()
    }

    /** Low = feed only. Medium = only on day 2 and still active. High / Critical = straight away. */
    private fun alertable(t: Trend, now: Long) = when (t.score.level) {
        TrendLevel.LOW -> false
        TrendLevel.MEDIUM -> now - t.firstSeen >= 86_400_000L && now - t.lastActivity <= 86_400_000L
        else -> true
    }

    fun resetForDemo(c: Context) {
        val e = prefs(c).edit()
        prefs(c).all.keys.filter { it.startsWith("alerted_") }.forEach { e.remove(it) }
        e.apply()
    }

    fun notify(c: Context, t: Trend) {
        channels(c)
        val lang = TrendRepo.lang(c)
        val card = ScamRadar.cardFor(t.kind, lang, t)
        val text = TrendCatalog.headsUp(lang, t.area, card.getting, card.tip)
        val critical = t.score.level == TrendLevel.CRITICAL
        val id = 7000 + Math.floorMod(t.kind.id.hashCode(), 1000)
        val open = PendingIntent.getActivity(c, id, SafetyCardActivity.intent(c, t.kind.id, t.scope),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val title = when (lang) {
            TrendCatalog.HI -> "स्कैम रडार · ${t.area}"
            else -> "Scam radar · ${t.area}"
        }
        val b = Notification.Builder(c, if (critical) CH_CRITICAL else CH_CALM)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setColor(t.score.level.color)          // the same level colour as the radar badge
            .setSubText(ScamRadar.levelName(t.score.level, lang) + if (t.isNew) " · NEW" else "")   // and the level as a word
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(Icon.createWithResource(c, android.R.drawable.ic_menu_info_details),
                if (lang == TrendCatalog.EN) "How to stay safe" else if (lang == TrendCatalog.HI) "कैसे बचें" else "Kaise bachein", open).build())
        if (critical) b.addAction(Notification.Action.Builder(Icon.createWithResource(c, android.R.drawable.ic_menu_call),
            "Call 1930", Report.pending(c, Report.dialIntent(), id * 10 + 1)).build())
        c.getSystemService(NotificationManager::class.java).notify(id, b.build())
    }

    /** A result needs at least one STRONG red flag (see [ScamResult.signals]) before the radar may touch it. */
    const val MIN_SIGNALS = 30

    /** +10 on a message that already has real scam signals AND matches a Critical scam active in the user's city. */
    fun boost(c: Context, r: ScamResult, text: String): ScamResult {
        val critical = prefs(c).getStringSet("critical_city", emptySet()) ?: return r
        return boostWith(critical, r, text) { UserLocation.city(c) }
    }

    /**
     * The boost, without Android. Never boosts: a LOW result, a result with no strong red flag (OTP / pin /
     * urgent / parcel words only, or just the AI's feeling), a text of another scam type, or a result that
     * was already boosted. So a normal message can never be pushed up just because a scam is trending.
     */
    internal fun boostWith(critical: Set<String>, r: ScamResult, text: String, city: () -> String): ScamResult {
        if (text.isBlank() || r.level == "LOW" || r.signals < MIN_SIGNALS) return r
        if (critical.isEmpty() || r.reasons.any { it.contains("(Scam radar)") }) return r
        val kind = TrendCatalog.classify(text)
        if (kind.id !in critical) return r
        val score = (r.score + 10).coerceAtMost(99)
        val level = if (r.usedAi) when { score >= 70 -> "HIGH"; score >= 40 -> "MEDIUM"; else -> "LOW" }
                    else when { score >= 60 -> "HIGH"; score >= 30 -> "MEDIUM"; else -> "LOW" }
        return r.copy(score = score, level = level,
            reasons = r.reasons + "📡 Matches a scam active in ${city()} right now (+10)  (Scam radar)")
    }
}

/** Collects news every ~2 hours (Android decides the exact time) and sends any new calm alerts. */
class TrendJobService : JobService() {
    @Volatile private var worker: Thread? = null

    override fun onStartJob(params: JobParameters): Boolean {
        // Android 16 gives jobs a runtime quota by app-standby bucket: keep the work short, always call
        // jobFinished(), and keep `params` referenced until then (a forgotten job counts as "abandoned").
        worker = Thread {
            try { TrendRepo.refresh(this); TrendAlerts.check(this) } catch (e: Exception) { }
            finally { jobFinished(params, false) }
        }.also { it.start() }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        // Stopped early by Android (quota / battery / network lost): try again at the next period.
        worker?.interrupt()
        if (Build.VERSION.SDK_INT >= 31) android.util.Log.i("ScamShield", "Trend job stopped, reason ${params.stopReason}")
        return true
    }

    companion object {
        private const val JOB_ID = 4242
        fun schedule(c: Context) {
            val js = c.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(JOB_ID) != null) return
            try { js.schedule(JobInfo.Builder(JOB_ID, ComponentName(c, TrendJobService::class.java))
                .setPeriodic(2 * 3_600_000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build()) } catch (e: Exception) { /* never let the background check break the app */ }
        }
    }
}
