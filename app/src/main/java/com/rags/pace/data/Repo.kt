package com.rags.pace.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.room.Room
import com.rags.pace.core.Bucket
import com.rags.pace.core.BudgetEngine
import com.rags.pace.core.CaptureParser
import com.rags.pace.core.Config
import com.rags.pace.core.Credit
import com.rags.pace.core.GPayEntry
import com.rags.pace.core.Impact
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Where friends should send their share. Optional. */
data class Profile(val upiId: String = "", val name: String = "")

/** Budget settings and profile, kept in SharedPreferences. */
class Prefs private constructor(context: Context) {
    private val sp = context.getSharedPreferences("pace", Context.MODE_PRIVATE)
    private val configState = MutableStateFlow(
        Config(
            budgetPaise = sp.getLong("budget", 500_000),
            dailyPaise = sp.getLong("daily", 280_000),
            outingPaise = sp.getLong("outing", 150_000),
            fixedPaise = sp.getLong("fixed", 0),
            cycleStartDay = sp.getInt("startDay", 1),
        )
    )
    private val profileState = MutableStateFlow(
        Profile(sp.getString("upiId", "").orEmpty(), sp.getString("upiName", "").orEmpty())
    )
    private val lookState = MutableStateFlow(sp.getString("look", "classic").orEmpty())
    private val categoryState = MutableStateFlow(
        sp.getStringSet("categories", emptySet()).orEmpty()
            .mapNotNull { line -> line.split('|', limit = 2).takeIf { it.size == 2 }?.let { it[1] to it[0] } }
            .toMap()
    )
    val config: StateFlow<Config> = configState
    val profile: StateFlow<Profile> = profileState

    /** Id of the selected colour look. */
    val look: StateFlow<String> = lookState

    /** The user's own category choices, keyed by lower-cased payee or note. */
    val categories: StateFlow<Map<String, String>> = categoryState

    fun setLook(id: String) {
        sp.edit().putString("look", id).apply()
        lookState.value = id
    }

    fun setCategory(label: String, category: String) {
        val updated = categoryState.value + (label.lowercase() to category)
        sp.edit().putStringSet("categories", updated.map { (key, value) -> "$value|$key" }.toSet()).apply()
        categoryState.value = updated
    }

    fun save(c: Config, p: Profile) {
        sp.edit()
            .putLong("budget", c.budgetPaise)
            .putLong("daily", c.dailyPaise)
            .putLong("outing", c.outingPaise)
            .putLong("fixed", c.fixedPaise)
            .putInt("startDay", c.cycleStartDay)
            .putString("upiId", p.upiId)
            .putString("upiName", p.name)
            .apply()
        configState.value = c
        profileState.value = p
    }

    companion object {
        @Volatile private var instance: Prefs? = null
        fun get(context: Context): Prefs =
            instance ?: synchronized(this) {
                instance ?: Prefs(context.applicationContext).also { instance = it }
            }
    }
}

fun Txn.localDate(): LocalDate =
    Instant.ofEpochMilli(timeMillis).atZone(ZoneId.systemDefault()).toLocalDate()

fun List<Txn>.spends(): List<Spend> =
    filter { it.kind == Txn.KIND_SPEND }.map { Spend(it.localDate(), it.sharePaise, Bucket.of(it.bucket)) }

fun List<Txn>.credits(): List<Credit> =
    filter { it.kind == Txn.KIND_TOPUP }.map { Credit(it.localDate(), it.amountPaise) }

data class ImportResult(val added: Int, val duplicates: Int, val incoming: Int)

/** What the home-screen widget needs in one read. */
data class WidgetState(val snapshot: Snapshot, val outing: Outing?, val outingSpentPaise: Long)

