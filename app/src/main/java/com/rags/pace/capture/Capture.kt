package com.rags.pace.capture

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.service.quicksettings.TileService
import com.rags.pace.core.MailFilter
import com.rags.pace.data.Prefs
import com.rags.pace.data.Repo
import com.rags.pace.ui.MainActivity

/**
 * Reads notifications from a short list of apps: Google Pay, the SMS app, Gmail and
 * the bank's own app. Reading the SMS app's notification avoids needing SMS permission.
 * Everything else on the phone is ignored.
 */
class NotifListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        val kind = kindOf(pkg) ?: return

        val extras = sbn.notification.extras
        if (kind == "email") {
            // Gmail prints the mailbox on each notification when several accounts are signed in.
            val account = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
            if (!MailFilter.allowed(Prefs.get(applicationContext).gmailAccount.value, account)) return
        }
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val parts = listOfNotNull(
            extras.getCharSequence(Notification.EXTRA_TEXT),
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT),
        ) + extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty()
        val text = parts.map { it.toString().trim() }.filter { it.isNotEmpty() }.distinct().joinToString(" | ")
        if (title.isBlank() && text.isBlank()) return

        Repo.get(applicationContext).onCapture(pkg, kind, title, text, sbn.postTime)
    }

    private fun kindOf(pkg: String): String? = when {
        pkg == "com.google.android.apps.nbu.paisa.user" -> "upi_app"
        pkg == "com.phonepe.app" || pkg == "net.one97.paytm" || pkg == "in.org.npci.upiapp" -> "upi_app"
        pkg == "com.google.android.apps.messaging" -> "sms"
        pkg == "com.google.android.gm" -> "email"
        pkg.contains("dcb", ignoreCase = true) -> "bank_app"
        else -> null
    }
}

/** Quick-settings tile that opens the add-spend dialog in one tap. */
class AddTileService : TileService() {
    override fun onClick() {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(MainActivity.EXTRA_ADD, true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this, 1, intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}
