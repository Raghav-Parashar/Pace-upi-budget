package com.rags.pace.core

/** What the latest published build is, as read from the small text file beside the APK. */
data class UpdateInfo(val versionCode: Long, val versionName: String, val notes: String)

object UpdateFeed {
    /** Line 1 is the version code, line 2 the version name, the rest is what changed. */
    fun parse(text: String): UpdateInfo? {
        val lines = text.trim().lines()
        val code = lines.getOrNull(0)?.trim()?.toLongOrNull() ?: return null
        val name = lines.getOrNull(1)?.trim().orEmpty()
        if (name.isEmpty()) return null
        return UpdateInfo(code, name, lines.drop(2).joinToString("\n").trim())
    }
}
