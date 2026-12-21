package com.personalfitness.app.data

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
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
import java.time.YearMonth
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
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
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
    fun migratingVersionTwoRetainsOldSetsAsWorkingSets() = runBlocking {
        val databaseName = "fitness-upgrade-" + UUID.randomUUID() + ".db"
        try {
            createVersionTwoDatabase(databaseName)

            Room.databaseBuilder(context, WorkoutDatabase::class.java, databaseName)
                .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                .build()
                .useDatabase { database ->
                    val repository = WorkoutRepository(database)
                    val stored = repository.entries.first().first { it.id == 1L }
                    assertEquals(strength.copy(id = 1L, durationSeconds = 2_100L), stored)
                    assertEquals(2, stored.sets.workingWeightSummaries().sumOf { it.sets })
                    assertTrue(repository.plans.first().isEmpty())
                    assertNull(repository.draft.first())
                }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun finishingPlanKeepsWarmupsAndRemovesDraftOnlyAfterSuccessfulSave() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, WorkoutDatabase::class.java).build().useDatabase { database ->
            val repository = WorkoutRepository(database)
            val plan = WorkoutPlan(name = "胸", exercises = listOf(PlannedExercise("器械推胸", "press")))
            val planId = repository.savePlan(plan)
            val savedPlan = plan.copy(id = planId)
            assertEquals(savedPlan, repository.plans.first().single())
            val actual = strength.copy(planId = planId, sets = strength.sets.mapIndexed { index, set ->
                set.copy(exerciseId = "press", isWarmup = index == 0, actionPosition = 0)
            })
            val draft = WorkoutDraft(actual, savedPlan, accumulatedMillis = 3_000L)
            repository.saveDraft(draft)
            assertEquals(draft, repository.draft.first())

            val rest = WorkoutEntry(date = date, kind = WorkoutKind.REST, title = "休息")
            assertEquals(SaveWorkoutResult.SAVED, repository.save(rest))
            assertEquals(SaveWorkoutResult.CONFIRM_REPLACE_REST, repository.finishDraft(actual))
            assertEquals(draft, repository.draft.first())
            assertEquals(SaveWorkoutResult.SAVED, repository.finishDraft(actual, replaceRest = true))
            assertNull(repository.draft.first())
            assertEquals(actual, repository.entries.first().single().copy(id = 0))
            assertEquals(listOf(WorkingWeightSummary("器械推胸", 25.0, 1, 8)), actual.sets.workingWeightSummaries())
        }
    }

    @Test
    fun startsTheSamePlanOnTheSameDayWithPreviousSetsAndTime() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, WorkoutDatabase::class.java).build().useDatabase { database ->
            val repository = WorkoutRepository(database)
            val exercises = listOf(PlannedExercise("器械推胸", "press"), PlannedExercise("哑铃卧推", "dumbbell"))
            val template = WorkoutPlan(name = "胸", exercises = exercises)
            val plan = template.copy(id = repository.savePlan(template))
            val initial = repository.startPlan(date, plan)
            val firstSet = WorkoutSet("器械推胸", 20.0, 12, "press", actionPosition = 0, completedAtMillis = 1001)
            repository.finishDraft(initial.entry.copy(durationSeconds = 60, notes = "第一段", sets = listOf(firstSet)))

            val reordered = plan.copy(exercises = exercises.reversed())
            repository.savePlan(reordered)
            val continued = repository.startPlan(date, reordered)
            val originalRecordId = repository.entries.first().single().id
            assertEquals(originalRecordId, continued.entry.id)
            assertEquals("第一段", continued.entry.notes)
            assertEquals(60_000L, continued.accumulatedMillis)
            assertEquals(firstSet.copy(actionPosition = 1), continued.entry.sets.single())
            val secondSet = firstSet.copy(actionPosition = 1, repetitions = 9, completedAtMillis = 2002)
            repository.finishDraft(continued.entry.copy(durationSeconds = 90, sets = continued.entry.sets + secondSet))
            val saved = repository.entries.first().single()
            assertEquals(originalRecordId, saved.id)
            assertEquals(90L, saved.durationSeconds)
            assertEquals(listOf(1001L, 2002L), saved.sets.map(WorkoutSet::completedAtMillis))

            val tomorrow = repository.startPlan(date.plusDays(1), reordered)
            assertTrue(tomorrow.entry.sets.isEmpty())
            assertEquals(0L, tomorrow.entry.id)
        }
    }

    @Test
    fun versionThreeJoinsMatchingPlanRecordsButKeepsOtherSessionsSeparate() = runBlocking {
        val databaseName = "fitness-plan-upgrade-${UUID.randomUUID()}.db"
        try {
            createVersionThreeDatabase(databaseName)
            Room.databaseBuilder(context, WorkoutDatabase::class.java, databaseName)
                .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                .build()
                .useDatabase { database ->
                    val repository = WorkoutRepository(database)
                    val records = repository.entries.first().associateBy(WorkoutEntry::id)
                    val joined = records.getValue(1L)
                    assertEquals(setOf(1L, 3L, 4L, 5L), records.keys)
                    assertEquals(1L, joined.planId)
                    assertEquals("片段一\n片段二", joined.notes)
                    assertEquals(180L, joined.durationSeconds)
                    assertEquals(listOf(8, 10), joined.sets.map(WorkoutSet::repetitions))
                    assertEquals(listOf("侧平举", "推肩"), joined.sets.map(WorkoutSet::exercise))
                    assertEquals(listOf(0, 1), joined.sets.map(WorkoutSet::actionPosition))
                    assertTrue(joined.sets.all { it.completedAtMillis == null })
                    assertNull(records.getValue(3L).planId)
                    assertNull(records.getValue(4L).planId)
                    assertEquals(1L, records.getValue(5L).planId)
                    val continuedDraft = requireNotNull(repository.draft.first())
                    assertEquals(joined.id, continuedDraft.entry.id)
                    assertEquals(listOf(8, 10, 9), continuedDraft.entry.sets.map(WorkoutSet::repetitions))
                    assertEquals(185_000L, continuedDraft.accumulatedMillis)
                    repository.finishDraft(continuedDraft.entry)
                    assertEquals(listOf(8, 10, 9), repository.entries.first()
                        .first { it.id == joined.id }.sets.map(WorkoutSet::repetitions))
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

    @Test
    fun cardioIntervalsPersistThroughRenameAndSameDayContinuationAndCountAsCardio() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, WorkoutDatabase::class.java).build().useDatabase { database ->
            val repository = WorkoutRepository(database)
            val walk = PlannedExercise("跑步机爬坡走", "3666")
            val template = WorkoutPlan(name = "有氧训练", exercises = listOf(walk, walk), kind = WorkoutKind.CARDIO)
            val plan = template.copy(id = repository.savePlan(template), exercises = listOf(walk))
            assertEquals(plan, repository.plans.first().single())
            val start = repository.startPlan(date, plan)
            assertEquals(WorkoutKind.CARDIO, start.entry.kind)
            val incline = WorkoutSet(walk.name, null, 0, walk.exerciseId, inclinePercent = 8.5)
            val updated = start.copy(entry = start.entry.copy(notes = "第一段", sets = listOf(incline)))
            repository.saveDraft(updated)
            val renamed = plan.copy(name = "有氧爬坡")
            repository.savePlan(renamed)
            repository.saveDraft(updated) // A running editor may still hold the old plan name.
            val draft = requireNotNull(repository.draft.first())
            assertEquals(renamed, draft.plan)
            assertEquals(renamed.name, draft.entry.title)
            assertEquals(updated.entry.notes, draft.entry.notes)
            assertEquals(updated.entry.sets, draft.entry.sets)
            assertEquals(SaveWorkoutResult.SAVED, repository.finishDraft(draft.entry.copy(durationSeconds = 60)))

            val original = repository.entries.first().single()
            val continued = repository.startPlan(date, renamed)
            assertEquals(original.id, continued.entry.id)
            assertEquals(60_000L, continued.accumulatedMillis)
            assertEquals(8.5, continued.entry.sets.single().inclinePercent)
            val paced = incline.copy(inclinePercent = null, paceSecondsPerKm = 385)
            assertEquals(
                SaveWorkoutResult.SAVED,
                repository.finishDraft(continued.entry.copy(sets = continued.entry.sets + paced, durationSeconds = 90)),
            )
            val records = repository.entries.first()
            assertEquals(original.id, records.single().id)
            assertEquals(385, records.single().sets.last().paceSecondsPerKm)
            assertEquals(90L, records.single().durationSeconds)
            assertEquals(MonthSummary(1, 0, 1, 0), monthSummary(records, YearMonth.from(date)))
        }
    }

    @Test
    fun refusesInvalidIntervalsAndDoesNotChangeExistingWorkoutKindWhenPlanKindChanges() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, WorkoutDatabase::class.java).build().useDatabase { database ->
            val repository = WorkoutRepository(database)
            val action = PlannedExercise("跑步", "0685")
            val template = WorkoutPlan(name = "有氧", exercises = listOf(action), kind = WorkoutKind.CARDIO)
            val plan = template.copy(id = repository.savePlan(template))
            val draft = repository.startPlan(date, plan)
            val valid = WorkoutSet("跑步", null, 0, paceSecondsPerKm = 390)
            for (invalid in listOf(
                valid.copy(paceSecondsPerKm = 0),
                valid.copy(speedKmh = 4.5),
                valid.copy(paceSecondsPerKm = null, speedKmh = 0.0),
                valid.copy(paceSecondsPerKm = null, speedKmh = -1.0),
                valid.copy(paceSecondsPerKm = null, speedKmh = Double.POSITIVE_INFINITY),
                valid.copy(inclinePercent = Double.NaN),
                valid.copy(inclinePercent = 101.0),
                valid.copy(weightKg = 5.0),
                valid.copy(repetitions = 10),
                valid.copy(paceSecondsPerKm = null, repetitions = 10),
            )) {
                val result = runCatching { repository.finishDraft(draft.entry.copy(sets = listOf(invalid))) }
                assertTrue(result.exceptionOrNull() is IllegalArgumentException)
                assertEquals(draft, repository.draft.first())
            }
            repository.finishDraft(draft.entry.copy(sets = listOf(valid)))
            val strengthPlan = plan.copy(kind = WorkoutKind.STRENGTH)
            repository.savePlan(strengthPlan)
            val continued = repository.startPlan(date, strengthPlan)
            assertEquals(WorkoutKind.CARDIO, continued.entry.kind)
            assertEquals(WorkoutKind.CARDIO, continued.plan.kind)
            assertEquals(390, continued.entry.sets.single().paceSecondsPerKm)
            repository.deleteDraft()
            assertEquals(WorkoutKind.STRENGTH, repository.startPlan(date.plusDays(1), strengthPlan).entry.kind)
        }
    }

    @Test
    fun versionFiveCorrectsClearCardioWithoutConvertingLegacySetValues() = runBlocking {
        val databaseName = "fitness-cardio-upgrade-${UUID.randomUUID()}.db"
        try {
            createVersionFiveDatabase(databaseName)
            Room.databaseBuilder(context, WorkoutDatabase::class.java, databaseName)
                .addMigrations(MIGRATION_5_6, MIGRATION_6_7)
                .build()
                .useDatabase { database ->
                    val repository = WorkoutRepository(database)
                    val plans = repository.plans.first().associateBy(WorkoutPlan::id)
                    assertEquals(WorkoutKind.CARDIO, plans.getValue(7).kind)
                    assertEquals(WorkoutKind.CARDIO, plans.getValue(8).kind)
                    assertEquals(WorkoutKind.STRENGTH, plans.getValue(9).kind)
                    val records = repository.entries.first().associateBy(WorkoutEntry::id)
                    val cardio = records.getValue(11)
                    assertEquals(WorkoutKind.CARDIO, cardio.kind)
                    assertEquals(WorkoutKind.STRENGTH, records.getValue(12).kind)
                    assertEquals(date, cardio.date)
                    assertEquals(150L, cardio.durationSeconds)
                    assertEquals("保留原有记录", cardio.notes)
                    val legacy = cardio.sets.single()
                    assertEquals(8.5, legacy.weightKg)
                    assertEquals(10, legacy.repetitions)
                    assertEquals(1001L, legacy.completedAtMillis)
                    assertNull(legacy.inclinePercent)
                    assertNull(legacy.paceSecondsPerKm)

                    val draft = requireNotNull(repository.draft.first())
                    assertEquals(WorkoutKind.CARDIO, draft.plan.kind)
                    assertEquals(WorkoutKind.CARDIO, draft.entry.kind)
                    assertEquals(155_000L, draft.accumulatedMillis)
                    assertEquals(legacy, draft.entry.sets.single())
                    val interval = WorkoutSet("跑步机爬坡走", null, 0, "3666", inclinePercent = 8.5, paceSecondsPerKm = 395)
                    repository.finishDraft(draft.entry.copy(sets = draft.entry.sets + interval))
                    val finished = repository.entries.first().first { it.id == cardio.id }
                    assertEquals(listOf(legacy, interval), finished.sets)
                }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun versionSixKeepsOriginalPaceAndAddsSpeedToDraftAndHistory() = runBlocking {
        val name = "fitness-speed-upgrade-${UUID.randomUUID()}.db"
        try {
            createVersionFiveDatabase(name)
            val config = SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        MIGRATION_5_6.migrate(db)
                        db.execSQL("DELETE FROM workout_drafts")
                        db.execSQL(
                            """UPDATE workout_sets SET weightKg = NULL, repetitions = 0, inclinePercent = 8.5,
                               paceSecondsPerKm = 390 WHERE workoutId = 11""",
                        )
                    }
                }).build()
            FrameworkSQLiteOpenHelperFactory().create(config).use { it.writableDatabase }
            Room.databaseBuilder(context, WorkoutDatabase::class.java, name)
                .addMigrations(MIGRATION_6_7)
                .build().useDatabase { database ->
                    val repository = WorkoutRepository(database)
                    val plan = repository.plans.first().first { it.id == 7L }
                    val draft = repository.startPlan(date, plan)
                    val first = draft.entry.sets.single()
                    assertEquals(390, first.paceSecondsPerKm)
                    assertNull(first.speedKmh)
                    assertEquals("坡度 8.5% · 速度 9.23 km/h", cardioIntervalMetrics(first))
                    val second = first.copy(inclinePercent = null, paceSecondsPerKm = null, speedKmh = 4.5)
                    val intervals = listOf(first, second)
                    repository.saveDraft(draft.copy(entry = draft.entry.copy(sets = intervals)))
                    val resumed = requireNotNull(repository.draft.first())
                    assertEquals(intervals, resumed.entry.sets)
                    assertEquals(SaveWorkoutResult.SAVED, repository.finishDraft(resumed.entry))
                    val stored = repository.entries.first().first { it.id == 11L }
                    assertEquals(intervals, stored.sets)
                    assertEquals(150L, stored.durationSeconds)
                }
        } finally {
            context.deleteDatabase(name)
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

    private fun createVersionTwoDatabase(name: String) {
        createVersionOneDatabase(name)
        context.openOrCreateDatabase(name, 0, null).use { database ->
            database.execSQL("ALTER TABLE workouts ADD COLUMN durationSeconds INTEGER")
            database.execSQL("UPDATE workouts SET durationSeconds = durationMinutes * 60 WHERE durationMinutes > 0")
            database.execSQL("UPDATE room_master_table SET identity_hash = '8558e7e4000d22a31992a800d6ab1a4e' WHERE id = 42")
            database.version = 2
        }
    }

    private fun createVersionThreeDatabase(name: String) {
        createVersionTwoDatabase(name)
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: SupportSQLiteDatabase) = Unit
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    MIGRATION_2_3.migrate(db)
                }
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
            val database = helper.writableDatabase
            database.execSQL("DELETE FROM workout_sets")
            database.execSQL("DELETE FROM workouts")
            database.execSQL("INSERT INTO workout_plans (id,name) VALUES (1,'肩'),(2,'同名'),(3,'同名')")
            database.execSQL(
                """INSERT INTO workout_plan_exercises (planId,position,name,exerciseId,targetSets,targetRepetitions)
                    VALUES (1,0,'侧平举','raise',3,12),(1,1,'推肩','press',3,12),
                    (2,0,'侧平举','raise',3,12),(3,0,'侧平举','raise',3,12)""",
            )
            val today = date.toEpochDay()
            database.execSQL(
                """INSERT INTO workouts (id,epochDay,kind,title,notes,durationSeconds) VALUES
                    (1,?,'STRENGTH','肩','片段一',60),(2,?,'STRENGTH','肩','片段二',120),
                    (3,?,'STRENGTH','肩','快速打卡',NULL),(4,?,'STRENGTH','同名','',NULL),
                    (5,?,'STRENGTH','肩','',NULL)""",
                arrayOf(today, today, today, today, today + 1),
            )
            database.execSQL(
                """INSERT INTO workout_sets (workoutId,position,exercise,weightKg,repetitions,exerciseId,actionPosition)
                    VALUES (1,0,'侧平举',15,8,'raise',0),(2,0,'推肩',17.5,10,'press',1),
                    (3,0,'侧平举',15,7,'raise',NULL),(4,0,'侧平举',15,6,'raise',0),(5,0,'侧平举',12,11,'raise',0)""",
            )
            database.execSQL(
                "INSERT INTO workout_drafts (id,payload) VALUES (0,?)",
                arrayOf(
                    """{"entry":{"date":$today,"kind":"STRENGTH","title":"肩","notes":"草稿","sets":[
                     {"exercise":"侧平举","weightKg":15,"repetitions":9,"exerciseId":"raise","isWarmup":false,"actionPosition":0}]},
                     "plan":{"id":1,"name":"肩","exercises":[{"name":"侧平举","exerciseId":"raise","targetSets":3,"targetRepetitions":12},
                     {"name":"推肩","exerciseId":"press","targetSets":3,"targetRepetitions":12}]},
                     "accumulatedMillis":5000}""",
                ),
            )
        }
    }

    private fun createVersionFiveDatabase(name: String) {
        createVersionThreeDatabase(name)
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                override fun onCreate(db: SupportSQLiteDatabase) = Unit
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    MIGRATION_3_4.migrate(db)
                    MIGRATION_4_5.migrate(db)
                }
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
            val db = helper.writableDatabase
            db.execSQL("DELETE FROM workout_drafts")
            db.execSQL("DELETE FROM workout_sets")
            db.execSQL("DELETE FROM workouts")
            db.execSQL("DELETE FROM workout_plan_exercises")
            db.execSQL("DELETE FROM workout_plans")
            db.execSQL("INSERT INTO workout_plans (id,name) VALUES (7,'有氧训练'),(8,'爬坡'),(9,'力量与有氧混合')")
            db.execSQL(
                """INSERT INTO workout_plan_exercises (planId,position,name,exerciseId,targetSets,targetRepetitions)
                    VALUES (7,0,'跑步机爬坡走','3666',3,12),(8,0,'跑步机爬坡',NULL,3,12),
                    (9,0,'跑步机爬坡走','3666',3,12),(9,1,'杠铃深蹲','0043',3,12)""",
            )
            val day = date.toEpochDay()
            db.execSQL(
                """INSERT INTO workouts (id,epochDay,kind,title,notes,durationSeconds,planId) VALUES
                    (11,?,'STRENGTH','有氧训练','保留原有记录',150,7),
                    (12,?,'STRENGTH','旧力量记录','',250,7)""",
                arrayOf(day, day + 1),
            )
            db.execSQL(
                """INSERT INTO workout_sets
                    (workoutId,position,exercise,weightKg,repetitions,exerciseId,actionPosition,completedAtMillis)
                    VALUES (11,0,'跑步机爬坡走',8.5,10,'3666',0,1001),(12,0,'杠铃深蹲',65,10,'0043',0,1002)""",
            )
            db.execSQL(
                "INSERT INTO workout_drafts (id,payload) VALUES (0,?)",
                arrayOf(
                    """{"entry":{"id":11,"planId":7,"date":$day,"kind":"STRENGTH","title":"有氧训练",
                     "notes":"旧草稿","durationSeconds":150,"sets":[{"exercise":"跑步机爬坡走","weightKg":8.5,
                     "repetitions":10,"exerciseId":"3666","isWarmup":false,"actionPosition":0,"completedAtMillis":1001}]},
                     "plan":{"id":7,"name":"有氧训练","exercises":[{"name":"跑步机爬坡走","exerciseId":"3666",
                     "targetSets":3,"targetRepetitions":12}]},"accumulatedMillis":155000}""",
                ),
            )
        }
    }
}
