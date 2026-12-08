package com.example.scamshield

import org.junit.Assert.*
import org.junit.Test

/** SD-7: level -> colour badge, "NEW" rule, and the "Tricks & tips" text. */
class TrendTipsTest {
    private fun lum(c: Int): Double {
        fun ch(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
        return 0.2126 * ch((c shr 16) and 255) + 0.7152 * ch((c shr 8) and 255) + 0.0722 * ch(c and 255)
    }
    private fun contrast(a: Int, b: Int): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }

    // ---------------------------------------------------------------- level -> colour
    @Test fun levelColours() {
        assertEquals(0xFF2E7D32.toInt(), TrendLevel.LOW.color)       // green
        assertEquals(0xFFF9A825.toInt(), TrendLevel.MEDIUM.color)    // amber
        assertEquals(0xFFEF6C00.toInt(), TrendLevel.HIGH.color)      // orange
        assertEquals(0xFFC62828.toInt(), TrendLevel.CRITICAL.color)  // red
        assertEquals(4, TrendLevel.values().map { it.color }.toSet().size)
    }

    @Test fun badgeTextIsReadable() {
        TrendLevel.values().forEach { assertTrue("${it.label} ${contrast(it.color, it.textColor)}", contrast(it.color, it.textColor) >= 4.5) }
        assertTrue(contrast(ScamRadar.NEW_BLUE, 0xFFFFFFFF.toInt()) >= 4.5)
    }

    @Test fun colourIsNotTheOnlyCue() {
        assertEquals(setOf("Low", "Medium", "High", "Critical"), TrendLevel.values().map { it.label }.toSet())
        TrendLevel.values().forEach { l -> TrendCatalog.languages.forEach { (code, _) -> assertTrue(ScamRadar.levelName(l, code).isNotBlank()) } }
    }

    @Test fun scoreMapsToTheRightColour() {
        assertEquals(TrendLevel.LOW, TrendLevel.of(10)); assertEquals(TrendLevel.CRITICAL, TrendLevel.of(95))
        assertEquals(TrendLevel.LOW.color, TrendLevel.of(10).color)
        assertEquals(TrendLevel.CRITICAL.color, TrendLevel.of(95).color)
    }

    // ---------------------------------------------------------------- NEW tag
    private fun inc(kind: String, ageHours: Long, newMethod: Boolean, now: Long) = Incident("x", kind, "t", "Pune", "Maharashtra",
        now - ageHours * 3_600_000L, now, 1, 0, 0, 0, false, false, false, newMethod, false, "", mutableListOf(), mutableListOf(), false)

    @Test fun newScamRule() {
        val now = 1_800_000_000_000L
        assertTrue("news calls it new", isNewScam(listOf(inc("digital_arrest", 500, true, now)), TrendCatalog.DIGITAL_ARREST, now))
        assertTrue("unknown type, fresh", isNewScam(listOf(inc("other", 5, false, now)), TrendCatalog.OTHER, now))
        assertFalse("unknown type, old", isNewScam(listOf(inc("other", 100, false, now)), TrendCatalog.OTHER, now))
        assertFalse("known type, not new", isNewScam(listOf(inc("kyc_otp", 5, false, now)), TrendCatalog.KYC_OTP, now))
    }

