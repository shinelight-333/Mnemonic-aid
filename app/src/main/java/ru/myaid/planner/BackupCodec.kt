package ru.myaid.planner

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

object BackupCodec {
    const val MAX_BYTES = 5 * 1024 * 1024

    fun taskJson(task: Task): JSONObject = JSONObject().apply {
        put("id", task.id)
        put("title", task.title)
        put("note", task.note)
        put("folder", task.folder.name)
        put("date", task.date?.toString() ?: JSONObject.NULL)
        put("time", task.time?.toString() ?: JSONObject.NULL)
        put("significant", task.significant)
        put("status", task.status.name)
        put("createdAt", task.createdAt)
        put("scheduledAt", task.scheduledAt)
        put("completedAt", task.completedAt ?: JSONObject.NULL)
        put("deletedAt", task.deletedAt ?: JSONObject.NULL)
        put("snoozedUntil", task.snoozedUntil ?: JSONObject.NULL)
        put("notifiedFor", task.notifiedFor ?: JSONObject.NULL)
    }

    private fun JSONObject.optionalLong(key: String) = if (isNull(key)) null else getLong(key)

    fun templateJson(template: GoalTemplate) = JSONObject().apply {
        put("title", template.title)
        put("note", template.note)
        put("time", template.time?.toString() ?: JSONObject.NULL)
        put("significant", template.significant)
    }

    fun parseTemplate(json: JSONObject) = GoalTemplate(json.getString("title"), json.getString("note"),
        if (json.isNull("time")) null else LocalTime.parse(json.getString("time")), json.getBoolean("significant"))

    fun parseTask(json: JSONObject): Task {
        val task = Task(
            id = json.getString("id"),
            title = json.getString("title"),
            note = json.getString("note"),
            folder = Folder.valueOf(json.getString("folder")),
            date = if (json.isNull("date")) null else LocalDate.parse(json.getString("date")),
            time = if (json.isNull("time")) null else LocalTime.parse(json.getString("time")),
            significant = json.getBoolean("significant"),
            status = TaskStatus.valueOf(json.getString("status")),
            createdAt = json.getLong("createdAt"),
            scheduledAt = if (json.has("scheduledAt")) json.getLong("scheduledAt") else json.getLong("createdAt"),
            completedAt = json.optionalLong("completedAt"),
            deletedAt = json.optionalLong("deletedAt"),
            snoozedUntil = json.optionalLong("snoozedUntil"),
            notifiedFor = json.optionalLong("notifiedFor"),
        )
        UUID.fromString(task.id)
        require(task.title.isNotBlank() && task.title.length <= 250) { "Некорректный заголовок" }
        require(task.note.length <= 50_000) { "Слишком длинная заметка" }
        require((task.folder == Folder.TASKS) == (task.date != null)) { "У задачи должна быть дата" }
        require(task.date == null || task.date.year in 1900..2100) { "Дата должна быть между 1900 и 2100 годами" }
        require(task.folder != Folder.THOUGHTS || (task.time == null && task.status == TaskStatus.OPEN))
        require((task.status == TaskStatus.DONE) == (task.completedAt != null))
        return task
    }

    fun encode(tasks: List<Task>): String = encode(PlannerBackup(tasks))

    fun encode(backup: PlannerBackup): String = JSONObject().apply {
        put("application", "ru.myaid.planner")
        put("version", 3)
        put("templates", JSONArray().apply { backup.templates.forEach { put(templateJson(it)) } })
        put("entries", JSONArray().apply { backup.tasks.forEach { put(taskJson(it)) } })
        put("days", JSONArray().apply { backup.days.forEach { day -> put(JSONObject().apply {
            put("date", day.date.toString()); put("total", day.total); put("done", day.done)
        }) } })
        put("trackingStart", backup.trackingStart?.toString() ?: JSONObject.NULL)
        put("soundId", backup.soundId ?: JSONObject.NULL)
    }.toString(2)

    fun decode(text: String): PlannerBackup {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Копия больше 5 МБ" }
        val root = JSONObject(text)
        require(root.getString("application") == "ru.myaid.planner") { "Это копия другого приложения" }
        val version = root.getInt("version")
        require(version in 1..3) { "Неподдерживаемая версия копии" }
        val entries = root.getJSONArray("entries")
        require(entries.length() <= 10_000) { "Слишком много записей" }
        val tasks = (0 until entries.length()).map { parseTask(entries.getJSONObject(it)) }
        require(tasks.map { it.id }.toSet().size == tasks.size) { "В копии повторяются идентификаторы" }
        if (version == 1) return PlannerBackup(tasks)
        val rows = root.getJSONArray("days")
        require(rows.length() <= 75_000) { "Слишком много итогов дней" }
        val days = (0 until rows.length()).map { index -> rows.getJSONObject(index).let {
            DayResult(LocalDate.parse(it.getString("date")), it.getInt("total"), it.getInt("done"))
        } }
        require(days.all { it.date.year in 1900..2100 }) { "Некорректная дата итога" }
        require(days.map { it.date }.toSet().size == days.size) { "В копии повторяются итоги дней" }
        val start = if (root.isNull("trackingStart")) null else LocalDate.parse(root.getString("trackingStart"))
        require(days.isEmpty() || (start != null && days.all { it.date >= start })) { "Некорректное начало статистики" }
        require(start == null || start.year in 1900..2100) { "Некорректное начало статистики" }
        val sound = if (root.isNull("soundId")) null else root.getString("soundId")
        require(sound == null || ReminderSounds.all.any { it.id == sound }) { "Неизвестный звук" }
        val templates = if (version < 3) emptyList() else root.getJSONArray("templates").let { array ->
            (0 until array.length()).map { parseTemplate(array.getJSONObject(it)) }
        }
        require(templates.distinctBy { it.key }.size == templates.size) { "В копии повторяются сохранённые цели" }
        return PlannerBackup(tasks, days, start, sound, templates)
    }
}
