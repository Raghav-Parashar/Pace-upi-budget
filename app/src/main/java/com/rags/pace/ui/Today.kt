package com.rags.pace.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rags.pace.core.UpdateInfo
import com.rags.pace.core.rupees
import com.rags.pace.data.Repo
import com.rags.pace.data.Txn
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

private val side = 24.dp

/** The facts every Today layout shows, worked out once. */
private class Facts(ui: Ui) {
    val s = ui.snap
    val over = s.safeTodayPaise < 0
    val safe = if (over) -s.safeTodayPaise else s.safeTodayPaise
    val used = if (s.todayAllowancePaise > 0) (s.spentTodayPaise.toFloat() / s.todayAllowancePaise).coerceIn(0f, 1f) else 1f
    val headline = if (over) "Over today by" else "Safe to spend today"
    val usage = "${rupees(s.spentTodayPaise)} of ${rupees(s.todayAllowancePaise)} used"
    val next = when {
        over -> "Tomorrow drops to ${rupees(s.tomorrowAllowancePaise)}"
        s.daysLeft > 1 -> "Skip it, tomorrow is ${rupees(s.tomorrowAllowancePaise)}"
        else -> "Last day of the cycle"
    }
    val ahead = s.bankedPaise >= 0
    val pace = if (ahead) "${rupees(s.bankedPaise)} ahead" else "${rupees(-s.bankedPaise)} behind"
    val month = s.cycleStart.month.name.lowercase().replaceFirstChar { it.uppercase() }
}

@Composable
fun TodayScreen(
    ui: Ui,
    style: TodayStyle,
    listening: Boolean,
    update: UpdateInfo?,
    repo: Repo,
    onSettings: () -> Unit,
    onScan: () -> Unit,
    onStartOuting: () -> Unit,
    onEndOuting: () -> Unit,
    onTopUp: () -> Unit,
    onOpen: (Dest) -> Unit,
    onTxn: (Txn) -> Unit,
) {
    val look = LocalLook.current
    val facts = remember(ui.snap) { Facts(ui) }
    val date = remember(ui.today) { ui.today.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())) }

    // In the Tank layout the liquid runs to the bottom of the screen, so everything below
    // the surface is drawn on it, in the liquid's own ink.
    val tank = style == TodayStyle.TANK
    val liquid = if (facts.over) look.warn else look.tint
    val ink = if (facts.over) look.onWarn else look.onTint
    val below = if (!tank) look else look.copy(
        bg = liquid, card = ink.copy(alpha = 0.10f), track = ink.copy(alpha = 0.16f), idle = ink.copy(alpha = 0.26f),
        label = ink, secondary = ink.copy(alpha = 0.76f), soft = ink.copy(alpha = 0.9f),
        tint = ink, onTint = liquid, tintText = ink, warn = ink, onWarn = liquid,
    )

    LazyColumn(Modifier.fillMaxSize().background(if (tank) liquid else look.bg), contentPadding = PaddingValues(bottom = 132.dp)) {
        item(key = "top") {
            Row(
                Modifier.fillMaxWidth().background(look.bg).padding(horizontal = side).padding(top = 8.dp).height(52.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(date, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = look.secondary, modifier = Modifier.weight(1f))
                RoundIcon(PaceIcons.Sliders, "Settings", onSettings)
            }
        }
        item(key = "hero") {
            when (style) {
                TodayStyle.TANK -> TankHero(ui, facts)
                TodayStyle.BENTO -> BentoHero(ui, facts)
                TodayStyle.RECEIPT -> ReceiptHero(ui, facts)
                TodayStyle.GRID -> GridHero(ui, facts)
                TodayStyle.SIGNAL -> SignalHero(ui, facts)
            }
        }
        item(key = "rest") {
            CompositionLocalProvider(LocalLook provides below, LocalContentColor provides below.label) {
            Column(Modifier.padding(horizontal = side).padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ui.active?.let { outing ->
                    val spent = ui.outingSpent(outing)
                    val left = outing.capPaise - spent
                    Group {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("OUTING IN PROGRESS", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp, color = below.tintText)
                                    Text(outing.name, fontFamily = Grotesk, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                                }
                                PillButton("End", filled = true, onClick = onEndOuting)
                            }
                            MiniBar(if (outing.capPaise > 0) spent.toFloat() / outing.capPaise else 1f, stateColor(spent, outing.capPaise))
                            Text(
                                if (left >= 0) "${rupees(spent)} spent, ${rupees(left)} left of ${rupees(outing.capPaise)}"
                                else "${rupees(spent)} spent, ${rupees(-left)} over the ${rupees(outing.capPaise)} cap",
                                fontSize = 14.sp,
                                color = if (left >= 0) below.secondary else below.warn,
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ActionTile(PaceIcons.Scan, "Scan & pay", Modifier.weight(1f), strong = true, onClick = onScan)
                    if (ui.active == null) ActionTile(PaceIcons.Pin, "Outing", Modifier.weight(1f), onClick = onStartOuting)
                    ActionTile(PaceIcons.TopUp, "Top up", Modifier.weight(1f), onClick = onTopUp)
                }

                if (ui.plannedStatus.any { !it.paid }) UpcomingGroup(ui, repo)

                if (update != null || ui.openSplits.isNotEmpty() || !listening) {
                    Group {
                        var first = true
                        if (update != null) {
                            NavRow("Update available", detail = "Version ${update.versionName} is ready to install.") { onOpen(Dest.SETTINGS) }
                            first = false
                        }
                        if (ui.openSplits.isNotEmpty()) {
                            if (!first) RowDivider()
                            NavRow("${rupees(ui.owedPaise)} owed to you", detail = "${ui.openSplits.size} unpaid shares") { onOpen(Dest.ACTIVITY) }
                            first = false
                        }
                        if (!listening) {
                            if (!first) RowDivider()
                            NavRow("Automatic capture is off", detail = "Payments are not being logged by themselves.", danger = true) { onOpen(Dest.SETTINGS) }
                        }
                    }
                }

                val latest = ui.cycleTxns.take(4)
                if (latest.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Latest", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(
                            "See all",
                            fontSize = 14.sp,
                            color = below.secondary,
                            modifier = Modifier.pressable { onOpen(Dest.ACTIVITY) }.padding(vertical = 12.dp),
                        )
                    }
                    Column {
                        latest.forEachIndexed { index, txn ->
                            if (index > 0) RowDivider(inset = 0)
                            TxnRow(txn, ui, onTxn)
                        }
                    }
                } else {
                    Text("Nothing logged this month yet. Tap + to add your first spend.", fontSize = 14.sp, color = below.secondary)
                }
            }
            }
        }
    }
}

