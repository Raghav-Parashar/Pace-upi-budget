package com.rags.pace.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rags.pace.core.Bucket
import com.rags.pace.core.Category
import com.rags.pace.core.rupees
import com.rags.pace.data.Repo
import com.rags.pace.data.Split
import com.rags.pace.data.Txn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val quickNotes = listOf("Food", "Chai", "Auto", "Snacks", "Groceries", "Recharge")

/** Names typed by the user, padded with "Friend 1", "Friend 2" up to [count]. */
fun people(names: String, count: Int): List<String> {
    val typed = names.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    return (0 until count).map { typed.getOrNull(it) ?: "Friend ${it + 1}" }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BucketChips(selected: Bucket, showFixed: Boolean, onSelect: (Bucket) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Bucket.entries.filter { it != Bucket.FIXED || showFixed || selected == Bucket.FIXED }.forEach { bucket ->
            FilterChip(
                selected = bucket == selected,
                onClick = { onSelect(bucket) },
                label = { Text(bucket.label) },
            )
        }
    }
}

@Composable
fun SplitStepper(count: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Split with", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        OutlinedButton(onClick = { onChange((count - 1).coerceAtLeast(0)) }, enabled = count > 0) { Text("−") }
        Text(
            if (count == 0) "nobody" else if (count == 1) "1 friend" else "$count friends",
            style = MaterialTheme.typography.bodyLarge,
        )
        OutlinedButton(onClick = { onChange((count + 1).coerceAtMost(12)) }) { Text("+") }
    }
}

