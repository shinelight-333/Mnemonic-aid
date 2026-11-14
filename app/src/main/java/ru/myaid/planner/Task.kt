package ru.myaid.planner

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

enum class Folder { THOUGHTS, TASKS }
enum class TaskStatus { OPEN, DONE, MISSED }

data class Task(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val note: String = "",
    val folder: Folder = Folder.TASKS,
    val date: LocalDate? = LocalDate.now(),
    val time: LocalTime? = null,
    val significant: Boolean = false,
    val status: TaskStatus = TaskStatus.OPEN,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val deletedAt: Long? = null,
    val snoozedUntil: Long? = null,
    val notifiedFor: Long? = null,
) {
    fun reminderAt(zone: ZoneId = ZoneId.systemDefault()): Long? =
        if (folder == Folder.TASKS && date != null && time != null)
            snoozedUntil ?: date.atTime(time).atZone(zone).toInstant().toEpochMilli() else null

    fun isOverdue(today: LocalDate) = deletedAt == null && status == TaskStatus.OPEN &&
        folder == Folder.TASKS && date != null && date.isBefore(today)

    fun complete(now: Long = System.currentTimeMillis()) = copy(
        status = TaskStatus.DONE, completedAt = now, snoozedUntil = null,
    )

    fun reopen() = copy(status = TaskStatus.OPEN, completedAt = null, snoozedUntil = null, notifiedFor = null)

    fun miss() = copy(status = TaskStatus.MISSED, completedAt = null, snoozedUntil = null)

    fun moveTo(day: LocalDate?) = copy(
        folder = if (day == null) Folder.THOUGHTS else Folder.TASKS,
        date = day, time = if (day == null) null else time,
        status = TaskStatus.OPEN, completedAt = null, snoozedUntil = null, notifiedFor = null,
    )

    fun tomorrow(today: LocalDate) = moveTo(today.plusDays(1))

    fun edit(title: String, note: String, day: LocalDate?, time: LocalTime?, significant: Boolean): Task {
        val moved = if (date != day) moveTo(day) else this
        val reminderChanged = moved.time != time
        return moved.copy(
            title = title.trim(), note = note.trim(), significant = significant,
            time = if (day == null) null else time,
            snoozedUntil = if (reminderChanged) null else moved.snoozedUntil,
            notifiedFor = if (reminderChanged) null else moved.notifiedFor,
        )
    }

    fun inArchive() = deletedAt == null && significant && status == TaskStatus.DONE
}

data class TaskCounts(val done: Int, val missed: Int)

object TaskRules {
    fun counts(tasks: List<Task>) = TaskCounts(
        tasks.count { it.deletedAt == null && it.folder == Folder.TASKS && it.status == TaskStatus.DONE },
        tasks.count { it.deletedAt == null && it.folder == Folder.TASKS && it.status == TaskStatus.MISSED },
    )

    // An unresolved overdue task awaits the user's decision; it is not automatically failed.
    fun today(tasks: List<Task>, today: LocalDate) = tasks.filter {
        it.deletedAt == null && it.folder == Folder.TASKS && it.date == today
    }.sortedWith(compareBy<Task> { it.status != TaskStatus.OPEN }.thenBy { it.time ?: LocalTime.MAX })

    fun notificationTime(task: Task, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (task.deletedAt != null || task.status != TaskStatus.OPEN) return null
        val planned = task.reminderAt(zone) ?: return null
        if (task.notifiedFor == planned || planned < now - 86_400_000L) return null
        return maxOf(planned, now + 1_000L)
    }

    fun completedDate(task: Task, zone: ZoneId = ZoneId.systemDefault()): LocalDate? =
        task.completedAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
}
