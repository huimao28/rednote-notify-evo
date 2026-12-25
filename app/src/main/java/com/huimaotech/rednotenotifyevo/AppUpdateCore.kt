/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean

/** Update channel preference mirroring legado-with-MD3's official/beta/all model. */
enum class AppUpdateChannel(val value: String, val label: String, val description: String) {
    OFFICIAL("official", "正式版", "仅检查稳定正式版更新"),
    BETA("beta", "预发布版", "仅检查 Beta / 预发布测试版"),
    ALL("all", "全部版本", "同时检查正式版与预发布版，取最高版本号");

    companion object {
        fun of(value: String?, defaultVersionName: String = ""): AppUpdateChannel =
            entries.firstOrNull { it.value == value }
                ?: if (defaultVersionName.contains('-')) ALL else OFFICIAL
    }
}

/**
 * Update endpoint strategy:
 * - [AUTO]: try direct GitHub first, then domestic mirror; APK download follows whichever route won.
 * - [GITHUB]: direct GitHub only (manifest -> GitHub API), never contacts any third-party mirror.
 * - [MIRROR]: domestic mirror only, never falls back to direct GitHub API.
 */
enum class AppUpdateEndpoint(val value: String, val label: String, val description: String) {
    AUTO("auto", "自动", "GitHub 直连优先，超时或失败自动切换国内镜像"),
    GITHUB("github", "GitHub 直连", "仅直连 GitHub，不经过任何第三方镜像"),
    MIRROR("mirror", "国内镜像", "仅通过国内镜像获取清单与安装包");

    fun manifestUrls(repoPath: String, channel: String): List<String> {
        val github = githubManifestUrl(repoPath, channel)
        return when (this) {
            AUTO -> listOf(github, mirrorUrl(github))
            GITHUB -> listOf(github)
            MIRROR -> listOf(mirrorUrl(github))
        }
    }

    val usesGitHubApi: Boolean
        get() = this != MIRROR

    companion object {
        fun of(value: String?): AppUpdateEndpoint =
            entries.firstOrNull { it.value == value } ?: AUTO
    }
}

internal const val UPDATE_MIRROR_PREFIX = "https://ghfast.top/"

internal fun githubManifestUrl(repoPath: String, channel: String): String =
    "https://raw.githubusercontent.com/$repoPath/update-manifests/$channel.json"

internal fun mirrorUrl(url: String): String =
    if (url.startsWith(UPDATE_MIRROR_PREFIX)) url else UPDATE_MIRROR_PREFIX + url

/** Ensures automatic startup update checks execute at most once per app process launch. */
class ProcessStartupUpdateCheckGate {
    private val consumed = AtomicBoolean(false)

    fun consume(enabled: Boolean): Boolean = !consumed.getAndSet(true) && enabled
}

