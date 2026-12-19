package com.rags.pace.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.room.Room
import com.rags.pace.core.Bucket
import com.rags.pace.core.BudgetEngine
import com.rags.pace.core.CaptureParser
import com.rags.pace.core.Config
import com.rags.pace.core.Snapshot
import com.rags.pace.core.Spend
import com.rags.pace.ui.Notifier
import com.rags.pace.widget.PaceWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Budget settings, kept in SharedPreferences. */
class Prefs private constructor(context: Context) {
    private val sp = context.getSharedPreferences("pace", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(
        Config(
            budgetPaise = sp.getLong("budget", 500_000),
            dailyPaise = sp.getLong("daily", 280_000),
            outingPaise = sp.getLong("outing", 150_000),
            cycleStartDay = sp.getInt("startDay", 1),
        )
    )
    val config: StateFlow<Config> = state

    fun save(c: Config) {
        sp.edit()
            .putLong("budget", c.budgetPaise)
            .putLong("daily", c.dailyPaise)
            .putLong("outing", c.outingPaise)
            .putInt("startDay", c.cycleStartDay)
            .apply()
        state.value = c
    }

    companion object {
        @Volatile private var instance: Prefs? = null
        fun get(context: Context): Prefs =
            instance ?: synchronized(this) {
                instance ?: Prefs(context.applicationContext).also { instance = it }
            }
    }
}

fun Txn.toSpend(): Spend = Spend(
    date = Instant.ofEpochMilli(timeMillis).atZone(ZoneId.systemDefault()).toLocalDate(),
    paise = amountPaise,
    bucket = Bucket.of(bucket),
)

class Repo private constructor(private val app: Context) {
    private val dao = Room.databaseBuilder(app, PaceDb::class.java, "pace.db").build().dao()
    private val prefs = Prefs.get(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val txns: Flow<List<Txn>> = dao.txns()
    val captures: Flow<List<RawCapture>> = dao.captures()

    fun snapshotOf(config: Config, txns: List<Txn>, today: LocalDate = LocalDate.now()): Snapshot =
        BudgetEngine.snapshot(config, txns.map { it.toSpend() }, today)

    suspend fun currentSnapshot(): Snapshot = snapshotOf(prefs.config.value, dao.allTxns())

    fun addManual(paise: Long, bucket: Bucket, note: String) = scope.launch {
        val txn = Txn(
            amountPaise = paise,
            bucket = bucket.name,
            note = note,
            timeMillis = System.currentTimeMillis(),
            source = "manual",
        )
        dao.insertTxn(txn)
        afterChange(txn)
    }

    fun setBucket(txn: Txn, bucket: Bucket) = scope.launch {
        dao.updateTxn(txn.copy(bucket = bucket.name))
        if (txn.payee.isNotBlank()) dao.rememberPayee(PayeeBucket(txn.payee.lowercase(), bucket.name))
        afterChange(null)
    }

    fun delete(txn: Txn) = scope.launch {
        dao.deleteTxn(txn)
        afterChange(null)
    }

    fun configChanged() = scope.launch { afterChange(null) }

    fun clearCaptures() = scope.launch { dao.clearCaptures() }

    /** Called by the notification listener for every notification from a watched app. */
    fun onCapture(pkg: String, kind: String, title: String, text: String, time: Long) = scope.launch {
        val full = "$title $text"
        val parsed = CaptureParser.parse(full)
        // Personal SMS and email are never stored: only text that reads like banking.
        val personalSource = kind == "sms" || kind == "email"
        if (personalSource && parsed == null && !CaptureParser.looksLikeBanking(full)) return@launch
        // Apps often re-post the same notification; keep one copy.
        if (dao.countCapture(pkg, text, time - 60_000) > 0) return@launch

        val outcome = when {
            parsed == null -> "not a payment"
            !parsed.isDebit -> "money in (not counted yet)"
            parsed.ref != null && dao.countByRef(parsed.ref) > 0 -> "duplicate (same reference)"
            dao.countSimilar(parsed.paise, time - DEDUPE_WINDOW, time + DEDUPE_WINDOW) > 0 ->
                "duplicate (same amount nearby)"
            else -> {
                val payee = parsed.payee.orEmpty()
                val bucket = dao.bucketFor(payee.lowercase()) ?: Bucket.DAILY.name
                val txn = Txn(
                    amountPaise = parsed.paise,
                    bucket = bucket,
                    payee = payee,
                    timeMillis = time,
                    source = kind,
                    ref = parsed.ref,
                )
                dao.insertTxn(txn)
                afterChange(txn)
                "added"
            }
        }
        dao.insertCapture(RawCapture(pkg = pkg, title = title, text = text, timeMillis = time, outcome = outcome))
    }

    private suspend fun afterChange(added: Txn?) {
        runCatching { PaceWidget().updateAll(app) }
        if (added != null) Notifier.paymentLogged(app, added, currentSnapshot())
    }

    companion object {
        private const val DEDUPE_WINDOW = 15 * 60_000L

        @Volatile private var instance: Repo? = null
        fun get(context: Context): Repo =
            instance ?: synchronized(this) {
                instance ?: Repo(context.applicationContext).also { instance = it }
            }
    }
}
