package com.personalfitness.app.data

import java.time.LocalDate

internal enum class TrainingHistoryPeriod(val label: String) {
    WEEK("本周"),
    MONTH("本月"),
    YEAR("本年"),
    CUSTOM("自定义"),
}

internal fun TrainingHistoryPeriod.dateRange(
    today: LocalDate,
    custom: ClosedRange<LocalDate>,
): ClosedRange<LocalDate> = when (this) {
    TrainingHistoryPeriod.WEEK -> {
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        monday..monday.plusDays(6)
    }
    TrainingHistoryPeriod.MONTH -> {
        val first = today.withDayOfMonth(1)
        first..first.plusMonths(1).minusDays(1)
    }
    TrainingHistoryPeriod.YEAR -> {
        val first = today.withDayOfYear(1)
        first..first.plusYears(1).minusDays(1)
    }
    TrainingHistoryPeriod.CUSTOM -> custom
}

internal fun List<WorkoutEntry>.trainingHistory(range: ClosedRange<LocalDate>): List<WorkoutEntry> =
    filter { it.kind != WorkoutKind.REST && it.date in range }
        .sortedWith(compareByDescending(WorkoutEntry::date).thenByDescending(WorkoutEntry::id))

internal fun WorkoutSet.matchesExercise(other: WorkoutSet): Boolean =
    if (exerciseId != null && other.exerciseId != null) exerciseId == other.exerciseId
    else exercise.trim().equals(other.exercise.trim(), ignoreCase = true)