/** Semantic version parser/comparator supporting optional 'v' prefix and prerelease tags. */
data class AppSemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
) : Comparable<AppSemVer> {
    override fun compareTo(other: AppSemVer): Int {
        if (major != other.major) return major - other.major
        if (minor != other.minor) return minor - other.minor
        if (patch != other.patch) return patch - other.patch

        if (preRelease == null && other.preRelease != null) return 1
        if (preRelease != null && other.preRelease == null) return -1
        if (preRelease == null && other.preRelease == null) return 0

        val aParts = preRelease!!.split('.')
        val bParts = other.preRelease!!.split('.')
        val maxLen = maxOf(aParts.size, bParts.size)
        for (i in 0 until maxLen) {
            val a = aParts.getOrNull(i) ?: return -1
            val b = bParts.getOrNull(i) ?: return 1
            val aNum = a.toIntOrNull()
            val bNum = b.toIntOrNull()
            val cmp = when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                else -> a.compareTo(b)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    companion object {
        private val REGEX = Regex("""(\d+)\.(\d+)\.(\d+)(?:[-_]([\w.]+))?""")

        fun parseOrNull(version: String): AppSemVer? {
            val match = REGEX.find(version) ?: return null
            val (maj, min, pat, pre) = match.destructured
            return AppSemVer(
                major = maj.toIntOrNull() ?: return null,
                minor = min.toIntOrNull() ?: return null,
                patch = pat.toIntOrNull() ?: return null,
                preRelease = pre.ifBlank { null },
            )
        }

        fun isNewer(candidate: String, current: String): Boolean {
            val c = parseOrNull(candidate) ?: return false
            val cur = parseOrNull(current) ?: return false
            return c > cur
        }
    }
}

data class ReleaseAssetRecord(
    val name: String,
    val downloadUrl: String,
    val contentType: String,
    val state: String,
    val sizeBytes: Long,
) {
    val isValidApk: Boolean
        get() = (state.isEmpty() || state.equals("uploaded", ignoreCase = true)) &&
            (contentType.equals("application/vnd.android.package-archive", ignoreCase = true) ||
                name.endsWith(".apk", ignoreCase = true)) &&
            downloadUrl.startsWith("https://")
}

data class GitHubReleaseRecord(
    val tagName: String,
    val name: String,
    val body: String,
    val isPreRelease: Boolean,
    val isDraft: Boolean,
    val htmlUrl: String,
    val createdAtMillis: Long,
    val assets: List<ReleaseAssetRecord>,
)

data class AppUpdateInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val releasePageUrl: String,
    val fileName: String,
    val sizeBytes: Long,
    val isPreRelease: Boolean,
    val viaMirror: Boolean,
)

sealed interface UpdateCheckOutcome {
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckOutcome
    data class UpToDate(val currentVersion: String) : UpdateCheckOutcome
    data class Failed(val message: String) : UpdateCheckOutcome
}

object AppUpdateCore {
    private val KNOWN_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "armeabi", "x86")

    fun selectCompatibleApkAsset(
        assets: List<ReleaseAssetRecord>,
        supportedAbis: List<String>,
    ): ReleaseAssetRecord? {
        val valid = assets.filter { it.isValidApk }
        if (valid.isEmpty()) return null
        for (abi in supportedAbis) {
            val match = valid.firstOrNull { asset ->
                releaseAbiOf(asset.name).equals(abi, ignoreCase = true)
            }
            if (match != null) return match
        }
        return valid.firstOrNull { releaseAbiOf(it.name) == null } ?: valid.first()
    }

    private fun releaseAbiOf(name: String): String? =
        KNOWN_ABIS.firstOrNull { name.contains(it, ignoreCase = true) }

    fun selectBestUpdate(
        releases: List<GitHubReleaseRecord>,
        currentVersion: String,
        supportedAbis: List<String>,
        viaMirror: Boolean,
        repoPath: String,
    ): AppUpdateInfo? {
        val candidates = releases
            .asSequence()
            .filter { !it.isDraft }
            .mapNotNull { release ->
                val ver = AppSemVer.parseOrNull(release.tagName) ?: return@mapNotNull null
                val asset = selectCompatibleApkAsset(release.assets, supportedAbis) ?: return@mapNotNull null
                Triple(ver, release, asset)
            }
            .sortedWith(
                compareByDescending<Triple<AppSemVer, GitHubReleaseRecord, ReleaseAssetRecord>> { it.first }
                    .thenByDescending { it.second.createdAtMillis }
            )
            .toList()
        val best = candidates.firstOrNull() ?: return null
        if (!AppSemVer.isNewer(best.second.tagName, currentVersion)) return null
        val (_, release, asset) = best
        val effectiveDownloadUrl = if (viaMirror) mirrorUrl(asset.downloadUrl) else asset.downloadUrl
        val pageUrl = release.htmlUrl.ifBlank {
            "https://github.com/$repoPath/releases/tag/${release.tagName}"
        }
        return AppUpdateInfo(
            tagName = release.tagName,
            title = release.name.ifBlank { release.tagName },
            releaseNotes = release.body.trim(),
            downloadUrl = effectiveDownloadUrl,
            releasePageUrl = pageUrl,
            fileName = sanitizeFileName(asset.name.ifBlank { "update-${release.tagName}.apk" }),
            sizeBytes = asset.sizeBytes,
            isPreRelease = release.isPreRelease,
            viaMirror = viaMirror,
        )
    }

    fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "app-release.apk" }
        return if (base.endsWith(".apk", ignoreCase = true)) base else "$base.apk"
    }

    fun formatGitHubApiError(
        code: Int,
        retryAfter: String?,
        rateLimitRemaining: String?,
        rateLimitReset: String?,
        body: String,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        if (code == 403 || code == 429) {
            val seconds = retryAfter?.trim()?.toLongOrNull()
            if (seconds != null) {
                return "GitHub API 请求受限，请在 $seconds 秒后重试"
            }
            if (rateLimitRemaining?.trim() == "0") {
                val epoch = rateLimitReset?.trim()?.toLongOrNull()
                if (epoch != null) {
                    val resetAt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                        .format(Instant.ofEpochSecond(epoch).atZone(zoneId))
                    return "GitHub API 请求额度已用完，请在 $resetAt 后重试（可切换国内镜像源）"
                }
                return "GitHub API 请求额度已用完，请稍后重试或切换国内镜像源"
            }
            return "GitHub API 暂时限制请求，请稍后重试或切换国内镜像源"
        }
        val detail = (parseJsonValue(body) as? Map<*, *>)
            ?.get("message")?.toString()?.takeIf { it.isNotBlank() }
        return detail?.let { "获取新版本出错 ($code)：$it" } ?: "获取新版本出错 ($code)"
    }

    fun parseReleaseJson(json: String): GitHubReleaseRecord? {
        val obj = parseJsonValue(json) as? Map<*, *> ?: return null
        return mapToRelease(obj)
    }

    fun parseReleaseListJson(json: String): List<GitHubReleaseRecord> {
        val list = parseJsonValue(json) as? List<*> ?: return emptyList()
        return list.mapNotNull { item -> (item as? Map<*, *>)?.let(::mapToRelease) }
    }

    private fun mapToRelease(map: Map<*, *>): GitHubReleaseRecord? {
        val tagName = map["tag_name"]?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val name = map["name"]?.toString().orEmpty()
        val body = map["body"]?.toString().orEmpty()
        val isPreRelease = map["prerelease"] as? Boolean ?: false
        val isDraft = map["draft"] as? Boolean ?: false
        val htmlUrl = map["html_url"]?.toString().orEmpty()
        val createdAtStr = map["created_at"]?.toString()
        val createdAtMillis = createdAtStr?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L
        val rawAssets = map["assets"] as? List<*> ?: emptyList<Any?>()
        val assets = rawAssets.mapNotNull { item ->
            val assetMap = item as? Map<*, *> ?: return@mapNotNull null
            val assetName = assetMap["name"]?.toString().orEmpty()
            val url = assetMap["browser_download_url"]?.toString().orEmpty()
            if (assetName.isBlank() || url.isBlank()) return@mapNotNull null
            val contentType = assetMap["content_type"]?.toString().orEmpty()
            val state = assetMap["state"]?.toString().orEmpty()
            val size = (assetMap["size"] as? Number)?.toLong() ?: 0L
            ReleaseAssetRecord(
                name = assetName,
                downloadUrl = url,
                contentType = contentType,
                state = state,
                sizeBytes = size,
            )
        }
        return GitHubReleaseRecord(
            tagName = tagName,
            name = name,
            body = body,
            isPreRelease = isPreRelease,
            isDraft = isDraft,
            htmlUrl = htmlUrl,
            createdAtMillis = createdAtMillis,
            assets = assets,
        )
    }

    /** Minimal zero-dependency RFC 8259 JSON parser so unit tests run purely on JVM without org.json stubs. */
    internal fun parseJsonValue(input: String): Any? = runCatching {
        val parser = MiniJsonParser(input)
        val value = parser.parseValue()
        parser.skipWhitespace()
        if (!parser.eof()) return null
        value
    }.getOrNull()
}

