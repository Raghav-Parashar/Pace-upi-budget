package com.rags.pace.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rags.pace.core.Bucket
import com.rags.pace.core.BudgetEngine
import com.rags.pace.core.Category
import com.rags.pace.core.Config
import com.rags.pace.core.UpdateInfo
import com.rags.pace.core.rupees
import com.rags.pace.data.Repo
import com.rags.pace.data.Txn
import com.rags.pace.data.localDate
import com.rags.pace.data.spends
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

private val screenPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp)

@Composable
fun TodayScreen(
    ui: Ui,
    listening: Boolean,
    update: UpdateInfo?,
    repo: Repo,
    onScan: () -> Unit,
    onStartOuting: () -> Unit,
    onEndOuting: () -> Unit,
    onTopUp: () -> Unit,
    onOpen: (Dest) -> Unit,
    onTxn: (Txn) -> Unit,
) {
    val look = LocalLook.current
    val s = ui.snap
    val dateLine = remember(ui.today) { ui.today.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = screenPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "title") { LargeTitle("Today", dateLine) }

        ui.active?.let { outing ->
            item(key = "outing") {
                val spent = ui.outingSpent(outing)
                val left = outing.capPaise - spent
                Group {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("OUTING IN PROGRESS", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = look.accent)
                                Text(outing.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            }
                            PillButton("End", onClick = onEndOuting)
                        }
                        MiniBar(
                            fraction = if (outing.capPaise > 0) spent.toFloat() / outing.capPaise else 1f,
                            color = stateColor(spent, outing.capPaise),
                        )
                        Text(
                            if (left >= 0) "${rupees(spent)} spent · ${rupees(left)} left of ${rupees(outing.capPaise)}"
                            else "${rupees(spent)} spent · ${rupees(-left)} over the ${rupees(outing.capPaise)} cap",
                            fontSize = 15.sp,
                            color = if (left >= 0) look.secondary else MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        item(key = "hero") {
            HeroCard {
                val over = s.safeTodayPaise < 0
                TodayRing(
                    spent = s.spentTodayPaise,
                    allowance = s.todayAllowancePaise,
                    track = look.onHero.copy(alpha = 0.22f),
                    color = if (over) Color(0xFFFFD60A) else look.onHero,
                    modifier = Modifier.size(224.dp).align(Alignment.CenterHorizontally),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (over) "OVER TODAY BY" else "SAFE TO SPEND",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = look.onHero.copy(alpha = 0.8f),
                        )
                        Text(
                            rupees(if (over) -s.safeTodayPaise else s.safeTodayPaise),
                            fontSize = 52.sp,
                            fontWeight = FontWeight.Bold,
                            color = look.onHero,
                        )
                        Text(
                            "${rupees(s.spentTodayPaise)} of ${rupees(s.todayAllowancePaise)} used",
                            fontSize = 14.sp,
                            color = look.onHero.copy(alpha = 0.8f),
                        )
                    }
                }
                Text(
                    when {
                        over -> "Tomorrow onward drops to ${rupees(s.tomorrowAllowancePaise)} a day."
                        s.daysLeft > 1 -> "Leave it unspent and tomorrow rises to ${rupees(s.tomorrowAllowancePaise)}."
                        else -> "Last day of this cycle."
                    },
                    fontSize = 15.sp,
                    color = look.onHero,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
                if (ui.streak >= 2) {
                    Text(
                        "🔥 ${ui.streak} days in a row within your share",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = look.onHero.copy(alpha = 0.9f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
            }
        }

        item(key = "actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Scan & pay", Modifier.weight(1f), filled = true, onClick = onScan)
                if (ui.active == null) PillButton("Outing", Modifier.weight(1f), onClick = onStartOuting)
                PillButton("Top-up", Modifier.weight(1f), onClick = onTopUp)
            }
        }

        item(key = "pace") {
            GroupHeader("Daily money")
            Group {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${rupees(s.dailyLeftPaise)} left", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("Day ${s.dayNumber} of ${s.totalDays}", fontSize = 15.sp, color = look.secondary)
                    }
                    Spacer(Modifier.height(10.dp))
                    val ahead = s.bankedPaise >= 0
                    PaceBar(
                        usedFraction = if (s.dailyPoolPaise > 0) s.dailySpentPaise.toFloat() / s.dailyPoolPaise else 1f,
                        expectedFraction = s.dayNumber.toFloat() / s.totalDays,
                        color = if (ahead) Good else MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (ahead) "${rupees(s.bankedPaise)} banked ahead of an even pace. The tick marks today."
                        else "${rupees(-s.bankedPaise)} behind an even pace. The tick marks today.",
                        fontSize = 14.sp,
                        color = if (ahead) look.secondary else MaterialTheme.colorScheme.error,
                    )
                    s.runOutDate?.let {
                        Text(
                            "At this rate daily money runs out on ${it.short()}.",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        item(key = "buckets") {
            GroupHeader("Buckets")
            Group {
                BucketRow(Bucket.OUTING, s.outingLeftPaise, s.outingAllocPaise)
                if (s.fixedAllocPaise > 0) {
                    RowDivider()
                    BucketRow(Bucket.FIXED, s.fixedLeftPaise, s.fixedAllocPaise)
                }
                RowDivider()
                BucketRow(Bucket.BUFFER, s.bufferLeftPaise, s.bufferAllocPaise)
            }
        }

        if (ui.openSplits.isNotEmpty() || !listening || update != null) {
            item(key = "alerts") {
                Group {
                    if (update != null) {
                        NavRow(
                            title = "Update available",
                            detail = "Version ${update.versionName} is ready to install.",
                        ) { onOpen(Dest.SETTINGS) }
                        if (ui.openSplits.isNotEmpty() || !listening) RowDivider()
                    }
                    if (ui.openSplits.isNotEmpty()) {
                        NavRow(
                            title = "${rupees(ui.owedPaise)} owed to you",
                            detail = "${ui.openSplits.size} unpaid shares. Remind or settle.",
                        ) { onOpen(Dest.ACTIVITY) }
                    }
                    if (ui.openSplits.isNotEmpty() && !listening) RowDivider()
                    if (!listening) {
                        NavRow(
                            title = "Automatic capture is off",
                            detail = "Payments are not being logged by themselves.",
                            danger = true,
                        ) { onOpen(Dest.SETTINGS) }
                    }
                }
            }
        }

        if (ui.plannedStatus.any { !it.paid }) {
            item(key = "upcoming") { UpcomingGroup(ui, repo) }
        }

        val latest = ui.cycleTxns.take(5)
        item(key = "latest") {
            GroupHeader(if (latest.isEmpty()) "No spends yet this month" else "Latest")
            if (latest.isNotEmpty()) {
                Group {
                    latest.forEachIndexed { index, txn ->
                        if (index > 0) RowDivider(inset = 66)
                        TxnRow(txn, ui, onTxn)
                    }
                }
            }
        }
    }
}

@Composable
private fun BucketRow(bucket: Bucket, leftPaise: Long, allocPaise: Long) {
    val look = LocalLook.current
    val used = allocPaise - leftPaise
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BucketDot(bucket)
            Text(bucket.label, fontSize = 17.sp, modifier = Modifier.weight(1f))
            Text(
                "${rupees(leftPaise)} left",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (leftPaise < 0) MaterialTheme.colorScheme.error else look.label,
            )
            Text("of ${rupees(allocPaise)}", fontSize = 13.sp, color = look.secondary)
        }
        MiniBar(
            fraction = if (allocPaise > 0) used.toFloat() / allocPaise else 1f,
            color = if (leftPaise < 0) MaterialTheme.colorScheme.error else bucketColor(bucket),
        )
    }
}

@Composable
fun TxnRow(txn: Txn, ui: Ui, onClick: (Txn) -> Unit) {
    val look = LocalLook.current
    val time = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val topUp = txn.kind == Txn.KIND_TOPUP
    val split = ui.splitsOf(txn)
    val category = ui.categoryOf(txn)
    Row(
        Modifier.fillMaxWidth().clickable { onClick(txn) }.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (topUp) {
            Box(
                Modifier.size(38.dp).then(Modifier),
                contentAlignment = Alignment.Center,
            ) { Text("➕", fontSize = 18.sp) }
        } else {
            CategoryIcon(category)
        }
        Column(Modifier.weight(1f)) {
            Text(txn.label, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val details = buildList {
                add(if (topUp) "Added to budget" else "${category.label} · ${Bucket.of(txn.bucket).label}")
                add(time.format(Date(txn.timeMillis)))
                if (split.isNotEmpty()) add("split ${split.size + 1} ways")
            }
            Text(details.joinToString(" · "), fontSize = 13.sp, color = look.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                (if (topUp) "+" else "") + rupees(txn.sharePaise),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (topUp) Good else look.label,
            )
            if (txn.sharePaise != txn.amountPaise) {
                Text("of ${rupees(txn.amountPaise)}", fontSize = 12.sp, color = look.secondary)
            }
        }
    }
}

@Composable
fun ActivityScreen(ui: Ui, repo: Repo, onTxn: (Txn) -> Unit) {
    val look = LocalLook.current
    val context = LocalContext.current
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = screenPadding,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "title") { LargeTitle("Activity") }
        item(key = "search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search this month") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (used.size > 1) {
            item(key = "filters") {
                CategoryFilter(used, filter) { filter = it }
            }
        }

        if (ui.openSplits.isNotEmpty() && query.isBlank() && filter == null) {
            item(key = "owed") {
                GroupHeader("Owed to you · ${rupees(ui.owedPaise)}")
                Group {
                    ui.openSplits.forEachIndexed { index, split ->
                        if (index > 0) RowDivider()
                        val what = ui.txn(split.txnId)?.label ?: "a shared bill"
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("${split.person} · ${rupees(split.paise)}", fontSize = 17.sp)
                                Text(what, fontSize = 13.sp, color = look.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TextButton(onClick = {
                                shareText(context, reminderText(ui.profile, split.person, split.paise, what))
                            }) { Text("Remind") }
                            TextButton(onClick = { repo.setSettled(split, true) }) { Text("Paid", fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
            }
        }

        if (byDay.isEmpty()) {
            item(key = "empty") {
                GroupHeader(if (ui.cycleTxns.isEmpty()) "Nothing logged this month yet" else "Nothing matches")
            }
        }
        byDay.forEach { (date, list) ->
            item(key = "day-$date") {
                val total = list.filter { it.kind == Txn.KIND_SPEND }.sumOf { it.sharePaise }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)) {
                    Text(date.format(dayFormat).uppercase(), fontSize = 13.sp, color = look.secondary, modifier = Modifier.weight(1f))
                    Text(rupees(total), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = look.secondary)
                }
                Group {
                    list.forEachIndexed { index, txn ->
                        if (index > 0) RowDivider(inset = 66)
                        TxnRow(txn, ui, onTxn)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryFilter(used: List<Category>, selected: Category?, onSelect: (Category?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text("All") })
        used.forEach { category ->
            FilterChip(
                selected = selected == category,
                onClick = { onSelect(if (selected == category) null else category) },
                label = { Text("${category.emoji} ${category.label}") },
            )
        }
    }
}

@Composable
fun InsightsScreen(ui: Ui, onApplySplit: (Config) -> Unit) {
    val look = LocalLook.current
    val s = ui.snap
    val spendTxns = ui.cycleTxns.filter { it.kind == Txn.KIND_SPEND }
    val days = remember(ui.txns, ui.today) { BudgetEngine.dailyTotals(ui.txns.spends(), ui.today, 14) }
    val noSpendDays = (1..s.dayNumber).count { n ->
        val date = s.cycleStart.plusDays((n - 1).toLong())
        spendTxns.none { it.localDate() == date }
    }
    val byCategory = spendTxns.groupBy { ui.categoryOf(it) }
        .map { (category, list) -> category to list.sumOf { it.sharePaise } }
        .sortedByDescending { it.second }
    val total = s.spentTotalPaise.coerceAtLeast(1)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = screenPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { LargeTitle("Insights", "Day ${s.dayNumber} of ${s.totalDays}") }

        item { AskCard(ui) }
        if (ui.forecast != null) {
            item { ForecastCard(ui) }
        }

        item {
            GroupHeader("Where it went")
            PaceCard {
                if (byCategory.isEmpty()) {
                    Text("Nothing spent yet this month.", fontSize = 15.sp, color = look.secondary)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        Donut(
                            slices = byCategory.map { (category, paise) -> categoryColor(category) to paise.toFloat() },
                            modifier = Modifier.size(132.dp),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(rupees(s.spentTotalPaise), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Text("spent", fontSize = 12.sp, color = look.secondary)
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            byCategory.take(5).forEach { (category, paise) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(category.emoji, fontSize = 15.sp)
                                    Text(" ${category.label}", fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1)
                                    Text("${paise * 100 / total}%", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (byCategory.isNotEmpty()) {
            item {
                Group {
                    byCategory.forEachIndexed { index, (category, paise) ->
                        if (index > 0) RowDivider(inset = 66)
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CategoryIcon(category)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row {
                                    Text(category.label, fontSize = 17.sp, modifier = Modifier.weight(1f))
                                    Text(rupees(paise), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                }
                                MiniBar(paise.toFloat() / total, categoryColor(category))
                            }
                        }
                    }
                }
            }
        }

        if (ui.limits.isNotEmpty()) {
            item { LimitsCard(ui) }
        }
        if (ui.previousSpends.isNotEmpty()) {
            item { ReviewCard(ui, onApplySplit) }
        }

        item {
            GroupHeader("Last 14 days")
            PaceCard {
                DayBars(days, ui.normalDayPaise)
                Spacer(Modifier.height(8.dp))
                Text(
                    "The line is a normal day's share, ${rupees(ui.normalDayPaise)}. Red bars went over it.",
                    fontSize = 13.sp,
                    color = look.secondary,
                )
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Spent so far", rupees(s.spentTotalPaise), Modifier.weight(1f))
                Stat("Average a day", rupees(s.spentTotalPaise / s.dayNumber), Modifier.weight(1f))
                Stat("No-spend days", noSpendDays.toString(), Modifier.weight(1f))
            }
        }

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
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(
                                if (count > 1) "$name · $count times" else name,
                                fontSize = 17.sp,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(rupees(paise), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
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
                    finished.forEachIndexed { index, o ->
                        if (index > 0) RowDivider()
                        val spent = ui.outingSpent(o)
                        val date = Instant.ofEpochMilli(o.startMillis).atZone(ZoneId.systemDefault()).toLocalDate()
                        val daysOfPace = if (ui.normalDayPaise > 0) spent.toDouble() / ui.normalDayPaise else 0.0
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Row {
                                Text("${o.name} · ${date.short()}", fontSize = 17.sp, modifier = Modifier.weight(1f))
                                Text(
                                    rupees(spent),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (spent > o.capPaise) MaterialTheme.colorScheme.error else look.label,
                                )
                            }
                            Text(
                                "Cap ${rupees(o.capPaise)} · ${String.format(Locale.US, "%.1f", daysOfPace)} days of normal spending",
                                fontSize = 13.sp,
                                color = look.secondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    val look = LocalLook.current
    Surface(modifier = modifier, shape = RoundedCornerShape(16.dp), color = look.card, contentColor = look.label) {
        Column(Modifier.padding(14.dp)) {
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(label, fontSize = 12.sp, color = look.secondary)
        }
    }
}
