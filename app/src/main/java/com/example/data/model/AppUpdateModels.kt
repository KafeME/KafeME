package com.example.data.model

import java.io.File

data class AppReleaseInfo(
    val versionName: String,
    val tagName: String,
    val title: String,
    val body: String,
    val publishedAtIso: String?,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long?
)

enum class AppUpdateStatus {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    ERROR
}

sealed interface AppUpdateDownloadState {
    data object Idle : AppUpdateDownloadState
    data class Downloading(
        val progressFraction: Float?,
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : AppUpdateDownloadState
    data class Paused(
        val progressFraction: Float?,
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : AppUpdateDownloadState
    data class ReadyToInstall(val apkFile: File) : AppUpdateDownloadState
    data class NeedsInstallPermission(val apkFile: File) : AppUpdateDownloadState
    data class Error(val message: String) : AppUpdateDownloadState
}

data class AppUpdateUiState(
    val currentVersion: String,
    val status: AppUpdateStatus = AppUpdateStatus.IDLE,
    val latestRelease: AppReleaseInfo? = null,
    val errorMessage: String? = null,
    val showUpdatePopup: Boolean = false,
    val showUpdateDot: Boolean = false,
    val downloadState: AppUpdateDownloadState = AppUpdateDownloadState.Idle
) {
    val isUpdateAvailable: Boolean
        get() = status == AppUpdateStatus.UPDATE_AVAILABLE && latestRelease != null
}

/**
 * Pure Kotlin version comparator and release-note parser so unit tests run cleanly without Android mocks.
 */
object AppVersionUtils {
    private val LEADING_V_REGEX = Regex("^[vV]+")
    private val CLEAN_PREFIX_REGEX = Regex("^[^0-9]*")

    fun normalize(raw: String): String {
        val trimmed = raw.trim()
            .removePrefix("refs/tags/")
            .replace(LEADING_V_REGEX, "")
            .replace(CLEAN_PREFIX_REGEX, "")
        return trimmed.substringBefore('-').substringBefore('+').trim()
    }

    fun parseParts(raw: String): List<Int>? {
        val normalized = normalize(raw)
        if (normalized.isEmpty()) return null
        val tokens = normalized.split('.')
        val parts = ArrayList<Int>(tokens.size)
        for (token in tokens) {
            val digits = token.takeWhile { it.isDigit() }
            if (digits.isEmpty()) return null
            val value = digits.toIntOrNull() ?: return null
            parts.add(value)
        }
        return if (parts.isEmpty()) null else parts
    }

    /**
     * Returns positive if [candidate] > [current], 0 if equal, negative if older.
     * Example: compare("1.0.1", "1.0.0") > 0, compare("1.0.10", "1.0.9") > 0, compare("1.0.0", "1.0") == 0.
     */
    fun compare(candidate: String, current: String): Int {
        val a = parseParts(candidate) ?: return -1
        val b = parseParts(current) ?: return 1
        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            val av = if (i < a.size) a[i] else 0
            val bv = if (i < b.size) b[i] else 0
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }

    fun isNewer(candidate: String, current: String): Boolean {
        val a = parseParts(candidate) ?: return false
        val b = parseParts(current) ?: return true
        return compare(a.joinToString("."), b.joinToString(".")) > 0
    }

    fun formatBytes(bytes: Long?): String? {
        if (bytes == null || bytes <= 0L) return null
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(java.util.Locale.US, "%.1f MB", mb)
        } else {
            val kb = bytes.toDouble() / 1024.0
            String.format(java.util.Locale.US, "%.0f KB", kb)
        }
    }
}

sealed interface ReleaseNoteLine {
    data class Heading(val text: String) : ReleaseNoteLine
    data class Bullet(val text: String) : ReleaseNoteLine
    data class Paragraph(val text: String) : ReleaseNoteLine
}

object ReleaseNotesParser {
    private val HEADING_REGEX = Regex("^#{1,6}\\s+(.+)$")
    private val BULLET_REGEX = Regex("^[-*•]\\s+(.+)$")
    private val NUMBERED_REGEX = Regex("^\\d+[.)]\\s+(.+)$")

    fun parse(markdown: String): List<ReleaseNoteLine> {
        if (markdown.isBlank()) return emptyList()
        val lines = mutableListOf<ReleaseNoteLine>()
        for (rawLine in markdown.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed == "---" || trimmed == "***") continue
            val heading = HEADING_REGEX.matchEntire(trimmed)
            if (heading != null) {
                lines.add(ReleaseNoteLine.Heading(stripInlineMarkdown(heading.groupValues[1])))
                continue
            }
            val bullet = BULLET_REGEX.matchEntire(trimmed) ?: NUMBERED_REGEX.matchEntire(trimmed)
            if (bullet != null) {
                lines.add(ReleaseNoteLine.Bullet(stripInlineMarkdown(bullet.groupValues[1])))
                continue
            }
            lines.add(ReleaseNoteLine.Paragraph(stripInlineMarkdown(trimmed)))
        }
        return lines
    }

    private fun stripInlineMarkdown(text: String): String {
        return text
            .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
            .replace(Regex("__(.+?)__"), "$1")
            .replace(Regex("`(.+?)`"), "$1")
            .replace(Regex("\\[(.+?)\\]\\((.+?)\\)"), "$1")
            .trim()
    }
}
