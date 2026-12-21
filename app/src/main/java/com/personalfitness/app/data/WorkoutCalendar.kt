package com.personalfitness.app.data

import java.time.LocalDate
import java.time.YearMonth

enum class WorkoutKind { STRENGTH, CARDIO, REST }

data class WorkoutSet(
    val exercise: String,
    val weightKg: Double?,
    val repetitions: Int,
    val exerciseId: String? = null,
    val isWarmup: Boolean = false,
    val actionPosition: Int? = null,
    val completedAtMillis: Long? = null,
    val inclinePercent: Double? = null,
    val paceSecondsPerKm: Int? = null,
    val speedKmh: Double? = null,
) {
    val isCardioInterval: Boolean get() = inclinePercent != null || speedKmh != null || paceSecondsPerKm != null
}

data class WorkoutEntry(
    val id: Long = 0,
    val date: LocalDate,
    val kind: WorkoutKind,
    val title: String,
    val durationSeconds: Long? = null,
    val notes: String = "",
    val sets: List<WorkoutSet> = emptyList(),
    val planId: Long? = null,
)

data class MonthSummary(
    val trainingDays: Int,
    val strengthDays: Int,
    val cardioDays: Int,
    val restDays: Int,
)

fun calendarDays(month: YearMonth): List<LocalDate> {
    val firstDay = month.atDay(1)
    val leadingDays = firstDay.dayOfWeek.value - 1
    val trailingDays = 7 - month.atEndOfMonth().dayOfWeek.value
    val firstCell = firstDay.minusDays(leadingDays.toLong())

    return List(leadingDays + month.lengthOfMonth() + trailingDays) { index ->
        firstCell.plusDays(index.toLong())
    }
}

fun monthSummary(entries: List<WorkoutEntry>, month: YearMonth): MonthSummary {
    val datesByKind = entries.asSequence()
        .filter { YearMonth.from(it.date) == month }
        .groupBy(keySelector = { it.kind }, valueTransform = { it.date })
        .mapValues { (_, dates) -> dates.toSet() }
    val strengthDays = datesByKind[WorkoutKind.STRENGTH].orEmpty()
    val cardioDays = datesByKind[WorkoutKind.CARDIO].orEmpty()
    val trainingDays = strengthDays union cardioDays
    val restDays = datesByKind[WorkoutKind.REST].orEmpty() - trainingDays

    return MonthSummary(trainingDays.size, strengthDays.size, cardioDays.size, restDays.size)
}
