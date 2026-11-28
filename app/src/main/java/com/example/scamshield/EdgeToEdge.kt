package com.example.scamshield

import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.widget.ScrollView
import android.annotation.TargetApi

/**
 * Android 15+ (API 35) draws every app behind the status bar, navigation bar and camera cut-out,
 * and Android 16 (API 36) no longer lets an app opt out. Without padding, the top of the screen
 * would sit under the status bar and the last buttons under the navigation bar.
 *
 * Older Android versions (8.0 – 14) already keep apps clear of the bars, so nothing is done there.
 */
object EdgeToEdge {

    /** Keeps a scrolling screen clear of the system bars; the content still scrolls under the nav bar. */
    fun pad(scroll: ScrollView) {
        if (Build.VERSION.SDK_INT >= 35) padApi35(scroll)
    }

    @android.annotation.SuppressLint("UseRequiresApi")
    @TargetApi(35)
    private fun padApi35(scroll: ScrollView) {
        val baseLeft = scroll.paddingLeft
        val baseTop = scroll.paddingTop
        val baseRight = scroll.paddingRight
        val baseBottom = scroll.paddingBottom
        scroll.clipToPadding = false
        scroll.setOnApplyWindowInsetsListener { v: View, insets: WindowInsets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(baseLeft + bars.left, baseTop + bars.top, baseRight + bars.right, baseBottom + bars.bottom)
            insets
        }
        scroll.requestApplyInsets()
    }
}
