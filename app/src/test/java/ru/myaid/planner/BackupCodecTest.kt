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
        assertEquals(tasks, BackupCodec.decode(BackupCodec.encode(tasks)))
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
        assertEquals(task, BackupCodec.decode(BackupCodec.encode(listOf(task))).single())
        assertNull(task.completedAt)
        assertEquals(TaskStatus.OPEN, task.status)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `dates outside supported calendar are rejected before restore`() {
        BackupCodec.decode(BackupCodec.encode(listOf(Task(title = "Цель", date = LocalDate.of(9999, 1, 1)))))
    }
}
