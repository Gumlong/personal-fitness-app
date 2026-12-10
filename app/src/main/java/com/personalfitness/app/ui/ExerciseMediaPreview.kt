package com.personalfitness.app.ui

import android.annotation.TargetApi
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Movie
import android.graphics.drawable.Animatable
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.personalfitness.app.data.ExerciseMedia
import com.personalfitness.app.data.ExerciseMediaLibrary
import java.io.File
import java.io.InputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

internal val LocalExerciseMediaLibrary = staticCompositionLocalOf<ExerciseMediaLibrary?> { null }

private const val THUMBNAIL_EDGE = 144
private const val PREVIEW_EDGE = 640
private const val MAX_LEGACY_PIXELS = 4_194_304L
private const val ASSET_PREFIX = "/android_asset/"

@Composable
internal fun ExerciseMediaThumbnail(media: ExerciseMedia, modifier: Modifier = Modifier) {
    val bitmap by rememberExerciseStill(media, THUMBNAIL_EDGE)

    Surface(
        modifier = modifier.size(52.dp),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        bitmap?.let {
            Image(
                bitmap = remember(it) { it.asImageBitmap() },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

@Composable
internal fun ExerciseMediaPreview(media: ExerciseMedia, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val bitmap by rememberExerciseStill(media, PREVIEW_EDGE)
    val animation by produceState<AnimationLoad>(AnimationLoad.Loading, context, media.animation) {
        val uri = media.animation
        value = if (uri == null) {
            AnimationLoad.Absent
        } else {
            AnimationLoad.Loading
            val decoded = decodeExerciseMedia { decodeExerciseAnimation(context, uri) }
            if (decoded == null) AnimationLoad.Unavailable else AnimationLoad.Ready(decoded)
        }
    }
    var started by remember(media.animation) { mutableStateOf(false) }
    var playing by remember(media.animation) { mutableStateOf(false) }
    val decodedAnimation = (animation as? AnimationLoad.Ready)?.animation

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (media.preview != null || media.animation != null) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(210.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (decodedAnimation != null && (started || bitmap == null)) {
                        ExerciseAnimationContent(
                            animation = decodedAnimation,
                            playing = playing && lifecycleState.isAtLeast(Lifecycle.State.RESUMED),
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        val still = bitmap
                        if (still != null) {
                            Image(
                                bitmap = remember(still) { still.asImageBitmap() },
                                contentDescription = "动作示范图",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        } else {
                            Text(
                                if (animation == AnimationLoad.Loading && media.animation != null) {
                                    "正在读取动作图片…"
                                } else {
                                    "暂无可显示的动作图片"
                                },
                                modifier = Modifier.padding(12.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
        if (media.animation != null) {
            when (animation) {
                AnimationLoad.Loading -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text("正在读取动图…", style = MaterialTheme.typography.bodySmall)
                }

                is AnimationLoad.Ready -> OutlinedButton(
                    onClick = {
                        started = true
                        playing = !playing
                    },
                    modifier = Modifier.testTag("exercise-media-play-pause"),
                ) {
                    Text(if (playing) "暂停动图" else "播放动图")
                }

                AnimationLoad.Unavailable -> Text(
                    "无法播放动图",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )

                AnimationLoad.Absent -> Unit
            }
        }
        ExerciseMediaCredits(media)
    }
}

@Composable
private fun rememberExerciseStill(media: ExerciseMedia, edge: Int): State<Bitmap?> {
    val context = LocalContext.current.applicationContext
    return produceState<Bitmap?>(null, context, media.preview, media.animation, edge) {
        value = null
        val candidates = listOfNotNull(media.preview, media.animation).distinct()
        for (uri in candidates) {
            val loaded = decodeExerciseMedia { decodeExerciseStill(context, uri, edge) }
            if (loaded != null) {
                value = loaded
                break
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExerciseMediaCredits(media: ExerciseMedia) {
    val uriHandler = LocalUriHandler.current
    val sourceUrl = media.sourceUrl?.takeIf(::isWebLink)
    val licenseUrl = media.licenseUrl?.takeIf(::isWebLink)
    var linkUnavailable by remember(sourceUrl, licenseUrl) { mutableStateOf(false) }

    media.credit?.takeIf { it.isNotBlank() }?.let { credit ->
        Text(
            credit,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (sourceUrl != null || licenseUrl != null) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sourceUrl != null) {
                TextButton(onClick = { linkUnavailable = runCatching { uriHandler.openUri(sourceUrl) }.isFailure }) {
                    Text("媒体来源")
                }
            }
            if (licenseUrl != null) {
                TextButton(onClick = { linkUnavailable = runCatching { uriHandler.openUri(licenseUrl) }.isFailure }) {
                    Text("使用许可")
                }
            }
        }
    }
    if (linkUnavailable) {
        Text(
            "无法打开链接",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun isWebLink(value: String): Boolean {
    val uri = Uri.parse(value)
    return (uri.scheme == "https" || uri.scheme == "http") && !uri.host.isNullOrBlank()
}

private sealed interface AnimationLoad {
    data object Absent : AnimationLoad
    data object Loading : AnimationLoad
    data object Unavailable : AnimationLoad
    data class Ready(val animation: ExerciseAnimation) : AnimationLoad
}

@Suppress("DEPRECATION")
private sealed interface ExerciseAnimation {
    data class Platform(val drawable: Drawable) : ExerciseAnimation
    data class Legacy(val movie: Movie) : ExerciseAnimation
}

@Composable
private fun ExerciseAnimationContent(animation: ExerciseAnimation, playing: Boolean, modifier: Modifier) {
    when (animation) {
        is ExerciseAnimation.Platform -> AndroidView(
            factory = { context ->
                ImageView(context).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = "动作示范动图"
                }
            },
            modifier = modifier,
            onRelease = { view ->
                (view.drawable as? Animatable)?.stop()
                view.setImageDrawable(null)
            },
            update = { view ->
                val drawable = animation.drawable
                if (view.drawable !== drawable) {
                    (view.drawable as? Animatable)?.stop()
                    view.setImageDrawable(drawable)
                }
                val animatable = drawable as Animatable
                if (playing && !animatable.isRunning) animatable.start()
                if (!playing && animatable.isRunning) animatable.stop()
            },
        )

        is ExerciseAnimation.Legacy -> AndroidView(
            factory = { LegacyExerciseAnimationView(it) },
            modifier = modifier,
            onRelease = { it.release() },
            update = { it.display(animation.movie, playing) },
        )
    }
}

private suspend fun <T> decodeExerciseMedia(block: () -> T?): T? = try {
    runInterruptible(Dispatchers.IO, block)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

private fun decodeExerciseStill(context: Context, uri: Uri, edge: Int): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return exerciseImageSource(context, uri)?.let { source ->
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.setExerciseTargetSize(info.size.width, info.size.height, edge)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
    }

    val bounds = readExerciseImageBounds(context, uri) ?: return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > edge) {
        sample *= 2
    }
    return openExerciseMedia(context, uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}

@Suppress("DEPRECATION")
private fun decodeExerciseAnimation(context: Context, uri: Uri): ExerciseAnimation? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return decodePlatformAnimation(context, uri)

    val bounds = readExerciseImageBounds(context, uri) ?: return null
    if (bounds.outMimeType != "image/gif" || bounds.outWidth.toLong() * bounds.outHeight > MAX_LEGACY_PIXELS) {
        return null
    }
    val movie = openExerciseMedia(context, uri)?.use { Movie.decodeStream(it) } ?: return null
    if (movie.width() <= 0 || movie.height() <= 0 || movie.duration() <= 0) return null
    return ExerciseAnimation.Legacy(movie)
}

@TargetApi(Build.VERSION_CODES.P)
private fun decodePlatformAnimation(context: Context, uri: Uri): ExerciseAnimation? {
    val source = exerciseImageSource(context, uri) ?: return null
    val drawable = ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
        decoder.setExerciseTargetSize(info.size.width, info.size.height, PREVIEW_EDGE)
    } as? AnimatedImageDrawable ?: return null
    if (drawable.intrinsicWidth <= 0 || drawable.intrinsicHeight <= 0) return null
    drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
    return ExerciseAnimation.Platform(drawable)
}

private fun readExerciseImageBounds(context: Context, uri: Uri): BitmapFactory.Options? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val input = openExerciseMedia(context, uri) ?: return null
    input.use { BitmapFactory.decodeStream(it, null, options) }
    return options.takeIf { it.outWidth > 0 && it.outHeight > 0 }
}

private fun openExerciseMedia(context: Context, uri: Uri): InputStream? {
    val path = localExerciseMediaPath(uri) ?: return null
    return if (path.startsWith(ASSET_PREFIX)) {
        context.assets.open(path.removePrefix(ASSET_PREFIX))
    } else {
        File(path).inputStream()
    }
}

@TargetApi(Build.VERSION_CODES.P)
private fun exerciseImageSource(context: Context, uri: Uri): ImageDecoder.Source? {
    val path = localExerciseMediaPath(uri) ?: return null
    return if (path.startsWith(ASSET_PREFIX)) {
        ImageDecoder.createSource(context.assets, path.removePrefix(ASSET_PREFIX))
    } else {
        ImageDecoder.createSource(File(path))
    }
}

private fun localExerciseMediaPath(uri: Uri): String? {
    if (uri.scheme != "file" || !uri.authority.isNullOrEmpty()) return null
    return uri.path?.takeIf { it.startsWith("/") }
}

@TargetApi(Build.VERSION_CODES.P)
private fun ImageDecoder.setExerciseTargetSize(width: Int, height: Int, edge: Int) {
    val scale = edge.toFloat() / maxOf(width, height)
    if (scale < 1f) {
        setTargetSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
    }
}

@Suppress("DEPRECATION")
private class LegacyExerciseAnimationView(context: Context) : View(context) {
    private var movie: Movie? = null
    private var elapsed = 0L
    private var startedAt: Long? = null

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        contentDescription = "动作示范动图"
    }

    fun display(next: Movie, playing: Boolean) {
        if (movie !== next) {
            release()
            movie = next
        }
        if (playing && startedAt == null) startedAt = SystemClock.uptimeMillis()
        if (!playing) pausePlayback()
        invalidate()
    }

    fun release() {
        movie = null
        startedAt = null
        elapsed = 0L
    }

    override fun onDetachedFromWindow() {
        pausePlayback()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val gif = movie ?: return
        val duration = gif.duration()
        if (duration <= 0) return

        val now = SystemClock.uptimeMillis()
        val playTime = elapsed + (startedAt?.let { now - it } ?: 0L)
        gif.setTime((playTime % duration).toInt())
        val scale = minOf(width.toFloat() / gif.width(), height.toFloat() / gif.height())
        canvas.save()
        canvas.translate((width - gif.width() * scale) / 2f, (height - gif.height() * scale) / 2f)
        canvas.scale(scale, scale)
        gif.draw(canvas, 0f, 0f)
        canvas.restore()
        if (startedAt != null) postInvalidateOnAnimation()
    }

    private fun pausePlayback() {
        val start = startedAt ?: return
        elapsed += SystemClock.uptimeMillis() - start
        startedAt = null
    }
}
