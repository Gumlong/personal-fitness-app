package com.personalfitness.app.data

data class PlannedExercise(
    val name: String,
    val exerciseId: String? = null,
    val targetSets: Int = 3,
    val targetRepetitions: Int = 12,
    val targetWeightKg: Double? = null,
)

data class WorkoutPlan(
    val id: Long = 0,
    val name: String,
    val exercises: List<PlannedExercise>,
    val archived: Boolean = false,
    val kind: WorkoutKind = WorkoutKind.STRENGTH,
)

data class WorkoutDraft(
    val entry: WorkoutEntry,
    val plan: WorkoutPlan,
    val accumulatedMillis: Long = 0,
    val startedAtMillis: Long? = null,
    val bootCount: Int? = null,
)

internal fun WorkoutPlan.withMatchedActions(sets: List<WorkoutSet>): Pair<WorkoutPlan, List<WorkoutSet>> {
    val actions = exercises.toMutableList()
    val matchedSets = sets.map { set ->
        fun matches(action: PlannedExercise): Boolean =
            if (set.exerciseId != null) action.exerciseId == set.exerciseId
            else action.exerciseId == null && action.name == set.exercise

        val currentPosition = set.actionPosition?.takeIf { actions.getOrNull(it)?.let(::matches) == true }
        val position = currentPosition ?: actions.indexOfFirst(::matches).takeIf { it >= 0 }
            ?: actions.size.also { actions.add(PlannedExercise(set.exercise, set.exerciseId)) }
        set.copy(actionPosition = position)
    }
    return copy(exercises = actions) to matchedSets
}

internal fun Long.toTimerMillis(): Long = coerceAtMost(Long.MAX_VALUE / 1_000L) * 1_000L

internal fun PlannedExercise.planExerciseKey(): String =
    exerciseId?.takeIf(String::isNotBlank)?.let { "id:$it" } ?: "name:${name.trim().lowercase()}"

internal fun List<PlannedExercise>.distinctPlanExercises(): List<PlannedExercise> =
    distinctBy(PlannedExercise::planExerciseKey)

data class WorkingWeightSummary(
    val exercise: String,
    val weightKg: Double?,
    val sets: Int,
    val repetitions: Long,
)

private data class ExerciseWeight(
    val actionPosition: Int?,
    val exercise: String,
    val weightKg: Double?,
)

fun List<WorkoutSet>.workingWeightSummaries(): List<WorkingWeightSummary> =
    filter { !it.isWarmup && !it.isCardioInterval }
        .groupBy { set ->
            ExerciseWeight(
                actionPosition = set.actionPosition,
                exercise = set.exerciseId ?: set.exercise,
                weightKg = set.weightKg,
            )
        }
        .values.map { sets ->
            val exercise = sets.first()
            WorkingWeightSummary(
                exercise = exercise.exercise,
                weightKg = exercise.weightKg,
                sets = sets.size,
                repetitions = sets.sumOf { it.repetitions.toLong() },
            )
        }
