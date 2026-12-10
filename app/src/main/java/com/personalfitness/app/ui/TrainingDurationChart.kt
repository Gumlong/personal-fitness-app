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
import androidx.compose.ui.text.TextLayoutResult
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
                val palette = if (colors.surface.luminance() < 0.5f) darkPieColors else lightPieColors
                val sliceColors = List(shares.size) { palette[it % palette.size] }
                DurationPie(shares, sliceColors, Modifier.align(Alignment.CenterHorizontally))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    shares.forEachIndexed { index, share ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val color = sliceColors[index]
                            Box(
                                Modifier.size(21.dp).background(color, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    (index + 1).toString(),
                                    color = durationInk(color),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                )
                            }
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
private fun DurationPie(
    shares: List<TrainingDurationShare>,
    sliceColors: List<Color>,
    modifier: Modifier = Modifier,
) {
    val total = shares.sumOf { it.seconds.toDouble() }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelLarge
    val timeStyle = MaterialTheme.typography.labelMedium
    Canvas(modifier.widthIn(max = 270.dp).fillMaxWidth().aspectRatio(1f)) {
        var elapsedSeconds = 0.0
        shares.forEachIndexed { index, slice ->
            val start = (elapsedSeconds / total * 360).toFloat() - 90f
            elapsedSeconds += slice.seconds
            val sweep = (elapsedSeconds / total * 360).toFloat() - 90f - start
            val color = sliceColors[index]
            drawArc(color = color, startAngle = start, sweepAngle = sweep, useCenter = true)
            if (sweep > 0f) {
                drawDurationLabel(slice, index + 1, start, sweep, color, measurer, labelStyle, timeStyle)
            }
        }
    }
}

private fun DrawScope.drawDurationLabel(
    slice: TrainingDurationShare,
    number: Int,
    start: Float,
    sweep: Float,
    color: Color,
    measurer: TextMeasurer,
    labelStyle: TextStyle,
    timeStyle: TextStyle,
) {
    val radius = size.minDimension / 2f
    val middle = (start + sweep / 2f) * PI / 180
    val direction = Offset(cos(middle).toFloat(), sin(middle).toFloat())
    val anchors = if (sweep >= 359.99f) listOf(center) else {
        listOf(0.58f, 0.67f, 0.49f, 0.75f, 0.42f).map { center + direction * (radius * it) }
    }
    val margin = 3.dp.toPx()
    val ink = durationInk(color)

    fun place(vararg lines: TextLayoutResult): Boolean {
        val width = lines.maxOf { it.size.width }.toFloat()
        val height = lines.sumOf { it.size.height }.toFloat()
        val anchor = anchors.firstOrNull {
            val bounds = Rect(
                left = it.x - width / 2f - margin,
                top = it.y - height / 2f - margin,
                right = it.x + width / 2f + margin,
                bottom = it.y + height / 2f + margin,
            )
            labelFits(bounds, center, radius, middle, sweep, direction)
        } ?: return false
        var top = anchor.y - height / 2f
        for (line in lines) {
            drawText(line, color = ink, topLeft = Offset(anchor.x - line.size.width / 2f, top))
            top += line.size.height
        }
        return true
    }

    if (sweep >= 18f) {
        val title = durationPieTitle(slice.label)
        val name = measurer.measure(title, style = labelStyle, maxLines = 1, softWrap = false)
        val time = measurer.measure(durationLabel(slice.seconds), style = timeStyle, maxLines = 1, softWrap = false)
        if (place(name, time) || place(name)) return

        val compactName = measurer.measure(title, style = timeStyle, maxLines = 1, softWrap = false)
        if (place(compactName)) return
    }
    place(measurer.measure(number.toString(), style = timeStyle, maxLines = 1, softWrap = false))
}

private fun durationInk(color: Color): Color =
    if (color.luminance() > 0.179f) Color.Black else Color.White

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
        if (sweep >= 359.99f) return@all true
        // For wide slices, keep the label in the forward half-plane to avoid crossing the excluded sector.
        if (sweep > 180f && delta.x * direction.x + delta.y * direction.y <= 0f) return@all false
        val angle = atan2(delta.y.toDouble(), delta.x.toDouble()) - middle
        abs(atan2(sin(angle), cos(angle))) <= halfSweep
    }
}

private val lightPieColors = listOf(
    Color(0xFF2E5BCC), Color(0xFF177D74), Color(0xFF7158B1), Color(0xFFAF5630),
    Color(0xFF426883), Color(0xFFA44579), Color(0xFF477437), Color(0xFF977000),
)

private val darkPieColors = listOf(
    Color(0xFF91AEFC), Color(0xFF60CCB4), Color(0xFFBAA2F2), Color(0xFFF4A173),
    Color(0xFF92B8D2), Color(0xFFED96C1), Color(0xFF9BC578), Color(0xFFEBC45E),
)

internal fun durationPieTitle(label: String): String {
    val characterLimit = 3
    if (label.codePointCount(0, label.length) <= characterLimit) return label
    return label.substring(0, label.offsetByCodePoints(0, characterLimit)) + "…"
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
