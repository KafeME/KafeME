package com.example.data.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppUpdateJsonRobolectricTest {

    @Test
    fun parseReleasesListJsonSelectsNewestNonDraftAcrossBetaAndStable() {
        val json = """
            [
              {
                "tag_name": "v1.0.24-beta.1",
                "draft": true,
                "prerelease": true,
                "name": "Draft",
                "assets": []
              },
              {
                "tag_name": "v1.0.22",
                "draft": false,
                "prerelease": false,
                "name": "KafeME v1.0.22",
                "assets": [{"name": "KafeME-v1.0.22.apk", "browser_download_url": "https://github.com/KafeME/KafeME/releases/download/v1.0.22/KafeME-v1.0.22.apk", "size": 1000}]
              },
              {
                "tag_name": "v1.0.23-beta.2",
                "draft": false,
                "prerelease": true,
                "name": "KafeME v1.0.23-beta.2 (Beta)",
                "assets": [{"name": "KafeME-v1.0.23-beta.2.apk", "browser_download_url": "https://github.com/KafeME/KafeME/releases/download/v1.0.23-beta.2/KafeME-v1.0.23-beta.2.apk", "size": 2000}]
              },
              {
                "tag_name": "v1.0.23-beta.1",
                "draft": false,
                "prerelease": true,
                "name": "KafeME v1.0.23-beta.1 (Beta)",
                "assets": []
              }
            ]
        """.trimIndent()
        val best = AppUpdateManager.parseReleasesListJson(json)
        assertEquals("1.0.23-beta.2", best?.versionName)
        assertTrue(best?.isPrerelease == true)
        assertEquals("KafeME-v1.0.23-beta.2.apk", best?.apkFileName)
    }

    @Test
    fun parseReleasesListJsonPromotesStableOverSameCoreBeta() {
        val json = """
            [
              {
                "tag_name": "v1.0.23-beta.2",
                "draft": false,
                "prerelease": true,
                "name": "KafeME v1.0.23-beta.2 (Beta)",
                "assets": []
              },
              {
                "tag_name": "v1.0.23",
                "draft": false,
                "prerelease": false,
                "name": "KafeME v1.0.23",
                "assets": []
              }
            ]
        """.trimIndent()
        val best = AppUpdateManager.parseReleasesListJson(json)
        assertEquals("1.0.23", best?.versionName)
        assertTrue(best?.isPrerelease == false)
    }
}
