package com.example.scamshield

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Shared helpers for the Scam radar screens. */
object ScamRadar {
    /** Link put in the "Share with family" message. Change this once the app is on the Play Store. */
    const val APP_LINK = "https://play.google.com/store/apps/details?id=com.example.scamshield"

    /**
     * The "How to stay safe" card. Known scams use the reviewed card (RBI / I4C / police advice).
     * A new kind of scam (unknown type reported in the last 2 days, or the news calls it new) gets
     * the "new trick" card built from the story. An older unknown story keeps the plain fraud card,
     * so ordinary news is not labelled a new scam.
     */
    fun cardFor(kind: ScamKind, lang: String, t: Trend? = null): SafetyCard {
        kind.cards[lang]?.let { return it }
        kind.cards[TrendCatalog.EN]?.let { return it }
        val trick = t?.incidents?.maxByOrNull { it.victims }?.trick?.takeIf { it.isNotBlank() }
            ?: "A new trick reported in the news."
        val newKind = t?.isNew == true
        return when (lang) {
            TrendCatalog.HI -> SafetyCard(if (newKind) "नया ऑनलाइन ठगी का तरीका" else "ऑनलाइन ठगी की ख़बरें", trick,
                listOf("अनजान व्यक्ति पैसे या लिंक की बात करे", "जल्दी करने का दबाव", "ओटीपी, पिन या ऐप इंस्टॉल करने को कहना"),
                listOf("कुछ भी भेजने से पहले रुकें और परिवार से पूछें।", "बैंक / कंपनी को उनके ऑफ़िशियल नंबर पर कॉल करें।", "पैसे लेने के लिए पिन कभी नहीं डालना पड़ता।"),
                "जल्दी = ख़तरा। रुकें, सोचें, फिर करें।", "पैसे भेजने से पहले रुककर जाँच लें।",
                if (newKind) "एक नया ठगी का तरीका" else "ऑनलाइन ठगी की कोशिशें")
            TrendCatalog.HINGLISH -> SafetyCard(if (newKind) "Naya online thagi ka tarika" else "Online thagi ki khabrein", trick,
                listOf("Anjaan vyakti paise ya link ki baat kare", "Jaldi karne ka pressure", "OTP, PIN ya app install karne ko kehna"),
                listOf("Kuch bhi bhejne se pehle rukein aur family se poochein.", "Bank / company ko official number par call karein.", "Paise lene ke liye PIN kabhi nahi daalna padta."),
                "Jaldi = khatra. Rukein, sochein, phir karein.", "Paise bhejne se pehle ruk kar check karein.",
                if (newKind) "ek naya thagi ka tarika" else "online thagi ki koshishein")
            else -> SafetyCard(if (newKind) "A new online trick" else "Online fraud in the news", trick,
                listOf("A stranger brings up money or a link", "Pressure to act fast", "Asked for an OTP, PIN or to install an app"),
                listOf("Pause before sending anything and ask family.", "Call the bank or company on its official number.", "You never need a PIN to RECEIVE money."),
                "Rush = risk. Pause, think, then act.", "Pause and check before you send money.",
                if (newKind) "messages about a new trick" else "online fraud attempts")
        }
    }

    fun levelName(l: TrendLevel, lang: String) = when (lang) {
        TrendCatalog.HI -> when (l) { TrendLevel.LOW -> "कम"; TrendLevel.MEDIUM -> "मध्यम"; TrendLevel.HIGH -> "ज़्यादा"; TrendLevel.CRITICAL -> "गंभीर" }
        else -> l.label
    }

    fun shareText(card: SafetyCard, lang: String): String = buildString {
        appendLine("🙏 *${TrendCatalog.label(lang, "share_head")}*")
        appendLine()
        appendLine("*${card.name}*")
        appendLine(card.how)
        appendLine()
        card.flags.forEach { appendLine("🚩 $it") }
        appendLine("✅ ${card.instead.first()}")
        appendLine("💡 ${card.trick}")
        appendLine()
        appendLine("☎️ 1930 · cybercrime.gov.in")
        appendLine()
        append("${TrendCatalog.label(lang, "share_from")}: $APP_LINK")
    }

