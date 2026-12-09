package com.personalfitness.app.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainingHistoryTest {
    @Test
    fun weekUsesMondayAndSundayAcrossMonthBoundary() {
        val today = LocalDate.of(2026, 12, 1)
        val week = TrainingHistoryPeriod.WEEK.dateRange(today, today..today)

        assertEquals(LocalDate.of(2026, 11, 30), week.start)
        assertEquals(LocalDate.of(2026, 12, 6), week.endInclusive)
    }

    @Test
    fun rangesIncludeTheirEndDateAndKeepRecentNonRestRecordsFirst() {
        val today = LocalDate.of(2024, 2, 21)
        val month = TrainingHistoryPeriod.MONTH.dateRange(today, today..today)
        val year = TrainingHistoryPeriod.YEAR.dateRange(today, today..today)
        val custom = TrainingHistoryPeriod.CUSTOM.dateRange(today, today.minusDays(2)..today)
        val entries = listOf(
            WorkoutEntry(1, LocalDate.of(2024, 2, 1), WorkoutKind.CARDIO, "跑步"),
            WorkoutEntry(2, LocalDate.of(2024, 2, 29), WorkoutKind.STRENGTH, "胸"),
            WorkoutEntry(3, LocalDate.of(2024, 3, 1), WorkoutKind.CARDIO, "骑行"),
            WorkoutEntry(4, LocalDate.of(2024, 2, 28), WorkoutKind.REST, "休息"),
            WorkoutEntry(5, LocalDate.of(2024, 2, 29), WorkoutKind.CARDIO, "骑行"),
        )

        assertEquals(listOf(5L, 2L, 1L), entries.trainingHistory(month).map(WorkoutEntry::id))
        assertEquals(LocalDate.of(2024, 1, 1), year.start)
        assertEquals(LocalDate.of(2024, 12, 31), year.endInclusive)
        assertEquals(today.minusDays(2)..today, custom)
    }

    @Test
    fun exerciseIdWinsOverDisplayNameAndLegacyRecordsCanStillMatch() {
        val current = WorkoutSet("哑铃弯举", 12.5, 8, exerciseId = "curl")

        assertTrue(current.matchesExercise(current.copy(exercise = "哑铃肱二头弯举")))
        assertFalse(current.matchesExercise(current.copy(exerciseId = "other-curl")))
        assertTrue(current.matchesExercise(current.copy(exercise = " 哑铃弯举 ", exerciseId = null)))
    }
}
