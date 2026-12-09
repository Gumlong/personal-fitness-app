package com.personalfitness.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personalfitness.app.data.TrainingDurationBreakdown
import com.personalfitness.app.data.TrainingDurationShare
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun TrainingDurationChart(breakdown: TrainingDurationBreakdown) {
    val shares = breakdown.shares
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val totalSeconds = shares.fold(0L) { total, share ->
        total + share.seconds.coerceAtMost(Long.MAX_VALUE - total)
    }
    Card(
        modifier = Modifier.fillMaxWidth().testTag("training-duration-chart"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("训练时长分布", style = MaterialTheme.typography.titleMedium)
            if (shares.isEmpty()) {
                Text(
                    if (breakdown.untimedCount > 0) {
                        "此区间有 ${breakdown.untimedCount} 次训练未填写时长。"
                    } else {
                        "此区间还没有可汇总的时长。"
                    },
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text(
                    "合计 ${durationLabel(totalSeconds)}",
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                DurationPie(shares, dark, Modifier.align(Alignment.CenterHorizontally))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    shares.forEach { share ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(10.dp).background(durationColor(share.key, dark), CircleShape))
                            Text(share.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                durationLabel(share.seconds),
                                modifier = Modifier.weight(0.62f),
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
                if (breakdown.untimedCount > 0) {
                    Text(
                        "另有 ${breakdown.untimedCount} 次训练未填写时长",
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun DurationPie(shares: List<TrainingDurationShare>, dark: Boolean, modifier: Modifier = Modifier) {
    val total = shares.sumOf { it.seconds.toDouble() }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelLarge
    val timeStyle = MaterialTheme.typography.labelMedium
    Canvas(modifier.widthIn(max = 270.dp).fillMaxWidth().aspectRatio(1f)) {
        var elapsedSeconds = 0.0
        shares.forEach { slice ->
            val start = (elapsedSeconds / total * 360).toFloat() - 90f
            elapsedSeconds += slice.seconds
            val sweep = (elapsedSeconds / total * 360).toFloat() - 90f - start
            val color = durationColor(slice.key, dark)
            drawArc(color = color, startAngle = start, sweepAngle = sweep, useCenter = true)
            if (sweep >= 35f) {
                drawDurationLabel(slice, start, sweep, color, measurer, labelStyle, timeStyle)
            }
        }
    }
}

private fun DrawScope.drawDurationLabel(
    slice: TrainingDurationShare,
    start: Float,
    sweep: Float,
    color: Color,
    measurer: TextMeasurer,
    labelStyle: TextStyle,
    timeStyle: TextStyle,
) {
    val name = measurer.measure(slice.label, style = labelStyle, maxLines = 1, softWrap = false)
    val time = measurer.measure(durationLabel(slice.seconds), style = timeStyle, maxLines = 1, softWrap = false)
    val width = maxOf(name.size.width, time.size.width).toFloat()
    val height = (name.size.height + time.size.height).toFloat()
    val radius = size.minDimension / 2f
    val middle = (start + sweep / 2f) * PI / 180
    val direction = Offset(cos(middle).toFloat(), sin(middle).toFloat())
    val anchor = center + direction * if (sweep >= 360f) 0f else radius * 0.60f
    val margin = 4.dp.toPx()
    val bounds = Rect(
        left = anchor.x - width / 2f - margin,
        top = anchor.y - height / 2f - margin,
        right = anchor.x + width / 2f + margin,
        bottom = anchor.y + height / 2f + margin,
    )
    if (!labelFits(bounds, center, radius, middle, sweep, direction)) return

    val ink = if (color.luminance() > 0.179f) Color.Black else Color.White
    val top = anchor.y - height / 2f
    drawText(name, color = ink, topLeft = Offset(anchor.x - name.size.width / 2f, top))
    drawText(time, color = ink, topLeft = Offset(anchor.x - time.size.width / 2f, top + name.size.height))
}

private fun labelFits(
    bounds: Rect,
    center: Offset,
    radius: Float,
    middle: Double,
    sweep: Float,
    direction: Offset,
): Boolean {
    val halfSweep = sweep * PI / 360
    return listOf(bounds.topLeft, bounds.topRight, bounds.bottomLeft, bounds.bottomRight).all { corner ->
        val delta = corner - center
        if (delta.getDistance() > radius) return@all false
        if (sweep >= 360f) return@all true
        // For wide slices, keep the label in the forward half-plane to avoid crossing the excluded sector.
        if (sweep > 180f && delta.x * direction.x + delta.y * direction.y <= 0f) return@all false
        val angle = atan2(delta.y.toDouble(), delta.x.toDouble()) - middle
        abs(atan2(sin(angle), cos(angle))) <= halfSweep
    }
}

private fun durationColor(key: String, dark: Boolean): Color {
    val hash = key.hashCode().toUInt().toLong()
    val hue = ((hash * 137 + 218) % 360).toFloat()
    val alternate = (hash / 360) % 2 == 0L
    val lightness = if (dark) {
        if (alternate) 0.73f else 0.67f
    } else {
        if (alternate) 0.41f else 0.34f
    }
    return Color.hsl(hue, 0.56f, lightness)
}

private fun durationLabel(seconds: Long): String {
    val minutes = seconds / 60
    val remaining = seconds % 60
    return when {
        minutes == 0L -> "$seconds 秒"
        remaining == 0L -> "$minutes 分钟"
        else -> "$minutes 分 $remaining 秒"
    }
}
