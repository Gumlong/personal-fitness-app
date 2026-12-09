package com.personalfitness.app.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class TrainingDurationTest {
    private val date = LocalDate.of(2026, 12, 9)

    @Test
    fun addsDurationsByPlanIdWithoutMergingOtherSameNamedGroups() {
        val entries = listOf(
            WorkoutEntry(1, date.minusDays(1), WorkoutKind.STRENGTH, "肩部", 1_800, planId = 12),
            WorkoutEntry(2, date, WorkoutKind.STRENGTH, "练肩", 2_700, planId = 12),
            WorkoutEntry(3, date, WorkoutKind.STRENGTH, "练肩", 1_200, planId = 13),
            WorkoutEntry(4, date, WorkoutKind.STRENGTH, "练肩", 600),
            WorkoutEntry(5, date, WorkoutKind.CARDIO, "练肩", 900),
        )

        val breakdown = entries.trainingDurationBreakdown(mapOf(12L to "练肩", 13L to "练肩"))

        assertEquals(listOf(4_500L, 1_200L, 900L, 600L), breakdown.shares.map { it.seconds })
        assertEquals(List(4) { "练肩" }, breakdown.shares.map { it.label })
        assertEquals(4, breakdown.shares.map { it.key }.toSet().size)
        assertEquals(0, breakdown.untimedCount)
    }

    @Test
    fun sumsNamedQuickLogsAndCountsOnlyCompletedWorkoutsWithoutDuration() {
        val entries = listOf(
            WorkoutEntry(1, date.minusDays(1), WorkoutKind.CARDIO, "跑步", 600),
            WorkoutEntry(2, date, WorkoutKind.CARDIO, " 跑步 ", 900),
            WorkoutEntry(3, date, WorkoutKind.STRENGTH, "背"),
            WorkoutEntry(4, date, WorkoutKind.CARDIO, "骑行", 0),
            WorkoutEntry(5, date, WorkoutKind.STRENGTH, "胸", -60),
            WorkoutEntry(6, date, WorkoutKind.REST, "休息", 3_600),
            WorkoutEntry(7, date, WorkoutKind.REST, "休息"),
        )

        val breakdown = entries.trainingDurationBreakdown(emptyMap())

        assertEquals(listOf("跑步"), breakdown.shares.map { it.label })
        assertEquals(1_500L, breakdown.shares.single().seconds)
        assertEquals(3, breakdown.untimedCount)
    }

    @Test
    fun usesLatestSavedPlanTitleAndCountsBothEndsOfTheSelectedRange() {
        val start = date.minusDays(2)
        val entries = listOf(
            WorkoutEntry(10, date, WorkoutKind.STRENGTH, "腿训练", 1_500, planId = 12),
            WorkoutEntry(8, start, WorkoutKind.STRENGTH, "腿", 600, planId = 12),
            WorkoutEntry(9, date, WorkoutKind.STRENGTH, "练腿", 900, planId = 12),
            WorkoutEntry(11, date.plusDays(1), WorkoutKind.STRENGTH, "区间外的腿训练", 2_400, planId = 12),
        )

        val breakdown = entries.trainingHistory(start..date).trainingDurationBreakdown(emptyMap())

        assertEquals("腿训练", breakdown.shares.single().label)
        assertEquals(3_000L, breakdown.shares.single().seconds)
    }

    @Test
    fun positiveSharesStayPositiveWhenAddingVeryLargeDurations() {
        val entries = listOf(
            WorkoutEntry(1, date.minusDays(1), WorkoutKind.CARDIO, "跑步", Long.MAX_VALUE),
            WorkoutEntry(2, date, WorkoutKind.CARDIO, "跑步", 60),
            WorkoutEntry(3, date, WorkoutKind.CARDIO, "骑行", 120),
        )

        val breakdown = entries.trainingDurationBreakdown(emptyMap())

        assertEquals(listOf(Long.MAX_VALUE, 120L), breakdown.shares.map { it.seconds })
    }
}
