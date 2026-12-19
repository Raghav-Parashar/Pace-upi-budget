package com.rags.pace.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.rags.pace.core.Snapshot
import com.rags.pace.core.rupees
import com.rags.pace.data.Repo
import com.rags.pace.ui.MainActivity

/** Home-screen widget: safe to spend today, plus what is left for the month. */
class PaceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = Repo.get(context).currentSnapshot()
        provideContent {
            GlanceTheme { WidgetContent(snapshot) }
        }
    }
}

@Composable
private fun WidgetContent(s: Snapshot) {
    val context = LocalContext.current
    val openAdd = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        .putExtra(MainActivity.EXTRA_ADD, true)
    val over = s.safeTodayPaise < 0
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(12.dp)
            .clickable(actionStartActivity(openAdd)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (over) "Over today by" else "Safe today",
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
        )
        Text(
            text = rupees(if (over) -s.safeTodayPaise else s.safeTodayPaise),
            style = TextStyle(
                color = if (over) GlanceTheme.colors.error else GlanceTheme.colors.onSurface,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = "${rupees(s.monthLeftPaise)} left · ${s.daysLeft}d",
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp),
        )
    }
}

class PaceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PaceWidget()
}
