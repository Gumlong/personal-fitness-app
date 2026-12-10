package com.personalfitness.app.assistant

import com.personalfitness.app.data.WeightRecord
import com.personalfitness.app.data.WorkoutEntry
import com.personalfitness.app.data.WorkoutKind
import com.personalfitness.app.data.WorkoutSet
import com.personalfitness.app.data.cardioIntervalMetrics
import com.personalfitness.app.data.matchesExercise
import com.personalfitness.app.data.trainingDurationBreakdown
import com.personalfitness.app.data.trainingHistory
import java.math.BigDecimal
import java.time.LocalDate
import java.util.TreeMap
import kotlin.math.abs

private const val MAX_EXERCISES = 8
private const val MAX_SESSIONS = 3
private const val MAX_SET_VARIANTS = 6
private const val MAX_WEIGHT_SAMPLES = 6
private const val MAX_EXERCISE_NAME_LENGTH = 80

internal fun buildAssistantTrainingSummary(
    entries: List<WorkoutEntry>,
    weights: List<WeightRecord>,
    range: ClosedRange<LocalDate>,
    includeWeights: Boolean,
): String? {
    val workouts = entries.trainingHistory(range)
    val measurements = if (includeWeights) {
        weights.filter { it.date in range && it.weightKg.isFinite() && it.weightKg > 0 }
            .sortedBy(WeightRecord::date)
    } else {
        emptyList()
    }
    if (workouts.isEmpty() && measurements.isEmpty()) return null

    return buildString {
        appendLine("训练复盘 · ${range.start} 至 ${range.endInclusive}")
        if (workouts.isEmpty()) {
            appendLine("该区间暂无完训记录")
        } else {
            val byKind = workouts.groupBy(WorkoutEntry::kind)
            appendWorkoutTotals("合计", workouts)
            appendWorkoutTotals("力量", byKind[WorkoutKind.STRENGTH].orEmpty())
            appendWorkoutTotals("有氧", byKind[WorkoutKind.CARDIO].orEmpty())
            byKind[WorkoutKind.STRENGTH]?.let { appendExerciseSamples(it) }
            byKind[WorkoutKind.CARDIO]?.let { appendCardioSamples(it) }
        }
        if (includeWeights) appendWeightTrend(measurements)
    }.trimEnd()
}

private fun StringBuilder.appendWorkoutTotals(label: String, records: List<WorkoutEntry>) {
    val durations = records.trainingDurationBreakdown(emptyMap())
    val seconds = durations.shares.fold(0L) { total, share ->
        total + share.seconds.coerceAtMost(Long.MAX_VALUE - total)
    }
    append("$label：${records.size} 次")
    if (seconds > 0L) append(" · 已记录时长 ${durationLabel(seconds)}")
    if (durations.untimedCount > 0) append(" · ${durations.untimedCount} 次未填时长")
    appendLine()
}

private fun durationLabel(seconds: Long): String {
    val minutes = seconds / 60
    val remaining = seconds % 60
    return when {
        minutes == 0L -> "$seconds 秒"
        remaining == 0L -> "$minutes 分钟"
        else -> "$minutes 分 $remaining 秒"
    }
}

private data class ExerciseSet(val workoutIndex: Int, val date: LocalDate, val set: WorkoutSet)

private fun exerciseGroups(records: List<WorkoutEntry>): List<List<ExerciseSet>> {
    val byId = mutableMapOf<String, MutableList<ExerciseSet>>()
    val byLegacyName = TreeMap<String, MutableList<ExerciseSet>>(String.CASE_INSENSITIVE_ORDER)
    records.forEachIndexed { index, record ->
        record.sets.filter { !it.isWarmup && it.exercise.isNotBlank() }.forEach { set ->
            val occurrence = ExerciseSet(index, record.date, set)
            val exerciseId = set.exerciseId
            if (exerciseId != null) {
                byId.getOrPut(exerciseId, ::mutableListOf).add(occurrence)
            } else {
                byLegacyName.getOrPut(set.exercise.trim(), ::mutableListOf).add(occurrence)
            }
        }
    }

    val legacyOnly = byLegacyName.values.mapNotNull { legacy ->
        val legacySet = legacy.first().set
        val matching = byId.values.filter { identified ->
            identified.any { it.set.matchesExercise(legacySet) }
        }.singleOrNull()
        // Keep ambiguous legacy names separate so different exercise IDs never mix.
        if (matching == null) legacy else {
            matching.addAll(legacy)
            null
        }
    }
    return (byId.values + legacyOnly)
        .map { it.sortedBy(ExerciseSet::workoutIndex) }
        .sortedBy { it.first().workoutIndex }
}

