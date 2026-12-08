package ru.myaid.planner

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class DayResult(val date: LocalDate, val total: Int, val done: Int) {
    init { require(total > 0 && done in 0..total) }
    val successful: Boolean get() = done == total
}

data class DayCounts(val done: Int, val missed: Int)

object DailyRules {
    fun counts(days: List<DayResult>) = DayCounts(days.count { it.successful }, days.count { !it.successful })

    fun nextMidnight(now: Long, zone: ZoneId): Long = Instant.ofEpochMilli(now).atZone(zone)
        .toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun pending(tasks: List<Task>, closed: Set<LocalDate>, start: LocalDate, now: Long, zone: ZoneId): List<DayResult> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return tasks.filter { it.folder == Folder.TASKS && it.date != null &&
            it.date >= start && it.date < today && it.date !in closed }
            .groupBy { it.date!! }.mapNotNull { (date, entries) ->
                val cutoff = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                // A late addition/restoration must not rewrite an already ended,
                // possibly empty day. Late completion is not a success at midnight.
                val planned = entries.filter { it.createdAt < cutoff && it.scheduledAt < cutoff &&
                    (it.deletedAt == null || it.deletedAt >= cutoff) }
                if (planned.isEmpty()) null else DayResult(date, planned.size, planned.count {
                    it.status == TaskStatus.DONE && it.completedAt != null && it.completedAt < cutoff
                })
            }.sortedBy { it.date }
    }
}

data class PlannerBackup(
    val tasks: List<Task>,
    val days: List<DayResult> = emptyList(),
    val trackingStart: LocalDate? = null,
    val soundId: String? = null,
    val templates: List<GoalTemplate> = emptyList(),
)
