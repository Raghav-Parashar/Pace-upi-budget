package com.rags.pace.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.room.Room
import com.rags.pace.core.Bucket
import com.rags.pace.core.BudgetEngine
import com.rags.pace.core.CaptureParser
import com.rags.pace.core.Category
import com.rags.pace.core.CategoryGuess
import com.rags.pace.core.CategorySource
import com.rags.pace.core.Classifier
import com.rags.pace.core.PayeeModel
import com.rags.pace.core.Planned
import com.rags.pace.core.Plans
import com.rags.pace.core.Smart
import com.rags.pace.core.rupees
import com.rags.pace.core.Config
import com.rags.pace.core.Credit
import com.rags.pace.core.GPayEntry
import com.rags.pace.core.Impact
import com.rags.pace.core.OwnAccounts
import com.rags.pace.core.ParsedPayment
import com.rags.pace.core.Snapshot
import com.rags.pace.core.Spend
import com.rags.pace.ui.Notifier
import com.rags.pace.widget.PaceWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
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
    private val todayState = MutableStateFlow(sp.getString("today", "TANK").orEmpty())
    private val categoryState = MutableStateFlow(
        sp.getStringSet("categories", emptySet()).orEmpty()
            .mapNotNull { line -> line.split('|', limit = 2).takeIf { it.size == 2 }?.let { it[1] to it[0] } }
            .toMap()
    )
    private val plannedState = MutableStateFlow(readPlanned())
    private val limitState = MutableStateFlow(
        sp.getStringSet("limits", emptySet()).orEmpty()
            .mapNotNull { line -> line.split('|', limit = 2).takeIf { it.size == 2 }?.let { p -> p[1].toLongOrNull()?.let { p[0] to it } } }
            .toMap()
    )
    private val baselineState = MutableStateFlow(
        sp.getLong("balTime", 0L).takeIf { it > 0 }?.let { sp.getLong("balPaise", 0L) to it }
    )
    val config: StateFlow<Config> = configState
    val profile: StateFlow<Profile> = profileState

    /** Known costs that come every cycle. Their total is the Fixed bucket. */
    val planned: StateFlow<List<Planned>> = plannedState

    /** Optional monthly limit per category name, in paise. */
    val limits: StateFlow<Map<String, Long>> = limitState

    /** Bank balance and the time it was entered, for the balance check. */
    val baseline: StateFlow<Pair<Long, Long>?> = baselineState

    private fun readPlanned(): List<Planned> {
        val saved = runCatching {
            val array = JSONArray(sp.getString("planned", "[]"))
            (0 until array.length()).map {
                val o = array.getJSONObject(it)
                Planned(o.getString("name"), o.getLong("paise"), o.getInt("day"))
            }
        }.getOrDefault(emptyList())
        // A Fixed amount typed in an older version becomes one planned cost.
        val oldFixed = sp.getLong("fixed", 0)
        return if (saved.isEmpty() && oldFixed > 0 && !sp.contains("planned")) listOf(Planned("Fixed costs", oldFixed, 1)) else saved
    }

    fun setPlanned(list: List<Planned>) {
        val array = JSONArray()
        list.forEach { array.put(JSONObject().put("name", it.name).put("paise", it.paise).put("day", it.day)) }
        val fixed = list.sumOf { it.paise }
        sp.edit().putString("planned", array.toString()).putLong("fixed", fixed).apply()
        plannedState.value = list
        configState.value = configState.value.copy(fixedPaise = fixed)
    }

    fun setLimit(category: String, paise: Long?) {
        val updated = if (paise == null || paise <= 0) limitState.value - category else limitState.value + (category to paise)
        sp.edit().putStringSet("limits", updated.map { (key, value) -> "$key|$value" }.toSet()).apply()
        limitState.value = updated
    }

    private val ownState = MutableStateFlow(sp.getStringSet("ownAccounts", emptySet()).orEmpty().toSet())

    /** Payees the user marked as their own accounts, by lower-cased UPI ID or name. */
    val ownAccounts: StateFlow<Set<String>> = ownState

    fun setOwnAccounts(keys: Set<String>) {
        sp.edit().putStringSet("ownAccounts", keys).apply()
        ownState.value = keys
    }

    private val payAppState = MutableStateFlow(sp.getString("payApp", "gpay").orEmpty())
    // Anyone who already had Pace before first-run setup existed skips it.
    private val onboardedState = MutableStateFlow(
        sp.getBoolean("onboarded", false) || runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.firstInstallTime != info.lastUpdateTime
        }.getOrDefault(true)
    )

    /** Id of the UPI app that Scan and pay hands payments to. */
    val payApp: StateFlow<String> = payAppState

    private val gmailState = MutableStateFlow(sp.getString("gmailAccount", "").orEmpty())

    /** The only Gmail address whose notifications are read. Blank reads every account on the phone. */
    val gmailAccount: StateFlow<String> = gmailState

    fun setGmailAccount(address: String) {
        sp.edit().putString("gmailAccount", address.trim()).apply()
        gmailState.value = address.trim()
    }
    val onboarded: StateFlow<Boolean> = onboardedState

    fun setPayApp(id: String) {
        sp.edit().putString("payApp", id).apply()
        payAppState.value = id
    }

    fun setOnboarded() {
        sp.edit().putBoolean("onboarded", true).apply()
        onboardedState.value = true
    }

    fun outingPromptTime(): Long = sp.getLong("outingPrompt", 0L)

    fun setOutingPromptTime(time: Long) = sp.edit().putLong("outingPrompt", time).apply()

    fun setBaseline(paise: Long, time: Long) {
        sp.edit().putLong("balPaise", paise).putLong("balTime", time).apply()
        baselineState.value = paise to time
    }

    /** Settings as JSON, for the backup file. */
    fun toJson(): JSONObject {
        val c = configState.value
        val planned = JSONArray()
        plannedState.value.forEach { planned.put(JSONObject().put("name", it.name).put("paise", it.paise).put("day", it.day)) }
        return JSONObject()
            .put("budget", c.budgetPaise).put("daily", c.dailyPaise).put("outing", c.outingPaise)
            .put("startDay", c.cycleStartDay)
            .put("upiId", profileState.value.upiId).put("upiName", profileState.value.name)
            .put("look", lookState.value)
            .put("today", todayState.value)
            .put("categories", JSONObject(categoryState.value))
            .put("limits", JSONObject(limitState.value.mapValues { it.value }))
            .put("planned", planned)
            .put("ownAccounts", JSONArray(ownState.value))
    }

    fun fromJson(o: JSONObject) {
        val plannedList = o.optJSONArray("planned")?.let { array ->
            (0 until array.length()).map {
                val p = array.getJSONObject(it)
                Planned(p.getString("name"), p.getLong("paise"), p.getInt("day"))
            }
        }.orEmpty()
        save(
            Config(
                budgetPaise = o.optLong("budget", 500_000),
                dailyPaise = o.optLong("daily", 280_000),
                outingPaise = o.optLong("outing", 150_000),
                fixedPaise = plannedList.sumOf { it.paise },
                cycleStartDay = o.optInt("startDay", 1),
            ),
            Profile(o.optString("upiId"), o.optString("upiName")),
        )
        setPlanned(plannedList)
        setLook(o.optString("look", "classic"))
        setTodayStyle(o.optString("today", "TANK"))
        val cats = o.optJSONObject("categories")
        val catMap = if (cats == null) emptyMap() else cats.keys().asSequence().associateWith { cats.getString(it) }
        sp.edit().putStringSet("categories", catMap.map { (key, value) -> "$value|$key" }.toSet()).apply()
        categoryState.value = catMap
        // Missing from backups made before money in was tracked.
        val own = o.optJSONArray("ownAccounts")
        setOwnAccounts(if (own == null) emptySet() else (0 until own.length()).map { own.getString(it) }.toSet())
        val lim = o.optJSONObject("limits")
        val limMap = if (lim == null) emptyMap() else lim.keys().asSequence().associateWith { lim.getLong(it) }
        sp.edit().putStringSet("limits", limMap.map { (key, value) -> "$key|$value" }.toSet()).apply()
        limitState.value = limMap
    }

    /** Id of the selected colour look. */
    val look: StateFlow<String> = lookState

    /** The user's own category choices, keyed by lower-cased UPI ID, payee or note. */
    val categories: StateFlow<Map<String, String>> = categoryState

    /** Name of the selected Today layout. */
    val todayStyle: StateFlow<String> = todayState

    fun setTodayStyle(name: String) {
        sp.edit().putString("today", name).apply()
        todayState.value = name
    }

    fun setLook(id: String) {
        sp.edit().putString("look", id).apply()
        lookState.value = id
    }

    fun setCategory(keys: List<String>, category: String) {
        val updated = categoryState.value + keys.associateWith { category }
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

fun Classifier.decide(txn: Txn, choices: Map<String, String>): CategoryGuess =
    decide(txn.payee, txn.payeeId, txn.note, txn.merchantCode, choices)

/** How automatic filing is doing: what Pace filed without asking, and how much of that the user changed. */
data class FilingScore(val payments: Int, val filed: Int, val changed: Int)

fun filingScore(txns: List<Txn>, guessOf: (Txn) -> CategoryGuess): FilingScore {
    val seen = txns.filter { it.kind == Txn.KIND_SPEND && it.autoSource != null }
    val filed = seen.filter { it.autoSource != CategorySource.UNSURE.name }
    val changed = filed.count { txn -> guessOf(txn).let { it.source == CategorySource.YOU && it.category.name != txn.autoCategory } }
    return FilingScore(seen.size, filed.size, changed)
}

fun Txn.localDate(): LocalDate =
    Instant.ofEpochMilli(timeMillis).atZone(ZoneId.systemDefault()).toLocalDate()

fun List<Txn>.spends(): List<Spend> =
    filter { it.kind == Txn.KIND_SPEND }.map { Spend(it.localDate(), it.sharePaise, Bucket.of(it.bucket)) }

fun List<Txn>.credits(): List<Credit> =
    filter { it.kind == Txn.KIND_TOPUP }.map { Credit(it.localDate(), it.amountPaise) }

/** [added] counts every new entry; [incoming] says how many of those were money received. */
data class ImportResult(val added: Int, val duplicates: Int, val incoming: Int)

/** What the home-screen widget needs in one read. */
data class WidgetState(val snapshot: Snapshot, val outing: Outing?, val outingSpentPaise: Long)

class Repo private constructor(private val app: Context) {
    private val dao = Room.databaseBuilder(app, PaceDb::class.java, "pace.db")
        .addMigrations(PaceDb.ADD_CLASSIFIER_COLUMNS)
        // Only the very first version may be wiped. Any later change needs a migration, or the app
        // refuses to open the database instead of silently losing the user's history.
        .fallbackToDestructiveMigrationFrom(1)
        .build()
        .dao()
    private val prefs = Prefs.get(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val capturing = Mutex()

    private val loadedClassifier = scope.async {
        Classifier(runCatching { app.assets.open(PayeeModel.FILE).use(PayeeModel::load) }.getOrNull())
    }
    private val classifierState = MutableStateFlow(Classifier(null))

    /** Knows brands and keywords from the start; the payee model joins a moment after launch. */
    val classifier: StateFlow<Classifier> = classifierState

    init {
        scope.launch { classifierState.value = loadedClassifier.await() }
    }

    /** Works out the category of a new payment and records how it was decided. */
    private suspend fun filed(txn: Txn): Txn {
        val guess = loadedClassifier.await().decide(txn, prefs.categories.value)
        return txn.copy(autoCategory = guess.category.name, autoSource = guess.source.name, autoConfidence = guess.confidence)
    }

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
        merchantCode: String? = null,
    ) = scope.launch {
        val outing = dao.activeOuting()
        val txn = filed(
            Txn(
                amountPaise = paise,
                sharePaise = paise,
                bucket = bucket.name,
                payee = payee,
                note = note,
                timeMillis = System.currentTimeMillis(),
                source = source,
                ref = ref,
                outingId = outing?.id?.takeIf { bucket == Bucket.OUTING },
                payeeId = payeeKey,
                merchantCode = merchantCode,
            )
        )
        if (payeeKey.isNotBlank()) dao.rememberPayee(PayeeBucket(payeeKey.lowercase(), bucket.name))
        val saved = txn.copy(id = dao.insertTxn(txn))
        val result = if (people.isEmpty()) saved else applySplit(saved, people)
        afterChange(result)
    }

    /**
     * Logs a payment the user confirmed after paying in their UPI app. If the notification
     * for it was already captured, that entry is updated instead of adding a second one.
     */
    fun logPaid(
        paise: Long,
        bucket: Bucket,
        note: String,
        people: List<String>,
        payee: String,
        payeeKey: String,
        source: String,
        ref: String?,
        merchantCode: String?,
    ) = scope.launch {
        val captured = dao.recentSimilar(paise, System.currentTimeMillis() - DEDUPE_WINDOW)
        if (captured == null || captured.source == "manual") {
            addSpend(paise, bucket, note, people, payee, payeeKey, source, ref, merchantCode)
            return@launch
        }
        if (payeeKey.isNotBlank()) dao.rememberPayee(PayeeBucket(payeeKey.lowercase(), bucket.name))
        val outing = dao.activeOuting()
        val updated = filed(
            captured.copy(
                bucket = bucket.name,
                payee = payee.ifBlank { captured.payee },
                note = note.ifBlank { captured.note },
                outingId = if (bucket == Bucket.OUTING) captured.outingId ?: outing?.id else null,
                payeeId = payeeKey.ifBlank { captured.payeeId },
                merchantCode = merchantCode ?: captured.merchantCode,
            )
        )
        dao.updateTxn(updated)
        if (people.isNotEmpty()) applySplit(updated, people)
        afterChange(null)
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

    /** Marks every unpaid share of one friend as paid back. */
    fun settleAll(person: String) = scope.launch {
        val now = System.currentTimeMillis()
        dao.allSplits()
            .filter { it.settledMillis == null && it.person.trim().equals(person.trim(), ignoreCase = true) }
            .forEach { dao.updateSplit(it.copy(settledMillis = now)) }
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

    private fun isMine(name: String, upiId: String): Boolean =
        OwnAccounts.isMine(name, upiId, prefs.ownAccounts.value, prefs.profile.value.name)

    /** Switches money received between adding to the budget and leaving it alone. */
    fun setAddsToBudget(id: Long, adds: Boolean) = scope.launch {
        val txn = dao.txnById(id)?.takeIf { it.kind == Txn.KIND_IN || it.kind == Txn.KIND_TOPUP } ?: return@launch
        dao.updateTxn(txn.copy(kind = if (adds) Txn.KIND_TOPUP else Txn.KIND_IN))
        afterChange(null)
    }

    fun setOwnAccountById(id: Long) = scope.launch { dao.txnById(id)?.let { markOwn(it, true) } }

    fun setOwnAccount(txn: Txn, own: Boolean) = scope.launch { markOwn(txn, own) }

    /** Remembers whether this payee is the user's own account and applies it to every entry with them. */
    private suspend fun markOwn(txn: Txn, own: Boolean) {
        val same = if (txn.payee.isBlank()) listOf(txn) else {
            val keys = Classifier.keysFor(txn.payee, txn.payeeId).toSet()
            prefs.setOwnAccounts(if (own) prefs.ownAccounts.value + keys else prefs.ownAccounts.value - keys)
            dao.allTxns().filter { other -> Classifier.keysFor(other.payee, other.payeeId).any { it in keys } }
        }
        same.forEach { t ->
            when {
                own && t.kind == Txn.KIND_SPEND -> makeOwnOut(t)
                own && (t.kind == Txn.KIND_IN || t.kind == Txn.KIND_TOPUP) -> dao.updateTxn(t.copy(kind = Txn.KIND_OWN_IN))
                !own && t.kind == Txn.KIND_OWN_OUT -> dao.updateTxn(filed(t.copy(kind = Txn.KIND_SPEND)))
                !own && t.kind == Txn.KIND_OWN_IN -> dao.updateTxn(t.copy(kind = Txn.KIND_IN))
            }
        }
        afterChange(null)
    }

    /** A spend that turned out to be a move between accounts leaves its outing and any split behind. */
    private suspend fun makeOwnOut(t: Txn) {
        dao.deleteSplitsFor(t.id)
        dao.updateTxn(t.copy(kind = Txn.KIND_OWN_OUT, sharePaise = t.amountPaise, outingId = null))
        Notifier.cancelPayment(app, t.id)
    }

    private fun received(paise: Long, name: String, time: Long, source: String, ref: String?, kind: String = Txn.KIND_IN): Txn {
        val id = Classifier.upiIdIn(name)
        return Txn(
            amountPaise = paise, sharePaise = paise, bucket = Bucket.BUFFER.name, payee = name, timeMillis = time,
            source = source, ref = ref, payeeId = id, kind = if (isMine(name, id)) Txn.KIND_OWN_IN else kind,
        )
    }

    /** Logs money that came in and returns what the capture log should say about it. */
    private suspend fun captureCredit(parsed: ParsedPayment, source: String, time: Long): String {
        val name = parsed.payee.orEmpty()
        val sameRef = parsed.ref?.let { dao.byRef(it) }
        if (sameRef?.kind == Txn.KIND_SPEND && sameRef.amountPaise == parsed.paise) {
            // Both ends of one UPI payment reached this phone, so both accounts belong to the user.
            makeOwnOut(sameRef)
            afterChange(null)
            return "moved between your own accounts"
        }
        // Two different references are two different payments, however alike they look.
        val earlier = sameRef ?: dao.similar(parsed.paise, time - DEDUPE_WINDOW, time + DEDUPE_WINDOW, Txn.SAME_AS_CREDIT)
            .firstOrNull { it.kind == Txn.KIND_OWN_OUT || it.ref == null || parsed.ref == null }
        if (earlier != null) {
            // One alert often leaves out the sender, or gives only a UPI ID, and the next one has the name.
            val better = name.isNotBlank() && (earlier.payee.isBlank() || ('@' in earlier.payee && '@' !in name))
            if (better && earlier.isIncome && earlier.source != "manual") {
                val named = received(parsed.paise, name, earlier.timeMillis, earlier.source, earlier.ref ?: parsed.ref, earlier.kind)
                dao.updateTxn(named.copy(id = earlier.id, note = earlier.note))
                afterChange(null)
                return "duplicate (added the sender's name)"
            }
            return "duplicate (money in already logged)"
        }
        val txn = received(parsed.paise, name, time, source, parsed.ref)
        val owed = if (txn.isOwn) null else dao.openSplitByAmount(parsed.paise)
        if (owed != null) {
            dao.updateSplit(owed.copy(settledMillis = time))
            dao.insertTxn(txn.copy(kind = Txn.KIND_REPAID, payee = name.ifBlank { owed.person }, note = "Paid back"))
            afterChange(null)
            return "money in, settled ${owed.person}'s share"
        }
        val saved = txn.copy(id = dao.insertTxn(txn))
        afterChange(null)
        if (saved.isOwn) return "moved between your own accounts"
        Notifier.moneyIn(app, saved)
        return "money in"
    }

    fun startOuting(name: String, capPaise: Long) = scope.launch {
        dao.activeOuting()?.let { dao.updateOuting(it.copy(endMillis = System.currentTimeMillis())) }
        dao.insertOuting(Outing(name = name, capPaise = capPaise, startMillis = System.currentTimeMillis()))
        afterChange(null)
    }

    private fun recentLoose(all: List<Txn>, now: Long): List<Txn> =
        all.filter { it.kind == Txn.KIND_SPEND && it.outingId == null && it.timeMillis >= now - OUTING_WINDOW }

    /** After a captured payment: if the last few hours look like an outing, offer to start one. */
    private suspend fun maybeSuggestOuting() {
        if (dao.activeOuting() != null) return
        val now = System.currentTimeMillis()
        if (now - prefs.outingPromptTime() < 2 * OUTING_WINDOW) return
        val all = dao.allTxns()
        val recent = recentLoose(all, now)
        val normalDay = prefs.config.value.dailyPaise / snapshotOf(prefs.config.value, all).totalDays
        if (Smart.looksLikeOuting(recent.map { it.sharePaise }, normalDay)) {
            prefs.setOutingPromptTime(now)
            Notifier.outingSuggestion(app, recent.sumOf { it.sharePaise }, recent.size)
        }
    }

    /** Starts an outing that began with the payments of the last few hours, moving them into it. */
    fun startOutingFromRecent() = scope.launch {
        if (dao.activeOuting() != null) return@launch
        val all = dao.allTxns()
        val recent = recentLoose(all, System.currentTimeMillis())
        if (recent.isEmpty()) return@launch
        val spent = recent.sumOf { it.sharePaise }
        val cap = maxOf(snapshotOf(prefs.config.value, all).outingLeftPaise, spent)
        val id = dao.insertOuting(Outing(name = "Outing", capPaise = cap, startMillis = recent.minOf { it.timeMillis }))
        recent.forEach { dao.updateTxn(it.copy(bucket = Bucket.OUTING.name, outingId = id)) }
        afterChange(null)
    }

    fun endOuting() = scope.launch {
        dao.activeOuting()?.let { dao.updateOuting(it.copy(endMillis = System.currentTimeMillis())) }
        Notifier.cancelOuting(app)
        afterChange(null)
    }

    fun configChanged() = scope.launch { afterChange(null) }

    /** Files this payee under [category] from now on, everywhere it appears. */
    fun setCategory(txn: Txn, category: String) =
        prefs.setCategory(Classifier.keysFor(txn.label, txn.payeeId), category)

    fun setCategoryById(id: Long, category: String) = scope.launch {
        dao.txnById(id)?.let {
            setCategory(it, category)
            afterChange(null)
        }
    }

    fun setPlanned(list: List<Planned>) {
        prefs.setPlanned(list)
        configChanged()
    }

    fun setLimit(category: String, paise: Long?) = prefs.setLimit(category, paise)

    /** Logs a planned cost as paid: a spend in the Fixed bucket carrying its name. */
    fun markPlannedPaid(item: Planned) = addSpend(item.paise, Bucket.FIXED, item.name, emptyList())

    fun setBaseline(paise: Long) = prefs.setBaseline(paise, System.currentTimeMillis())

    /** Compares the bank balance typed by the user with what Pace expects since the last check. */
    suspend fun balanceGap(actualPaise: Long): Long? = withContext(Dispatchers.IO) {
        val (base, since) = prefs.baseline.value ?: return@withContext null
        val txns = dao.allTxns().filter { it.timeMillis >= since }
        val out = txns.filter { it.kind == Txn.KIND_SPEND }.sumOf { it.amountPaise }
        // Money that settled a split is counted through the split, which can also be settled by hand.
        val received = txns.filter { it.kind == Txn.KIND_TOPUP || it.kind == Txn.KIND_IN }.sumOf { it.amountPaise }
        val repaid = dao.allSplits().filter { (it.settledMillis ?: 0) >= since }.sumOf { it.paise }
        Plans.balanceGap(base, out, received + repaid, actualPaise)
    }

    /** A line for the morning brief when a planned cost is due today or tomorrow. */
    suspend fun plannedDueSoon(): String? {
        val all = dao.allTxns()
        val s = snapshotOf(prefs.config.value, all)
        val paid = all.filter { it.kind == Txn.KIND_SPEND && it.bucket == Bucket.FIXED.name }
            .filter { val d = it.localDate(); !d.isBefore(s.cycleStart) && !d.isAfter(s.cycleEnd) }
            .map { it.label.lowercase() }.toSet()
        val due = Plans.status(prefs.planned.value, paid, s.cycleStart, s.cycleEnd, LocalDate.now())
            .filter { !it.paid && it.daysUntil in 0..1 }
        if (due.isEmpty()) return null
        return due.joinToString(", ") { "${it.item.name} ${rupees(it.item.paise)} due ${if (it.daysUntil == 0L) "today" else "tomorrow"}" }
    }

    /** When a category with a limit is at 80% or more after this payment, a line saying so. */
    private suspend fun limitLine(added: Txn, all: List<Txn>, s: Snapshot): String? {
        if (added.kind != Txn.KIND_SPEND) return null
        val classifier = loadedClassifier.await()
        val choices = prefs.categories.value
        val category = classifier.decide(added, choices).category
        val limit = prefs.limits.value[category.name] ?: return null
        val spent = all.filter { it.kind == Txn.KIND_SPEND }
            .filter { val d = it.localDate(); !d.isBefore(s.cycleStart) && !d.isAfter(s.cycleEnd) }
            .filter { classifier.decide(it, choices).category == category }
            .sumOf { it.sharePaise }
        return when {
            spent > limit -> "${category.label} is ${rupees(spent - limit)} over its ${rupees(limit)} limit"
            spent * 10 >= limit * 8 -> "${category.label}: ${rupees(spent)} of its ${rupees(limit)} limit used"
            else -> null
        }
    }

    /** Everything Pace holds, as one JSON document. */
    suspend fun backupJson(): String = withContext(Dispatchers.IO) {
        fun orNull(value: Any?): Any = value ?: JSONObject.NULL
        val txns = JSONArray()
        dao.allTxns().forEach { t ->
            txns.put(
                JSONObject().put("id", t.id).put("amount", t.amountPaise).put("share", t.sharePaise)
                    .put("bucket", t.bucket).put("payee", t.payee).put("note", t.note).put("time", t.timeMillis)
                    .put("source", t.source).put("ref", orNull(t.ref)).put("outing", orNull(t.outingId)).put("kind", t.kind)
                    .put("payeeId", t.payeeId).put("merchantCode", orNull(t.merchantCode)).put("autoCategory", orNull(t.autoCategory))
                    .put("autoSource", orNull(t.autoSource)).put("autoConfidence", orNull(t.autoConfidence))
            )
        }
        val splits = JSONArray()
        dao.allSplits().forEach { s ->
            splits.put(
                JSONObject().put("id", s.id).put("txn", s.txnId).put("person", s.person).put("paise", s.paise)
                    .put("settled", orNull(s.settledMillis))
            )
        }
        val outings = JSONArray()
        dao.allOutings().forEach { o ->
            outings.put(
                JSONObject().put("id", o.id).put("name", o.name).put("cap", o.capPaise).put("start", o.startMillis)
                    .put("end", orNull(o.endMillis))
            )
        }
        val payees = JSONArray()
        dao.allPayees().forEach { p -> payees.put(JSONObject().put("payee", p.payee).put("bucket", p.bucket)) }
        JSONObject().put("app", "pace").put("format", 1).put("prefs", prefs.toJson())
            .put("txns", txns).put("splits", splits).put("outings", outings).put("payees", payees)
            .toString(2)
    }

    /** Replaces everything with the contents of a backup. Nothing is touched unless the whole file reads cleanly. */
    suspend fun restoreJson(text: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(text)
            require(root.optString("app") == "pace") { "Not a Pace backup" }
            fun JSONObject.longOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)
            fun JSONObject.textOrNull(key: String): String? = if (isNull(key)) null else getString(key)
            fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
            val txns = root.getJSONArray("txns").objects().map { o ->
                Txn(
                    id = o.getLong("id"), amountPaise = o.getLong("amount"), sharePaise = o.getLong("share"),
                    bucket = o.getString("bucket"), payee = o.optString("payee"), note = o.optString("note"),
                    timeMillis = o.getLong("time"), source = o.optString("source", "manual"),
                    ref = o.textOrNull("ref"),
                    outingId = o.longOrNull("outing"), kind = o.optString("kind", Txn.KIND_SPEND),
                    // Missing from backups made before 7.1.
                    payeeId = o.optString("payeeId"), merchantCode = o.textOrNull("merchantCode"),
                    autoCategory = o.textOrNull("autoCategory"), autoSource = o.textOrNull("autoSource"),
                    autoConfidence = if (o.isNull("autoConfidence")) null else o.getDouble("autoConfidence").toFloat(),
                )
            }
            val splits = root.getJSONArray("splits").objects().map { o ->
                Split(o.getLong("id"), o.getLong("txn"), o.getString("person"), o.getLong("paise"), o.longOrNull("settled"))
            }
            val outings = root.getJSONArray("outings").objects().map { o ->
                Outing(o.getLong("id"), o.getString("name"), o.getLong("cap"), o.getLong("start"), o.longOrNull("end"))
            }
            val payees = root.getJSONArray("payees").objects().map { o -> PayeeBucket(o.getString("payee"), o.getString("bucket")) }

            dao.clearSplits(); dao.clearTxns(); dao.clearOutings(); dao.clearPayees()
            outings.forEach { dao.insertOuting(it) }
            txns.forEach { dao.insertTxn(it) }
            splits.forEach { dao.insertSplit(it) }
            payees.forEach { dao.rememberPayee(it) }
            root.optJSONObject("prefs")?.let { prefs.fromJson(it) }
            afterChange(null)
            txns.size
        }
    }

    /**
     * Adds payments from a Google Pay history export. Anything already logged within a few
     * minutes at the same amount is skipped, so importing twice is harmless.
     */
    suspend fun importGPay(entries: List<GPayEntry>): ImportResult = withContext(Dispatchers.IO) {
        var added = 0
        var duplicates = 0
        var incoming = 0
        entries.forEach { e ->
            val zone = if (e.utc) ZoneOffset.UTC else ZoneId.systemDefault()
            val millis = e.time.atZone(zone).toInstant().toEpochMilli()
            val same = if (e.isDebit) Txn.SAME_AS_DEBIT else Txn.SAME_AS_CREDIT
            if (dao.similar(e.paise, millis - IMPORT_WINDOW, millis + IMPORT_WINDOW, same).isNotEmpty()) {
                duplicates++
                return@forEach
            }
            added++
            if (!e.isDebit) {
                dao.insertTxn(received(e.paise, e.payee, millis, "gpay_import", null))
                incoming++
                return@forEach
            }
            val payeeId = Classifier.upiIdIn(e.payee)
            dao.insertTxn(
                filed(
                    Txn(
                        amountPaise = e.paise,
                        sharePaise = e.paise,
                        bucket = dao.bucketFor(e.payee.lowercase()) ?: Bucket.DAILY.name,
                        payee = e.payee,
                        timeMillis = millis,
                        source = "gpay_import",
                        payeeId = payeeId,
                        kind = if (isMine(e.payee, payeeId)) Txn.KIND_OWN_OUT else Txn.KIND_SPEND,
                    )
                )
            )
        }
        afterChange(null)
        ImportResult(added, duplicates, incoming)
    }

    fun clearCaptures() = scope.launch { dao.clearCaptures() }

    suspend fun exportCsv(): String {
        val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        fun clean(s: String) = "\"" + s.replace("\"", "'") + "\""
        val classifier = loadedClassifier.await()
        val choices = prefs.categories.value
        return buildString {
            appendLine("time,kind,amount,my_share,bucket,payee,note,source,category,category_from")
            dao.allTxns().forEach { t ->
                val at = Instant.ofEpochMilli(t.timeMillis).atZone(ZoneId.systemDefault()).format(time)
                val guess = classifier.decide(t, choices).takeIf { t.kind == Txn.KIND_SPEND }
                appendLine(
                    listOf(
                        at, t.kind, t.amountPaise / 100.0, t.sharePaise / 100.0,
                        t.bucket, clean(t.payee), clean(t.note), t.source,
                        guess?.category?.name.orEmpty(), guess?.source?.name.orEmpty(),
                    ).joinToString(",")
                )
            }
        }
    }

    /** Called by the notification listener for every notification from a watched app. */
    fun onCapture(pkg: String, kind: String, title: String, text: String, time: Long) = scope.launch {
        // One at a time: the bank's SMS and the UPI app often report the same payment at the same
        // moment, and the second must see that the first is already logged.
        capturing.withLock { capture(pkg, kind, title, text, time) }
    }

    private suspend fun capture(pkg: String, kind: String, title: String, text: String, time: Long) {
        val full = "$title\n$text"
        val parsed = CaptureParser.parse(full)
        // Personal SMS and email are never stored: only text that reads like banking.
        val personalSource = kind == "sms" || kind == "email"
        if (personalSource && parsed == null && !CaptureParser.looksLikeBanking(full)) return
        // Apps often re-post the same notification; keep one copy.
        if (dao.countCapture(pkg, text, time - 60_000) > 0) return

        val sameRef = parsed?.ref?.takeIf { parsed.isDebit }?.let { dao.byRef(it) }
        val outcome = when {
            parsed == null -> "not a payment"
            !parsed.isDebit && personalSource && !CaptureParser.namesAccount(full) -> "not logged: names no account"
            !parsed.isDebit -> captureCredit(parsed, kind, time)
            sameRef?.kind == Txn.KIND_IN || sameRef?.kind == Txn.KIND_TOPUP -> {
                // The credit side of this same payment came first: it only moved between the user's accounts.
                dao.updateTxn(sameRef.copy(kind = Txn.KIND_OWN_IN))
                afterChange(null)
                "moved between your own accounts"
            }
            sameRef != null -> "duplicate (same reference)"
            dao.similar(parsed.paise, time - DEDUPE_WINDOW, time + DEDUPE_WINDOW, Txn.SAME_AS_DEBIT).isNotEmpty() ->
                "duplicate (same amount nearby)"
            isMine(parsed.payee.orEmpty(), Classifier.upiIdIn(parsed.payee.orEmpty())) -> {
                val payee = parsed.payee.orEmpty()
                dao.insertTxn(
                    Txn(
                        amountPaise = parsed.paise, sharePaise = parsed.paise, bucket = Bucket.DAILY.name, payee = payee,
                        timeMillis = time, source = kind, ref = parsed.ref, payeeId = Classifier.upiIdIn(payee), kind = Txn.KIND_OWN_OUT,
                    )
                )
                afterChange(null)
                "moved between your own accounts"
            }
            else -> {
                val payee = parsed.payee.orEmpty()
                val outing = dao.activeOuting()
                val bucket = when {
                    outing != null -> Bucket.OUTING.name
                    else -> dao.bucketFor(payee.lowercase()) ?: Bucket.DAILY.name
                }
                val txn = filed(
                    Txn(
                        amountPaise = parsed.paise,
                        sharePaise = parsed.paise,
                        bucket = bucket,
                        payee = payee,
                        timeMillis = time,
                        source = kind,
                        ref = parsed.ref,
                        outingId = outing?.id,
                        payeeId = Classifier.upiIdIn(payee),
                    )
                )
                afterChange(txn.copy(id = dao.insertTxn(txn)))
                maybeSuggestOuting()
                "added to ${Bucket.of(bucket).label}"
            }
        }
        dao.insertCapture(RawCapture(pkg = pkg, title = title, text = text, timeMillis = time, outcome = outcome))
    }

    private suspend fun afterChange(added: Txn?) {
        runCatching { PaceWidget().updateAll(app) }
        val state = widgetState()
        if (added != null) {
            val guess = loadedClassifier.await().decide(added, prefs.categories.value)
            val options = guess.options.takeIf { added.kind == Txn.KIND_SPEND }.orEmpty()
            Notifier.paymentLogged(app, added, state, limitLine(added, dao.allTxns(), state.snapshot), options)
        }
        if (state.outing != null) Notifier.outing(app, state.outing, state.outingSpentPaise)
    }

    companion object {
        private const val DEDUPE_WINDOW = 15 * 60_000L
        private const val IMPORT_WINDOW = 5 * 60_000L
        private const val OUTING_WINDOW = 3 * 60 * 60_000L

        @Volatile private var instance: Repo? = null
        fun get(context: Context): Repo =
            instance ?: synchronized(this) {
                instance ?: Repo(context.applicationContext).also { instance = it }
            }
    }
}
