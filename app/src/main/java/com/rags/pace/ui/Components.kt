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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rags.pace.core.Category
import com.rags.pace.core.DayTotal

// ---------------------------------------------------------------- icons

private fun line(vararg paths: String, width: Float = 1.9f): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        paths.forEach { d ->
            addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

/** Drawn line icons. One weight, round caps, no emoji anywhere. */
object PaceIcons {
    val Today = line("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0", "M12 7.5V12l3 2")
    val List = line("M5 7h14M5 12h14M5 17h9")
    val Chart = line("M6 19v-6M12 19V5M18 19v-9")
    val Plus = line("M12 5v14M5 12h14", width = 2.4f)
    val Sliders = line("M4 7h10M18 7h2M4 17h2M10 17h10", "M14 7a2 2 0 1 0 4 0a2 2 0 1 0 -4 0", "M6 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0", width = 1.8f)
    val Scan = line("M4 8V5a1 1 0 0 1 1-1h3M16 4h3a1 1 0 0 1 1 1v3M20 16v3a1 1 0 0 1-1 1h-3M8 20H5a1 1 0 0 1-1-1v-3M4 12h16", width = 1.8f)
    val Close = line("M6 6l12 12M18 6L6 18", width = 2f)
    val Back = line("M15 5l-7 7 7 7", width = 2f)
    val Chevron = line("M9 5l7 7-7 7", width = 2f)
    val Search = line("M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0", "M16 16l4 4", width = 2f)
    val Check = line("M5 12.5l4.5 4.5L19 7.5", width = 2.4f)
    val Pin = line("M12 21s-6.5-5.6-6.5-10.5a6.5 6.5 0 0 1 13 0C18.5 15.4 12 21 12 21z", "M9.8 10.5a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0", width = 1.8f)
    val TopUp = line("M12 4v11M7.5 10.5L12 15l4.5-4.5M5 20h14", width = 2f)
    val Spark = line("M12 4c.6 4.4 3.6 7.4 8 8c-4.4.6-7.4 3.6-8 8c-.6-4.4-3.6-7.4-8-8c4.4-.6 7.4-3.6 8-8z", width = 1.8f)
    val Erase = line("M9 6h10a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H9l-5-6z", "M12 10l4 4M16 10l-4 4", width = 1.8f)
}

// ---------------------------------------------------------------- building blocks

/** Green while comfortable, the palette's warning colour once close to or over the limit. */
@Composable
fun stateColor(used: Long, limit: Long): Color = when {
    used > limit -> LocalLook.current.warn
    limit > 0 && used * 10 >= limit * 8 -> LocalLook.current.warn.copy(alpha = 0.7f)
    else -> LocalLook.current.tint
}

/** Screen title in the display face. */
@Composable
fun LargeTitle(title: String, subtitle: String? = null) {
    val look = LocalLook.current
    Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
        if (subtitle != null) Text(subtitle, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = look.secondary)
        Text(title, fontFamily = Grotesk, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp, color = look.label)
    }
}

/** Small spaced caption above a group of rows. */
@Composable
fun GroupHeader(text: String) {
    Text(
        text.uppercase(),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        color = LocalLook.current.secondary,
        modifier = Modifier.padding(start = 2.dp, top = 10.dp, bottom = 8.dp),
    )
}

/** A solid panel. Content is never glass; only what floats above it is. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = LocalLook.current.card,
        contentColor = LocalLook.current.label,
    ) {
        Column(content = content)
    }
}

@Composable
fun PaceCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = LocalLook.current.card,
        contentColor = LocalLook.current.label,
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun RowDivider(inset: Int = 16) {
    HorizontalDivider(modifier = Modifier.padding(start = inset.dp), thickness = 1.dp, color = LocalLook.current.track)
}

/** A tappable row with a title, an optional value and a chevron. */
@Composable
fun NavRow(title: String, value: String? = null, detail: String? = null, danger: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = if (danger) look.warn else look.label)
            if (detail != null) Text(detail, fontSize = 13.sp, color = look.secondary)
        }
        if (value != null) Text(value, fontSize = 15.sp, color = look.secondary)
        Icon(PaceIcons.Chevron, contentDescription = null, tint = look.secondary, modifier = Modifier.size(16.dp))
    }
}

/** Fully rounded button. [filled] is the one coloured action of its group. */
@Composable
fun PillButton(text: String, modifier: Modifier = Modifier, filled: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (filled) look.tint else look.track)
            .pressable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (filled) look.onTint else look.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Round 44dp icon button on a solid disc. */
@Composable
fun RoundIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    val look = LocalLook.current
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(look.card).pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = look.label, modifier = Modifier.size(20.dp))
    }
}

/** A row of pills where exactly one is selected. */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    val look = LocalLook.current
    Row(modifier.clip(RoundedCornerShape(22.dp)).background(look.card).padding(4.dp)) {
        options.forEach { option ->
            val on = option == selected
            Box(
                Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (on) look.label else Color.Transparent)
                    .pressable { onSelect(option) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label(option), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (on) look.bg else look.soft)
            }
        }
    }
}

