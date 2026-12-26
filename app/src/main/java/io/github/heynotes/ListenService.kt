package io.github.heynotes

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.IBinder
import android.util.Log
import java.util.concurrent.Executors
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

class ListenService : Service(), RecognitionListener {
    private val session = NoteSession()
    private val organizer: NoteOrganizer = RuleOrganizer()
    private val database by lazy { SqliteNoteStore(this) }
    private val store: NoteStore get() = database
    private val updater: NoteUpdater get() = database
    private val background = Executors.newSingleThreadExecutor()
    private val tone by lazy { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80) }
    private var speech: SpeechService? = null
    private var model: Model? = null
    private var loading = false
    private var destroyed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, notification("Say \"hey notes\""), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        if (!loading) {
            loading = true
            StorageService.unpack(this, "model-en-in", "model", { loaded ->
                if (destroyed) loaded.close() else listen(loaded)
            }, { fail("Model failed: ${it.message}") })
        }
        return START_NOT_STICKY
    }

    private fun listen(loaded: Model) {
        model = loaded
        runCatching {
            speech = SpeechService(Recognizer(loaded, 16000f), 16000f).also { it.startListening(this) }
        }.onFailure { fail("Microphone failed: ${it.message}") }
    }

    override fun onResult(hypothesis: String) {
        when (val action = session.onUtterance(JSONObject(hypothesis).optString("text"))) {
            Action.Armed -> tone.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
            is Action.Save -> {
                val id = store.add(Note(text = action.text, category = organizer.categorize(action.text), createdAt = System.currentTimeMillis()))
                tone.startTone(ToneGenerator.TONE_PROP_ACK, 200)
                announce()
                refine(id, action.text)
            }
            Action.Ignore -> Unit
        }
    }

    private fun refine(id: Long, text: String) {
        val key = Settings.geminiKey(this)
        if (key.isBlank()) return
        background.execute {
            runCatching { updater.update(id, GeminiRefiner(key).refine(text)) }
                .onSuccess { announce() }
                .onFailure { Log.w("HeyNotes", "Gemini failed: ${it.message}") }
        }
    }

    private fun announce() = sendBroadcast(Intent(CHANGED).setPackage(packageName))

    override fun onPartialResult(hypothesis: String) = Unit
    override fun onFinalResult(hypothesis: String) = Unit
    override fun onTimeout() = Unit
    override fun onError(e: Exception) = fail("Listening failed: ${e.message}")

    private fun fail(message: String) {
        getSystemService(NotificationManager::class.java).notify(2, notification(message))
        stopSelf()
    }

    private fun notification(text: String): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("listen", "Listening", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, "listen")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Hey Notes")
            .setContentText(text)
            .build()
    }

    override fun onDestroy() {
        destroyed = true
        background.shutdown()
        speech?.stop()
        speech?.shutdown()
        model?.close()
        tone.release()
        super.onDestroy()
    }

    companion object { const val CHANGED = "io.github.heynotes.CHANGED" }
}
