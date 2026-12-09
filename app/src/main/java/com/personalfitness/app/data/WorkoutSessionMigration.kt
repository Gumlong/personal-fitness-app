package com.personalfitness.app.data

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate

private data class LegacyPlanRecord(
    val id: Long,
    val day: Long,
    val planId: Long,
    val title: String,
    val duration: Long?,
    val notes: String,
)

internal fun migrateLegacyPlanWorkouts(db: SupportSQLiteDatabase) {
    // Require both a unique plan name and the structured exercise identifiers written by the old plan editor.
    val candidates = db.query(
        """
        SELECT w.id, w.epochDay, p.id, w.title, w.durationSeconds, w.notes
        FROM workouts w
        JOIN (SELECT name, MIN(id) AS id FROM workout_plans GROUP BY name HAVING COUNT(*) = 1) p
            ON p.name = w.title
        WHERE w.kind = 'STRENGTH'
          AND EXISTS (SELECT 1 FROM workout_sets s WHERE s.workoutId = w.id)
          AND NOT EXISTS (
              SELECT 1 FROM workout_sets s WHERE s.workoutId = w.id AND (
                  s.actionPosition IS NULL OR NOT EXISTS (
                      SELECT 1 FROM workout_plan_exercises e WHERE e.planId = p.id AND (
                          e.exerciseId = s.exerciseId OR (
                              e.exerciseId IS NULL AND s.exerciseId IS NULL AND e.name = s.exercise
                          )
                      )
                  )
              )
          )
        ORDER BY w.id
        """.trimIndent(),
    ).use { rows ->
        buildList {
            while (rows.moveToNext()) {
                add(
                    LegacyPlanRecord(
                        rows.getLong(0), rows.getLong(1), rows.getLong(2), rows.getString(3),
                        rows.longOrNull(4), rows.getString(5),
                    ),
                )
            }
        }
    }
    candidates.groupBy { it.day to it.planId }.values.forEach { records ->
        val canonical = records.first()
        val plan = legacyPlanSnapshot(db, canonical.planId, canonical.title)
        val (_, sets) = plan.withMatchedActions(records.flatMap { legacySets(db, it.id) })
        val duration = records.mapNotNull(LegacyPlanRecord::duration).reduceOrNull(::addNonnegative)
        val notes = records.map(LegacyPlanRecord::notes).filter(String::isNotBlank).distinct().joinToString("\n")
        db.execSQL(
            "UPDATE workouts SET planId = ?, durationSeconds = ?, notes = ? WHERE id = ?",
            arrayOf<Any?>(canonical.planId, duration, notes, canonical.id),
        )
        records.forEach { db.execSQL("DELETE FROM workout_sets WHERE workoutId = ?", arrayOf(it.id)) }
        sets.forEachIndexed { order, set ->
            db.execSQL(
                """
                INSERT INTO workout_sets (workoutId, position, exercise, weightKg, repetitions, exerciseId,
                    isWarmup, actionPosition, completedAtMillis) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(
                    canonical.id, order, set.exercise, set.weightKg, set.repetitions, set.exerciseId,
                    if (set.isWarmup) 1 else 0, set.actionPosition, set.completedAtMillis,
                ),
            )
        }
        records.drop(1).forEach { db.execSQL("DELETE FROM workouts WHERE id = ?", arrayOf(it.id)) }
    }
    migrateLegacyDraft(db)
}

private fun legacyPlanSnapshot(db: SupportSQLiteDatabase, planId: Long, title: String): WorkoutPlan {
    val exercises = db.query(
        "SELECT name, exerciseId FROM workout_plan_exercises WHERE planId = ? ORDER BY position",
        arrayOf(planId),
    ).use { rows ->
        buildList {
            while (rows.moveToNext()) add(PlannedExercise(rows.getString(0), rows.stringOrNull(1)))
        }
    }
    return WorkoutPlan(planId, title, exercises)
}

private fun legacySets(db: SupportSQLiteDatabase, workoutId: Long): List<WorkoutSet> = db.query(
    """SELECT exercise, weightKg, repetitions, exerciseId, isWarmup, actionPosition, completedAtMillis
        FROM workout_sets WHERE workoutId = ? ORDER BY position""".trimIndent(),
    arrayOf(workoutId),
).use { rows ->
    buildList {
        while (rows.moveToNext()) {
            add(
                WorkoutSet(
                    exercise = rows.getString(0),
                    weightKg = if (rows.isNull(1)) null else rows.getDouble(1),
                    repetitions = rows.getInt(2),
                    exerciseId = rows.stringOrNull(3),
                    isWarmup = rows.getInt(4) != 0,
                    actionPosition = if (rows.isNull(5)) null else rows.getInt(5),
                    completedAtMillis = rows.longOrNull(6),
                ),
            )
        }
    }
}

private fun migrateLegacyDraft(db: SupportSQLiteDatabase) {
    val draft = db.query("SELECT payload FROM workout_drafts WHERE id = 0").use { rows ->
        if (rows.moveToFirst()) WorkoutDraftRow(payload = rows.getString(0)).decode() else null
    } ?: return
    val planId = draft.plan.id.takeIf { it > 0L } ?: return
    val matched = db.query(
        "SELECT id, epochDay, planId, title, durationSeconds, notes FROM workouts WHERE epochDay = ? AND planId = ?",
        arrayOf(draft.entry.date.toEpochDay(), planId),
    ).use { rows ->
        if (rows.moveToFirst()) LegacyPlanRecord(
            rows.getLong(0), rows.getLong(1), rows.getLong(2), rows.getString(3),
            rows.longOrNull(4), rows.getString(5),
        ) else null
    }
    val updated = if (matched == null) {
        draft.copy(entry = draft.entry.copy(planId = planId))
    } else {
        val duration = draft.entry.durationSeconds
            ?.let { addNonnegative(it, matched.duration ?: 0L) }
            ?: matched.duration.takeIf { draft.entry.date.isBefore(LocalDate.now()) }
        val notes = listOf(matched.notes, draft.entry.notes).filter(String::isNotBlank).distinct().joinToString("\n")
        val (plan, sets) = draft.plan.withMatchedActions(legacySets(db, matched.id) + draft.entry.sets)
        draft.copy(
            entry = draft.entry.copy(
                id = matched.id, planId = planId, durationSeconds = duration, notes = notes, sets = sets,
            ),
            plan = plan,
            accumulatedMillis = addNonnegative(draft.accumulatedMillis, matched.duration?.toTimerMillis() ?: 0L),
        )
    }
    db.execSQL("UPDATE workout_drafts SET payload = ? WHERE id = 0", arrayOf(updated.encode()))
}

private fun addNonnegative(first: Long, second: Long): Long = first + second.coerceAtMost(Long.MAX_VALUE - first)

private fun Cursor.longOrNull(column: Int): Long? = if (isNull(column)) null else getLong(column)
private fun Cursor.stringOrNull(column: Int): String? = if (isNull(column)) null else getString(column)