    /** A large-text picture card for older parents (WhatsApp shows it full width). Tall enough for any text (Hindi runs longer). */
    fun shareImage(card: SafetyCard, lang: String): Bitmap {
        val w = 1080
        // draws the text onto [c] (or only measures when [c] is null) and returns where the text ends
        fun content(c: Canvas?): Float {
            var y = 110f
            fun block(text: String, size: Float, bold: Boolean = false, color: Int = Color.parseColor("#1B2A3A"), gap: Float = 24f) {
                val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = size; this.color = color; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                }
                val sl = StaticLayout.Builder.obtain(text, 0, text.length, tp, w - 200).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
                c?.let { it.save(); it.translate(100f, y); sl.draw(it); it.restore() }
                y += sl.height + gap
            }
            block("🙏 " + TrendCatalog.label(lang, "share_head"), 64f, true, Color.parseColor("#1565C0"))
            block(card.name, 58f, true)
            block(card.how, 40f, gap = 36f)
            card.flags.forEach { block("🚩 $it", 42f, gap = 14f) }
            y += 20f
            block("✅ " + card.instead.first(), 44f, true, Color.parseColor("#2E7D32"))
            block("💡 " + card.trick, 44f, true, Color.parseColor("#6A1B9A"), gap = 40f)
            return y
        }
        val h = maxOf(1350, content(null).toInt() + 300)   // 300 = the blue 1930 bar + "ScamShield" line + margin
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.parseColor("#E8F1FB"))
        val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        c.drawRoundRect(RectF(50f, 50f, w - 50f, h - 50f), 48f, 48f, panel)
        content(c)
        val foot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1565C0") }
        c.drawRoundRect(RectF(100f, h - 260f, w - 100f, h - 150f), 30f, 30f, foot)
        val ft = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 46f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
        c.drawText("☎️ 1930  ·  cybercrime.gov.in", w / 2f, h - 188f, ft)
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#546E7A"); textSize = 32f; textAlign = Paint.Align.CENTER }
        c.drawText("ScamShield", w / 2f, h - 90f, small)
        return bmp
    }

    /** Opens WhatsApp (or any app) with the picture + text. */
    fun share(a: Activity, card: SafetyCard, lang: String) {
        val text = shareText(card, lang)
        var uri: Uri? = null
        if (Build.VERSION.SDK_INT >= 29) try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "scamshield_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ScamShield")
            }
            uri = a.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            uri?.let { u -> a.contentResolver.openOutputStream(u)?.use { shareImage(card, lang).compress(Bitmap.CompressFormat.PNG, 100, it) } }
        } catch (e: Exception) { uri = null }
        val send = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, text)
            if (uri != null) { type = "image/png"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            else type = "text/plain"
        }
        val wa = Intent(send).setPackage("com.whatsapp")
        try { a.startActivity(wa) } catch (e: Exception) { a.startActivity(Intent.createChooser(send, "Share with family")) }
    }

    // ---- small view helpers (plain Android views, like the rest of the app) ----
    fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun Context.text(s: CharSequence, size: Float = 15f, bold: Boolean = false, color: Int = 0xFF263238.toInt()) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); if (bold) setTypeface(typeface, Typeface.BOLD)
    }
    fun rounded(color: Int, radius: Float, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius; stroke?.let { setStroke(3, it) }
    }
    fun Context.pill(s: String, color: Int, textColor: Int = Color.WHITE) = text(s, 12f, true, textColor).apply {
        background = rounded(color, 40f); setPadding(dp(10), dp(3), dp(10), dp(3))
    }

    /** The blue "NEW" tag of a new scam (blue = the app's existing accent, 5.7 : 1 with white text). */
    const val NEW_BLUE = 0xFF1565C0.toInt()
    fun Context.newPill(lang: String) = pill(TrendTips.heading(lang, "new"), NEW_BLUE)
}

