package io.github.heynotes

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class SqliteNoteStore(context: Context) : SQLiteOpenHelper(context, "notes.db", null, 3), NoteStore {
    override fun onCreate(db: SQLiteDatabase) = db.execSQL(
        "CREATE TABLE notes(id INTEGER PRIMARY KEY, text TEXT, category TEXT, created INTEGER, title TEXT NOT NULL DEFAULT '', done INTEGER NOT NULL DEFAULT 0, remind INTEGER NOT NULL DEFAULT 0)"
    )

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) db.execSQL("ALTER TABLE notes ADD COLUMN title TEXT NOT NULL DEFAULT ''")
        if (old < 3) {
            db.execSQL("ALTER TABLE notes ADD COLUMN done INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE notes ADD COLUMN remind INTEGER NOT NULL DEFAULT 0")
        }
    }

    private fun values(n: Note) = ContentValues().apply {
        put("text", n.text); put("category", n.category); put("created", n.createdAt)
        put("title", n.title); put("done", if (n.done) 1 else 0); put("remind", n.remindAt)
    }

    private fun query(where: String, vararg args: String): List<Note> = readableDatabase
        .rawQuery("SELECT id, text, category, created, title, done, remind FROM notes $where", args)
        .use { c ->
            generateSequence {
                if (c.moveToNext()) Note(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3),
                    c.getString(4), c.getInt(5) == 1, c.getLong(6)) else null
            }.toList()
        }

    override fun add(note: Note): Long = writableDatabase.insertOrThrow("notes", null, values(note))
    override fun all() = query("ORDER BY done, created DESC")
    override fun find(id: Long) = query("WHERE id = ?", id.toString()).firstOrNull()
    override fun update(note: Note) {
        writableDatabase.update("notes", values(note), "id = ?", arrayOf(note.id.toString()))
    }
    override fun delete(id: Long) {
        writableDatabase.delete("notes", "id = ?", arrayOf(id.toString()))
    }
}
