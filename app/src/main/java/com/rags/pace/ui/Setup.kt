package com.rags.pace.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rags.pace.core.Config
import com.rags.pace.core.rupees
import com.rags.pace.data.Profile
import com.rags.pace.data.RawCapture
import com.rags.pace.data.Repo
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        prefix = { Text("₹") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Parses a rupee field where blank or zero is allowed. */
private fun paiseOrZero(text: String): Long? =
    if (text.isBlank()) 0L else text.trim().toBigDecimalOrNull()?.movePointRight(2)?.toLong()?.takeIf { it >= 0 }

@Composable
fun SetupScreen(
    ui: Ui,
    repo: Repo,
    padding: PaddingValues,
    listening: Boolean,
    onSave: (Config, Profile) -> Unit,
    onOpenLog: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config = ui.config
    var budget by remember { mutableStateOf((config.budgetPaise / 100).toString()) }
    var daily by remember { mutableStateOf((config.dailyPaise / 100).toString()) }
    var outing by remember { mutableStateOf((config.outingPaise / 100).toString()) }
    var fixed by remember { mutableStateOf(if (config.fixedPaise > 0) (config.fixedPaise / 100).toString() else "") }
    var startDay by remember { mutableStateOf(config.cycleStartDay.toString()) }
    var upiId by remember { mutableStateOf(ui.profile.upiId) }
    var upiName by remember { mutableStateOf(ui.profile.name) }

    val b = toPaise(budget)
    val d = paiseOrZero(daily)
    val o = paiseOrZero(outing)
    val f = paiseOrZero(fixed)
    val day = startDay.trim().toIntOrNull()
    val draft = if (b != null && d != null && o != null && f != null && day != null) Config(b, d, o, f, day) else null
    val valid = draft != null && draft.valid

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SectionTitle("Monthly budget") }
        item { NumberField("Total for the month", budget) { budget = it } }
        item { NumberField("Daily living", daily) { daily = it } }
        item { NumberField("Outings", outing) { outing = it } }
        item { NumberField("Fixed costs: recharge, subscriptions (optional)", fixed) { fixed = it } }
        item {
            Text(
                when {
                    draft == null -> "Enter amounts in whole rupees."
                    !draft.valid && draft.cycleStartDay !in 1..28 -> "The start day must be between 1 and 28."
                    !draft.valid -> "Daily, Outings and Fixed add up to more than the total."
                    else -> "Buffer: ${rupees(draft.bufferPaise)}, whatever is left over. " +
                        "A normal day's share works out to about ${rupees(draft.dailyPaise / 30)}."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (draft != null && !draft.valid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            OutlinedTextField(
                value = startDay,
                onValueChange = { startDay = it },
                label = { Text("Month starts on day (1 to 28)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item { SectionTitle("For split requests") }
        item {
            OutlinedTextField(
                value = upiId,
                onValueChange = { upiId = it },
                label = { Text("Your UPI ID (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            OutlinedTextField(
                value = upiName,
                onValueChange = { upiName = it },
                label = { Text("Your name as friends know it (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Button(
                enabled = valid,
                onClick = { draft?.let { onSave(it, Profile(upiId.trim(), upiName.trim())) } },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save") }
        }

        item { HorizontalDivider() }
        item { SectionTitle("Automatic capture") }
        item {
            Text(
                if (listening) "On. Pace reads payment notifications from Google Pay, Messages, Gmail and your bank app. " +
                    "Personal messages and emails are never stored."
                else "Off. Turn on notification access so Pace can log payments by itself. " +
                    "If Android says the setting is restricted, open App info for Pace, tap the " +
                    "three-dot menu, choose Allow restricted settings, then try again.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }) { Text("Notification access") }
                OutlinedButton(onClick = onOpenLog) { Text("Capture log") }
            }
        }

        item { HorizontalDivider() }
        item { SectionTitle("Your data") }
        item {
            Text(
                "Everything stays on this phone. Export a copy as a spreadsheet-friendly CSV whenever you like.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        item {
            OutlinedButton(onClick = {
                scope.launch { shareText(context, repo.exportCsv()) }
            }) { Text("Export CSV") }
        }
    }
}

@Composable
fun CaptureLog(repo: Repo, padding: PaddingValues) {
    val context = LocalContext.current
    val captures by repo.captures.collectAsState(initial = emptyList())
    val timeFormat = remember { SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(
                "Every payment-like notification Pace saw, and what it did with it. " +
                    "Copy this and share it to improve the parsers.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = captures.isNotEmpty(), onClick = { copy(context, captures) }) { Text("Copy all") }
                TextButton(enabled = captures.isNotEmpty(), onClick = { repo.clearCaptures() }) { Text("Clear") }
            }
        }
        if (captures.isEmpty()) item { Text("Nothing captured yet.") }
        items(captures, key = { it.id }) { c ->
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "${timeFormat.format(Date(c.timeMillis))} · ${c.outcome}",
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(c.pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (c.title.isNotBlank()) Text(c.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(c.text, style = MaterialTheme.typography.bodyMedium)
            }
            HorizontalDivider()
        }
    }
}

private fun copy(context: Context, captures: List<RawCapture>) {
    val text = captures.joinToString("\n\n") { "[${it.pkg}] (${it.outcome})\n${it.title}\n${it.text}" }
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Pace capture log", text))
}
