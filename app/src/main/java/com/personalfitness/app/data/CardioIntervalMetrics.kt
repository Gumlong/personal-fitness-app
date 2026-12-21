package com.personalfitness.app.data

import java.math.BigDecimal
import java.math.RoundingMode

internal fun legacySpeedText(secondsPerKm: Int): String {
    // Old pace inputs allowed very long intervals. Avoid rounding a positive speed to zero.
    val scale = if (secondsPerKm > 360_000) 8 else 2
    return BigDecimal.valueOf(3600).divide(BigDecimal.valueOf(secondsPerKm.toLong()), scale, RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString()
}

internal fun WorkoutSet.speedText(): String? =
    speedKmh?.let(::metricValue) ?: paceSecondsPerKm?.takeIf { it > 0 }?.let(::legacySpeedText)

internal fun cardioIntervalMetrics(set: WorkoutSet): String {
    if (!set.isCardioInterval) {
        val weight = set.weightKg?.let { metricValue(it) + " kg" }
        return listOfNotNull("旧记录", weight, set.repetitions.toString() + " 次").joinToString(" · ")
    }
    return listOfNotNull(
        set.inclinePercent?.let { "坡度 " + metricValue(it) + "%" },
        set.speedText()?.let { "速度 $it km/h" },
    ).joinToString(" · ")
}

private fun metricValue(value: Double): String =
    if (value.isFinite()) BigDecimal.valueOf(value).stripTrailingZeros().toPlainString() else value.toString()
