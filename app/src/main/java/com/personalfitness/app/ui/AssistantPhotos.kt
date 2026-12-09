package com.personalfitness.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.personalfitness.app.assistant.AssistantImage
import com.personalfitness.app.assistant.PreparedAssistantPhoto
import com.personalfitness.app.data.FitnessPhoto
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val ASSISTANT_PHOTO_EDGE = 1600
private const val LEGACY_SOURCE_LIMIT = 32L * 1024 * 1024

internal suspend fun prepareAssistantPhoto(file: File, label: String): PreparedAssistantPhoto =
    withContext(Dispatchers.IO) {
        requireNotNull(decodePhoto(file, ASSISTANT_PHOTO_EDGE)) { "无法读取照片" }.prepareUpload(label)
    }

internal suspend fun prepareAssistantPhoto(context: Context, uri: Uri): PreparedAssistantPhoto =
    withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                val scale = (ASSISTANT_PHOTO_EDGE.toFloat() / maxOf(width, height)).coerceAtMost(1f)
                decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }.prepareUpload("系统相册照片")
        } else {
            val temporaryFile = File.createTempFile("assistant-photo-", ".image", context.cacheDir)
            try {
                val input = resolver.openInputStream(uri) ?: throw IOException("无法打开照片")
                input.use { source ->
                    temporaryFile.outputStream().use { destination ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        var read = source.read(buffer)
                        while (read != -1) {
                            ensureActive()
                            total += read
                            if (total > LEGACY_SOURCE_LIMIT) throw IOException("照片过大")
                            destination.write(buffer, 0, read)
                            read = source.read(buffer)
                        }
                    }
                }
                prepareAssistantPhoto(temporaryFile, "系统相册照片")
            } finally {
                temporaryFile.delete()
            }
        }
    }

private fun Bitmap.prepareUpload(label: String): PreparedAssistantPhoto {
    val bytes = try {
        ByteArrayOutputStream().use { stream ->
            if (!compress(Bitmap.CompressFormat.JPEG, 84, stream)) throw IOException("无法压缩照片")
            stream.toByteArray()
        }
    } finally {
        recycle()
    }
    val scaled = BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = 4 },
    ) ?: throw IOException("无法预览照片")
    return PreparedAssistantPhoto(AssistantImage(bytes, label), scaled)
}

@Composable
internal fun AssistantAlbumPicker(
    actions: BodyProgressActions,
    compare: Boolean,
    onSelect: (List<FitnessPhoto>) -> Unit,
    onDismiss: () -> Unit,
) {
    val maximum = if (compare) 2 else 1
    var selectedIds by rememberSaveable(compare) { mutableStateOf(longArrayOf()) }
    val photoGroups = remember(actions.snapshot.photos) {
        actions.snapshot.photos.sortedByDescending(FitnessPhoto::date).groupBy(FitnessPhoto::date)
    }
    val selection = actions.snapshot.photos.filter { it.id in selectedIds }.sortedBy(FitnessPhoto::date)
    val selectedDates = selection.mapTo(mutableSetOf(), FitnessPhoto::date)
    BodyProgressDialog(if (compare) "选择两张体态照" else "从健身相册选照片", onDismiss = onDismiss) {
        Text(
            if (compare) "从两个不同日期各选一张。相同角度和光线更容易比较。"
            else "选择一张照片，发送前可查看预览。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (photoGroups.isEmpty()) item {
                Text(
                    "健身相册还没有照片。可以在「我的进度」里导入。",
                    modifier = Modifier.padding(top = 12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            for ((date, photos) in photoGroups) {
                item(key = "assistant-album-$date") {
                    Text(date.toString(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                }
                items(photos.chunked(3), key = { it.first().id }) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (photo in row) {
                            val selected = photo.id in selectedIds
                            val enabled = selected || !compare || (selection.size < maximum && photo.date !in selectedDates)
                            val shape = MaterialTheme.shapes.medium
                            Box(Modifier.weight(1f).aspectRatio(1f)) {
                                PhotoTile(
                                    photo = photo,
                                    file = actions.photoFile(photo),
                                    maximumPixels = 320,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(shape)
                                        .clickable(enabled = enabled, role = Role.Checkbox) {
                                            selectedIds = when {
                                                selected -> selectedIds.filterNot { it == photo.id }.toLongArray()
                                                !compare -> longArrayOf(photo.id)
                                                else -> (selection.map(FitnessPhoto::id) + photo.id).toLongArray()
                                            }
                                        }.semantics { this.selected = selected },
                                    contentScale = ContentScale.Crop,
                                )
                                if (selected) {
                                    Box(
                                        Modifier.matchParentSize()
                                            .border(3.dp, MaterialTheme.colorScheme.primary, shape),
                                    )
                                    Text(
                                        "已选",
                                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                                            .background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        Button(
            onClick = { onSelect(selection) },
            enabled = selection.size == maximum && selectedDates.size == maximum,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("添加所选照片（" + selection.size + "/" + maximum + "）") }
    }
}

@Composable
internal fun AssistantPhotoPreviews(photos: List<PreparedAssistantPhoto>) {
    if (photos.isEmpty()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (photo in photos) {
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    bitmap = remember(photo.thumbnail) { photo.thumbnail.asImageBitmap() },
                    contentDescription = photo.image.label,
                    modifier = Modifier.fillMaxWidth().height(160.dp)
                        .clip(MaterialTheme.shapes.medium),
                    contentScale = ContentScale.Fit,
                )
                Text(photo.image.label, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
