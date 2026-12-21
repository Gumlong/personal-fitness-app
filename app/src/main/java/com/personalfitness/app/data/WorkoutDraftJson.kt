package com.personalfitness.app.data

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

internal fun WorkoutDraft.encode(): String = JSONObject().apply {
    put("entry", JSONObject().apply {
        put("id", entry.id)
        put("planId", entry.planId)
        put("date", entry.date.toEpochDay())
        put("kind", entry.kind.name)
        put("title", entry.title)
        put("durationSeconds", entry.durationSeconds)
        put("notes", entry.notes)
        put("sets", JSONArray().apply {
            for (set in entry.sets) {
                put(JSONObject().apply {
                    put("exercise", set.exercise)
                    put("weightKg", set.weightKg)
                    put("repetitions", set.repetitions)
                    put("exerciseId", set.exerciseId)
                    put("isWarmup", set.isWarmup)
                    put("actionPosition", set.actionPosition)
                    put("completedAtMillis", set.completedAtMillis)
                    put("inclinePercent", set.inclinePercent)
                    put("paceSecondsPerKm", set.paceSecondsPerKm)
                    put("speedKmh", set.speedKmh)
                })
            }
        })
    })
    put("plan", JSONObject().apply {
        put("id", plan.id)
        put("name", plan.name)
        put("archived", plan.archived)
        put("kind", plan.kind.name)
        put("exercises", JSONArray().apply {
            for (exercise in plan.exercises) {
                put(JSONObject().apply {
                    put("name", exercise.name)
                    put("exerciseId", exercise.exerciseId)
                    put("targetSets", exercise.targetSets)
                    put("targetRepetitions", exercise.targetRepetitions)
                    put("targetWeightKg", exercise.targetWeightKg)
                })
            }
        })
    })
    put("accumulatedMillis", accumulatedMillis)
    put("startedAtMillis", startedAtMillis)
    put("bootCount", bootCount)
}.toString()

internal fun WorkoutDraftRow.decode(): WorkoutDraft {
    val data = JSONObject(payload)
    val entry = data.getJSONObject("entry")
    val plan = data.getJSONObject("plan")
    val kind = WorkoutKind.valueOf(entry.getString("kind"))
    return WorkoutDraft(
        entry = WorkoutEntry(
            id = entry.optLong("id"),
            date = LocalDate.ofEpochDay(entry.getLong("date")),
            kind = kind,
            title = entry.getString("title"),
            durationSeconds = entry.longOrNull("durationSeconds"),
            notes = entry.getString("notes"),
            sets = entry.getJSONArray("sets").objects().map { set ->
                WorkoutSet(
                    exercise = set.getString("exercise"),
                    weightKg = set.doubleOrNull("weightKg"),
                    repetitions = set.getInt("repetitions"),
                    exerciseId = set.textOrNull("exerciseId"),
                    isWarmup = set.getBoolean("isWarmup"),
                    actionPosition = set.intOrNull("actionPosition"),
                    completedAtMillis = set.longOrNull("completedAtMillis"),
                    inclinePercent = set.doubleOrNull("inclinePercent"),
                    paceSecondsPerKm = set.intOrNull("paceSecondsPerKm"),
                    speedKmh = set.doubleOrNull("speedKmh"),
                )
            },
            planId = entry.longOrNull("planId"),
        ),
        plan = WorkoutPlan(
            id = plan.getLong("id"),
            name = plan.getString("name"),
            archived = plan.optBoolean("archived"),
            kind = plan.textOrNull("kind")?.let(WorkoutKind::valueOf) ?: kind,
            exercises = plan.getJSONArray("exercises").objects().map { exercise ->
                PlannedExercise(
                    name = exercise.getString("name"),
                    exerciseId = exercise.textOrNull("exerciseId"),
                    targetSets = exercise.getInt("targetSets"),
                    targetRepetitions = exercise.getInt("targetRepetitions"),
                    targetWeightKg = exercise.doubleOrNull("targetWeightKg"),
                )
            },
        ),
        accumulatedMillis = data.getLong("accumulatedMillis"),
        startedAtMillis = data.longOrNull("startedAtMillis"),
        bootCount = data.intOrNull("bootCount"),
    )
}

private fun JSONArray.objects(): List<JSONObject> = List(length(), ::getJSONObject)
private fun JSONObject.textOrNull(key: String) = if (isNull(key)) null else getString(key)
private fun JSONObject.intOrNull(key: String) = if (isNull(key)) null else getInt(key)
private fun JSONObject.longOrNull(key: String) = if (isNull(key)) null else getLong(key)
private fun JSONObject.doubleOrNull(key: String) = if (isNull(key)) null else getDouble(key)
