package com.rags.pace.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.rags.pace.core.rupees
import com.rags.pace.data.Prefs
import com.rags.pace.data.Repo
import com.rags.pace.data.WidgetState
import com.rags.pace.ui.MainActivity
import com.rags.pace.ui.lookOf

/**
 * Home-screen widget. Normally shows what is safe to spend today; during an outing
 * it switches to the outing's spend against its cap. Tapping opens the add sheet.
 */
class PaceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = Repo.get(context).widgetState()
        provideContent {
            GlanceTheme { WidgetContent(state) }
        }
    }
}

@Composable
private fun WidgetContent(state: WidgetState) {
    val context = LocalContext.current
    // The widget wears the look chosen in the app.
    val look = lookOf(Prefs.get(context).look.value)
    val s = state.snapshot
    val openAdd = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        .putExtra(MainActivity.EXTRA_ADD, true)

    val outing = state.outing
    val label: String
    val amount: String
    val footer: String
    val over: Boolean
    val progress: Float
    if (outing != null) {
        val left = outing.capPaise - state.outingSpentPaise
        over = left < 0
        label = if (over) "${outing.name}: over by" else "${outing.name}: left"
        amount = rupees(if (over) -left else left)
        footer = "${rupees(state.outingSpentPaise)} of ${rupees(outing.capPaise)}"
        progress = if (outing.capPaise > 0) state.outingSpentPaise.toFloat() / outing.capPaise else 1f
    } else {
        over = s.safeTodayPaise < 0
        label = if (over) "Over today by" else "Safe today"
        amount = rupees(if (over) -s.safeTodayPaise else s.safeTodayPaise)
        footer = "${rupees(s.monthLeftPaise)} left · ${s.daysLeft}d"
        progress = if (s.todayAllowancePaise > 0) s.spentTodayPaise.toFloat() / s.todayAllowancePaise else 1f
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(look.sheet)
            .cornerRadius(24.dp)
            .padding(14.dp)
            .clickable(actionStartActivity(openAdd)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = TextStyle(color = ColorProvider(look.secondary), fontSize = 12.sp),
            maxLines = 1,
        )
        Text(
            text = amount,
            style = TextStyle(
                color = ColorProvider(if (over) Color(0xFFFF453A) else look.label),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Spacer(GlanceModifier.height(4.dp))
        LinearProgressIndicator(
            progress = progress.coerceIn(0f, 1f),
            modifier = GlanceModifier.fillMaxWidth().height(6.dp),
            color = ColorProvider(if (over) Color(0xFFFF453A) else look.tint),
            backgroundColor = ColorProvider(look.track),
        )
        Spacer(GlanceModifier.height(4.dp))
        Text(
            text = footer,
            style = TextStyle(color = ColorProvider(look.secondary), fontSize = 12.sp),
            maxLines = 1,
        )
    }
}

class PaceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PaceWidget()
}
