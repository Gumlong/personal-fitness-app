package com.personalfitness.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ExerciseCatalogTest {
    private val catalog = listOf(
        CatalogExercise("0334", "dumbbell lateral raise", "shoulders", "dumbbell", "delts", emptyList()),
        CatalogExercise("0178", "cable lateral raise", "shoulders", "cable", "delts", emptyList()),
        CatalogExercise("0025", "barbell bench press", "chest", "barbell", "pectorals", emptyList()),
    )

    @Test fun matchesChineseAliasesAndEnglishTerms() {
        assertEquals(listOf("0334", "0178"), catalog.searchCatalog("侧平举").map { it.id })
        assertEquals(listOf("0025"), catalog.searchCatalog("BENCH PRESS").map { it.id })
        assertEquals(listOf("0025"), catalog.searchCatalog("卧推 杠铃").map { it.id })
    }

    @Test fun intersectsFiltersAndUsesStableSourceIds() {
        assertEquals(
            listOf("0178"),
            catalog.searchCatalog("lateral", "shoulders", "cable", "delts").map { it.id },
        )
        assertEquals(emptyList<CatalogExercise>(), catalog.searchCatalog("lateral", body = "chest"))
    }

    @Test fun localizedNamesAreUsedForSearchAndPlanSelection() {
        val exercise = CatalogExercise(
            "1582", "reclining big toe pose with rope", "upper legs", "rope", "hamstrings", emptyList(),
            localizedName = "仰卧手抓脚趾式（辅助带）",
        )
        assertEquals("仰卧手抓脚趾式（辅助带）", exercise.plannedExercise().name)
        assertEquals(listOf(exercise), listOf(exercise).searchCatalog("仰卧 脚趾"))
        assertEquals(listOf(exercise), listOf(exercise).searchCatalog("reclining toe"))
    }
}
