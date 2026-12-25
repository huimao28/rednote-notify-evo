package com.huimaotech.rednotenotifyevo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class AppUpdateCoreTest {

    @Test
    fun semVerOrderingHandlesStableBetaAndMultiDigit() {
        assertTrue(AppSemVer.isNewer("v1.2.4", "1.2.3"))
        assertTrue(AppSemVer.isNewer("1.10.0", "1.2.9"))
        assertTrue(AppSemVer.isNewer("v1.2.3", "1.2.3-beta.2"))
        assertTrue(AppSemVer.isNewer("v1.2.3-beta.10", "v1.2.3-beta.2"))
        assertFalse(AppSemVer.isNewer("1.2.3-beta.1", "1.2.3"))
        assertFalse(AppSemVer.isNewer("v1.2.3", "1.2.3"))
        assertFalse(AppSemVer.isNewer("1.2.2", "1.2.3"))
        assertNull(AppSemVer.parseOrNull("invalid"))
    }

    @Test
    fun updateChannelAndEndpointPolicies() {
        assertEquals(AppUpdateChannel.OFFICIAL, AppUpdateChannel.of(null, "1.2.3"))
        assertEquals(AppUpdateChannel.ALL, AppUpdateChannel.of(null, "1.2.3-beta.1"))
        assertEquals(AppUpdateChannel.BETA, AppUpdateChannel.of("beta", "1.2.3"))

        val repo = "huimao28/rednote-notify-evo"
        val direct = "https://raw.githubusercontent.com/$repo/update-manifests/official.json"
        val mirrored = "${UPDATE_MIRROR_PREFIX}$direct"

        assertEquals(listOf(direct, mirrored), AppUpdateEndpoint.AUTO.manifestUrls(repo, "official"))
        assertEquals(listOf(direct), AppUpdateEndpoint.GITHUB.manifestUrls(repo, "official"))
        assertEquals(listOf(mirrored), AppUpdateEndpoint.MIRROR.manifestUrls(repo, "official"))

        assertTrue(AppUpdateEndpoint.AUTO.usesGitHubApi)
        assertTrue(AppUpdateEndpoint.GITHUB.usesGitHubApi)
        assertFalse(AppUpdateEndpoint.MIRROR.usesGitHubApi)

        // mirrorUrl is idempotent
        assertEquals(mirrored, mirrorUrl(direct))
        assertEquals(mirrored, mirrorUrl(mirrored))
    }

    @Test
    fun startupGateFiresAtMostOncePerProcess() {
        val gate = ProcessStartupUpdateCheckGate()
        assertTrue(gate.consume(enabled = true))
        assertFalse(gate.consume(enabled = true))

        val disabledGate = ProcessStartupUpdateCheckGate()
        assertFalse(disabledGate.consume(enabled = false))
        assertFalse(disabledGate.consume(enabled = true))
    }

    @Test
    fun selectCompatibleApkAssetMatchesAbiAndFallsBackToUniversal() {
        val arm64 = ReleaseAssetRecord(
            name = "app-arm64-v8a-release.apk",
            downloadUrl = "https://example.com/arm64.apk",
            contentType = "application/vnd.android.package-archive",
            state = "uploaded",
            sizeBytes = 5_000_000L,
        )
        val universal = ReleaseAssetRecord(
            name = "app-release.apk",
            downloadUrl = "https://example.com/universal.apk",
            contentType = "application/vnd.android.package-archive",
            state = "uploaded",
            sizeBytes = 8_000_000L,
        )
        val nonApk = ReleaseAssetRecord(
            name = "checksums.txt",
            downloadUrl = "https://example.com/checksums.txt",
            contentType = "text/plain",
            state = "uploaded",
            sizeBytes = 128L,
        )
        val invalidState = ReleaseAssetRecord(
            name = "broken.apk",
            downloadUrl = "https://example.com/broken.apk",
            contentType = "application/vnd.android.package-archive",
            state = "starter",
            sizeBytes = 100L,
        )

        assertEquals(
            arm64,
            AppUpdateCore.selectCompatibleApkAsset(
                listOf(nonApk, invalidState, universal, arm64),
                listOf("arm64-v8a", "armeabi-v7a"),
            )
        )
        assertEquals(
            universal,
            AppUpdateCore.selectCompatibleApkAsset(
                listOf(nonApk, invalidState, universal, arm64),
                listOf("x86_64"),
            )
        )
        assertNull(
            AppUpdateCore.selectCompatibleApkAsset(
                listOf(nonApk, invalidState),
                listOf("arm64-v8a"),
            )
        )
    }

    @Test
    fun parseReleaseJsonHandlesEscapedMarkdownAndAssets() {
        val json = """
            {
              "tag_name": "v1.3.0",
              "name": "小红书通知进化 v1.3.0",
              "body": "## 更新内容\n- 新增\"检查更新\"功能\n- 支持国内镜像",
              "prerelease": false,
              "draft": false,
              "html_url": "https://github.com/huimao28/rednote-notify-evo/releases/tag/v1.3.0",
              "created_at": "2026-12-25T12:00:00Z",
              "assets": [
                {
                  "name": "app-release.apk",
                  "browser_download_url": "https://github.com/huimao28/rednote-notify-evo/releases/download/v1.3.0/app-release.apk",
                  "content_type": "application/vnd.android.package-archive",
                  "state": "uploaded",
                  "size": 4194304
                }
              ]
            }
        """.trimIndent()

        val parsed = AppUpdateCore.parseReleaseJson(json)
        assertNotNull(parsed)
        assertEquals("v1.3.0", parsed!!.tagName)
        assertEquals("小红书通知进化 v1.3.0", parsed.name)
        assertTrue(parsed.body.contains("新增\"检查更新\"功能"))
        assertTrue(parsed.body.contains("\n- 支持国内镜像"))
        assertFalse(parsed.isPreRelease)
        assertEquals(1, parsed.assets.size)
        assertEquals(4194304L, parsed.assets.first().sizeBytes)
        assertTrue(parsed.assets.first().isValidApk)
    }

    @Test
    fun formatGitHubApiErrorCoversRateLimitsAndMessages() {
        val retryMsg = AppUpdateCore.formatGitHubApiError(
            code = 429,
            retryAfter = "45",
            rateLimitRemaining = null,
            rateLimitReset = null,
            body = "",
        )
        assertTrue(retryMsg.contains("45 秒"))

        val resetMsg = AppUpdateCore.formatGitHubApiError(
            code = 403,
            retryAfter = null,
            rateLimitRemaining = "0",
            rateLimitReset = "1766664000",
            body = "",
            zoneId = ZoneOffset.UTC,
        )
        assertTrue(resetMsg.contains("2025-12-25 12:00"))
        assertTrue(resetMsg.contains("国内镜像"))

        val genericMsg = AppUpdateCore.formatGitHubApiError(
            code = 502,
            retryAfter = null,
            rateLimitRemaining = null,
            rateLimitReset = null,
            body = """{"message":"Bad Gateway"}""",
        )
        assertEquals("获取新版本出错 (502)：Bad Gateway", genericMsg)
    }

    @Test
    fun sanitizeFileNamePreventsTraversalAndEnsuresApkSuffix() {
        assertEquals("app-release.apk", AppUpdateCore.sanitizeFileName("../evil/app-release.apk"))
        assertEquals("xiaohongshu_1.3.0.apk", AppUpdateCore.sanitizeFileName("xiaohongshu 1.3.0"))
    }
}
