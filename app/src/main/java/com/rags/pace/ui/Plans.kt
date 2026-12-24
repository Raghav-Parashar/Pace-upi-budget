package com.rags.pace.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rags.pace.core.Bucket
import com.rags.pace.core.Category
import com.rags.pace.core.Config
import com.rags.pace.core.Planned
import com.rags.pace.core.Plans
import com.rags.pace.core.rupees
import com.rags.pace.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

/** One-field dialog for a rupee amount. With [allowEmpty], a blank field saves as "none". */
@Composable
fun AmountDialog(
    title: String,
    message: String,
    initial: String,
    allowEmpty: Boolean,
    confirm: String = "Save",
    onDismiss: () -> Unit,
    onSave: (Long?) -> Unit,
) {
    var amount by remember { mutableStateOf(initial) }
    val paise = toPaise(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(message, fontSize = 14.sp)
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Amount") },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = paise != null || (allowEmpty && amount.isBlank()),
                onClick = { onSave(paise) },
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Today: planned costs that are still unpaid this cycle. */
@Composable
fun UpcomingGroup(ui: Ui, repo: Repo) {
    val look = LocalLook.current
    val unpaid = ui.plannedStatus.filter { !it.paid }
    GroupHeader("Upcoming costs")
    Group {
        unpaid.forEachIndexed { index, status ->
            if (index > 0) RowDivider()
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${status.item.name} · ${rupees(status.item.paise)}", fontSize = 17.sp)
                    val late = status.daysUntil < 0
                    Text(
                        when {
                            late -> "Was due ${status.due.short()}"
                            status.daysUntil == 0L -> "Due today"
                            status.daysUntil == 1L -> "Due tomorrow"
                            else -> "Due ${status.due.short()}, in ${status.daysUntil} days"
                        },
                        fontSize = 13.sp,
                        color = if (late || status.daysUntil <= 1) look.warn else look.secondary,
                    )
                }
                Text(
                    "Paid", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = look.label,
                    modifier = Modifier.pressable { repo.markPlannedPaid(status.item) }.padding(horizontal = 12.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/** Settings: the list of planned costs. Their total becomes the Fixed bucket. */
@Composable
fun PlannedSettings(ui: Ui, repo: Repo) {
    val look = LocalLook.current
    var adding by remember { mutableStateOf(false) }
    GroupHeader("Planned costs")
    Group {
        ui.planned.forEachIndexed { index, item ->
            if (index > 0) RowDivider()
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, fontSize = 17.sp)
                    Text("${rupees(item.paise)} on day ${item.day}", fontSize = 13.sp, color = look.secondary)
                }
                TextButton(onClick = { repo.setPlanned(ui.planned - item) }) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (ui.planned.isNotEmpty()) RowDivider()
        NavRow(title = "Add a planned cost") { adding = true }
    }
    Text(
        "Costs you know are coming, such as a recharge or a subscription. Pace sets the money aside so it never " +
            "inflates the daily number, and reminds you the day before.",
        fontSize = 13.sp,
        color = look.secondary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
    )

    if (adding) {
        var name by remember { mutableStateOf("") }
        var amount by remember { mutableStateOf("") }
        var day by remember { mutableStateOf("") }
        val paise = toPaise(amount)
        val dayNumber = day.trim().toIntOrNull()?.takeIf { it in 1..31 }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Planned cost") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Amount") },
                        prefix = { Text("₹") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    OutlinedTextField(
                        value = day,
                        onValueChange = { day = it },
                        label = { Text("Day of the month (1 to 31)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && paise != null && dayNumber != null,
                    onClick = {
                        if (paise != null && dayNumber != null) {
                            repo.setPlanned(ui.planned + Planned(name.trim(), paise, dayNumber))
                        }
                        adding = false
                    },
                ) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
        )
    }
}

/** Settings: an optional monthly limit for each category. */
@Composable
fun LimitSettings(ui: Ui, repo: Repo) {
    val look = LocalLook.current
    var editing by remember { mutableStateOf<Category?>(null) }
    GroupHeader("Category limits")
    Group {
        val categories = Category.entries.filter { it != Category.OTHER }
        categories.forEachIndexed { index, category ->
            if (index > 0) RowDivider()
            val limit = ui.limits[category.name]
            NavRow(
                title = category.label,
                value = if (limit != null) rupees(limit) else "No limit",
            ) { editing = category }
        }
    }
    Text(
        "A limit does not block anything. Pace warns you in the payment notification once a category passes 80%.",
        fontSize = 13.sp,
        color = look.secondary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
    )
    editing?.let { category ->
        AmountDialog(
            title = "${category.label} limit",
            message = "Most you want to spend on ${category.label.lowercase()} in a month. Leave it empty for no limit.",
            initial = ui.limits[category.name]?.let { plainRupees(it) }.orEmpty(),
            allowEmpty = true,
            onDismiss = { editing = null },
            onSave = { repo.setLimit(category.name, it); editing = null },
        )
    }
}

/** Settings: compare the real bank balance with what Pace expects, to catch missed payments. */
@Composable
fun BalanceSettings(repo: Repo, baseline: Pair<Long, Long>?) {
    val look = LocalLook.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var gap by remember { mutableStateOf<Long?>(null) }
    val since = baseline?.second?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().short() }

    GroupHeader("Balance check")
    Group {
        NavRow(
            title = if (baseline == null) "Set starting balance" else "Check my balance",
            value = since?.let { "since $it" },
        ) { asking = true }
    }
    Text(
        "Type what your bank shows. Pace compares it with what it logged since the last check and tells you if any " +
            "payment slipped past.",
        fontSize = 13.sp,
        color = look.secondary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
    )

    if (asking) {
        AmountDialog(
            title = if (baseline == null) "Starting balance" else "Balance right now",
            message = if (baseline == null) "This becomes the starting point for the next check."
            else "Open your bank app and type the balance it shows.",
            initial = "",
            allowEmpty = false,
            confirm = if (baseline == null) "Save" else "Check",
            onDismiss = { asking = false },
            onSave = { paise ->
                asking = false
                if (paise != null) {
                    scope.launch {
                        val result = repo.balanceGap(paise)
                        repo.setBaseline(paise)
                        gap = result
                    }
                }
            },
        )
    }
    gap?.let { value ->
        val missing = value >= 100
        val extra = value <= -100
        AlertDialog(
            onDismissRequest = { gap = null },
            title = { Text(if (missing) "${rupees(value)} unaccounted for" else if (extra) "${rupees(-value)} more than expected" else "Everything matches") },
            text = {
                Text(
                    when {
                        missing -> "That much left your account without Pace seeing it. Add it as a spend so the budget stays true?"
                        extra -> "Money came in that Pace did not see. If it was a top-up, add it from Today."
                        else -> "Pace has seen every payment since the last check."
                    }
                )
            },
            confirmButton = {
                if (missing) {
                    TextButton(onClick = {
                        repo.addSpend(value, Bucket.DAILY, "Untracked spending", emptyList())
                        gap = null
                    }) { Text("Add it") }
                } else {
                    TextButton(onClick = { gap = null }) { Text("OK") }
                }
            },
            dismissButton = { if (missing) TextButton(onClick = { gap = null }) { Text("Ignore") } },
        )
    }
}

/** Settings: save everything to a file, or replace everything from one. */
@Composable
fun BackupRows(repo: Repo) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var restoreText by remember { mutableStateOf<String?>(null) }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = repo.backupJson()
                        context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) } ?: error("No file")
                    }.isSuccess
                }
                Toast.makeText(context, if (ok) "Backup saved" else "Could not save the backup", Toast.LENGTH_LONG).show()
            }
        }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                restoreText = withContext(Dispatchers.IO) {
                    runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
                } ?: ""
            }
        }
    }

    Group {
        NavRow(title = "Save a backup file") { saver.launch("pace-backup.json") }
        RowDivider()
        NavRow(title = "Restore from a backup") { opener.launch(arrayOf("application/json", "text/plain", "*/*")) }
    }

    restoreText?.let { text ->
        AlertDialog(
            onDismissRequest = { restoreText = null },
            title = { Text("Replace everything?") },
            text = { Text("Restoring removes what is in Pace now and puts the backup in its place. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    restoreText = null
                    scope.launch {
                        val result = repo.restoreJson(text)
                        Toast.makeText(
                            context,
                            result.fold({ "Restored $it entries" }, { "That file is not a Pace backup. Nothing was changed." }),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }) { Text("Restore", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { restoreText = null }) { Text("Cancel") } },
        )
    }
}

/** Insights: how each limited category is doing this cycle. */
@Composable
fun LimitsCard(ui: Ui) {
    val look = LocalLook.current
    GroupHeader("Category limits")
    Group {
        val rows = Category.entries.filter { ui.limits[it.name] != null }
        rows.forEachIndexed { index, category ->
            if (index > 0) RowDivider(inset = 66)
            val limit = ui.limits[category.name] ?: 0L
            val spent = ui.spentIn(category)
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CategoryIcon(category)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row {
                        Text(category.label, fontSize = 17.sp, modifier = Modifier.weight(1f))
                        Text(
                            "${rupees(spent)} of ${rupees(limit)}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (spent > limit) MaterialTheme.colorScheme.error else look.label,
                        )
                    }
                    MiniBar(if (limit > 0) spent.toFloat() / limit else 1f, stateColor(spent, limit))
                }
            }
        }
    }
}

