package com.rags.pace.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rags.pace.core.Config
import com.rags.pace.core.rupees
import com.rags.pace.data.Profile
import com.rags.pace.data.Repo
import com.rags.pace.data.Split
import java.util.Locale

/** One message covering everything a friend owes, with a UPI link for the total when possible. */
fun friendReminder(profile: Profile, person: String, bills: List<Pair<String, Long>>): String {
    val total = bills.sumOf { it.second }
    val amount = String.format(Locale.US, "%.2f", total / 100.0)
    val list = bills.joinToString(", ") { (what, paise) -> "$what ${rupees(paise)}" }
    val base = if (bills.size == 1) "Hi $person, your share for ${bills[0].first} is ₹$amount."
    else "Hi $person, you owe me ₹$amount in total: $list."
    if (profile.upiId.isBlank()) return base
    val link = "upi://pay?pa=${android.net.Uri.encode(profile.upiId)}" +
        "&pn=${android.net.Uri.encode(profile.name.ifBlank { "Pace" })}&am=$amount&cu=INR"
    return "$base Pay to ${profile.upiId} on any UPI app.\n$link"
}

/** Activity: what each friend owes in total across all unpaid shares. */
@Composable
fun FriendsGroup(ui: Ui, repo: Repo) {
    val look = LocalLook.current
    val context = LocalContext.current
    val byPerson: List<Pair<String, List<Split>>> = ui.openSplits
        .groupBy { it.person.trim().lowercase() }
        .map { (_, list) -> list.first().person to list }
        .sortedByDescending { (_, list) -> list.sumOf { it.paise } }

    GroupHeader("Owed to you · ${rupees(ui.owedPaise)}")
    Group {
        byPerson.forEachIndexed { index, (person, list) ->
            if (index > 0) RowDivider()
            val bills = list.map { (ui.txn(it.txnId)?.label ?: "a shared bill") to it.paise }
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("$person · ${rupees(list.sumOf { it.paise })}", fontSize = 17.sp)
                    Text(
                        if (bills.size == 1) bills[0].first else "${bills.size} bills: " + bills.joinToString(", ") { it.first },
                        fontSize = 13.sp,
                        color = look.secondary,
                        maxLines = 1,
                    )
                }
                TextButton(onClick = { shareText(context, friendReminder(ui.profile, person, bills)) }) { Text("Remind") }
                TextButton(onClick = { repo.settleAll(person) }) { Text("Paid", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

/** Names of friends from earlier splits, to tap instead of typing. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FriendChips(ui: Ui, names: String, onPick: (String, Int) -> Unit) {
    val known = remember(ui.splits) {
        ui.splits.map { it.person.trim() }.filterNot { it.startsWith("Friend ") || it.isEmpty() }
            .distinctBy { it.lowercase() }.take(8)
    }
    val typed = names.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    val rest = known.filter { name -> typed.none { it.equals(name, ignoreCase = true) } }
    if (rest.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        rest.forEach { name ->
            SuggestionChip(
                onClick = {
                    val next = typed + name
                    onPick(next.joinToString(", "), next.size)
                },
                label = { Text(name) },
            )
        }
    }
}

/** First run: three answers build the whole budget. */
@Composable
fun WelcomeScreen(onStart: (Config) -> Unit) {
    val look = LocalLook.current
    var budget by remember { mutableStateOf("") }
    var outing by remember { mutableStateOf("") }
    var startDay by remember { mutableStateOf("1") }

    val b = toPaise(budget)
    val o = if (outing.isBlank()) 0L else toPaise(outing)
    val day = startDay.trim().toIntOrNull()?.takeIf { it in 1..28 }
    val config = if (b != null && o != null && day != null && o < b) {
        // Most of what is left after outings goes to daily living; the rest is the cushion.
        val daily = ((b - o) * 85 / 100) / 5_000 * 5_000
        Config(budgetPaise = b, dailyPaise = daily, outingPaise = o, fixedPaise = 0, cycleStartDay = day)
    } else null

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LargeTitle("Welcome to Pace", "Three questions")
        Text(
            "Pace turns a monthly amount into one number: what you can safely spend today.",
            fontSize = 17.sp,
            color = look.secondary,
        )
        OutlinedTextField(
            value = budget,
            onValueChange = { budget = it },
            label = { Text("How much do you get for the month?") },
            prefix = { Text("₹") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = outing,
            onValueChange = { outing = it },
            label = { Text("How much of it for outings?") },
            prefix = { Text("₹") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = startDay,
            onValueChange = { startDay = it },
            label = { Text("Which day of the month does the money arrive? (1 to 28)") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        if (config != null) {
            PaceCard {
                Text("About ${rupees(config.dailyPaise / 30)} a day", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Daily ${rupees(config.dailyPaise)} · Outings ${rupees(config.outingPaise)} · Buffer ${rupees(config.bufferPaise)}. " +
                        "You can change all of this later in Settings.",
                    fontSize = 14.sp,
                    color = look.secondary,
                )
            }
        }
        PillButton(
            if (config != null) "Start" else "Fill in the amounts to start",
            Modifier.fillMaxWidth(),
            filled = config != null,
        ) { config?.let(onStart) }
    }
}
