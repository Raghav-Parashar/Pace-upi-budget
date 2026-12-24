package com.rags.pace.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rags.pace.core.BudgetEngine
import com.rags.pace.core.Category
import com.rags.pace.core.Config
import com.rags.pace.core.rupees
import com.rags.pace.data.Repo
import com.rags.pace.data.Txn
import com.rags.pace.data.localDate
import com.rags.pace.data.spends
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val screenPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 132.dp)

@Composable
private fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    val look = LocalLook.current
    Box(
        Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(if (selected) look.label else look.card)
            .pressable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (selected) look.bg else look.soft)
    }
}

@Composable
fun ActivityScreen(ui: Ui, repo: Repo, onTxn: (Txn) -> Unit) {
    val look = LocalLook.current
    val dayFormat = remember { DateTimeFormatter.ofPattern("EEEE d MMM", Locale.getDefault()) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<Category?>(null) }

    val shown = ui.cycleTxns.filter { txn ->
        val q = query.trim()
        val matchesText = q.isEmpty() || txn.label.contains(q, ignoreCase = true) || txn.note.contains(q, ignoreCase = true)
        val matchesCategory = filter == null || (txn.kind == Txn.KIND_SPEND && ui.categoryOf(txn) == filter)
        matchesText && matchesCategory
    }
    val byDay = shown.groupBy { it.localDate() }.toList().sortedByDescending { it.first }
    val used = ui.cycleTxns.filter { it.kind == Txn.KIND_SPEND }.map { ui.categoryOf(it) }.distinct()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "title") { LargeTitle("Activity", "${rupees(ui.snap.spentTotalPaise)} spent this month") }
        item(key = "search") {
            Row(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).background(look.card).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(PaceIcons.Search, contentDescription = null, tint = look.secondary, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search this month", fontSize = 16.sp, color = look.secondary)
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = look.label, fontSize = 16.sp),
                        cursorBrush = SolidColor(look.tintText),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        PaceIcons.Close, contentDescription = "Clear", tint = look.secondary,
                        modifier = Modifier.pressable { query = "" }.padding(8.dp).size(16.dp),
                    )
                }
            }
        }
        if (used.size > 1) {
            item(key = "filters") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("All", filter == null) { filter = null }
                    used.forEach { category ->
                        Pill(category.label, filter == category) { filter = if (filter == category) null else category }
                    }
                }
            }
        }
        if (ui.openSplits.isNotEmpty() && query.isBlank() && filter == null) {
            item(key = "owed") { FriendsGroup(ui, repo) }
        }
        if (byDay.isEmpty()) {
            item(key = "empty") {
                Text(
                    if (ui.cycleTxns.isEmpty()) "Nothing logged this month yet." else "Nothing matches.",
                    fontSize = 15.sp, color = look.secondary, modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        byDay.forEach { (date, list) ->
            item(key = "day-$date") {
                val total = list.filter { it.kind == Txn.KIND_SPEND }.sumOf { it.sharePaise }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp)) {
                    Text(
                        date.format(dayFormat).uppercase(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp, color = look.secondary, modifier = Modifier.weight(1f),
                    )
                    Text(rupees(total), fontFamily = Grotesk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = look.soft)
                }
                Column {
                    list.forEachIndexed { index, txn ->
                        if (index > 0) RowDivider(inset = 54)
                        TxnRow(txn, ui, onTxn)
                    }
                }
            }
        }
    }
}

