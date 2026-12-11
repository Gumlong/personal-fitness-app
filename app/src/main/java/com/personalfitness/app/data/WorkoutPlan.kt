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
        val exercise = PlannedExercise(set.exercise, set.exerciseId)
        val key = exercise.planExerciseKey()
        val currentPosition = set.actionPosition?.takeIf { actions.getOrNull(it)?.planExerciseKey() == key }
        val position = currentPosition ?: actions.indexOfFirst { it.planExerciseKey() == key }.takeIf { it >= 0 }
            ?: actions.size.also { actions.add(exercise) }
        set.copy(actionPosition = position)
    }
    return copy(exercises = actions) to matchedSets
}

internal fun Long.toTimerMillis(): Long = coerceAtMost(Long.MAX_VALUE / 1_000L) * 1_000L

internal fun PlannedExercise.planExerciseKey(): String =
    exerciseId?.takeIf(String::isNotBlank)?.let { "id:$it" } ?: "name:${name.trim().lowercase()}"

internal fun List<PlannedExercise>.distinctPlanExercises(): List<PlannedExercise> =
    distinctBy(PlannedExercise::planExerciseKey)

internal fun List<PlannedExercise>.appendingMissingExercises(
    additions: List<PlannedExercise>,
): List<PlannedExercise> {
    val keys = mapTo(mutableSetOf(), PlannedExercise::planExerciseKey)
    val missing = additions.filter { keys.add(it.planExerciseKey()) }
    return if (missing.isEmpty()) this else this + missing
}

internal fun WorkoutDraft.withCurrentPlan(template: WorkoutPlan): WorkoutDraft {
    val title = if (entry.title.trim() == plan.name.trim()) template.name else entry.title
    return copy(
        entry = entry.copy(title = title),
        plan = plan.copy(
            name = template.name,
            exercises = plan.exercises.appendingMissingExercises(template.exercises),
        ),
    )
}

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
