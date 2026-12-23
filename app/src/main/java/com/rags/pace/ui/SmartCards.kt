package com.rags.pace.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rags.pace.core.Ask
import com.rags.pace.core.AskItem
import com.rags.pace.core.rupees
import com.rags.pace.data.Txn
import com.rags.pace.data.localDate

/** Insights: where Daily money is likely to end the cycle, as a range. */
@Composable
fun ForecastCard(ui: Ui) {
    val look = LocalLook.current
    val forecast = ui.forecast ?: return
    GroupHeader("Forecast")
    PaceCard {
        val low = forecast.lowPaise
        val high = forecast.highPaise
        Text(
            when {
                low >= 0 -> "On course to finish with ${rupees(low)} to ${rupees(high)} of daily money left."
                high < 0 -> "On course to run short by ${rupees(-high)} to ${rupees(-low)} of daily money."
                else -> "Could go either way: from ${rupees(-low)} short to ${rupees(high)} left."
            },
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (high < 0) MaterialTheme.colorScheme.error else look.label,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Projected from your daily spending so far this cycle. The range is wider when your days vary more.",
            fontSize = 13.sp,
            color = look.secondary,
        )
    }
}

/** Insights: ask about spending in plain words. Answered on the phone, from the logged entries. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskCard(ui: Ui) {
    val look = LocalLook.current
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    val items = remember(ui.txns, ui.categories) {
        ui.txns.filter { it.kind == Txn.KIND_SPEND }
            .map { AskItem(it.localDate(), it.sharePaise, ui.categoryOf(it), it.label) }
    }
    fun ask(text: String) {
        question = text
        answer = Ask.answer(text, items, ui.today)
    }

    GroupHeader("Ask")
    PaceCard {
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            placeholder = { Text("How much on food this week?") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { ask(question) }),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Food this week", "Biggest spend this month", "Average a day last 7 days", "Travel this month").forEach { example ->
                SuggestionChip(onClick = { ask(example) }, label = { Text(example) })
            }
        }
        if (answer.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(answer, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
