package com.example.data.updater

import com.example.data.model.AppVersionUtils
import com.example.data.model.ReleaseNoteLine
import com.example.data.model.ReleaseNotesParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun versionComparisonHandlesSemverAndPrefixes() {
        assertTrue(AppVersionUtils.isNewer("v1.0.1", "1.0.0"))
        assertTrue(AppVersionUtils.isNewer("1.0.10", "1.0.9"))
        assertTrue(AppVersionUtils.isNewer("1.1.0", "1.0.9"))
        assertFalse(AppVersionUtils.isNewer("1.0.0", "1.0.0"))
        assertFalse(AppVersionUtils.isNewer("v1.0.0", "1.0"))
        assertFalse(AppVersionUtils.isNewer("1.0.0", "1.0.1"))
        assertFalse(AppVersionUtils.isNewer("invalid-tag", "1.0.0"))
        assertEquals(0, AppVersionUtils.compare("v1.0.0", "1.0"))
    }

    @Test
    fun releaseNotesParserFormatsHeadingsBulletsAndInlineMarkdown() {
        val md = """
            ## What's New in v1.0.1
            - Added **in-app updates** from `GitHub Releases`
            * Fixed [controls](https://github.com/KafeME) detection
            ---
            Enjoy!
        """.trimIndent()

        val lines = ReleaseNotesParser.parse(md)
        assertEquals(4, lines.size)
        assertEquals(ReleaseNoteLine.Heading("What's New in v1.0.1"), lines[0])
        assertEquals(ReleaseNoteLine.Bullet("Added in-app updates from GitHub Releases"), lines[1])
        assertEquals(ReleaseNoteLine.Bullet("Fixed controls detection"), lines[2])
        assertEquals(ReleaseNoteLine.Paragraph("Enjoy!"), lines[3])
    }

    @Test
    fun formatBytesShowsReadableSizes() {
        assertEquals("1.5 MB", AppVersionUtils.formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("512 KB", AppVersionUtils.formatBytes(512 * 1024))
        assertNull(AppVersionUtils.formatBytes(0))
    }

    @Test
    fun normalizeStripsPrefixesAndMetadata() {
        assertEquals("1.0.0", AppVersionUtils.normalize("refs/tags/v1.0.0"))
        assertEquals("1.0.3", AppVersionUtils.normalize("V1.0.3-beta+build7"))
        assertEquals("1.0.12", AppVersionUtils.normalize("release-1.0.12"))
    }

    @Test
    fun extractTagFromLocationHandlesFullAndRelativeUrls() {
        assertEquals("v1.0.1", AppUpdateManager.extractTagFromLocation("https://github.com/KafeME/KafeME/releases/tag/v1.0.1"))
        assertEquals("v1.0.12", AppUpdateManager.extractTagFromLocation("/KafeME/KafeME/releases/tag/v1.0.12?ref=latest"))
        assertNull(AppUpdateManager.extractTagFromLocation("https://github.com/KafeME/KafeME/releases"))
    }

    @Test
    fun extractReleaseNotesFromHtmlFormatsBulletsCleanly() {
        val html = """
            <div class="markdown-body my-3">
              <h2>What's New</h2>
              <ul>
                <li>Faster &amp; smoother updates</li>
                <li>Fixed <code>api.github.com</code> fallback</li>
              </ul>
            </div>
        """.trimIndent()
        val notes = AppUpdateManager.extractReleaseNotesFromHtml(html)
        assertTrue(notes.contains("What's New"))
        assertTrue(notes.contains("- Faster & smoother updates"))
        assertTrue(notes.contains("- Fixed api.github.com fallback"))
    }

    @Test
    fun friendlyNetworkErrorHidesRawIpDetails() {
        val timeout = AppUpdateManager.friendlyNetworkError(java.net.SocketTimeoutException("failed to connect to api.github.com/20.207.73.85"))
        val connect = AppUpdateManager.friendlyNetworkError(java.net.ConnectException("failed to connect to api.github.com/20.207.73.85"))
        assertFalse(timeout.contains("20.207"))
        assertFalse(connect.contains("20.207"))
    }

    @Test
    fun prereleaseVersionComparisonFollowsSemver() {
        assertTrue(AppVersionUtils.isNewer("1.0.23-beta.1", "1.0.22"))
        assertTrue(AppVersionUtils.isNewer("1.0.23-beta.2", "1.0.23-beta.1"))
        assertTrue(AppVersionUtils.isNewer("1.0.23-beta.10", "1.0.23-beta.2"))
        assertTrue(AppVersionUtils.isNewer("1.0.23", "1.0.23-beta.2"))
        assertTrue(AppVersionUtils.isNewer("1.0.24-beta.1", "1.0.23"))
        assertFalse(AppVersionUtils.isNewer("1.0.23-beta.1", "1.0.23"))
        assertFalse(AppVersionUtils.isNewer("1.0.23-beta.1", "1.0.23-beta.1"))
        assertFalse(AppVersionUtils.isNewer("1.0.23-beta.1", "1.0.23-beta.2"))
        assertEquals("1.0.23-beta.1", AppVersionUtils.normalizeFull("v1.0.23-beta.1+build5"))
        assertTrue(AppVersionUtils.isPrerelease("v1.0.23-beta.1"))
        assertFalse(AppVersionUtils.isPrerelease("v1.0.23"))
    }

    @Test
    fun extractCandidateTagsFromHtmlFindsBetaAndStableTags() {
        val html = """
            <a href="/KafeME/KafeME/releases/tag/v1.0.22">v1.0.22</a>
            <a href="/KafeME/KafeME/releases/tag/v1.0.23-beta.1">v1.0.23-beta.1</a>
            <a href="/KafeME/KafeME/releases/tag/not-a-version">bad</a>
        """.trimIndent()
        val tags = AppUpdateManager.extractCandidateTagsFromHtml(html)
        assertEquals(listOf("v1.0.22", "v1.0.23-beta.1"), tags)
    }
}
