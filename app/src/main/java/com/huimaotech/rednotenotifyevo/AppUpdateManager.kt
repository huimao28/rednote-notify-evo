/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * GitHub Release & static update-manifest client modeled on HapeLee/legado-with-MD3:
 * 1. Probes static `update-manifests/<channel>.json` first (no GitHub API rate limits).
 * 2. Respects AUTO (direct -> mirror -> GitHub API), GITHUB (direct only), MIRROR (mirror only).
 * 3. Streams APK downloads with progress to `cacheDir/updates/` and hands off to Android's installer.
 */
class AppUpdateClient(
    private val repoPath: String = DEFAULT_REPO_PATH,
    private val githubApiBaseUrl: String = "https://api.github.com/repos/$repoPath/releases",
    private val manifestUrlProvider: (AppUpdateEndpoint, String) -> List<String> = { ep, ch ->
        ep.manifestUrls(repoPath, ch)
    },
    private val mirrorPredicate: (String) -> Boolean = { it.startsWith(UPDATE_MIRROR_PREFIX) },
    private val client: OkHttpClient = defaultClient(),
    private val manifestTimeoutMs: Long = 2_500L,
    private val overallTimeoutMs: Long = 15_000L,
) {
    private data class ManifestResult(val release: GitHubReleaseRecord, val viaMirror: Boolean)
    private data class FeedResult(val releases: List<GitHubReleaseRecord>, val viaMirror: Boolean)

    suspend fun checkForUpdate(
        currentVersion: String,
        channel: AppUpdateChannel,
        endpoint: AppUpdateEndpoint,
        supportedAbis: List<String> = Build.SUPPORTED_ABIS?.toList().orEmpty(),
    ): UpdateCheckOutcome = withContext(Dispatchers.IO) {
        try {
            val feed = withTimeout(overallTimeoutMs) { fetchFeed(channel, endpoint) }
            val best = AppUpdateCore.selectBestUpdate(
                releases = feed.releases,
                currentVersion = currentVersion,
                supportedAbis = supportedAbis,
                viaMirror = feed.viaMirror,
                repoPath = repoPath,
            )
            if (best != null) {
                UpdateCheckOutcome.UpdateAvailable(best)
            } else {
                UpdateCheckOutcome.UpToDate(currentVersion)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: UpdateClientException) {
            UpdateCheckOutcome.Failed(e.message ?: "检查更新失败")
        } catch (e: IOException) {
            UpdateCheckOutcome.Failed("网络请求失败：${e.message ?: e.javaClass.simpleName}")
        } catch (e: Exception) {
            UpdateCheckOutcome.Failed("检查更新出错：${e.message ?: e.javaClass.simpleName}")
        }
    }

    private suspend fun fetchFeed(
        channel: AppUpdateChannel,
        endpoint: AppUpdateEndpoint,
    ): FeedResult {
        val manifest = fetchManifestFeed(channel, endpoint)
        if (manifest != null) return manifest
        if (!endpoint.usesGitHubApi) {
            throw UpdateClientException("无法从国内镜像获取更新信息，请检查网络或切换更新源")
        }
        return FeedResult(fetchApiReleases(channel), viaMirror = false)
    }

    private suspend fun fetchManifestFeed(
        channel: AppUpdateChannel,
        endpoint: AppUpdateEndpoint,
    ): FeedResult? {
        val specs = when (channel) {
            AppUpdateChannel.OFFICIAL -> listOf("official" to false)
            AppUpdateChannel.BETA -> listOf("beta" to true)
            AppUpdateChannel.ALL -> listOf("official" to false, "beta" to true)
        }
        val releases = mutableListOf<GitHubReleaseRecord>()
        var viaMirror = false
        for ((manifestChannel, expectPreRelease) in specs) {
            val res = fetchSingleManifest(manifestChannel, expectPreRelease, endpoint)
            if (res != null) {
                releases += res.release
                viaMirror = viaMirror || res.viaMirror
            } else if (channel != AppUpdateChannel.ALL) {
                return null
            }
        }
        return if (releases.isEmpty()) null else FeedResult(releases, viaMirror)
    }

    private suspend fun fetchSingleManifest(
        manifestChannel: String,
        expectPreRelease: Boolean,
        endpoint: AppUpdateEndpoint,
    ): ManifestResult? {
        for (url in manifestUrlProvider(endpoint, manifestChannel)) {
            val release = withTimeoutOrNull(manifestTimeoutMs) {
                try {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", USER_AGENT)
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@withTimeoutOrNull null
                        val body = resp.body.string()
                        val parsed = AppUpdateCore.parseReleaseJson(body) ?: return@withTimeoutOrNull null
                        parsed.takeIf {
                            !it.isDraft &&
                                it.isPreRelease == expectPreRelease &&
                                it.assets.any { asset -> asset.isValidApk }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
            if (release != null) {
                return ManifestResult(release, viaMirror = mirrorPredicate(url))
            }
        }
        return null
    }

    private suspend fun fetchApiReleases(channel: AppUpdateChannel): List<GitHubReleaseRecord> {
        return when (channel) {
            AppUpdateChannel.OFFICIAL -> {
                val body = fetchGitHubApi("$githubApiBaseUrl/latest")
                val parsed = AppUpdateCore.parseReleaseJson(body)
                    ?: throw UpdateClientException("解析更新信息失败")
                listOf(parsed)
            }
            AppUpdateChannel.BETA -> {
                val body = fetchGitHubApi("$githubApiBaseUrl?per_page=20")
                AppUpdateCore.parseReleaseListJson(body).filter { it.isPreRelease && !it.isDraft }
            }
            AppUpdateChannel.ALL -> {
                val listBody = fetchGitHubApi("$githubApiBaseUrl?per_page=20")
                val releases = AppUpdateCore.parseReleaseListJson(listBody)
                val latestOfficial = try {
                    AppUpdateCore.parseReleaseJson(fetchGitHubApi("$githubApiBaseUrl/latest"))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                (listOfNotNull(latestOfficial) + releases).distinctBy { it.tagName }
            }
        }
    }

    private fun fetchGitHubApi(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body.string()
            if (!resp.isSuccessful) {
                throw UpdateClientException(
                    AppUpdateCore.formatGitHubApiError(
                        code = resp.code,
                        retryAfter = resp.header("Retry-After"),
                        rateLimitRemaining = resp.header("X-RateLimit-Remaining"),
                        rateLimitReset = resp.header("X-RateLimit-Reset"),
                        body = body,
                    )
                )
            }
            return body
        }
    }

    suspend fun downloadApk(
        targetDir: File,
        info: AppUpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        if (!targetDir.exists()) targetDir.mkdirs()
        // Prune stale cached APKs before downloading a fresh one.
        targetDir.listFiles()?.forEach { old ->
            if (old.isFile) runCatching { old.delete() }
        }
        val safeName = AppUpdateCore.sanitizeFileName(info.fileName)
        val tmpFile = File(targetDir, "$safeName.part")
        val finalFile = File(targetDir, safeName)
        val req = Request.Builder()
            .url(info.downloadUrl)
            .header("User-Agent", USER_AGENT)
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw UpdateClientException("下载失败 (HTTP ${resp.code})，请尝试浏览器下载")
                }
                val body = resp.body
                val total = body.contentLength().takeIf { it > 0L } ?: info.sizeBytes
                var downloaded = 0L
                onProgress(0L, total)
                body.byteStream().use { input ->
                    tmpFile.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                        output.flush()
                    }
                }
                if (finalFile.exists()) finalFile.delete()
                if (!tmpFile.renameTo(finalFile)) {
                    tmpFile.copyTo(finalFile, overwrite = true)
                    tmpFile.delete()
                }
                finalFile
            }
        } catch (e: CancellationException) {
            runCatching { tmpFile.delete() }
            throw e
        } catch (e: Exception) {
            runCatching { tmpFile.delete() }
            throw e
        }
    }

    companion object {
        const val DEFAULT_REPO_PATH = "huimao28/rednote-notify-evo"
        private const val USER_AGENT = "RedNoteNotifyEvo-Updater"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}

class UpdateClientException(message: String) : Exception(message)

object AppUpdateInstaller {
    /** Launches Android's system package installer for a downloaded APK inside cacheDir/updates/. */
    fun installApk(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists()) {
            Toast.makeText(context, "安装包文件不存在，请重新下载", Toast.LENGTH_SHORT).show()
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            Toast.makeText(context, "请先允许「小红书通知进化」安装未知应用，返回后再点立即安装", Toast.LENGTH_LONG).show()
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(settingsIntent) }
            return false
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.diagnostics",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(installIntent)
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "未找到系统安装程序，请尝试浏览器下载", Toast.LENGTH_LONG).show()
            false
        } catch (_: SecurityException) {
            Toast.makeText(context, "无法拉起系统安装程序，请尝试浏览器下载", Toast.LENGTH_LONG).show()
            false
        }
    }
}
