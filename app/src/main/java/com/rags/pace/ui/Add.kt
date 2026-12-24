package com.rags.pace.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rags.pace.core.Bucket
import com.rags.pace.core.rupees
import com.rags.pace.data.Repo
import java.util.Locale

/**
 * Add a spend on a full-screen keypad. The line under the amount says what the spend
 * would do to the budget before it is saved.
 */
@Composable
fun AddScreen(ui: Ui, repo: Repo, onScan: () -> Unit, onDone: () -> Unit) {
    val look = LocalLook.current
    val view = LocalView.current
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var bucket by remember { mutableStateOf(if (ui.active != null) Bucket.OUTING else Bucket.DAILY) }
    var friends by remember { mutableIntStateOf(0) }
    var names by remember { mutableStateOf("") }
    var showNote by remember { mutableStateOf(false) }
    var showSplit by remember { mutableStateOf(false) }

    val paise = toPaise(amount)
    val each = if (paise != null) paise / (friends + 1) else 0L
    val mine = if (paise != null) paise - each * friends else 0L

    val impact = if (paise != null) repo.impactOf(ui.config, ui.txns, mine, bucket) else null
    val bad = impact != null && (impact.bucketLeftAfterPaise < 0 || (bucket == Bucket.DAILY && impact.after.safeTodayPaise < 0))
    val line = when {
        impact == null -> "Enter what you paid"
        bucket == Bucket.DAILY && impact.after.safeTodayPaise >= 0 -> "Leaves ${rupees(impact.after.safeTodayPaise)} safe today"
        bucket == Bucket.DAILY -> "${rupees(-impact.after.safeTodayPaise)} over today. Then ${rupees(impact.after.tomorrowAllowancePaise)} a day"
        impact.bucketLeftAfterPaise >= 0 -> "${bucket.label} drops to ${rupees(impact.bucketLeftAfterPaise)}"
        else -> "${bucket.label} goes ${rupees(-impact.bucketLeftAfterPaise)} over, taken from Buffer then Daily"
    }
    // One double tap at the moment the amount crosses the line, not on every key after it.
    LaunchedEffect(bad) { if (bad) Haptics.warn(view) }

    fun press(key: String) {
        Haptics.tick(view)
        amount = when {
            key == "<" -> amount.dropLast(1)
            key == "." -> if ("." in amount) amount else if (amount.isEmpty()) "0." else "$amount."
            "." in amount -> if (amount.substringAfter(".").length < 2) amount + key else amount
            amount == "0" -> key
            amount.length < 6 -> amount + key
            else -> amount
        }
    }

    BackHandler(onBack = onDone)
    Surface(Modifier.fillMaxSize(), color = look.bg, contentColor = look.label) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(PaceIcons.Close, "Close", onDone)
                Spacer(Modifier.weight(1f))
                RoundIcon(PaceIcons.Scan, "Scan a code and pay") { onDone(); onScan() }
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Segmented(
                    options = Bucket.entries.filter { it != Bucket.FIXED || ui.config.fixedPaise > 0 },
                    selected = bucket,
                    label = { it.label },
                ) { bucket = it }
                Spacer(Modifier.height(22.dp))
                Money(amount.ifEmpty { "0" }, 84, Grotesk, if (amount.isEmpty()) look.idle else if (bad) look.warn else look.label, signColor = look.secondary)
                Spacer(Modifier.height(6.dp))
                Text(line, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, color = if (bad) look.warn else look.secondary)
                if (impact != null && impact.daysOfPace >= 1.0) {
                    Text(
                        "Equal to ${String.format(Locale.US, "%.1f", impact.daysOfPace)} normal days",
                        fontSize = 13.sp, color = look.secondary,
                    )
                }
                if (friends > 0 && paise != null) {
                    Text("Your share ${rupees(mine)}. Each friend owes ${rupees(each)}.", fontSize = 13.sp, color = look.secondary)
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(if (note.isBlank()) "Add a note" else note.take(18)) { showNote = !showNote }
                    PillButton(if (friends == 0) "Split with friends" else "Split ${friends + 1} ways") {
                        showSplit = !showSplit
                        if (showSplit && friends == 0) friends = 1
                    }
                }
                if (showNote) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = note, onValueChange = { note = it }, singleLine = true,
                        placeholder = { Text("What for") }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (showSplit) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        PillButton("−") { friends = (friends - 1).coerceAtLeast(0) }
                        Text(if (friends == 1) "1 friend" else "$friends friends", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        PillButton("+") { friends = (friends + 1).coerceAtMost(12) }
                    }
                    if (friends > 0) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = names, onValueChange = { names = it }, singleLine = true,
                            placeholder = { Text("Names, comma separated") }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                        )
                        FriendChips(ui, names) { picked, count ->
                            names = picked
                            if (count > friends) friends = count
                        }
                    }
                }
            }
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(".", "0", "<")).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { key ->
                        Box(
                            Modifier.weight(1f).height(58.dp).pressable(haptic = false) { press(key) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (key == "<") {
                                Icon(PaceIcons.Erase, contentDescription = "Delete", tint = look.label, modifier = Modifier.size(26.dp))
                            } else {
                                Text(key, fontFamily = Grotesk, fontSize = 28.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            val ready = paise != null
            Box(
                Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(29.dp))
                    .background(if (ready) look.tint else look.card)
                    .then(
                        if (ready) Modifier.pressable(haptic = false) {
                            paise?.let { repo.addSpend(it, bucket, note.trim(), people(names, friends)) }
                            Haptics.confirm(view)
                            onDone()
                        } else Modifier
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (ready) "Add ${rupees(mine)} to ${bucket.label}" else "Add spend",
                    fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = if (ready) look.onTint else look.secondary,
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
