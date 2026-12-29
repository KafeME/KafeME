package com.example.data.model

import java.io.File

enum class UpdateChannel(val label: String, val description: String) {
    STABLE("Stable", "Tested releases recommended for everyone"),
    BETA("Beta", "Early access to upcoming features and fixes")
}

data class AppReleaseInfo(
    val versionName: String,
    val tagName: String,
    val title: String,
    val body: String,
    val publishedAtIso: String?,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long?,
    val isPrerelease: Boolean = false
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

    private data class ParsedVersion(
        val core: List<Int>,
        val prerelease: List<String>
    )

    fun normalize(raw: String): String {
        val trimmed = raw.trim()
            .removePrefix("refs/tags/")
            .replace(LEADING_V_REGEX, "")
            .replace(CLEAN_PREFIX_REGEX, "")
        return trimmed.substringBefore('-').substringBefore('+').trim()
    }

    /**
     * Normalizes a version/tag while preserving any SemVer prerelease suffix (e.g. "v1.0.23-beta.1" -> "1.0.23-beta.1").
     */
    fun normalizeFull(raw: String): String {
        val trimmed = raw.trim()
            .removePrefix("refs/tags/")
            .replace(LEADING_V_REGEX, "")
            .replace(CLEAN_PREFIX_REGEX, "")
            .substringBefore('+')
            .trim()
        val dashIdx = trimmed.indexOf('-')
        return if (dashIdx >= 0) {
            val core = trimmed.substring(0, dashIdx).trim()
            val pre = trimmed.substring(dashIdx + 1).trim()
            if (core.isEmpty()) "" else if (pre.isEmpty()) core else "$core-$pre"
        } else {
            trimmed
        }
    }

    fun isPrerelease(raw: String): Boolean {
        val full = normalizeFull(raw)
        return full.contains('-')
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

    private fun parseFull(raw: String): ParsedVersion? {
        val full = normalizeFull(raw)
        if (full.isEmpty()) return null
        val coreParts = parseParts(full) ?: return null
        val dashIdx = full.indexOf('-')
        val preParts = if (dashIdx >= 0) {
            full.substring(dashIdx + 1)
                .split('.', '-')
                .map { it.trim().lowercase(java.util.Locale.US) }
                .filter { it.isNotEmpty() }
        } else {
            emptyList()
        }
        return ParsedVersion(core = coreParts, prerelease = preParts)
    }

    private fun comparePrerelease(a: List<String>, b: List<String>): Int {
        if (a.isEmpty() && b.isEmpty()) return 0
        // Per SemVer: a normal release (no prerelease) has higher precedence than a prerelease.
        if (a.isEmpty()) return 1
        if (b.isEmpty()) return -1
        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            if (i >= a.size) return -1
            if (i >= b.size) return 1
            val ai = a[i]
            val bi = b[i]
            if (ai == bi) continue
            val aNum = ai.toIntOrNull()
            val bNum = bi.toIntOrNull()
            return when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                aNum != null -> -1
                bNum != null -> 1
                else -> ai.compareTo(bi)
            }
        }
        return 0
    }

    /**
     * Returns positive if [candidate] > [current], 0 if equal, negative if older.
     * Supports SemVer prerelease precedence: 1.0.23-beta.1 < 1.0.23-beta.2 < 1.0.23 < 1.0.24-beta.1.
     */
    fun compare(candidate: String, current: String): Int {
        val a = parseFull(candidate) ?: return -1
        val b = parseFull(current) ?: return 1
        val maxLen = maxOf(a.core.size, b.core.size)
        for (i in 0 until maxLen) {
            val av = if (i < a.core.size) a.core[i] else 0
            val bv = if (i < b.core.size) b.core[i] else 0
            if (av != bv) return av.compareTo(bv)
        }
        return comparePrerelease(a.prerelease, b.prerelease)
    }

    fun isNewer(candidate: String, current: String): Boolean {
        if (parseFull(candidate) == null) return false
        if (parseFull(current) == null) return true
        return compare(candidate, current) > 0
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

enum class PatchNoteCategory(val title: String) {
    HOTFIXES("Hotfixes"),
    FEATURES("Features"),
    FIXES("Fixes"),
    DETAILS("Technical details")
}

data class CategorizedPatchNotes(
    val hotfixes: List<String> = emptyList(),
    val features: List<String> = emptyList(),
    val fixes: List<String> = emptyList(),
    val details: List<String> = emptyList(),
    val isHotfixOnly: Boolean = false
) {
    val isEmpty: Boolean
        get() = sections().isEmpty()

    fun previewLine(): String? =
        if (isHotfixOnly) {
            hotfixes.firstOrNull()
        } else {
            features.firstOrNull()
                ?: fixes.firstOrNull()
                ?: details.firstOrNull()
        }

    fun sections(): List<Pair<PatchNoteCategory, List<String>>> = buildList {
        if (isHotfixOnly) {
            if (hotfixes.isNotEmpty()) add(PatchNoteCategory.HOTFIXES to hotfixes)
        } else {
            if (features.isNotEmpty()) add(PatchNoteCategory.FEATURES to features)
            if (fixes.isNotEmpty()) add(PatchNoteCategory.FIXES to fixes)
            if (details.isNotEmpty()) add(PatchNoteCategory.DETAILS to details)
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
    private val PREFIX_HOTFIX_REGEX = Regex("^(?:hotfix|critical|urgent)\\s*[:\\-]\\s*", RegexOption.IGNORE_CASE)
    private val PREFIX_FEATURE_REGEX = Regex("^(?:feat(?:ure)?|new|added)\\s*[:\\-]\\s*", RegexOption.IGNORE_CASE)
    private val PREFIX_FIX_REGEX = Regex("^(?:bug\\s*fix|fix(?:ed)?)\\s*[:\\-]\\s*", RegexOption.IGNORE_CASE)
    private val WHATS_NEW_HEADING_REGEX = Regex("^what['’]?s\\s+new\\b.*$", RegexOption.IGNORE_CASE)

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

    fun parseCategorized(markdown: String): CategorizedPatchNotes {
        if (markdown.isBlank()) return CategorizedPatchNotes()
        val hotfixes = ArrayList<String>()
        val features = ArrayList<String>()
        val fixes = ArrayList<String>()
        val details = ArrayList<String>()
        val seen = HashSet<String>()

        var currentSection: PatchNoteCategory? = null
        var sawExplicitHotfixHeading = false

        fun addItem(category: PatchNoteCategory, rawText: String) {
            var cleaned = stripInlineMarkdown(rawText)
                .replace(Regex("^[\\p{So}\\p{Sk}\\s]+"), "")
                .trim()
            when (category) {
                PatchNoteCategory.HOTFIXES -> cleaned = cleaned.replace(PREFIX_HOTFIX_REGEX, "").trim()
                PatchNoteCategory.FEATURES -> cleaned = cleaned.replace(PREFIX_FEATURE_REGEX, "").trim()
                PatchNoteCategory.FIXES -> cleaned = cleaned.replace(PREFIX_FIX_REGEX, "").trim()
                PatchNoteCategory.DETAILS -> Unit
            }
            if (cleaned.isBlank()) return
            val dedupeKey = "${category.name}:${cleaned.lowercase(java.util.Locale.US)}"
            if (!seen.add(dedupeKey)) return
            when (category) {
                PatchNoteCategory.HOTFIXES -> hotfixes.add(cleaned)
                PatchNoteCategory.FEATURES -> features.add(cleaned)
                PatchNoteCategory.FIXES -> fixes.add(cleaned)
                PatchNoteCategory.DETAILS -> details.add(cleaned)
            }
        }

        for (rawLine in markdown.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed == "---" || trimmed == "***") continue

            val headingMatch = HEADING_REGEX.matchEntire(trimmed)
            if (headingMatch != null) {
                val headingText = stripInlineMarkdown(headingMatch.groupValues[1])
                if (WHATS_NEW_HEADING_REGEX.matches(headingText)) {
                    currentSection = null
                    continue
                }
                currentSection = classifyHeading(headingText)
                if (currentSection == PatchNoteCategory.HOTFIXES) {
                    sawExplicitHotfixHeading = true
                }
                continue
            }

            // Support bare section labels like "Hotfix:" or "Technical Details:"
            if (trimmed.endsWith(":") && trimmed.length <= 32) {
                val labelSection = classifyHeading(trimmed.removeSuffix(":"))
                if (labelSection != null) {
                    currentSection = labelSection
                    if (currentSection == PatchNoteCategory.HOTFIXES) {
                        sawExplicitHotfixHeading = true
                    }
                    continue
                }
            }

            val bulletMatch = BULLET_REGEX.matchEntire(trimmed) ?: NUMBERED_REGEX.matchEntire(trimmed)
            val content = bulletMatch?.groupValues?.get(1) ?: trimmed
            val plain = stripInlineMarkdown(content)
            if (plain.isBlank() || WHATS_NEW_HEADING_REGEX.matches(plain)) continue

            val resolvedCategory = currentSection ?: classifyItemText(plain)
            addItem(resolvedCategory, plain)
        }

        // Hotfixes are strictly exclusive:
        // - If explicitly chosen (or if the release contains only hotfix entries), show ONLY Hotfixes.
        // - Otherwise, Hotfixes must NOT appear alongside Features/Fixes (fold any hotfix-matched items into Fixes).
        val hasRegularEntries = features.isNotEmpty() || fixes.isNotEmpty() || details.isNotEmpty()
        return if ((sawExplicitHotfixHeading && hotfixes.isNotEmpty()) || (hotfixes.isNotEmpty() && !hasRegularEntries)) {
            CategorizedPatchNotes(
                hotfixes = hotfixes,
                isHotfixOnly = true
            )
        } else {
            val mergedFixes = ArrayList<String>(fixes.size + hotfixes.size)
            val fixSeen = HashSet<String>()
            for (item in fixes + hotfixes) {
                if (fixSeen.add(item.lowercase(java.util.Locale.US))) {
                    mergedFixes.add(item)
                }
            }
            CategorizedPatchNotes(
                features = features,
                fixes = mergedFixes,
                details = details,
                isHotfixOnly = false
            )
        }
    }

    private fun classifyHeading(rawHeading: String): PatchNoteCategory? {
        val h = rawHeading.lowercase(java.util.Locale.US)
        return when {
            h.contains("hotfix") || h.contains("critical") || h.contains("urgent") -> PatchNoteCategory.HOTFIXES
            h.contains("feature") || h.contains("added") || h.contains("new") || h.contains("enhancement") -> PatchNoteCategory.FEATURES
            h.contains("fix") || h.contains("bug") || h.contains("resolved") -> PatchNoteCategory.FIXES
            h.contains("technical") || h.contains("detail") || h.contains("other") || h.contains("note") -> PatchNoteCategory.DETAILS
            else -> null
        }
    }

    private fun classifyItemText(text: String): PatchNoteCategory {
        val lower = text.lowercase(java.util.Locale.US)
        return when {
            PREFIX_HOTFIX_REGEX.containsMatchIn(text) ||
                Regex("\\b(hotfix|crash|crashes|anr|not responding|corrupted|refuse[sd]? to open|freeze[sd]?|deadlock)\\b")
                    .containsMatchIn(lower) -> PatchNoteCategory.HOTFIXES

            PREFIX_FIX_REGEX.containsMatchIn(text) ||
                Regex("^(fix|fixed|resolve|resolved|prevent|correct|clamp|stop|repair|restore|sync|adjust|tune|harden|tighten)\\b")
                    .containsMatchIn(lower) -> PatchNoteCategory.FIXES

            PREFIX_FEATURE_REGEX.containsMatchIn(text) ||
                Regex("^(add|added|introduce|implement|support|integrate|overhaul|revamp|redesign|enable|allow|upgrade|queue|rename|move)\\b")
                    .containsMatchIn(lower) -> PatchNoteCategory.FEATURES

            else -> PatchNoteCategory.DETAILS
        }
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
