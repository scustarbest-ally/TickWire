package com.jin10telegraph.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class UpdateCheckResult(
    val currentVersion: String,
    val latestVersion: String,
    val hasUpdate: Boolean,
    val releaseNotes: String,
    val downloadUrl: String,
    val releasePageUrl: String
)

object AppUpdater {
    const val REPO_SLUG = "scustarbest-ally/TickWire"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO_SLUG/releases/latest"
    private const val API_LATEST_URL = "https://api.github.com/repos/$REPO_SLUG/releases/latest"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    fun getCurrentVersionName(context: Context): String {
        return try {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName?.trim().orEmpty().ifBlank { "2.4.1" }
        } catch (_: Exception) {
            "2.4.1"
        }
    }

    suspend fun checkLatestRelease(context: Context): Result<UpdateCheckResult> = withContext(Dispatchers.IO) {
        val current = getCurrentVersionName(context)
        try {
            val req = Request.Builder()
                .url(API_LATEST_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "TickWire-Android/$current")
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.code == 404) {
                    return@withContext Result.success(
                        UpdateCheckResult(
                            currentVersion = current,
                            latestVersion = current,
                            hasUpdate = false,
                            releaseNotes = "GitHub 仓库暂未发布 Release 版本。",
                            downloadUrl = RELEASES_PAGE_URL,
                            releasePageUrl = RELEASES_PAGE_URL
                        )
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("检查更新失败（HTTP ${resp.code}），请稍后重试或直接打开发布页"))
                }
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val rawTag = json.optString("tag_name", "").trim()
                val latest = rawTag.removePrefix("v").removePrefix("V").ifBlank { current }
                val htmlUrl = json.optString("html_url", RELEASES_PAGE_URL).ifBlank { RELEASES_PAGE_URL }
                val notes = json.optString("body", "").trim()

                var apkUrl = htmlUrl
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "")
                        val url = asset.optString("browser_download_url", "")
                        if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("http")) {
                            apkUrl = url
                            break
                        }
                    }
                }

                Result.success(
                    UpdateCheckResult(
                        currentVersion = current,
                        latestVersion = latest,
                        hasUpdate = isNewerVersion(latest, current),
                        releaseNotes = notes,
                        downloadUrl = apkUrl,
                        releasePageUrl = htmlUrl
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(RuntimeException("无法连接 GitHub（${e.javaClass.simpleName}），可点击右侧直接打开发布页"))
        }
    }

    private fun isNewerVersion(latest: String, current: String): Boolean {
        val lParts = latest.split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val cParts = current.split(".").map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(lParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val l = lParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        return false
    }
}
