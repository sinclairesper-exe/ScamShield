package com.example.scamshield

/** Name of the app's private settings file (shared by the family alert, number check and sender check). */
object AppPrefs {
    const val NAME = "scamshield"
}

/** Tiny "message bus" so the background services can push updates to the screen. */
object GuardBus {
    // Message scanning (NotificationScanService)
    var messageStatus = "Message scanning is OFF"
    var lastMessage = ""
    var messageResult = ScamResult(0, "LOW", emptyList())
    // Details of the latest warning, ready to paste into a reporting portal
    var lastReport = ""
        set(value) { field = value; lastReportTime = System.currentTimeMillis() }
    var lastReportTime = 0L
    // Scam-number check: number of the incoming call (from ScamCallScreeningService) and the last caller
    var callerNumber = ""
    var lastCaller = ""
    // Live answers from the official SEBI / MahaRERA registers for numbers / companies seen in a message
    var messageOfficial: List<String> = emptyList()
    var listener: (() -> Unit)? = null
    fun publish() = listener?.invoke()
}
