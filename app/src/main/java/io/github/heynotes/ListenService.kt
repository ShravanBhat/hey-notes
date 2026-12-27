package io.github.heynotes

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.IBinder
import android.os.Handler
import android.os.Looper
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
    private val reminders: ReminderScheduler by lazy { AlarmReminders(this) }
    private val main = Handler(Looper.getMainLooper())
    private val pending = StringBuilder()
    private val commit = Runnable { saveNote() }
    private val background = Executors.newSingleThreadExecutor()
    private val tone by lazy { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80) }
    private var speech: SpeechService? = null
    private var model: Model? = null
    private var loading = false
    private var destroyed = false
    private var failed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, notification("Say \"hey notes\""), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        if (!loading) {
            loading = true
            active = true
            show("Loading speech model, please wait")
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
            show("Listening. Say \"hey notes buy milk\"")
        }.onFailure { fail("Microphone failed: ${it.message}") }
    }

    override fun onResult(hypothesis: String) {
        val heard = JSONObject(hypothesis).optString("text")
        if (heard.isBlank()) return
        show("Heard: $heard")
        when (val action = session.onUtterance(heard)) {
            Action.Armed -> {
                tone.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
                show("Wake phrase heard. Speak your note")
            }
            is Action.Save -> append(action.text)
            Action.Ignore -> if (pending.isNotEmpty()) append(heard)
        }
    }

    /** Collects phrases until a short silence, so a pause does not cut the note. */
    private fun append(text: String) {
        pending.append(text).append(' ')
        main.removeCallbacks(commit)
        main.postDelayed(commit, 2500)
    }

    private fun saveNote() {
        val text = pending.toString().trim()
        pending.clear()
        if (text.isEmpty()) return
        val id = store.add(Note(text = text, category = organizer.categorize(text), createdAt = System.currentTimeMillis()))
        tone.startTone(ToneGenerator.TONE_PROP_ACK, 200)
        show("Saved: $text")
        val key = Settings.geminiKey(this)
        if (key.isBlank() || background.isShutdown) return
        background.execute {
            runCatching {
                val candidates = store.all().filter { it.id != id && !it.done && it.remindAt == 0L }.take(30)
                val result = GeminiRefiner(key).refine(text, candidates)
                val added = store.find(id) ?: return@runCatching
                val target = store.find(result.mergeInto)?.takeIf { !it.done && it.remindAt == 0L }
                if (target != null && result.remindAt == 0L) {
                    store.update(target.absorb(added, result.title))
                    store.delete(id)
                    show("Merged into: ${result.title}")
                } else {
                    val note = added.copy(category = result.category, title = result.title, remindAt = result.remindAt)
                    store.update(note)
                    reminders.schedule(note)
                }
            }.onSuccess { announce() }.onFailure { show("Saved. Gemini failed: ${it.message}") }
        }
    }

    override fun onPartialResult(hypothesis: String) {
        if (pending.isNotEmpty() && JSONObject(hypothesis).optString("partial").isNotBlank()) {
            main.removeCallbacks(commit)
            main.postDelayed(commit, 2500)
        }
    }

    private fun announce() = sendBroadcast(Intent(CHANGED).setPackage(packageName))

    override fun onFinalResult(hypothesis: String) = Unit
    override fun onTimeout() = Unit
    override fun onError(e: Exception) = fail("Listening failed: ${e.message}")

    private fun show(text: String) {
        status = text
        announce()
    }

    private fun fail(message: String) {
        failed = true
        show(message)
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
        active = false
        main.removeCallbacks(commit)
        saveNote()
        if (!failed) show(IDLE)
        background.shutdown()
        speech?.stop()
        speech?.shutdown()
        model?.close()
        tone.release()
        super.onDestroy()
    }

    companion object {
        const val CHANGED = "io.github.heynotes.CHANGED"
        private const val IDLE = "Not listening. Tap Start listening"

        @Volatile
        var status = IDLE
            private set

        @Volatile
        var active = false
            private set
    }
}
