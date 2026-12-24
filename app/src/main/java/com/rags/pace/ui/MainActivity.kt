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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.rags.pace.core.BudgetEngine
import com.rags.pace.core.Bucket
import com.rags.pace.core.Category
import com.rags.pace.core.Planned
import com.rags.pace.core.PlannedStatus
import com.rags.pace.core.Plans
import com.rags.pace.core.Spend
import com.rags.pace.core.Config
import com.rags.pace.core.Forecast
import com.rags.pace.core.Smart
import com.rags.pace.core.Snapshot
import com.rags.pace.core.UpdateInfo
import com.rags.pace.core.UpiLink
import com.rags.pace.core.rupees
import com.rags.pace.data.Outing
import com.rags.pace.data.Prefs
import com.rags.pace.data.Profile
import com.rags.pace.data.Repo
import com.rags.pace.data.Split
import com.rags.pace.data.Txn
import com.rags.pace.data.Updater
import com.rags.pace.data.categoryFor
import com.rags.pace.data.localDate
import com.rags.pace.data.spends
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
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
        setContent { App(Repo.get(this), Prefs.get(this), addRequest) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_ADD, false)) addRequest.value = true
    }

    companion object {
        const val EXTRA_ADD = "add"
    }
}

enum class Dest { TODAY, ACTIVITY, INSIGHTS, SETTINGS, LOG }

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
    val categories: Map<String, String>,
    val planned: List<Planned>,
    val limits: Map<String, Long>,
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

    fun categoryOf(txn: Txn): Category = categoryFor(txn, categories)

    /** Planned costs for this cycle, with whether each has been paid. */
    val plannedStatus: List<PlannedStatus> = Plans.status(
        planned,
        cycleTxns.filter { it.kind == Txn.KIND_SPEND && it.bucket == Bucket.FIXED.name }.map { it.label.lowercase() }.toSet(),
        snap.cycleStart, snap.cycleEnd, today,
    )

    /** Spends of the cycle before this one, for the review. */
    val previousSpends: List<Spend> = txns.spends().filter {
        !it.date.isBefore(snap.cycleStart.minusMonths(1)) && it.date.isBefore(snap.cycleStart)
    }

    /** Daily-bucket spending on each day of the cycle so far, then the projected range. */
    val forecast: Forecast? = Smart.forecast(
        snap.dailyLeftPaise,
        snap.daysLeft - 1,
        (0 until snap.dayNumber).map { n ->
            val date = snap.cycleStart.plusDays(n.toLong())
            cycleTxns.filter { it.kind == Txn.KIND_SPEND && it.bucket == Bucket.DAILY.name && it.localDate() == date }
                .sumOf { it.sharePaise }
        },
    )

    fun spentIn(category: Category): Long =
        cycleTxns.filter { it.kind == Txn.KIND_SPEND && categoryOf(it) == category }.sumOf { it.sharePaise }
}

