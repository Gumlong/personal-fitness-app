package com.personalfitness.app.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

enum class SaveWorkoutResult { SAVED, CONFIRM_REPLACE_REST, REST_CONFLICT }

class WorkoutRepository(private val database: WorkoutDatabase) {
    private val dao = database.workoutDao()

    val entries: Flow<List<WorkoutEntry>> = dao.observeAll().map { rows -> rows.map(WorkoutWithSets::toEntry) }

    val plans: Flow<List<WorkoutPlan>> = dao.observePlans().map { rows -> rows.map(WorkoutPlanWithExercises::toPlan) }

    val draft: Flow<WorkoutDraft?> = dao.observeDraft().map { it?.decode() }

    suspend fun savePlan(plan: WorkoutPlan): Long {
        validatePlan(plan)
        return database.withTransaction {
            val row = WorkoutPlanRow(plan.id, plan.name.trim(), plan.archived, plan.kind.name)
            val id = if (plan.id == 0L) {
                dao.insertPlan(row)
            } else {
                check(dao.updatePlan(row) == 1) { "这份计划已被删除。" }
                dao.deletePlannedExercises(plan.id)
                plan.id
            }
            val exercises = plan.exercises.distinctPlanExercises().map { it.copy(name = it.name.trim()) }
            dao.insertPlannedExercises(exercises.mapIndexed { position, exercise ->
                PlannedExerciseRow(
                    planId = id,
                    position = position,
                    name = exercise.name,
                    exerciseId = exercise.exerciseId,
                    targetSets = exercise.targetSets,
                    targetRepetitions = exercise.targetRepetitions,
                    targetWeightKg = exercise.targetWeightKg,
                )
            })
            val active = dao.readDraft()?.decode()
            if (active != null && active.plan.id == id) {
                updateDraftPlan(active, plan.copy(name = row.name, exercises = exercises))
            }
            id
        }
    }

    suspend fun addPlanExercises(planId: Long, exercises: List<PlannedExercise>) {
        database.withTransaction {
            val current = dao.planById(planId)?.toPlan() ?: return@withTransaction
            if (current.archived) return@withTransaction
            val updated = current.exercises.appendingMissingExercises(exercises)
            if (updated == current.exercises) return@withTransaction
            savePlan(current.copy(exercises = updated))
        }
    }

    suspend fun deletePlan(id: Long) {
        dao.deletePlan(id)
    }

    suspend fun startPlan(date: LocalDate, plan: WorkoutPlan): WorkoutDraft {
        validatePlan(plan)
        require(plan.id > 0L && !plan.archived)
        return database.withTransaction {
            val activeDraft = dao.readDraft()?.decode()
            if (activeDraft != null) {
                check(activeDraft.entry.date == date && activeDraft.plan.id == plan.id) { "请先处理正在进行的训练。" }
                val current = dao.planById(plan.id)?.toPlan()
                return@withTransaction if (current == null) activeDraft else updateDraftPlan(activeDraft, current)
            }
            val currentPlan = checkNotNull(dao.planById(plan.id)?.toPlan()) { "这份计划已被删除。" }
            check(!currentPlan.archived) { "这份计划已停用。" }
            val existing = dao.plannedWorkoutOn(date.toEpochDay(), plan.id)?.toEntry()
            val draftKind = existing?.kind ?: currentPlan.kind
            val (draftPlan, sets) = currentPlan.copy(kind = draftKind).withMatchedActions(existing?.sets.orEmpty())
            val entry = existing?.copy(
                sets = sets,
                durationSeconds = existing.durationSeconds.takeIf { date.isBefore(LocalDate.now()) },
            )
                ?: WorkoutEntry(date = date, kind = draftKind, title = currentPlan.name, planId = plan.id)
            WorkoutDraft(entry, draftPlan, accumulatedMillis = existing?.durationSeconds?.toTimerMillis() ?: 0L)
                .also { dao.putDraft(WorkoutDraftRow(payload = it.encode())) }
        }
    }

    suspend fun saveDraft(draft: WorkoutDraft) {
        validatePlan(draft.plan)
        require(draft.entry.id >= 0L && draft.entry.kind == draft.plan.kind)
        require(draft.entry.planId == null || draft.entry.planId == draft.plan.id)
        require(draft.accumulatedMillis >= 0L && (draft.startedAtMillis == null || draft.startedAtMillis >= 0L))
        database.withTransaction {
            val active = dao.readDraft()?.decode()
            check(active == null || (
                active.entry.id == draft.entry.id && active.entry.date == draft.entry.date &&
                    active.plan.id == draft.plan.id && active.entry.kind == draft.entry.kind
                )) { "当前训练草稿已更改。" }
            validateSets(draft.entry, active?.entry?.sets.orEmpty())
            val retained = active?.let { draft.withCurrentPlan(it.plan) } ?: draft
            val template = dao.planById(draft.plan.id)?.toPlan()
            val updated = template?.let(retained::withCurrentPlan) ?: retained
            dao.putDraft(WorkoutDraftRow(payload = updated.encode()))
        }
    }

