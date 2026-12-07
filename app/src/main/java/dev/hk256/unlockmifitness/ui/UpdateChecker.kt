package dev.hk256.unlockmifitness.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal data class ReleaseUpdateInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val releasePageUrl: String,
    val publishedDate: String?
)

internal sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseUpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data object NoReleaseFound : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

/**
 * 基于 GitHub Releases REST API 检查模块新版本。
 * 直接使用标准库 HttpURLConnection 与 org.json，避免为轻量版本检查引入额外网络库依赖。
 */
internal object UpdateChecker {
    private const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/Hakuin123/UnlockMiFitness/releases/latest"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 10_000

    suspend fun checkLatestRelease(
        currentVersionCode: Long,
        currentVersionName: String
    ): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(LATEST_RELEASE_API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "UnlockMiFitness-Android")
                }

                val responseCode = connection.responseCode
                when (responseCode) {
                    HttpURLConnection.HTTP_OK -> {
                        val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        parseReleaseResponse(body, currentVersionCode, currentVersionName)
                    }
                    HttpURLConnection.HTTP_NOT_FOUND -> UpdateCheckResult.NoReleaseFound
                    HttpURLConnection.HTTP_FORBIDDEN -> {
                        val remaining = connection.getHeaderField("X-RateLimit-Remaining")
                        if (remaining == "0") {
                            UpdateCheckResult.Error("GitHub API 请求过于频繁，请稍后再试")
                        } else {
                            UpdateCheckResult.Error("访问受限 (HTTP 403)")
                        }
                    }
                    else -> UpdateCheckResult.Error("服务器返回异常 (HTTP $responseCode)")
                }
            } catch (e: IOException) {
                UpdateCheckResult.Error("网络连接失败，请检查网络或代理设置")
            } catch (e: Exception) {
                UpdateCheckResult.Error("解析更新信息失败")
            } finally {
                connection?.disconnect()
            }
        }

    private fun parseReleaseResponse(
        jsonText: String,
        currentVersionCode: Long,
        currentVersionName: String
    ): UpdateCheckResult {
        val json = JSONObject(jsonText)
        val tagName = json.optString("tag_name").trim()
        if (tagName.isEmpty()) {
            return UpdateCheckResult.NoReleaseFound
        }

        if (!isNewerVersion(
                remoteTag = tagName,
                currentVersionCode = currentVersionCode,
                currentVersionName = currentVersionName
            )
        ) {
            return UpdateCheckResult.UpToDate
        }

        val name = json.optString("name").trim().ifEmpty { tagName }
        val body = json.optString("body").trim().ifEmpty { "暂无更新说明" }
        val htmlUrl = json.optString("html_url").trim()
        val publishedDate = json.optString("published_at").trim().take(10).takeIf { it.length == 10 }

        // 优先提取 APK 附件直链，便于用户一键下载；若未上传 APK 则回退到 Release 详情页
        val apkDownloadUrl = findApkDownloadUrl(json)
        val downloadUrl = apkDownloadUrl ?: htmlUrl
        if (downloadUrl.isEmpty()) {
            return UpdateCheckResult.Error("未找到可用的下载链接")
        }

        return UpdateCheckResult.UpdateAvailable(
            ReleaseUpdateInfo(
                tagName = tagName,
                title = name,
                releaseNotes = body,
                downloadUrl = downloadUrl,
                releasePageUrl = htmlUrl.ifEmpty { downloadUrl },
                publishedDate = publishedDate
            )
        )
    }

    private fun findApkDownloadUrl(releaseJson: JSONObject): String? {
        val assets = releaseJson.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val assetName = asset.optString("name")
            val url = asset.optString("browser_download_url").trim()
            if (assetName.endsWith(".apk", ignoreCase = true) && url.isNotEmpty()) {
                return url
            }
        }
        return null
    }

    /**
     * 优先根据 `<versionCode>-<versionName>`（或纯数字 tag）中的 `versionCode` 直接判断是否有更新，
     * 不参与 `versionName` 比较；仅当远端 tag 不含数字 `versionCode` 时才回退为语义化版本比较。
     */
    internal fun isNewerVersion(
        remoteTag: String,
        currentVersionCode: Long,
        currentVersionName: String
    ): Boolean {
        val parsedTag = parseReleaseTag(remoteTag)
        val remoteCode = parsedTag.versionCode
        if (remoteCode != null && currentVersionCode > 0L) {
            return remoteCode > currentVersionCode
        }
        return isNewerSemver(
            remoteVersion = parsedTag.versionName,
            currentVersion = currentVersionName
        )
    }

    private fun isNewerSemver(remoteVersion: String, currentVersion: String): Boolean {
        val remote = parseVersion(remoteVersion)
        val current = parseVersion(currentVersion)

        val maxLen = maxOf(remote.numbers.size, current.numbers.size)
        for (i in 0 until maxLen) {
            val r = remote.numbers.getOrElse(i) { 0 }
            val c = current.numbers.getOrElse(i) { 0 }
            if (r != c) return r > c
        }

        // 主版本号相同时，正式版高于预发布版（如 1.0.0 > 1.0.0-rc1）
        return when {
            remote.preRelease == null && current.preRelease != null -> true
            remote.preRelease != null && current.preRelease == null -> false
            remote.preRelease != null && current.preRelease != null ->
                remote.preRelease.compareTo(current.preRelease, ignoreCase = true) > 0
            else -> false
        }
    }

    private data class ParsedReleaseTag(
        val versionCode: Long?,
        val versionName: String
    )

    private fun parseReleaseTag(rawTag: String): ParsedReleaseTag {
        val trimmed = rawTag.trim()
        if (trimmed.isNotEmpty() && trimmed.all { it.isDigit() }) {
            trimmed.toLongOrNull()?.let { code ->
                return ParsedReleaseTag(versionCode = code, versionName = trimmed)
            }
        }
        val dashIndex = trimmed.indexOf('-')
        if (dashIndex > 0) {
            val prefix = trimmed.substring(0, dashIndex)
            val remainder = trimmed.substring(dashIndex + 1).trim()
            val code = if (prefix.all { it.isDigit() }) prefix.toLongOrNull() else null
            if (code != null && remainder.isNotEmpty()) {
                return ParsedReleaseTag(versionCode = code, versionName = remainder)
            }
        }
        return ParsedReleaseTag(versionCode = null, versionName = trimmed)
    }

    private data class ParsedVersion(
        val numbers: List<Int>,
        val preRelease: String?
    )

    private fun parseVersion(raw: String): ParsedVersion {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        val dashIndex = cleaned.indexOf('-')
        val corePart = if (dashIndex >= 0) cleaned.substring(0, dashIndex) else cleaned
        val preRelease = if (dashIndex >= 0) {
            cleaned.substring(dashIndex + 1).trim().ifEmpty { null }
        } else {
            null
        }
        val numbers = corePart
            .split('.')
            .mapNotNull { segment -> segment.takeWhile { it.isDigit() }.toIntOrNull() }
            .ifEmpty { listOf(0) }
        return ParsedVersion(numbers = numbers, preRelease = preRelease)
    }
}
