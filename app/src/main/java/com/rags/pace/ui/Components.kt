package com.rags.pace.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rags.pace.core.Bucket
import com.rags.pace.core.Category
import com.rags.pace.core.DayTotal

@Composable
fun bucketColor(bucket: Bucket): Color = when (bucket) {
    Bucket.DAILY -> LocalLook.current.tint
    Bucket.OUTING -> LocalLook.current.accent
    Bucket.FIXED -> Color(0xFF64D2FF)
    Bucket.BUFFER -> LocalLook.current.secondary
}

fun categoryColor(category: Category): Color = when (category) {
    Category.FOOD -> Color(0xFFFF9500)
    Category.TRAVEL -> Color(0xFF32ADE6)
    Category.GROCERIES -> Color(0xFF34C759)
    Category.SHOPPING -> Color(0xFFFF2D55)
    Category.BILLS -> Color(0xFFAF52DE)
    Category.FUN -> Color(0xFFFFCC00)
    Category.HEALTH -> Color(0xFFFF6482)
    Category.OTHER -> Color(0xFF8E8E93)
}

/** Green while comfortable, amber when close to the limit, red once over it. */
@Composable
fun stateColor(used: Long, limit: Long): Color = when {
    used > limit -> MaterialTheme.colorScheme.error
    limit > 0 && used * 10 >= limit * 8 -> Warn
    else -> Good
}

/** The thin light rim on a glass panel. Solid looks have none. */
@Composable
fun glassEdge(): BorderStroke? =
    if (LocalLook.current.glass) {
        BorderStroke(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0.06f))))
    } else {
        null
    }

/** What sits behind every screen: a flat colour, or for glass looks soft fields of colour to see through. */
@Composable
fun Backdrop(look: Look) {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(look.bg)
        val spots = listOf(0.12f to 0.10f, 0.92f to 0.30f, 0.18f to 0.62f, 0.85f to 0.90f)
        val sizes = listOf(0.80f, 0.70f, 0.75f, 0.65f)
        look.blobs.forEachIndexed { index, colour ->
            val (x, y) = spots[index % spots.size]
            val centre = Offset(size.width * x, size.height * y)
            val radius = size.minDimension * sizes[index % sizes.size]
            drawCircle(
                brush = Brush.radialGradient(listOf(colour.copy(alpha = 0.70f), Color.Transparent), centre, radius),
                radius = radius,
                center = centre,
            )
        }
        if (look.rings) {
            val centre = Offset(size.width * 0.84f, size.height * 0.16f)
            for (ring in 1..7) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.07f),
                    radius = size.minDimension * 0.13f * ring,
                    center = centre,
                    style = Stroke(1.5.dp.toPx()),
                )
            }
        }
    }
}

/** The big bold screen title, as on iOS. */
@Composable
fun LargeTitle(title: String, subtitle: String? = null) {
    Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
        if (subtitle != null) {
            Text(
                subtitle.uppercase(),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = LocalLook.current.secondary,
            )
        }
        Text(title, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = LocalLook.current.label)
    }
}

/** Small grey caption above an inset group. */
@Composable
fun GroupHeader(text: String) {
    Text(
        text.uppercase(),
        fontSize = 13.sp,
        color = LocalLook.current.secondary,
        modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
    )
}

/** An inset rounded group of rows. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (LocalLook.current.glass) 22.dp else 16.dp),
        color = LocalLook.current.card,
        contentColor = LocalLook.current.label,
        border = glassEdge(),
    ) {
        Column(content = content)
    }
}

/** Hairline between rows of a group, inset from the left like iOS. */
@Composable
fun RowDivider(inset: Int = 16) {
    HorizontalDivider(
        modifier = Modifier.padding(start = inset.dp),
        thickness = 0.5.dp,
        color = LocalLook.current.separator,
    )
}

