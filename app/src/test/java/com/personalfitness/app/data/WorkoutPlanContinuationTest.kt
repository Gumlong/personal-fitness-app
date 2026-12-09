package com.personalfitness.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutPlanContinuationTest {
    @Test
    fun reorderedPlanRetainsRecordedExerciseAndCompletedTime() {
        val push = PlannedExercise("坐姿哑铃推肩", "0405")
        val raise = PlannedExercise("哑铃侧平举", "0334")
        val plan = WorkoutPlan(id = 8L, name = "肩", exercises = listOf(push, raise))
        val savedSets = listOf(
            WorkoutSet(raise.name, 15.0, 8, raise.exerciseId, actionPosition = 0, completedAtMillis = 1000L),
            WorkoutSet(push.name, 17.5, 10, push.exerciseId, actionPosition = 1, completedAtMillis = 2000L),
            WorkoutSet("临时动作", null, 12, actionPosition = 2, completedAtMillis = 3000L),
        )

        val (sessionPlan, continuedSets) = plan.withMatchedActions(savedSets)

        assertEquals(listOf(push, raise, PlannedExercise("临时动作")), sessionPlan.exercises)
        assertEquals(listOf(1, 0, 2), continuedSets.map(WorkoutSet::actionPosition))
        assertEquals(savedSets, continuedSets.mapIndexed { index, set -> set.copy(actionPosition = index) })
    }
}
