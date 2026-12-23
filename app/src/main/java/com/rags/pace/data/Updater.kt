package com.rags.pace.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.rags.pace.core.UpdateFeed
import com.rags.pace.core.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates Pace from the "Latest build" release of its GitHub repository. Android still
 * shows its own install confirmation each time; only an app store can skip that.
 */
object Updater {
    private const val BASE = "https://github.com/Raghav-Parashar/Pace-upi-budget/releases/download/latest"

    fun installedCode(context: Context): Long =
        PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))

    fun installedName(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            useCaches = false
            instanceFollowRedirects = true
        }

    /** The newer build if there is one, null when up to date. Fails when offline. */
    suspend fun check(context: Context): Result<UpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val connection = open("$BASE/version.txt")
            try {
                val text = connection.inputStream.bufferedReader().use { it.readText() }
                val info = UpdateFeed.parse(text) ?: error("Unreadable update information")
                info.takeIf { it.versionCode > installedCode(context) }
            } finally {
                connection.disconnect()
            }
        }
    }

    /** Downloads the APK into the app's cache. [onProgress] gets 0..1, or -1 when the size is unknown. */
    suspend fun download(context: Context, onProgress: (Float) -> Unit): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(File(context.cacheDir, "updates").apply { mkdirs() }, "pace.apk")
            val connection = open("$BASE/pace.apk")
            try {
                val total = connection.contentLengthLong
                connection.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            done += read
                            onProgress(if (total > 0) done.toFloat() / total else -1f)
                        }
                    }
                }
                if (file.length() < 100_000) error("Download incomplete")
                file
            } finally {
                connection.disconnect()
            }
        }
    }

    /** Hands the downloaded APK to Android's installer. */
    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
