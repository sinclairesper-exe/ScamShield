package com.example.scamshield

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The Scam radar must never turn a harmless message into a scam warning, and the radar's own counts must
 * never feed back into the scores (the old "Listen now" loop: OTP false positive → HIGH → radar count →
 * +10 → HIGH again).
 */
class TrendFeedbackTest {
    @Before fun model() = TestSet.useRealModel()

    private val critical = setOf("kyc_otp", "digital_arrest", "investment")
    private val city = { "Pune" }
    private fun r(score: Int, level: String, signals: Int, reasons: List<String> = emptyList()) =
        ScamResult(score, level, reasons, usedAi = true, signals = signals)

    // ---------------------------------------------------------------- boost

    @Test fun noBoostForResultsWithoutStrongSignals() {
        val medium = r(55, "MEDIUM", signals = 0)
        assertSame(medium, TrendAlerts.boostWith(critical, medium, "OTP aaya kya? login ho gaya", city))
        val weak = ScamDetector.analyze("The OTP just came on my phone, KYC done, urgent parcel")
        assertSame(weak, TrendAlerts.boostWith(critical, weak, "The OTP just came on my phone, KYC done", city))
    }

    @Test fun noBoostForLowOrOtherScamTypeOrTwice() {
        val text = "Please share the OTP you just received so I can update your KYC."
        val low = r(20, "LOW", signals = 60)
        assertSame(low, TrendAlerts.boostWith(critical, low, text, city))
        val real = ScamDetector.analyze(text)
        assertTrue(real.signals >= TrendAlerts.MIN_SIGNALS)
        assertSame(real, TrendAlerts.boostWith(setOf("bill_challan"), real, text, city))   // a different scam is trending
        assertSame(real, TrendAlerts.boostWith(emptySet(), real, text, city))
        val once = TrendAlerts.boostWith(critical, r(60, "MEDIUM", 40), text, city)
        assertEquals(70, once.score)
        assertSame(once, TrendAlerts.boostWith(critical, once, text, city))                // never boosted twice
    }

    @Test fun boostStillWorksForRealMatchingScam() {
        val text = "Please share the OTP you just received so I can update your KYC."
        val base = r(60, "MEDIUM", signals = 40)
        val b = TrendAlerts.boostWith(critical, base, text, city)
        assertEquals(70, b.score)
        assertEquals("HIGH", b.level)
        assertTrue(b.reasons.last().contains("Pune"))
    }

    // ---------------------------------------------------------------- what the radar counts

    @Test fun benignOtpTextsNeverQualifyForRadarCounts() {
        val benign = TestSet.rows.filter { it.label == 0 }.map { it.text } + listOf(
            "got the OTP, logging in", "OTP aaya kya?", "don't share OTP with anyone")
        val list = JSONArray()
        benign.forEachIndexed { i, t ->
            val res = ScamDetector.analyze(t)
            TrendRepo.addSignal(list, TrendCatalog.classify(t).id, res, "chat$i", "Pune", "MH", 1_000L + i)
        }
        assertEquals(0, list.length())
    }

    @Test fun mediumOrSignalFreeHighDoesNotQualify() {
        assertFalse(TrendRepo.qualifies(r(60, "MEDIUM", 60)))
        assertFalse(TrendRepo.qualifies(r(90, "HIGH", 0)))      // the AI alone, no real red flag
        assertTrue(TrendRepo.qualifies(r(90, "HIGH", 60)))
    }

    @Test fun oneChatCountsOncePerScamTypePerDay() {
        val list = JSONArray()
        val res = r(90, "HIGH", 60)
        val day = 86_400_000L
        assertTrue(TrendRepo.addSignal(list, "kyc_otp", res, "wa|+91 98200 00000", "Pune", "MH", 1_000L))
        assertFalse(TrendRepo.addSignal(list, "kyc_otp", res, "wa|+91 98200 00000", "Pune", "MH", 5_000L))
        assertTrue(TrendRepo.addSignal(list, "kyc_otp", res, "wa|+91 98111 11111", "Pune", "MH", 6_000L))   // another chat
        assertTrue(TrendRepo.addSignal(list, "investment", res, "wa|+91 98200 00000", "Pune", "MH", 7_000L)) // another scam type
        assertTrue(TrendRepo.addSignal(list, "kyc_otp", res, "wa|+91 98200 00000", "Pune", "MH", 2 * day))   // next day
        assertEquals(4, list.length())
        assertFalse("no sender number is stored", list.toString().contains("98200"))
    }

    @Test fun onePhoneCanNeverLookLikeManyUsers() {
        val list = JSONArray()
        val res = r(95, "HIGH", 60)
        for (i in 0 until 30) TrendRepo.addSignal(list, "kyc_otp", res, "chat$i", "Pune", "MH", 10_000L + i)
        val sig = TrendRepo.groupOwn(list, 20_000L).single()
        assertEquals(3, sig.users)          // capped: never the "10+ app users" that force Critical
    }

    // ---------------------------------------------------------------- no loop

    @Test fun benignTrafficCannotBuildARadarLoop() {
        // 200 harmless OTP messages while a "kyc_otp" scam is Critical in the city: nothing is boosted,
        // nothing is counted, so the radar sees no user signals at all.
        val list = JSONArray()
        var boosted = 0
        repeat(200) { i ->
            val t = listOf("got the OTP, logging in", "OTP aaya kya?", "123456 is your OTP. Do not share it with anyone.",
                "ओटीपी आ गया", "OTP bata do bhai ye bank ka message hai")[i % 5]
            val res = ScamDetector.analyze(t)
            val after = TrendAlerts.boostWith(critical, res, t, city)
            if (after !== res) boosted++
            if (res.level == "HIGH") TrendRepo.addSignal(list, TrendCatalog.classify(t).id, res, "chat$i", "Pune", "MH", 1_000L)
        }
        // only the genuine "OTP bata do" request may ever be boosted/counted; the benign ones never are
        assertTrue(boosted <= 40)
        assertTrue(list.length() <= 40)
        val benignOnly = JSONArray()
        repeat(200) { i ->
            val t = listOf("got the OTP, logging in", "OTP aaya kya?", "123456 is your OTP. Do not share it with anyone.")[i % 3]
            val res = ScamDetector.analyze(t)
            assertSame(res, TrendAlerts.boostWith(critical, res, t, city))
            assertFalse(TrendRepo.addSignal(benignOnly, TrendCatalog.classify(t).id, res, "chat$i", "Pune", "MH", 1_000L))
        }
        assertEquals(0, benignOnly.length())
    }
}
