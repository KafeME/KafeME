package com.example.data.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.data.model.AppReleaseInfo
import com.example.data.model.AppVersionUtils
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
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
    const val SNOOZE_DURATION_MS = 24L * 60L * 60L * 1000L

    private val ALLOWED_DOWNLOAD_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "raw.githubusercontent.com"
    )

    suspend fun checkForUpdate(currentVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "KafeME-Android/${AppVersionUtils.normalize(currentVersion).ifEmpty { "1.0.0" }}")
        }
        try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return@withContext UpdateCheckResult.UpToDate
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Error("GitHub returned HTTP $code")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val release = parseReleaseJson(body)
                ?: return@withContext UpdateCheckResult.Error("Invalid release metadata")

            if (AppVersionUtils.isNewer(release.versionName, currentVersion)) {
                UpdateCheckResult.UpdateAvailable(release)
            } else {
                UpdateCheckResult.UpToDate
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.message ?: "Unable to reach GitHub")
        } finally {
            conn.disconnect()
        }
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
            val normalizedVersion = AppVersionUtils.normalize(tagName).ifEmpty { tagName }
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
                apkSizeBytes = chosenSize
            )
        }.getOrNull()
    }

    suspend fun downloadApk(
        context: Context,
        release: AppReleaseInfo,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val url = release.apkDownloadUrl ?: error("No APK asset attached to this release")
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean up older cached APKs to keep storage lean
        updatesDir.listFiles()?.forEach { old ->
            if (old.isFile) runCatching { old.delete() }
        }
        val safeVersion = release.versionName.replace(Regex("[^0-9A-Za-z._-]"), "_")
        val targetFile = File(updatesDir, "KafeME-v$safeVersion.apk")
        val tmpFile = File(updatesDir, "KafeME-v$safeVersion.apk.part")

        var currentUrl = url
        var redirects = 0
        try {
            while (redirects < 6) {
                val parsed = Uri.parse(currentUrl)
                val host = parsed.host?.lowercase().orEmpty()
                if (parsed.scheme != "https" || host !in ALLOWED_DOWNLOAD_HOSTS) {
                    error("Blocked redirect to untrusted host: $host")
                }
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    setRequestProperty("User-Agent", "KafeME-Android/${release.versionName}")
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
                    if (code !in 200..299) {
                        error("Download failed (HTTP $code)")
                    }
                    val totalBytes = conn.contentLengthLong.takeIf { it > 0L }
                        ?: release.apkSizeBytes
                        ?: -1L
                    var downloaded = 0L
                    var lastReportMs = 0L
                    conn.inputStream.use { src ->
                        tmpFile.outputStream().use { dst ->
                            val buffer = ByteArray(32 * 1024)
                            while (true) {
                                val read = src.read(buffer)
                                if (read <= 0) break
                                dst.write(buffer, 0, read)
                                downloaded += read
                                val now = android.os.SystemClock.elapsedRealtime()
                                if (now - lastReportMs >= 80L || (totalBytes > 0L && downloaded >= totalBytes)) {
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
            error("Too many redirects while downloading update")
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
