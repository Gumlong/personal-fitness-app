package com.personalfitness.app.data

import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONObject

internal fun migrateLegacyCardioPlans(db: SupportSQLiteDatabase) {
    val actionsByPlan = mutableMapOf<Long, MutableList<LegacyAction>>()
    db.query("SELECT planId, name, exerciseId FROM workout_plan_exercises").use { rows ->
        while (rows.moveToNext()) {
            actionsByPlan.getOrPut(rows.getLong(0)) { mutableListOf() }
                .add(LegacyAction(rows.getString(1), rows.getString(2)))
        }
    }
    val candidates = buildMap {
        db.query("SELECT id, name FROM workout_plans").use { rows ->
            while (rows.moveToNext()) {
                val id = rows.getLong(0)
                val name = rows.getString(1).trim()
                val actions = actionsByPlan[id].orEmpty()
                val plan = LegacyPlan(name, actions)
                if (plan.isCardio) put(id, plan)
            }
        }
    }
    if (candidates.isEmpty()) return

    val convertedWorkouts = mutableSetOf<Long>()
    for ((id, plan) in candidates) {
        db.execSQL("UPDATE workout_plans SET kind = 'CARDIO' WHERE id = ?", arrayOf(id))
        for ((workoutId, record) in db.legacyWorkouts(id)) {
            if (plan.matchesCardioSession(record.title, record.actions)) {
                db.execSQL("UPDATE workouts SET kind = 'CARDIO' WHERE id = ?", arrayOf(workoutId))
                convertedWorkouts.add(workoutId)
            }
        }
    }

    val storedDraft = db.query("SELECT payload FROM workout_drafts WHERE id = 0").use { rows ->
        if (rows.moveToFirst()) WorkoutDraftRow(payload = rows.getString(0)) else null
    } ?: return
    val draft = runCatching { storedDraft.decode() }.getOrNull() ?: return
    if (draft.entry.kind != WorkoutKind.STRENGTH) return
    val plan = candidates[draft.plan.id] ?: return
    val actions = draft.entry.sets.map { LegacyAction(it.exercise, it.exerciseId) }
    val draftPlan = LegacyPlan(draft.plan.name, draft.plan.exercises.map { LegacyAction(it.name, it.exerciseId) })
    val shouldConvert = if (draft.entry.id > 0L) {
        draft.entry.id in convertedWorkouts
    } else {
        draftPlan.isCardio && plan.matchesCardioSession(draft.entry.title, actions)
    }
    if (!shouldConvert) return

    val payload = JSONObject(storedDraft.payload).apply {
        getJSONObject("entry").put("kind", WorkoutKind.CARDIO.name)
        getJSONObject("plan").put("kind", WorkoutKind.CARDIO.name)
    }
    db.execSQL("UPDATE workout_drafts SET payload = ? WHERE id = 0", arrayOf(payload.toString()))
}

private fun SupportSQLiteDatabase.legacyWorkouts(planId: Long): Map<Long, LegacyWorkout> = buildMap {
    query(
        """SELECT workout.id, workout.title, sets.exercise, sets.exerciseId
            FROM workouts workout LEFT JOIN workout_sets sets ON sets.workoutId = workout.id
            WHERE workout.planId = ? AND workout.kind = 'STRENGTH'""".trimIndent(),
        arrayOf(planId),
    ).use { rows ->
        while (rows.moveToNext()) {
            val workout = getOrPut(rows.getLong(0)) { LegacyWorkout(rows.getString(1)) }
            if (!rows.isNull(2)) workout.actions.add(LegacyAction(rows.getString(2), rows.getString(3)))
        }
    }
}

private data class LegacyWorkout(val title: String, val actions: MutableList<LegacyAction> = mutableListOf())

private data class LegacyPlan(val name: String, val actions: List<LegacyAction>) {
    val isCardio: Boolean
        get() = (explicitCardioName(name) && actions.none(LegacyAction::isClearlyStrength)) ||
            (actions.isNotEmpty() && actions.all(LegacyAction::isClearlyCardio))

    fun matchesCardioSession(title: String, recorded: List<LegacyAction>): Boolean {
        val matchesTitle = title.trim() == name.trim() || explicitCardioName(title) || cardioName(title)
        if (recorded.isEmpty()) return matchesTitle
        if (recorded.all(LegacyAction::isClearlyCardio)) return true
        return matchesTitle && explicitCardioName(name) && recorded.all { action ->
            !action.isClearlyStrength && (action.isClearlyCardio || actions.any(action::matches))
        }
    }
}

private data class LegacyAction(val name: String, val catalogId: String?) {
    val isClearlyCardio: Boolean
        get() = catalogId in CARDIO_ACTION_IDS || cardioName(name)

    val isClearlyStrength: Boolean
        get() = !isClearlyCardio && (
            catalogId?.let { CATALOG_ID.matches(it) && it !in ALL_LEGACY_CARDIO_IDS } == true ||
                STRENGTH_ACTION_WORDS.any(name::contains)
            )

    fun matches(other: LegacyAction): Boolean =
        if (catalogId != null && other.catalogId != null) catalogId == other.catalogId
        else name.trim().equals(other.name.trim(), ignoreCase = true)
}

private fun explicitCardioName(name: String): Boolean =
    name.contains("有氧") && MIXED_PLAN_WORDS.none(name::contains)

private fun cardioName(name: String): Boolean = name.trim().lowercase() in CARDIO_ACTION_NAMES

// Existing catalogue IDs for recognizable cardio equipment and locomotion. Broader
// cardio-tagged exercises can still belong to a strength plan and do not prove its type.
private val CARDIO_ACTION_IDS = setOf("2331", "2612", "0685", "0684", "3656", "2138", "0798", "2141", "3666", "2311", "3637")
private val ALL_LEGACY_CARDIO_IDS = CARDIO_ACTION_IDS + setOf(
    "3220", "3672", "3360", "1160", "1201", "3221", "3636", "0501", "3224", "0630", "3638",
    "3219", "3222", "3361", "3671", "3223", "3318", "3655",
)
private val CATALOG_ID = Regex("[0-9]{4}")
private val MIXED_PLAN_WORDS = listOf("力量", "无氧", "混合", "非有氧")
private val STRENGTH_ACTION_WORDS = listOf("卧推", "深蹲", "硬拉", "推肩", "弯举", "下拉", "侧平举")
private val CARDIO_ACTION_NAMES = setOf(
    "跑步", "跑步（器械）", "跑步机", "跑步机跑步", "跑步机爬坡", "跑步机爬坡走", "爬坡走", "爬坡有氧", "户外跑步", "慢跑",
    "快走", "室外步行", "跳绳", "骑行", "健身车骑行", "动感单车", "椭圆机", "登阶机", "爬楼梯",
    "划船机", "游泳", "treadmill", "running", "cycling",
)
