package com.personalfitness.app.ui

import com.personalfitness.app.data.WorkoutSet
import com.personalfitness.app.data.cardioIntervalMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardioSpeedInputTest {
    private val draft = SetDraft(fieldId = 1, exercise = "跑步机爬坡", isCardioInterval = true)

    @Test
    fun decimalSpeedRoundTripsWithOrWithoutIncline() {
        for (input in listOf("4.5", "4,5", " 4.50 ")) {
            val set = requireNotNull(draft.copy(speed = input).toWorkoutSet())
            assertEquals(4.5, set.speedKmh)
            assertNull(set.paceSecondsPerKm)
            assertEquals("速度 4.5 km/h", cardioIntervalMetrics(set))
            assertEquals("4.5", SetDraft.fromSet(1, set).speed)
        }
        val both = requireNotNull(draft.copy(speed = "5.75", incline = "8.5").toWorkoutSet())
        assertEquals("坡度 8.5% · 速度 5.75 km/h", cardioIntervalMetrics(both))
        assertEquals(both, SetDraft.fromSet(1, both).toWorkoutSet())
        assertEquals("坡度 0%", cardioIntervalMetrics(requireNotNull(draft.copy(incline = "0").toWorkoutSet())))
    }

    @Test
    fun invalidSpeedDoesNotPassWithValidIncline() {
        assertNull(draft.toWorkoutSet())
        for (invalid in listOf("0", "-1", "6:30", "NaN", "Infinity", "1e6", "4.5.2", "4 km/h")) {
            assertNull(invalid, draft.copy(incline = "8", speed = invalid).toWorkoutSet())
        }
    }

    @Test
    fun restoresEditorRowsAcrossThePaceToSpeedChange() {
        val fields = listOf("1", "跑步机", "", "0", "3666", "false", "0", "1200", "8.5")
        val old = requireNotNull(setDraftSaver.restore(listOf("v4") + fields + listOf("6:30", "true"))).single()
        assertEquals("9.23", old.speed)
        assertEquals(390, old.toWorkoutSet()?.paceSecondsPerKm)
        val updated = requireNotNull(
            setDraftSaver.restore(listOf("v5") + fields + listOf("4.5", "true", "390")),
        ).single()
        assertEquals(4.5, updated.toWorkoutSet()?.speedKmh)
        assertNull(updated.toWorkoutSet()?.paceSecondsPerKm)
        assertEquals(8.5, updated.toWorkoutSet()?.inclinePercent)
    }

    @Test
    fun legacyPaceIsOnlyReplacedWhenSpeedChanges() {
        val original = WorkoutSet("跑步机", null, 0, completedAtMillis = 1200, paceSecondsPerKm = 390)
        val editor = SetDraft.fromSet(3, original)
        assertEquals("9.23", editor.speed)
        assertEquals(original, editor.toWorkoutSet())
        assertEquals(original.copy(inclinePercent = 6.0), editor.copy(incline = "6").toWorkoutSet())
        val corrected = editor.copy(speed = "4.5").toWorkoutSet()
        assertEquals(original.copy(paceSecondsPerKm = null, speedKmh = 4.5), corrected)
        assertEquals("4.5", SetDraft.fromSet(1, original.copy(paceSecondsPerKm = 800)).speed)
        assertEquals("10", SetDraft.fromSet(1, original.copy(paceSecondsPerKm = 360)).speed)
        assertEquals(
            original.copy(inclinePercent = 8.0, paceSecondsPerKm = null),
            editor.copy(incline = "8", speed = "").toWorkoutSet(),
        )
    }
}