/** Two quiet figures used by several layouts. */
@Composable
private fun StatPair(ui: Ui, panel: Color, ink: Color, muted: Color, family: androidx.compose.ui.text.font.FontFamily) {
    val s = ui.snap
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        @Composable
        fun cell(title: String, value: String, note: String, modifier: Modifier) {
            Column(modifier.clip(RoundedCornerShape(18.dp)).background(panel).padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(title, fontSize = 13.sp, color = muted)
                Text(value, fontFamily = family, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = ink)
                Text(note, fontSize = 13.sp, color = muted)
            }
        }
        cell("Daily money", rupees(s.dailyLeftPaise), "for ${s.daysLeft} days", Modifier.weight(1f))
        cell("Outings", rupees(s.outingLeftPaise), "of ${rupees(s.outingAllocPaise)} left", Modifier.weight(1f))
    }
}

// ---------------------------------------------------------------- 1. Tank

/** The screen is a tank of colour. The level sits lower the more of today's share is spent. */
@Composable
private fun TankHero(ui: Ui, f: Facts) {
    val look = LocalLook.current
    val liquid = if (f.over) look.warn else look.tint
    val on = if (f.over) look.onWarn else look.onTint
    val drop by animateDpAsState(targetValue = (150 * f.used).dp, animationSpec = spring(dampingRatio = 0.7f, stiffness = 60f), label = "level")
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(7000, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    Column {
        Column(Modifier.fillMaxWidth().background(look.bg).padding(horizontal = side).padding(top = 14.dp)) {
            Text("Spent so far today", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = look.secondary)
            Text(rolling(f.s.spentTodayPaise), fontFamily = Bricolage, fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
        }
        Spacer(Modifier.fillMaxWidth().height(drop + 6.dp).background(look.bg))
        Canvas(Modifier.fillMaxWidth().height(22.dp)) {
            drawRect(look.bg)
            val path = Path()
            path.moveTo(0f, size.height)
            var x = 0f
            while (x <= size.width + 8f) {
                val y = size.height * 0.45f + size.height * 0.4f * sin(x / size.width * 3f * PI.toFloat() + phase)
                path.lineTo(x, y)
                x += 8f
            }
            path.lineTo(size.width, size.height)
            path.close()
            drawPath(path, liquid)
        }
        Column(
            Modifier.fillMaxWidth().background(liquid).padding(horizontal = side).padding(top = 12.dp, bottom = 4.dp),
        ) {
            Text(f.headline, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = on)
            Money(rolling(f.safe), 116, Bricolage, on, weight = FontWeight.ExtraBold)
            Text("of ${rupees(f.s.todayAllowancePaise)}. ${f.next}.", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = on)
            Spacer(Modifier.height(22.dp))
            Row {
                Text(f.month.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp, color = on, modifier = Modifier.weight(1f))
                Text("${f.pace} of pace".uppercase(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp, color = on)
            }
            Spacer(Modifier.height(10.dp))
            Ribbon(
                ui.days,
                normal = on.copy(alpha = 0.82f), over = look.label, zero = on.copy(alpha = 0.24f),
                today = on, future = on.copy(alpha = 0.14f), height = 36.dp,
            )
            Spacer(Modifier.height(20.dp))
            StatPair(ui, on.copy(alpha = 0.10f), on, on.copy(alpha = 0.78f), Bricolage)
        }
    }
}

// ---------------------------------------------------------------- 2. Bento

/** Colour-blocked tiles, one fact each, in the accent and its two triad partners. */
@Composable
private fun BentoHero(ui: Ui, f: Facts) {
    val look = LocalLook.current
    val main = if (f.over) look.warn else look.tint
    val on = if (f.over) look.onWarn else look.onTint
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(34.dp)).background(main).padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 22.dp)) {
            Column {
                Text(if (f.over) "Over today by" else "Safe today", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = on)
                Money(rolling(f.safe), 104, Bricolage, on, weight = FontWeight.ExtraBold)
                Spacer(Modifier.height(10.dp))
                MiniBar(f.used, on, track = on.copy(alpha = 0.18f), height = 10.dp)
                Spacer(Modifier.height(8.dp))
                Text("${f.usage}. ${f.next}.", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = on)
            }
            Text(
                if (f.ahead) "ON PACE" else "BEHIND",
                fontFamily = Bricolage,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.4.sp,
                color = main,
                modifier = Modifier.align(Alignment.TopEnd).rotate(8f).clip(RoundedCornerShape(16.dp)).background(on).padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(30.dp)).background(look.accent).padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text("Outings", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = look.onAccent)
                Text(rupees(f.s.outingLeftPaise), fontFamily = Bricolage, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp, color = look.onAccent, maxLines = 1)
                Text("of ${rupees(f.s.outingAllocPaise)} left", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = look.onAccent)
            }
            Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(30.dp)).background(look.label).padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text("Streak", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = look.bg)
                Text(if (ui.streak == 1) "1 day" else "${ui.streak} days", fontFamily = Bricolage, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp, color = look.bg, maxLines = 1)
                Text("inside your share", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = look.bg)
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(look.card).padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row {
                Text(f.month, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(f.pace, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (f.ahead) look.tintText else look.warn)
            }
            Spacer(Modifier.height(12.dp))
            Ribbon(ui.days, normal = look.tint, over = look.accent, zero = look.idle, today = look.label, future = look.track, height = 52.dp)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(look.third).padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text("Daily money", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = look.onThird)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(rupees(f.s.dailyLeftPaise), fontFamily = Bricolage, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp, color = look.onThird, modifier = Modifier.weight(1f))
                Text("for ${f.s.daysLeft} days", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = look.onThird, modifier = Modifier.padding(bottom = 8.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- 3. Receipt

private val Paper = Color(0xFFF5F0E3)
private val PaperInk = Color(0xFF1C160D)
private val PaperFaint = Color(0xFF7A7061)
private val Stamp = Color(0xFFE8590C)

@Composable
private fun DashRule() {
    Canvas(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(1.dp)) {
        drawLine(PaperFaint, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
    }
}

@Composable
private fun ReceiptLine(left: String, right: String, bold: Boolean = false) {
    val weight = if (bold) FontWeight.Bold else FontWeight.Normal
    Row(verticalAlignment = Alignment.Bottom) {
        Text(left, fontFamily = Mono, fontSize = 13.sp, fontWeight = weight, color = PaperInk)
        Canvas(Modifier.weight(1f).padding(horizontal = 6.dp).padding(bottom = 5.dp).height(1.dp)) {
            drawLine(PaperFaint, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 5f)))
        }
        Text(right, fontFamily = Mono, fontSize = 13.sp, fontWeight = weight, color = PaperInk)
    }
}

/** The day printed as a till receipt, with the month as its barcode. */
@Composable
private fun ReceiptHero(ui: Ui, f: Facts) {
    val today = ui.cycleTxns.filter { it.kind == Txn.KIND_SPEND && it.bucket == "DAILY" && ui.isToday(it) }.take(3)
    Column(Modifier.padding(horizontal = side).padding(top = 14.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).background(Paper).padding(horizontal = 20.dp).padding(top = 22.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text("PACE", fontFamily = Mono, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp, color = PaperInk, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text(
                ui.today.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault())).uppercase() + "  DAY ${f.s.dayNumber}/${f.s.totalDays}",
                fontFamily = Mono, fontSize = 12.sp, color = PaperFaint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
            DashRule()
            ReceiptLine("TODAY'S SHARE", plainRupees(f.s.todayAllowancePaise))
            today.forEach { ReceiptLine(it.label.uppercase().take(18), "-" + plainRupees(it.sharePaise)) }
            if (today.isEmpty()) ReceiptLine("NOTHING SPENT YET", "0")
            DashRule()
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(if (f.over) "OVER TODAY BY" else "SAFE TO SPEND", fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PaperInk)
                    Text(f.next.uppercase(), fontFamily = Mono, fontSize = 11.sp, color = PaperFaint)
                }
                Text(rolling(f.safe), fontFamily = Mono, fontSize = 56.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold, letterSpacing = (-2).sp, color = if (f.over) Stamp else PaperInk)
            }
            DashRule()
            ReceiptLine("DAILY MONEY, ${f.s.daysLeft} DAYS", plainRupees(f.s.dailyLeftPaise))
            ReceiptLine("OUTINGS LEFT", plainRupees(f.s.outingLeftPaise))
            ReceiptLine(if (f.ahead) "AHEAD OF PACE" else "BEHIND PACE", (if (f.ahead) "+" else "-") + plainRupees(kotlin.math.abs(f.s.bankedPaise)), bold = true)
            Spacer(Modifier.height(6.dp))
            Ribbon(ui.days, normal = PaperInk, over = Stamp, zero = Color(0xFFCFC6B4), today = PaperInk, future = Color(0xFFDDD5C5), height = 46.dp, gap = 3.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(f.month.uppercase().take(3) + " 01 - ${f.s.totalDays}", fontFamily = Mono, fontSize = 12.sp, letterSpacing = 3.sp, color = PaperFaint, modifier = Modifier.weight(1f))
                Text(
                    if (f.ahead) "ON PACE" else "SLOW DOWN",
                    fontFamily = Mono, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, color = Stamp,
                    modifier = Modifier.rotate(-5f).border(3.dp, Stamp, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 2.dp),
                )
            }
        }
        // The torn edge.
        Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            val tooth = 18.dp.toPx()
            val path = Path()
            path.moveTo(0f, 0f)
            var x = 0f
            while (x < size.width) {
                path.lineTo(x + tooth / 2, size.height)
                path.lineTo(minOf(x + tooth, size.width), 0f)
                x += tooth
            }
            path.close()
            drawPath(path, Paper)
        }
    }
}

