package com.rags.pace.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.rags.pace.core.Bucket
import com.rags.pace.core.Config
import com.rags.pace.core.Snapshot
import com.rags.pace.core.rupees
import com.rags.pace.data.Prefs
import com.rags.pace.data.RawCapture
import com.rags.pace.data.Repo
import com.rags.pace.data.Txn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val addRequest = mutableStateOf(false)
    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        addRequest.value = intent?.getBooleanExtra(EXTRA_ADD, false) == true
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            PaceTheme { App(Repo.get(this), Prefs.get(this), addRequest) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_ADD, false)) addRequest.value = true
    }

    companion object {
        const val EXTRA_ADD = "add"
    }
}

@Composable
private fun PaceTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(context)
        Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

private enum class Screen { HOME, SETTINGS, CAPTURES }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App(repo: Repo, prefs: Prefs, addRequest: MutableState<Boolean>) {
    var screen by remember { mutableStateOf(Screen.HOME) }
    val txns by repo.txns.collectAsState(initial = emptyList())
    val config by prefs.config.collectAsState()
    var editing by remember { mutableStateOf<Txn?>(null) }

    BackHandler(enabled = screen != Screen.HOME) { screen = Screen.HOME }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (screen) {
                            Screen.HOME -> "Pace"
                            Screen.SETTINGS -> "Budget and setup"
                            Screen.CAPTURES -> "Capture log"
                        }
                    )
                },
                actions = {
                    if (screen == Screen.HOME) {
                        TextButton(onClick = { screen = Screen.CAPTURES }) { Text("Log") }
                        TextButton(onClick = { screen = Screen.SETTINGS }) { Text("Setup") }
                    } else {
                        TextButton(onClick = { screen = Screen.HOME }) { Text("Back") }
                    }
                },
            )
        },
        floatingActionButton = {
            if (screen == Screen.HOME) {
                ExtendedFloatingActionButton(onClick = { addRequest.value = true }) { Text("Add spend") }
            }
        },
    ) { padding ->
        when (screen) {
            Screen.HOME -> Home(repo.snapshotOf(config, txns), txns, padding) { editing = it }
            Screen.SETTINGS -> SetupScreen(config, padding) {
                prefs.save(it)
                repo.configChanged()
                screen = Screen.HOME
            }
            Screen.CAPTURES -> CaptureLog(repo, padding)
        }
    }

    if (addRequest.value) {
        AddDialog(
            onDismiss = { addRequest.value = false },
            onAdd = { paise, bucket, note ->
                repo.addManual(paise, bucket, note)
                addRequest.value = false
            },
        )
    }
    editing?.let { txn ->
        EditDialog(
            txn = txn,
            onDismiss = { editing = null },
            onBucket = { repo.setBucket(txn, it); editing = null },
            onDelete = { repo.delete(txn); editing = null },
        )
    }
}