@Composable
private fun App(repo: Repo, prefs: Prefs, addRequest: MutableState<Boolean>) {
    val context = LocalContext.current
    var dest by rememberSaveable { mutableStateOf(Dest.TODAY) }
    val txns by repo.txns.collectAsState(initial = emptyList())
    val splits by repo.splits.collectAsState(initial = emptyList())
    val outings by repo.outings.collectAsState(initial = emptyList())
    val config by prefs.config.collectAsState()
    val profile by prefs.profile.collectAsState()
    val lookId by prefs.look.collectAsState()
    val categories by prefs.categories.collectAsState()
    val planned by prefs.planned.collectAsState()
    val limits by prefs.limits.collectAsState()
    val baseline by prefs.baseline.collectAsState()
    val onboarded by prefs.onboarded.collectAsState()
    val look = lookOf(lookId)

    val today = LocalDate.now()
    val ui = remember(txns, splits, outings, config, profile, today, categories, planned, limits) {
        Ui(
            config = config,
            profile = profile,
            txns = txns,
            splits = splits,
            outings = outings,
            active = outings.firstOrNull { it.endMillis == null },
            snap = repo.snapshotOf(config, txns, today),
            today = today,
            categories = categories,
            planned = planned,
            limits = limits,
        )
    }

    var detailId by remember { mutableStateOf<Long?>(null) }
    var startOuting by remember { mutableStateOf(false) }
    var topUp by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf<String?>(null) }
    var payLink by remember { mutableStateOf<UpiLink?>(null) }
    var update by remember { mutableStateOf<UpdateInfo?>(null) }

    // One small request per app start. Offline simply means no answer.
    LaunchedEffect(Unit) { update = Updater.check(context).getOrNull() }
    val listening = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    val hazeState = remember { HazeState() }

    BackHandler(enabled = dest != Dest.TODAY) {
        dest = if (dest == Dest.LOG) Dest.SETTINGS else Dest.TODAY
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

    fun scan() {
        scanUpiCode(
            context = context,
            onLink = { payLink = it },
            onProblem = { Toast.makeText(context, it, Toast.LENGTH_LONG).show() },
        )
    }

    PaceTheme(look) {
        Box(Modifier.fillMaxSize().hazeSource(state = hazeState)) {
            Backdrop(look)
            // Default text colour for everything that is not inside a card.
            CompositionLocalProvider(LocalContentColor provides look.label) {
                if (!onboarded) {
                    WelcomeScreen { chosen ->
                        prefs.save(chosen, profile)
                        prefs.setOnboarded()
                        repo.configChanged()
                    }
                } else {
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    when (dest) {
                        Dest.TODAY -> TodayScreen(
                            ui = ui,
                            listening = listening,
                            update = update,
                            repo = repo,
                            onScan = { scan() },
                            onStartOuting = { startOuting = true },
                            onEndOuting = { endOuting() },
                            onTopUp = { topUp = true },
                            onOpen = { dest = it },
                            onTxn = { detailId = it.id },
                        )
                        Dest.ACTIVITY -> ActivityScreen(ui, repo) { detailId = it.id }
                        Dest.INSIGHTS -> InsightsScreen(ui) { suggested ->
                            prefs.save(suggested, profile)
                            repo.configChanged()
                            Toast.makeText(context, "Split updated", Toast.LENGTH_SHORT).show()
                        }
                        Dest.SETTINGS -> SettingsScreen(
                            ui = ui,
                            repo = repo,
                            look = look,
                            listening = listening,
                            update = update,
                            baseline = baseline,
                            onUpdate = { update = it },
                            onLook = {
                                prefs.setLook(it)
                                repo.configChanged() // redraws the widget in the new look
                            },
                            onSave = { c, p ->
                                prefs.save(c, p)
                                repo.configChanged()
                                Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
                            },
                            onOpenLog = { dest = Dest.LOG },
                        )
                        Dest.LOG -> CaptureLog(repo) { dest = Dest.SETTINGS }
                    }
                    }
                }
            }
        }
        if (onboarded && dest != Dest.LOG) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                TabBar(dest = dest, hazeState = hazeState, onSelect = { dest = it }, onAdd = { addRequest.value = true })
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
}

/** A floating glass capsule: whatever scrolls beneath it shows through, blurred. */
@Composable
private fun TabBar(dest: Dest, hazeState: HazeState, onSelect: (Dest) -> Unit, onAdd: () -> Unit) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(34.dp)
    val style = HazeStyle(
        backgroundColor = look.sheet,
        tints = listOf(HazeTint(look.sheet.copy(alpha = if (look.glass) 0.38f else 0.78f))),
        blurRadius = 26.dp,
        noiseFactor = 0.03f,
    )
    Row(
        Modifier
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            .fillMaxWidth()
            .height(66.dp)
            .clip(shape)
            .hazeEffect(state = hazeState, style = style)
            .border(
                1.dp,
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (look.dark) 0.34f else 0.9f),
                        Color.White.copy(alpha = if (look.dark) 0.06f else 0.4f),
                    )
                ),
                shape,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabItem("Today", Icons.Filled.Home, dest == Dest.TODAY, Modifier.weight(1f)) { onSelect(Dest.TODAY) }
        TabItem("Activity", Icons.AutoMirrored.Filled.List, dest == Dest.ACTIVITY, Modifier.weight(1f)) { onSelect(Dest.ACTIVITY) }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(look.tint).clickable(onClick = onAdd),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add spend", tint = look.onTint)
            }
        }
        TabItem("Insights", Icons.Filled.Info, dest == Dest.INSIGHTS, Modifier.weight(1f)) { onSelect(Dest.INSIGHTS) }
        TabItem("Settings", Icons.Filled.Settings, dest == Dest.SETTINGS, Modifier.weight(1f)) { onSelect(Dest.SETTINGS) }
    }
}

@Composable
private fun TabItem(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    val color = if (selected) look.tint else look.secondary
    Column(
        modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = color)
        Text(label, fontSize = 10.sp, color = color)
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
