package com.personalfitness.app.data

internal data class TrainingDurationShare(val key: String, val label: String, val seconds: Long)

internal data class TrainingDurationBreakdown(
    val shares: List<TrainingDurationShare>,
    val untimedCount: Int,
)

internal fun List<WorkoutEntry>.trainingDurationBreakdown(
    planNames: Map<Long, String>,
): TrainingDurationBreakdown {
    val completed = filter { it.kind != WorkoutKind.REST }
    val shares = completed.groupBy(WorkoutEntry::durationGroupKey).mapNotNull { (key, records) ->
        val seconds = records.fold(0L) { total, entry ->
            val duration = (entry.durationSeconds ?: 0L).coerceIn(0L, Long.MAX_VALUE - total)
            total + duration
        }
        if (seconds == 0L) return@mapNotNull null

        val latest = records.maxWith(compareBy(WorkoutEntry::date, WorkoutEntry::id))
        val planName = latest.planId?.let(planNames::get)?.trim().orEmpty()
        val label = planName.ifBlank { latest.title.trim().ifBlank { "未命名训练" } }
        TrainingDurationShare(key, label, seconds)
    }.sortedWith(
        compareByDescending(TrainingDurationShare::seconds)
            .thenBy(TrainingDurationShare::label)
            .thenBy(TrainingDurationShare::key),
    )

    return TrainingDurationBreakdown(
        shares = shares,
        untimedCount = completed.count { (it.durationSeconds ?: 0L) <= 0L },
    )
}

private fun WorkoutEntry.durationGroupKey(): String =
    planId?.let { "plan:$it" } ?: "quick:${kind.name}:${title.trim()}"
