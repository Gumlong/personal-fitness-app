package com.personalfitness.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProgressRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val day = LocalDate.of(2026, 12, 8)

    @Test
    fun movingWeightToOccupiedDatePreservesBothUntilConfirmed() = runBlocking {
        withRepository { repository, _ ->
            val first = WeightRecord(day, 74.5)
            val second = WeightRecord(day.plusDays(1), 74.2)
            assertTrue(repository.saveWeight(first))
            assertTrue(repository.saveWeight(second))

            val moved = first.copy(date = second.date, weightKg = 74.4)
            assertFalse(repository.saveWeight(moved, previousDate = first.date))
            assertEquals(listOf(second, first), repository.state.first().weights)

            assertTrue(repository.saveWeight(moved, previousDate = first.date, replace = true))
            assertEquals(listOf(moved), repository.state.first().weights)
        }
    }

    @Test
    fun updatingGoalAndMovingPhotoDatePreserveExistingRecord() = runBlocking {
        withRepository { repository, database ->
            repository.saveGoal(70.0)
            assertEquals(70.0, requireNotNull(repository.state.first().targetWeightKg), 0.001)
            repository.saveGoal(null)
            assertNull(repository.state.first().targetWeightKg)

            database.progressDao().insertPhotos(
                listOf(FitnessPhotoRow(epochDay = day.toEpochDay(), fileName = "photo-date-test.image")),
            )
            val photo = repository.state.first().photos.single()
            repository.movePhoto(photo.id, day.minusDays(2))
            assertEquals(photo.copy(date = day.minusDays(2)), repository.state.first().photos.single())
            repository.deletePhoto(photo.id)
            assertTrue(repository.state.first().photos.isEmpty())
        }
    }

    private suspend fun withRepository(
        block: suspend (ProgressRepository, WorkoutDatabase) -> Unit,
    ) {
        val database = Room.inMemoryDatabaseBuilder(context, WorkoutDatabase::class.java).build()
        try {
            block(ProgressRepository(context, database), database)
        } finally {
            database.close()
        }
    }
}
