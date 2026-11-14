package ru.myaid.planner

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject

class TaskStore private constructor(context: Context) : SQLiteOpenHelper(context, "my_day.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE entries (id TEXT PRIMARY KEY NOT NULL, payload TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("Для версии $newVersion требуется миграция базы")
    }

    @Synchronized fun all(): List<Task> = readableDatabase.query(
        "entries", arrayOf("payload"), null, null, null, null, "rowid DESC"
    ).use { cursor -> buildList {
        while (cursor.moveToNext()) add(BackupCodec.parseTask(JSONObject(cursor.getString(0))))
    } }

    @Synchronized fun get(id: String): Task? = readableDatabase.query(
        "entries", arrayOf("payload"), "id = ?", arrayOf(id), null, null, null,
    ).use { cursor -> if (cursor.moveToFirst()) BackupCodec.parseTask(JSONObject(cursor.getString(0))) else null }

    @Synchronized fun save(task: Task) {
        val values = ContentValues().apply {
            put("id", task.id)
            put("payload", BackupCodec.taskJson(task).toString())
        }
        check(writableDatabase.insertWithOnConflict("entries", null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
    }

    @Synchronized fun update(id: String, transform: (Task) -> Task): Task? = get(id)?.let {
        transform(it).also(::save)
    }

    @Synchronized fun replaceAll(tasks: List<Task>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("entries", null, null)
            tasks.forEach(::save)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    companion object {
        @Volatile private var instance: TaskStore? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: TaskStore(context.applicationContext).also { instance = it }
        }
    }
}
