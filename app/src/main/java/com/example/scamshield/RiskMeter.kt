package com.example.scamshield

/**
 * What the scam-risk meter draws for one result.
 *
 * The percentage, the fill, the colour and the label are all taken from the same score.
 * Nothing is remembered from the previous message, and a lower score is allowed to replace a higher one.
 */
object RiskMeter {

    const val COLOR_HIGH = 0xFFD32F2F.toInt()
    const val COLOR_MEDIUM = 0xFFF9A825.toInt()
    const val COLOR_LOW = 0xFF388E3C.toInt()
    /** Nothing has been checked yet — not a LOW score, so it is not green. */
    const val COLOR_NONE = 0xFFBDBDBD.toInt()
    const val TEXT_ON_LEVEL = 0xFFFFFFFF.toInt()
    const val TEXT_ON_NONE = 0xFF212121.toInt()

    enum class Source { TYPED, MESSAGE }

    data class Display(
        /** 0–100, or -1 when nothing has been checked. */
        val percent: Int,
        /** Width of the bar, 0–100. Equals [percent] whenever a message has been checked. */
        val fill: Int,
        /** HIGH, MEDIUM, LOW, or "" when nothing has been checked. */
        val level: String,
        val color: Int,
        val textColor: Int,
        val label: String,
        val caption: String,
        /** The full line shown on the badge. */
        val line: String,
    )

    fun colorFor(level: String) = when (level) {
        "HIGH" -> COLOR_HIGH
        "MEDIUM" -> COLOR_MEDIUM
        "LOW" -> COLOR_LOW
        else -> COLOR_NONE
    }

    /**
     * Level word in the user's language.
     * Hindi HIGH is उच्च (a high risk). ज़्यादा means "a lot" and is not used here.
     */
    fun label(level: String, lang: String): String = when (lang) {
        TrendCatalog.HI -> when (level) {
            "HIGH" -> "उच्च"
            "MEDIUM" -> "मध्यम"
            "LOW" -> "कम"
            else -> "–"
        }
        TrendCatalog.HINGLISH -> when (level) {
            "HIGH" -> "Uchch"
            "MEDIUM" -> "Madhyam"
            "LOW" -> "Kam"
            else -> "–"
        }
        else -> when (level) {
            "HIGH" -> "HIGH"
            "MEDIUM" -> "MEDIUM"
            "LOW" -> "LOW"
            else -> "–"
        }
    }

    private fun caption(level: String, lang: String): String = when (lang) {
        TrendCatalog.HI -> when (level) {
            "HIGH" -> "ठगी की संभावना"
            "MEDIUM" -> "सावधान रहें"
            "LOW" -> "सामान्य लगता है"
            else -> "अभी कुछ जाँचा नहीं गया"
        }
        TrendCatalog.HINGLISH -> when (level) {
            "HIGH" -> "scam lagta hai"
            "MEDIUM" -> "savdhan rahein"
            "LOW" -> "normal lagta hai"
            else -> "Abhi kuch check nahi hua"
        }
        else -> when (level) {
            "HIGH" -> "likely a scam"
            "MEDIUM" -> "be careful"
            "LOW" -> "looks normal"
            else -> "Nothing checked yet"
        }
    }

    private fun head(source: Source, lang: String): String = when (source) {
        Source.MESSAGE -> when (lang) {
            TrendCatalog.HI -> "आखिरी मैसेज का जोखिम"
            else -> "Last message risk"
        }
        Source.TYPED -> when (lang) {
            TrendCatalog.HI -> "ठगी का जोखिम"
            else -> "Scam risk"
        }
    }

    /**
     * A new message is scored on its own. [previous] is the result already on screen.
     * It is not kept just because its score is higher — that is what made the meter stick.
     */
    fun forCurrentMessage(current: ScamResult, previous: ScamResult): ScamResult =
        if (previous.score > current.score) current else current

    /** Blank notifications are not a score, so they must not leave the last number on screen. */
    fun acceptsForScoring(text: String) = text.isNotBlank()

    fun present(result: ScamResult?, lang: String, source: Source): Display {
        val language = when (lang) {
            TrendCatalog.HI, TrendCatalog.HINGLISH -> lang
            else -> TrendCatalog.EN
        }
        if (result == null) {
            val cap = caption("", language)
            return Display(
                percent = -1,
                fill = 0,
                level = "",
                color = COLOR_NONE,
                textColor = TEXT_ON_NONE,
                label = "",
                caption = cap,
                line = "${head(source, language)}: –\n$cap",
            )
        }
        val score = result.score.coerceIn(0, 100)
        // The level word is worked out from this score, not from a level string that may belong to an older score.
        val level = ScamDetector.levelFor(score, result.usedAi)
        val word = label(level, language)
        val cap = caption(level, language)
        val mark = when (level) {
            "HIGH" -> "🚨"
            "MEDIUM" -> "⚠️"
            else -> "✅"
        }
        val rules = if (result.usedAi) "" else " (rules only)"
        val line = "${head(source, language)}: $word\n$mark $score% – $cap$rules"
        return Display(
            percent = score,
            fill = score,
            level = level,
            color = colorFor(level),
            textColor = TEXT_ON_LEVEL,
            label = word,
            caption = cap,
            line = line,
        )
    }
}