// =================================================================================================
// Scam radar feed: City / State / India
// =================================================================================================

class ScamRadarActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var where: TextView
    private lateinit var status: TextView
    private val tabs = mutableMapOf<Scope, Button>()
    private var scope = Scope.CITY

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Scam radar"
        TrendScorer.init(this)
        TrendJobService.schedule(this)
        with(ScamRadar) {
            val root = LinearLayout(this@ScamRadarActivity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(24)) }
            root.addView(text("📡 Scam radar", 24f, true, 0xFF1565C0.toInt()))
            root.addView(text("Scams people are reporting around you. Nothing to worry about – knowing the trick is what keeps you safe. 🙂", 14f, color = 0xFF546E7A.toInt()).apply { setPadding(0, dp(4), 0, dp(8)) })

            where = text("", 15f, true)
            root.addView(where)
            val locRow = LinearLayout(this@ScamRadarActivity).apply { orientation = LinearLayout.HORIZONTAL }
            locRow.addView(Button(this@ScamRadarActivity).apply { text = "Use my location"; setOnClickListener { useGps() } }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            locRow.addView(Button(this@ScamRadarActivity).apply { text = "Change city"; setOnClickListener { pickCity() } }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            root.addView(locRow)

            val langRow = LinearLayout(this@ScamRadarActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            langRow.addView(text("Language: ", 14f))
            TrendCatalog.languages.forEach { (code, name) ->
                langRow.addView(Button(this@ScamRadarActivity).apply {
                    text = name; isAllCaps = false
                    setOnClickListener { TrendRepo.setLang(this@ScamRadarActivity, code); render() }
                    tag = code
                })
            }
            root.addView(langRow)

            val tabRow = LinearLayout(this@ScamRadarActivity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, dp(4)) }
            Scope.values().forEach { s ->
                val b = Button(this@ScamRadarActivity).apply { text = s.label; isAllCaps = false; setOnClickListener { scope = s; render() } }
                tabs[s] = b
                tabRow.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            root.addView(tabRow)

            status = text("", 12f, color = 0xFF78909C.toInt())
            root.addView(status)
            list = LinearLayout(this@ScamRadarActivity).apply { orientation = LinearLayout.VERTICAL }
            root.addView(list)

            root.addView(text("Updates & demo", 15f, true).apply { setPadding(0, dp(20), 0, dp(4)) })
            root.addView(Button(this@ScamRadarActivity).apply { text = "🔄 Check the news now"; setOnClickListener { refresh() } })
            root.addView(Button(this@ScamRadarActivity).apply {
                text = "🔔 Demo: send the alerts now"
                setOnClickListener {
                    TrendAlerts.resetForDemo(this@ScamRadarActivity)
                    val r = TrendAlerts.check(this@ScamRadarActivity, demo = true)
                    Toast.makeText(this@ScamRadarActivity, r, Toast.LENGTH_LONG).show()
                }
            })
            root.addView(Switch(this@ScamRadarActivity).apply {
                text = "Show offline sample stories when there is no live news for the area"
                isChecked = TrendRepo.useSamples(this@ScamRadarActivity)
                setOnCheckedChangeListener { _, on -> TrendRepo.setUseSamples(this@ScamRadarActivity, on); render() }
            })
            root.addView(Switch(this@ScamRadarActivity).apply {
                text = "Demo mode: add the sample stories (incl. a Critical one) to the real news"
                isChecked = TrendRepo.demoMix(this@ScamRadarActivity)
                setOnCheckedChangeListener { _, on -> TrendRepo.setDemoMix(this@ScamRadarActivity, on); render() }
            })
            setContentView(ScrollView(this@ScamRadarActivity).apply { addView(root); setBackgroundColor(0xFFF7FAFD.toInt()); EdgeToEdge.pad(this) })
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 11)
        if (UserLocation.source(this) == "default") useGps(quiet = true)
        render()
        if (System.currentTimeMillis() - TrendRepo.lastRefresh(this) > 2 * 3_600_000L) refresh()
    }

    override fun onResume() { super.onResume(); render() }

    private fun useGps(quiet: Boolean = false) {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION), 12)
            return
        }
        where.text = "📍 Finding your city…"
        Thread {
            val ok = UserLocation.detect(this)
            runOnUiThread {
                if (!ok && !quiet) Toast.makeText(this, "Location not available yet – pick your city instead.", Toast.LENGTH_LONG).show()
                render()
                Thread { TrendAlerts.check(this) }.start()
            }
        }.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 12) {
            if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) useGps() else pickCity()
        }
    }

    private fun pickCity() {
        val sorted = Places.cities.sortedBy { it.name }
        val names = sorted.map { "${it.name}, ${it.state}" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Your city").setItems(names) { _, i ->
            val c = sorted[i]
            UserLocation.set(this, c.name, c.state, "manual")
            render()
            Thread { TrendAlerts.check(this) }.start()
        }.show()
    }

    private fun refresh() {
        status.text = "⏳ Checking newspapers, TV channel sites, police and RBI news…"
        Thread {
            val info = try { TrendRepo.refresh(this) } catch (e: Exception) { "Couldn't check the news: ${e.message}" }
            TrendAlerts.check(this)
            runOnUiThread { Toast.makeText(this, info, Toast.LENGTH_LONG).show(); render() }
        }.start()
    }

    private fun render() = with(ScamRadar) {
        val lang = TrendRepo.lang(this@ScamRadarActivity)
        val src = when (UserLocation.source(this@ScamRadarActivity)) { "gps" -> "from GPS"; "manual" -> "chosen by you"; else -> "default" }
        where.text = "📍 ${UserLocation.city(this@ScamRadarActivity)}, ${UserLocation.state(this@ScamRadarActivity)}  ($src)"
        tabs.forEach { (s, b) ->
            b.background = rounded(if (s == scope) 0xFF1565C0.toInt() else 0xFFE3EAF2.toInt(), 24f)
            b.setTextColor(if (s == scope) Color.WHITE else 0xFF1565C0.toInt())
        }
        val last = TrendRepo.lastRefresh(this@ScamRadarActivity)
        val info = TrendRepo.lastRefreshInfo(this@ScamRadarActivity)
        status.text = (if (last == 0L) "News not checked yet" else "Updated " + SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(Date(last))) +
            (if (info.isBlank()) "" else " · $info") +
            "\nScore 0–99 · Low = feed only · Medium = heads-up on day 2 · High = heads-up · Critical = instant alert"
        list.removeAllViews()
        val trends = try { TrendRepo.trends(this@ScamRadarActivity, scope) } catch (e: Exception) { emptyList() }
        if (trends.isEmpty()) {
            list.addView(text("✅ No scams reported here right now.", 16f).apply { setPadding(0, dp(16), 0, 0) })
            return
        }
        trends.forEach { t -> list.addView(card(t, lang)) }
    }

    private fun card(t: Trend, lang: String): View = with(ScamRadar) {
        val c = cardFor(t.kind, lang, t)
        val box = LinearLayout(this@ScamRadarActivity).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.WHITE, 28f, 0xFFDDE5EE.toInt())
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) }
            setOnClickListener { startActivity(SafetyCardActivity.intent(this@ScamRadarActivity, t.kind.id, t.scope)) }
        }
        val top = LinearLayout(this@ScamRadarActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(pill("${levelName(t.score.level, lang)} · ${t.score.score}", t.score.level.color, t.score.level.textColor))
        if (t.isNew) top.addView(newPill(lang).apply { (this as View).layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(6) } })
        if (t.sample) top.addView(text("  offline sample", 11f, color = 0xFF90A4AE.toInt()))
        box.addView(top)
        box.addView(text(c.name, 18f, true, if (t.isNew) NEW_BLUE else 0xFF263238.toInt()).apply { setPadding(0, dp(6), 0, 0) })
        val tv = if (t.incidents.any { it.onTv }) " · 📺 on TV" else ""
        box.addView(text("👥 ${t.victims} people · 📰 ${t.sources.size} sources$tv · 🏙️ ${t.cities.joinToString().ifBlank { t.area }}", 13f, color = 0xFF546E7A.toInt()))
        box.addView(text("“${t.incidents.maxBy { it.lastUpdate }.title}”", 13f, color = 0xFF37474F.toInt()).apply { setPadding(0, dp(4), 0, 0) })
        box.addView(text("💡 ${c.tip}", 14f, true, 0xFF2E7D32.toInt()).apply { setPadding(0, dp(6), 0, 0) })
        box.addView(text("Tap for how to stay safe ›", 12f, color = 0xFF1565C0.toInt()).apply { setPadding(0, dp(4), 0, 0) })
        box
    }
}

