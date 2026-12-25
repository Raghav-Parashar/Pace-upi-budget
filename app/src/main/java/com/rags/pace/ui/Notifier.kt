package com.rags.pace.ui

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.rags.pace.R
import com.rags.pace.core.Bucket
import com.rags.pace.core.Category
import com.rags.pace.core.Snapshot
import com.rags.pace.core.rupees
import com.rags.pace.data.Outing
import com.rags.pace.data.Repo
import com.rags.pace.data.Txn
import com.rags.pace.data.WidgetState
import com.rags.pace.widget.PaceWidget
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

fun LocalDate.short(): String = "$dayOfMonth " + month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }

object Notifier {
    private const val PAYMENTS = "payments"
    private const val OUTING = "outing"
    private const val BRIEF = "brief"
    private const val OUTING_ID = 9001
    private const val BRIEF_ID = 9002

    const val ACTION_BUCKET = "com.rags.pace.SET_BUCKET"
    const val ACTION_CATEGORY = "com.rags.pace.SET_CATEGORY"
    const val ACTION_TOPUP = "com.rags.pace.TOPUP"
    const val ACTION_OWN = "com.rags.pace.OWN_ACCOUNT"
    const val ACTION_END_OUTING = "com.rags.pace.END_OUTING"
    const val ACTION_START_OUTING = "com.rags.pace.START_OUTING"
    private const val SUGGEST_ID = 9003
    const val EXTRA_TXN = "txn"
    const val EXTRA_BUCKET = "bucket"
    const val EXTRA_CATEGORY = "category"
    const val EXTRA_NOTIFICATION = "nid"

    private fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun channel(context: Context, id: String, name: String, importance: Int) {
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(id, name, importance))
    }

    private fun post(context: Context, id: Int, notification: Notification) {
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            // Permission was revoked between the check and the post; nothing to do.
        }
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(context: Context, requestCode: Int, intent: Intent): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode, intent.setClass(context, ActionReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /**
     * After every logged payment: what it cost, what is left, and one-tap fixes. The buttons move it to
     * another bucket, or, when Pace could not tell what it was for, offer the likeliest [options].
     */
    fun paymentLogged(
        context: Context,
        txn: Txn,
        state: WidgetState,
        extra: String? = null,
        options: List<Category> = emptyList(),
    ) {
        if (!allowed(context)) return
        channel(context, PAYMENTS, "Payments", NotificationManager.IMPORTANCE_DEFAULT)
        val s = state.snapshot
        val bucket = Bucket.of(txn.bucket)
        val id = txn.id.toInt()

        val lines = buildList {
            when {
                bucket == Bucket.OUTING && state.outing != null ->
                    add("Outing: ${rupees(state.outingSpentPaise)} of ${rupees(state.outing.capPaise)}")
                bucket == Bucket.OUTING -> add("Outing bucket: ${rupees(s.outingLeftPaise)} left")
                s.safeTodayPaise >= 0 -> add("${rupees(s.safeTodayPaise)} left today")
                else -> add("${rupees(-s.safeTodayPaise)} over today. ${rupees(s.tomorrowAllowancePaise)} a day from tomorrow")
            }
            add("${rupees(s.monthLeftPaise)} left for ${s.daysLeft} days")
            if (extra != null) add(extra)
            if (options.isNotEmpty()) add("What was this for? Pace remembers your answer for ${txn.label}.")
            s.runOutDate?.let { add("At this pace daily money runs out on ${it.short()}") }
        }

        val builder = NotificationCompat.Builder(context, PAYMENTS)
            .setSmallIcon(R.drawable.ic_pace)
            .setContentTitle("${rupees(txn.sharePaise)} · ${txn.label} · ${bucket.label}")
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setContentIntent(openApp(context))
            .setAutoCancel(true)

        if (options.isNotEmpty()) {
            options.forEachIndexed { index, category ->
                val intent = Intent(ACTION_CATEGORY)
                    .putExtra(EXTRA_TXN, txn.id)
                    .putExtra(EXTRA_CATEGORY, category.name)
                    .putExtra(EXTRA_NOTIFICATION, id)
                builder.addAction(0, category.label, action(context, id * 10 + 5 + index, intent))
            }
        } else {
            // Offer the two most likely corrections so a wrong bucket is one tap to fix.
            listOf(Bucket.DAILY, Bucket.OUTING, Bucket.BUFFER).filter { it != bucket }.take(2)
                .forEachIndexed { index, other ->
                    val intent = Intent(ACTION_BUCKET)
                        .putExtra(EXTRA_TXN, txn.id)
                        .putExtra(EXTRA_BUCKET, other.name)
                        .putExtra(EXTRA_NOTIFICATION, id)
                    builder.addAction(0, "Move to ${other.label}", action(context, id * 10 + index, intent))
                }
        }
        post(context, id, builder.build())
    }

    /** Stays in the shade while an outing is active, showing spend against the cap. */
    fun outing(context: Context, outing: Outing, spentPaise: Long) {
        if (!allowed(context)) return
        channel(context, OUTING, "Active outing", NotificationManager.IMPORTANCE_LOW)
        val left = outing.capPaise - spentPaise
        val text = if (left >= 0) "${rupees(left)} left of ${rupees(outing.capPaise)}"
        else "${rupees(-left)} over the ${rupees(outing.capPaise)} cap"
        val notification = NotificationCompat.Builder(context, OUTING)
            .setSmallIcon(R.drawable.ic_pace)
            .setContentTitle("${outing.name}: ${rupees(spentPaise)} spent")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(
                1000,
                if (outing.capPaise > 0) (spentPaise * 1000 / outing.capPaise).toInt().coerceIn(0, 1000) else 1000,
                false,
            )
            .setContentIntent(openApp(context))
            .addAction(0, "End outing", action(context, OUTING_ID, Intent(ACTION_END_OUTING)))
            .build()
        post(context, OUTING_ID, notification)
    }

    /** Several payments close together: offer to treat them as an outing. */
    fun outingSuggestion(context: Context, spentPaise: Long, count: Int) {
        if (!allowed(context)) return
        channel(context, PAYMENTS, "Payments", NotificationManager.IMPORTANCE_DEFAULT)
        val intent = Intent(ACTION_START_OUTING).putExtra(EXTRA_NOTIFICATION, SUGGEST_ID)
        val notification = NotificationCompat.Builder(context, PAYMENTS)
            .setSmallIcon(R.drawable.ic_pace)
            .setContentTitle("Out somewhere?")
            .setContentText("$count payments, ${rupees(spentPaise)} in the last few hours. Count them as an outing?")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "$count payments, ${rupees(spentPaise)} in the last few hours. Starting an outing moves them to the " +
                        "Outing bucket and tracks the rest against a cap."
                )
            )
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .addAction(0, "Start outing", action(context, SUGGEST_ID, intent))
            .build()
        post(context, SUGGEST_ID, notification)
    }

    /** Takes down the notification of an entry that no longer counts as a payment. */
    fun cancelPayment(context: Context, id: Long) = NotificationManagerCompat.from(context).cancel(id.toInt())

    fun cancelOuting(context: Context) = NotificationManagerCompat.from(context).cancel(OUTING_ID)

    /** Money arrived that settles no split. It is logged already; the buttons say what it was. */
    fun moneyIn(context: Context, txn: Txn) {
        if (!allowed(context)) return
        channel(context, PAYMENTS, "Payments", NotificationManager.IMPORTANCE_DEFAULT)
        val id = txn.id.toInt()
        fun choice(name: String) = Intent(name).putExtra(EXTRA_TXN, txn.id).putExtra(EXTRA_NOTIFICATION, id)
        val notification = NotificationCompat.Builder(context, PAYMENTS)
            .setSmallIcon(R.drawable.ic_pace)
            .setContentTitle("${rupees(txn.amountPaise)} received" + if (txn.payee.isBlank()) "" else " from ${txn.payee}")
            .setContentText("Logged as money in. Add it to this month's budget?")
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .addAction(0, "Add to budget", action(context, id * 10, choice(ACTION_TOPUP)))
            .addAction(0, "My own account", action(context, id * 10 + 1, choice(ACTION_OWN)))
            .build()
        post(context, id, notification)
    }

    /** One line each morning: today's share and where the month stands. */
    fun brief(context: Context, s: Snapshot, extra: String? = null) {
        if (!allowed(context)) return
        channel(context, BRIEF, "Morning brief", NotificationManager.IMPORTANCE_LOW)
        val pace = when {
            s.bankedPaise >= 0 -> "${rupees(s.bankedPaise)} ahead of pace"
            else -> "${rupees(-s.bankedPaise)} behind pace"
        }
        val notification = NotificationCompat.Builder(context, BRIEF)
            .setSmallIcon(R.drawable.ic_pace)
            .setContentTitle("Today: ${rupees(s.todayAllowancePaise)}")
            .setContentText("$pace · ${rupees(s.monthLeftPaise)} left for ${s.daysLeft} days")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    listOfNotNull("$pace · ${rupees(s.monthLeftPaise)} left for ${s.daysLeft} days", extra).joinToString("\n")
                )
            )
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build()
        post(context, BRIEF_ID, notification)
    }
}

