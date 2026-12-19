package com.rags.pace.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.rags.pace.core.BudgetEngine
import com.rags.pace.core.Config
import com.rags.pace.core.Snapshot
import com.rags.pace.core.UpiLink
import com.rags.pace.core.rupees
import com.rags.pace.data.Outing
import com.rags.pace.data.Prefs
import com.rags.pace.data.Profile
import com.rags.pace.data.Repo
import com.rags.pace.data.Split
import com.rags.pace.data.Txn
import com.rags.pace.data.localDate
import com.rags.pace.data.spends
import java.time.LocalDate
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
        BriefWorker.schedule(this)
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

enum class Dest(val title: String) {
    TODAY("Pace"),
    ACTIVITY("Activity"),
    INSIGHTS("Insights"),
    SETUP("Budget and setup"),
    LOG("Capture log"),
}

/** Everything the screens read, derived once per change. */
data class Ui(
    val config: Config,
    val profile: Profile,
    val txns: List<Txn>,
    val splits: List<Split>,
    val outings: List<Outing>,
    val active: Outing?,
    val snap: Snapshot,
    val today: LocalDate,
) {
    val cycleTxns: List<Txn> =
        txns.filter { val d = it.localDate(); !d.isBefore(snap.cycleStart) && !d.isAfter(snap.cycleEnd) }
    val openSplits: List<Split> = splits.filter { it.settledMillis == null }
    val owedPaise: Long = openSplits.sumOf { it.paise }
    val streak: Int = BudgetEngine.streak(config, txns.spends(), today)
    val normalDayPaise: Long = config.dailyPaise / snap.totalDays

    fun outingSpent(o: Outing): Long = txns.filter { it.outingId == o.id }.sumOf { it.sharePaise }
    fun splitsOf(txn: Txn): List<Split> = splits.filter { it.txnId == txn.id }
    fun txn(id: Long): Txn? = txns.firstOrNull { it.id == id }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App(repo: Repo, prefs: Prefs, addRequest: MutableState<Boolean>) {
    val context = LocalContext.current
    var dest by rememberSaveable { mutableStateOf(Dest.TODAY) }
    val txns by repo.txns.collectAsState(initial = emptyList())
    val splits by repo.splits.collectAsState(initial = emptyList())
    val outings by repo.outings.collectAsState(initial = emptyList())
    val config by prefs.config.collectAsState()
    val profile by prefs.profile.collectAsState()

    val today = LocalDate.now()
    val ui = remember(txns, splits, outings, config, profile, today) {
        Ui(
            config = config,
            profile = profile,
            txns = txns,
            splits = splits,
            outings = outings,
            active = outings.firstOrNull { it.endMillis == null },
            snap = repo.snapshotOf(config, txns, today),
            today = today,
        )
    }

    var detailId by remember { mutableStateOf<Long?>(null) }
    var startOuting by remember { mutableStateOf(false) }
    var topUp by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf<String?>(null) }
    var payLink by remember { mutableStateOf<UpiLink?>(null) }
    val isTab = dest == Dest.TODAY || dest == Dest.ACTIVITY || dest == Dest.INSIGHTS
    val listening = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    BackHandler(enabled = dest != Dest.TODAY) {
        dest = if (dest == Dest.LOG) Dest.SETUP else Dest.TODAY
    }

    fun endOuting() {
        ui.active?.let { o ->
            val spent = ui.outingSpent(o)
            val days = if (ui.normalDayPaise > 0) spent.toDouble() / ui.normalDayPaise else 0.0
            summary = "${o.name} cost ${rupees(spent)} against a cap of ${rupees(o.capPaise)}.\n\n" +
                "That equals ${String.format(Locale.US, "%.1f", days)} days of normal daily spending."
        }
        repo.endOuting()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(dest.title) },
                navigationIcon = {
                    if (!isTab) {
                        IconButton(onClick = { dest = if (dest == Dest.LOG) Dest.SETUP else Dest.TODAY }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    if (isTab) {
                        IconButton(onClick = { dest = Dest.SETUP }) {
                            Icon(Icons.Filled.Settings, contentDescription = "Budget and setup")
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (isTab) {
                NavigationBar {
                    NavigationBarItem(
                        selected = dest == Dest.TODAY,
                        onClick = { dest = Dest.TODAY },
                        icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                        label = { Text("Today") },
                    )
                    NavigationBarItem(
                        selected = dest == Dest.ACTIVITY,
                        onClick = { dest = Dest.ACTIVITY },
                        icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                        label = { Text("Activity") },
                    )
                    NavigationBarItem(
                        selected = dest == Dest.INSIGHTS,
                        onClick = { dest = Dest.INSIGHTS },
                        icon = { Icon(Icons.Filled.Info, contentDescription = null) },
                        label = { Text("Insights") },
                    )
                }
            }
        },
        floatingActionButton = {
            if (isTab) {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            scanUpiCode(
                                context = context,
                                onLink = { payLink = it },
                                onProblem = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() },
                            )
                        },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) { Text("Scan and pay") }
                    ExtendedFloatingActionButton(
                        onClick = { addRequest.value = true },
                        icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                        text = { Text("Add spend") },
                    )
                }
            }
        },
    ) { padding ->
        when (dest) {
            Dest.TODAY -> TodayScreen(
                ui = ui,
                padding = padding,
                listening = listening,
                onStartOuting = { startOuting = true },
                onEndOuting = { endOuting() },
                onTopUp = { topUp = true },
                onOpen = { dest = it },
                onTxn = { detailId = it.id },
            )
            Dest.ACTIVITY -> ActivityScreen(ui, repo, padding) { detailId = it.id }
            Dest.INSIGHTS -> InsightsScreen(ui, padding)
            Dest.SETUP -> SetupScreen(
                ui = ui,
                repo = repo,
                padding = padding,
                listening = listening,
                onSave = { c, p ->
                    prefs.save(c, p)
                    repo.configChanged()
                    dest = Dest.TODAY
                },
                onOpenLog = { dest = Dest.LOG },
            )
            Dest.LOG -> CaptureLog(repo, padding)
        }
    }

    if (addRequest.value) {
        AddSheet(ui = ui, repo = repo, onDone = { addRequest.value = false })
    }
    payLink?.let { link ->
        PaySheet(link, ui, repo) { payLink = null }
    }
    val detail = detailId?.let { ui.txn(it) }
    if (detail != null) {
        TxnSheet(detail, ui, repo) { detailId = null }
    }
    if (startOuting) {
        StartOutingDialog(ui, onDismiss = { startOuting = false }) { name, cap ->
            repo.startOuting(name, cap)
            startOuting = false
        }
    }
    if (topUp) {
        TopUpDialog(onDismiss = { topUp = false }) { paise ->
            repo.addTopUp(paise, "Top-up")
            topUp = false
        }
    }
    summary?.let { text ->
        AlertDialog(
            onDismissRequest = { summary = null },
            title = { Text("Outing ended") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { summary = null }) { Text("OK") } },
        )
    }
}

fun toPaise(text: String): Long? =
    text.trim().toBigDecimalOrNull()?.movePointRight(2)?.toLong()?.takeIf { it > 0 }

/** Rupees for an editable field: "433" or "216.50". */
fun plainRupees(paise: Long): String =
    if (paise % 100 == 0L) (paise / 100).toString() else String.format(Locale.US, "%.2f", paise / 100.0)

fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, "Send with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Message asking a friend for their share, with a UPI link when the user's UPI ID is set. */
fun reminderText(profile: Profile, person: String, paise: Long, what: String): String {
    val amount = String.format(Locale.US, "%.2f", paise / 100.0)
    val base = "Hi $person, your share for $what is ₹$amount."
    if (profile.upiId.isBlank()) return base
    val link = "upi://pay?pa=${Uri.encode(profile.upiId)}&pn=${Uri.encode(profile.name.ifBlank { "Pace" })}" +
        "&am=$amount&cu=INR&tn=${Uri.encode(what)}"
    return "$base Pay to ${profile.upiId} on any UPI app.\n$link"
}