/** Two-letter tile that stands in for a payee. */
@Composable
fun Mark(text: String, size: Int = 40) {
    val look = LocalLook.current
    val letters = text.filter { it.isLetterOrDigit() }.take(2).replaceFirstChar { it.uppercase() }.ifEmpty { "·" }
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.3f).dp)).background(look.card),
        contentAlignment = Alignment.Center,
    ) {
        Text(letters, fontFamily = Grotesk, fontSize = (size * 0.38f).sp, fontWeight = FontWeight.SemiBold, color = look.soft)
    }
}

@Composable
fun CategoryIcon(category: Category, size: Int = 40) = Mark(category.label, size)

/** Slim progress bar that grows in. */
@Composable
fun MiniBar(fraction: Float, color: Color, modifier: Modifier = Modifier, track: Color = LocalLook.current.track, height: Dp = 6.dp) {
    val value by animateFloatAsState(targetValue = fraction.coerceIn(0f, 1f) * growIn(), label = "mini")
    Canvas(modifier.fillMaxWidth().height(height)) {
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = radius)
        if (value > 0f) drawRoundRect(color, size = Size(size.width * value, size.height), cornerRadius = radius)
    }
}

/** How one day of the cycle went, for the month ribbon and the calendar grid. */
enum class DayKind { ZERO, NORMAL, OVER, TODAY, FUTURE }

data class DayStat(val day: Int, val paise: Long, val kind: DayKind)

/** The month ribbon: one bar per day, height by spend. The signature element of the app. */
@Composable
fun Ribbon(
    days: List<DayStat>,
    normal: Color,
    over: Color,
    zero: Color,
    today: Color,
    future: Color,
    modifier: Modifier = Modifier,
    height: Dp = 56.dp,
    gap: Dp = 4.dp,
) {
    val grow = growIn()
    val top = (days.maxOfOrNull { it.paise } ?: 0L).coerceAtLeast(1L).toFloat()
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (days.isEmpty()) return@Canvas
        val gapPx = gap.toPx()
        val width = (size.width - gapPx * (days.size - 1)) / days.size
        val minBar = 4.dp.toPx()
        days.forEachIndexed { index, d ->
            val colour = when (d.kind) {
                DayKind.ZERO -> zero
                DayKind.NORMAL -> normal
                DayKind.OVER -> over
                DayKind.TODAY -> today
                DayKind.FUTURE -> future
            }
            val h = if (d.kind == DayKind.FUTURE || d.paise <= 0) minBar else maxOf(minBar, size.height * (d.paise / top) * grow)
            drawRoundRect(colour, Offset(index * (width + gapPx), size.height - h), Size(width, h), CornerRadius(2.dp.toPx()))
        }
    }
}

/** One bar per day for the last two weeks, with a dashed line at a normal day's share. */
@Composable
fun DayBars(days: List<DayTotal>, linePaise: Long, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val grow = growIn()
    val max = maxOf(days.maxOfOrNull { it.paise } ?: 0L, linePaise, 1L).toFloat()
    Canvas(modifier.fillMaxWidth().height(96.dp)) {
        val gap = 6.dp.toPx()
        val width = (size.width - gap * (days.size - 1)) / days.size.coerceAtLeast(1)
        val minBar = 4.dp.toPx()
        days.forEachIndexed { index, day ->
            val h = maxOf(minBar, size.height * (day.paise / max) * grow)
            drawRoundRect(
                color = if (day.paise > linePaise) look.warn else if (day.paise == 0L) look.idle else look.tint,
                topLeft = Offset(index * (width + gap), size.height - h),
                size = Size(width, h),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
        }
        val y = size.height * (1 - linePaise / max)
        var x = 0f
        while (x < size.width) {
            drawLine(look.secondary, Offset(x, y), Offset(minOf(x + 6.dp.toPx(), size.width), y), strokeWidth = 1.dp.toPx())
            x += 11.dp.toPx()
        }
    }
}

/** A big money figure with a smaller, quieter rupee sign, as in the design. */
@Composable
fun Money(
    text: String,
    size: Int,
    family: FontFamily,
    color: Color,
    signColor: Color = color,
    weight: FontWeight = FontWeight.SemiBold,
    modifier: Modifier = Modifier,
) {
    val digits = text.removePrefix("-").removePrefix("₹")
    Row(modifier, verticalAlignment = Alignment.Top) {
        Text(
            "₹",
            fontFamily = family,
            fontSize = (size * 0.5f).sp,
            fontWeight = weight,
            color = signColor,
            modifier = Modifier.padding(top = (size * 0.12f).dp, end = 3.dp),
        )
        Text(
            digits,
            fontFamily = family,
            fontSize = size.sp,
            lineHeight = size.sp,
            fontWeight = weight,
            letterSpacing = (-size * 0.035f).sp,
            color = color,
            maxLines = 1,
        )
    }
}

/** A square action: icon above a short label. Three of these sit side by side without truncating. */
@Composable
fun ActionTile(icon: ImageVector, label: String, modifier: Modifier = Modifier, strong: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current
    Column(
        modifier
            .height(84.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (strong) look.tint else look.card)
            .pressable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(icon, contentDescription = null, tint = if (strong) look.onTint else look.label, modifier = Modifier.size(22.dp))
        Text(
            label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
            color = if (strong) look.onTint else look.label,
        )
    }
}