/** Handles the buttons on Pace's own notifications. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repo = Repo.get(context)
        when (intent.action) {
            Notifier.ACTION_BUCKET -> repo.setBucketById(
                intent.getLongExtra(Notifier.EXTRA_TXN, -1),
                Bucket.of(intent.getStringExtra(Notifier.EXTRA_BUCKET)),
            )
            Notifier.ACTION_CATEGORY -> Category.of(intent.getStringExtra(Notifier.EXTRA_CATEGORY))?.let {
                repo.setCategoryById(intent.getLongExtra(Notifier.EXTRA_TXN, -1), it.name)
            }
            Notifier.ACTION_TOPUP -> repo.setAddsToBudget(intent.getLongExtra(Notifier.EXTRA_TXN, -1), true)
            Notifier.ACTION_OWN -> repo.setOwnAccountById(intent.getLongExtra(Notifier.EXTRA_TXN, -1))
            Notifier.ACTION_END_OUTING -> repo.endOuting()
            Notifier.ACTION_START_OUTING -> repo.startOutingFromRecent()
        }
        val id = intent.getIntExtra(Notifier.EXTRA_NOTIFICATION, 0)
        if (id != 0) NotificationManagerCompat.from(context).cancel(id)
    }
}

/** Posts the morning brief and refreshes the widget for the new day. */
class BriefWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = Repo.get(applicationContext)
        Notifier.brief(applicationContext, repo.currentSnapshot(), repo.plannedDueSoon())
        runCatching { PaceWidget().updateAll(applicationContext) }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val now = LocalDateTime.now()
            var next = now.withHour(8).withMinute(0).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val request = PeriodicWorkRequestBuilder<BriefWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("morning-brief", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
