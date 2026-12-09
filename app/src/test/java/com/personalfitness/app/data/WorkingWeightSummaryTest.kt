package com.personalfitness.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkingWeightSummaryTest {
    @Test
    fun totalsActualRepetitionsPerWeightWithoutWarmups() {
        val sets = listOf(
            WorkoutSet("哑铃侧平举", 15.0, 5, isWarmup = true),
            WorkoutSet("哑铃侧平举", 15.0, 8),
            WorkoutSet("哑铃侧平举", 12.0, 12),
            WorkoutSet("哑铃侧平举", 15.0, 10),
            WorkoutSet("坐姿哑铃推肩", 15.0, 12),
        )

        assertEquals(
            listOf(
                WorkingWeightSummary("哑铃侧平举", 15.0, 2, 18),
                WorkingWeightSummary("哑铃侧平举", 12.0, 1, 12),
                WorkingWeightSummary("坐姿哑铃推肩", 15.0, 1, 12),
            ),
            sets.workingWeightSummaries(),
        )
    }

    @Test
    fun distinguishesRepeatedPlanPositionsAndKeepsBodyweight() {
        val sets = listOf(
            WorkoutSet("俯卧撑", null, 9, exerciseId = "001", actionPosition = 0),
            WorkoutSet("俯卧撑", null, 8, exerciseId = "001", actionPosition = 1),
        )

        assertEquals(
            listOf(
                WorkingWeightSummary("俯卧撑", null, 1, 9),
                WorkingWeightSummary("俯卧撑", null, 1, 8),
            ),
            sets.workingWeightSummaries(),
        )
    }
}
