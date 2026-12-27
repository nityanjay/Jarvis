package com.nityanjay.jarvis

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import org.json.JSONArray
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/** Listens offline for "Hey Yuji". Audio is checked in memory and never saved. */
class WakeService : Service(), RecognitionListener {
    private var model: Model? = null
    private var speech: SpeechService? = null
    private var paused = false
    private var loading = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        showNotification()
        paused = intent?.action == PAUSE
        if (paused) stopListening()
        else if (model != null) listen()
        else if (!loading) {
            loading = true
            StorageService.unpack(this, "model-en", "wake-model", {
                loading = false
                model = it
                if (!paused) listen()
            }, {
                loading = false
                stopSelf()
            })
        }
        return START_NOT_STICKY
    }

    private fun showNotification() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("wake", "Hey Yuji", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = Notification.Builder(this, "wake")
            .setContentTitle("Listening for \"Hey Yuji\"")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else startForeground(1, notification)
    }

    private fun listen() {
        stopListening()
        runCatching {
            val grammar = JSONArray(WAKE_PHRASES + "[unk]").toString()
            speech = SpeechService(Recognizer(model, 16000f, grammar), 16000f).also { it.startListening(this) }
        }.onFailure { stopSelf() }
    }

    private fun stopListening() {
        speech?.stop()
        speech?.shutdown()
        speech = null
    }

    private fun heard(json: String?) {
        if (speech == null || json == null || !isWakePhrase(json)) return
        stopListening()
        // An enabled accessibility service is allowed to bring the app forward.
        val from = AgentService.instance ?: this
        from.startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("listen", true)
        )
    }

    override fun onPartialResult(hypothesis: String?) = heard(hypothesis)
    override fun onResult(hypothesis: String?) = heard(hypothesis)
    override fun onFinalResult(hypothesis: String?) = Unit
    override fun onError(exception: Exception?) = stopSelf()
    override fun onTimeout() = Unit

    override fun onDestroy() {
        stopListening()
        model?.close()
        super.onDestroy()
    }

    companion object {
        const val PAUSE = "pause"
    }
}
