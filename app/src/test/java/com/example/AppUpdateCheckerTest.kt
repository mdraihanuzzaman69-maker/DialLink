package com.example

import com.example.data.remote.AppUpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdateCheckerTest {

    @Test
    fun parseUpdateInfo_preservesDirectHttpsApkUrl() {
        val json = """
            {
              "latestVersionCode": 102,
              "latestVersionName": "1.0.2",
              "minSupportedVersionCode": 102,
              "forceUpdate": true,
              "message": "New update ready!",
              "downloadUrl": "https://github.com/mdraihanuzzaman69-maker/DialLink/releases/download/latest/DialSip-v1.0.2.apk"
            }
        """.trimIndent()

        val info = AppUpdateChecker.parseUpdateInfo(json, currentVersionCode = 101, currentVersionName = "1.0.1")
        assertNotNull(info)
        assertEquals(102, info!!.latestVersionCode)
        assertEquals("1.0.2", info.latestVersionName)
        assertTrue(info.isDirectApkUrl)
        assertTrue(info.isUpdateAvailable)
        assertTrue(info.isMandatory)
        assertEquals(
            "https://github.com/mdraihanuzzaman69-maker/DialLink/releases/download/latest/DialSip-v1.0.2.apk",
            info.downloadUrl
        )
    }

    @Test
    fun parseUpdateInfo_rejectsInsecureHttpUrlAndFallsBackToReleasePage() {
        val json = """
            {
              "latestVersionCode": 105,
              "latestVersionName": "1.0.5",
              "downloadUrl": "http://example.com/fake.apk"
            }
        """.trimIndent()

        val info = AppUpdateChecker.parseUpdateInfo(json, currentVersionCode = 101, currentVersionName = "1.0.1")
        assertNotNull(info)
        assertEquals(AppUpdateChecker.DEFAULT_RELEASE_URL, info!!.downloadUrl)
        assertFalse(info.isDirectApkUrl)
    }

    @Test
    fun resolveDirectApkUrlFromReleaseJson_extractsApkAsset() {
        val releaseJson = """
            {
              "tag_name": "latest",
              "name": "Dial Sip v1.0.3 • 15.20 MB",
              "draft": false,
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://github.com/mdraihanuzzaman69-maker/DialLink/releases/download/latest/checksums.txt"
                },
                {
                  "name": "DialSip-v1.0.3.apk",
                  "browser_download_url": "https://github.com/mdraihanuzzaman69-maker/DialLink/releases/download/latest/DialSip-v1.0.3.apk"
                }
              ]
            }
        """.trimIndent()

        val apkUrl = AppUpdateChecker.resolveDirectApkUrlFromReleaseJson(releaseJson)
        assertEquals(
            "https://github.com/mdraihanuzzaman69-maker/DialLink/releases/download/latest/DialSip-v1.0.3.apk",
            apkUrl
        )
    }

    @Test
    fun parseReleaseApiUpdateInfo_detectsNewerManualReleaseAndBuildsDirectApk() {
        val releaseJson = """
            {
              "tag_name": "latest",
              "name": "Dial Sip v1.0.4 • 14.88 MB",
              "draft": false,
              "body": "Download **Dial Sip v1.0.4** below.\n- Fixed bugs",
              "assets": [
                {
                  "name": "DialSip-v1.0.4.apk",
                  "browser_download_url": "https://github.com/mdraihanuzzaman69-maker/DialLink/releases/download/latest/DialSip-v1.0.4.apk"
                }
              ]
            }
        """.trimIndent()

        val info = AppUpdateChecker.parseReleaseApiUpdateInfo(
            json = releaseJson,
            currentVersionCode = 101,
            currentVersionName = "1.0.1"
        )
        assertNotNull(info)
        assertEquals("1.0.4", info!!.latestVersionName)
        assertTrue(info.latestVersionCode > 101)
        assertTrue(info.isDirectApkUrl)
        assertTrue(info.downloadUrl.endsWith("DialSip-v1.0.4.apk"))
    }

    @Test
    fun parseReleaseApiUpdateInfo_ignoresSameOrOlderVersion() {
        val releaseJson = """
            {
              "tag_name": "latest",
              "name": "Dial Sip v1.0.1 • 14.88 MB",
              "draft": false,
              "assets": [
                {
                  "name": "DialSip-v1.0.1.apk",
                  "browser_download_url": "https://github.com/mdraihanuzzaman69-maker/DialLink/releases/download/latest/DialSip-v1.0.1.apk"
                }
              ]
            }
        """.trimIndent()

        val info = AppUpdateChecker.parseReleaseApiUpdateInfo(
            json = releaseJson,
            currentVersionCode = 101,
            currentVersionName = "1.0.1"
        )
        assertNull(info)
    }

    @Test
    fun compareVersionNames_ordersSemverProperly() {
        assertTrue(AppUpdateChecker.compareVersionNames("1.0.2", "1.0.1") > 0)
        assertTrue(AppUpdateChecker.compareVersionNames("1.1.0", "1.0.9") > 0)
        assertTrue(AppUpdateChecker.compareVersionNames("2.0", "1.9.9") > 0)
        assertEquals(0, AppUpdateChecker.compareVersionNames("1.0.1", "1.0.1"))
        assertTrue(AppUpdateChecker.compareVersionNames("1.0.0", "1.0.1") < 0)
    }
}
