package com.personalfitness.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

class WorkoutCalendarTest {
    @Test
    fun calendarPadsTheMonthToCompleteMondayFirstWeeks() {
        val days = calendarDays(YearMonth.of(2026, 12))

        assertEquals(LocalDate.of(2026, 11, 30), days.first())
        assertEquals(LocalDate.of(2027, 1, 3), days.last())
        assertEquals(35, days.size)
        assertEquals(DayOfWeek.MONDAY, days.first().dayOfWeek)
        assertEquals(DayOfWeek.SUNDAY, days.last().dayOfWeek)
        assertEquals(days.drop(1), days.dropLast(1).map { it.plusDays(1) })
    }

    @Test
    fun calendarSupportsMonthsThatFillSixWeeks() {
        val days = calendarDays(YearMonth.of(2026, 8))

        assertEquals(42, days.size)
        assertEquals(LocalDate.of(2026, 7, 27), days.first())
        assertEquals(LocalDate.of(2026, 9, 6), days.last())
    }

    @Test
    fun monthCountsMixedTrainingOnceOverallAndOncePerKind() {
        val workouts = listOf(
            entry("2026-12-07", WorkoutKind.STRENGTH),
            entry("2026-12-07", WorkoutKind.STRENGTH),
            entry("2026-12-07", WorkoutKind.CARDIO),
            entry("2026-12-08", WorkoutKind.REST),
            entry("2026-12-08", WorkoutKind.REST),
            entry("2026-11-30", WorkoutKind.STRENGTH),
            entry("2027-01-01", WorkoutKind.CARDIO),
        )

        val summary = monthSummary(workouts, YearMonth.of(2026, 12))

        assertEquals(1, summary.trainingDays)
        assertEquals(1, summary.strengthDays)
        assertEquals(1, summary.cardioDays)
        assertEquals(1, summary.restDays)
    }

    private fun entry(date: String, kind: WorkoutKind) = WorkoutEntry(
        date = LocalDate.parse(date),
        kind = kind,
        title = kind.name,
    )
}
