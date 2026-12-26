package io.github.heynotes

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.widget.*
import androidx.core.content.ContextCompat

class MainActivity : Activity() {
    private val store: NoteStore by lazy { SqliteNoteStore(this) }
    private lateinit var list: ListView
    private var notes = emptyList<Note>()
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = refresh()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val start = Button(this).apply { text = "Start listening"; setOnClickListener { start() } }
        val stop = Button(this).apply {
            text = "Stop"
            setOnClickListener { stopService(Intent(context, ListenService::class.java)) }
        }
        val key = Button(this).apply { text = "Gemini API key"; setOnClickListener { askKey() } }
        list = ListView(this)
        list.setOnItemLongClickListener { _, _, position, _ ->
            AlertDialog.Builder(this).setMessage("Delete this note?")
                .setPositiveButton("Delete") { _, _ -> store.delete(notes[position].id); refresh() }
                .setNegativeButton("Cancel", null).show()
            true
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(start)
            addView(stop)
            addView(key)
            addView(list)
        })
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(this, receiver, IntentFilter(ListenService.CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        refresh()
    }

    override fun onStop() {
        unregisterReceiver(receiver)
        super.onStop()
    }

    private fun refresh() {
        notes = store.all()
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, notes.map { "[${it.category}] " + if (it.title.isEmpty()) it.text else "${it.title}\n${it.text}" })
    }

    private fun askKey() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = "Paste key. Leave empty to turn Gemini off."
        }
        AlertDialog.Builder(this).setTitle("Gemini API key").setView(input)
            .setPositiveButton("Save") { _, _ -> Settings.saveGeminiKey(this, input.text.toString().trim()) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun start() {
        if (granted(Manifest.permission.RECORD_AUDIO)) {
            startForegroundService(Intent(this, ListenService::class.java))
            return
        }
        val wanted = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        requestPermissions(wanted.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (granted(Manifest.permission.RECORD_AUDIO)) start()
    }
}
