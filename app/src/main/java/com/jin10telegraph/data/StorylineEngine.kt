package com.jin10telegraph.data

enum class StoryStatus(val label: String) {
    HEATING("持续发酵"),
    ACTIVE("新近升温"),
    SETTLED("阶段沉淀")
}

data class Storyline(
    val id: String,
    val title: String,
    val category: String,           // "央行/宏观" | "美股/科技" | "A股/港股" | "大宗/汇率" | "自选"
    val themeTag: String,           // 细分主题，如 "美联储" / "布伦特原油" / "英伟达"
    val status: StoryStatus,
    val items: List<FlashItem>,     // 按时间倒序（最新在前）
    val originSummary: String,      // 起点摘要（去电报套话）
    val latestSummary: String,      // 最新推进摘要（去电报套话）
    val latestTimestampMs: Long,
    val sourceCount: Int,
    val sourcesLabel: String,
    val mentionedEntities: List<String>, // 精确提及的标的/资产/机构（可点击穿透追踪）
    val hasImportant: Boolean,
    val isCustomTrack: Boolean = false
) {
    val count: Int get() = items.size
}

object StorylineEngine {
    private val wirePrefixRegex = Regex(
        """^(财联社|金十数据|华尔街见闻|第一财经|证券时报e公司|每经AI快讯|格隆汇|智通财经)[^，,：:。\s]{0,14}[电讯丨|：:，,\s]+"""
    )
    private val leadingBracketRegex = Regex("""^【([^】]+)】\s*""")
    private val sentenceSplitRegex = Regex("""[。！？；\n]""")

    private data class FineTopicRule(
        val id: String,
        val category: String,
        val tag: String,
        val keywords: List<String>,
        val excludeKeywords: List<String> = emptyList()
    )

    // 细粒度专业事件主题（严格隔离不同央行与不同大宗商品，杜绝大杂烩）
    private val fineTopics = listOf(
        FineTopicRule("fed", "央行/宏观", "美联储", listOf("美联储", "FOMC", "鲍威尔", "点阵图", "美债", "Federal Reserve")),
        FineTopicRule("pboc", "央行/宏观", "中国央行", listOf("中国人民银行", "人行", "LPR", "降准", "逆回购", "MLF", "社融", "发行库"), excludeKeywords = listOf("菲律宾", "日本央行", "欧央行", "欧洲央行", "英央行")),
        FineTopicRule("boj_ecb", "央行/宏观", "日欧央行", listOf("日本央行", "日央行", "植田和男", "欧央行", "欧洲央行", "拉加德", "英国央行", "ECB")),
        FineTopicRule("us_macro", "央行/宏观", "美国通胀/就业", listOf("美国CPI", "核心PCE", "非农", "初请失业金", "失业率", "美国GDP", "ISM")),
        FineTopicRule("tariff", "央行/宏观", "关税/出口管制", listOf("关税", "贸易战", "出口管制", "实体清单", "芯片法案", "制裁", "商务部")),
        FineTopicRule("ai_chip", "美股/科技", "AI 算力/芯片", listOf("英伟达", "NVIDIA", "台积电", "AMD", "博通", "OpenAI", "大模型", "算力", "光模块", "HBM")),
        FineTopicRule("us_tech", "美股/科技", "美股科技龙头", listOf("苹果", "Apple", "微软", "Microsoft", "特斯拉", "Tesla", "谷歌", "Alphabet", "亚马逊", "Meta", "纳指", "标普500")),
        FineTopicRule("a_share", "A股/港股", "A股盘面/资金", listOf("沪指", "深成指", "创业板指", "科创50", "涨停分析", "两市成交", "北向资金", "A股")),
        FineTopicRule("hk_share", "A股/港股", "港股/中概", listOf("港股", "恒生指数", "恒生科技", "恒指", "恒科", "南向资金", "腾讯", "阿里巴巴", "美团", "泡泡玛特")),
        FineTopicRule("ev_battery", "A股/港股", "新能源/车企", listOf("宁德时代", "比亚迪", "锂电", "固态电池", "光伏", "储能", "新能源汽车")),
        FineTopicRule("oil", "大宗/汇率", "原油/能源", listOf("布伦特", "WTI", "原油", "油价", "OPEC", "欧佩克", "天然气")),
        FineTopicRule("gold", "大宗/汇率", "黄金/贵金属", listOf("现货黄金", "COMEX黄金", "金价", "黄金", "白银", "铜价", "COMEX铜")),
        FineTopicRule("fx", "大宗/汇率", "美元/汇率", listOf("美元指数", "离岸人民币", "在岸人民币", "人民币中间价", "美元兑日元", "汇率"))
    )