/** A tappable row with a title, an optional value and a chevron. */
@Composable
fun NavRow(title: String, value: String? = null, detail: String? = null, danger: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 17.sp,
                color = if (danger) MaterialTheme.colorScheme.error else LocalLook.current.label,
            )
            if (detail != null) Text(detail, fontSize = 13.sp, color = LocalLook.current.secondary)
        }
        if (value != null) Text(value, fontSize = 17.sp, color = LocalLook.current.secondary)
        Text("  ›", fontSize = 20.sp, color = LocalLook.current.secondary)
    }
}

/** Rounded tinted button. [filled] makes it the main action of its group. */
@Composable
fun PillButton(text: String, modifier: Modifier = Modifier, filled: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current
    Surface(
        modifier = modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (filled) look.tint else lerp(look.card, look.tint, 0.16f),
        contentColor = if (filled) look.onTint else look.tint,
    ) {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
            Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The gradient card at the top of Today. */
@Composable
fun HeroCard(content: @Composable ColumnScope.() -> Unit) {
    val look = LocalLook.current
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(look.heroA, look.heroB)))
            // A bright top edge fading down reads as light catching the rim of the glass.
            .border(
                1.dp,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.06f))),
                RoundedCornerShape(28.dp),
            )
    ) {
        Column(Modifier.padding(20.dp).fillMaxWidth(), content = content)
    }
}

/** A 270 degree gauge of today's spending against today's share. */
@Composable
fun TodayRing(
    spent: Long,
    allowance: Long,
    track: Color,
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val target = if (allowance <= 0) (if (spent > 0) 1f else 0f) else (spent.toFloat() / allowance).coerceIn(0f, 1f)
    val fraction by animateFloatAsState(targetValue = target, label = "ring")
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
    val track = LocalLook.current.track
    val tick = LocalLook.current.label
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

/** Slim progress bar. */
@Composable
fun MiniBar(fraction: Float, color: Color, modifier: Modifier = Modifier, track: Color = LocalLook.current.track) {
    val value by animateFloatAsState(targetValue = fraction.coerceIn(0f, 1f), label = "mini")
    Canvas(modifier.fillMaxWidth().height(6.dp)) {
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = radius)
        if (value > 0f) drawRoundRect(color, size = Size(size.width * value, size.height), cornerRadius = radius)
    }
}

/** One bar per day, with a line at the normal daily share. Days over the line turn red. */
@Composable
fun DayBars(days: List<DayTotal>, linePaise: Long, modifier: Modifier = Modifier) {
    val under = LocalLook.current.tint
    val over = MaterialTheme.colorScheme.error
    val line = LocalLook.current.secondary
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

/** Ring chart of shares. Each slice is a colour and its part of the whole. */
@Composable
fun Donut(slices: List<Pair<Color, Float>>, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val track = LocalLook.current.track
    val total = slices.sumOf { it.second.toDouble() }.toFloat()
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 22.dp.toPx()
            val topLeft = Offset(stroke / 2, stroke / 2)
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
            if (total > 0f) {
                var start = -90f
                val gapDegrees = if (slices.size > 1) 2f else 0f
                slices.forEach { (color, part) ->
                    val sweep = 360f * part / total
                    if (sweep > gapDegrees) {
                        drawArc(color, start, sweep - gapDegrees, false, topLeft, arcSize, style = Stroke(stroke))
                    }
                    start += sweep
                }
            }
        }
        content()
    }
}

@Composable
fun BucketDot(bucket: Bucket) {
    Box(Modifier.size(10.dp).background(bucketColor(bucket), CircleShape))
}

/** Rounded-square icon for a category, in the style of an iOS settings row. */
@Composable
fun CategoryIcon(category: Category, size: Int = 38) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size / 3.6f).dp)).background(categoryColor(category).copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(category.emoji, fontSize = (size / 2.1f).sp)
    }
}

/** Card with padding, for charts and summaries. */
@Composable
fun PaceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (LocalLook.current.glass) 22.dp else 16.dp),
        color = LocalLook.current.card,
        contentColor = LocalLook.current.label,
        border = glassEdge(),
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}
