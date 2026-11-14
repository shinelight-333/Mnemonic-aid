package ru.myaid.planner

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DailyRulesTest {
    private val day = LocalDate.of(2026, 11, 14)
    private val zone = ZoneId.of("Europe/Moscow")
    private fun at(date: LocalDate, hour: Int = 0) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private val midnight = at(day.plusDays(1))
    private fun task(date: LocalDate = day) = Task(title = "Задача", date = date, createdAt = at(date, 8))
    private fun results(tasks: List<Task>, now: Long = midnight, closed: Set<LocalDate> = emptySet()) =
        DailyRules.pending(tasks, closed, day, now, zone)

    @Test fun `today is not counted even when all tasks are complete`() {
        assertTrue(results(listOf(task().complete(at(day, 12))), midnight - 1).isEmpty())
    }

    @Test fun `several completed tasks add exactly one green day at midnight`() {
        val days = results(listOf(task().complete(at(day, 12)), task().complete(midnight - 1)))
        assertEquals(listOf(DayResult(day, 2, 2)), days)
        assertEquals(DayCounts(1, 0), DailyRules.counts(days))
    }

    @Test fun `one open task makes the entire day red`() {
        val days = results(listOf(task().complete(at(day, 12)), task()))
        assertEquals(listOf(DayResult(day, 2, 1)), days)
        assertEquals(DayCounts(0, 1), DailyRules.counts(days))
    }

    @Test fun `missed task is not a closed successful task`() {
        assertEquals(listOf(DayResult(day, 1, 0)), results(listOf(task().miss())))
    }

    @Test fun `empty days thoughts and tasks deleted before midnight do not count`() {
        assertTrue(results(emptyList()).isEmpty())
        assertTrue(results(listOf(task().moveTo(null, at(day, 10)), task().copy(deletedAt = midnight - 1))).isEmpty())
    }

    @Test fun `completion at or after midnight cannot make the previous day green`() {
        assertEquals(listOf(DayResult(day, 2, 0)), results(listOf(task().complete(midnight), task().complete(midnight + 1000)), midnight + 5000))
    }

    @Test fun `deletion after midnight still leaves the task in the ended day`() {
        assertEquals(listOf(DayResult(day, 1, 0)), results(listOf(task().copy(deletedAt = midnight + 1)), midnight + 5000))
    }

    @Test fun `restarting after several days catches up once and skips empty days`() {
        val tasks = listOf(task(), task(day.plusDays(2)).complete(at(day.plusDays(2), 23)))
        val days = results(tasks, at(day.plusDays(4)))
        assertEquals(listOf(DayResult(day, 1, 0), DayResult(day.plusDays(2), 1, 1)), days)
        assertEquals(DayCounts(1, 1), DailyRules.counts(days))
        assertTrue(results(tasks, at(day.plusDays(4)), days.map { it.date }.toSet()).isEmpty())
    }

    @Test fun `frozen day does not change after reopening moving or deleting tasks`() {
        val original = task().complete(at(day, 20))
        val frozen = results(listOf(original))
        val closed = frozen.map { it.date }.toSet()
        for (changed in listOf(original.reopen(), original.moveTo(day.plusDays(1), midnight + 1), original.copy(deletedAt = midnight + 1))) {
            assertTrue(results(listOf(changed), midnight + 1000, closed).isEmpty())
            assertEquals(DayCounts(1, 0), DailyRules.counts(frozen))
        }
    }

    @Test fun `backdated creation move and restoration cannot fill an ended empty day`() {
        val late = Task(title = "Поздняя", date = day, createdAt = midnight + 1)
        val moved = task(day.minusDays(1)).moveTo(day, midnight + 1)
        val restored = task().copy(deletedAt = at(day, 10)).restoreFromTrash(midnight + 1)
        assertTrue(results(listOf(late, moved, restored), midnight + 5000).isEmpty())
    }

    @Test fun `migration starts new statistics without reinterpreting old history`() {
        assertTrue(DailyRules.pending(listOf(task().complete(at(day, 12))), emptySet(), day.plusDays(1), midnight, zone).isEmpty())
    }

    @Test fun `midnight follows device timezone instead of UTC date`() {
        val moscowResult = results(listOf(task()), midnight)
        val utcResult = DailyRules.pending(listOf(task()), emptySet(), day, midnight, ZoneId.of("UTC"))
        assertEquals(1, moscowResult.size)
        assertTrue(utcResult.isEmpty())
    }

    @Test fun `midnight scheduling handles both daylight saving transitions`() {
        val newYork = ZoneId.of("America/New_York")
        val spring = LocalDate.of(2026, 3, 8).atStartOfDay(newYork).toInstant().toEpochMilli()
        val autumn = LocalDate.of(2026, 11, 1).atStartOfDay(newYork).toInstant().toEpochMilli()
        assertEquals(23 * 3_600_000L, DailyRules.nextMidnight(spring, newYork) - spring)
        assertEquals(25 * 3_600_000L, DailyRules.nextMidnight(autumn, newYork) - autumn)
    }
}