private class MiniJsonParser(private val s: String) {
    private var i = 0

    fun eof(): Boolean = i >= s.length

    fun skipWhitespace() {
        while (i < s.length && s[i].isWhitespace()) i++
    }

    fun parseValue(): Any? {
        skipWhitespace()
        if (i >= s.length) error("Unexpected EOF")
        return when (s[i]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> expectLiteral("true", true)
            'f' -> expectLiteral("false", false)
            'n' -> expectLiteral("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> error("Unexpected char ${s[i]} at $i")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        i++ // '{'
        val map = LinkedHashMap<String, Any?>()
        skipWhitespace()
        if (i < s.length && s[i] == '}') {
            i++
            return map
        }
        while (true) {
            skipWhitespace()
            if (i >= s.length || s[i] != '"') error("Expected string key at $i")
            val key = parseString()
            skipWhitespace()
            if (i >= s.length || s[i] != ':') error("Expected ':' at $i")
            i++
            map[key] = parseValue()
            skipWhitespace()
            if (i >= s.length) error("Unterminated object")
            when (s[i]) {
                ',' -> i++
                '}' -> { i++; return map }
                else -> error("Expected ',' or '}' at $i")
            }
        }
    }

    private fun parseArray(): List<Any?> {
        i++ // '['
        val list = ArrayList<Any?>()
        skipWhitespace()
        if (i < s.length && s[i] == ']') {
            i++
            return list
        }
        while (true) {
            list += parseValue()
            skipWhitespace()
            if (i >= s.length) error("Unterminated array")
            when (s[i]) {
                ',' -> i++
                ']' -> { i++; return list }
                else -> error("Expected ',' or ']' at $i")
            }
        }
    }

    private fun parseString(): String {
        i++ // '"'
        val out = StringBuilder()
        while (i < s.length) {
            val c = s[i++]
            when (c) {
                '"' -> return out.toString()
                '\\' -> {
                    if (i >= s.length) error("Unterminated escape")
                    when (val esc = s[i++]) {
                        '"', '\\', '/' -> out.append(esc)
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (i + 4 > s.length) error("Truncated unicode escape")
                            val code = s.substring(i, i + 4).toInt(16)
                            out.append(code.toChar())
                            i += 4
                        }
                        else -> out.append(esc)
                    }
                }
                else -> out.append(c)
            }
        }
        error("Unterminated string")
    }

    private fun parseNumber(): Number {
        val start = i
        if (s[i] == '-') i++
        while (i < s.length && s[i].isDigit()) i++
        var isFloat = false
        if (i < s.length && s[i] == '.') {
            isFloat = true
            i++
            while (i < s.length && s[i].isDigit()) i++
        }
        if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
            isFloat = true
            i++
            if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
            while (i < s.length && s[i].isDigit()) i++
        }
        val token = s.substring(start, i)
        return if (isFloat) token.toDouble() else (token.toLongOrNull() ?: token.toDouble())
    }

    private fun <T> expectLiteral(lit: String, value: T): T {
        if (!s.startsWith(lit, i)) error("Expected $lit at $i")
        i += lit.length
        return value
    }
}