/**
 * Add a spend. The card under the amount shows what the spend would do to the budget
 * before it is saved, so the decision is made with the consequence in view.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddSheet(ui: Ui, repo: Repo, onDone: () -> Unit) {
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var bucket by remember { mutableStateOf(if (ui.active != null) Bucket.OUTING else Bucket.DAILY) }
    var friends by remember { mutableIntStateOf(0) }
    var names by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }

    val paise = toPaise(amount)
    val each = if (paise != null) paise / (friends + 1) else 0L
    val mine = if (paise != null) paise - each * friends else 0L

    ModalBottomSheet(
        onDismissRequest = onDone,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Add spend", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = amount,
                onValueChange = { amount = it },
                label = { Text("Amount") },
                prefix = { Text("₹") },
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineMedium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )

            if (paise != null) ImpactCard(ui, repo, mine, each, friends, bucket)

            BucketChips(bucket, showFixed = ui.config.fixedPaise > 0) { bucket = it }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("What for (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                quickNotes.forEach { q ->
                    SuggestionChip(onClick = { note = q }, label = { Text(q) })
                }
            }

            SplitStepper(friends) { friends = it }
            if (friends > 0) {
                OutlinedTextField(
                    value = names,
                    onValueChange = { names = it },
                    label = { Text("Names, comma separated (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FriendChips(ui, names) { picked, count ->
                    names = picked
                    if (count > friends) friends = count
                }
            }

            Button(
                enabled = paise != null,
                onClick = {
                    paise?.let { repo.addSpend(it, bucket, note.trim(), people(names, friends)) }
                    onDone()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (paise != null) "Add ${rupees(mine)} to ${bucket.label}" else "Add") }
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** What a spend would do to the budget, shown before it is saved or paid. */
@Composable
fun ImpactCard(ui: Ui, repo: Repo, mine: Long, each: Long, friends: Int, bucket: Bucket) {
    val impact = repo.impactOf(ui.config, ui.txns, mine, bucket)
    val after = impact.after
    val bad = impact.bucketLeftAfterPaise < 0 || (bucket == Bucket.DAILY && after.safeTodayPaise < 0)
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (bad) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("If you spend this", style = MaterialTheme.typography.labelLarge)
            val headline = when {
                bucket == Bucket.DAILY && after.safeTodayPaise >= 0 ->
                    "${rupees(after.safeTodayPaise)} still safe today"
                bucket == Bucket.DAILY ->
                    "${rupees(-after.safeTodayPaise)} over today. Tomorrow onward: ${rupees(after.tomorrowAllowancePaise)} a day"
                impact.bucketLeftAfterPaise >= 0 ->
                    "${bucket.label} bucket drops to ${rupees(impact.bucketLeftAfterPaise)}"
                else ->
                    "${bucket.label} bucket goes ${rupees(-impact.bucketLeftAfterPaise)} over, taken from Buffer then Daily"
            }
            Text(headline, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            ui.active?.takeIf { bucket == Bucket.OUTING }?.let { o ->
                Text(
                    "${o.name}: ${rupees(ui.outingSpent(o) + mine)} of the ${rupees(o.capPaise)} cap",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (impact.daysOfPace >= 1.0) {
                Text(
                    "Equal to ${String.format(Locale.US, "%.1f", impact.daysOfPace)} days of normal daily spending",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (friends > 0) {
                Text(
                    "Your share ${rupees(mine)}. Each friend owes ${rupees(each)}.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** Details of one entry: edit, move bucket, split, settle shares, delete. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TxnSheet(txn: Txn, ui: Ui, repo: Repo, onClose: () -> Unit) {
    val context = LocalContext.current
    val splits = ui.splitsOf(txn)
    val topUp = txn.kind == Txn.KIND_TOPUP
    var friends by remember(txn.id) { mutableIntStateOf(0) }
    var names by remember(txn.id) { mutableStateOf("") }
    val time = remember { SimpleDateFormat("EEE d MMM, h:mm a", Locale.getDefault()) }
    var editAmount by remember(txn.id, txn.amountPaise) { mutableStateOf(plainRupees(txn.amountPaise)) }
    var editNote by remember(txn.id, txn.note) { mutableStateOf(txn.note) }
    var editingSplit by remember(txn.id) { mutableStateOf<Split?>(null) }
    val newPaise = toPaise(editAmount)
    val changed = newPaise != null && (newPaise != txn.amountPaise || editNote.trim() != txn.note)

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                Text(
                    (if (topUp) "+" else "") + rupees(txn.amountPaise),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(txn.label, style = MaterialTheme.typography.titleMedium)
                Text(
                    time.format(Date(txn.timeMillis)) + if (txn.source == "manual") " · added by hand" else " · captured automatically",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = editAmount,
                    onValueChange = { editAmount = it },
                    enabled = splits.isEmpty(),
                    label = { Text("Amount") },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = editNote,
                    onValueChange = { editNote = it },
                    label = { Text("What for") },
                    singleLine = true,
                    modifier = Modifier.weight(1.4f),
                )
            }
            if (splits.isNotEmpty()) {
                Text(
                    "Remove the split to change the amount.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (changed) {
                FilledTonalButton(onClick = { newPaise?.let { repo.edit(txn, it, editNote.trim()) } }) { Text("Save changes") }
            }

            if (!topUp) {
                Text("Category", style = MaterialTheme.typography.labelLarge)
                val current = ui.categoryOf(txn)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Category.entries.forEach { category ->
                        FilterChip(
                            selected = category == current,
                            onClick = { repo.setCategory(txn, category.name) },
                            label = { Text("${category.emoji} ${category.label}") },
                        )
                    }
                }
                Text(
                    "Applies to every entry named ${txn.label}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Bucket", style = MaterialTheme.typography.labelLarge)
                BucketChips(Bucket.of(txn.bucket), showFixed = ui.config.fixedPaise > 0) { repo.setBucket(txn, it) }
                if (txn.payee.isNotBlank()) {
                    Text(
                        "Pace remembers this choice for ${txn.payee}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()

                if (splits.isEmpty()) {
                    SplitStepper(friends) { friends = it }
                    if (friends > 0) {
                        OutlinedTextField(
                            value = names,
                            onValueChange = { names = it },
                            label = { Text("Names, comma separated (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        FriendChips(ui, names) { picked, count ->
                            names = picked
                            if (count > friends) friends = count
                        }
                        val each = txn.amountPaise / (friends + 1)
                        Text(
                            "Your share becomes ${rupees(txn.amountPaise - each * friends)}. Each friend owes ${rupees(each)}.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        FilledTonalButton(onClick = { repo.split(txn, people(names, friends)) }) { Text("Split this bill") }
                    }
                } else {
                    Text(
                        "Split ${splits.size + 1} ways · your share ${rupees(txn.sharePaise)}",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    splits.forEach { split ->
                        val paid = split.settledMillis != null
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${split.person} · ${rupees(split.paise)}", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    if (paid) "Paid back" else "Not paid yet",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (paid) Good else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!paid) {
                                TextButton(onClick = { editingSplit = split }) { Text("Edit") }
                                TextButton(onClick = {
                                    shareText(context, reminderText(ui.profile, split.person, split.paise, txn.label))
                                }) { Text("Remind") }
                            }
                            TextButton(onClick = { repo.setSettled(split, !paid) }) { Text(if (paid) "Undo" else "Paid") }
                        }
                    }
                    TextButton(onClick = { repo.split(txn, emptyList()) }) { Text("Remove split") }
                }
                HorizontalDivider()
            }

            TextButton(
                onClick = { repo.delete(txn); onClose() },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Delete this entry") }
        }
    }
    editingSplit?.let { split ->
        val others = splits.filter { it.id != split.id }.sumOf { it.paise }
        SplitAmountDialog(
            split = split,
            maxPaise = txn.amountPaise - others,
            onDismiss = { editingSplit = null },
            onSave = { repo.setSplitAmount(split, it); editingSplit = null },
        )
    }
}

/** Changes one friend's share to an exact amount, for bills that are not split equally. */
@Composable
private fun SplitAmountDialog(split: Split, maxPaise: Long, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var amount by remember { mutableStateOf(plainRupees(split.paise)) }
    val paise = toPaise(amount)
    val valid = paise != null && paise <= maxPaise
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${split.person}'s share") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Amount") },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text(
                    "At most ${rupees(maxPaise)}. Your own share takes up the difference.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { paise?.let(onSave) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Sets a cap before leaving, so the limit is decided with a clear head. */
@Composable
fun StartOutingDialog(ui: Ui, onDismiss: () -> Unit, onStart: (String, Long) -> Unit) {
    val suggested = ui.snap.outingLeftPaise.coerceAtLeast(0) / 100
    var name by remember { mutableStateOf("") }
    var cap by remember { mutableStateOf(if (suggested > 0) suggested.toString() else "") }
    val capPaise = toPaise(cap)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Start an outing") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Your Outing bucket has ${rupees(ui.snap.outingLeftPaise)} left this month. " +
                        "Everything you pay until you end the outing counts against this cap.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Where to (optional)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = cap,
                    onValueChange = { cap = it },
                    label = { Text("Cap for this outing") },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                if (capPaise != null && capPaise > ui.snap.outingLeftPaise) {
                    Text(
                        "This cap is above what the Outing bucket holds. The extra comes out of Buffer, then Daily.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = capPaise != null,
                onClick = { capPaise?.let { onStart(name.trim().ifBlank { "Outing" }, it) } },
            ) { Text("Start") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun TopUpDialog(onDismiss: () -> Unit, onAdd: (Long) -> Unit) {
    var amount by remember { mutableStateOf("") }
    val paise = toPaise(amount)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Got extra money") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Extra money this month goes into the Buffer, so it does not quietly raise your daily number.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Amount") },
                    prefix = { Text("₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = paise != null, onClick = { paise?.let(onAdd) }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
