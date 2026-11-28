package com.example.scamshield

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager

/** Tiny "message bus" so the service can push updates to the screen. */
object GuardBus {
    var status = "Protection is OFF"
    var transcript = ""
    var result = ScamResult(0, "LOW", emptyList())
    // Message scanning (NotificationScanService)
    var messageStatus = "Message scanning is OFF"
    var lastMessage = ""
    var messageResult = ScamResult(0, "LOW", emptyList())
    // Details of the latest warning, ready to paste into a reporting portal
    var lastReport = ""
        set(value) { field = value; lastReportTime = System.currentTimeMillis() }
    var lastReportTime = 0L
    // Scam-number check: number of the call in progress (from ScamCallScreeningService) and the last caller
    var callerNumber = ""
    var lastCaller = ""
    // Live answers from the official SEBI / MahaRERA registers for numbers / companies heard in the call
    var official: List<String> = emptyList()
    var messageOfficial: List<String> = emptyList()
    var listener: (() -> Unit)? = null
    fun publish() = listener?.invoke()
}

/**
 * Runs in the background (as a foreground service with a notification).
 *  1. Watches the phone's call state (ringing / in call / idle).
 *  2. When a call starts, it turns on speech-to-text.
 *  3. Every new sentence is sent to ScamDetector; on HIGH risk it alerts the user.
 */
class CallGuardService : Service() {