    private suspend fun updateDraftPlan(draft: WorkoutDraft, template: WorkoutPlan): WorkoutDraft {
        val updated = draft.withCurrentPlan(template)
        if (updated != draft) dao.putDraft(WorkoutDraftRow(payload = updated.encode()))
        return updated
    }

    suspend fun deleteDraft() {
        dao.deleteDraft()
    }

    suspend fun finishDraft(entry: WorkoutEntry, replaceRest: Boolean = false): SaveWorkoutResult {
        require(entry.id >= 0L && entry.kind != WorkoutKind.REST)
        return database.withTransaction {
            val draft = checkNotNull(dao.readDraft()) { "这场训练的草稿已关闭。" }.decode()
            check(draft.entry.date == entry.date) { "当前训练日期已更改。" }
            check(entry.id == 0L || entry.id == draft.entry.id) { "当前训练记录已更改。" }
            check(entry.kind == draft.entry.kind) { "当前训练类型已更改。" }
            val planId = draft.plan.id.takeIf { it > 0L }
            check(entry.planId == null || entry.planId == planId) { "当前训练计划已更改。" }
            val result = saveEntry(
                entry.copy(id = draft.entry.id, planId = planId),
                replaceRest,
                draft.entry.sets,
            )
            if (result == SaveWorkoutResult.SAVED) dao.deleteDraft()
            result
        }
    }

    suspend fun save(entry: WorkoutEntry, replaceRest: Boolean = false): SaveWorkoutResult =
        saveEntry(entry, replaceRest)

    private suspend fun saveEntry(
        entry: WorkoutEntry,
        replaceRest: Boolean,
        draftSets: List<WorkoutSet>? = null,
    ): SaveWorkoutResult {
        require(entry.id >= 0)
        require(entry.kind == WorkoutKind.REST || entry.title.isNotBlank())
        require(entry.durationSeconds == null || entry.durationSeconds > 0)
        require(entry.planId == null || (entry.planId > 0L && entry.kind != WorkoutKind.REST))

        return database.withTransaction {
            check(entry.id == 0L || dao.exists(entry.id)) { "这条记录已被删除。" }
            val previousSets = if (entry.kind == WorkoutKind.CARDIO && entry.sets.any { !it.isCardioInterval }) {
                draftSets ?: dao.workoutById(entry.id)?.toEntry()?.sets.orEmpty()
            } else emptyList()
            validateSets(entry, previousSets)

            val day = entry.date.toEpochDay()
            val sameDay = dao.entriesOn(day)
            val otherEntries = sameDay.filter { it.id != entry.id }
            check(entry.planId == null || otherEntries.none { it.planId == entry.planId }) {
                "当天已有这份计划的训练记录，请继续原记录。"
            }
            val otherRest = otherEntries.firstOrNull { it.kind == WorkoutKind.REST.name }
            val targetId = if (entry.kind == WorkoutKind.REST) {
                if (otherEntries.any { it.kind != WorkoutKind.REST.name }) {
                    return@withTransaction SaveWorkoutResult.REST_CONFLICT
                }

                if (otherRest != null && entry.id != 0L) dao.delete(entry.id)
                otherRest?.id ?: entry.id
            } else {
                if (sameDay.any { it.kind == WorkoutKind.REST.name } && !replaceRest) {
                    return@withTransaction SaveWorkoutResult.CONFIRM_REPLACE_REST
                }

                if (otherRest != null) dao.delete(otherRest.id)
                entry.id
            }

            val row = WorkoutRow(
                id = targetId,
                epochDay = day,
                kind = entry.kind.name,
                title = entry.title.trim().ifBlank { "休息" },
                notes = entry.notes.trim(),
                durationSeconds = entry.durationSeconds.takeUnless { entry.kind == WorkoutKind.REST },
                planId = entry.planId,
            )
            val workoutId = if (targetId == 0L) {
                dao.insert(row)
            } else {
                check(dao.update(row) == 1) { "这条记录已被删除。" }
                dao.deleteSets(targetId)
                targetId
            }

            if (entry.sets.isNotEmpty()) {
                dao.insertSets(entry.sets.mapIndexed { index, set ->
                    WorkoutSetRow(
                        workoutId = workoutId,
                        position = index,
                        exercise = set.exercise.trim(),
                        weightKg = set.weightKg,
                        repetitions = set.repetitions,
                        exerciseId = set.exerciseId,
                        isWarmup = set.isWarmup,
                        actionPosition = set.actionPosition,
                        completedAtMillis = set.completedAtMillis,
                        inclinePercent = set.inclinePercent,
                        paceSecondsPerKm = set.paceSecondsPerKm,
                        speedKmh = set.speedKmh,
                    )
                })
            }

            SaveWorkoutResult.SAVED
        }
    }

