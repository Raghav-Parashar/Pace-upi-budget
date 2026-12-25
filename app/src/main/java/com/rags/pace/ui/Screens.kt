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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import com.rags.pace.core.Ask
import com.rags.pace.core.AskItem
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
    var moneyIn by remember { mutableStateOf(false) }

    val shown = ui.cycleTxns.filter { txn ->
        val q = query.trim()
        val matchesText = q.isEmpty() || txn.label.contains(q, ignoreCase = true) || txn.note.contains(q, ignoreCase = true)
        val matchesCategory = filter == null || (txn.kind == Txn.KIND_SPEND && ui.categoryOf(txn) == filter)
        matchesText && matchesCategory && (!moneyIn || txn.isIncome)
    }
    val byDay = shown.groupBy { it.localDate() }.toList().sortedByDescending { it.first }
    val used = ui.cycleTxns.filter { it.kind == Txn.KIND_SPEND }.map { ui.categoryOf(it) }.distinct()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "title") { LargeTitle(
                "Activity",
                if (ui.receivedPaise == 0L) "${rupees(ui.snap.spentTotalPaise)} spent this month"
                else "${rupees(ui.snap.spentTotalPaise)} spent, ${rupees(ui.receivedPaise)} received this month",
            )  }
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
        val received = ui.cycleTxns.any { it.isIncome }
        if (used.size > 1 || received) {
            item(key = "filters") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("All", filter == null && !moneyIn) { filter = null; moneyIn = false }
                    if (received) Pill("Money in", moneyIn) { moneyIn = !moneyIn; filter = null }
                    used.forEach { category ->
                        Pill(category.label, filter == category) { filter = if (filter == category) null else category; moneyIn = false }
                    }
                }
            }
        }
        if (ui.openSplits.isNotEmpty() && query.isBlank() && filter == null && !moneyIn) {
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
                    val came = list.filter { it.isIncome }.sumOf { it.amountPaise }
                    if (came > 0) Text("+${rupees(came)}", fontFamily = Grotesk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = look.tintText)
                    if (came > 0 && total > 0) Spacer(Modifier.width(10.dp))
                    if (came == 0L || total > 0) Text(rupees(total), fontFamily = Grotesk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = look.soft)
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

/** Ask about spending in plain words. Answered on the phone, from the logged entries. */
@Composable
private fun AskPill(ui: Ui) {
    val look = LocalLook.current
    val keyboard = LocalSoftwareKeyboardController.current
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val items = remember(ui.txns, ui.categories) {
        ui.txns.filter { it.kind == Txn.KIND_SPEND }.map { AskItem(it.localDate(), it.sharePaise, ui.categoryOf(it), it.label) }
    }
    fun ask(text: String) {
        question = text
        if (text.isNotBlank()) answer = Ask.answer(text, items, ui.today)
        keyboard?.hide()
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp)).background(look.card).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(PaceIcons.Spark, contentDescription = null, tint = look.tintText, modifier = Modifier.size(18.dp))
            Box(Modifier.weight(1f)) {
                if (question.isEmpty()) Text("How much on food this week?", fontSize = 16.sp, color = look.secondary)
                BasicTextField(
                    value = question,
                    onValueChange = { question = it },
                    singleLine = true,
                    textStyle = TextStyle(color = look.label, fontSize = 16.sp),
                    cursorBrush = SolidColor(look.tintText),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { ask(question) }),
                    modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
                )
            }
        }
        if (focused && answer.isBlank()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Food this week", "Biggest spend this month", "Average a day last 7 days", "Travel this month").forEach { example ->
                    Pill(example, false) { ask(example) }
                }
            }
        }
        if (answer.isNotBlank()) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(look.card).padding(start = 18.dp, top = 14.dp, bottom = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(answer, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Icon(
                    PaceIcons.Close, contentDescription = "Clear answer", tint = look.secondary,
                    modifier = Modifier.pressable { answer = ""; question = "" }.padding(14.dp).size(16.dp),
                )
            }
        }
    }
}

