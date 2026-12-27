package io.github.heynotes

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.format.DateFormat
import android.view.View
import android.widget.*
import androidx.core.content.ContextCompat
import java.util.Calendar
import android.provider.Settings as SystemSettings

class MainActivity : Activity() {
    private val store: NoteStore by lazy { SqliteNoteStore(this) }
    private val reminders: ReminderScheduler by lazy { AlarmReminders(this) }
    private val categories = RuleOrganizer.DEFAULT.map { it.first } + "Other"
    private lateinit var status: TextView
    private lateinit var setup: Button
    private lateinit var cards: LinearLayout
    private var filter = "All"
    private var search = ""
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = refresh()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: String) = GradientDrawable().apply { setColor(Color.parseColor(color)); cornerRadius = dp(14).toFloat() }
    private fun label(value: String, size: Float, color: String = "#F2F2F7") =
        TextView(this).apply { text = value; textSize = size; setTextColor(Color.parseColor(color)) }
    private fun button(value: String, color: String = "#2C2C36", action: () -> Unit) = Button(this).apply {
        text = value; isAllCaps = false; setTextColor(Color.WHITE); background = rounded(color)
        setOnClickListener { action() }
    }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun spaced() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
    private fun running() = ListenService.active

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        status = label("", 15f, "#B9B9C8").apply { background = rounded("#1E1E28"); setPadding(dp(14), dp(14), dp(14), dp(14)) }
        setup = button("", "#8A5A00") { fixSetup() }
        cards = column()
        val search = EditText(this).apply {
            hint = "Search notes"
            setSingleLine()
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable) { this@MainActivity.search = s.toString(); refresh() }
                override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) = Unit
            })
        }
        val chips = LinearLayout(this)
        (listOf("All") + categories).forEach { name ->
            chips.addView(button(name) { filter = name; refresh() }.apply { tag = name },
                LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        }
        val actions = LinearLayout(this).apply {
            val half = { LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) } }
            addView(button("Start / Stop") { toggle() }, half())
            addView(button("+ Note", "#5B5BD6") { edit(Note(text = "", category = "Other", createdAt = System.currentTimeMillis())) }, half())
            addView(button("Gemini key") { askKey() }, half())
        }
        val root = column().apply {
            setPadding(dp(16), dp(16), dp(16), dp(16))
            addView(label("Hey Notes", 28f))
            listOf(status, setup, actions, search, HorizontalScrollView(context).apply { addView(chips) }, cards)
                .forEach { addView(it, spaced()) }
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(Color.parseColor("#121218"))
            addView(root)
        })
        val wanted = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        requestPermissions(wanted.toTypedArray(), 1)
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(this, receiver, IntentFilter(ListenService.CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (hasMic() && !running()) listen()
        refresh()
    }

    override fun onStop() {
        unregisterReceiver(receiver)
        super.onStop()
    }

    private fun hasMic() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    private fun isAssistant() = VoiceInteractionService.isActiveService(this, ComponentName(this, AssistantService::class.java))
    private fun listen() { startForegroundService(Intent(this, ListenService::class.java)) }

    private fun toggle() {
        if (running()) stopService(Intent(this, ListenService::class.java))
        else if (hasMic()) listen() else fixSetup()
    }

    private fun fixSetup() {
        startActivity(if (!hasMic()) Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))
        else Intent(SystemSettings.ACTION_VOICE_INPUT_SETTINGS))
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (hasMic()) listen()
        refresh()
    }

    private fun refresh() {
        status.text = ListenService.status
        setup.text = if (!hasMic()) "Allow microphone" else "Set Hey Notes as default assistant"
        setup.visibility = if (hasMic() && isAssistant()) View.GONE else View.VISIBLE
        cards.removeAllViews()
        val shown = store.all().filter {
            (filter == "All" || it.category == filter) && (it.title + " " + it.text).contains(search, ignoreCase = true)
        }
        if (shown.isEmpty()) cards.addView(label("No notes here. Say \"hey notes buy milk\".", 16f, "#8E8E9E"))
        shown.forEach { cards.addView(card(it), spaced()) }
    }

    private fun time(millis: Long) = DateFormat.format("d MMM, h:mm a", millis).toString()

    private fun card(note: Note) = LinearLayout(this).apply {
        background = rounded("#1E1E28")
        setPadding(dp(8), dp(12), dp(14), dp(12))
        addView(CheckBox(context).apply {
            isChecked = note.done
            setOnClickListener { save(note.copy(done = isChecked)) }
        })
        addView(column().apply {
            if (note.title.isNotEmpty()) addView(label(note.title, 17f))
            addView(label(note.text, 15f, if (note.done) "#77778A" else "#D8D8E4"))
            val due = if (note.remindAt > 0) "  ⏰ " + time(note.remindAt) else ""
            addView(label(note.category + "  ·  " + time(note.createdAt) + due, 12f, "#8F8FE8"))
            setOnClickListener { edit(note) }
            setOnLongClickListener { organize(note); true }
        }, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun save(note: Note) {
        val saved = if (note.id == 0L) note.copy(id = store.add(note)) else note.also(store::update)
        reminders.schedule(saved)
        refresh()
    }

    private fun organize(note: Note) {
        val others = store.all().filter { it.id != note.id && !it.done }
        val lines = note.text.lines().filter { it.isNotBlank() }
        val targets = others.map { "Merge into: " + it.title.ifEmpty { it.text.take(40) } }
        val options = targets + if (lines.size > 1) listOf("Split into separate notes") else emptyList()
        if (options.isEmpty()) return
        AlertDialog.Builder(this).setItems(options.toTypedArray()) { _, i ->
            if (i < others.size) {
                store.update(others[i].absorb(note))
                reminders.schedule(note.copy(done = true))
            } else {
                lines.drop(1).forEach { store.add(note.copy(id = 0, text = it, title = "", remindAt = 0)) }
                store.update(note.copy(text = lines.first(), title = ""))
            }
            if (i < others.size) store.delete(note.id)
            refresh()
        }.show()
    }

    private fun edit(note: Note) {
        var remindAt = note.remindAt
        val text = EditText(this).apply { setText(note.text); hint = "Note" }
        val category = Spinner(this).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, categories)
            setSelection(categories.indexOf(note.category))
        }
        lateinit var remind: Button
        remind = button(if (remindAt > 0) time(remindAt) else "Set reminder") {
            pickTime { remindAt = it; remind.text = time(it) }
        }
        val form = column().apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(text); addView(category); addView(remind)
            addView(button("Clear reminder") { remindAt = 0; remind.text = "Set reminder" }, spaced())
        }
        val dialog = AlertDialog.Builder(this).setView(form)
            .setPositiveButton("Save") { _, _ ->
                val value = text.text.toString().trim()
                if (value.isNotEmpty()) save(note.copy(text = value, category = category.selectedItem as String, remindAt = remindAt))
            }
            .setNegativeButton("Cancel", null)
        if (note.id != 0L) dialog.setNeutralButton("Delete") { _, _ ->
            reminders.schedule(note.copy(done = true))
            store.delete(note.id)
            refresh()
        }
        dialog.show()
    }

    private fun pickTime(done: (Long) -> Unit) {
        val c = Calendar.getInstance()
        DatePickerDialog(this, { _, y, m, d ->
            TimePickerDialog(this, { _, h, min ->
                c.set(y, m, d, h, min, 0)
                done(c.timeInMillis)
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show()
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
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
}
