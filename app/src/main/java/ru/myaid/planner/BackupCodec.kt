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
        put("completedAt", task.completedAt ?: JSONObject.NULL)
        put("deletedAt", task.deletedAt ?: JSONObject.NULL)
        put("snoozedUntil", task.snoozedUntil ?: JSONObject.NULL)
        put("notifiedFor", task.notifiedFor ?: JSONObject.NULL)
    }

    private fun JSONObject.optionalLong(key: String) = if (isNull(key)) null else getLong(key)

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

    fun encode(tasks: List<Task>): String = JSONObject().apply {
        put("application", "ru.myaid.planner")
        put("version", 1)
        put("entries", JSONArray().apply { tasks.forEach { put(taskJson(it)) } })
    }.toString(2)

    fun decode(text: String): List<Task> {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "Копия больше 5 МБ" }
        val root = JSONObject(text)
        require(root.getString("application") == "ru.myaid.planner") { "Это копия другого приложения" }
        require(root.getInt("version") == 1) { "Неподдерживаемая версия копии" }
        val entries = root.getJSONArray("entries")
        require(entries.length() <= 10_000) { "Слишком много записей" }
        val tasks = (0 until entries.length()).map { parseTask(entries.getJSONObject(it)) }
        require(tasks.map { it.id }.toSet().size == tasks.size) { "В копии повторяются идентификаторы" }
        return tasks
    }
}
