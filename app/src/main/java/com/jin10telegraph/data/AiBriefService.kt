package com.jin10telegraph.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class AiBrief(
    val coreImpact: String,
    val watchNext: String,
    val aShareBullish: String,
    val aShareBearish: String
)

data class StorylineAiReport(
    val stageOverview: String,
    val latestProgress: String,
    val watchNext: String,
    val marketImpact: String,
    val aShareBullish: String,
    val aShareBearish: String
) {
    fun toPlainText(title: String): String = buildString {
        appendLine("【$title · AI 深度综述】")
        appendLine("1. 阶段综述：$stageOverview")
        appendLine("2. 最新进展：$latestProgress")
        appendLine("3. 后续关注：$watchNext")
        appendLine("4. 事件影响：$marketImpact")
        appendLine("5. A股利好判断：$aShareBullish")
        append("6. A股利空/承压：$aShareBearish")
    }
}

object AiBriefService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(55, TimeUnit.SECONDS)
        .build()

    private val cache = ConcurrentHashMap<String, AiBrief>()
    private val storylineReportCache = ConcurrentHashMap<String, StorylineAiReport>()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    fun getCached(itemId: String): AiBrief? = cache[itemId]

    fun getCachedStorylineReport(key: String): StorylineAiReport? = storylineReportCache[key]

    suspend fun analyze(item: FlashItem, settings: AppSettings): Result<AiBrief> = withContext(Dispatchers.IO) {
        cache[item.id]?.let { return@withContext Result.success(it) }
        if (settings.aiApiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("请先在右上角设置中选择大模型并填写 API Key"))
        }

        val systemPrompt = """
            你是服务于A股与美股交易员的资深宏观与行业策略分析师。请紧扣给定单条快讯，输出精炼、客观、可执行的专业研判。
            必须严格只返回一个 JSON 对象（不要 Markdown 代码块或任何多余文字），包含 4 个字符串字段：
            {
              "core_impact": "核心与影响：55字内点明核心事实及对利率/汇率/情绪/行业景气度的直接传导。",
              "watch_next": "后续催化：45字内指出接下来需盯紧的关键数据、政策或催化节点。",
              "a_share_bullish": "A股潜在利好：列出直接或间接受益的 A 股细分板块及 2-3 只代表龙头标的；无明显利好写“暂无明确直接利好”。",
              "a_share_bearish": "A股潜在利空/承压：列出承压的 A 股细分板块及风险点/代表标的；无明显利空写“暂无明确直接利空”。"
            }
            要求：不编造未提及的数据，表述克制凝练。
        """.trimIndent()

        val userMsg = "信源：${item.source}\n快讯内容：${StorylineEngine.cleanWireText(item.fullText)}"

        callChatCompletion(systemPrompt, userMsg, settings).map { raw ->
            val parsed = parseBrief(raw)
            cache[item.id] = parsed
            parsed
        }
    }

    suspend fun summarizeMarket(items: List<FlashItem>, settings: AppSettings): Result<String> = withContext(Dispatchers.IO) {
        if (settings.aiApiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("请先在右上角设置中选择大模型并填写 API Key"))
        }
        val selected = items.filter { it.isImportant }.take(20).ifEmpty { items.take(20) }
        if (selected.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("暂无可供汇总的快讯"))
        }

        val corpus = selected.joinToString("\n") { "- [${it.displayTime}] ${it.fullText.take(140)}" }
        val systemPrompt = "你是服务于A股和美股投资者的盘面速览编辑。请基于以下最新快讯，提炼出 3 到 5 条当前最影响股市的核心主线，每条用序号列出、简洁直白、不超过 50 字，不要寒暄和多余废话。"

        callChatCompletion(systemPrompt, corpus, settings)
    }

    suspend fun summarizeStoryline(storyline: Storyline, settings: AppSettings): Result<StorylineAiReport> = withContext(Dispatchers.IO) {
        val cacheKey = "${storyline.id}_${storyline.count}_${storyline.latestTimestampMs}"
        storylineReportCache[cacheKey]?.let { return@withContext Result.success(it) }
        if (settings.aiApiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("请先在右上角设置中选择大模型并填写 API Key，即可一键生成深度综述"))
        }
        val corpus = storyline.items.take(18).reversed().joinToString("\n") {
            "- [${it.dateHeader.takeLast(5)} ${it.displayTime.take(5)} · ${it.source}] ${StorylineEngine.cleanWireText(it.fullText).take(160)}"
        }
        val systemPrompt = """
            你是服务于A股与全球市场专业投资者的卖方首席策略分析师。请严格基于下方按时间正序排列的同一主题事件快讯，输出专业、克制、逻辑严密的深度研判。
            必须严格只返回一个 JSON 对象（不要包含 Markdown 代码块或任何多余说明文字），包含以下 6 个字符串字段：
            {
              "stage_overview": "1. 阶段综述：用 60-90 字概括事件从起点到当前的演变脉络与核心矛盾。",
              "latest_progress": "2. 最新进展：用 40-80 字提炼最新一条或几条消息带来的边际变化与增量信号。",
              "watch_next": "3. 后续关注：用 40-80 字指出接下来需要重点跟踪的时间节点、关键数据、政策表态或催化事件。",
              "market_impact": "4. 事件影响：用 50-90 字分析该事件对市场风险偏好、利率/汇率/大宗商品以及相关产业链景气度的传导路径。",
              "a_share_bullish": "A股利好方向与标的：指出直接或间接受益的 A 股细分板块、核心逻辑及 2-4 只代表性 A 股龙头标的（写清简称，如中际旭创、紫金矿业、宁德时代等）；若无明确利好，写明“暂无明确直接利好”。",
              "a_share_bearish": "A股利空/承压方向与标的：指出面临成本上升、需求受抑或情绪承压的 A 股细分板块、风险点及代表性标的；若无明显利空，写明“暂无明确直接利空”。"
            }
            要求：紧扣给定事实，不编造未出现的数据，结论清晰可执行。
        """.trimIndent()

        val userMsg = "事件主题：${storyline.title}\n分类：${storyline.category} / ${storyline.themeTag}\n时间线快讯：\n$corpus"

        callChatCompletion(systemPrompt, userMsg, settings).map { raw ->
            val parsed = parseStorylineReport(raw)
            storylineReportCache[cacheKey] = parsed
            parsed
        }
    }

    private fun callChatCompletion(
        systemPrompt: String,
        userContent: String,
        settings: AppSettings
    ): Result<String> {
        return try {
            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userContent))
            }
            val payload = JSONObject().apply {
                put("model", settings.aiModel.ifBlank { AppSettings.DEFAULT_AI_MODEL })
                put("temperature", 0.2)
                put("messages", messages)
            }

            val req = Request.Builder()
                .url(settings.aiBaseUrl.ifBlank { AppSettings.DEFAULT_AI_URL })
                .header("Authorization", "Bearer ${settings.aiApiKey.trim()}")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return Result.failure(RuntimeException("AI 接口返回 HTTP ${resp.code}"))
                }
                val body = resp.body?.string().orEmpty()
                val content = JSONObject(body)
                    .optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content", "")
                    .orEmpty()
                    .trim()
                Result.success(content)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun extractJsonObject(raw: String): JSONObject? {
        val cleaned = raw
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return try {
            JSONObject(cleaned.substring(start, end + 1))
        } catch (_: Exception) {
            null
        }
    }

    private fun parseBrief(raw: String): AiBrief {
        val obj = extractJsonObject(raw)
        return if (obj != null) {
            AiBrief(
                coreImpact = obj.optString("core_impact", "").trim().ifBlank { raw.trim().take(120) },
                watchNext = obj.optString("watch_next", "").trim().ifBlank { "—" },
                aShareBullish = obj.optString("a_share_bullish", "").trim().ifBlank { "暂无明确直接利好" },
                aShareBearish = obj.optString("a_share_bearish", "").trim().ifBlank { "暂无明确直接利空" }
            )
        } else {
            AiBrief(
                coreImpact = raw.trim().take(140),
                watchNext = "点击原文结合盘面判断",
                aShareBullish = "—",
                aShareBearish = "—"
            )
        }
    }

    private fun parseStorylineReport(raw: String): StorylineAiReport {
        val obj = extractJsonObject(raw)
        return if (obj != null) {
            StorylineAiReport(
                stageOverview = obj.optString("stage_overview", "").trim().ifBlank { "—" },
                latestProgress = obj.optString("latest_progress", "").trim().ifBlank { "—" },
                watchNext = obj.optString("watch_next", "").trim().ifBlank { "—" },
                marketImpact = obj.optString("market_impact", "").trim().ifBlank { "—" },
                aShareBullish = obj.optString("a_share_bullish", "").trim().ifBlank { "暂无明确直接利好" },
                aShareBearish = obj.optString("a_share_bearish", "").trim().ifBlank { "暂无明确直接利空" }
            )
        } else {
            StorylineAiReport(
                stageOverview = raw.trim(),
                latestProgress = "请结合下方时间线查看最新节点",
                watchNext = "持续跟踪后续权威信源更新",
                marketImpact = "模型返回非结构化格式，已在上方展示原文",
                aShareBullish = "—",
                aShareBearish = "—"
            )
        }
    }
}
