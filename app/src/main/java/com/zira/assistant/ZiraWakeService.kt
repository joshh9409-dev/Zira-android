package com.zira.assistant

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Main-thread shared session. Recognition is strictly local; text is discarded until
 * an exact wake phrase. A visible/resumed activity is the only action owner.
 */
object WakeSession {
    var armed by mutableStateOf(false)
        internal set
    var active by mutableStateOf(false)
        private set
    var status by mutableStateOf("Text only")
        internal set
    var hold = false
    private var deadline = 0L
    var listener: Listener? = null

    interface Listener {
        fun onWake()
        fun onVoiceCommand(text: String)
        fun onVoiceEnded()
    }
    fun activate(context: Context): Boolean {
        if (!armed || listener == null || !InteractionGuard.unlocked(context)) return false
        active = true
        touch()
        status = "Voice conversation"
        listener?.onWake()
        return true
    }
    fun touch() { if (active) deadline = SystemClock.elapsedRealtime() + 30_000L }
    fun expired(): Boolean = active && !hold && SystemClock.elapsedRealtime() >= deadline
    fun end() {
        val wasActive = active || hold
        active = false
        hold = false
        deadline = 0L
        if (wasActive) listener?.onVoiceEnded()
    }
    fun pauseCapture() { hold = true }
    fun resumeCapture() { hold = false; touch() }
}

/** Optional foreground service. Android may stop it or reject on-device recognition.
 * No audio recording, audio upload, cloud recognizer, wake-on-boot or lock-screen commands.
 */
class ZiraWakeService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var nextStart = 0L
    private var started = 0L
    private var lastNotice = ""
    private var stopped = false
    private var unsupported = false
    private var failures = 0
    private val clock = object : Runnable {
        override fun run() {
            if (stopped) return
            tick()
            handler.postDelayed(this, 250L)
        }
    }
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                WakeSession.end()
                release()
                update("Locked — microphone off")
            } else tick()
        }
    }
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(CHANNEL, "Zira wake word", NotificationManager.IMPORTANCE_LOW)
        channel.description = "Shows when optional local wake detection is enabled."
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver,filter,Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(screenReceiver,filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { stopNow(); return START_NOT_STICKY }
        if (intent?.action != START || !InteractionGuard.unlocked(this) ||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopNow(); return START_NOT_STICKY
        }
        // Starting is explicitly requested from a visible activity.
        try { startForeground(ID, notification("Starting local wake detection")) }
        catch (_: Exception) { stopNow(); return START_NOT_STICKY }
        if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            unsupported = true
            WakeSession.status = "Offline speech not available on this phone"
            stopNow()
            return START_NOT_STICKY
        }
        WakeSession.armed = true
        stopped = false
        handler.removeCallbacks(clock)
        handler.post(clock)
        return START_NOT_STICKY
    }

    private fun tick() {
        if (!WakeSession.armed || stopped) return
        if (!InteractionGuard.unlocked(this)) {
            WakeSession.end(); release(); update("Locked — microphone off"); return
        }
        if (InteractionGuard.conserve(this)) {
            WakeSession.end(); release(); update("Battery/thermal protection — microphone off"); return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopNow(); return
        }
        if (WakeSession.expired()) WakeSession.end()
        if (WakeSession.hold) { release(); update("Voice paused while Zira responds"); return }
        if (WakeSession.active && WakeSession.listener == null) WakeSession.end()
        if (listening && SystemClock.elapsedRealtime() - started > 17_000L) {
            release(); nextStart = SystemClock.elapsedRealtime() + 650L
        }
        if (!listening && SystemClock.elapsedRealtime() >= nextStart) listen()
    }

    private fun listen() {
        if (Build.VERSION.SDK_INT < 31 || !InteractionGuard.unlocked(this)) return
        try {
            val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            recognizer = r
            r.setRecognitionListener(object : RecognitionListener {
                private fun current() = recognizer === r && WakeSession.armed && !stopped
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {} // never act on partial text
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onError(error: Int) {
                    if (!current()) return
                    finished()
                    if (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                        error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                        error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        WakeSession.status = "Offline UK speech unavailable; check Android speech settings"
                        unsupported = true; stopNow()
                    } else if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        failures = 0
                    } else {
                        failures++
                        if (failures >= 5) {
                            WakeSession.status = "Local speech paused; enable wake detection again"
                            unsupported = true; stopNow()
                        } else nextStart = SystemClock.elapsedRealtime() + (failures * 1800L)
                    }
                }
                override fun onResults(results: Bundle?) {
                    if (!current()) return
                    val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                    finished()
                    failures = 0
                    if (!InteractionGuard.unlocked(this@ZiraWakeService) || WakeSession.hold) return
                    val normalized = words.lowercase(Locale.UK).replace(Regex("[.!?,]+"), "").trim()
                    if (!WakeSession.active) {
                        // Exactly the configured phrase; other audio/text is never stored or sent.
                        if (normalized == "hey zira") {
                            if (!WakeSession.activate(this@ZiraWakeService)) {
                                update("Wake heard — open Zira and say Hey Zira")
                                nextStart = SystemClock.elapsedRealtime() + 3000L
                            }
                        }
                    } else if (normalized in setOf("stop voice","stop listening","go silent","be quiet")) {
                        WakeSession.end(); update("Waiting for Hey Zira")
                    } else if (words.isNotBlank() && WakeSession.listener != null) {
                        WakeSession.touch()
                        WakeSession.listener?.onVoiceCommand(words)
                    }
                }
            })
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            if (!InteractionGuard.unlocked(this)) { release(); return }
            listening = true; started = SystemClock.elapsedRealtime()
            r.startListening(i)
            update(if (WakeSession.active) "Listening for your command" else "Waiting for Hey Zira")
        } catch (_: Exception) {
            WakeSession.status = "Offline recognizer unavailable"
            unsupported = true; stopNow()
        }
    }
    private fun finished() {
        // Defer destruction until the recognizer callback returns; ignore late callbacks.
        val r = recognizer
        recognizer = null; listening = false
        handler.post { runCatching { r?.destroy() } }
        nextStart = SystemClock.elapsedRealtime() + 700L
    }
    private fun release() {
        val r = recognizer
        recognizer = null; listening = false
        if (r != null) { runCatching { r.cancel() }; runCatching { r.destroy() } }
    }
    private fun update(message: String) {
        WakeSession.status = message
        if (lastNotice == message) return
        lastNotice = message
        runCatching { getSystemService(NotificationManager::class.java).notify(ID,notification(message)) }
    }
    private fun notification(message: String): Notification {
        val open = PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this,1,Intent(this,ZiraWakeService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.zira_mic_status)
            .setContentTitle("Zira • local wake word").setContentText(message)
            .setContentIntent(open).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(Notification.Action.Builder(null,"Stop microphone",stop).build()).build()
    }
    private fun stopNow() {
        stopped = true
        handler.removeCallbacks(clock); release(); WakeSession.end(); WakeSession.armed = false
        if (!unsupported) WakeSession.status = "Text only"
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }
    override fun onDestroy() {
        stopped = true
        handler.removeCallbacksAndMessages(null); release(); WakeSession.end(); WakeSession.armed = false
        if (!unsupported) WakeSession.status = "Text only"
        runCatching { unregisterReceiver(screenReceiver) }
        super.onDestroy()
    }
    companion object {
        private const val ID = 510
        private const val CHANNEL = "zira_wake"
        const val START = "com.zira.assistant.START_WAKE"
        const val STOP = "com.zira.assistant.STOP_WAKE"
    }
}
