package ru.myaid.planner

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class BackupCodecTest {
    @Test fun `backup preserves all data including russian notes missed tasks and trash`() {
        val tasks = listOf(
            Task(title = "Позвонить", note = "Текст\nс новой строкой и 📝", time = LocalTime.of(16, 45)).miss(),
            Task(title = "Большая цель", significant = true).complete(),
            Task(title = "Удалённая мысль").moveTo(null).copy(deletedAt = 123),
        )
        assertEquals(tasks, BackupCodec.decode(BackupCodec.encode(tasks)).tasks)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `duplicate identifiers are rejected before any restore`() {
        val task = Task(title = "Один")
        BackupCodec.decode(BackupCodec.encode(listOf(task, task)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unknown backup version is rejected`() {
        val root = JSONObject(BackupCodec.encode(emptyList())).put("version", 100)
        BackupCodec.decode(root.toString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `task without a calendar date is rejected`() {
        BackupCodec.decode(BackupCodec.encode(listOf(Task(title = "Некорректная", date = null))))
    }

    @Test fun `moving done goal back to thoughts removes completion and reminder`() {
        val task = Task(title = "Пересмотреть", date = LocalDate.of(2026, 11, 14), time = LocalTime.NOON)
            .complete().moveTo(null)
        assertEquals(task, BackupCodec.decode(BackupCodec.encode(listOf(task))).tasks.single())
        assertNull(task.completedAt)
        assertEquals(TaskStatus.OPEN, task.status)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `dates outside supported calendar are rejected before restore`() {
        BackupCodec.decode(BackupCodec.encode(listOf(Task(title = "Цель", date = LocalDate.of(9999, 1, 1)))))
    }

    @Test fun `version two preserves daily history tracking start and selected sound`() {
        val start = LocalDate.of(2026, 11, 14)
        val backup = PlannerBackup(listOf(Task(title = "Цель", date = start)),
            listOf(DayResult(start, 5, 5), DayResult(start.plusDays(1), 3, 2)), start, "bell")
        val legacy = JSONObject(BackupCodec.encode(backup)).apply { put("version", 2); remove("templates") }
        assertEquals(backup, BackupCodec.decode(legacy.toString()))
    }

    @Test fun `saved goals preserve midnight evening and optional reminders for every sound`() {
        val templates = listOf(
            GoalTemplate("Полночь", "", LocalTime.MIDNIGHT, false),
            GoalTemplate("Чтение", "Глава книги", LocalTime.of(23, 59), true),
            GoalTemplate("Без времени", "", null, false),
        )
        for (sound in ReminderSounds.all) {
            val backup = PlannerBackup(emptyList(), soundId = sound.id, templates = templates)
            assertEquals(backup, BackupCodec.decode(BackupCodec.encode(backup)))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `duplicate template names are rejected before restore`() {
        val goal = GoalTemplate("Чтение", "", null, false)
        val backup = PlannerBackup(emptyList(), templates = listOf(goal, goal.copy(title = "чтение")))
        BackupCodec.decode(BackupCodec.encode(backup))
    }

    @Test fun `version one imports tasks without inventing old day results`() {
        val task = Task(title = "Старая запись")
        val legacy = JSONObject().put("application", "ru.myaid.planner").put("version", 1)
            .put("entries", org.json.JSONArray().put(BackupCodec.taskJson(task).apply { remove("scheduledAt") }))
        val imported = BackupCodec.decode(legacy.toString())
        assertEquals(listOf(task), imported.tasks)
        assertTrue(imported.days.isEmpty())
        assertNull(imported.trackingStart)
        assertNull(imported.soundId)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `duplicate day results cannot inflate counters on restore`() {
        val date = LocalDate.of(2026, 11, 14)
        val result = DayResult(date, 3, 2)
        BackupCodec.decode(BackupCodec.encode(PlannerBackup(emptyList(), listOf(result, result), date)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid completed count is rejected before restore`() {
        val date = LocalDate.of(2026, 11, 14)
        val json = JSONObject(BackupCodec.encode(PlannerBackup(emptyList(), listOf(DayResult(date, 2, 1)), date)))
        json.getJSONArray("days").getJSONObject(0).put("done", 3)
        BackupCodec.decode(json.toString())
    }
}