// =================================================================================================
// "How to stay safe" card (opened from the radar or from an alert)
// =================================================================================================

class SafetyCardActivity : Activity() {
    companion object {
        fun intent(c: Context, kind: String, scope: Scope) = Intent(c, SafetyCardActivity::class.java)
            .putExtra("kind", kind).putExtra("scope", scope.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "How to stay safe"
        TrendScorer.init(this)
        val kind = TrendCatalog.byId(intent.getStringExtra("kind") ?: "other")
        val scope = try { Scope.valueOf(intent.getStringExtra("scope") ?: "CITY") } catch (e: Exception) { Scope.CITY }
        val t = TrendRepo.trend(this, kind.id, scope)
        val lang = TrendRepo.lang(this)
        val card = ScamRadar.cardFor(kind, lang, t)
        with(ScamRadar) {
            val root = LinearLayout(this@SafetyCardActivity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(14), dp(18), dp(28)) }
            if (t != null) root.addView(pill("${levelName(t.score.level, lang)} · ${t.score.score}/99 · ${t.area}", t.score.level.color, t.score.level.textColor))
            if (t != null && t.isNew) root.addView(newPill(lang).apply { layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) } })
            root.addView(text(card.name, 24f, true, 0xFF1565C0.toInt()).apply { setPadding(0, dp(8), 0, dp(6)) })

