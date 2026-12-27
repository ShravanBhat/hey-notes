package io.github.heynotes

data class Note(val id: Long = 0, val text: String, val category: String, val createdAt: Long, val title: String = "", val done: Boolean = false, val remindAt: Long = 0)

data class Refinement(val category: String, val title: String, val remindAt: Long = 0, val mergeInto: Long = 0)

/** Every original line is kept, so a merge can be split again. */
fun Note.absorb(other: Note, newTitle: String = title): Note =
    copy(text = text + "\n" + other.text, title = newTitle, createdAt = maxOf(createdAt, other.createdAt))

/** Slow, optional second pass over a saved note. */
fun interface NoteRefiner { fun refine(text: String, candidates: List<Note>): Refinement }

fun interface NoteOrganizer { fun categorize(text: String): String }

interface NoteStore {
    fun add(note: Note): Long
    fun all(): List<Note>
    fun delete(id: Long)
    fun find(id: Long): Note?
    fun update(note: Note)
}

/** Keyword rules. The first matching category wins. */
class RuleOrganizer(private val rules: List<Pair<String, Set<String>>> = DEFAULT) : NoteOrganizer {
    override fun categorize(text: String): String {
        val words = text.lowercase().split(Regex("\\W+")).toSet()
        return rules.firstOrNull { (_, keys) -> keys.any(words::contains) }?.first ?: "Other"
    }

    companion object {
        val DEFAULT = listOf(
            "Shopping" to setOf("buy", "shopping", "grocery", "groceries", "order"),
            "Reminders" to setOf("remind", "remember", "tomorrow", "tonight", "deadline"),
            "Work" to setOf("meeting", "office", "deploy", "review", "client", "bug"),
            "Finance" to setOf("pay", "bill", "rent", "rupees", "bank"),
            "Health" to setOf("doctor", "medicine", "gym", "workout"),
            "Ideas" to setOf("idea", "maybe", "build"),
        )
    }
}

sealed interface Action {
    object Ignore : Action
    object Armed : Action
    data class Save(val text: String) : Action
}

/** Decides what to do with each spoken phrase. Pure logic, no Android. */
class NoteSession(
    private val wake: String = "hey notes",
    private val timeoutMs: Long = 20_000,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var armedAt: Long? = null

    fun onUtterance(raw: String): Action {
        val text = raw.trim().lowercase()
        if (text.isEmpty()) return Action.Ignore
        val armed = armedAt?.let { clock() - it <= timeoutMs } == true
        armedAt = null
        val padded = " $text "
        val heard = listOf(wake, "hey note", "hey nodes", "a notes").firstOrNull { " $it " in padded }
        if (heard != null) {
            val rest = padded.substringAfter(" $heard ").trim()
            if (rest.isNotEmpty()) return Action.Save(rest)
            armedAt = clock()
            return Action.Armed
        }
        return if (armed) Action.Save(text) else Action.Ignore
    }
}