/** What came in this month and from whom, with moves between the user's own accounts left out. */
@Composable
private fun MoneyInGroup(ui: Ui) {
    val look = LocalLook.current
    val senders = ui.cycleTxns.filter { it.isIncome }.groupBy { it.label }
        .map { (name, list) -> Triple(name, list.sumOf { it.amountPaise }, list.size) }
        .sortedByDescending { it.second }
    val rows = senders.take(4) + senders.drop(4).takeIf { it.isNotEmpty() }
        ?.let { rest -> listOf(Triple("${rest.size} more", rest.sumOf { it.second }, 1)) }.orEmpty()
    GroupHeader("Money in this month")
    Group {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
            Text("Received", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("+${rupees(ui.receivedPaise)}", fontFamily = Grotesk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = look.tintText)
        }
        rows.forEach { (name, paise, count) ->
            RowDivider()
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
    val swatches = listOf(look.tint, look.label, look.accent, look.third, look.secondary, look.idle)
    fun colourOf(index: Int): Color = swatches[index.coerceAtMost(swatches.lastIndex)]

    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { LargeTitle("Insights") }
        item { AskPill(ui) }

        item {
            Spacer(Modifier.height(6.dp))
            Text("Spent this month", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = look.secondary)
            Row(verticalAlignment = Alignment.Bottom) {
                Money(rolling(s.spentTotalPaise), 60, Grotesk, look.label, signColor = look.label, modifier = Modifier.weight(1f))
                Text("of ${rupees(s.budgetPaise)}", fontSize = 15.sp, color = look.secondary, modifier = Modifier.padding(bottom = 12.dp))
            }
        }

        if (byCategory.isNotEmpty()) {
            item {
                val grow = growIn()
                Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                    val gap = 3.dp.toPx()
                    val room = size.width - gap * (byCategory.size - 1)
                    var x = 0f
                    byCategory.forEachIndexed { index, (_, paise) ->
                        val w = (room * grow * paise / total).coerceAtLeast(3.dp.toPx())
                        drawRoundRect(colourOf(index), Offset(x, 0f), Size(w, size.height), CornerRadius(5.dp.toPx()))
                        x += w + gap
                    }
                }
                Spacer(Modifier.height(4.dp))
                byCategory.forEach { (category, paise) ->
                    val index = byCategory.indexOfFirst { it.first == category }
                    Row(Modifier.padding(vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(colourOf(index)))
                        Text(category.label, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f).padding(start = 14.dp))
                        Text("${paise * 100 / total}%", fontSize = 15.sp, color = look.secondary)
                        Text(
                            rupees(paise), fontFamily = Grotesk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 84.dp),
                        )
                    }
                    RowDivider(inset = 0)
                }
            }
        } else {
            item { Text("Nothing spent yet this month. Categories appear here after your first spend.", fontSize = 15.sp, color = look.secondary) }
        }

        if (ui.receivedPaise > 0) item { MoneyInGroup(ui) }

        item {
            Row(Modifier.padding(top = 12.dp, bottom = 12.dp)) {
                Text("LAST 14 DAYS", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp, color = look.secondary, modifier = Modifier.weight(1f))
                Text("${rupees(ui.normalDayPaise)} A DAY IS NORMAL", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp, color = look.secondary)
            }
            DayBars(days, ui.normalDayPaise)
        }

        ui.forecast?.let { forecast ->
            item {
                val low = forecast.lowPaise
                val high = forecast.highPaise
                val mark = SpanStyle(color = if (high < 0) look.warn else look.tintText, fontWeight = FontWeight.SemiBold)
                val text = buildAnnotatedString {
                    when {
                        low >= 0 -> {
                            append("On course to end the month with ")
                            withStyle(mark) { append("${rupees(low)} to ${rupees(high)}") }
                            append(" of daily money left.")
                        }
                        high < 0 -> {
                            append("On course to run short by ")
                            withStyle(mark) { append("${rupees(-high)} to ${rupees(-low)}") }
                            append(" of daily money.")
                        }
                        else -> {
                            append("Could go either way: from ")
                            withStyle(SpanStyle(color = look.warn, fontWeight = FontWeight.SemiBold)) { append("${rupees(-low)} short") }
                            append(" to ")
                            withStyle(mark) { append("${rupees(high)} left") }
                            append(".")
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(look.card).padding(horizontal = 18.dp, vertical = 16.dp)) {
                    Text("Forecast", fontSize = 14.sp, color = look.secondary)
                    Spacer(Modifier.height(4.dp))
                    Text(text, fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    rupees(s.spentTotalPaise / s.dayNumber.coerceAtLeast(1)) to "average a day",
                    noSpendDays.toString() to "no-spend days",
                    ui.streak.toString() to "day streak",
                ).forEach { (value, label) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(look.card).padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Text(value, fontFamily = Grotesk, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(label, fontSize = 12.sp, color = look.secondary, maxLines = 1)
                    }
                }
            }
        }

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