@Composable
fun InsightsScreen(ui: Ui, onApplySplit: (Config) -> Unit) {
    val look = LocalLook.current
    val s = ui.snap
    val spendTxns = ui.cycleTxns.filter { it.kind == Txn.KIND_SPEND }
    val days = remember(ui.txns, ui.today) { BudgetEngine.dailyTotals(ui.txns.spends(), ui.today, 14) }
    val noSpendDays = ui.days.count { it.kind == DayKind.ZERO }
    val byCategory = spendTxns.groupBy { ui.categoryOf(it) }
        .map { (category, list) -> category to list.sumOf { it.sharePaise } }
        .sortedByDescending { it.second }
    val total = s.spentTotalPaise.coerceAtLeast(1)
    val swatches = listOf(look.tint, look.accent, look.third, look.label, look.secondary, look.idle)
    fun colourOf(index: Int): Color = swatches[index.coerceAtMost(swatches.lastIndex)]

    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { LargeTitle("Insights", "Day ${s.dayNumber} of ${s.totalDays}") }

        item {
            Text("Spent this month", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = look.secondary)
            Money(rolling(s.spentTotalPaise), 64, Grotesk, look.label, signColor = look.secondary)
            Text(
                "of ${rupees(s.budgetPaise)}. ${rupees(s.spentTotalPaise / s.dayNumber.coerceAtLeast(1))} a day on average, $noSpendDays no-spend days.",
                fontSize = 14.sp, color = look.secondary,
            )
        }

        if (byCategory.isNotEmpty()) {
            item {
                val grow = growIn()
                Canvas(Modifier.fillMaxWidth().padding(top = 6.dp).height(14.dp)) {
                    val gap = 3.dp.toPx()
                    var x = 0f
                    byCategory.forEachIndexed { index, (_, paise) ->
                        val w = ((size.width * grow) * paise / total - gap).coerceAtLeast(2.dp.toPx())
                        drawRoundRect(colourOf(index), Offset(x, 0f), Size(w, size.height), CornerRadius(4.dp.toPx()))
                        x += w + gap
                    }
                }
                Spacer(Modifier.height(6.dp))
                byCategory.forEachIndexed { index, (category, paise) ->
                    if (index > 0) RowDivider(inset = 0)
                    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(colourOf(index)))
                        Text(category.label, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text("${paise * 100 / total}%", fontSize = 14.sp, color = look.secondary)
                        Text(rupees(paise), fontFamily = Grotesk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            item { Text("Nothing spent yet this month.", fontSize = 15.sp, color = look.secondary) }
        }

        item {
            GroupHeader("Last 14 days")
            PaceCard {
                DayBars(days, ui.normalDayPaise)
                Spacer(Modifier.height(10.dp))
                Text(
                    "The dashed line is a normal day's share, ${rupees(ui.normalDayPaise)}. Days above it are marked.",
                    fontSize = 13.sp, color = look.secondary,
                )
            }
        }

        if (ui.forecast != null) item { ForecastCard(ui) }
        item { AskCard(ui) }
        if (ui.limits.isNotEmpty()) item { LimitsCard(ui) }
        if (ui.previousSpends.isNotEmpty()) item { ReviewCard(ui, onApplySplit) }

        val places = spendTxns.groupBy { it.label }
            .map { (name, list) -> Triple(name, list.sumOf { it.sharePaise }, list.size) }
            .sortedByDescending { it.second }
            .take(5)
        if (places.isNotEmpty()) {
            item {
                GroupHeader("Biggest this month")
                Group {
                    places.forEachIndexed { index, (name, paise, count) ->
                        if (index > 0) RowDivider()
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
                            Text(
                                if (count > 1) "$name · $count times" else name,
                                fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(rupees(paise), fontFamily = Grotesk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        val finished = ui.outings.filter { it.endMillis != null }.take(6)
        if (finished.isNotEmpty()) {
            item {
                GroupHeader("Outings")
                Group {
                    val format = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
                    finished.forEachIndexed { index, o ->
                        if (index > 0) RowDivider()
                        val spent = ui.outingSpent(o)
                        val date = Instant.ofEpochMilli(o.startMillis).atZone(ZoneId.systemDefault()).toLocalDate()
                        val daysOfPace = if (ui.normalDayPaise > 0) spent.toDouble() / ui.normalDayPaise else 0.0
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
                            Row {
                                Text("${o.name} · ${date.format(format)}", fontSize = 16.sp, modifier = Modifier.weight(1f))
                                Text(
                                    rupees(spent), fontFamily = Grotesk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                                    color = if (spent > o.capPaise) look.warn else look.label,
                                )
                            }
                            Text(
                                "Cap ${rupees(o.capPaise)} · ${String.format(Locale.US, "%.1f", daysOfPace)} days of normal spending",
                                fontSize = 13.sp, color = look.secondary,
                            )
                        }
                    }
                }
            }
        }
    }
}
