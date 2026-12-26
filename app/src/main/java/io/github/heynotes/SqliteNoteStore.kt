package io.github.heynotes

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class SqliteNoteStore(context: Context) : SQLiteOpenHelper(context, "notes.db", null, 2), NoteStore, NoteUpdater {
    override fun onCreate(db: SQLiteDatabase) = db.execSQL(
        "CREATE TABLE notes(id INTEGER PRIMARY KEY, text TEXT, category TEXT, created INTEGER, title TEXT NOT NULL DEFAULT '')"
    )

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) db.execSQL("ALTER TABLE notes ADD COLUMN title TEXT NOT NULL DEFAULT ''")
    }

    override fun add(note: Note): Long =
        writableDatabase.insertOrThrow("notes", null, ContentValues().apply {
            put("text", note.text)
            put("category", note.category)
            put("created", note.createdAt)
        })

    override fun update(id: Long, refinement: Refinement) {
        val values = ContentValues().apply {
            put("category", refinement.category)
            put("title", refinement.title)
        }
        writableDatabase.update("notes", values, "id = ?", arrayOf(id.toString()))
    }

    override fun all(): List<Note> = readableDatabase
        .rawQuery("SELECT id, text, category, created, title FROM notes ORDER BY category, created DESC", null)
        .use { c ->
            generateSequence { if (c.moveToNext()) Note(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getString(4)) else null }.toList()
        }

    override fun delete(id: Long) {
        writableDatabase.delete("notes", "id = ?", arrayOf(id.toString()))
    }
}
