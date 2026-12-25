package com.huimaotech.rednotenotifyevo

import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AppUpdateClientTest {

    private fun releaseJson(
        tag: String,
        prerelease: Boolean = false,
        size: Long = 2_048_000L,
        body: String = "更新日志 $tag",
    ): String = """
        {
          "tag_name": "$tag",
          "name": "小红书通知进化 $tag",
          "body": "$body",
          "prerelease": $prerelease,
          "draft": false,
          "html_url": "https://github.com/huimao28/rednote-notify-evo/releases/tag/$tag",
          "created_at": "2026-12-25T12:00:00Z",
          "assets": [
            {
              "name": "app-release.apk",
              "browser_download_url": "https://github.com/huimao28/rednote-notify-evo/releases/download/$tag/app-release.apk",
              "content_type": "application/vnd.android.package-archive",
              "state": "uploaded",
              "size": $size
            }
          ]
        }
    """.trimIndent()

    private fun newClient(server: MockWebServer): AppUpdateClient = AppUpdateClient(
        repoPath = "huimao28/rednote-notify-evo",
        githubApiBaseUrl = server.url("/api/releases").toString(),
        manifestUrlProvider = { endpoint, channel ->
            val direct = server.url("/direct/$channel.json").toString()
            val mirror = server.url("/mirror/$channel.json").toString()
            when (endpoint) {
                AppUpdateEndpoint.AUTO -> listOf(direct, mirror)
                AppUpdateEndpoint.GITHUB -> listOf(direct)
                AppUpdateEndpoint.MIRROR -> listOf(mirror)
            }
        },
        mirrorPredicate = { it.contains("/mirror/") },
        client = OkHttpClient(),
        manifestTimeoutMs = 2_000L,
        overallTimeoutMs = 10_000L,
    )

    @Test
    fun autoEndpointUsesDirectManifestFirst() = runBlocking {
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                    "/direct/official.json" -> MockResponse.Builder().body(releaseJson("v1.3.0")).build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
            start()
        }
        try {
            val outcome = newClient(server).checkForUpdate(
                currentVersion = "1.2.3",
                channel = AppUpdateChannel.OFFICIAL,
                endpoint = AppUpdateEndpoint.AUTO,
                supportedAbis = listOf("arm64-v8a"),
            )
            assertTrue(outcome is UpdateCheckOutcome.UpdateAvailable)
            val info = (outcome as UpdateCheckOutcome.UpdateAvailable).info
            assertEquals("v1.3.0", info.tagName)
            assertFalse(info.viaMirror)
            assertFalse(info.downloadUrl.startsWith(UPDATE_MIRROR_PREFIX))
        } finally {
            server.close()
        }
    }

    @Test
    fun autoEndpointFallsBackToMirrorAndRewritesDownloadUrl() = runBlocking {
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                    "/direct/official.json" -> MockResponse.Builder().code(503).build()
                    "/mirror/official.json" -> MockResponse.Builder().body(releaseJson("v1.3.0")).build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
            start()
        }
        try {
            val outcome = newClient(server).checkForUpdate(
                currentVersion = "1.2.3",
                channel = AppUpdateChannel.OFFICIAL,
                endpoint = AppUpdateEndpoint.AUTO,
                supportedAbis = listOf("arm64-v8a"),
            )
            assertTrue(outcome is UpdateCheckOutcome.UpdateAvailable)
            val info = (outcome as UpdateCheckOutcome.UpdateAvailable).info
            assertTrue(info.viaMirror)
            assertTrue(info.downloadUrl.startsWith(UPDATE_MIRROR_PREFIX))
        } finally {
            server.close()
        }
    }

    @Test
    fun fallsBackToGitHubApiWhenManifestsUnavailable() = runBlocking {
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                    "/api/releases/latest" -> MockResponse.Builder().body(releaseJson("v1.4.0")).build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
            start()
        }
        try {
            val outcome = newClient(server).checkForUpdate(
                currentVersion = "1.2.3",
                channel = AppUpdateChannel.OFFICIAL,
                endpoint = AppUpdateEndpoint.AUTO,
                supportedAbis = listOf("arm64-v8a"),
            )
            assertTrue(outcome is UpdateCheckOutcome.UpdateAvailable)
            val info = (outcome as UpdateCheckOutcome.UpdateAvailable).info
            assertEquals("v1.4.0", info.tagName)
            assertFalse(info.viaMirror)
        } finally {
            server.close()
        }
    }

    @Test
    fun mirrorOnlyEndpointNeverCallsGitHubApi() = runBlocking {
        var apiCalled = false
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.url.encodedPath.startsWith("/api/")) {
                        apiCalled = true
                        return MockResponse.Builder().body(releaseJson("v1.9.0")).build()
                    }
                    return MockResponse.Builder().code(502).build()
                }
            }
            start()
        }
        try {
            val outcome = newClient(server).checkForUpdate(
                currentVersion = "1.2.3",
                channel = AppUpdateChannel.OFFICIAL,
                endpoint = AppUpdateEndpoint.MIRROR,
                supportedAbis = listOf("arm64-v8a"),
            )
            assertTrue(outcome is UpdateCheckOutcome.Failed)
            assertFalse(apiCalled)
        } finally {
            server.close()
        }
    }

    @Test
    fun allChannelPicksHighestVersionAcrossOfficialAndBeta() = runBlocking {
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                    "/direct/official.json" -> MockResponse.Builder().body(releaseJson("v1.2.3", prerelease = false)).build()
                    "/direct/beta.json" -> MockResponse.Builder().body(releaseJson("v1.3.0-beta.1", prerelease = true)).build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
            start()
        }
        try {
            val outcome = newClient(server).checkForUpdate(
                currentVersion = "1.2.3",
                channel = AppUpdateChannel.ALL,
                endpoint = AppUpdateEndpoint.GITHUB,
                supportedAbis = listOf("arm64-v8a"),
            )
            assertTrue(outcome is UpdateCheckOutcome.UpdateAvailable)
            val info = (outcome as UpdateCheckOutcome.UpdateAvailable).info
            assertEquals("v1.3.0-beta.1", info.tagName)
            assertTrue(info.isPreRelease)

            val upToDate = newClient(server).checkForUpdate(
                currentVersion = "1.3.0",
                channel = AppUpdateChannel.ALL,
                endpoint = AppUpdateEndpoint.GITHUB,
                supportedAbis = listOf("arm64-v8a"),
            )
            assertTrue(upToDate is UpdateCheckOutcome.UpToDate)
        } finally {
            server.close()
        }
    }

    @Test
    fun downloadApkStreamsBytesReportsProgressAndCleansOldFiles() = runBlocking {
        val payload = ByteArray(40_000) { (it % 127).toByte() }
        val server = MockWebServer().apply {
            enqueue(
                MockResponse.Builder()
                    .addHeader("Content-Length", payload.size.toString())
                    .body(okio.Buffer().write(payload))
                    .build()
            )
            start()
        }
        val tmpDir = Files.createTempDirectory("update-dl-test").toFile()
        try {
            val stale = File(tmpDir, "old.apk").apply { writeText("stale") }
            assertTrue(stale.exists())

            val progressEvents = mutableListOf<Pair<Long, Long>>()
            val info = AppUpdateInfo(
                tagName = "v1.3.0",
                title = "v1.3.0",
                releaseNotes = "",
                downloadUrl = server.url("/app-release.apk").toString(),
                releasePageUrl = "https://github.com/huimao28/rednote-notify-evo/releases/tag/v1.3.0",
                fileName = "app-release.apk",
                sizeBytes = payload.size.toLong(),
                isPreRelease = false,
                viaMirror = false,
            )
            val downloaded = newClient(server).downloadApk(tmpDir, info) { cur, total ->
                progressEvents += cur to total
            }

            assertFalse(stale.exists())
            assertTrue(downloaded.exists())
            assertEquals("app-release.apk", downloaded.name)
            assertEquals(payload.size.toLong(), downloaded.length())
            assertTrue(progressEvents.isNotEmpty())
            assertEquals(payload.size.toLong() to payload.size.toLong(), progressEvents.last())
        } finally {
            server.close()
            tmpDir.deleteRecursively()
        }
    }
}
