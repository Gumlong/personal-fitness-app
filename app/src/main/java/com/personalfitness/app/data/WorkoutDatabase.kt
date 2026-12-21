package com.personalfitness.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.ColumnInfo
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

internal val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE workouts ADD COLUMN durationSeconds INTEGER")
        db.execSQL("UPDATE workouts SET durationSeconds = durationMinutes * 60 WHERE durationMinutes > 0")
    }
}

internal val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE workout_sets ADD COLUMN exerciseId TEXT")
        db.execSQL("ALTER TABLE workout_sets ADD COLUMN isWarmup INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE workout_sets ADD COLUMN actionPosition INTEGER")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS workout_plans (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL)",
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS workout_plan_exercises (
                planId INTEGER NOT NULL, position INTEGER NOT NULL, name TEXT NOT NULL,
                exerciseId TEXT, targetSets INTEGER NOT NULL, targetRepetitions INTEGER NOT NULL,
                targetWeightKg REAL,
                PRIMARY KEY (planId, position),
                FOREIGN KEY (planId) REFERENCES workout_plans (id) ON UPDATE NO ACTION ON DELETE CASCADE
            )""".trimIndent(),
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS workout_drafts (id INTEGER NOT NULL PRIMARY KEY, payload TEXT NOT NULL)",
        )
    }
}

internal val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE workouts ADD COLUMN planId INTEGER")
        db.execSQL("ALTER TABLE workout_sets ADD COLUMN completedAtMillis INTEGER")
        migrateLegacyPlanWorkouts(db)
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_workouts_epochDay_planId ON workouts (epochDay, planId)")
    }
}

internal val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE workout_plans ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS weight_records (epochDay INTEGER NOT NULL PRIMARY KEY, weightKg REAL NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS weight_goal (id INTEGER NOT NULL PRIMARY KEY, weightKg REAL NOT NULL)",
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS fitness_photos (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                epochDay INTEGER NOT NULL,
                fileName TEXT NOT NULL
            )""".trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_fitness_photos_epochDay ON fitness_photos (epochDay)")
    }
}

internal val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE workout_plans ADD COLUMN kind TEXT NOT NULL DEFAULT 'STRENGTH'")
        db.execSQL("ALTER TABLE workout_sets ADD COLUMN inclinePercent REAL")
        db.execSQL("ALTER TABLE workout_sets ADD COLUMN paceSecondsPerKm INTEGER")
        migrateLegacyCardioPlans(db)
    }
}

internal val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Keep original pace values intact. New intervals store the actual treadmill setting.
        db.execSQL("ALTER TABLE workout_sets ADD COLUMN speedKmh REAL")
    }
}

@Database(
    entities = [
        WorkoutRow::class, WorkoutSetRow::class, WorkoutPlanRow::class,
        PlannedExerciseRow::class, WorkoutDraftRow::class,
        WeightRecordRow::class, WeightGoalRow::class, FitnessPhotoRow::class,
    ],
    version = 7,
)
abstract class WorkoutDatabase : RoomDatabase() {
    abstract fun workoutDao(): WorkoutDao
    abstract fun progressDao(): ProgressDao

    companion object {
        fun open(context: Context): WorkoutDatabase = Room.databaseBuilder(
            context.applicationContext,
            WorkoutDatabase::class.java,
            "fitness-workouts.db",
        ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7).build()
    }
}

@Entity(
    tableName = "workouts",
    indices = [Index(value = ["epochDay"]), Index(value = ["epochDay", "planId"], unique = true)],
)
data class WorkoutRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val epochDay: Long,
    val kind: String,
    val title: String,
    // Retain the v1 column so the upgrade does not rebuild the table and its related sets.
    val durationMinutes: Int? = null,
    val notes: String,
    val durationSeconds: Long?,
    val planId: Long? = null,
)