            fun section(head: String, lines: List<String>, bullet: String, color: Int = 0xFF263238.toInt()) {
                root.addView(text(head, 16f, true).apply { setPadding(0, dp(12), 0, dp(2)) })
                lines.forEach { root.addView(text("$bullet $it", 16f, color = color).apply { setPadding(0, dp(2), 0, dp(2)) }) }
            }
            section(TrendCatalog.label(lang, "how"), listOf(card.how), "")
            section(TrendCatalog.label(lang, "flags"), card.flags, "🚩")
            section(TrendCatalog.label(lang, "instead"), card.instead, "✅", 0xFF2E7D32.toInt())
            section(TrendCatalog.label(lang, "caught"), TrendCatalog.ifCaught(lang), "☎️")
            root.addView(text("💡 ${TrendCatalog.label(lang, "trick")}: ${card.trick}", 17f, true, 0xFF6A1B9A.toInt()).apply {
                background = rounded(0xFFF3E5F5.toInt(), 24f); setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) }
            })

            // SD-7: "Tricks & tips" = how the scammer's script goes + 5 ways to stay safe (added after the existing card)
            val tips = TrendTips.build(kind, lang, t?.let { TrendTips.storyOf(it.incidents) } ?: "")
            val tipsBox = LinearLayout(this@SafetyCardActivity).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(0xFFF5F9FF.toInt(), 24f, 0xFFDDE5EE.toInt())
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) }
            }
            tipsBox.addView(text("🎓 " + TrendTips.heading(lang, "title"), 18f, true, NEW_BLUE))
            tipsBox.addView(text(TrendTips.heading(lang, "how"), 15f, true).apply { setPadding(0, dp(8), 0, dp(2)) })
            tips.script.forEach { tipsBox.addView(text("🎭 $it", 15f).apply { setPadding(0, dp(2), 0, dp(2)) }) }
            tipsBox.addView(text(TrendTips.heading(lang, "safe"), 15f, true).apply { setPadding(0, dp(8), 0, dp(2)) })
            tips.safe.forEach { tipsBox.addView(text("🛡️ $it", 15f, color = 0xFF1B5E20.toInt()).apply { setPadding(0, dp(2), 0, dp(2)) }) }
            tipsBox.addView(text(TrendTips.heading(lang, if (tips.generated) "generated" else "reviewed"), 12f, color = 0xFF546E7A.toInt()).apply { setPadding(0, dp(8), 0, 0) })
            root.addView(tipsBox)

            val buttons = listOf(
                TrendCatalog.label(lang, "btn_check") to { startActivity(Intent(this@SafetyCardActivity, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_FOCUS_CHECK, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)) },
                TrendCatalog.label(lang, "btn_share") to { shareWithFamily(card, kind, t) },
                TrendCatalog.label(lang, "btn_call") to { startActivity(Report.dialIntent()) },
            )
            buttons.forEach { (label, act) -> root.addView(Button(this@SafetyCardActivity).apply { text = label; isAllCaps = false; setOnClickListener { act() } }) }

            if (t != null) {
                root.addView(text(TrendCatalog.label(lang, "why"), 16f, true).apply { setPadding(0, dp(18), 0, dp(2)) })
                t.score.why.forEach { root.addView(text("• $it", 14f)) }
                root.addView(text("How the score was worked out", 14f, true, 0xFF546E7A.toInt()).apply { setPadding(0, dp(10), 0, dp(2)) })
                root.addView(text(t.score.steps.joinToString("\n"), 13f, color = 0xFF546E7A.toInt()))
                root.addView(text("In the news", 16f, true).apply { setPadding(0, dp(14), 0, dp(2)) })
                t.incidents.sortedByDescending { it.lastUpdate }.forEach { inc ->
                    inc.headlines.forEach { h -> root.addView(text("📰 $h", 14f).apply { setPadding(0, dp(3), 0, 0) }) }
                    root.addView(text(inc.sources.joinToString(" · ") { (if (it.tv) "📺 " else if (it.official) "🏛️ " else "") + it.name } +
                        if (inc.sample) " · offline sample" else "", 12f, color = 0xFF78909C.toInt()).apply {
                        val url = inc.sources.firstOrNull { it.url.isNotBlank() }?.url
                        if (url != null && !inc.sample) setOnClickListener { startActivity(Report.webIntent(url)) }
                    })
                }
            }
            root.addView(text("Advice follows RBI, I4C (cybercrime.gov.in, 1930) and police guidance.", 12f, color = 0xFF90A4AE.toInt()).apply { setPadding(0, dp(16), 0, 0) })
            setContentView(ScrollView(this@SafetyCardActivity).apply { addView(root); setBackgroundColor(Color.WHITE); EdgeToEdge.pad(this) })
        }
    }

    private fun shareWithFamily(card: SafetyCard, kind: ScamKind, t: Trend?) {
        val names = TrendCatalog.languages.map { it.second }.toTypedArray()
        AlertDialog.Builder(this).setTitle(TrendCatalog.label(TrendRepo.lang(this), "share_which")).setItems(names) { _, i ->
            val lang = TrendCatalog.languages[i].first
            ScamRadar.share(this, ScamRadar.cardFor(kind, lang, t), lang)
        }.show()
    }
}
