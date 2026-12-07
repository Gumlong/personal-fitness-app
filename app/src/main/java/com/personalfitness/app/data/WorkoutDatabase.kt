package com.personalfitness.app.data

import android.content.Context
import androidx.room.Dao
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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

internal val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE workouts ADD COLUMN durationSeconds INTEGER")
        db.execSQL("UPDATE workouts SET durationSeconds = durationMinutes * 60 WHERE durationMinutes > 0")
    }
}

@Database(entities = [WorkoutRow::class, WorkoutSetRow::class], version = 2)
abstract class WorkoutDatabase : RoomDatabase() {
    abstract fun workoutDao(): WorkoutDao

    companion object {
        fun open(context: Context): WorkoutDatabase = Room.databaseBuilder(
            context.applicationContext,
            WorkoutDatabase::class.java,
            "fitness-workouts.db",
        ).addMigrations(MIGRATION_1_2).build()
    }
}

@Entity(tableName = "workouts", indices = [Index(value = ["epochDay"])])
data class WorkoutRow(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val epochDay: Long,
    val kind: String,
    val title: String,
    // Retain the v1 column so the upgrade does not rebuild the table and its related sets.
    val durationMinutes: Int? = null,
    val notes: String,
    val durationSeconds: Long?,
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
)

data class WorkoutWithSets(
    @Embedded val workout: WorkoutRow,
    @Relation(parentColumn = "id", entityColumn = "workoutId") val sets: List<WorkoutSetRow>,
)

@Dao
interface WorkoutDao {
    @Transaction
    @Query("SELECT * FROM workouts ORDER BY epochDay DESC, id DESC")
    fun observeAll(): Flow<List<WorkoutWithSets>>

    @Query("SELECT * FROM workouts WHERE epochDay = :epochDay ORDER BY id")
    suspend fun entriesOn(epochDay: Long): List<WorkoutRow>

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
}