    /**
     * Regression: from 0.4 the new-scam card vanished. Unknown stories share one card, and the 0.5
     * check used the oldest report, so one ordinary older story hid a fresh novel scam. A known
     * type still must not show as new, and an old unknown story on its own must not either.
     */
    @Test fun novelScamShowsAsNewKnownTypeDoesNot() {
        val now = 1_800_000_000_000L
        val novel = NewsTagger.tag(
            "Fake pension card app traps elderly couple in ₹10 lakh scam",
            "", "The Times of India", "https://example.test/pension", now - 5 * 3_600_000L, "Pune", "Maharashtra")
        val ordinaryOld = NewsTagger.tag(
            "Pune lab technician loses ₹75,000 trying to buy used car online",
            "", "The Times of India", "https://example.test/car", now - 100 * 3_600_000L, "Pune", "Maharashtra")
        val known = NewsTagger.tag(
            "Fake KYC calls hit Pune",
            "", "The Times of India", "https://example.test/kyc", now - 5 * 3_600_000L, "Pune", "Maharashtra")
        assertEquals("other", novel.kind)
        assertEquals("other", ordinaryOld.kind)
        assertEquals("kyc_otp", known.kind)
        assertFalse("wording did not call it a new method, so the score must not treat it as one", novel.newMethod)
        assertFalse(ordinaryOld.newMethod)
        assertFalse(known.newMethod)
        assertTrue("fresh novel scam shows as new even beside an older ordinary story",
            isNewScam(listOf(novel, ordinaryOld), TrendCatalog.OTHER, now))
        assertFalse("old ordinary news alone is not a new scam",
            isNewScam(listOf(ordinaryOld), TrendCatalog.OTHER, now))
        assertFalse("a known type is not a new scam",
            isNewScam(listOf(known), TrendCatalog.KYC_OTP, now))

        val wall = System.currentTimeMillis()
        val fresh = NewsTagger.tag("Fake pension card app traps elderly couple in ₹10 lakh scam",
            "", "The Times of India", "https://example.test/p2", wall - 5 * 3_600_000L, "Pune", "Maharashtra")
        val stale = NewsTagger.tag("Pune lab technician loses ₹75,000 trying to buy used car online",
            "", "The Times of India", "https://example.test/c2", wall - 100 * 3_600_000L, "Pune", "Maharashtra")
        val kyc = NewsTagger.tag("Fake KYC calls hit Pune",
            "", "The Times of India", "https://example.test/k2", wall - 5 * 3_600_000L, "Pune", "Maharashtra")
        val novelTrend = Trend(TrendCatalog.OTHER, Scope.CITY, "Pune", listOf(fresh, stale), emptyList())
        val oldTrend = Trend(TrendCatalog.OTHER, Scope.CITY, "Pune", listOf(stale), emptyList())
        val knownTrend = Trend(TrendCatalog.KYC_OTP, Scope.CITY, "Pune", listOf(kyc), emptyList())
        assertTrue(novelTrend.isNew)
        assertFalse(oldTrend.isNew)
        assertFalse(knownTrend.isNew)
        assertEquals("A new online trick", ScamRadar.cardFor(TrendCatalog.OTHER, TrendCatalog.EN, novelTrend).name)
        assertEquals("नया ऑनलाइन ठगी का तरीका", ScamRadar.cardFor(TrendCatalog.OTHER, TrendCatalog.HI, novelTrend).name)
        assertEquals("Naya online thagi ka tarika", ScamRadar.cardFor(TrendCatalog.OTHER, TrendCatalog.HINGLISH, novelTrend).name)
        assertEquals("messages about a new trick", ScamRadar.cardFor(TrendCatalog.OTHER, TrendCatalog.EN, novelTrend).getting)
        assertEquals("Online fraud in the news", ScamRadar.cardFor(TrendCatalog.OTHER, TrendCatalog.EN, oldTrend).name)
        assertEquals("Fake KYC / OTP calls", ScamRadar.cardFor(TrendCatalog.KYC_OTP, TrendCatalog.EN, knownTrend).name)
    }

    // ---------------------------------------------------------------- tips for the 6 reviewed scams
    @Test fun reviewedScamsHaveTipsInAllLanguages() {
        TrendCatalog.kinds.forEach { k ->
            TrendCatalog.languages.forEach { (lang, _) ->
                val card = k.cards.getValue(lang)
                assertTrue("tips add to the card, not repeat it", TrendTips.build(k, lang, "").safe.none { it in card.instead })
                val t = TrendTips.build(k, lang, "")
                assertFalse(t.generated)
                assertTrue("${k.id}/$lang script ${t.script.size}", t.script.size in 2..4)
                assertTrue("${k.id}/$lang tips ${t.safe.size}", t.safe.size in 3..5)
                assertTrue(t.safe.any { "1930" in it } && t.safe.any { "cybercrime.gov.in" in it })
                assertTrue((t.script + t.safe).all { it.isNotBlank() })
            }
        }
    }

    @Test fun hindiTipsAreHindiAndHinglishIsLatin() {
        val k = TrendCatalog.DIGITAL_ARREST
        val hi = TrendTips.build(k, TrendCatalog.HI, "")
        assertTrue(hi.script.all { s -> s.any { it in '\u0900'..'\u097F' } })
        val hg = TrendTips.build(k, TrendCatalog.HINGLISH, "")
        assertTrue(hg.script.all { s -> s.none { it in '\u0900'..'\u097F' } })
    }

