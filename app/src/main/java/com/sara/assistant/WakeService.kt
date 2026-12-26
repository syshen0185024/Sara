package com.sara.assistant

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.*
import java.util.Locale

class WakeService : Service(), RecognitionListener {
    private val scope = MainScope()
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private lateinit var tts: TextToSpeech
    private var lock: PowerManager.WakeLock? = null
    private var awake = false
    private val restart = Runnable { listen() }

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (recognizer != null) return START_NOT_STICKY
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("wake", "Sara", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "wake").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Sara শুনছে").setContentText("বলুন: Hello Sara").build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        lock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sara:wake").apply { acquire(60 * 60 * 1000L) }
        tts = TextToSpeech(this) { if (it == TextToSpeech.SUCCESS) tts.language = Locale("bn", "BD") }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(u: String?) {}
            override fun onDone(u: String?) { again() }
            @Deprecated("Deprecated in Java") override fun onError(u: String?) { again() }
        })
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { it.setRecognitionListener(this) }
        listen()
        return START_NOT_STICKY
    }

    private fun listen() {
        recognizer?.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD"))
    }
    private fun again(delay: Long = 500) { handler.removeCallbacks(restart); handler.postDelayed(restart, delay) }
    private fun speak(t: String) {
        val m = mode(this); tts.setPitch(m.pitch); tts.setSpeechRate(m.rate)
        if (tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "sara") != TextToSpeech.SUCCESS) again()
    }

    override fun onResults(b: Bundle) {
        val text = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
        val wake = Regex("(hello|হ্যালো)\\s*(sara|সারা)", RegexOption.IGNORE_CASE)
        val called = wake.containsMatchIn(text)
        val command = text.replace(wake, "").trim()
        when {
            (awake || called) && command.isNotEmpty() -> { awake = false; scope.launch { speak(ask(this@WakeService, command)) } }
            called -> { awake = true; speak("জি, বলুন") }
            else -> again()
        }
    }
    override fun onError(error: Int) {
        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) stopSelf() else again(1500)
    }
    override fun onReadyForSpeech(p: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(r: Float) {}
    override fun onBufferReceived(b: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onPartialResults(b: Bundle?) {}
    override fun onEvent(t: Int, b: Bundle?) {}

    override fun onDestroy() {
        handler.removeCallbacks(restart); scope.cancel(); recognizer?.destroy()
        if (::tts.isInitialized) tts.shutdown()
        lock?.let { if (it.isHeld) it.release() }
    }
}
