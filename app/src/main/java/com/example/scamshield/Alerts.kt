package com.example.scamshield

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator

/** One place for all scam warnings: notification + vibration + beep. */
object Alerts {
    private const val CH_ALERT = "guard_alert"   // HIGH risk: loud
    private const val CH_WARN = "guard_warn"     // MEDIUM risk: quiet

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "Scam alerts (high risk)", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(
            NotificationChannel(CH_WARN, "Scam warnings (medium risk)", NotificationManager.IMPORTANCE_DEFAULT))
    }

    /**
     * @param loud true for HIGH risk → vibrate + beep + pop-up notification.
     */
    /**
     * @param familyText if given and a family contact is saved, adds a "Tell family" button
     *                   that opens the SMS app with this text ready.
     */
    fun show(context: Context, id: Int, title: String, shortText: String, longText: String, loud: Boolean,
             familyText: String? = null, actions: List<Notification.Action>? = null) {
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val builder = Notification.Builder(context, if (loud) CH_ALERT else CH_WARN)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText(shortText)
            .setStyle(Notification.BigTextStyle().bigText(longText))
            .setColor(if (loud) 0xFFD32F2F.toInt() else 0xFFF9A825.toInt())
            .setContentIntent(open)
            .setAutoCancel(true)

        // One-tap actions right on the alert (a caller can give its own, max 3 are shown)
        if (actions != null) actions.take(3).forEach { builder.addAction(it) } else {
        builder.addAction(action(context, android.R.drawable.ic_menu_call, "Call 1930",
            Report.pending(context, Report.dialIntent(), id * 10 + 1)))
        builder.addAction(action(context, android.R.drawable.ic_menu_send, "Report",
            Report.pending(context, Report.webIntent(Report.SANCHAR_SAATHI_URL), id * 10 + 2)))
        if (familyText != null && FamilyAlert.hasContact(context)) {
            builder.addAction(action(context, android.R.drawable.ic_menu_myplaces, "Tell family",
                Report.pending(context, FamilyAlert.composeIntent(context, familyText), id * 10 + 3)))
        }
        }
        context.getSystemService(NotificationManager::class.java).notify(id, builder.build())

        if (loud) {
            context.getSystemService(Vibrator::class.java)?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 200, 400), -1))
            beep()
        }
    }

    private fun action(c: Context, icon: Int, label: String, pi: PendingIntent): Notification.Action =
        Notification.Action.Builder(Icon.createWithResource(c, icon), label, pi).build()

    private fun beep() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
            tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1500)
            Handler(Looper.getMainLooper()).postDelayed({ tone.release() }, 1800)
        } catch (e: RuntimeException) {
            // Some phones block tones during calls – vibration still works.
        }
    }
}
