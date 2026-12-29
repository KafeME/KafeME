package com.example.data.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.data.model.AppReleaseInfo
import com.example.data.model.AppVersionUtils
import com.example.data.model.UpdateChannel
import java.io.File
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

object AppUpdateManager {
    const val GITHUB_ORG_URL = "https://github.com/KafeME"
    const val GITHUB_REPO_URL = "https://github.com/KafeME/KafeME"
    const val GITHUB_RELEASES_URL = "https://github.com/KafeME/KafeME/releases"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/KafeME/KafeME/releases/latest"
    private const val ALL_RELEASES_API = "https://api.github.com/repos/KafeME/KafeME/releases?per_page=15"
    private const val LATEST_RELEASE_WEB = "https://github.com/KafeME/KafeME/releases/latest"
    const val SNOOZE_DURATION_MS = 24L * 60L * 60L * 1000L

    private val ALLOWED_DOWNLOAD_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "raw.githubusercontent.com"
    )

    private val RELEASE_TAG_REGEX = Regex("/releases/tag/([^/?#\"'\\s]+)")
    private val MARKDOWN_BODY_REGEX = Regex(
        """<div[^>]*class="[^"]*markdown-body[^"]*"[^>]*>(.*?)</div>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    suspend fun checkForUpdate(
        currentVersion: String,
        channel: UpdateChannel = UpdateChannel.STABLE
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val userAgent = "KafeME-Android/${AppVersionUtils.normalizeFull(currentVersion).ifEmpty { "1.0.0" }}"
        var lastError: String? = null

        // 1) Try GitHub Releases REST API with a retry (handles transient mobile socket drops / 5G handoffs).
        for (attempt in 1..2) {
            val apiResult = when (channel) {
                UpdateChannel.STABLE -> fetchLatestViaApi(currentVersion, userAgent)
                UpdateChannel.BETA -> fetchLatestBetaViaApi(currentVersion, userAgent)
            }
            when (apiResult) {
                is UpdateCheckResult.UpdateAvailable,
                UpdateCheckResult.UpToDate -> return@withContext apiResult
                is UpdateCheckResult.Error -> {
                    lastError = apiResult.message
                    if (attempt < 2) delay(650L)
                }
            }
        }

        // 2) Fallback to github.com HTML pages (bypasses api.github.com IP hiccups and rate limits).
        val webResult = when (channel) {
            UpdateChannel.STABLE -> fetchLatestViaWebRedirect(currentVersion, userAgent)
            UpdateChannel.BETA -> fetchLatestBetaViaWebPage(currentVersion, userAgent)
        }
        when (webResult) {
            is UpdateCheckResult.UpdateAvailable,
            UpdateCheckResult.UpToDate -> return@withContext webResult
            is UpdateCheckResult.Error -> {
                UpdateCheckResult.Error(lastError ?: webResult.message)
            }
        }
    }

    private fun fetchLatestViaApi(currentVersion: String, userAgent: String): UpdateCheckResult {
        val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            useCaches = false
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Connection", "close")
        }
        return try {
            val code = conn.responseCode
            when {
                code == HttpURLConnection.HTTP_NOT_FOUND -> UpdateCheckResult.UpToDate
                code == HttpURLConnection.HTTP_FORBIDDEN || code == 429 ->
                    UpdateCheckResult.Error("GitHub rate limit reached. Tap to retry.")
                code !in 200..299 ->
                    UpdateCheckResult.Error("GitHub returned HTTP $code")
                else -> {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val release = parseReleaseJson(body)
                        ?: return UpdateCheckResult.Error("Invalid release metadata")
                    if (AppVersionUtils.isNewer(release.versionName, currentVersion)) {
                        UpdateCheckResult.UpdateAvailable(release)
                    } else {
                        UpdateCheckResult.UpToDate
                    }
                }
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(friendlyNetworkError(e))
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchLatestBetaViaApi(currentVersion: String, userAgent: String): UpdateCheckResult {
        val conn = (URL(ALL_RELEASES_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            useCaches = false
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Connection", "close")
        }
        return try {
            val code = conn.responseCode
            when {
                code == HttpURLConnection.HTTP_NOT_FOUND -> UpdateCheckResult.UpToDate
                code == HttpURLConnection.HTTP_FORBIDDEN || code == 429 ->
                    UpdateCheckResult.Error("GitHub rate limit reached. Tap to retry.")
                code !in 200..299 ->
                    UpdateCheckResult.Error("GitHub returned HTTP $code")
                else -> {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val release = parseReleasesListJson(body)
                        ?: return UpdateCheckResult.UpToDate
                    if (AppVersionUtils.isNewer(release.versionName, currentVersion)) {
                        UpdateCheckResult.UpdateAvailable(release)
                    } else {
                        UpdateCheckResult.UpToDate
                    }
                }
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(friendlyNetworkError(e))
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchLatestViaWebRedirect(currentVersion: String, userAgent: String): UpdateCheckResult {
        val conn = (URL(LATEST_RELEASE_WEB).openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            instanceFollowRedirects = false
            useCaches = false
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Connection", "close")
        }
        return try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return UpdateCheckResult.UpToDate
            }
            val location = conn.getHeaderField("Location").orEmpty()
            if (code !in 300..399 || location.isEmpty()) {
                return UpdateCheckResult.Error("Couldn't reach GitHub. Tap to retry.")
            }
            val tagName = extractTagFromLocation(location)
                ?: return UpdateCheckResult.UpToDate
            buildWebFallbackResult(tagName, location, currentVersion, userAgent)
        } catch (e: Exception) {
            UpdateCheckResult.Error(friendlyNetworkError(e))
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchLatestBetaViaWebPage(currentVersion: String, userAgent: String): UpdateCheckResult {
        val conn = (URL(GITHUB_RELEASES_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            useCaches = false
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Connection", "close")
        }
        return try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) return UpdateCheckResult.UpToDate
            if (code !in 200..299) {
                return UpdateCheckResult.Error("Couldn't reach GitHub. Tap to retry.")
            }
            val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val newestTag = extractCandidateTagsFromHtml(html)
                .maxWithOrNull { a, b -> AppVersionUtils.compare(a, b) }
                ?: return UpdateCheckResult.UpToDate
            buildWebFallbackResult(
                tagName = newestTag,
                location = "$GITHUB_RELEASES_URL/tag/$newestTag",
                currentVersion = currentVersion,
                userAgent = userAgent
            )
        } catch (e: Exception) {
            UpdateCheckResult.Error(friendlyNetworkError(e))
        } finally {
            conn.disconnect()
        }
    }

    private fun buildWebFallbackResult(
        tagName: String,
        location: String,
        currentVersion: String,
        userAgent: String
    ): UpdateCheckResult {
        val normalizedVersion = AppVersionUtils.normalizeFull(tagName).ifEmpty { tagName }
        if (!AppVersionUtils.isNewer(normalizedVersion, currentVersion)) {
            return UpdateCheckResult.UpToDate
        }
        val htmlUrl = if (location.startsWith("https://")) location else "$GITHUB_RELEASES_URL/tag/$tagName"
        val candidateFileName = "KafeME-$tagName.apk"
        val candidateUrl = "$GITHUB_RELEASES_URL/download/$tagName/$candidateFileName"
        val verifiedApkSize = probeApkAssetSize(candidateUrl, userAgent)
        val notes = fetchBestEffortReleaseNotes(htmlUrl, userAgent)

        return UpdateCheckResult.UpdateAvailable(
            AppReleaseInfo(
                versionName = normalizedVersion,
                tagName = tagName,
                title = "KafeME $tagName",
                body = notes,
                publishedAtIso = null,
                htmlUrl = htmlUrl,
                apkDownloadUrl = if (verifiedApkSize != null) candidateUrl else null,
                apkFileName = if (verifiedApkSize != null) candidateFileName else null,
                apkSizeBytes = verifiedApkSize?.takeIf { it > 0L },
                isPrerelease = AppVersionUtils.isPrerelease(tagName)
            )
        )
    }

    private fun probeApkAssetSize(url: String, userAgent: String): Long? {
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = true
                useCaches = false
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Connection", "close")
            }
            try {
                val code = conn.responseCode
                if (code in 200..299 || code in 300..399) {
                    conn.contentLengthLong.takeIf { it > 0L } ?: 0L
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun fetchBestEffortReleaseNotes(tagUrl: String, userAgent: String): String {
        return runCatching {
            val conn = (URL(tagUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                useCaches = false
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Connection", "close")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching ""
                val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                extractReleaseNotesFromHtml(html)
            } finally {
                conn.disconnect()
            }
        }.getOrDefault("")
    }

    internal fun extractTagFromLocation(location: String): String? {
        return RELEASE_TAG_REGEX.find(location)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    internal fun extractCandidateTagsFromHtml(html: String): List<String> {
        return RELEASE_TAG_REGEX.findAll(html)
            .mapNotNull { it.groupValues.getOrNull(1)?.trim()?.takeIf(String::isNotEmpty) }
            .filter { AppVersionUtils.parseParts(it) != null }
            .distinct()
            .toList()
    }

    internal fun extractReleaseNotesFromHtml(html: String): String {
        val raw = MARKDOWN_BODY_REGEX.find(html)?.groupValues?.getOrNull(1) ?: return ""
        return raw
            .replace(Regex("<li[^>]*>", RegexOption.IGNORE_CASE), "\n- ")
            .replace(Regex("</?(h[1-6]|p|br|ul|ol|div)[^>]*>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    internal fun friendlyNetworkError(error: Throwable): String = when (error) {
        is SocketTimeoutException -> "Connection timed out. Tap to retry."
        is UnknownHostException -> "No internet connection. Tap to retry."
        is ConnectException -> "Couldn't reach GitHub. Tap to retry."
        is SSLException -> "Secure connection failed. Tap to retry."
        else -> "Couldn't reach GitHub. Tap to retry."
    }

    /**
     * Parses a GitHub Releases API JSON array (including prereleases) and returns the highest-versioned release.
     */
    internal fun parseReleasesListJson(jsonArrayText: String): AppReleaseInfo? {
        return runCatching {
            val arr = JSONArray(jsonArrayText)
            var best: AppReleaseInfo? = null
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val parsed = parseReleaseJson(item.toString()) ?: continue
                if (best == null || AppVersionUtils.compare(parsed.versionName, best.versionName) > 0) {
                    best = parsed
                }
            }
            best
        }.getOrNull()
    }

    /**
     * Parses a GitHub Releases API JSON object into [AppReleaseInfo].
     * Kept internal for direct unit testing.
     */
    internal fun parseReleaseJson(jsonText: String): AppReleaseInfo? {
        return runCatching {
            val obj = JSONObject(jsonText)
            if (obj.optBoolean("draft", false)) return@runCatching null
            val tagName = obj.optString("tag_name").trim()
            if (tagName.isEmpty()) return@runCatching null
            val normalizedVersion = AppVersionUtils.normalizeFull(tagName).ifEmpty { tagName }
            val isPrerelease = obj.optBoolean("prerelease", false) || AppVersionUtils.isPrerelease(tagName)
            val title = obj.optString("name").trim().ifEmpty { "KafeME $tagName" }
            val body = obj.optString("body").trim()
            val publishedAt = obj.optString("published_at").trim().ifEmpty { null }
            val htmlUrl = obj.optString("html_url").trim().ifEmpty { GITHUB_RELEASES_URL }

            val assets = obj.optJSONArray("assets") ?: JSONArray()
            var chosenUrl: String? = null
            var chosenName: String? = null
            var chosenSize: Long? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name").trim()
                val downloadUrl = asset.optString("browser_download_url").trim()
                if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.startsWith("https://")) {
                    val isPreferred = name.contains("kafeme", ignoreCase = true) &&
                        !name.contains("unsigned", ignoreCase = true)
                    if (chosenUrl == null || isPreferred) {
                        chosenUrl = downloadUrl
                        chosenName = name
                        val size = asset.optLong("size", -1L)
                        chosenSize = if (size > 0L) size else null
                        if (isPreferred) break
                    }
                }
            }

            AppReleaseInfo(
                versionName = normalizedVersion,
                tagName = tagName,
                title = title,
                body = body,
                publishedAtIso = publishedAt,
                htmlUrl = htmlUrl,
                apkDownloadUrl = chosenUrl,
                apkFileName = chosenName,
                apkSizeBytes = chosenSize,
                isPrerelease = isPrerelease
            )
        }.getOrNull()
    }

    private fun getUpdateFiles(context: Context, release: AppReleaseInfo): Pair<File, File> {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeVersion = release.versionName.replace(Regex("[^0-9A-Za-z._-]"), "_")
        return File(updatesDir, "KafeME-v$safeVersion.apk") to File(updatesDir, "KafeME-v$safeVersion.apk.part")
    }

    fun deletePartialDownload(context: Context, release: AppReleaseInfo?) {
        val updatesDir = File(context.cacheDir, "updates")
        if (!updatesDir.exists()) return
        if (release != null) {
            val (target, tmp) = getUpdateFiles(context, release)
            runCatching { tmp.delete() }
            runCatching { target.delete() }
        } else {
            updatesDir.listFiles()?.forEach { f ->
                if (f.isFile && f.name.endsWith(".part")) runCatching { f.delete() }
            }
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: AppReleaseInfo,
        resumeExisting: Boolean = false,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val url = release.apkDownloadUrl ?: error("No APK asset attached to this release")
        val (targetFile, tmpFile) = getUpdateFiles(context, release)
        val updatesDir = targetFile.parentFile!!
        if (!resumeExisting) {
            updatesDir.listFiles()?.forEach { old ->
                if (old.isFile) runCatching { old.delete() }
            }
        } else {
            // Remove unrelated older APKs while preserving this version's .part file
            updatesDir.listFiles()?.forEach { old ->
                if (old.isFile && old.absolutePath != tmpFile.absolutePath && old.absolutePath != targetFile.absolutePath) {
                    runCatching { old.delete() }
                }
            }
        }

        val existingBytes = if (resumeExisting && tmpFile.exists()) tmpFile.length() else 0L
        var currentUrl = url
        var redirects = 0
        try {
            while (redirects < 6) {
                kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.let {
                    if (!it.isActive) throw kotlinx.coroutines.CancellationException()
                }
                val parsed = Uri.parse(currentUrl)
                val host = parsed.host?.lowercase().orEmpty()
                if (parsed.scheme != "https" || host !in ALLOWED_DOWNLOAD_HOSTS) {
                    error("Blocked redirect to untrusted host: $host")
                }
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    useCaches = false
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    setRequestProperty("User-Agent", "KafeME-Android/${release.versionName}")
                    setRequestProperty("Connection", "close")
                    if (existingBytes > 0L) {
                        setRequestProperty("Range", "bytes=$existingBytes-")
                    }
                }
                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val location = conn.getHeaderField("Location")
                            ?: error("Redirect missing Location header")
                        currentUrl = URL(URL(currentUrl), location).toString()
                        redirects++
                        continue
                    }
                    if (code == 416 && existingBytes > 0L) {
                        // Already completely downloaded in tmpFile
                        break
                    }
                    if (code !in 200..299) {
                        error("Download failed (HTTP $code)")
                    }
                    val appendMode = (code == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L)
                    val startOffset = if (appendMode) existingBytes else 0L
                    val remainingLen = conn.contentLengthLong.takeIf { it > 0L }
                    val totalBytes = when {
                        appendMode && remainingLen != null -> startOffset + remainingLen
                        !appendMode && remainingLen != null -> remainingLen
                        else -> release.apkSizeBytes ?: -1L
                    }
                    var downloaded = startOffset
                    var lastReportMs = 0L
                    onProgress(downloaded, totalBytes)
                    conn.inputStream.use { src ->
                        java.io.FileOutputStream(tmpFile, appendMode).use { dst ->
                            val buffer = ByteArray(32 * 1024)
                            while (true) {
                                kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.let {
                                    if (!it.isActive) throw kotlinx.coroutines.CancellationException()
                                }
                                val read = src.read(buffer)
                                if (read <= 0) break
                                dst.write(buffer, 0, read)
                                downloaded += read
                                val now = android.os.SystemClock.elapsedRealtime()
                                if (now - lastReportMs >= 60L || (totalBytes > 0L && downloaded >= totalBytes)) {
                                    lastReportMs = now
                                    onProgress(downloaded, totalBytes)
                                }
                            }
                        }
                    }
                    if (targetFile.exists()) targetFile.delete()
                    if (!tmpFile.renameTo(targetFile)) {
                        tmpFile.copyTo(targetFile, overwrite = true)
                        tmpFile.delete()
                    }
                    onProgress(downloaded, totalBytes.coerceAtLeast(downloaded))
                    return@withContext targetFile
                } finally {
                    conn.disconnect()
                }
            }
            if (tmpFile.exists() && existingBytes > 0L) {
                if (targetFile.exists()) targetFile.delete()
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
                return@withContext targetFile
            }
            error("Too many redirects while downloading update")
        } catch (ce: kotlinx.coroutines.CancellationException) {
            // Preserve .part file so user can seamlessly resume after pausing
            throw ce
        } catch (e: Exception) {
            tmpFile.delete()
            throw e
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Result<Unit> = runCatching {
        val authority = "${context.packageName}.fileprovider"
        val apkUri = FileProvider.getUriForFile(context, authority, apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openExternalUrl(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}
