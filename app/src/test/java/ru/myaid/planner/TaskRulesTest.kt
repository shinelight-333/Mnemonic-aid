package ru.myaid.planner

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class TaskRulesTest {
    private val today = LocalDate.of(2026, 11, 14)

    @Test fun `counts tasks not days and leaves unresolved overdue decisions to user`() {
        val tasks = listOf(
            Task(title = "One", date = today).complete(),
            Task(title = "Two", date = today).complete(),
            Task(title = "Three", date = today.minusDays(1)).miss(),
            Task(title = "Undecided", date = today.minusDays(1)),
            Task(title = "Deleted", date = today, deletedAt = 1).complete(),
        )
        assertEquals(TaskCounts(2, 1), TaskRules.counts(tasks))
    }

    @Test fun `missed task remains on its original date`() {
        val task = Task(title = "Не успел", date = today.minusDays(2)).miss()
        assertEquals(today.minusDays(2), task.date)
        assertEquals(TaskStatus.MISSED, task.status)
        assertFalse(task.isOverdue(today))
    }

    @Test fun `moving an overdue task to tomorrow keeps identity text and reminder time`() {
        val task = Task(title = "Цель", note = "Подробности", date = today.minusDays(5),
            time = LocalTime.of(9, 30), significant = true, notifiedFor = 10)
        val moved = task.tomorrow(today)
        assertEquals(task.id, moved.id)
        assertEquals(task.note, moved.note)
        assertEquals(task.time, moved.time)
        assertEquals(today.plusDays(1), moved.date)
        assertNull(moved.notifiedFor)
        assertTrue(moved.significant)
    }

    @Test fun `moving missed task reopens it and updates counters without duplicates`() {
        val task = Task(title = "Задача", date = today.minusDays(1)).miss()
        val moved = task.moveTo(today)
        assertEquals(TaskStatus.OPEN, moved.status)
        assertEquals(TaskCounts(0, 0), TaskRules.counts(listOf(moved)))
    }

    @Test fun `only significant completed goals appear in archive`() {
        assertFalse(Task(title = "Бытовое дело").complete().inArchive())
        assertTrue(Task(title = "Важная цель", significant = true).complete().inArchive())
        assertFalse(Task(title = "Важная цель", significant = true).miss().inArchive())
    }

    @Test fun `planned goal due today is same entry in today list`() {
        val task = Task(title = "Цель", date = today, significant = true)
        assertEquals(listOf(task), TaskRules.today(listOf(task, task.copy(id = "future", date = today.plusDays(1))), today))
    }

    @Test fun `thoughts have neither deadline nor a scheduled notification`() {
        val thought = Task(title = "Идея", date = today, time = LocalTime.NOON).moveTo(null)
        assertNull(thought.date)
        assertNull(thought.time)
        assertNull(thought.reminderAt())
    }

    @Test fun `completed deleted and already notified reminders are not rescheduled`() {
        val zone = ZoneId.of("Europe/Moscow")
        val task = Task(title = "Уведомление", date = today, time = LocalTime.NOON)
        val now = today.atStartOfDay(zone).toInstant().toEpochMilli()
        assertNotNull(TaskRules.notificationTime(task, now, zone))
        assertNull(TaskRules.notificationTime(task.complete(), now, zone))
        assertNull(TaskRules.notificationTime(task.copy(deletedAt = 1), now, zone))
        assertNull(TaskRules.notificationTime(task.copy(notifiedFor = task.reminderAt(zone)), now, zone))
    }

    @Test fun `reminders catch up after restart but do not replay old history`() {
        val zone = ZoneId.of("Europe/Moscow")
        val task = Task(title = "Встреча", date = today, time = LocalTime.NOON)
        val planned = task.reminderAt(zone)!!
        assertEquals(planned + 61_000, TaskRules.notificationTime(task, planned + 60_000, zone))
        assertNull(TaskRules.notificationTime(task, planned + 2 * 86_400_000, zone))
    }
}