    // 用于从快讯正文中精确提取真实提及的关联标的/资产（100% 原文匹配，零臆测）
    private val entityCatalog = listOf(
        "美债", "美元指数", "离岸人民币", "现货黄金", "布伦特原油", "WTI原油",
        "标普500", "纳指", "道指", "沪指", "创业板", "恒生科技", "恒指",
        "英伟达", "特斯拉", "苹果", "微软", "谷歌", "亚马逊", "Meta", "台积电", "OpenAI",
        "腾讯", "阿里巴巴", "宁德时代", "比亚迪", "茅台",
        "美联储", "中国央行", "日本央行", "欧央行", "OPEC", "CPI", "非农", "LPR"
    )

    fun cleanWireText(raw: String): String {
        val noPrefix = raw.trim().replace(wirePrefixRegex, "").trim()
        val bracketMatch = leadingBracketRegex.find(noPrefix)
        return if (bracketMatch != null) {
            val rest = noPrefix.removeRange(bracketMatch.range).trim()
            if (rest.isNotBlank()) rest else bracketMatch.groupValues[1].trim()
        } else {
            noPrefix
        }
    }

    fun extractCrispHeadline(item: FlashItem, maxLen: Int = 34): String {
        val explicit = item.title.trim().replace(wirePrefixRegex, "").trim()
        if (explicit.length in 6..maxLen) return explicit
        if (explicit.length > maxLen) return trimToNaturalBoundary(explicit, maxLen)

        val cleaned = cleanWireText(item.content)
        val firstClause = sentenceSplitRegex.split(cleaned).firstOrNull()?.trim().orEmpty()
        return trimToNaturalBoundary(firstClause.ifBlank { cleaned }, maxLen)
    }

    private fun trimToNaturalBoundary(text: String, maxLen: Int): String {
        if (text.length <= maxLen) return text
        val sub = text.take(maxLen)
        val lastBreak = maxOf(sub.lastIndexOf('，'), sub.lastIndexOf('、'), sub.lastIndexOf(' '), sub.lastIndexOf('：'))
        return if (lastBreak >= maxLen / 2) sub.take(lastBreak) + "…" else sub + "…"
    }

    fun buildAutoStorylines(
        items: List<FlashItem>,
        userKeywords: List<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): List<Storyline> {
        if (items.size < 2) return emptyList()

        val usedItemIds = HashSet<String>()
        val result = mutableListOf<Storyline>()

        // 1. 用户自选关键词：优先聚出事件脉络（>= 2 条进展）
        for (kw in userKeywords.distinct()) {
            if (kw.length < 2) continue
            val matched = items.filter { it.fullText.contains(kw, ignoreCase = true) }
            if (matched.size >= 2) {
                matched.forEach { usedItemIds.add(it.id) }
                result.add(
                    buildStorylineObject(
                        id = "user_$kw",
                        category = "自选",
                        themeTag = kw,
                        matched = matched,
                        nowMs = nowMs,
                        titlePrefix = "$kw："
                    )
                )
            }
        }

        // 2. 细粒度专业事件主题聚类（用实际领衔快讯生成事件型标题，告别死板分类名）
        for (rule in fineTopics) {
            val matched = items.filter { item ->
                val text = item.fullText
                val hit = rule.keywords.any { kw -> text.contains(kw, ignoreCase = true) }
                val excluded = rule.excludeKeywords.any { ex -> text.contains(ex, ignoreCase = true) }
                hit && !excluded
            }
            if (matched.size >= 2) {
                matched.forEach { usedItemIds.add(it.id) }
                result.add(
                    buildStorylineObject(
                        id = "topic_${rule.id}",
                        category = rule.category,
                        themeTag = rule.tag,
                        matched = matched,
                        nowMs = nowMs
                    )
                )
            }
        }

        // 3. 剩余快讯按文本高相似度聚出突发事件脉络（相似度 >= 0.34）
        val leftovers = items.filter { !usedItemIds.contains(it.id) }.take(80)
        val clusters = mutableListOf<MutableList<FlashItem>>()
        val clusterBigrams = mutableListOf<Set<String>>()

        for (item in leftovers) {
            val bg = buildBigrams(cleanWireText(item.fullText))
            if (bg.size < 6) continue
            var placed = false
            for (i in clusters.indices) {
                if (overlap(clusterBigrams[i], bg) >= 0.34) {
                    clusters[i].add(item)
                    placed = true
                    break
                }
            }
            if (!placed && clusters.size < 20) {
                clusters.add(mutableListOf(item))
                clusterBigrams.add(bg)
            }
        }

        clusters.filter { it.size >= 2 }.forEachIndexed { idx, group ->
            result.add(
                buildStorylineObject(
                    id = "burst_${idx}_${group.first().id}",
                    category = inferCategory(group),
                    themeTag = "突发聚焦",
                    matched = group,
                    nowMs = nowMs
                )
            )
        }

        return result
            .distinctBy { it.id }
            .sortedWith(
                compareByDescending<Storyline> { it.status == StoryStatus.HEATING }
                    .thenByDescending { it.hasImportant }
                    .thenByDescending { it.sourceCount >= 2 }
                    .thenByDescending { it.latestTimestampMs }
            )
            .take(18)
    }

