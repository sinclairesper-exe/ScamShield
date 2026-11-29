package com.example.scamshield

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The family gets an automatic SMS only for a HIGH result with real scam signs. */
class FamilyAlertTest {
    @Before fun model() = TestSet.useRealModel()

    private fun res(score: Int, level: String, signals: Int, flagged: Boolean = false) =
        ScamResult(score, level, emptyList(), usedAi = true, signals = signals, flagged = flagged)

    @Test fun genuineHighSends() {
        assertTrue(FamilyAlert.worthAutoSms(res(90, "HIGH", signals = 60)))
        assertTrue(FamilyAlert.worthAutoSms(res(80, "HIGH", signals = 30)))
        assertTrue(FamilyAlert.worthAutoSms(res(95, "HIGH", signals = 0, flagged = true)))   // already-flagged number
    }

    @Test fun highWithoutRealSignsDoesNotSend() {
        assertFalse(FamilyAlert.worthAutoSms(res(92, "HIGH", signals = 0)))    // only the AI's feeling / everyday words
        assertFalse(FamilyAlert.worthAutoSms(res(90, "HIGH", signals = 20)))   // below one strong flag
    }

    @Test fun notHighDoesNotSend() {
        assertFalse(FamilyAlert.worthAutoSms(res(60, "MEDIUM", signals = 60)))
        assertFalse(FamilyAlert.worthAutoSms(res(10, "LOW", signals = 60, flagged = true)))
    }

    @Test fun realTextsThroughTheDetector() {
        // genuine requests / scams → send
        for (t in listOf("OTP bata do", "share the code you received", "ओटीपी बताइए",
            "Join our VIP Telegram group. Guaranteed returns of 30% per month, zero risk."))
            assertTrue("should send: $t", FamilyAlert.worthAutoSms(ScamDetector.analyze(t)))
        // OTP chat, warnings, bank SMS, everyday words → never
        for (t in listOf("got the OTP, logging in", "OTP aaya kya?", "don't share OTP with anyone",
            "123456 is your OTP for login. Do not share it with anyone.", "I need the report urgently, parcel and income tax",
            "The pin code of our area is 411001"))
            assertFalse("should NOT send: $t", FamilyAlert.worthAutoSms(ScamDetector.analyze(t)))
    }
}
