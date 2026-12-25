package com.jin10telegraph.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object Jin10Repository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .build()

    private val htmlTagRegex = Regex("<[^>]+>")
    private val bracketTitleRegex = Regex("""^【([^】]+)】\s*(.*)$""", RegexOption.DOT_MATCHES_ALL)

    suspend fun fetchFlashList(
        apiUrl: String = AppSettings.DEFAULT_API_URL,
        appIdHeader: String = AppSettings.DEFAULT_APP_ID,
        maxTime: String? = null
    ): Result<List<FlashItem>> = withContext(Dispatchers.IO) {
        try {
            val base = apiUrl.toHttpUrlOrNull()
                ?: return@withContext Result.failure(IllegalArgumentException("无效的接口地址: $apiUrl"))

            val urlBuilder = base.newBuilder()
                .addQueryParameter("channel", "-8200")
                .addQueryParameter("vip", "1")
            if (!maxTime.isNullOrBlank()) {
                urlBuilder.addQueryParameter("max_time", maxTime)
            }

            val request = Request.Builder()
                .url(urlBuilder.build())
                .header("x-app-id", appIdHeader)
                .header("x-version", "1.0.0")
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(RuntimeException("HTTP ${response.code}"))
                }
                val body = response.body?.string().orEmpty()
                val root = JSONObject(body)
                val dataArr = root.optJSONArray("data")
                    ?: return@withContext Result.success(emptyList())

                val items = ArrayList<FlashItem>(dataArr.length())
                for (i in 0 until dataArr.length()) {
                    val obj = dataArr.optJSONObject(i) ?: continue
                    // 仅保留纯文字快讯，过滤日历(type==1)与广告
                    val type = obj.optInt("type", -1)
                    if (type != 0) continue
                    if (obj.optJSONObject("extras")?.optBoolean("ad", false) == true) continue

                    val id = obj.optString("id", "").trim()
                    val rawTime = obj.optString("time", "").trim()
                    val important = obj.optInt("important", 0) > 0
                    val dataObj = obj.optJSONObject("data") ?: continue

                    val rawContent = dataObj.optString("content", "")
                    val cleaned = cleanHtml(rawContent)
                    if (cleaned.isBlank()) continue

                    val rawTitle = cleanHtml(dataObj.optString("title", ""))
                    val (title, content) = splitTitleAndContent(rawTitle, cleaned)

                    val parts = rawTime.split(" ")
                    val datePart = parts.getOrNull(0) ?: ""
                    val timePart = parts.getOrNull(1) ?: rawTime

                    items.add(
                        FlashItem(
                            id = id.ifEmpty { "${rawTime}_${cleaned.hashCode()}" },
                            rawTime = rawTime,
                            dateHeader = datePart,
                            displayTime = timePart,
                            title = title,
                            content = content,
                            isImportant = important,
                            timestampMs = MarketSessionHelper.parseLocalTimeMs(rawTime)
                        )
                    )
                }
                Result.success(items)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun cleanHtml(input: String): String {
        return input
            .replace("<br>", "\n", ignoreCase = true)
            .replace("<br/>", "\n", ignoreCase = true)
            .replace("<br />", "\n", ignoreCase = true)
            .replace(htmlTagRegex, "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .trim()
    }

    private fun splitTitleAndContent(explicitTitle: String, cleaned: String): Pair<String, String> {
        if (explicitTitle.isNotBlank()) {
            return explicitTitle to cleaned
        }
        val match = bracketTitleRegex.find(cleaned)
        return if (match != null) {
            val extractedTitle = match.groupValues[1].trim()
            val rest = match.groupValues[2].trim()
            if (rest.isNotBlank()) extractedTitle to rest else "" to cleaned
        } else {
            "" to cleaned
        }
    }
}