/** Insights: what the last cycle actually cost, and a split for this one based on it. */
@Composable
fun ReviewCard(ui: Ui, onApply: (Config) -> Unit) {
    val look = LocalLook.current
    val previous = ui.previousSpends
    val total = previous.sumOf { it.paise }
    val daily = previous.filter { it.bucket == Bucket.DAILY }.sumOf { it.paise }
    val outing = previous.filter { it.bucket == Bucket.OUTING }.sumOf { it.paise }
    val suggestion = remember(ui.config, previous) { Plans.suggest(ui.config, previous) }

    GroupHeader("Last cycle")
    PaceCard {
        Text("${rupees(total)} spent", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "Daily ${rupees(daily)} · Outings ${rupees(outing)} · Other ${rupees(total - daily - outing)}",
            fontSize = 14.sp,
            color = look.secondary,
        )
        if (suggestion != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Based on that, a split that matches how you really spend: Daily ${rupees(suggestion.dailyPaise)}, " +
                    "Outings ${rupees(suggestion.outingPaise)}, Buffer ${rupees(suggestion.bufferPaise)}.",
                fontSize = 15.sp,
            )
            Spacer(Modifier.height(10.dp))
            PillButton("Use this split", filled = true) { onApply(suggestion) }
        } else if (previous.size < 8) {
            Text("A suggested split appears once a cycle has at least 8 entries.", fontSize = 13.sp, color = look.secondary)
        } else {
            Text("Your current split already matches how you spend.", fontSize = 13.sp, color = look.secondary)
        }
    }
}