@Composable
private fun Home(s: Snapshot, txns: List<Txn>, padding: PaddingValues, onEdit: (Txn) -> Unit) {
    val timeFormat = remember { SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()) }
    val inCycle = txns.filter {
        val date = java.time.Instant.ofEpochMilli(it.timeMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        !date.isBefore(s.cycleStart) && !date.isAfter(s.cycleEnd)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    val over = s.safeTodayPaise < 0
                    Text(
                        if (over) "Over today by" else "Safe to spend today",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        rupees(if (over) -s.safeTodayPaise else s.safeTodayPaise),
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        if (over) "From tomorrow: ${rupees(s.tomorrowAllowancePaise)} a day"
                        else "Today's share is ${rupees(s.todayAllowancePaise)}, spent ${rupees(s.spentTodayPaise)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "${rupees(s.monthLeftPaise)} left for ${s.daysLeft} days",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    s.runOutDate?.let {
                        Text(
                            "At this pace the money runs out on ${it.dayOfMonth} " +
                                it.month.name.lowercase().replaceFirstChar { c -> c.uppercase() },
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BucketCard("Daily", s.dailyLeftPaise, Modifier.weight(1f))
                BucketCard("Outing", s.outingLeftPaise, Modifier.weight(1f))
                BucketCard("Buffer", s.bufferLeftPaise, Modifier.weight(1f))
            }
        }
        item {
            Text(
                if (inCycle.isEmpty()) "No spends yet this month" else "This month",
                style = MaterialTheme.typography.titleSmall,
            )
        }
        items(inCycle, key = { it.id }) { txn ->
            Column(Modifier.fillMaxWidth().clickable { onEdit(txn) }.padding(vertical = 6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        txn.payee.ifBlank { txn.note }.ifBlank { "Spend" },
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(rupees(txn.amountPaise), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "${Bucket.of(txn.bucket).label} · ${timeFormat.format(Date(txn.timeMillis))} · ${txn.source}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun BucketCard(name: String, leftPaise: Long, modifier: Modifier) {
    Card(modifier = modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(name, style = MaterialTheme.typography.labelMedium)
            Text(
                rupees(leftPaise),
                style = MaterialTheme.typography.titleMedium,
                color = if (leftPaise < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Text("left", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun BucketChips(selected: Bucket, onSelect: (Bucket) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Bucket.entries.forEach { bucket ->
            FilterChip(
                selected = bucket == selected,
                onClick = { onSelect(bucket) },
                label = { Text(bucket.label) },
            )
        }
    }
}

private fun toPaise(text: String): Long? =
    text.trim().toBigDecimalOrNull()?.movePointRight(2)?.toLong()?.takeIf { it > 0 }

@Composable
private fun AddDialog(onDismiss: () -> Unit, onAdd: (Long, Bucket, String) -> Unit) {
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var bucket by remember { mutableStateOf(Bucket.DAILY) }
    val paise = toPaise(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add spend") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Amount in ₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                BucketChips(bucket) { bucket = it }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("What for (optional)") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = paise != null, onClick = { paise?.let { onAdd(it, bucket, note.trim()) } }) {
                Text("Add")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun EditDialog(txn: Txn, onDismiss: () -> Unit, onBucket: (Bucket) -> Unit, onDelete: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${rupees(txn.amountPaise)} · ${txn.payee.ifBlank { txn.note }.ifBlank { "Spend" }}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Move to a bucket. Pace remembers the choice for this payee.")
                BucketChips(Bucket.of(txn.bucket), onBucket)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = onDelete) { Text("Delete") } },
    )
}

@Composable
private fun SetupScreen(config: Config, padding: PaddingValues, onSave: (Config) -> Unit) {
    val context = LocalContext.current
    var budget by remember { mutableStateOf((config.budgetPaise / 100).toString()) }
    var daily by remember { mutableStateOf((config.dailyPaise / 100).toString()) }
    var outing by remember { mutableStateOf((config.outingPaise / 100).toString()) }
    var startDay by remember { mutableStateOf(config.cycleStartDay.toString()) }

    val b = toPaise(budget)
    val d = toPaise(daily)
    val o = toPaise(outing)
    val day = startDay.trim().toIntOrNull()?.takeIf { it in 1..28 }
    val valid = b != null && d != null && o != null && day != null && d + o <= b
    val listening = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(padding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { NumberField("Monthly budget in ₹", budget) { budget = it } }
        item { NumberField("Daily living in ₹", daily) { daily = it } }
        item { NumberField("Outings in ₹", outing) { outing = it } }
        item {
            Text(
                if (b != null && d != null && o != null && d + o <= b) "Buffer: ${rupees(b - d - o)} (whatever is left over)"
                else "Daily plus Outings must not exceed the budget",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        item { NumberField("Month starts on day (1 to 28)", startDay) { startDay = it } }
        item {
            Button(
                enabled = valid,
                onClick = { onSave(Config(b!!, d!!, o!!, day!!)) },
            ) { Text("Save") }
        }
        item { HorizontalDivider() }
        item {
            Text("Automatic capture", style = MaterialTheme.typography.titleMedium)
            Text(
                if (listening) "On. Pace reads payment notifications from Google Pay, Messages, Gmail and your bank app."
                else "Off. Turn on notification access so Pace can log payments by itself. " +
                    "If Android says the setting is restricted, open App info for Pace, tap the " +
                    "three-dot menu, choose Allow restricted settings, then try again.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        item {
            OutlinedButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }) { Text("Open notification access") }
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CaptureLog(repo: Repo, padding: PaddingValues) {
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