    fun buildCustomStoryline(
        query: String,
        items: List<FlashItem>,
        nowMs: Long = System.currentTimeMillis()
    ): Storyline? {
        val q = query.trim()
        if (q.isBlank()) return null
        val matched = items.filter { it.fullText.contains(q, ignoreCase = true) }
        if (matched.isEmpty()) return null
        return buildStorylineObject(
            id = "custom_$q",
            category = "自选",
            themeTag = q,
            matched = matched,
            nowMs = nowMs,
            explicitTitle = "「$q」近 48 小时演化脉络",
            isCustomTrack = true
        )
    }

    private fun buildStorylineObject(
        id: String,
        category: String,
        themeTag: String,
        matched: List<FlashItem>,
        nowMs: Long,
        titlePrefix: String = "",
        explicitTitle: String? = null,
        isCustomTrack: Boolean = false
    ): Storyline {
        val sorted = matched.sortedByDescending { it.rawTime }
        val latest = sorted.first()
        val origin = sorted.last()

        // 优先取带官方标题/标红/多源印证的快讯作为事件型标题
        val leadItem = sorted.firstOrNull { it.isImportant && it.title.isNotBlank() }
            ?: sorted.firstOrNull { it.corroboratedCount > 0 }
            ?: sorted.firstOrNull { it.title.isNotBlank() }
            ?: latest

        val computedTitle = explicitTitle ?: run {
            val h = extractCrispHeadline(leadItem, maxLen = 30)
            if (titlePrefix.isNotBlank() && !h.contains(themeTag, ignoreCase = true)) "$titlePrefix$h" else h
        }

        val allSources = sorted.flatMap { listOf(it.source) + it.corroboratedSources }
            .filter { it.isNotBlank() }
            .distinct()

        val ageMs = nowMs - latest.effectiveTimestampMs
        val status = when {
            ageMs in 0..(35 * 60_000L) && sorted.size >= 3 -> StoryStatus.HEATING
            ageMs in 0..(2 * 60 * 60_000L) -> StoryStatus.ACTIVE
            else -> StoryStatus.SETTLED
        }

        val combinedText = sorted.take(10).joinToString(" ") { it.fullText }
        val entities = entityCatalog
            .filter { combinedText.contains(it, ignoreCase = true) }
            .take(5)

        return Storyline(
            id = id,
            title = computedTitle,
            category = category,
            themeTag = themeTag,
            status = status,
            items = sorted,
            originSummary = trimToNaturalBoundary(cleanWireText(origin.fullText), 56),
            latestSummary = trimToNaturalBoundary(cleanWireText(latest.fullText), 64),
            latestTimestampMs = latest.effectiveTimestampMs,
            sourceCount = allSources.size.coerceAtLeast(1),
            sourcesLabel = allSources.take(3).joinToString(" · "),
            mentionedEntities = entities,
            hasImportant = sorted.any { it.isImportant },
            isCustomTrack = isCustomTrack
        )
    }

    private fun inferCategory(items: List<FlashItem>): String {
        val text = items.joinToString(" ") { it.fullText }
        return when {
            listOf("美联储", "央行", "CPI", "GDP", "关税", "利率", "非农").any { text.contains(it, ignoreCase = true) } -> "央行/宏观"
            listOf("原油", "黄金", "美元", "人民币", "日元", "铜").any { text.contains(it, ignoreCase = true) } -> "大宗/汇率"
            listOf("美股", "纳指", "标普", "英伟达", "苹果", "特斯拉", "微软").any { text.contains(it, ignoreCase = true) } -> "美股/科技"
            else -> "A股/港股"
        }
    }

    private fun buildBigrams(text: String): Set<String> {
        if (text.length < 8) return emptySet()
        val limit = minOf(text.length, 60)
        val set = HashSet<String>(limit)
        for (i in 0 until limit - 1) {
            set.add(text.substring(i, i + 2))
        }
        return set
    }

    private fun overlap(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val smaller = if (a.size <= b.size) a else b
        val larger = if (smaller === a) b else a
        var hit = 0
        for (t in smaller) if (larger.contains(t)) hit++
        return hit.toDouble() / smaller.size.toDouble()
    }
}
