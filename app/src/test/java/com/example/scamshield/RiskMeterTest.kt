package com.example.scamshield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The risk meter is a pure reading of one score: percentage, fill, colour and label stay together,
 * a later lower score replaces a higher one, and the Hindi words are the risk words.
 */
class RiskMeterTest {

    private fun result(score: Int, level: String, usedAi: Boolean = true) =
        ScamResult(score, level, emptyList(), usedAi = usedAi)

    private fun assertMatchesScore(d: RiskMeter.Display) {
        assertEquals(d.percent, d.fill)
        assertEquals(RiskMeter.colorFor(d.level), d.color)
        assertEquals(RiskMeter.label(d.level, langOf(d)), d.label)
        assertTrue(d.line.contains("${d.percent}%"))
    }

    /** The label in [d] tells us which language present() was asked for. */
    private fun langOf(d: RiskMeter.Display) = when (d.label) {
        "उच्च", "मध्यम", "कम" -> TrendCatalog.HI
        "Uchch", "Madhyam", "Kam" -> TrendCatalog.HINGLISH
        else -> TrendCatalog.EN
    }

    @Test fun percentageFillColourAndLabelFollowTheScore() {
        val high = RiskMeter.present(result(92, "HIGH"), TrendCatalog.EN, RiskMeter.Source.TYPED)
        assertEquals(92, high.percent)
        assertEquals(92, high.fill)
        assertEquals("HIGH", high.level)
        assertEquals("HIGH", high.label)
        assertEquals(RiskMeter.COLOR_HIGH, high.color)
        assertEquals("likely a scam", high.caption)
        assertMatchesScore(high)

        val mid = RiskMeter.present(result(55, "MEDIUM"), TrendCatalog.EN, RiskMeter.Source.TYPED)
        assertEquals(55, mid.fill)
        assertEquals("MEDIUM", mid.level)
        assertEquals(RiskMeter.COLOR_MEDIUM, mid.color)

        val low = RiskMeter.present(result(8, "LOW"), TrendCatalog.EN, RiskMeter.Source.MESSAGE)
        assertEquals(8, low.fill)
        assertEquals("LOW", low.level)
        assertEquals(RiskMeter.COLOR_LOW, low.color)
        assertTrue(low.line.startsWith("Last message risk:"))
    }

    @Test fun aStaleLevelWordDoesNotOverrideTheScore() {
        // The result says HIGH, but the score is 12. The meter must follow the score.
        val lied = result(score = 12, level = "HIGH")
        val d = RiskMeter.present(lied, TrendCatalog.EN, RiskMeter.Source.TYPED)
        assertEquals(12, d.percent)
        assertEquals(12, d.fill)
        assertEquals("LOW", d.level)
        assertEquals("LOW", d.label)
        assertEquals(RiskMeter.COLOR_LOW, d.color)
    }

    @Test fun aLowerScoreReplacesAHigherOne() {
        val older = result(91, "HIGH")
        val now = result(12, "LOW")
        val shown = RiskMeter.forCurrentMessage(now, older)
        assertEquals(12, shown.score)
        val d = RiskMeter.present(shown, TrendCatalog.HI, RiskMeter.Source.TYPED)
        assertEquals(12, d.percent)
        assertEquals(12, d.fill)
        assertEquals("कम", d.label)
        assertEquals(RiskMeter.COLOR_LOW, d.color)
        assertTrue(d.fill < RiskMeter.present(older, TrendCatalog.HI, RiskMeter.Source.TYPED).fill)
    }

    @Test fun hindiLabelsAreTheRiskWords() {
        val high = RiskMeter.present(result(88, "HIGH"), TrendCatalog.HI, RiskMeter.Source.TYPED)
        val mid = RiskMeter.present(result(50, "MEDIUM"), TrendCatalog.HI, RiskMeter.Source.TYPED)
        val low = RiskMeter.present(result(5, "LOW"), TrendCatalog.HI, RiskMeter.Source.TYPED)
        assertEquals("उच्च", high.label)
        assertEquals("मध्यम", mid.label)
        assertEquals("कम", low.label)
        assertEquals("ठगी की संभावना", high.caption)
        assertEquals("सावधान रहें", mid.caption)
        assertEquals("सामान्य लगता है", low.caption)
        // ज़्यादा means "a lot". It is the wrong word for a high risk.
        assertTrue(!high.label.contains("ज़्यादा"))
        assertTrue(high.line.contains("88%"))
        assertTrue(high.line.contains("ठगी का जोखिम"))
        assertMatchesScore(high)
        assertMatchesScore(mid)
        assertMatchesScore(low)
    }

    @Test fun hinglishLabelsMatchTheSameLevels() {
        val d = RiskMeter.present(result(80, "HIGH"), TrendCatalog.HINGLISH, RiskMeter.Source.MESSAGE)
        assertEquals("Uchch", d.label)
        assertEquals("scam lagta hai", d.caption)
        assertEquals(80, d.fill)
        assertEquals(RiskMeter.COLOR_HIGH, d.color)
        assertTrue(d.line.startsWith("Last message risk:"))
    }

    @Test fun nothingCheckedIsNotAGreenZero() {
        val d = RiskMeter.present(null, TrendCatalog.EN, RiskMeter.Source.TYPED)
        assertEquals(-1, d.percent)
        assertEquals(0, d.fill)
        assertEquals("", d.level)
        assertEquals("", d.label)
        assertEquals(RiskMeter.COLOR_NONE, d.color)
        assertEquals(RiskMeter.TEXT_ON_NONE, d.textColor)
        assertTrue(d.line.contains("–"))
        assertTrue(d.line.contains("Nothing checked yet"))
        assertTrue(!d.line.contains("0%"))
    }

    @Test fun rulesOnlyStillShowsTheSamePercentageAsTheFill() {
        val d = RiskMeter.present(result(64, "LOW", usedAi = false), TrendCatalog.EN, RiskMeter.Source.TYPED)
        // Rules-only HIGH starts at 60, so 64 is HIGH even if the old level string said LOW.
        assertEquals(64, d.percent)
        assertEquals(64, d.fill)
        assertEquals("HIGH", d.level)
        assertEquals(RiskMeter.COLOR_HIGH, d.color)
        assertTrue(d.line.contains("rules only"))
    }

    @Test fun shortScamRequestsAreStillScored() {
        assertTrue(RiskMeter.acceptsForScoring("OTP bata do"))
        assertTrue(RiskMeter.acceptsForScoring("ओटीपी बताइए"))
        assertTrue(!RiskMeter.acceptsForScoring("   "))
        assertTrue(!RiskMeter.acceptsForScoring(""))
    }
}
