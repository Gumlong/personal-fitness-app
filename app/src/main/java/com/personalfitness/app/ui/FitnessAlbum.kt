package com.personalfitness.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.personalfitness.app.data.FitnessPhoto
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FitnessAlbum(actions: BodyProgressActions, onDismiss: () -> Unit) {
    var importEpochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var pickingImportDate by rememberSaveable { mutableStateOf(false) }
    var openPhotoId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingPhotoDate by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val photo = actions.snapshot.photos.firstOrNull { it.id == openPhotoId }
    val importDate = LocalDate.ofEpochDay(importEpochDay)
    val groups = remember(actions.snapshot.photos) {
        actions.snapshot.photos.sortedWith(compareByDescending(FitnessPhoto::date).thenByDescending(FitnessPhoto::id))
            .groupBy(FitnessPhoto::date)
    }

    fun storePhotoChange(message: String, change: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                change()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                error = message
            } finally {
                busy = false
            }
        }
    }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        if (uris.isNotEmpty()) {
            storePhotoChange("照片未导入。请重新选择。") { actions.importPhotos(importDate, uris) }
        }
    }

    BodyProgressDialog("健身相册", onDismiss = { if (!busy) onDismiss() }) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextButton(enabled = !busy, onClick = { pickingImportDate = true }) {
                Text("拍摄日期 · ${bodyDate(importDate)}")
            }
            Button(
                enabled = !busy,
                onClick = { pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("import-fitness-photos"),
                shape = MaterialTheme.shapes.medium,
            ) { Text(if (busy) "处理中…" else "导入照片") }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (groups.isEmpty()) item {
                Text("选择拍摄日期后，可以一次导入多张照片。", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            groups.forEach { (date, photos) ->
                item(key = "date-${date.toEpochDay()}") {
                    Text(
                        "${bodyDate(date)} · ${photos.size} 张",
                        modifier = Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                photos.chunked(3).forEach { row ->
                    item(key = "photos-${row.first().id}") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { item ->
                                PhotoTile(
                                    photo = item,
                                    file = actions.photoFile(item),
                                    maximumPixels = 400,
                                    modifier = Modifier.weight(1f).aspectRatio(1f)
                                        .clip(MaterialTheme.shapes.medium)
                                        .clickable(onClickLabel = "查看照片", enabled = !busy) {
                                            error = null
                                            openPhotoId = item.id
                                        },
                                    contentScale = ContentScale.Crop,
                                )
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }

    if (pickingImportDate) {
        BodyDatePicker(
            date = importDate,
            onSelect = {
                importEpochDay = it.toEpochDay()
                pickingImportDate = false
            },
            onDismiss = { pickingImportDate = false },
        )
    }
    if (photo != null) {
        BodyProgressDialog(bodyDate(photo.date), onDismiss = { if (!busy) openPhotoId = null }) {
            PhotoTile(
                photo = photo,
                file = actions.photoFile(photo),
                maximumPixels = 1600,
                modifier = Modifier.weight(1f).fillMaxWidth().clip(MaterialTheme.shapes.medium),
                contentScale = ContentScale.Fit,
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(enabled = !busy, onClick = { editingPhotoDate = true }) { Text("修改日期") }
                TextButton(enabled = !busy, onClick = { confirmDelete = true }) {
                    Text("删除照片", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (editingPhotoDate) {
            BodyDatePicker(
                date = photo.date,
                onSelect = {
                    editingPhotoDate = false
                    storePhotoChange("日期未更新，请重试。") { actions.movePhoto(photo.id, it) }
                },
                onDismiss = { editingPhotoDate = false },
            )
        }
        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { if (!busy) confirmDelete = false },
                title = { Text("删除这张照片？") },
                text = { Text("将移除健身相册中的副本。") },
                dismissButton = {
                    TextButton(enabled = !busy, onClick = { confirmDelete = false }) { Text("取消") }
                },
                confirmButton = {
                    TextButton(enabled = !busy, onClick = {
                        confirmDelete = false
                        storePhotoChange("照片未删除，请重试。") {
                            actions.deletePhoto(photo.id)
                            openPhotoId = null
                        }
                    }) { Text("删除", color = MaterialTheme.colorScheme.error) }
                },
            )
        }
    }
}

@Composable
internal fun PhotoTile(
    photo: FitnessPhoto,
    file: File,
    maximumPixels: Int,
    modifier: Modifier,
    contentScale: ContentScale,
) {
    val preview by produceState<Result<Bitmap?>?>(null, file.path, maximumPixels) {
        value = null
        value = withContext(Dispatchers.IO) {
            try {
                Result.success(decodePhoto(file, maximumPixels))
            } catch (failure: IOException) {
                Result.failure(failure)
            } catch (failure: IllegalArgumentException) {
                Result.failure(failure)
            }
        }
    }
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        val image = preview?.getOrNull()
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = "拍摄于 ${bodyDate(photo.date)} 的健身照片",
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(Modifier.fillMaxSize().padding(4.dp), contentAlignment = Alignment.Center) {
                Text(if (preview == null) "读取中" else "照片不可用", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

internal fun decodePhoto(file: File, maximumPixels: Int): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            val shrink = (maximumPixels.toFloat() / maxOf(width, height)).coerceAtMost(1f)
            decoder.setTargetSize((width * shrink).roundToInt().coerceAtLeast(1), (height * shrink).roundToInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    var sample = 1
    while (maxOf(options.outWidth, options.outHeight) / sample > maximumPixels) sample *= 2
    val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val orientation = try {
        ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (_: IOException) {
        ExifInterface.ORIENTATION_NORMAL
    }
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.setRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.setRotate(-90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
    }
    if (matrix.isIdentity) return bitmap
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}