// ---------------------------------------------------------------- 4. Grid

/** The month as a calendar. Built around streaks: bright squares are days with no spend at all. */
@Composable
private fun GridHero(ui: Ui, f: Facts) {
    val look = LocalLook.current
    val half = androidx.compose.ui.graphics.lerp(look.bg, look.tint, 0.45f)
    val offset = f.s.cycleStart.dayOfWeek.value - 1 // Monday first
    Column(Modifier.padding(horizontal = side).padding(top = 18.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(f.headline, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = look.secondary)
                Money(rolling(f.safe), 84, Grotesk, if (f.over) look.warn else look.label, signColor = look.secondary)
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 10.dp)) {
                Text(ui.streak.toString(), fontFamily = Grotesk, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, color = look.tintText)
                Text("day streak", fontSize = 13.sp, color = look.secondary)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = look.secondary, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))
        val slots: List<DayStat?> = List(offset) { null } + ui.days
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            slots.chunked(7).forEach { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0 until 7) {
                        val d = week.getOrNull(i)
                        if (d == null) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            val (fill, ink) = when (d.kind) {
                                DayKind.ZERO -> look.tint to look.onTint
                                DayKind.NORMAL -> half to look.label
                                DayKind.OVER -> look.warn to look.onWarn
                                DayKind.TODAY -> look.label to look.bg
                                DayKind.FUTURE -> look.card to look.secondary
                            }
                            Box(
                                Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(fill)
                                    .then(if (d.kind == DayKind.TODAY) Modifier.border(3.dp, look.bg, RoundedCornerShape(12.dp)) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(d.day.toString(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ink)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            listOf(look.tint to "No spend", half to "Inside share", look.warn to "Went over").forEach { (colour, label) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(colour))
                    Text(label, fontSize = 13.sp, color = look.secondary)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        StatPair(ui, look.card, look.label, look.secondary, Grotesk)
    }
}

// ---------------------------------------------------------------- 5. Signal

/** One number, one meter, one ribbon. Everything else is quiet. */
@Composable
private fun SignalHero(ui: Ui, f: Facts) {
    val look = LocalLook.current
    Column(Modifier.padding(horizontal = side).padding(top = 22.dp)) {
        Text(f.headline, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = look.secondary)
        Money(rolling(f.safe), 100, Grotesk, if (f.over) look.warn else look.label, signColor = look.secondary)
        Spacer(Modifier.height(14.dp))
        MiniBar(f.used, if (f.over) look.warn else look.tint)
        Spacer(Modifier.height(10.dp))
        Row {
            Text(f.usage, fontSize = 14.sp, color = look.secondary, modifier = Modifier.weight(1f))
            Text(f.next, fontSize = 14.sp, color = look.label, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(28.dp))
        Row {
            Text(f.month.uppercase(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp, color = look.secondary, modifier = Modifier.weight(1f))
            Text("Day ${f.s.dayNumber} of ${f.s.totalDays}", fontSize = 13.sp, color = look.secondary)
        }
        Spacer(Modifier.height(10.dp))
        Ribbon(ui.days, normal = look.tint, over = look.warn, zero = look.idle, today = look.label, future = look.track)
        Spacer(Modifier.height(10.dp))
        Row {
            Text(f.pace, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (f.ahead) look.tintText else look.warn)
            Text(" of an even pace", fontSize = 14.sp, color = look.secondary)
        }
        Spacer(Modifier.height(20.dp))
        StatPair(ui, look.card, look.label, look.secondary, Grotesk)
    }
}

/** A logged entry as a plain row: mark, name, detail, amount. */
@Composable
fun TxnRow(txn: Txn, ui: Ui, onClick: (Txn) -> Unit) {
    val look = LocalLook.current
    val spend = txn.kind == Txn.KIND_SPEND
    val split = ui.splitsOf(txn)
    Row(
        Modifier.fillMaxWidth().pressable(haptic = false) { onClick(txn) }.padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (txn.isIncome) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(look.tint), contentAlignment = Alignment.Center) {
                Icon(PaceIcons.Plus, contentDescription = null, tint = look.onTint, modifier = Modifier.size(18.dp))
            }
        } else {
            Mark(txn.label)
        }
        Column(Modifier.weight(1f)) {
            Text(txn.label, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val details = buildList {
                add(
                    when (txn.kind) {
                        Txn.KIND_SPEND -> ui.categoryOf(txn).label
                        Txn.KIND_TOPUP -> "Added to budget"
                        Txn.KIND_REPAID -> "Paid you back"
                        Txn.KIND_IN -> "Money in"
                        else -> "Own account, not counted"
                    }
                )
                if (spend) add(com.rags.pace.core.Bucket.of(txn.bucket).label)
                add(ui.timeOf(txn))
                if (split.isNotEmpty()) add("split ${split.size + 1} ways")
            }
            Text(details.joinToString(" · "), fontSize = 13.sp, color = look.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                (if (txn.isIncome) "+" else "") + rupees(txn.sharePaise),
                fontFamily = Grotesk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                color = if (txn.isIncome) look.tintText else if (spend) look.label else look.secondary,
            )
            if (txn.sharePaise != txn.amountPaise) Text("of ${rupees(txn.amountPaise)}", fontSize = 12.sp, color = look.secondary)
        }
    }
}
