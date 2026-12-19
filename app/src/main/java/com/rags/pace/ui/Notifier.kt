package com.rags.pace.ui

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.rags.pace.R
import com.rags.pace.core.Bucket
import com.rags.pace.core.Snapshot
import com.rags.pace.core.rupees
import com.rags.pace.data.Txn

object Notifier {
    private const val CHANNEL = "payments"

    /** Posted after every logged payment: what was spent and what is left. */
    fun paymentLogged(context: Context, txn: Txn, s: Snapshot) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Payments", NotificationManager.IMPORTANCE_DEFAULT)
        )

        val where = txn.payee.ifBlank { txn.note }.ifBlank { Bucket.of(txn.bucket).label }
        val today = if (s.safeTodayPaise >= 0) {
            "${rupees(s.safeTodayPaise)} left today"
        } else {
            "${rupees(-s.safeTodayPaise)} over today, ${rupees(s.tomorrowAllowancePaise)} a day from tomorrow"
        }
        val lines = buildList {
            add(today)
            add("${rupees(s.monthLeftPaise)} left for ${s.daysLeft} days")
            if (Bucket.of(txn.bucket) == Bucket.OUTING) add("Outing bucket: ${rupees(s.outingLeftPaise)} left")
            s.runOutDate?.let { add("At this pace the money runs out on ${it.dayOfMonth} ${it.month.name.lowercase().replaceFirstChar { c -> c.uppercase() }}") }
        }

        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_pace)
            .setContentTitle("${rupees(txn.amountPaise)} · $where")
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(txn.timeMillis.toInt(), notification)
        } catch (e: SecurityException) {
            // Permission was revoked between the check and the post; nothing to do.
        }
    }
}
