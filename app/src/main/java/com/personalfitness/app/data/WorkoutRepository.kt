package com.personalfitness.app.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

enum class SaveWorkoutResult { SAVED, CONFIRM_REPLACE_REST, REST_CONFLICT }

class WorkoutRepository(private val database: WorkoutDatabase) {
    private val dao = database.workoutDao()

    val entries: Flow<List<WorkoutEntry>> = dao.observeAll().map { rows ->
        rows.map { (workout, sets) ->
            WorkoutEntry(
                id = workout.id,
                date = LocalDate.ofEpochDay(workout.epochDay),
                kind = WorkoutKind.valueOf(workout.kind),
                title = workout.title,
                durationSeconds = workout.durationSeconds,
                notes = workout.notes,
                sets = sets.sortedBy { it.position }.map {
                    WorkoutSet(it.exercise, it.weightKg, it.repetitions)
                },
            )
        }
    }

    suspend fun save(entry: WorkoutEntry, replaceRest: Boolean = false): SaveWorkoutResult {
        require(entry.id >= 0)
        require(entry.kind == WorkoutKind.REST || entry.title.isNotBlank())
        require(entry.durationSeconds == null || entry.durationSeconds > 0)
        require(entry.kind == WorkoutKind.STRENGTH || entry.sets.isEmpty())
        require(entry.sets.all { set ->
            set.exercise.isNotBlank() && set.repetitions > 0 &&
                (set.weightKg == null || set.weightKg.isFinite() && set.weightKg >= 0)
        })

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
                    WorkoutSetRow(workoutId, index, set.exercise.trim(), set.weightKg, set.repetitions)
                })
            }

            SaveWorkoutResult.SAVED
        }
    }

    suspend fun delete(id: Long) {
        dao.delete(id)
    }
}
