package com.rags.pace.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rags.pace.core.Config
import com.rags.pace.core.GPayImport
import com.rags.pace.core.UpdateInfo
import com.rags.pace.core.rupees
import com.rags.pace.data.Prefs
import com.rags.pace.data.Profile
import com.rags.pace.data.RawCapture
import com.rags.pace.data.Repo
import com.rags.pace.data.Updater
import com.rags.pace.data.filingScore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun Field(label: String, value: String, rupee: Boolean = true, number: Boolean = true, onChange: (String) -> Unit) {
    val prefix: (@Composable () -> Unit)? = if (rupee) {
        { Text("₹") }
    } else {
        null
    }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        prefix = prefix,
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Parses a rupee field where blank or zero is allowed. */
private fun paiseOrZero(text: String): Long? =
    if (text.isBlank()) 0L else text.trim().toBigDecimalOrNull()?.movePointRight(2)?.toLong()?.takeIf { it >= 0 }

/** A palette as it will look: ground, a line of ink, and the accent. */
@Composable
private fun LookSwatch(look: Look, selected: Boolean, onClick: () -> Unit) {
    val current = LocalLook.current
    Column(
        Modifier.width(92.dp).pressable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth().height(104.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(look.bg)
                .border(if (selected) 3.dp else 1.dp, if (selected) current.label else current.track, RoundedCornerShape(16.dp))
                .padding(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("92", fontFamily = Grotesk, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = look.label)
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(look.track)) {
                    Box(Modifier.fillMaxWidth(0.6f).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(look.tint))
                }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(look.tint, look.accent, look.third).forEach {
                        Box(Modifier.size(14.dp).clip(RoundedCornerShape(7.dp)).background(it))
                    }
                }
            }
        }
        Text(
            look.name,
            fontSize = 12.sp,
            maxLines = 1,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) current.label else current.secondary,
        )
    }
}

