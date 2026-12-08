package ru.myaid.planner

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

class TaskStore private constructor(context: Context) : SQLiteOpenHelper(context, "my_day.db", null, 3) {
    private val mutableChanges = MutableStateFlow(0L)
    val changes = mutableChanges.asStateFlow()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE entries (id TEXT PRIMARY KEY NOT NULL, payload TEXT NOT NULL)")
        createDailyTables(db)
        createTemplateTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createDailyTables(db)
        if (oldVersion < 3) createTemplateTable(db)
    }

    private fun createTemplateTable(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE goal_templates (name TEXT PRIMARY KEY NOT NULL, payload TEXT NOT NULL)")
    }

    private fun templates(): List<GoalTemplate> = readableDatabase.rawQuery(
        "SELECT payload FROM goal_templates ORDER BY name", null,
    ).use { cursor -> buildList {
        while (cursor.moveToNext()) add(BackupCodec.parseTemplate(JSONObject(cursor.getString(0))))
    } }

    private fun writeTemplate(template: GoalTemplate) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO goal_templates (name, payload) VALUES (?, ?)",
            arrayOf(template.key, BackupCodec.templateJson(template).toString()))
    }

    @Synchronized fun forgetTemplate(key: String) {
        writableDatabase.delete("goal_templates", "name = ?", arrayOf(key))
        mutableChanges.value++
    }

    private fun createDailyTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS day_results (day TEXT PRIMARY KEY NOT NULL, total INTEGER NOT NULL, done INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS planner_meta (name TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)")
        db.execSQL("INSERT OR IGNORE INTO planner_meta (name, value) VALUES ('tracking_start', ?)", arrayOf(LocalDate.now().toString()))
    }

    @Synchronized private fun trackingStart(): LocalDate = readableDatabase.rawQuery(
        "SELECT value FROM planner_meta WHERE name = 'tracking_start'", null,
    ).use { check(it.moveToFirst()); LocalDate.parse(it.getString(0)) }

    @Synchronized private fun dayResults(): List<DayResult> = readableDatabase.rawQuery(
        "SELECT day, total, done FROM day_results ORDER BY day DESC", null,
    ).use { cursor -> buildList {
        while (cursor.moveToNext()) add(DayResult(LocalDate.parse(cursor.getString(0)), cursor.getInt(1), cursor.getInt(2)))
    } }

    @Synchronized fun closeDays(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) {
        var changed = false
        writableDatabase.transaction {
            val pending = DailyRules.pending(all(), dayResults().map { it.date }.toSet(), trackingStart(), now, zone)
            pending.forEach { saveDay(it) }
            changed = pending.isNotEmpty()
        }
        if (changed) mutableChanges.value++
    }

    private fun saveDay(day: DayResult) {
        val values = ContentValues().apply {
            put("day", day.date.toString()); put("total", day.total); put("done", day.done)
        }
        check(writableDatabase.insertOrThrow("day_results", null, values) != -1L)
    }

    @Synchronized fun snapshot(): PlannerBackup {
        closeDays()
        return PlannerBackup(all(), dayResults(), trackingStart(), templates = templates())
    }

    @Synchronized fun all(): List<Task> = readableDatabase.query(
        "entries", arrayOf("payload"), null, null, null, null, "rowid DESC"
    ).use { cursor -> buildList {
        while (cursor.moveToNext()) add(BackupCodec.parseTask(JSONObject(cursor.getString(0))))
    } }

    @Synchronized fun get(id: String): Task? = readableDatabase.query(
        "entries", arrayOf("payload"), "id = ?", arrayOf(id), null, null, null,
    ).use { cursor -> if (cursor.moveToFirst()) BackupCodec.parseTask(JSONObject(cursor.getString(0))) else null }

    @Synchronized fun save(task: Task, rememberGoal: Boolean = false) {
        writableDatabase.transaction {
            // Freeze the previous day BEFORE completion, moving, editing or
            // deletion can alter the record, even if the midnight alarm was late.
            closeDays()
            writeTask(task)
            if (rememberGoal) writeTemplate(GoalTemplate(task.title, task.note, task.time, task.significant))
        }
        mutableChanges.value++
    }

    private fun writeTask(task: Task) {
        val values = ContentValues().apply {
            put("id", task.id)
            put("payload", BackupCodec.taskJson(task).toString())
        }
        check(writableDatabase.insertWithOnConflict("entries", null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
    }

    @Synchronized fun update(id: String, transform: (Task) -> Task): Task? = get(id)?.let {
        transform(it).also { updated -> save(updated) }
    }

    @Synchronized fun replaceAll(backup: PlannerBackup) {
        val db = writableDatabase
        db.transaction {
            db.delete("entries", null, null)
            db.delete("day_results", null, null)
            db.delete("goal_templates", null, null)
            backup.tasks.forEach(::writeTask)
            backup.days.forEach(::saveDay)
            backup.templates.forEach(::writeTemplate)
            db.execSQL("UPDATE planner_meta SET value = ? WHERE name = 'tracking_start'",
                arrayOf((backup.trackingStart ?: LocalDate.now()).toString()))
        }
        mutableChanges.value++
    }

    companion object {
        @Volatile private var instance: TaskStore? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: TaskStore(context.applicationContext).also { instance = it }
        }
    }
}
