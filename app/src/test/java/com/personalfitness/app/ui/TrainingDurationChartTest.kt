package com.personalfitness.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TrainingDurationChartTest {
    @Test
    fun keepsShortNamesAndAbbreviatesLongNamesAfterThreeCharacters() {
        assertEquals("胸", durationPieTitle("胸"))
        assertEquals("练肩日", durationPieTitle("练肩日"))
        assertEquals("有氧长…", durationPieTitle("有氧长名称往返坡度训练复盘"))
        assertEquals("🏃胸背…", durationPieTitle("🏃胸背训练"))
    }
}
