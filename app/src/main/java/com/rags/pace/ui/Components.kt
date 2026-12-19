package com.rags.pace.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rags.pace.core.Bucket
import com.rags.pace.core.DayTotal
import com.rags.pace.core.rupees

val Good = Color(0xFF2E9D57)
val Warn = Color(0xFFE39A12)

@Composable
fun bucketColor(bucket: Bucket): Color = when (bucket) {
    Bucket.DAILY -> MaterialTheme.colorScheme.primary
    Bucket.OUTING -> MaterialTheme.colorScheme.tertiary
    Bucket.FIXED -> MaterialTheme.colorScheme.secondary
    Bucket.BUFFER -> MaterialTheme.colorScheme.outline
}

/** Green while comfortable, amber when close to the limit, red once over it. */
@Composable
fun stateColor(used: Long, limit: Long): Color = when {
    used > limit -> MaterialTheme.colorScheme.error
    limit > 0 && used * 10 >= limit * 8 -> Warn
    else -> Good
}

/** A 270 degree gauge of today's spending against today's share. */
@Composable
fun TodayRing(spent: Long, allowance: Long, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val target = if (allowance <= 0) (if (spent > 0) 1f else 0f) else (spent.toFloat() / allowance).coerceIn(0f, 1f)
    val fraction by animateFloatAsState(targetValue = target, label = "ring")
    val track = MaterialTheme.colorScheme.surfaceVariant
    val color = stateColor(spent, allowance)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 14.dp.toPx()
            val topLeft = Offset(stroke / 2, stroke / 2)
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 135f, 270f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            if (fraction > 0.005f) {
                drawArc(color, 135f, 270f * fraction, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        content()
    }
}

/** A bar of what is used, with a tick where an even pace would be today. */
@Composable
fun PaceBar(usedFraction: Float, expectedFraction: Float, color: Color, modifier: Modifier = Modifier) {
    val used by animateFloatAsState(targetValue = usedFraction.coerceIn(0f, 1f), label = "pace")
    val track = MaterialTheme.colorScheme.surfaceVariant
    val tick = MaterialTheme.colorScheme.onSurface
    Canvas(modifier.fillMaxWidth().height(22.dp)) {
        val barHeight = 12.dp.toPx()
        val top = (size.height - barHeight) / 2
        val radius = CornerRadius(barHeight / 2)
        drawRoundRect(track, Offset(0f, top), Size(size.width, barHeight), radius)
        if (used > 0f) drawRoundRect(color, Offset(0f, top), Size(size.width * used, barHeight), radius)
        val x = size.width * expectedFraction.coerceIn(0f, 1f)
        drawLine(tick, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    }
}

/** Slim progress bar used inside bucket cards and the outing banner. */
@Composable
fun MiniBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val value by animateFloatAsState(targetValue = fraction.coerceIn(0f, 1f), label = "mini")
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.fillMaxWidth().height(6.dp)) {
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = radius)
        if (value > 0f) drawRoundRect(color, size = Size(size.width * value, size.height), cornerRadius = radius)
    }
}

/** One bar per day, with a line at the normal daily share. Days over the line turn red. */
@Composable
fun DayBars(days: List<DayTotal>, linePaise: Long, modifier: Modifier = Modifier) {
    val under = MaterialTheme.colorScheme.primary
    val over = MaterialTheme.colorScheme.error
    val line = MaterialTheme.colorScheme.onSurfaceVariant
    val max = maxOf(days.maxOfOrNull { it.paise } ?: 0L, linePaise, 1L).toFloat()
    Canvas(modifier.fillMaxWidth().height(120.dp)) {
        val gap = 4.dp.toPx()
        val width = (size.width - gap * (days.size - 1)) / days.size.coerceAtLeast(1)
        days.forEachIndexed { index, day ->
            val h = size.height * (day.paise / max)
            if (h > 0f) {
                drawRoundRect(
                    color = if (day.paise > linePaise) over else under,
                    topLeft = Offset(index * (width + gap), size.height - h),
                    size = Size(width, h),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
            }
        }
        val y = size.height * (1 - linePaise / max)
        drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
    }
}

@Composable
fun BucketDot(bucket: Bucket) {
    Box(Modifier.size(10.dp).background(bucketColor(bucket), CircleShape))
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 8.dp),
    )
}

@Composable
fun PaceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(20.dp), content = content)
    }
}

/** Small card: a bucket's name, what is left, and how much of it is used. */
@Composable
fun BucketCard(bucket: Bucket, leftPaise: Long, allocPaise: Long, modifier: Modifier = Modifier) {
    val used = allocPaise - leftPaise
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BucketDot(bucket)
                Text(bucket.label, style = MaterialTheme.typography.labelLarge)
            }
            Text(
                rupees(leftPaise),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (leftPaise < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            MiniBar(
                fraction = if (allocPaise > 0) used.toFloat() / allocPaise else 1f,
                color = if (leftPaise < 0) MaterialTheme.colorScheme.error else bucketColor(bucket),
            )
            Text(
                "of ${rupees(allocPaise)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
