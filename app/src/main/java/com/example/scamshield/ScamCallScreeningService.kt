package com.example.scamshield

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService

/**
 * Gets the number of each INCOMING call (Android only shares it with the app the user picks as
 * "Caller ID & spam app" – the "Turn on caller check" button asks for this).
 *
 * It never blocks or rejects calls: it only remembers the number (so the live call check can compare
 * it with what the caller says) and warns at once if it is a number the user reported as a scam,
 * or an international number.
 */
class ScamCallScreeningService : CallScreeningService() {

    override fun onScreenCall(details: Call.Details) {
        try {
            val incoming = Build.VERSION.SDK_INT < 29 || details.callDirection == Call.Details.DIRECTION_INCOMING
            val number = details.handle?.schemeSpecificPart.orEmpty()
            if (incoming && number.isNotBlank()) {
                GuardBus.callerNumber = number
                GuardBus.lastCaller = number
                GuardBus.publish()
                warnIfNeeded(number)
                checkCommunity(number)
            }
        } finally {
            // Always let the call through unchanged – the user decides.
            respondToCall(details, CallResponse.Builder().build())
        }
    }

    /** Asks the community scam list about the number (background) and warns if it was reported. */
    private fun checkCommunity(number: String) {
        val app = applicationContext
        Thread {
            val v = CommunityList.lookup(app, "number", number) ?: return@Thread
            if (!v.flagged) return@Thread
            val lines = CommunityList.describe(v, "this number")
            Alerts.show(
                context = app, id = 6,
                title = if (v.verified != null) "🚫 Incoming call: number on the reviewed SCAM list"
                        else "👥 Incoming call: reported as scam by ${v.scam} users",
                shortText = "${NumberCheck.classify(number).number} – don't share OTP or send money.",
                longText = "${NumberCheck.classify(number).number}\n" + lines.joinToString("\n") +
                    "\n\nDon't share OTP, PIN or money. If you answer, keep the call on speaker.",
                loud = true,
            )
        }.start()
    }

    private fun warnIfNeeded(number: String) {
        val info = NumberCheck.classify(number)
        when {
            NumberCheck.isReported(this, number) -> Alerts.show(
                context = this, id = 4,
                title = "⛔ Incoming call from a number you reported as a SCAM",
                shortText = "${info.number} – don't share OTP or send money. / OTP या पैसे न दें।",
                longText = "${info.number} is in your reported-scam list.\nDon't share OTP, PIN or money. " +
                    "If you answer, ScamShield will keep listening (keep the call on speaker).",
                loud = true,
            )
            info.kind == NumberCheck.Kind.INTERNATIONAL -> Alerts.show(
                context = this, id = 4,
                title = "🌍 International call: ${info.number}",
                shortText = "Indian police, banks and government offices don't call from abroad.",
                longText = "This call is from outside India. Indian police, banks, RBI, SEBI and government " +
                    "offices do not call from abroad. Be careful if they claim to be one.",
                loud = false,
            )
        }
    }
}
