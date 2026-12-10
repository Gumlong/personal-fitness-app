package com.personalfitness.app.data

import java.math.BigDecimal
import java.util.Locale

internal fun cardioIntervalMetrics(set: WorkoutSet): String {
    if (!set.isCardioInterval) {
        val weight = set.weightKg?.let { metricValue(it) + " kg" }
        return listOfNotNull("旧记录", weight, set.repetitions.toString() + " 次").joinToString(" · ")
    }
    return listOfNotNull(
        set.inclinePercent?.let { "坡度 " + metricValue(it) + "%" },
        set.paceSecondsPerKm?.let { seconds ->
            "配速 " + String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60) + " /公里"
        },
    ).joinToString(" · ")
}

private fun metricValue(value: Double): String =
    if (value.isFinite()) BigDecimal.valueOf(value).stripTrailingZeros().toPlainString() else value.toString()
