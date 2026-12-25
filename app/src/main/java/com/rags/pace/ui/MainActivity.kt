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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.rags.pace.core.BudgetEngine
import com.rags.pace.core.Bucket
import com.rags.pace.core.Category
import com.rags.pace.core.CategoryGuess
import com.rags.pace.core.Classifier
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
import com.rags.pace.data.decide
import com.rags.pace.data.localDate
import com.rags.pace.data.spends
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild
import dev.chrisbanes.haze.haze
import java.text.SimpleDateFormat
import java.time.LocalDate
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
    val classifier: Classifier,
) {
    val cycleTxns: List<Txn> =
        txns.filter { val d = it.localDate(); !d.isBefore(snap.cycleStart) && !d.isAfter(snap.cycleEnd) }
    val receivedPaise: Long = cycleTxns.filter { it.isIncome }.sumOf { it.amountPaise }
    val openSplits: List<Split> = splits.filter { it.settledMillis == null }
    val owedPaise: Long = openSplits.sumOf { it.paise }
    val streak: Int = BudgetEngine.streak(config, txns.spends(), today)
    val normalDayPaise: Long = config.dailyPaise / snap.totalDays

    fun outingSpent(o: Outing): Long = txns.filter { it.outingId == o.id }.sumOf { it.sharePaise }
    fun splitsOf(txn: Txn): List<Split> = splits.filter { it.txnId == txn.id }
    fun txn(id: Long): Txn? = txns.firstOrNull { it.id == id }

    fun guessOf(txn: Txn): CategoryGuess = classifier.decide(txn, categories)
    fun categoryOf(txn: Txn): Category = guessOf(txn).category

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

    fun isToday(txn: Txn): Boolean = txn.localDate() == today

    fun timeOf(txn: Txn): String =
        if (isToday(txn)) SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(txn.timeMillis))
        else SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(txn.timeMillis))

    /** Every day of the cycle for the ribbon and the calendar. Planned fixed costs are left out. */
    val days: List<DayStat> = (0 until snap.totalDays).map { n ->
        val date = snap.cycleStart.plusDays(n.toLong())
        val paise = cycleTxns
            .filter { it.kind == Txn.KIND_SPEND && it.bucket != Bucket.FIXED.name && it.localDate() == date }
            .sumOf { it.sharePaise }
        val kind = when {
            date.isAfter(today) -> DayKind.FUTURE
            date == today -> DayKind.TODAY
            paise == 0L -> DayKind.ZERO
            paise > normalDayPaise -> DayKind.OVER
            else -> DayKind.NORMAL
        }
        DayStat(date.dayOfMonth, paise, kind)
    }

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
    val classifier by repo.classifier.collectAsState()
    val baseline by prefs.baseline.collectAsState()
    val onboarded by prefs.onboarded.collectAsState()
    val look = lookOf(lookId)
    val styleName by prefs.todayStyle.collectAsState()
    val style = TodayStyle.of(styleName)

    val today = LocalDate.now()
    val ui = remember(txns, splits, outings, config, profile, today, categories, planned, limits, classifier) {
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
            classifier = classifier,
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

    BackHandler(enabled = dest != Dest.TODAY && !addRequest.value) {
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
        Box(Modifier.fillMaxSize().background(look.bg).haze(state = hazeState)) {
            // Default text colour for everything that is not inside a panel.
            CompositionLocalProvider(LocalContentColor provides look.label) {
                if (!onboarded) {
                    WelcomeScreen { chosen ->
                        prefs.save(chosen, profile)
                        prefs.setOnboarded()
                        repo.configChanged()
                    }
                } else {
                    // Tabs fade through one another; nothing slides sideways.
                    Crossfade(targetState = dest, animationSpec = tween(180), label = "tab", modifier = Modifier.fillMaxSize().statusBarsPadding()) { shown ->
                        when (shown) {
                            Dest.TODAY -> TodayScreen(
                                ui = ui,
                                style = style,
                                listening = listening,
                                update = update,
                                repo = repo,
                                onSettings = { dest = Dest.SETTINGS },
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
                                style = style,
                                onStyle = { prefs.setTodayStyle(it.name) },
                                onLook = {
                                    prefs.setLook(it)
                                    repo.configChanged() // redraws the widget in the new colours
                                },
                                onBack = { dest = Dest.TODAY },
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
        if (onboarded && dest != Dest.LOG && dest != Dest.SETTINGS) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                TabBar(
                    dest = dest,
                    hazeState = hazeState,
                    // On the Tank the button floats over the accent itself, so it takes the ink colour there.
                    onLiquid = dest == Dest.TODAY && style == TodayStyle.TANK,
                    onSelect = { dest = it },
                    onAdd = { addRequest.value = true },
                )
            }
        }

        // The keypad rises on a spring and drops away quickly.
        AnimatedVisibility(
            visible = addRequest.value,
            enter = slideInVertically(spring(dampingRatio = 0.82f, stiffness = 380f)) { it },
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200)),
        ) {
            AddScreen(ui = ui, repo = repo, onScan = { scan() }, onDone = { addRequest.value = false })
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

/**
 * The only glass in the app: a capsule of three tabs and a separate add button,
 * floating over whatever scrolls beneath them.
 */
@Composable
private fun TabBar(dest: Dest, hazeState: HazeState, onLiquid: Boolean, onSelect: (Dest) -> Unit, onAdd: () -> Unit) {
    val look = LocalLook.current
    val view = LocalView.current
    val style = HazeStyle(
        backgroundColor = look.card,
        tints = listOf(HazeTint(look.card.copy(alpha = 0.62f))),
        blurRadius = 24.dp,
        noiseFactor = 0.03f,
    )
    val edge = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = if (look.dark) 0.22f else 0.8f), Color.White.copy(alpha = if (look.dark) 0.04f else 0.3f))
    )
    Row(
        Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 12.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.height(64.dp).clip(RoundedCornerShape(32.dp)).hazeChild(state = hazeState, style = style)
                .border(1.dp, edge, RoundedCornerShape(32.dp)).padding(6.dp).animateContentSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TabItem("Today", PaceIcons.Today, dest == Dest.TODAY) { onSelect(Dest.TODAY) }
            TabItem("Activity", PaceIcons.List, dest == Dest.ACTIVITY) { onSelect(Dest.ACTIVITY) }
            TabItem("Insights", PaceIcons.Chart, dest == Dest.INSIGHTS) { onSelect(Dest.INSIGHTS) }
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(if (onLiquid) look.bg else look.tint).pressable(haptic = false) {
                Haptics.click(view)
                onAdd()
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(PaceIcons.Plus, contentDescription = "Add spend", tint = if (onLiquid) look.tint else look.onTint, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun TabItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val look = LocalLook.current
    Row(
        Modifier.height(52.dp).clip(RoundedCornerShape(26.dp))
            .background(if (selected) look.idle else Color.Transparent)
            .pressable(onClick = onClick)
            .padding(horizontal = if (selected) 18.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) look.label else look.soft, modifier = Modifier.size(22.dp))
        if (selected) Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = look.label)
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
