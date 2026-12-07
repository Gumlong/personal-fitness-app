package com.personalfitness.app.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WorkoutRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val date = LocalDate.of(2026, 12, 7)
    private val strength = WorkoutEntry(
        date = date,
        kind = WorkoutKind.STRENGTH,
        title = "胸",
        durationSeconds = 2_115L,
        notes = "器械推胸",
        sets = listOf(WorkoutSet("器械推胸", 20.0, 12), WorkoutSet("器械推胸", 25.0, 8)),
    )

    @Test
    fun reopeningRoomPreservesTheEntryAndSetOrder() = runBlocking {
        val databaseName = "fitness-test-${UUID.randomUUID()}.db"
        try {
            Room.databaseBuilder(context, WorkoutDatabase::class.java, databaseName).build().useDatabase { database ->
                assertEquals(SaveWorkoutResult.SAVED, WorkoutRepository(database).save(strength))
            }

            Room.databaseBuilder(context, WorkoutDatabase::class.java, databaseName).build().useDatabase { database ->
                val stored = WorkoutRepository(database).entries.first().single()
                assertTrue(stored.id > 0)
                assertEquals(strength, stored.copy(id = 0))
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migratingVersionOnePreservesWorkoutDurationsAndSets() = runBlocking {
        val databaseName = "fitness-upgrade-${UUID.randomUUID()}.db"
        try {
            createVersionOneDatabase(databaseName)

            Room.databaseBuilder(context, WorkoutDatabase::class.java, databaseName)
                .addMigrations(MIGRATION_1_2)
                .build()
                .useDatabase { database ->
                    val repository = WorkoutRepository(database)
                    val migrated = repository.entries.first().associateBy(WorkoutEntry::id)
                    val savedStrength = migrated.getValue(1L)
                    assertEquals(strength.copy(id = 1L, durationSeconds = 2_100L), savedStrength)
                    assertNull(migrated.getValue(2L).durationSeconds)
                    assertEquals(Int.MAX_VALUE.toLong() * 60, migrated.getValue(3L).durationSeconds)

                    val cleared = savedStrength.copy(durationSeconds = null)
                    assertEquals(SaveWorkoutResult.SAVED, repository.save(cleared))
                    assertEquals(cleared, repository.entries.first().first { it.id == cleared.id })
                }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun restReplacementRequiresConfirmationAndKeepsMixedWorkouts() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, WorkoutDatabase::class.java).build().useDatabase { database ->
            val repository = WorkoutRepository(database)
            val rest = WorkoutEntry(date = date, kind = WorkoutKind.REST, title = "休息")
            val cardio = WorkoutEntry(date = date, kind = WorkoutKind.CARDIO, title = "跑步")

            assertEquals(SaveWorkoutResult.SAVED, repository.save(rest))
            assertEquals(SaveWorkoutResult.SAVED, repository.save(rest))
            assertEquals(WorkoutKind.REST, repository.entries.first().single().kind)
            assertEquals(SaveWorkoutResult.CONFIRM_REPLACE_REST, repository.save(strength))
            assertEquals(WorkoutKind.REST, repository.entries.first().single().kind)
            assertEquals(SaveWorkoutResult.SAVED, repository.save(strength, replaceRest = true))
            assertEquals(SaveWorkoutResult.SAVED, repository.save(cardio))
            assertEquals(SaveWorkoutResult.REST_CONFLICT, repository.save(rest))
            assertEquals(setOf(WorkoutKind.STRENGTH, WorkoutKind.CARDIO), repository.entries.first().map { it.kind }.toSet())
        }
    }

    @Test
    fun editingReplacesSetsAndDeletingRemovesTheEntry() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, WorkoutDatabase::class.java).build().useDatabase { database ->
            val repository = WorkoutRepository(database)
            repository.save(strength)
            val stored = repository.entries.first().single()
            val edited = stored.copy(sets = listOf(WorkoutSet("俯卧撑", null, 15)))

            assertEquals(SaveWorkoutResult.SAVED, repository.save(edited))
            assertEquals(edited, repository.entries.first().single())
            repository.delete(edited.id)
            assertTrue(repository.entries.first().isEmpty())
        }
    }

    private inline fun <T> WorkoutDatabase.useDatabase(block: (WorkoutDatabase) -> T): T = try {
        block(this)
    } finally {
        close()
    }

    private fun createVersionOneDatabase(name: String) {
        context.openOrCreateDatabase(name, 0, null).use { database ->
            // Match the Room schema bundled in the first APK.
            database.execSQL(
                """CREATE TABLE workouts (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    epochDay INTEGER NOT NULL,
                    kind TEXT NOT NULL,
                    title TEXT NOT NULL,
                    durationMinutes INTEGER,
                    notes TEXT NOT NULL
                )""".trimIndent(),
            )
            database.execSQL("CREATE INDEX index_workouts_epochDay ON workouts (epochDay)")
            database.execSQL(
                """CREATE TABLE workout_sets (
                    workoutId INTEGER NOT NULL,
                    position INTEGER NOT NULL,
                    exercise TEXT NOT NULL,
                    weightKg REAL,
                    repetitions INTEGER NOT NULL,
                    PRIMARY KEY (workoutId, position),
                    FOREIGN KEY (workoutId) REFERENCES workouts (id) ON UPDATE NO ACTION ON DELETE CASCADE
                )""".trimIndent(),
            )
            database.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            database.execSQL(
                "INSERT INTO room_master_table (id, identity_hash) VALUES (42, '27987ec9bce112bda9ee45b4edafa170')",
            )
            val insertWorkout = """INSERT INTO workouts (id, epochDay, kind, title, durationMinutes, notes)
                VALUES (?, ?, ?, ?, ?, ?)""".trimIndent()
            val epochDay = date.toEpochDay()
            database.execSQL(insertWorkout, arrayOf<Any?>(1L, epochDay, "STRENGTH", "胸", 35, "器械推胸"))
            database.execSQL(insertWorkout, arrayOf<Any?>(2L, epochDay, "CARDIO", "跑步", null, ""))
            database.execSQL(insertWorkout, arrayOf<Any?>(3L, epochDay, "CARDIO", "散步", Int.MAX_VALUE, ""))
            val insertSet = """INSERT INTO workout_sets (workoutId, position, exercise, weightKg, repetitions)
                VALUES (?, ?, ?, ?, ?)""".trimIndent()
            database.execSQL(insertSet, arrayOf<Any?>(1L, 1, "器械推胸", 25.0, 8))
            database.execSQL(insertSet, arrayOf<Any?>(1L, 0, "器械推胸", 20.0, 12))
            database.version = 1
        }
    }
}
