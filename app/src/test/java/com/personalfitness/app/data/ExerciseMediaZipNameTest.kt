package com.personalfitness.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExerciseMediaZipNameTest {
    @Test
    fun recognizesWrappedDatasetAndSimpleFiles() {
        assertEquals(
            ExerciseMediaZipEntry("0025", "exercises-dataset-main", isAnimation = false),
            exerciseMediaZipEntry("exercises-dataset-main/images/0025-EIeI8Vf.jpg"),
        )
        assertEquals(
            ExerciseMediaZipEntry("0025", "", isAnimation = true),
            exerciseMediaZipEntry("videos/0025.gif"),
        )
    }

    @Test
    fun excludesTraversalAndEntriesOutsideTheMediaFolders() {
        for (path in listOf(
            "../videos/0025.gif",
            "/videos/0025.gif",
            "archive/../images/0025.jpg",
            "archive\\images\\0025.jpg",
            "wrong/0025.gif",
            "videos/0025.jpg",
            "images/0025.gif",
            "videos/0025.gif.exe",
        )) {
            assertNull(path, exerciseMediaZipEntry(path))
        }
    }
}
