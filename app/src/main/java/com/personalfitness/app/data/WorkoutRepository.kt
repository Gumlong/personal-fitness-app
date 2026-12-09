package com.personalfitness.app.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

enum class SaveWorkoutResult { SAVED, CONFIRM_REPLACE_REST, REST_CONFLICT }

class WorkoutRepository(private val database: WorkoutDatabase) {
    private val dao = database.workoutDao()

    val entries: Flow<List<WorkoutEntry>> = dao.observeAll().map { rows -> rows.map(WorkoutWithSets::toEntry) }

    val plans: Flow<List<WorkoutPlan>> = dao.observePlans().map { rows ->
        rows.map { (plan, exercises) ->
            WorkoutPlan(
                id = plan.id,
                name = plan.name,
                archived = plan.archived,
                exercises = exercises.sortedBy { it.position }.map { exercise ->
                    PlannedExercise(
                        name = exercise.name,
                        exerciseId = exercise.exerciseId,
                        targetSets = exercise.targetSets,
                        targetRepetitions = exercise.targetRepetitions,
                        targetWeightKg = exercise.targetWeightKg,
                    )
                },
            )
        }
    }

    val draft: Flow<WorkoutDraft?> = dao.observeDraft().map { it?.decode() }

    suspend fun savePlan(plan: WorkoutPlan): Long {
        validatePlan(plan)
        return database.withTransaction {
            val row = WorkoutPlanRow(plan.id, plan.name.trim(), plan.archived)
            val id = if (plan.id == 0L) {
                dao.insertPlan(row)
            } else {
                check(dao.updatePlan(row) == 1) { "这份计划已被删除。" }
                dao.deletePlannedExercises(plan.id)
                plan.id
            }
            dao.insertPlannedExercises(plan.exercises.mapIndexed { position, exercise ->
                PlannedExerciseRow(
                    planId = id,
                    position = position,
                    name = exercise.name.trim(),
                    exerciseId = exercise.exerciseId,
                    targetSets = exercise.targetSets,
                    targetRepetitions = exercise.targetRepetitions,
                    targetWeightKg = exercise.targetWeightKg,
                )
            })
            id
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
                return@withTransaction activeDraft
            }
            val existing = dao.plannedWorkoutOn(date.toEpochDay(), plan.id)?.toEntry()
            val (draftPlan, sets) = plan.withMatchedActions(existing?.sets.orEmpty())
            val entry = existing?.copy(
                sets = sets,
                durationSeconds = existing.durationSeconds.takeIf { date.isBefore(LocalDate.now()) },
            )
                ?: WorkoutEntry(date = date, kind = WorkoutKind.STRENGTH, title = plan.name, planId = plan.id)
            WorkoutDraft(entry, draftPlan, accumulatedMillis = existing?.durationSeconds?.toTimerMillis() ?: 0L)
                .also { dao.putDraft(WorkoutDraftRow(payload = it.encode())) }
        }
    }

    suspend fun saveDraft(draft: WorkoutDraft) {
        validatePlan(draft.plan)
        require(draft.entry.id >= 0L && draft.entry.kind == WorkoutKind.STRENGTH)
        require(draft.entry.planId == null || draft.entry.planId == draft.plan.id)
        require(draft.accumulatedMillis >= 0L && (draft.startedAtMillis == null || draft.startedAtMillis >= 0L))
        require(draft.entry.sets.all(::isValidSet))
        database.withTransaction {
            val active = dao.readDraft()?.decode()
            check(active == null || (
                active.entry.id == draft.entry.id && active.entry.date == draft.entry.date &&
                    active.plan.id == draft.plan.id
                )) { "当前训练草稿已更改。" }
            dao.putDraft(WorkoutDraftRow(payload = draft.encode()))
        }
    }

    suspend fun deleteDraft() {
        dao.deleteDraft()
    }

    suspend fun finishDraft(entry: WorkoutEntry, replaceRest: Boolean = false): SaveWorkoutResult {
        require(entry.id >= 0L && entry.kind == WorkoutKind.STRENGTH)
        return database.withTransaction {
            val draft = checkNotNull(dao.readDraft()) { "这场训练的草稿已关闭。" }.decode()
            check(draft.entry.date == entry.date) { "当前训练日期已更改。" }
            check(entry.id == 0L || entry.id == draft.entry.id) { "当前训练记录已更改。" }
            val planId = draft.plan.id.takeIf { it > 0L }
            check(entry.planId == null || entry.planId == planId) { "当前训练计划已更改。" }
            val result = save(entry.copy(id = draft.entry.id, planId = planId), replaceRest)
            if (result == SaveWorkoutResult.SAVED) dao.deleteDraft()
            result
        }
    }

    suspend fun save(entry: WorkoutEntry, replaceRest: Boolean = false): SaveWorkoutResult {
        require(entry.id >= 0)
        require(entry.kind == WorkoutKind.REST || entry.title.isNotBlank())
        require(entry.durationSeconds == null || entry.durationSeconds > 0)
        require(entry.kind == WorkoutKind.STRENGTH || entry.sets.isEmpty())
        require(entry.planId == null || (entry.planId > 0L && entry.kind == WorkoutKind.STRENGTH))
        require(entry.sets.all(::isValidSet))

        return database.withTransaction {
            check(entry.id == 0L || dao.exists(entry.id)) { "这条记录已被删除。" }

            val day = entry.date.toEpochDay()
            val sameDay = dao.entriesOn(day)
            val otherEntries = sameDay.filter { it.id != entry.id }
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
        )
    },
    planId = workout.planId,
)

private fun validatePlan(plan: WorkoutPlan) {
    require(plan.id >= 0 && plan.name.isNotBlank() && plan.exercises.isNotEmpty())
    require(plan.exercises.all { exercise ->
        exercise.name.isNotBlank() && exercise.targetSets > 0 && exercise.targetRepetitions > 0 &&
            validWeight(exercise.targetWeightKg)
    })
}

private fun isValidSet(set: WorkoutSet): Boolean =
    set.exercise.isNotBlank() && set.repetitions > 0 && validWeight(set.weightKg) &&
        (set.actionPosition == null || set.actionPosition >= 0) &&
        (set.completedAtMillis == null || set.completedAtMillis >= 0L)

private fun validWeight(weightKg: Double?): Boolean =
    weightKg == null || weightKg.isFinite() && weightKg >= 0
