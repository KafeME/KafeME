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
}