@Composable
fun SettingsScreen(
    ui: Ui,
    repo: Repo,
    look: Look,
    listening: Boolean,
    update: UpdateInfo?,
    baseline: Pair<Long, Long>?,
    onUpdate: (UpdateInfo?) -> Unit,
    style: TodayStyle,
    onStyle: (TodayStyle) -> Unit,
    onLook: (String) -> Unit,
    onBack: () -> Unit,
    onSave: (Config, Profile) -> Unit,
    onOpenLog: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val secondary = LocalLook.current.secondary
    val config = ui.config
    var budget by remember { mutableStateOf((config.budgetPaise / 100).toString()) }
    var daily by remember { mutableStateOf((config.dailyPaise / 100).toString()) }
    var outing by remember { mutableStateOf((config.outingPaise / 100).toString()) }
    var startDay by remember { mutableStateOf(config.cycleStartDay.toString()) }
    var upiId by remember { mutableStateOf(ui.profile.upiId) }
    var upiName by remember { mutableStateOf(ui.profile.name) }
    var importMessage by remember { mutableStateOf<String?>(null) }

    val b = toPaise(budget)
    val d = paiseOrZero(daily)
    val o = paiseOrZero(outing)
    val f: Long? = ui.planned.sumOf { it.paise }
    val day = startDay.trim().toIntOrNull()
    val draft = if (b != null && d != null && o != null && f != null && day != null) Config(b, d, o, f, day) else null
    val valid = draft != null && draft.valid

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull().orEmpty()
                }
                val entries = withContext(Dispatchers.Default) { GPayImport.parse(text) }
                importMessage = if (entries.isEmpty()) {
                    "No Google Pay payments were found in that file. Pick the file named My Activity from the Google Pay folder of your Takeout download."
                } else {
                    val result = repo.importGPay(entries)
                    "Read ${entries.size} entries. Added ${result.added}, of which ${result.incoming} were money coming in. " +
                        "Skipped ${result.duplicates} that were already logged."
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 132.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Box(Modifier.padding(top = 8.dp)) { RoundIcon(PaceIcons.Back, "Back", onBack) }
            LargeTitle("Settings")
        }

        item { UpdateSection(update, onUpdate) }

        item {
            GroupHeader("Today layout")
            Group {
                TodayStyle.entries.forEachIndexed { index, option ->
                    if (index > 0) RowDivider()
                    Row(
                        Modifier.fillMaxWidth().pressable { onStyle(option) }.padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(option.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(option.blurb, fontSize = 13.sp, color = secondary)
                        }
                        if (option == style) {
                            Icon(PaceIcons.Check, contentDescription = "Selected", tint = LocalLook.current.tintText, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
        }

        item {
            GroupHeader("Colours")
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Looks.forEach { option ->
                    LookSwatch(option, selected = option.id == look.id) { onLook(option.id) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(look.scheme + ". Any layout works with any colours.", fontSize = 13.sp, color = secondary)
        }

        item { GroupHeader("Monthly budget") }
        item { Field("Total for the month", budget) { budget = it } }
        item { Field("Daily living", daily) { daily = it } }
        item { Field("Outings", outing) { outing = it } }
        item {
            Text(
                when {
                    draft == null -> "Enter amounts in whole rupees."
                    !draft.valid && draft.cycleStartDay !in 1..28 -> "The start day must be between 1 and 28."
                    !draft.valid -> "Daily, Outings and planned costs add up to more than the total."
                    else -> "Buffer: ${rupees(draft.bufferPaise)}, whatever is left over. " +
                        "A normal day's share works out to about ${rupees(draft.dailyPaise / 30)}."
                },
                fontSize = 13.sp,
                color = if (draft != null && !draft.valid) MaterialTheme.colorScheme.error else secondary,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        item { Field("Month starts on day (1 to 28)", startDay, rupee = false) { startDay = it } }

        item { GroupHeader("For split requests") }
        item { Field("Your UPI ID (optional)", upiId, rupee = false, number = false) { upiId = it } }
        item {
            Field("Your name as friends know it (optional)", upiName, rupee = false, number = false) { upiName = it }
            Text(
                "If this is your full name, payments to and from it count as moving your own money, not as spending or money in.",
                fontSize = 13.sp, color = secondary, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
            )
        }
        item {
            Button(
                enabled = valid,
                onClick = { draft?.let { onSave(it, Profile(upiId.trim(), upiName.trim())) } },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) { Text("Save", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
        }

        item { PlannedSettings(ui, repo) }
        item { LimitSettings(ui, repo) }
        item { BalanceSettings(repo, baseline) }

        item {
            GroupHeader("Automatic capture")
            Group {
                NavRow(
                    title = "Notification access",
                    value = if (listening) "On" else "Off",
                    danger = !listening,
                ) { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                RowDivider()
                NavRow(title = "Capture log", onClick = onOpenLog)
            }
            Text(
                if (listening) "Pace reads payment notifications from Google Pay, Messages, Gmail and your bank app. " +
                    "Personal messages and emails are never stored."
                else "If Android says the setting is restricted, open App info for Pace, tap the three-dot menu, " +
                    "choose Allow restricted settings, then try again.",
                fontSize = 13.sp,
                color = secondary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
            )
        }

        item {
            GroupHeader("Automatic categories")
            val score = remember(ui.txns, ui.categories, ui.classifier) { filingScore(ui.txns, ui::guessOf) }
            Group {
                Text(
                    if (score.payments == 0) "Nothing to count yet."
                    else "Filed ${score.filed} of ${score.payments} payments without asking. You changed ${score.changed}.",
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
            Text(
                "Pace looks at your past choices, the shop's QR code, then the name. When it isn't sure it asks in the " +
                    "payment notification and remembers your answer. Counted from version 7.1. " +
                    "Shop names learned from OpenStreetMap, © OpenStreetMap contributors.",
                fontSize = 13.sp,
                color = secondary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
            )
        }

        item {
            val prefs = remember { Prefs.get(context) }
            var address by remember { mutableStateOf(prefs.gmailAccount.value) }
            Field("Only read Gmail for", address, rupee = false, number = false) {
                address = it
                prefs.setGmailAccount(it)
            }
            Text(
                "Type one Gmail address and mail for every other account on this phone is ignored. Leave it empty to read them all.",
                fontSize = 13.sp,
                color = secondary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
            )
        }

        item { PayAppSettings() }

        item {
            GroupHeader("Google Pay history")
            Group {
                NavRow(title = "Import from Google Takeout") {
                    picker.launch(arrayOf("text/html", "application/json", "text/plain", "*/*"))
                }
            }
            Text(
                "Google Pay has no live connection for other apps. To bring in past payments: open takeout.google.com, " +
                    "deselect all, select Google Pay, create the export, unzip it, then pick the My Activity file here. " +
                    "Payments already logged are skipped.",
                fontSize = 13.sp,
                color = secondary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
            )
        }

        item {
            GroupHeader("Your data")
            Group {
                NavRow(title = "Export as CSV") {
                    scope.launch { shareText(context, repo.exportCsv()) }
                }
            }
            Spacer(Modifier.height(10.dp))
            BackupRows(repo)
            Text(
                "Everything stays on this phone. There is no account and no server. Keep a backup file somewhere safe, such as Google Drive.",
                fontSize = 13.sp,
                color = secondary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
            )
        }
    }

    importMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { importMessage = null },
            title = { Text("Google Pay import") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { importMessage = null }) { Text("OK") } },
        )
    }
}

/** Which UPI app Scan and pay hands the payment to. */
@Composable
private fun PayAppSettings() {
    val context = LocalContext.current
    val prefs = remember { Prefs.get(context) }
    val current by prefs.payApp.collectAsState()
    var choosing by remember { mutableStateOf(false) }
    GroupHeader("Scan and pay")
    Group {
        NavRow(title = "Pay with", value = payAppOf(current).name) { choosing = true }
    }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("Pay with") },
            text = {
                Column {
                    PayApps.forEach { app ->
                        TextButton(onClick = { prefs.setPayApp(app.id); choosing = false }) {
                            Text(
                                app.name,
                                fontSize = 17.sp,
                                fontWeight = if (app.id == current) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = false }) { Text("Close") } },
        )
    }
}

/** Check for a newer build, download it and hand it to Android's installer. */
@Composable
private fun UpdateSection(update: UpdateInfo?, onUpdate: (UpdateInfo?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val look = LocalLook.current
    val installed = remember { Updater.installedName(context) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }

    GroupHeader("App")
    Group {
        NavRow(title = "Check for updates", value = "v$installed") {
            if (!busy) {
                busy = true
                status = "Checking…"
                scope.launch {
                    val result = Updater.check(context)
                    busy = false
                    if (result.isSuccess) {
                        onUpdate(result.getOrNull())
                        status = if (result.getOrNull() == null) "You have the latest version." else ""
                    } else {
                        status = "Could not check. Is the phone online?"
                    }
                }
            }
        }
        if (update != null) {
            RowDivider()
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Version ${update.versionName} is available", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                if (update.notes.isNotBlank()) Text(update.notes, fontSize = 14.sp, color = look.secondary)
                val fraction = progress
                if (fraction != null) {
                    MiniBar(if (fraction < 0f) 0.5f else fraction, look.tint)
                    Text(
                        if (fraction < 0f) "Downloading…" else "Downloading… ${(fraction * 100).toInt()}%",
                        fontSize = 13.sp,
                        color = look.secondary,
                    )
                } else {
                    PillButton("Download and install", Modifier.fillMaxWidth(), filled = true) {
                        progress = 0f
                        status = ""
                        scope.launch {
                            val result = Updater.download(context) { progress = it }
                            progress = null
                            val file = result.getOrNull()
                            if (file != null) {
                                runCatching { Updater.install(context, file) }
                                    .onFailure { status = "Could not open the installer." }
                            } else {
                                status = "Download failed. Check the connection and try again."
                            }
                        }
                    }
                }
            }
        }
    }
    if (status.isNotBlank()) {
        Text(status, fontSize = 13.sp, color = look.secondary, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))
    }
    Text(
        "Android asks you to confirm each install. The first time, it also asks you to allow Pace to install apps.",
        fontSize = 13.sp,
        color = look.secondary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
    )
}

@Composable
fun CaptureLog(repo: Repo, onBack: () -> Unit) {
    val context = LocalContext.current
    val look = LocalLook.current
    val captures by repo.captures.collectAsState(initial = emptyList())
    val timeFormat = remember { SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text(
                "‹ Settings",
                fontSize = 17.sp,
                color = look.tint,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(vertical = 8.dp, horizontal = 2.dp),
            )
            LargeTitle("Capture log")
            Text(
                "Every payment-like notification Pace saw, and what it did with it. Copy this and share it to improve the parsers.",
                fontSize = 13.sp,
                color = look.secondary,
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Copy all", filled = true) { if (captures.isNotEmpty()) copy(context, captures) }
                PillButton("Clear") { repo.clearCaptures() }
            }
        }
        if (captures.isEmpty()) item { GroupHeader("Nothing captured yet") }
        items(captures, key = { it.id }) { c ->
            Group {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "${timeFormat.format(Date(c.timeMillis))} · ${c.outcome}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = look.tint,
                    )
                    Text(c.pkg, fontSize = 12.sp, color = look.secondary)
                    if (c.title.isNotBlank()) Text(c.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(c.text, fontSize = 15.sp)
                }
            }
        }
    }
}

private fun copy(context: Context, captures: List<RawCapture>) {
    val text = captures.joinToString("\n\n") { "[${it.pkg}] (${it.outcome})\n${it.title}\n${it.text}" }
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Pace capture log", text))
}
