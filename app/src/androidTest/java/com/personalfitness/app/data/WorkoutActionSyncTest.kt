package com.personalfitness.app.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkoutActionSyncTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val date = LocalDate.now()
    private val press = PlannedExercise("推肩", "press", targetSets = 4, targetWeightKg = 15.0)
    private val raise = PlannedExercise("侧平举", "raise")
    private val added = PlannedExercise("反向飞鸟", "fly", targetSets = 5)
    private val workingSets = listOf(
        WorkoutSet(press.name, 15.0, 8, press.exerciseId, actionPosition = 0, completedAtMillis = 1_000),
        WorkoutSet(press.name, 12.0, 10, press.exerciseId, actionPosition = 0, completedAtMillis = 2_000),
    )

    @Test
    fun planAdditionReachesAnOpenDraftAndSurvivesAnOlderAutosave() = runBlocking {
        withRepository { repository ->
            val original = WorkoutPlan(name = "肩", exercises = listOf(press, raise))
            val plan = original.copy(id = repository.savePlan(original))
            val draft = repository.startPlan(date, plan)
            val saved = draft.copy(
                entry = draft.entry.copy(sets = workingSets),
                accumulatedMillis = 30_000,
                startedAtMillis = 50_000,
                bootCount = 7,
            )
            repository.saveDraft(saved)

            repository.savePlan(plan.copy(exercises = listOf(added, raise, press)))

            val updated = saved.copy(plan = plan.copy(exercises = listOf(press, raise, added)))
            assertEquals(updated, repository.draft.first())
            assertEquals(updated, repository.startPlan(date, plan))

            val later = saved.copy(entry = saved.entry.copy(notes = "补记"))
            repository.saveDraft(later)
            assertEquals(updated.copy(entry = later.entry), repository.draft.first())
            assertEquals(SaveWorkoutResult.SAVED, repository.finishDraft(later.entry))
            assertEquals(workingSets, repository.entries.first().single().sets)
            assertNull(repository.draft.first())
        }
    }

    @Test
    fun workoutAdditionUpdatesOnlyTheLinkedTemplateAndDoesNotCreateWorkSets() = runBlocking {
        withRepository { repository ->
            val original = WorkoutPlan(name = "肩", exercises = listOf(press))
            val plan = original.copy(id = repository.savePlan(original))
            val other = original.copy(id = repository.savePlan(original))
            val start = repository.startPlan(date, plan)
            val legacy = PlannedExercise("仅本次动作")
            repository.saveDraft(start.copy(plan = plan.copy(exercises = plan.exercises + legacy)))

            repository.addPlanExercises(plan.id, listOf(raise, added))
            repository.addPlanExercises(
                plan.id,
                listOf(raise.copy(name = "别名", targetSets = 6), added),
            )
            val savedPlans = repository.plans.first().associateBy(WorkoutPlan::id)
            val updated = plan.copy(exercises = listOf(press, raise, added))
            assertEquals(updated, savedPlans.getValue(plan.id))
            assertEquals(other, savedPlans.getValue(other.id))

            val draft = requireNotNull(repository.draft.first())
            assertEquals(listOf(press, legacy, raise, added), draft.plan.exercises)
            assertEquals(emptyList<WorkoutSet>(), draft.entry.sets)
            assertEquals(emptyList<WorkoutEntry>(), repository.entries.first())

            val entry = draft.entry.copy(sets = workingSets, durationSeconds = 90)
            assertEquals(SaveWorkoutResult.SAVED, repository.finishDraft(entry))
            val stored = repository.entries.first().single()
            val continued = repository.startPlan(date, plan)
            assertEquals(stored.id, continued.entry.id)
            assertEquals(updated, continued.plan)
            assertEquals(workingSets, continued.entry.sets)
            assertEquals(90_000L, continued.accumulatedMillis)
        }
    }

    private suspend fun withRepository(block: suspend (WorkoutRepository) -> Unit) {
        val database = Room.inMemoryDatabaseBuilder(context, WorkoutDatabase::class.java).build()
        try {
            block(WorkoutRepository(database))
        } finally {
            database.close()
        }
    }
}
