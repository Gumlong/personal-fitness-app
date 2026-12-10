package com.personalfitness.app.data

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutCardioTest {
    @Test
    fun intervalMetricsKeepLegacyWeightsSeparateFromCardioAndMonthlyCounts() {
        val first = LocalDate.of(2026, 12, 3)
        val legacySet = WorkoutSet("跑步机爬坡走", 8.0, 10)
        val interval = WorkoutSet("跑步机爬坡走", null, 0, inclinePercent = 0.0, paceSecondsPerKm = 365)
        val cardio = WorkoutEntry(date = first, kind = WorkoutKind.CARDIO, title = "有氧", sets = listOf(interval))
        val strength = WorkoutEntry(date = first.plusDays(1), kind = WorkoutKind.STRENGTH, title = "胸")

        assertFalse(legacySet.isCardioInterval)
        assertTrue(interval.isCardioInterval)
        assertEquals(listOf(WorkingWeightSummary("跑步机爬坡走", 8.0, 1, 10)), listOf(legacySet, interval).workingWeightSummaries())
        assertEquals(MonthSummary(2, 1, 2, 0), monthSummary(listOf(cardio, strength, cardio.copy(date = strength.date)), YearMonth.from(first)))
    }

    @Test
    fun duplicatePlanExercisesKeepFirstIdentityAndPreserveOrder() {
        val catalog = PlannedExercise("跑步机", exerciseId = "3666", targetSets = 2)
        val custom = PlannedExercise("跑步机")
        val different = PlannedExercise("跑步机", exerciseId = "0684")

        assertEquals(
            listOf(catalog, custom, different),
            listOf(catalog, custom, catalog.copy(targetSets = 8), different, custom.copy(name = " 跑步机 ")).distinctPlanExercises(),
        )
    }
}