class Repo private constructor(private val app: Context) {
    private val dao = Room.databaseBuilder(app, PaceDb::class.java, "pace.db")
        .fallbackToDestructiveMigration()
        .build()
        .dao()
    private val prefs = Prefs.get(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val txns: Flow<List<Txn>> = dao.txns()
    val splits: Flow<List<Split>> = dao.splits()
    val outings: Flow<List<Outing>> = dao.outings()
    val activeOuting: Flow<Outing?> = dao.outings().map { list -> list.firstOrNull { it.endMillis == null } }
    val captures: Flow<List<RawCapture>> = dao.captures()

    fun snapshotOf(config: Config, txns: List<Txn>, today: LocalDate = LocalDate.now()): Snapshot =
        BudgetEngine.snapshot(config, txns.spends(), today, txns.credits())

    fun impactOf(config: Config, txns: List<Txn>, paise: Long, bucket: Bucket): Impact =
        BudgetEngine.impact(config, txns.spends(), LocalDate.now(), txns.credits(), paise, bucket)

    suspend fun currentSnapshot(): Snapshot = snapshotOf(prefs.config.value, dao.allTxns())

    suspend fun widgetState(): WidgetState {
        val all = dao.allTxns()
        val outing = dao.activeOuting()
        return WidgetState(
            snapshot = snapshotOf(prefs.config.value, all),
            outing = outing,
            outingSpentPaise = outing?.let { o -> all.filter { it.outingId == o.id }.sumOf { it.sharePaise } } ?: 0L,
        )
    }

    /**
     * Logs a spend entered by hand. [people] are the friends the bill is split with;
     * the bill is divided equally and only the user's share counts against the budget.
     */
    fun addSpend(
        paise: Long,
        bucket: Bucket,
        note: String,
        people: List<String>,
        payee: String = "",
        payeeKey: String = "",
        source: String = "manual",
        ref: String? = null,
    ) = scope.launch {
        val outing = dao.activeOuting()
        val txn = Txn(
            amountPaise = paise,
            sharePaise = paise,
            bucket = bucket.name,
            payee = payee,
            note = note,
            timeMillis = System.currentTimeMillis(),
            source = source,
            ref = ref,
            outingId = outing?.id?.takeIf { bucket == Bucket.OUTING },
        )
        if (payeeKey.isNotBlank()) dao.rememberPayee(PayeeBucket(payeeKey.lowercase(), bucket.name))
        val saved = txn.copy(id = dao.insertTxn(txn))
        val result = if (people.isEmpty()) saved else applySplit(saved, people)
        afterChange(result)
    }

    fun split(txn: Txn, people: List<String>) = scope.launch {
        applySplit(txn, people)
        afterChange(null)
    }

    private suspend fun applySplit(txn: Txn, people: List<String>): Txn {
        dao.deleteSplitsFor(txn.id)
        if (people.isEmpty()) {
            val whole = txn.copy(sharePaise = txn.amountPaise)
            dao.updateTxn(whole)
            return whole
        }
        val each = txn.amountPaise / (people.size + 1)
        people.forEach { dao.insertSplit(Split(txnId = txn.id, person = it, paise = each)) }
        // Any rounding remainder stays with the user.
        val mine = txn.copy(sharePaise = txn.amountPaise - each * people.size)
        dao.updateTxn(mine)
        return mine
    }

    /** The bucket last used for this payee, if it has been paid before. */
    suspend fun rememberedBucket(payeeKey: String): Bucket? =
        dao.bucketFor(payeeKey.lowercase())?.let { Bucket.of(it) }

    /** Changes the amount or note of an entry. The amount of a split bill is fixed until the split is removed. */
    fun edit(txn: Txn, paise: Long, note: String) = scope.launch {
        val hasSplit = dao.splitsFor(txn.id).isNotEmpty()
        dao.updateTxn(
            if (hasSplit) txn.copy(note = note)
            else txn.copy(amountPaise = paise, sharePaise = paise, note = note)
        )
        afterChange(null)
    }

    /** Sets one friend's share to an exact amount; the user's own share absorbs the difference. */
    fun setSplitAmount(split: Split, paise: Long) = scope.launch {
        val txn = dao.txnById(split.txnId) ?: return@launch
        val others = dao.splitsFor(txn.id).filter { it.id != split.id }.sumOf { it.paise }
        if (paise <= 0 || paise + others > txn.amountPaise) return@launch
        dao.updateSplit(split.copy(paise = paise))
        dao.updateTxn(txn.copy(sharePaise = txn.amountPaise - others - paise))
        afterChange(null)
    }

    fun setSettled(split: Split, settled: Boolean) = scope.launch {
        dao.updateSplit(split.copy(settledMillis = if (settled) System.currentTimeMillis() else null))
    }

    fun setBucket(txn: Txn, bucket: Bucket) = scope.launch { moveToBucket(txn, bucket) }

    fun setBucketById(id: Long, bucket: Bucket) = scope.launch {
        dao.txnById(id)?.let { moveToBucket(it, bucket) }
    }

    private suspend fun moveToBucket(txn: Txn, bucket: Bucket) {
        val outing = dao.activeOuting()
        dao.updateTxn(
            txn.copy(
                bucket = bucket.name,
                outingId = if (bucket == Bucket.OUTING) txn.outingId ?: outing?.id else null,
            )
        )
        if (txn.payee.isNotBlank()) dao.rememberPayee(PayeeBucket(txn.payee.lowercase(), bucket.name))
        afterChange(null)
    }

    fun delete(txn: Txn) = scope.launch {
        dao.deleteSplitsFor(txn.id)
        dao.deleteTxn(txn)
        afterChange(null)
    }

    fun addTopUp(paise: Long, note: String) = scope.launch {
        dao.insertTxn(
            Txn(
                amountPaise = paise,
                sharePaise = paise,
                bucket = Bucket.BUFFER.name,
                note = note,
                timeMillis = System.currentTimeMillis(),
                source = "manual",
                kind = Txn.KIND_TOPUP,
            )
        )
        afterChange(null)
    }

    fun startOuting(name: String, capPaise: Long) = scope.launch {
        dao.activeOuting()?.let { dao.updateOuting(it.copy(endMillis = System.currentTimeMillis())) }
        dao.insertOuting(Outing(name = name, capPaise = capPaise, startMillis = System.currentTimeMillis()))
        afterChange(null)
    }

    fun endOuting() = scope.launch {
        dao.activeOuting()?.let { dao.updateOuting(it.copy(endMillis = System.currentTimeMillis())) }
        Notifier.cancelOuting(app)
        afterChange(null)
    }

    fun configChanged() = scope.launch { afterChange(null) }

    fun setCategory(txn: Txn, category: String) = prefs.setCategory(txn.label, category)

    /**
     * Adds payments from a Google Pay history export. Anything already logged within a few
     * minutes at the same amount is skipped, so importing twice is harmless.
     */
    suspend fun importGPay(entries: List<GPayEntry>): ImportResult = withContext(Dispatchers.IO) {
        var added = 0
        var duplicates = 0
        var incoming = 0
        entries.forEach { e ->
            if (!e.isDebit) {
                incoming++
                return@forEach
            }
            val zone = if (e.utc) ZoneOffset.UTC else ZoneId.systemDefault()
            val millis = e.time.atZone(zone).toInstant().toEpochMilli()
            if (dao.countSimilar(e.paise, millis - IMPORT_WINDOW, millis + IMPORT_WINDOW) > 0) {
                duplicates++
                return@forEach
            }
            dao.insertTxn(
                Txn(
                    amountPaise = e.paise,
                    sharePaise = e.paise,
                    bucket = dao.bucketFor(e.payee.lowercase()) ?: Bucket.DAILY.name,
                    payee = e.payee,
                    timeMillis = millis,
                    source = "gpay_import",
                )
            )
            added++
        }
        afterChange(null)
        ImportResult(added, duplicates, incoming)
    }

    fun clearCaptures() = scope.launch { dao.clearCaptures() }

    suspend fun exportCsv(): String {
        val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        fun clean(s: String) = "\"" + s.replace("\"", "'") + "\""
        return buildString {
            appendLine("time,kind,amount,my_share,bucket,payee,note,source")
            dao.allTxns().forEach { t ->
                val at = Instant.ofEpochMilli(t.timeMillis).atZone(ZoneId.systemDefault()).format(time)
                appendLine(
                    listOf(
                        at, t.kind, t.amountPaise / 100.0, t.sharePaise / 100.0,
                        t.bucket, clean(t.payee), clean(t.note), t.source,
                    ).joinToString(",")
                )
            }
        }
    }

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
            !parsed.isDebit -> {
                val owed = dao.openSplitByAmount(parsed.paise)
                if (owed != null) {
                    dao.updateSplit(owed.copy(settledMillis = time))
                    "settled ${owed.person}'s share"
                } else {
                    Notifier.moneyIn(app, parsed.paise)
                    "money in (asked whether it is a top-up)"
                }
            }
            parsed.ref != null && dao.countByRef(parsed.ref) > 0 -> "duplicate (same reference)"
            dao.countSimilar(parsed.paise, time - DEDUPE_WINDOW, time + DEDUPE_WINDOW) > 0 ->
                "duplicate (same amount nearby)"
            else -> {
                val payee = parsed.payee.orEmpty()
                val outing = dao.activeOuting()
                val bucket = when {
                    outing != null -> Bucket.OUTING.name
                    else -> dao.bucketFor(payee.lowercase()) ?: Bucket.DAILY.name
                }
                val txn = Txn(
                    amountPaise = parsed.paise,
                    sharePaise = parsed.paise,
                    bucket = bucket,
                    payee = payee,
                    timeMillis = time,
                    source = kind,
                    ref = parsed.ref,
                    outingId = outing?.id,
                )
                afterChange(txn.copy(id = dao.insertTxn(txn)))
                "added to ${Bucket.of(bucket).label}"
            }
        }
        dao.insertCapture(RawCapture(pkg = pkg, title = title, text = text, timeMillis = time, outcome = outcome))
    }

    private suspend fun afterChange(added: Txn?) {
        runCatching { PaceWidget().updateAll(app) }
        val state = widgetState()
        if (added != null) Notifier.paymentLogged(app, added, state)
        if (state.outing != null) Notifier.outing(app, state.outing, state.outingSpentPaise)
    }

    companion object {
        private const val DEDUPE_WINDOW = 15 * 60_000L
        private const val IMPORT_WINDOW = 5 * 60_000L

        @Volatile private var instance: Repo? = null
        fun get(context: Context): Repo =
            instance ?: synchronized(this) {
                instance ?: Repo(context.applicationContext).also { instance = it }
            }
    }
}
