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
        val futureCode = BuildConfig.VERSION_CODE + 1
        val json = """
            {
              "latestVersionCode": $futureCode,
              "latestVersionName": "9.9.9",
              "minSupportedVersionCode": $futureCode,
              "forceUpdate": true,
              "message": "New update ready!",
              "downloadUrl": "https://github.com/mdraihanuzzaman69-maker/NxtSip/releases/download/latest/NxtSip-v9.9.9.apk"
            }
        """.trimIndent()

        val info = AppUpdateChecker.parseUpdateInfo(json)
        assertNotNull(info)
        assertEquals(futureCode, info!!.latestVersionCode)
        assertEquals("9.9.9", info.latestVersionName)
        assertTrue(info.isDirectApkUrl)
        assertTrue(info.isUpdateAvailable)
        assertTrue(info.isMandatory)
        assertEquals(
            "https://github.com/mdraihanuzzaman69-maker/NxtSip/releases/download/latest/NxtSip-v9.9.9.apk",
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
              "name": "NxtSip v1.0.3 • 15.20 MB",
              "draft": false,
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://github.com/mdraihanuzzaman69-maker/NxtSip/releases/download/latest/checksums.txt"
                },
                {
                  "name": "NxtSip-v1.0.3.apk",
                  "browser_download_url": "https://github.com/mdraihanuzzaman69-maker/NxtSip/releases/download/latest/NxtSip-v1.0.3.apk"
                }
              ]
            }
        """.trimIndent()

        val apkUrl = AppUpdateChecker.resolveDirectApkUrlFromReleaseJson(releaseJson)
        assertEquals(
            "https://github.com/mdraihanuzzaman69-maker/NxtSip/releases/download/latest/NxtSip-v1.0.3.apk",
            apkUrl
        )
    }

    @Test
    fun parseReleaseApiUpdateInfo_detectsNewerManualReleaseAndBuildsDirectApk() {
        val releaseJson = """
            {
              "tag_name": "latest",
              "name": "NxtSip v1.0.4 • 14.88 MB",
              "draft": false,
              "body": "Download **NxtSip v1.0.4** below.\n- Fixed bugs",
              "assets": [
                {
                  "name": "NxtSip-v1.0.4.apk",
                  "browser_download_url": "https://github.com/mdraihanuzzaman69-maker/NxtSip/releases/download/latest/NxtSip-v1.0.4.apk"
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
        assertTrue(info.downloadUrl.endsWith("NxtSip-v1.0.4.apk"))
    }

    @Test
    fun parseReleaseApiUpdateInfo_ignoresSameOrOlderVersion() {
        val releaseJson = """
            {
              "tag_name": "latest",
              "name": "NxtSip v1.0.1 • 14.88 MB",
              "draft": false,
              "assets": [
                {
                  "name": "NxtSip-v1.0.1.apk",
                  "browser_download_url": "https://github.com/mdraihanuzzaman69-maker/NxtSip/releases/download/latest/NxtSip-v1.0.1.apk"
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

    @Test
    fun shouldNotifyForUpdate_firesForEveryConsecutiveRelease() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val v103 = com.example.data.remote.AppUpdateInfo(
            latestVersionCode = 103,
            latestVersionName = "1.0.3",
            minSupportedVersionCode = 103,
            forceUpdate = true,
            message = "v1.0.3 ready",
            downloadUrl = "https://github.com/mdraihanuzzaman69-maker/NxtSip/releases/download/latest/NxtSip-v1.0.3.apk"
        )
        val v104 = v103.copy(
            latestVersionCode = 104,
            latestVersionName = "1.0.4",
            minSupportedVersionCode = 104,
            downloadUrl = "https://github.com/mdraihanuzzaman69-maker/NxtSip/releases/download/latest/NxtSip-v1.0.4.apk"
        )
        val v104Rebuilt = v104.copy(
            downloadUrl = "https://github.com/mdraihanuzzaman69-maker/NxtSip/releases/download/latest/NxtSip-v1.0.4-hotfix.apk"
        )

        assertTrue(AppUpdateChecker.shouldNotifyForUpdate(context, v103))
        AppUpdateChecker.markUpdateNotified(context, v103)
        assertFalse(AppUpdateChecker.shouldNotifyForUpdate(context, v103))

        // Next release (1.0.4) must notify again immediately
        assertTrue(AppUpdateChecker.shouldNotifyForUpdate(context, v104))
        AppUpdateChecker.markUpdateNotified(context, v104)
        assertFalse(AppUpdateChecker.shouldNotifyForUpdate(context, v104))

        // Re-published release asset with new APK URL must notify again too
        assertTrue(AppUpdateChecker.shouldNotifyForUpdate(context, v104Rebuilt))
        AppUpdateChecker.markUpdateNotified(context, v104Rebuilt)
        assertFalse(AppUpdateChecker.shouldNotifyForUpdate(context, v104Rebuilt))

        // Rebuilt release with updated APK size must notify again too
        val v104NewSize = v104Rebuilt.copy(apkSizeBytes = 27_152_999L)
        assertTrue(AppUpdateChecker.shouldNotifyForUpdate(context, v104NewSize))
    }

    @Test
    fun parseUpdateInfo_andReleaseApi_extractRealApkSizeMb() {
        val json = """
            {
              "latestVersionCode": 106,
              "latestVersionName": "1.0.6",
              "apkSizeBytes": 26036142,
              "downloadUrl": "https://github.com/mdraihanuzzaman69-maker/DialLink/releases/download/latest/NxtSip-v1.0.6.apk"
            }
        """.trimIndent()
        val info = AppUpdateChecker.parseUpdateInfo(json, currentVersionCode = 101, currentVersionName = "1.0.1")
        assertNotNull(info)
        assertEquals(26_036_142L, info!!.apkSizeBytes)
        assertEquals("24.83 MB", info.formattedSizeMb)

        val releaseJson = """
            {
              "tag_name": "latest",
              "name": "NxtSip v1.0.7 • 25.00 MB",
              "draft": false,
              "assets": [
                {
                  "name": "NxtSip-v1.0.7.apk",
                  "size": 26214400,
                  "browser_download_url": "https://github.com/mdraihanuzzaman69-maker/DialLink/releases/download/latest/NxtSip-v1.0.7.apk"
                }
              ]
            }
        """.trimIndent()
        val relInfo = AppUpdateChecker.parseReleaseApiUpdateInfo(releaseJson, 101, "1.0.1")
        assertNotNull(relInfo)
        assertEquals(26_214_400L, relInfo!!.apkSizeBytes)
        assertEquals("25.00 MB", relInfo.formattedSizeMb)
    }
}
