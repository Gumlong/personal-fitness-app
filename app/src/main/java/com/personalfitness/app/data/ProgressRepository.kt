package com.personalfitness.app.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.withTransaction
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

data class WeightRecord(val date: LocalDate, val weightKg: Double)

data class FitnessPhoto(val id: Long, val date: LocalDate, val fileName: String)

data class ProgressSnapshot(
    val weights: List<WeightRecord> = emptyList(),
    val targetWeightKg: Double? = null,
    val photos: List<FitnessPhoto> = emptyList(),
)

internal class ProgressRepository(
    context: Context,
    private val database: WorkoutDatabase,
) {
    private val context = context.applicationContext
    private val dao = database.progressDao()
    private val galleryDirectory = File(this.context.filesDir, "fitness-photos")

    val state: Flow<ProgressSnapshot> = combine(dao.observeWeights(), dao.observeGoal(), dao.observePhotos()) { weights, goal, photos ->
        ProgressSnapshot(
            weights = weights.map { WeightRecord(LocalDate.ofEpochDay(it.epochDay), it.weightKg) },
            targetWeightKg = goal?.weightKg,
            photos = photos.map { FitnessPhoto(it.id, LocalDate.ofEpochDay(it.epochDay), it.fileName) },
        )
    }

    suspend fun saveWeight(
        record: WeightRecord,
        previousDate: LocalDate? = null,
        replace: Boolean = false,
    ): Boolean {
        require(record.weightKg.isFinite() && record.weightKg > 0)
        val epochDay = record.date.toEpochDay()
        val previousDay = previousDate?.toEpochDay()
        return database.withTransaction {
            if (previousDay != null) {
                check(dao.hasWeight(previousDay)) { "原体重记录已删除" }
            }
            if (!replace && previousDay != epochDay && dao.hasWeight(epochDay)) {
                return@withTransaction false
            }
            dao.putWeight(WeightRecordRow(epochDay, record.weightKg))
            if (previousDay != null && previousDay != epochDay) dao.deleteWeight(previousDay)
            true
        }
    }

    suspend fun deleteWeight(date: LocalDate) = dao.deleteWeight(date.toEpochDay())

    suspend fun saveGoal(weightKg: Double?) {
        if (weightKg == null) {
            dao.deleteGoal()
        } else {
            require(weightKg.isFinite() && weightKg > 0)
            dao.putGoal(WeightGoalRow(weightKg = weightKg))
        }
    }

    suspend fun importPhotos(date: LocalDate, uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext 0
        if (!galleryDirectory.isDirectory && !galleryDirectory.mkdirs() && !galleryDirectory.isDirectory) {
            throw IOException("无法创建健身相册")
        }
        val files = mutableListOf<File>()
        try {
            for (uri in uris.distinct()) {
                ensureActive()
                require(uri.scheme == ContentResolver.SCHEME_CONTENT)
                val destination = File.createTempFile("photo-", ".image", galleryDirectory)
                files += destination
                val source = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("无法打开照片")
                source.use { input -> destination.outputStream().use { output -> input.copyTo(output) } }
                val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(destination.path, dimensions)
                if (dimensions.outWidth <= 0 || dimensions.outHeight <= 0) throw IOException("无法读取照片")
            }
            ensureActive()
        } catch (failure: Throwable) {
            files.forEach(File::delete)
            throw failure
        }
        // Complete the index write and handle its outcome before caller cancellation can resume.
        withContext(NonCancellable) {
            try {
                dao.insertPhotos(files.map { FitnessPhotoRow(epochDay = date.toEpochDay(), fileName = it.name) })
            } catch (failure: Throwable) {
                files.forEach(File::delete)
                throw failure
            }
        }
        files.size
    }

    suspend fun movePhoto(id: Long, date: LocalDate) {
        dao.movePhoto(id, date.toEpochDay())
    }

    suspend fun deletePhoto(id: Long) = withContext(Dispatchers.IO + NonCancellable) {
        val file = database.withTransaction {
            val row = dao.findPhoto(id) ?: return@withTransaction null
            val existing = storedPhoto(row.fileName)
            dao.deletePhoto(id)
            existing
        }
        file?.delete()
        Unit
    }

    fun photoFile(photo: FitnessPhoto): File = storedPhoto(photo.fileName)

    private fun storedPhoto(name: String): File {
        require(name.startsWith("photo-") && name.endsWith(".image") && File(name).name == name)
        return File(galleryDirectory, name)
    }
}

@Entity(tableName = "weight_records")
data class WeightRecordRow(@PrimaryKey val epochDay: Long, val weightKg: Double)

@Entity(tableName = "weight_goal")
data class WeightGoalRow(@PrimaryKey val id: Int = 0, val weightKg: Double)

@Entity(tableName = "fitness_photos", indices = [Index(value = ["epochDay"])])
data class FitnessPhotoRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val fileName: String,
)

@Dao
interface ProgressDao {
    @Query("SELECT * FROM weight_records ORDER BY epochDay DESC")
    fun observeWeights(): Flow<List<WeightRecordRow>>

    @Query("SELECT EXISTS(SELECT 1 FROM weight_records WHERE epochDay = :epochDay)")
    suspend fun hasWeight(epochDay: Long): Boolean

    @Upsert
    suspend fun putWeight(weight: WeightRecordRow)

    @Query("DELETE FROM weight_records WHERE epochDay = :epochDay")
    suspend fun deleteWeight(epochDay: Long)

    @Query("SELECT * FROM weight_goal WHERE id = 0")
    fun observeGoal(): Flow<WeightGoalRow?>

    @Upsert
    suspend fun putGoal(goal: WeightGoalRow)

    @Query("DELETE FROM weight_goal WHERE id = 0")
    suspend fun deleteGoal()

    @Query("SELECT * FROM fitness_photos ORDER BY epochDay DESC, id DESC")
    fun observePhotos(): Flow<List<FitnessPhotoRow>>

    @Insert
    suspend fun insertPhotos(photos: List<FitnessPhotoRow>)

    @Query("SELECT * FROM fitness_photos WHERE id = :id")
    suspend fun findPhoto(id: Long): FitnessPhotoRow?

    @Query("UPDATE fitness_photos SET epochDay = :epochDay WHERE id = :id")
    suspend fun movePhoto(id: Long, epochDay: Long)

    @Query("DELETE FROM fitness_photos WHERE id = :id")
    suspend fun deletePhoto(id: Long)
}