    suspend fun delete(id: Long) {
        database.withTransaction {
            check(dao.readDraft()?.decode()?.entry?.id != id) { "这条训练正在续记，请先完成或放弃续记。" }
            dao.delete(id)
        }
    }
}

private fun WorkoutWithSets.toEntry(): WorkoutEntry = WorkoutEntry(
    id = workout.id,
    date = LocalDate.ofEpochDay(workout.epochDay),
    kind = WorkoutKind.valueOf(workout.kind),
    title = workout.title,
    durationSeconds = workout.durationSeconds,
    notes = workout.notes,
    sets = sets.sortedBy(WorkoutSetRow::position).map { set ->
        WorkoutSet(
            exercise = set.exercise,
            weightKg = set.weightKg,
            repetitions = set.repetitions,
            exerciseId = set.exerciseId,
            isWarmup = set.isWarmup,
            actionPosition = set.actionPosition,
            completedAtMillis = set.completedAtMillis,
            inclinePercent = set.inclinePercent,
            paceSecondsPerKm = set.paceSecondsPerKm,
            speedKmh = set.speedKmh,
        )
    },
    planId = workout.planId,
)

private fun WorkoutPlanWithExercises.toPlan(): WorkoutPlan = WorkoutPlan(
    id = plan.id,
    name = plan.name,
    archived = plan.archived,
    kind = WorkoutKind.valueOf(plan.kind),
    exercises = exercises.sortedBy(PlannedExerciseRow::position).map { exercise ->
        PlannedExercise(
            name = exercise.name,
            exerciseId = exercise.exerciseId,
            targetSets = exercise.targetSets,
            targetRepetitions = exercise.targetRepetitions,
            targetWeightKg = exercise.targetWeightKg,
        )
    },
)

private fun validatePlan(plan: WorkoutPlan) {
    require(plan.id >= 0 && plan.name.isNotBlank() && plan.exercises.isNotEmpty())
    require(plan.kind != WorkoutKind.REST)
    require(plan.exercises.all { exercise ->
        exercise.name.isNotBlank() && exercise.targetSets > 0 && exercise.targetRepetitions > 0 &&
            validWeight(exercise.targetWeightKg)
    })
}

private fun validateSets(entry: WorkoutEntry, previous: List<WorkoutSet>) {
    require(entry.sets.all(::isValidSet))
    when (entry.kind) {
        WorkoutKind.REST -> require(entry.sets.isEmpty())
        WorkoutKind.STRENGTH -> require(entry.sets.none(WorkoutSet::isCardioInterval))
        WorkoutKind.CARDIO -> {
            // Older cardio plans stored working-set fields. Keep those exact readings when
            // resuming or editing an existing record without interpreting them as measurements.
            val legacyCounts = previous.legacySetCounts()
            require(entry.sets.legacySetCounts().all { (set, count) ->
                count <= legacyCounts.getOrDefault(set, 0)
            })
        }
    }
}

private fun List<WorkoutSet>.legacySetCounts(): Map<WorkoutSet, Int> =
    asSequence().filterNot(WorkoutSet::isCardioInterval)
        .groupingBy { it.copy(exercise = it.exercise.trim(), actionPosition = null) }.eachCount()

private fun isValidSet(set: WorkoutSet): Boolean {
    if (set.exercise.isBlank() || (set.actionPosition ?: 0) < 0 ||
        (set.completedAtMillis ?: 0L) < 0L
    ) return false
    return if (set.isCardioInterval) {
        set.repetitions == 0 && set.weightKg == null &&
            (set.inclinePercent?.let { it.isFinite() && it in 0.0..100.0 } ?: true) &&
            (set.paceSecondsPerKm?.let { it > 0 && set.speedKmh == null } ?: true) &&
            (set.speedKmh?.let { it.isFinite() && it > 0 } ?: true)
    } else {
        set.repetitions > 0 && validWeight(set.weightKg)
    }
}

private fun validWeight(weightKg: Double?): Boolean =
    weightKg == null || weightKg.isFinite() && weightKg >= 0
