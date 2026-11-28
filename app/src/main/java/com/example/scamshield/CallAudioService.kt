package com.example.scamshield

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * An empty accessibility service.
 *
 * Android gives ordinary apps silence from the microphone while a phone call is active; the only
 * apps allowed to capture then are accessibility services. Turning this on (Settings > Accessibility)
 * marks ScamShield as one, so CallGuardService can hear the call on speakerphone.
 * It does not read the screen or any other app.
 */
class CallAudioService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    companion object {
        fun isEnabled(context: Context): Boolean {
            val on = Settings.Secure.getString(context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return on.contains(context.packageName + "/")
        }
    }
}