@Entity(
    tableName = "workout_sets",
    primaryKeys = ["workoutId", "position"],
    foreignKeys = [ForeignKey(
        entity = WorkoutRow::class,
        parentColumns = ["id"],
        childColumns = ["workoutId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class WorkoutSetRow(
    val workoutId: Long,
    val position: Int,
    val exercise: String,
    val weightKg: Double?,
    val repetitions: Int,
    val exerciseId: String? = null,
    @ColumnInfo(defaultValue = "0") val isWarmup: Boolean = false,
    val actionPosition: Int? = null,
    val completedAtMillis: Long? = null,
    val inclinePercent: Double? = null,
    val paceSecondsPerKm: Int? = null,
    val speedKmh: Double? = null,
)

data class WorkoutWithSets(
    @Embedded val workout: WorkoutRow,
    @Relation(parentColumn = "id", entityColumn = "workoutId") val sets: List<WorkoutSetRow>,
)

@Entity(tableName = "workout_plans")
data class WorkoutPlanRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val name: String,
    @ColumnInfo(defaultValue = "0") val archived: Boolean = false,
    @ColumnInfo(defaultValue = "'STRENGTH'") val kind: String = WorkoutKind.STRENGTH.name,
)

@Entity(
    tableName = "workout_plan_exercises",
    primaryKeys = ["planId", "position"],
    foreignKeys = [ForeignKey(
        entity = WorkoutPlanRow::class,
        parentColumns = ["id"],
        childColumns = ["planId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class PlannedExerciseRow(
    val planId: Long,
    val position: Int,
    val name: String,
    val exerciseId: String?,
    val targetSets: Int,
    val targetRepetitions: Int,
    val targetWeightKg: Double?,
)

data class WorkoutPlanWithExercises(
    @Embedded val plan: WorkoutPlanRow,
    @Relation(parentColumn = "id", entityColumn = "planId")
    val exercises: List<PlannedExerciseRow>,
)

@Entity(tableName = "workout_drafts")
data class WorkoutDraftRow(
    @PrimaryKey val id: Int = 0,
    val payload: String,
)

@Dao
interface WorkoutDao {
    @Transaction
    @Query("SELECT * FROM workouts ORDER BY epochDay DESC, id DESC")
    fun observeAll(): Flow<List<WorkoutWithSets>>

    @Query("SELECT * FROM workouts WHERE epochDay = :epochDay ORDER BY id")
    suspend fun entriesOn(epochDay: Long): List<WorkoutRow>

    @Transaction
    @Query("SELECT * FROM workouts WHERE epochDay = :epochDay AND planId = :planId")
    suspend fun plannedWorkoutOn(epochDay: Long, planId: Long): WorkoutWithSets?

    @Transaction
    @Query("SELECT * FROM workouts WHERE id = :id")
    suspend fun workoutById(id: Long): WorkoutWithSets?

    @Query("SELECT EXISTS(SELECT 1 FROM workouts WHERE id = :id)")
    suspend fun exists(id: Long): Boolean

    @Insert
    suspend fun insert(workout: WorkoutRow): Long

    @Update
    suspend fun update(workout: WorkoutRow): Int

    @Insert
    suspend fun insertSets(sets: List<WorkoutSetRow>)

    @Query("DELETE FROM workout_sets WHERE workoutId = :workoutId")
    suspend fun deleteSets(workoutId: Long)

    @Query("DELETE FROM workouts WHERE id = :id")
    suspend fun delete(id: Long)

    @Transaction
    @Query("SELECT * FROM workout_plans ORDER BY id")
    fun observePlans(): Flow<List<WorkoutPlanWithExercises>>

    @Transaction
    @Query("SELECT * FROM workout_plans WHERE id = :id")
    suspend fun planById(id: Long): WorkoutPlanWithExercises?

    @Insert
    suspend fun insertPlan(plan: WorkoutPlanRow): Long

    @Update
    suspend fun updatePlan(plan: WorkoutPlanRow): Int

    @Insert
    suspend fun insertPlannedExercises(exercises: List<PlannedExerciseRow>)

    @Query("DELETE FROM workout_plan_exercises WHERE planId = :id")
    suspend fun deletePlannedExercises(id: Long)

    @Query("DELETE FROM workout_plans WHERE id = :id")
    suspend fun deletePlan(id: Long)

    @Query("SELECT * FROM workout_drafts WHERE id = 0")
    fun observeDraft(): Flow<WorkoutDraftRow?>

    @Query("SELECT * FROM workout_drafts WHERE id = 0")
    suspend fun readDraft(): WorkoutDraftRow?

    @Upsert
    suspend fun putDraft(draft: WorkoutDraftRow)

    @Query("DELETE FROM workout_drafts WHERE id = 0")
    suspend fun deleteDraft()
}