    // ---------------------------------------------------------------- a new scam: tips from the story
    @Test fun newScamTipsUseTheStory() {
        val story = "Pune retired doctor, wife lose Rs 10 lakh in fake pension card app fraud"
        val t = TrendTips.build(TrendCatalog.OTHER, TrendCatalog.EN, story)
        assertTrue(t.generated)
        assertTrue(t.script.size in 2..4)
        assertTrue(t.script.first().startsWith("📰"))
        assertTrue("app theme", t.script.any { "install an app" in it })
        assertTrue("elders theme", t.script.any { "Older people" in it })
        assertTrue(t.safe.size in 3..5)
        assertTrue(t.safe.any { "Play Store" in it })
        assertTrue(t.safe.any { "1930" in it && "cybercrime.gov.in" in it })
    }

    @Test fun newScamWithNothingRecognisedGetsGenericTips() {
        val t = TrendTips.build(TrendCatalog.OTHER, TrendCatalog.EN, "Man loses money in a strange trick")
        assertTrue(t.generated)
        assertEquals(2, t.script.size)
        assertEquals(5, t.safe.size)
        val empty = TrendTips.build(TrendCatalog.OTHER, TrendCatalog.HI, "")
        assertEquals(1, empty.script.size)      // no headline: only the generic line
        assertTrue(empty.safe.size in 3..5)
    }

    @Test fun newScamThemesInHindi() {
        val t = TrendTips.build(TrendCatalog.OTHER, TrendCatalog.HI, "बुजुर्ग से पेंशन ऐप के नाम पर ठगी")
        assertTrue(t.script.size in 2..4 && t.safe.size in 3..5)
        assertTrue(t.safe.first().any { it in '\u0900'..'\u097F' })
    }

    @Test fun labelsExistInAllLanguages() {
        listOf("title", "how", "safe", "reviewed", "generated", "new").forEach { key ->
            val v = TrendCatalog.languages.map { TrendTips.heading(it.first, key) }
            assertTrue(key, v.all { it.isNotBlank() && it != key })
        }
        assertTrue(TrendTips.heading(TrendCatalog.HI, "generated").isNotEmpty())
    }

    // ---------------------------------------------------------------- tip of the day
    @Test fun tipOfTheDayRotatesAndIsStable() {
        TrendCatalog.languages.forEach { (lang, _) ->
            val week = (0 until 10).map { TrendTips.tipOfDay(lang, 20_000 + it) }
            assertEquals("10 different tips in 10 days", 10, week.toSet().size)
            assertEquals(TrendTips.tipOfDay(lang, 20_000), TrendTips.tipOfDay(lang, 20_000))
            assertEquals(TrendTips.tipOfDay(lang, 20_000), TrendTips.tipOfDay(lang, 20_010))   // cycle of 10
        }
        assertTrue(TrendTips.tipOfDay(TrendCatalog.EN, -5).isNotBlank())
    }

    @Test fun storyIsTheNewMethodIncidentOnly() {
        val now = 1_800_000_000_000L
        val a = inc("other", 5, false, now).also { it.title = "Nagpur plaints rise"; it.victims = 50 }
        val b = inc("other", 5, true, now).also { it.title = "New wrong UPI transfer trick"; it.victims = 3; it.trick = "They send money by mistake, then ask you to return it." }
        val story = TrendTips.storyOf(listOf(a, b))
        assertTrue("New wrong UPI transfer trick" in story && "Nagpur" !in story)
        assertEquals("", TrendTips.storyOf(emptyList()))
        assertTrue("Nagpur plaints rise" in TrendTips.storyOf(listOf(a)))
    }

    @Test fun wrongUpiTransferStoryGetsItsOwnTip() {
        val t = TrendTips.build(TrendCatalog.OTHER, TrendCatalog.EN, "New 'wrong UPI transfer' trick: scammers send Rs 2,000, then ask victims to return it via a payment link")
        assertTrue(t.script.any { "‘by mistake’" in it })
        assertTrue(t.safe.any { "collect request" in it })
    }
}