private fun StringBuilder.appendExerciseSamples(records: List<WorkoutEntry>) {
    val groups = exerciseGroups(records)
    appendLine()
    if (groups.isEmpty()) {
        appendLine("该区间暂无动作工作组明细")
        return
    }

    appendLine("最近动作工作组 · 每个动作最多 $MAX_SESSIONS 场训练")
    groups.take(MAX_EXERCISES).forEach { group ->
        val name = group.first().set.exercise.filterNot(Char::isISOControl).trim()
        val displayName = if (name.length > MAX_EXERCISE_NAME_LENGTH) {
            name.take(MAX_EXERCISE_NAME_LENGTH) + "…"
        } else {
            name.ifBlank { "未命名动作" }
        }
        appendLine(displayName)
        val sessions = group.groupBy(ExerciseSet::workoutIndex).values
        sessions.take(MAX_SESSIONS).forEach { session -> appendExerciseSession(session) }
        if (sessions.size > MAX_SESSIONS) appendLine("另有 ${sessions.size - MAX_SESSIONS} 场较早训练")
    }
    if (groups.size > MAX_EXERCISES) appendLine("另有 ${groups.size - MAX_EXERCISES} 个动作")
}

private fun StringBuilder.appendExerciseSession(session: List<ExerciseSet>) {
    val variants = session.groupingBy { it.set.weightKg to it.set.repetitions }.eachCount()
    val details = variants.entries.take(MAX_SET_VARIANTS).joinToString("、") { (variant, count) ->
        val (weight, repetitions) = variant
        val load = weight?.takeIf(Double::isFinite)?.toBigDecimal()?.summaryNumber()?.let { "$it kg" }
            ?: "重量未填"
        "$load × $repetitions 次" + if (count > 1) " × $count 组" else ""
    }
    append("${session.first().date} · ${session.size} 组：$details")
    val omitted = session.size - variants.values.take(MAX_SET_VARIANTS).sum()
    if (omitted > 0) append(" · 另有 $omitted 组")
    appendLine()
}

private fun StringBuilder.appendCardioSamples(records: List<WorkoutEntry>) {
    val sessions = records.filter { record -> record.sets.any(WorkoutSet::isCardioInterval) }
    if (sessions.isEmpty()) return
    appendLine()
    appendLine("最近有氧分段 · 最多 $MAX_SESSIONS 场训练")
    for (record in sessions.take(MAX_SESSIONS)) {
        val segments = record.sets.filter(WorkoutSet::isCardioInterval)
        appendLine(record.date.toString() + " · " + segments.size + " 段")
        for (segment in segments.take(MAX_SET_VARIANTS)) {
            val name = segment.exercise.filterNot(Char::isISOControl).take(MAX_EXERCISE_NAME_LENGTH)
            appendLine("$name · " + cardioIntervalMetrics(segment))
        }
        if (segments.size > MAX_SET_VARIANTS) appendLine("另有 " + (segments.size - MAX_SET_VARIANTS) + " 段")
    }
}

private fun StringBuilder.appendWeightTrend(records: List<WeightRecord>) {
    appendLine()
    if (records.isEmpty()) {
        appendLine("该区间暂无体重记录")
        return
    }
    appendLine("体重趋势 · ${records.size} 条记录")
    if (records.size > MAX_WEIGHT_SAMPLES) {
        appendWeight(records.first())
        appendLine("中间 ${records.size - MAX_WEIGHT_SAMPLES} 条记录略")
        records.takeLast(MAX_WEIGHT_SAMPLES - 1).forEach { appendWeight(it) }
    } else {
        records.forEach { appendWeight(it) }
    }
    if (records.size > 1) {
        val change = records.last().weightKg.toBigDecimal() - records.first().weightKg.toBigDecimal()
        val sign = if (change.signum() > 0) "+" else ""
        appendLine("区间变化 · $sign${change.summaryNumber()} kg")
    } else {
        appendLine("仅有一次体重记录，无法计算区间变化")
    }
}

private fun StringBuilder.appendWeight(record: WeightRecord) {
    appendLine("${record.date} · ${record.weightKg.toBigDecimal().summaryNumber()} kg")
}

private fun BigDecimal.summaryNumber(): String {
    val value = stripTrailingZeros()
    return if (value.precision() + abs(value.scale().toLong()) <= 24) value.toPlainString() else value.toString()
}
