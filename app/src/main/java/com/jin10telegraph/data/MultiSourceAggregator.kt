package com.jin10telegraph.data

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

enum class SourceHealthStatus {
    OK,
    SLOW,
    TIMEOUT,
    FAILED
}

data class SourceHealthResult(
    val id: String,
    val name: String,
    val region: String,
    val enabled: Boolean,
    val status: SourceHealthStatus,
    val latencyMs: Long,
    val itemCount: Int,
    val detail: String,
    val checkedAt: String
)

object MultiSourceAggregator {
    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val htmlRegex = Regex("<[^>]+>")
    private val localDateTimeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    private val _healthResults = MutableStateFlow<List<SourceHealthResult>>(emptyList())
    val healthResults: StateFlow<List<SourceHealthResult>> = _healthResults.asStateFlow()

    private val rssDatePatterns = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd HH:mm:ss"
    )

    private data class SourceProbeSpec(
        val id: String,
        val name: String,
        val region: String,
        val enabled: Boolean,
        val timeoutMs: Long,
        val fetch: suspend () -> Result<List<FlashItem>>
    )

    private fun buildSourceSpecs(settings: AppSettings): List<SourceProbeSpec> {
        val list = mutableListOf(
            SourceProbeSpec("jin10", "金十数据", "国内", settings.srcJin10, 6_000L) {
                Jin10Repository.fetchFlashList(settings.apiUrl, settings.appIdHeader)
            },
            SourceProbeSpec("wscn", "华尔街见闻", "国内", settings.srcWallstreetCn, 6_000L) {
                fetchWallstreetCnResult()
            },
            SourceProbeSpec("cls", "财联社", "国内", settings.srcCls, 6_000L) {
                fetchClsResult()
            },
            SourceProbeSpec("bloomberg", "Bloomberg", "海外", settings.srcBloomberg, 5_000L) {
                fetchRssResult("https://feeds.bloomberg.com/markets/news.rss", "Bloomberg", forceImportant = false, maxItems = 12)
            },
            SourceProbeSpec("wsj", "WSJ 华尔街日报", "海外", settings.srcWsj, 5_000L) {
                fetchRssResult("https://feeds.content.dowjones.io/public/rss/RSSMarketsMain", "WSJ", forceImportant = false, maxItems = 12)
            },
            SourceProbeSpec("ft", "FT 金融时报", "海外", settings.srcFt, 5_000L) {
                fetchRssResult("https://www.ft.com/markets?format=rss", "FT", forceImportant = false, maxItems = 10)
            },
            SourceProbeSpec("fed", "美联储 Fed", "海外", settings.srcFed, 5_000L) {
                fetchRssResult("https://www.federalreserve.gov/feeds/press_all.xml", "美联储", forceImportant = true, maxItems = 8)
            },
            SourceProbeSpec("ecb", "欧央行 ECB", "海外", settings.srcEcb, 5_000L) {
                fetchRssResult("https://www.ecb.europa.eu/rss/press.html", "欧央行", forceImportant = true, maxItems = 8)
            },
            SourceProbeSpec("hkma", "香港金管局", "海外", settings.srcHkma, 5_000L) {
                fetchRssResult("https://www.hkma.gov.hk/eng/other-information/rss/rss_press-release.xml", "HKMA", forceImportant = false, maxItems = 8)
            }
        )
        if (settings.customRssUrl.startsWith("http", ignoreCase = true)) {
            val customName = settings.customRssName.ifBlank { "自定义RSS" }
            list.add(
                SourceProbeSpec("custom_rss", customName, "自定义", true, 6_000L) {
                    fetchRssResult(settings.customRssUrl, customName, forceImportant = false, maxItems = 15)
                }
            )
        }
        return list
    }

    suspend fun checkSourcesHealth(
        settings: AppSettings,
        includeDisabled: Boolean = false
    ): List<SourceHealthResult> = coroutineScope {
        val specs = buildSourceSpecs(settings).filter { includeDisabled || it.enabled }
        val checkedAt = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val results = specs.map { spec ->
            async(Dispatchers.IO) {
                val startMs = SystemClock.elapsedRealtime()
                val probeOutcome = withTimeoutOrNull(spec.timeoutMs) {
                    try {
                        spec.fetch()
                    } catch (e: Exception) {
                        Result.failure(e)
                    }
                }
                val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
                when {
                    probeOutcome == null -> SourceHealthResult(
                        id = spec.id,
                        name = spec.name,
                        region = spec.region,
                        enabled = spec.enabled,
                        status = SourceHealthStatus.TIMEOUT,
                        latencyMs = elapsed,
                        itemCount = 0,
                        detail = "超时 (${spec.timeoutMs / 1000}s)",
                        checkedAt = checkedAt
                    )
                    probeOutcome.isFailure -> {
                        val err = probeOutcome.exceptionOrNull()
                        val isTimeout = err is SocketTimeoutException
                        SourceHealthResult(
                            id = spec.id,
                            name = spec.name,
                            region = spec.region,
                            enabled = spec.enabled,
                            status = if (isTimeout) SourceHealthStatus.TIMEOUT else SourceHealthStatus.FAILED,
                            latencyMs = elapsed,
                            itemCount = 0,
                            detail = formatProbeError(err),
                            checkedAt = checkedAt
                        )
                    }
                    else -> {
                        val items = probeOutcome.getOrDefault(emptyList())
                        when {
                            items.isEmpty() -> SourceHealthResult(
                                id = spec.id,
                                name = spec.name,
                                region = spec.region,
                                enabled = spec.enabled,
                                status = SourceHealthStatus.FAILED,
                                latencyMs = elapsed,
                                itemCount = 0,
                                detail = "返回为空",
                                checkedAt = checkedAt
                            )
                            elapsed >= 2_500L -> SourceHealthResult(
                                id = spec.id,
                                name = spec.name,
                                region = spec.region,
                                enabled = spec.enabled,
                                status = SourceHealthStatus.SLOW,
                                latencyMs = elapsed,
                                itemCount = items.size,
                                detail = "偏慢 · ${items.size}条",
                                checkedAt = checkedAt
                            )
                            else -> SourceHealthResult(
                                id = spec.id,
                                name = spec.name,
                                region = spec.region,
                                enabled = spec.enabled,
                                status = SourceHealthStatus.OK,
                                latencyMs = elapsed,
                                itemCount = items.size,
                                detail = "正常 · ${items.size}条",
                                checkedAt = checkedAt
                            )
                        }
                    }
                }
            }
        }.awaitAll()
        _healthResults.value = results
        results
    }

    private fun formatProbeError(err: Throwable?): String {
        return when (err) {
            is SocketTimeoutException -> "连接超时"
            is UnknownHostException -> "域名无法解析"
            is SSLException -> "TLS/证书异常"
            else -> {
                val msg = err?.message.orEmpty()
                when {
                    msg.startsWith("HTTP ") -> msg
                    msg.contains("timeout", ignoreCase = true) -> "请求超时"
                    msg.contains("refused", ignoreCase = true) -> "连接被拒"
                    msg.isNotBlank() -> msg.take(18)
                    else -> "拉取失败"
                }
            }
        }
    }

    suspend fun fetchAllEnabled(
        settings: AppSettings,
        onBatchReady: ((List<FlashItem>) -> Unit)? = null
    ): Result<List<FlashItem>> = coroutineScope {
        val specs = buildSourceSpecs(settings).filter { it.enabled }
        if (specs.isEmpty()) {
            return@coroutineScope Result.success(emptyList())
        }

        val tasks = specs.map { spec ->
            async(Dispatchers.IO) {
                val items = withTimeoutOrNull(spec.timeoutMs) {
                    try {
                        spec.fetch().getOrDefault(emptyList())
                    } catch (_: Exception) {
                        emptyList()
                    }
                }.orEmpty()
                if (items.isNotEmpty()) {
                    onBatchReady?.invoke(items)
                }
                items
            }
        }

        val combined = tasks.awaitAll().flatten()
        if (combined.isEmpty()) {
            return@coroutineScope Result.failure(RuntimeException("所有已启用信源均拉取超时或失败，请检查网络"))
        }

        val deduplicated = deduplicateAcrossSources(combined)
        Result.success(deduplicated)
    }

    private val sentimentPrefixRegex = Regex("""^\[(利多|利空|中性)\]\s*(·\s*)?""")

    private fun fetchClsResult(): Result<List<FlashItem>> {
        return try {
            val req = Request.Builder()
                .url("https://speedup.cv/feed.xml")
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return Result.failure(RuntimeException("HTTP ${resp.code}"))
                val xml = resp.body?.string().orEmpty()
                Result.success(parseClsFromFeedXml(xml))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseClsFromFeedXml(xml: String): List<FlashItem> {
        val out = mutableListOf<FlashItem>()
        try {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = false
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml.trimStart('\uFEFF')))

            var inItem = false
            var tag = ""
            var title = ""
            var desc = ""
            var link = ""
            var pubDate = ""
            var sourceName = ""
            var sourceUrl = ""

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT && out.size < 30) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        tag = parser.name.lowercase(Locale.US)
                        if (tag == "item") {
                            inItem = true
                            title = ""; desc = ""; link = ""; pubDate = ""; sourceName = ""; sourceUrl = ""
                        } else if (inItem && tag == "source") {
                            sourceUrl = parser.getAttributeValue(null, "url").orEmpty()
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inItem) {
                            val text = parser.text.orEmpty()
                            when (tag) {
                                "title" -> title += text
                                "description" -> desc += text
                                "link" -> if (link.isBlank()) link += text
                                "pubdate" -> pubDate += text
                                "source" -> sourceName += text
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val endTag = parser.name.lowercase(Locale.US)
                        if (endTag == "item") {
                            inItem = false
                            if (sourceName.contains("财联社")) {
                                val cleanTitle = cleanHtml(title)
                                val rawDesc = cleanHtml(desc).replace(sentimentPrefixRegex, "").trim()
                                val strippedDesc = if (cleanTitle.isNotBlank() && rawDesc.startsWith("【$cleanTitle】")) {
                                    rawDesc.removePrefix("【$cleanTitle】").trim()
                                } else {
                                    rawDesc
                                }
                                if (cleanTitle.isNotBlank() || strippedDesc.isNotBlank()) {
                                    val epochMs = parseRssDate(pubDate.trim())
                                    val rawTime = formatEpoch(epochMs)
                                    val parts = rawTime.split(" ")
                                    val bodyText = if (strippedDesc.isNotBlank() && strippedDesc != cleanTitle) strippedDesc else cleanTitle
                                    val finalTitle = if (strippedDesc.isNotBlank() && strippedDesc != cleanTitle) cleanTitle else ""
                                    val finalUrl = sourceUrl.ifBlank { link.trim() }
                                    out.add(
                                        FlashItem(
                                            id = "cls_${(cleanTitle + finalUrl).hashCode()}",
                                            rawTime = rawTime,
                                            dateHeader = parts.getOrElse(0) { "" },
                                            displayTime = parts.getOrElse(1) { rawTime },
                                            title = finalTitle,
                                            content = bodyText,
                                            isImportant = false,
                                            source = "财联社",
                                            sourceUrl = finalUrl,
                                            timestampMs = epochMs
                                        )
                                    )
                                }
                            }
                        }
                        tag = ""
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun fetchWallstreetCnResult(): Result<List<FlashItem>> {
        return try {
            val req = Request.Builder()
                .url("https://api-one-wscn.awtmt.com/apiv1/content/lives?channel=global-channel&client=pc&limit=25")
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return Result.failure(RuntimeException("HTTP ${resp.code}"))
                val body = resp.body?.string().orEmpty()
                val arr = JSONObject(body).optJSONObject("data")?.optJSONArray("items")
                    ?: return Result.success(emptyList())

                val out = ArrayList<FlashItem>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = "wscn_${obj.optLong("id", 0L)}"
                    val epochSec = obj.optLong("display_time", 0L)
                    if (epochSec <= 0L) continue
                    val rawTime = formatEpoch(epochSec * 1000L)
                    val parts = rawTime.split(" ")
                    val title = cleanHtml(obj.optString("title", ""))
                    val content = cleanHtml(obj.optString("content_text", "").ifBlank { obj.optString("content", "") })
                    if (content.isBlank() && title.isBlank()) continue
                    val score = obj.optInt("score", 1)
                    val uri = obj.optString("uri", "")

                    out.add(
                        FlashItem(
                            id = id,
                            rawTime = rawTime,
                            dateHeader = parts.getOrElse(0) { "" },
                            displayTime = parts.getOrElse(1) { rawTime },
                            title = title,
                            content = content.ifBlank { title },
                            isImportant = score >= 2,
                            source = "见闻",
                            sourceUrl = uri,
                            timestampMs = epochSec * 1000L
                        )
                    )
                }
                Result.success(out)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fetchRssResult(
        url: String,
        sourceName: String,
        forceImportant: Boolean,
        maxItems: Int
    ): Result<List<FlashItem>> {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return Result.failure(RuntimeException("HTTP ${resp.code}"))
                val xml = resp.body?.string().orEmpty()
                Result.success(parseRssXml(xml, sourceName, forceImportant, maxItems))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseRssXml(
        xml: String,
        sourceName: String,
        forceImportant: Boolean,
        maxItems: Int
    ): List<FlashItem> {
        val out = mutableListOf<FlashItem>()
        try {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = false
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml.trimStart('\uFEFF')))

            var inItem = false
            var tag = ""
            var title = ""
            var desc = ""
            var link = ""
            var pubDate = ""

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT && out.size < maxItems) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        tag = parser.name.lowercase(Locale.US)
                        if (tag == "item" || tag == "entry") {
                            inItem = true
                            title = ""; desc = ""; link = ""; pubDate = ""
                        } else if (inItem && tag == "link") {
                            val href = parser.getAttributeValue(null, "href")
                            if (!href.isNullOrBlank()) link = href
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inItem) {
                            val text = parser.text.orEmpty()
                            when (tag) {
                                "title" -> title += text
                                "description", "summary" -> desc += text
                                "link" -> if (link.isBlank()) link += text
                                "pubdate", "published", "updated", "dc:date" -> pubDate += text
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val endTag = parser.name.lowercase(Locale.US)
                        if (endTag == "item" || endTag == "entry") {
                            inItem = false
                            val cleanTitle = cleanHtml(title)
                            val cleanDesc = cleanHtml(desc)
                            if (cleanTitle.isNotBlank() || cleanDesc.isNotBlank()) {
                                val epochMs = parseRssDate(pubDate.trim())
                                val rawTime = formatEpoch(epochMs)
                                val parts = rawTime.split(" ")
                                val bodyText = if (cleanDesc.isNotBlank() && cleanDesc != cleanTitle) cleanDesc else cleanTitle
                                val finalTitle = if (cleanDesc.isNotBlank() && cleanDesc != cleanTitle) cleanTitle else ""
                                out.add(
                                    FlashItem(
                                        id = "rss_${sourceName}_${(cleanTitle + link).hashCode()}",
                                        rawTime = rawTime,
                                        dateHeader = parts.getOrElse(0) { "" },
                                        displayTime = parts.getOrElse(1) { rawTime },
                                        title = finalTitle,
                                        content = bodyText,
                                        isImportant = forceImportant,
                                        source = sourceName,
                                        sourceUrl = link.trim(),
                                        timestampMs = epochMs
                                    )
                                )
                            }
                        }
                        tag = ""
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Exception) {
        }
        return out
    }

    private const val DEDUP_WINDOW_MS = 2L * 60L * 60L * 1000L

    fun deduplicateAcrossSources(items: List<FlashItem>): List<FlashItem> {
        if (items.size <= 1) return items
        val sorted = items.sortedByDescending { it.rawTime }
        val kept = ArrayList<FlashItem>(sorted.size)
        val keptBigrams = ArrayList<Set<String>>(sorted.size)
        val keptTs = ArrayList<Long>(sorted.size)
        val idToIndex = HashMap<String, Int>(sorted.size * 2)

        for (candidate in sorted) {
            val candTs = candidate.effectiveTimestampMs
            var dupIdx = idToIndex[candidate.id] ?: -1

            val candBigrams = if (dupIdx < 0) buildBigrams(candidate.fullText) else emptySet()

            if (dupIdx < 0 && candBigrams.isNotEmpty()) {
                // sorted 按时间倒序排列，倒序回看仅比对 2 小时窗口内的相邻快讯，大幅削减 CPU 开销
                for (i in kept.lastIndex downTo 0) {
                    val existTs = keptTs[i]
                    if (candTs > 0L && existTs > 0L && (existTs - candTs) > DEDUP_WINDOW_MS) {
                        break
                    }
                    if (kept[i].dateHeader == candidate.dateHeader &&
                        setOverlap(keptBigrams[i], candBigrams) >= 0.45
                    ) {
                        dupIdx = i
                        break
                    }
                }
            }

            if (dupIdx < 0) {
                val newIdx = kept.size
                kept.add(candidate)
                keptBigrams.add(if (candBigrams.isNotEmpty()) candBigrams else buildBigrams(candidate.fullText))
                keptTs.add(candTs)
                idToIndex[candidate.id] = newIdx
            } else {
                val existing = kept[dupIdx]
                val primary = if (candidate.isImportant && !existing.isImportant) candidate else existing
                val other = if (primary === candidate) existing else candidate
                val mergedCorroborated = (
                    primary.corroboratedSources +
                        other.corroboratedSources +
                        listOf(other.source)
                    ).distinct().filter { it.isNotBlank() && it != primary.source }
                val merged = primary.copy(
                    isImportant = primary.isImportant || other.isImportant,
                    sourceUrl = primary.sourceUrl.ifBlank { other.sourceUrl },
                    corroboratedSources = mergedCorroborated,
                    timestampMs = primary.effectiveTimestampMs.takeIf { it > 0L } ?: other.effectiveTimestampMs
                )
                kept[dupIdx] = merged
                idToIndex[merged.id] = dupIdx
                idToIndex[other.id] = dupIdx
            }
        }
        return kept
    }

    private fun buildBigrams(text: String): Set<String> {
        if (text.length < 6) return emptySet()
        val limit = minOf(text.length, 70)
        val set = HashSet<String>(limit)
        for (i in 0 until limit - 1) {
            set.add(text.substring(i, i + 2))
        }
        return set
    }

    private fun setOverlap(setA: Set<String>, setB: Set<String>): Double {
        if (setA.isEmpty() || setB.isEmpty()) return 0.0
        val smaller = if (setA.size <= setB.size) setA else setB
        val larger = if (smaller === setA) setB else setA
        var inter = 0
        for (token in smaller) {
            if (larger.contains(token)) inter++
        }
        return inter.toDouble() / smaller.size.toDouble()
    }

    private fun parseRssDate(raw: String): Long {
        if (raw.isBlank()) return System.currentTimeMillis()
        for (pattern in rssDatePatterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                if (pattern.endsWith("'Z'")) {
                    sdf.timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(raw)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return System.currentTimeMillis()
    }

    @Synchronized
    private fun formatEpoch(epochMs: Long): String {
        localDateTimeFmt.timeZone = TimeZone.getDefault()
        return localDateTimeFmt.format(Date(epochMs))
    }

    private fun cleanHtml(input: String): String {
        return input
            .replace("<br>", "\n", ignoreCase = true)
            .replace("<br/>", "\n", ignoreCase = true)
            .replace("<br />", "\n", ignoreCase = true)
            .replace(htmlRegex, "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .trim()
    }
}