    companion object {
        const val ACTION_PROTECT = "protect"      // auto-listen whenever a call is active
        const val ACTION_LISTEN_NOW = "listen"    // listen immediately (demo)
        const val ACTION_STOP = "stop"
        const val PREFS = "scamshield"
        const val KEY_SPEECH_LANG = "speech_lang"
        private const val CH_ONGOING = "guard_ongoing"
        private const val ID_ONGOING = 1
        private const val ID_ALERT = 2
    }

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var manualMode = false
    private var inCall = false
    // Call-sound test: can ScamShield hear the call now that it is an accessibility service?
    @Volatile private var probing = false
    @Volatile private var probeSeconds = 0
    @Volatile private var probeLoudSeconds = 0
    @Volatile private var probeLoudest = 0
    /**
     * Android 13+: ScamShield records the call itself (allowed because it is an accessibility service)
     * and pipes that audio into speech-to-text. Without this, speech-to-text runs inside Google's app,
     * which is not an accessibility service, so it only hears silence during a call.
     */
    @Volatile private var feedingCallAudio = false
    private val pipeLock = Any()
    private var pipeRead: ParcelFileDescriptor? = null
    private var pipeWrite: ParcelFileDescriptor? = null
    private val pcmBytes = ByteArray(16000 / 4 * 2)
    /** When the service started, so the notification can show how long it has been running. */
    private val startedAt = System.currentTimeMillis()
    private var alerted = false
    private var finalText = ""
    /** SEBI / RERA numbers and company names already looked up in this call (each looked up once). */
    private val lookedUp = HashSet<String>()
    private var telephonyCallback: Any? = null   // TelephonyCallback or PhoneStateListener
    /** Errors in a row from speech-to-text: "hard" = something is broken, "silent" = it heard nothing. */
    private var hardErrors = 0
    private var silentRounds = 0
    /** If speech-to-text gives no sign of life for a while (it can hang when a call connects), restart it. */
    private val watchdog = Runnable {
        if (listening) {
            recreateRecognizer()
            listenOnce()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ScamDetector.init(this)
        Verifier.init(this)
        createChannels()
        Thread { CommunityList.refreshVerified(applicationContext) }.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopEverything()
                return START_NOT_STICKY
            }
            ACTION_LISTEN_NOW -> {
                if (!goForeground("Listening (demo mode)…")) {
                    // Android refused the microphone foreground service (e.g. mic permission missing):
                    // stop cleanly instead of carrying on without a foreground notification.
                    GuardBus.status = "Could not start listening – allow the microphone and try again"
                    GuardBus.publish()
                    stopSelf()
                    return START_NOT_STICKY
                }
                manualMode = true
                resetSession()
                startRecognizer()
                setStatus("🎙 Listening now (demo). Put the call on speaker.")
            }
            else -> { // ACTION_PROTECT
                if (!goForeground("Protection ON – waiting for a call")) {
                    // Android restarted the service in the background and won't allow the microphone from there
                    GuardBus.status = "Protection stopped by Android – open ScamShield and tap Start protection again"
                    GuardBus.publish()
                    stopSelf()
                    return START_NOT_STICKY
                }
                manualMode = false
                setStatus("🛡 Protection ON – will listen automatically during calls")
                registerCallWatcher()
            }
        }
        return START_STICKY
    }

    // ---------------- Call state ----------------

    private fun registerCallWatcher() {
        if (telephonyCallback != null) return
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            setStatus("Phone permission missing – use 'Listen now' instead")
            return
        }
        val tm = getSystemService(TelephonyManager::class.java)
        if (Build.VERSION.SDK_INT >= 31) {
            val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) = onCallState(state)
            }
            tm.registerTelephonyCallback(mainExecutor, cb)
            telephonyCallback = cb
        } else {
            @Suppress("DEPRECATION")
            val l = object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) = onCallState(state)
            }
            @Suppress("DEPRECATION")
            tm.listen(l, PhoneStateListener.LISTEN_CALL_STATE)
            telephonyCallback = l
        }
    }

    private fun unregisterCallWatcher() {
        val tm = getSystemService(TelephonyManager::class.java)
        val cb = telephonyCallback ?: return
        if (Build.VERSION.SDK_INT >= 31 && cb is TelephonyCallback) {
            tm.unregisterTelephonyCallback(cb)
        } else if (cb is PhoneStateListener) {
            @Suppress("DEPRECATION")
            tm.listen(cb, PhoneStateListener.LISTEN_NONE)
        }
        telephonyCallback = null
    }

    private fun onCallState(state: Int) {
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> setStatus("📞 Incoming call…")
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (inCall) return   // already handling this call
                inCall = true
                resetSession()
                setStatus("📞 Call active – starting to listen (keep it on speaker)")
                // Give the phone a moment to switch to call audio; starting at once can hang speech-to-text.
                handler.postDelayed({
                    if (inCall && CallAudioService.isEnabled(this)) {
                        if (Build.VERSION.SDK_INT >= 33) startCallAudioListening() else startProbe()
                    } else if (inCall) {
                        startRecognizer()
                        setStatus("📞 Call active – analysing (keep it on speaker)")
                    }
                }, 1500)
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                GuardBus.callerNumber = ""
                // Android also reports IDLE right after we start watching (no call yet):
                // only say "Call ended" if a call was really active.
                if (inCall && !manualMode && probing && feedingCallAudio) {
                    stopCallAudio()
                    stopRecognizer()
                    handler.removeCallbacksAndMessages(null)
                    setStatus("🛡 Call ended. Last risk: ${GuardBus.result.level}" +
                        " (call sound heard in $probeLoudSeconds of $probeSeconds s)")
                } else if (inCall && !manualMode && probing) {
                    probing = false
                    handler.removeCallbacksAndMessages(null)
                    setStatus("🧪 Call-sound test result: " +
                        (if (probeLoudSeconds > 0) "HEARD the call ✔" else "only SILENCE ✖") +
                        " – sound in $probeLoudSeconds of $probeSeconds seconds, loudest $probeLoudest / 32767")
                } else if (inCall && !manualMode) {
                    stopRecognizer()
                    handler.removeCallbacksAndMessages(null)
                    setStatus("🛡 Call ended. Last risk: ${GuardBus.result.level}")
                } else if (!manualMode) {
                    setStatus("🛡 Protection ON – will listen automatically during calls")
                }
                inCall = false
            }
        }
    }

    // ---------------- Call-sound test ----------------

    /**
     * Records the microphone ourselves during a call and measures how loud it is each second.
     * If the numbers stay near 0, Android is giving us silence; if they jump when someone speaks,
     * ScamShield can hear the call and our own speech-to-text can be added on top.
     */
    @android.annotation.SuppressLint("MissingPermission")
    private fun startProbe() {
        if (probing) return
        probing = true
        probeSeconds = 0; probeLoudSeconds = 0; probeLoudest = 0
        setStatus("🧪 Call-sound test starting… (keep the call on speaker)")
        Thread {
            val rate = 16000
            var rec: AudioRecord? = null
            try {
                val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, rate * 2))
                if (rec.state != AudioRecord.STATE_INITIALIZED) {
                    handler.post { setStatus("🧪 Call-sound test: the microphone could not be opened") }
                    return@Thread
                }
                rec.startRecording()
                val buf = ShortArray(rate / 4)
                var peak = 0
                var samples = 0
                while (probing) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n < 0) break
                    if (feedingCallAudio && n > 0) writePcm(buf, n)
                    for (i in 0 until n) {
                        val a = Math.abs(buf[i].toInt())
                        if (a > peak) peak = a
                    }
                    samples += n
                    if (samples >= rate) {
                        val p = peak
                        probeSeconds++
                        if (p > 600) probeLoudSeconds++
                        if (p > probeLoudest) probeLoudest = p
                        peak = 0; samples = 0
                        handler.post {
                            // While feeding speech-to-text, show the level only until the first words arrive
                            if (probing && (!feedingCallAudio || finalText.isBlank())) setStatus("🧪 Call-sound test: level $p / 32767 – " +
                                (if (p > 600) "HEARING sound ✔" else "silence ✖") +
                                "  (sound in $probeLoudSeconds of $probeSeconds s)")
                        }
                    }
                }
            } catch (e: Exception) {
                handler.post { setStatus("🧪 Call-sound test failed: ${e.javaClass.simpleName}") }
            } finally {
                try { rec?.stop() } catch (e: Exception) { }
                rec?.release()
            }
        }.start()
    }

    // ---------------- Our own call audio -> speech-to-text (Android 13+) ----------------

    @android.annotation.TargetApi(33)
    private fun startCallAudioListening() {
        feedingCallAudio = true
        startProbe()        // records the call (VOICE_RECOGNITION) and measures the level
        startRecognizer()   // listenOnce() hands the recorded audio to speech-to-text
        setStatus("📞 Call active – listening through call audio access (keep it on speaker)")
    }

    private fun stopCallAudio() {
        probing = false
        feedingCallAudio = false
        closePipe()
    }

    /** New pipe for each speech-to-text round. The write end is non-blocking so recording never stalls. */
    @android.annotation.TargetApi(33)
    private fun openPipe(): ParcelFileDescriptor? = synchronized(pipeLock) {
        closePipeLocked()
        try {
            val p = ParcelFileDescriptor.createPipe()
            Os.fcntlInt(p[1].fileDescriptor, OsConstants.F_SETFL, OsConstants.O_NONBLOCK)
            pipeRead = p[0]
            pipeWrite = p[1]
            p[0]
        } catch (e: Exception) {
            null
        }
    }

    private fun closePipe() = synchronized(pipeLock) { closePipeLocked() }

    private fun closePipeLocked() {
        try { pipeWrite?.close() } catch (e: Exception) { }
        try { pipeRead?.close() } catch (e: Exception) { }
        pipeWrite = null
        pipeRead = null
    }

    /** 16-bit little-endian PCM into the pipe. If speech-to-text isn't reading right now, the chunk is dropped. */
    private fun writePcm(buf: ShortArray, n: Int) {
        synchronized(pipeLock) {
            val fd = pipeWrite?.fileDescriptor ?: return
            for (i in 0 until n) {
                val v = buf[i].toInt()
                pcmBytes[2 * i] = (v and 0xFF).toByte()
                pcmBytes[2 * i + 1] = ((v shr 8) and 0xFF).toByte()
            }
            try {
                Os.write(fd, pcmBytes, 0, n * 2)
            } catch (e: ErrnoException) {
                // EAGAIN: pipe full (speech-to-text between rounds) / EPIPE: it closed this round – both are fine
            } catch (e: Exception) { }
        }
    }

    // ---------------- Speech-to-text loop ----------------

    private fun startRecognizer() {
        if (listening) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setStatus("Speech recognition not available on this phone")
            return
        }
        listening = true
        hardErrors = 0
        silentRounds = 0
        if (recognizer == null) recreateRecognizer()
        listenOnce()
    }

    private fun recreateRecognizer() {
        try { recognizer?.destroy() } catch (e: Exception) { }
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(recognitionListener)
        }
    }

    private fun armWatchdog() {
        handler.removeCallbacks(watchdog)
        handler.postDelayed(watchdog, 12000)
    }

    private fun listenOnce() {
        if (!listening) return
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            // Chosen on the main screen: "en-IN" (English) or "hi-IN" (Hindi / Hinglish)
            val lang = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_SPEECH_LANG, "en-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            // Android 13+: give speech-to-text the call audio we recorded instead of letting it open the mic
            if (feedingCallAudio && Build.VERSION.SDK_INT >= 33) {
                openPipe()?.let { src ->
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, src)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, 16000)
                }
            }
        }
        armWatchdog()
        try {
            recognizer?.startListening(i)
        } catch (e: Exception) {
            setStatus("Microphone could not start: ${e.javaClass.simpleName}")
        }
    }

    private fun stopRecognizer() {
        listening = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.cancel()
    }

    // SpeechRecognizer stops after each sentence/silence, so we restart it in a loop.
    private val recognitionListener = object : RecognitionListener {
        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            hardErrors = 0
            if (!text.isNullOrBlank()) {
                silentRounds = 0
                finalText = (finalText + " " + text).trim()
                analyze(finalText)
            }
            handler.postDelayed({ listenOnce() }, 250)
        }

        override fun onPartialResults(partial: Bundle?) {
            val text = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!text.isNullOrBlank()) {
                silentRounds = 0
                armWatchdog()
                // Half-heard words change too often to be scored: only show them.
                // The score is updated when the sentence is finished (onResults).
                GuardBus.transcript = (finalText + " " + text).trim()
                GuardBus.publish()
            }
        }

        override fun onError(error: Int) {
            if (!listening) return
            val quiet = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            if (quiet) {
                // "No match" / "timeout" happen all the time during silence – just restart.
                hardErrors = 0
                silentRounds++
                if (silentRounds == 4 && finalText.isBlank()) {
                    setStatus("🎙 Listening but hearing nothing – is the call on SPEAKER? " +
                        "(If it is, Android is hiding the call sound from apps)")
                }
            } else {
                hardErrors++
                val why = when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        "Android blocked the microphone – open ScamShield and tap Listen now"
                    SpeechRecognizer.ERROR_AUDIO -> "the microphone is busy with the call"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "speech-to-text needs internet"
                    else -> "speech-to-text error $error"
                }
                if (hardErrors >= 2) setStatus("⚠️ Can't listen: $why (retrying)")
                // A stuck recogniser often recovers only when it is created again
                if (hardErrors % 3 == 0) recreateRecognizer()
            }
            val delay = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1000L else 400L
            handler.postDelayed({ listenOnce() }, delay)
        }

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    // ---------------- Detection + alerts ----------------

    private fun analyze(transcript: String) {
        // AI + rules on the words, then the scam-number check on who is calling
        val now = TrendAlerts.boost(this,
            NumberCheck.adjust(this, ScamDetector.analyzeCall(transcript), GuardBus.callerNumber, transcript), transcript)
        // Once a scam sign is heard the risk doesn't fall again during this call (the scammer doesn't become honest)
        val before = GuardBus.result
        val r = if (now.score >= before.score) now
                else before.copy(reasons = (before.reasons + now.reasons).distinct())
        GuardBus.transcript = transcript
        GuardBus.result = r
        GuardBus.publish()
        updateOngoing(if (r.waiting && r.score == 0) "🎙 Listening… need a few more words" else "Scam risk: ${r.level} (${r.score}%)")
        if (r.level == "HIGH" && !alerted) {
            alerted = true
            showScamAlert(r)
            TrendRepo.recordMatch(this, transcript, r)   // feeds the Scam radar trend score
        }
        lookupOfficial(transcript)
    }

    /**
     * When a SEBI / RERA number or a company name is heard, check it in the official register
     * (background thread, needs internet) and warn if it is fake, revoked or the phone doesn't match.
     */
    private fun lookupOfficial(transcript: String) {
        val ex = Verifier.extract(transcript)
        val fresh = Verifier.Extracted(
            ex.sebiNos.filter { lookedUp.add(it.uppercase()) }, ex.reraNos.filter { lookedUp.add(it.uppercase()) },
            ex.otherRera.filter { lookedUp.add(it.uppercase()) }, ex.companies.filter { lookedUp.add(it.uppercase()) })
        if (fresh.isEmpty) return
        val caller = GuardBus.callerNumber
        Thread {
            val lines = OfficialLookup.lookup(fresh, caller, applicationContext)
            if (lines.isEmpty()) return@Thread
            handler.post {
                GuardBus.official = (GuardBus.official + lines).distinct()
                GuardBus.publish()
            }
            val bad = lines.filter { it.startsWith("❌") || it.startsWith("⛔") || it.startsWith("⚠️ The number") || it.startsWith("❓") ||
                it.contains("🚫") || it.contains("👥 Reported") }
            Alerts.show(
                context = this, id = 5,
                title = if (bad.isNotEmpty()) "❌ Official check: something doesn't match" else "🔎 Official register check",
                shortText = lines.first().take(120),
                longText = lines.joinToString("\n") + "\n\nSource: sebi.gov.in / maharera.maharashtra.gov.in (live)",
                loud = bad.isNotEmpty(),
            )
        }.start()
    }

    private fun showScamAlert(r: ScamResult) {
        val body = r.reasons.joinToString("\n") { "• " + it.substringBefore("  (") }
        GuardBus.lastReport = Report.buildText("Phone call", GuardBus.callerNumber, r, GuardBus.transcript)
        val familyNote = FamilyAlert.maybeSend(this, "call", "phone call", r)
        val checks = Verifier.check(GuardBus.transcript)
        Alerts.show(
            context = this,
            id = ID_ALERT,
            title = "⚠️ Possible SCAM call – AI: ${r.score}% scam",
            shortText = "Do NOT share OTP or send money. / OTP या पैसे न दें।",
            longText = "Do NOT share OTP or send money. Hang up and call the official number.\n" +
                "OTP या पैसे किसी को न दें। कॉल काटें और असली नंबर पर खुद फोन करें।\n" +
                "Help: 1930 / cybercrime.gov.in\n\n$body" +
                (if (checks.isNotEmpty()) "\n\n" + checks.joinToString("\n") else "") +
                (familyNote?.let { "\n\n$it" } ?: ""),
            loud = true,
            familyText = if (familyNote == null) FamilyAlert.message("phone call", r) else null,
        )
    }

    private fun resetSession() {
        finalText = ""
        alerted = false
        lookedUp.clear()
        GuardBus.official = emptyList()
        GuardBus.transcript = ""
        GuardBus.result = ScamResult(0, "LOW", emptyList())
        GuardBus.publish()
    }

    private fun setStatus(s: String) {
        GuardBus.status = s
        GuardBus.publish()
        updateOngoing(s)
    }

    private fun stopEverything() {
        stopCallAudio()
        stopRecognizer()
        recognizer?.destroy()
        recognizer = null
        unregisterCallWatcher()
        manualMode = false
        setStatus("Protection is OFF")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopCallAudio()
        stopRecognizer()
        recognizer?.destroy()
        unregisterCallWatcher()
        super.onDestroy()
    }

    // ---------------- Notifications ----------------

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_ONGOING, "Protection status", NotificationManager.IMPORTANCE_LOW))
    }

    private fun ongoingNotification(text: String): Notification =
        Notification.Builder(this, CH_ONGOING)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("🛡 ScamShield is running in the background")
            .setWhen(startedAt)
            .setShowWhen(true)
            .setUsesChronometer(true)   // live timer: if it keeps counting, the app is alive
            .setOnlyAlertOnce(true)
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openAppIntent())
            .build()

    /** Returns false if Android refuses (it does when the service is restarted in the background). */
    private fun goForeground(text: String): Boolean {
        val n = ongoingNotification(text)
        return try {
            if (Build.VERSION.SDK_INT >= 30) {   // FOREGROUND_SERVICE_TYPE_MICROPHONE exists from Android 11 (API 30)
                startForeground(ID_ONGOING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(ID_ONGOING, n)
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun updateOngoing(text: String) {
        if (GuardBus.status == "Protection is OFF") return
        getSystemService(NotificationManager::class.java).notify(ID_ONGOING, ongoingNotification(text))
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}
