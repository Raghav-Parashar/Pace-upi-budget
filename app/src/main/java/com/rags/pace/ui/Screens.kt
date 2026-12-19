package com.rags.pace.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rags.pace.core.Bucket
import com.rags.pace.core.BudgetEngine
import com.rags.pace.core.rupees
import com.rags.pace.data.Repo
import com.rags.pace.data.Txn
import com.rags.pace.data.localDate
import com.rags.pace.data.spends
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale

private val listPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 176.dp)

@Composable
fun TodayScreen(
    ui: Ui,
    padding: PaddingValues,
    listening: Boolean,
    onStartOuting: () -> Unit,
    onEndOuting: () -> Unit,
    onTopUp: () -> Unit,
    onOpen: (Dest) -> Unit,
    onTxn: (Txn) -> Unit,
) {
    val s = ui.snap
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = listPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ui.active?.let { outing ->
            item(key = "outing") {
                val spent = ui.outingSpent(outing)
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Outing in progress", style = MaterialTheme.typography.labelLarge)
                                Text(outing.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            }
                            FilledTonalButton(onClick = onEndOuting) { Text("End") }
                        }
                        MiniBar(
                            fraction = if (outing.capPaise > 0) spent.toFloat() / outing.capPaise else 1f,
                            color = stateColor(spent, outing.capPaise),
                        )
                        val left = outing.capPaise - spent
                        Text(
                            if (left >= 0) "${rupees(spent)} spent · ${rupees(left)} left of ${rupees(outing.capPaise)}"
                            else "${rupees(spent)} spent · ${rupees(-left)} over the ${rupees(outing.capPaise)} cap",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }

        item(key = "hero") {
            PaceCard {
                val over = s.safeTodayPaise < 0
                TodayRing(
                    spent = s.spentTodayPaise,
                    allowance = s.todayAllowancePaise,
                    modifier = Modifier.size(220.dp).align(Alignment.CenterHorizontally),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (over) "over today by" else "safe to spend today",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            rupees(if (over) -s.safeTodayPaise else s.safeTodayPaise),
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "${rupees(s.spentTodayPaise)} of ${rupees(s.todayAllowancePaise)} used",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        over -> "Tomorrow onward drops to ${rupees(s.tomorrowAllowancePaise)} a day."
                        s.daysLeft > 1 -> "Leave it unspent and tomorrow rises to ${rupees(s.tomorrowAllowancePaise)}."
                        else -> "Last day of this cycle."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (ui.streak >= 2) {
                    Text(
                        "${ui.streak} days in a row within your share",
                        style = MaterialTheme.typography.labelLarge,
                        color = Good,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
            }
        }

        item(key = "pace") {
            PaceCard {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text("Daily money", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${rupees(s.dailyLeftPaise)} left",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text("day ${s.dayNumber} of ${s.totalDays}", style = MaterialTheme.typography.bodyMedium)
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
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (ahead) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                )
                s.runOutDate?.let {
                    Text(
                        "At this rate daily money runs out on ${it.short()}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        item(key = "buckets") {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BucketCard(Bucket.OUTING, s.outingLeftPaise, s.outingAllocPaise, Modifier.weight(1f).fillMaxHeight())
                if (s.fixedAllocPaise > 0) {
                    BucketCard(Bucket.FIXED, s.fixedLeftPaise, s.fixedAllocPaise, Modifier.weight(1f).fillMaxHeight())
                }
                BucketCard(Bucket.BUFFER, s.bufferLeftPaise, s.bufferAllocPaise, Modifier.weight(1f).fillMaxHeight())
            }
        }

        item(key = "actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (ui.active == null) {
                    FilledTonalButton(onClick = onStartOuting, modifier = Modifier.weight(1f)) { Text("Start an outing") }
                }
                OutlinedButton(onClick = onTopUp, modifier = Modifier.weight(1f)) { Text("Got extra money") }
            }
        }

        if (ui.openSplits.isNotEmpty()) {
            item(key = "owed") {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth().clickable { onOpen(Dest.ACTIVITY) },
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("${rupees(ui.owedPaise)} owed to you", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${ui.openSplits.size} unpaid shares. Tap to remind or settle.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }

        if (!listening) {
            item(key = "capture") {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth().clickable { onOpen(Dest.SETUP) },
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Automatic capture is off", style = MaterialTheme.typography.titleMedium)
                        Text("Payments are not being logged by themselves. Tap to turn it on.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        val latest = ui.cycleTxns.take(5)
        item(key = "latest-title") { SectionTitle(if (latest.isEmpty()) "No spends yet this month" else "Latest") }
        items(latest, key = { it.id }) { txn -> TxnRow(txn, ui, onTxn) }
    }
}

@Composable
fun TxnRow(txn: Txn, ui: Ui, onClick: (Txn) -> Unit) {
    val time = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val topUp = txn.kind == Txn.KIND_TOPUP
    val split = ui.splitsOf(txn)
    Row(
        Modifier.fillMaxWidth().clickable { onClick(txn) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BucketDot(Bucket.of(txn.bucket))
        Column(Modifier.weight(1f)) {
            Text(txn.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            val details = buildList {
                add(if (topUp) "Added to budget" else Bucket.of(txn.bucket).label)
                add(time.format(Date(txn.timeMillis)))
                if (split.isNotEmpty()) add("split ${split.size + 1} ways")
                if (txn.source != "manual") add("auto")
            }
            Text(
                details.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                (if (topUp) "+" else "") + rupees(txn.sharePaise),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (topUp) Good else MaterialTheme.colorScheme.onSurface,
            )
            if (txn.sharePaise != txn.amountPaise) {
                Text(
                    "of ${rupees(txn.amountPaise)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun ActivityScreen(ui: Ui, repo: Repo, padding: PaddingValues, onTxn: (Txn) -> Unit) {
    val context = LocalContext.current
    val dayFormat = remember { SimpleDateFormat("EEE d MMM", Locale.getDefault()) }
    val byDay = ui.cycleTxns.groupBy { it.localDate() }.toList().sortedByDescending { it.first }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = listPadding,
    ) {
        if (ui.openSplits.isNotEmpty()) {
            item(key = "owed-title") { SectionTitle("Owed to you · ${rupees(ui.owedPaise)}") }
            items(ui.openSplits, key = { "split-${it.id}" }) { split ->
                val what = ui.txn(split.txnId)?.label ?: "a shared bill"
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("${split.person} · ${rupees(split.paise)}", style = MaterialTheme.typography.bodyLarge)
                        Text(what, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = {
                        shareText(context, reminderText(ui.profile, split.person, split.paise, what))
                    }) { Text("Remind") }
                    FilledTonalButton(onClick = { repo.setSettled(split, true) }) { Text("Paid") }
                }
            }
            item(key = "owed-divider") { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
        }

        if (byDay.isEmpty()) {
            item(key = "empty") { SectionTitle("Nothing logged this month yet") }
        }
        byDay.forEach { (date, list) ->
            item(key = "day-$date") {
                val total = list.filter { it.kind == Txn.KIND_SPEND }.sumOf { it.sharePaise }
                val millis = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp)) {
                    Text(
                        dayFormat.format(Date(millis)),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    Text(rupees(total), style = MaterialTheme.typography.titleSmall)
                }
            }
            items(list, key = { it.id }) { txn -> TxnRow(txn, ui, onTxn) }
        }
    }
}

@Composable
fun InsightsScreen(ui: Ui, padding: PaddingValues) {
    val s = ui.snap
    val spendTxns = ui.cycleTxns.filter { it.kind == Txn.KIND_SPEND }
    val days = remember(ui.txns, ui.today) { BudgetEngine.dailyTotals(ui.txns.spends(), ui.today, 14) }
    val noSpendDays = (1..s.dayNumber).count { n ->
        val date = s.cycleStart.plusDays((n - 1).toLong())
        spendTxns.none { it.localDate() == date }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = listPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            PaceCard {
                Text("Last 14 days", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                DayBars(days, ui.normalDayPaise)
                Spacer(Modifier.height(8.dp))
                Text(
                    "The line is a normal day's share, ${rupees(ui.normalDayPaise)}. Red bars went over it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        item {
            PaceCard {
                Text("Where it went", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                val total = s.spentTotalPaise.coerceAtLeast(1)
                Bucket.entries.forEach { bucket ->
                    val spent = spendTxns.filter { Bucket.of(it.bucket) == bucket }.sumOf { it.sharePaise }
                    if (spent > 0) {
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(bucket.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Text("${rupees(spent)} · ${spent * 100 / total}%", style = MaterialTheme.typography.bodyLarge)
                        }
                        MiniBar(spent.toFloat() / total, bucketColor(bucket), Modifier.padding(top = 4.dp))
                    }
                }
                if (spendTxns.isEmpty()) Text("Nothing spent yet this month.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        val places = spendTxns.groupBy { it.label }
            .map { (name, list) -> Triple(name, list.sumOf { it.sharePaise }, list.size) }
            .sortedByDescending { it.second }
            .take(5)
        if (places.isNotEmpty()) {
            item {
                PaceCard {
                    Text("Biggest this month", style = MaterialTheme.typography.titleMedium)
                    places.forEach { (name, paise, count) ->
                        Row(Modifier.padding(top = 10.dp)) {
                            Text(
                                if (count > 1) "$name · $count times" else name,
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                            )
                            Text(rupees(paise), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        val finished = ui.outings.filter { it.endMillis != null }.take(6)
        if (finished.isNotEmpty()) {
            item {
                PaceCard {
                    Text("Outings", style = MaterialTheme.typography.titleMedium)
                    finished.forEach { o ->
                        val spent = ui.outingSpent(o)
                        val date = Instant.ofEpochMilli(o.startMillis).atZone(ZoneId.systemDefault()).toLocalDate()
                        val daysOfPace = if (ui.normalDayPaise > 0) spent.toDouble() / ui.normalDayPaise else 0.0
                        Column(Modifier.padding(top = 10.dp)) {
                            Row {
                                Text("${o.name} · ${date.short()}", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    rupees(spent),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (spent > o.capPaise) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            Text(
                                "Cap ${rupees(o.capPaise)} · ${String.format(Locale.US, "%.1f", daysOfPace)} days of normal spending",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    Surface(modifier = modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
