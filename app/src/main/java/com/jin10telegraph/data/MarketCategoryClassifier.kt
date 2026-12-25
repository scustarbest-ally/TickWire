package com.jin10telegraph.data

enum class FlashFilter(val label: String) {
    ALL("全部"),
    IMPORTANT("要闻"),
    CN_HK("A股/港股"),
    US_GLOBAL("美股/海外"),
    CORROBORATED("多源印证")
}

object MarketCategoryClassifier {

    private val cnHkSources = setOf("香港金管局")

    private val usGlobalSources = setOf("Bloomberg", "WSJ", "FT", "Fed", "ECB")

    private val cnHkKeywords = listOf(
        "A股", "沪指", "深成指", "创业板", "科创板", "北交所", "沪深", "上证", "深证", "中证",
        "港股", "恒生", "恒指", "恒科", "港交所", "北向", "南向", "陆股通", "港股通",
        "中国央行", "人民银行", "人行", "证监会", "金融监管总局", "国家发改委", "发改委",
        "财政部", "工信部", "商务部", "统计局", "国务院", "政治局", "国资委", "国常会",
        "LPR", "MLF", "逆回购", "降准", "人民币", "离岸人民币", "在岸人民币", "社融",
        "中概", "茅台", "宁德时代", "比亚迪", "腾讯", "阿里巴巴", "美团", "小米", "中芯国际",
        "华为", "寒武纪", "涨停", "跌停", "两市", "沪市", "深市", "A50", "富时中国",
        "中国", "国内", "内地", "香港"
    )

    private val usGlobalKeywords = listOf(
        "美股", "纳指", "纳斯达克", "道指", "道琼斯", "标普", "罗素", "华尔街", "费城半导体",
        "美联储", "鲍威尔", "FOMC", "美债", "美元", "非农", "CPI", "PCE", "PPI", "初请",
        "美国", "白宫", "特朗普", "关税", "欧央行", "欧洲央行", "日本央行", "日央行", "英央行",
        "英伟达", "NVIDIA", "苹果", "Apple", "微软", "Microsoft", "谷歌", "Google", "Alphabet",
        "亚马逊", "Amazon", "Meta", "特斯拉", "Tesla", "AMD", "博通", "台积电", "OpenAI",
        "Anthropic", "甲骨文", "奈飞", "伯克希尔", "摩根", "高盛", "花旗", "瑞银",
        "现货黄金", "COMEX", "WTI", "布伦特", "原油", "比特币", "以太坊", "欧股", "日经",
        "盘前", "盘后", "隔夜", "海外", "欧洲", "日本", "中东", "俄乌"
    )

    fun matches(item: FlashItem, filter: FlashFilter): Boolean {
        return when (filter) {
            FlashFilter.ALL -> true
            FlashFilter.IMPORTANT -> item.isImportant
            FlashFilter.CORROBORATED -> item.corroboratedCount > 0
            FlashFilter.CN_HK -> isCnHk(item)
            FlashFilter.US_GLOBAL -> isUsGlobal(item)
        }
    }

    fun isCnHk(item: FlashItem): Boolean {
        if (item.source in cnHkSources) return true
        val text = item.fullText
        return cnHkKeywords.any { text.contains(it, ignoreCase = true) }
    }

    fun isUsGlobal(item: FlashItem): Boolean {
        if (item.source in usGlobalSources) return true
        val text = item.fullText
        return usGlobalKeywords.any { text.contains(it, ignoreCase = true) }
    }
}
