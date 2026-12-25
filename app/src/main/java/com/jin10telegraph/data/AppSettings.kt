package com.jin10telegraph.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "tickwire_prefs_v4")

enum class AiProviderPreset(
    val label: String,
    val subtitle: String,
    val baseUrl: String,
    val defaultModel: String
) {
    DEEPSEEK(
        label = "DeepSeek",
        subtitle = "deepseek-chat",
        baseUrl = "https://api.deepseek.com/chat/completions",
        defaultModel = "deepseek-chat"
    ),
    KIMI(
        label = "Kimi",
        subtitle = "moonshot-v1-8k",
        baseUrl = "https://api.moonshot.cn/v1/chat/completions",
        defaultModel = "moonshot-v1-8k"
    ),
    GPT(
        label = "GPT",
        subtitle = "gpt-4o-mini",
        baseUrl = "https://api.openai.com/v1/chat/completions",
        defaultModel = "gpt-4o-mini"
    );

    companion object {
        fun detectFromUrl(url: String): AiProviderPreset {
            val lower = url.lowercase()
            return when {
                lower.contains("moonshot") || lower.contains("kimi") -> KIMI
                lower.contains("openai") -> GPT
                else -> DEEPSEEK
            }
        }
    }
}

data class AppSettings(
    val onlyImportantUi: Boolean = false,
    val activeTab: Int = 0, // 0 = 全部, 1 = 分组1(龙头), 2 = 分组2(宏观), 3 = 收藏夹, 4 = 市场脉络
    val group1Name: String = "龙头",
    val group1Keywords: String = "英伟达,苹果,特斯拉,微软,茅台,宁德时代,比亚迪",
    val group2Name: String = "宏观",
    val group2Keywords: String = "美联储,降息,CPI,非农,央行,关税,LPR,美债",
    // 多信源开关
    val srcJin10: Boolean = true,
    val srcWallstreetCn: Boolean = true,
    val srcCls: Boolean = true,
    val srcBloomberg: Boolean = true,
    val srcWsj: Boolean = true,
    val srcFt: Boolean = false,
    val srcFed: Boolean = true,
    val srcEcb: Boolean = false,
    val srcHkma: Boolean = false,
    val customRssUrl: String = "",
    val customRssName: String = "自定义RSS",
    // 推送与盘前简报
    val pushEnabled: Boolean = true,
    val pushImportantOnly: Boolean = true,
    val wakeScreenOnAlert: Boolean = false,
    val preMarketBriefEnabled: Boolean = true,
    val weekendThrottleEnabled: Boolean = true,
    val pollIntervalSeconds: Int = 30,
    val includeKeywords: String = "美联储,降息,CPI,非农,关税,英伟达,突发,重磅",
    val excludeKeywords: String = "金十VIP,广告,直播间",
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 7,
    val themeMode: Int = 0,
    val fontSizeLevel: Int = 1,
    val apiUrl: String = DEFAULT_API_URL,
    val appIdHeader: String = DEFAULT_APP_ID,
    val aiBaseUrl: String = DEFAULT_AI_URL,
    val aiModel: String = DEFAULT_AI_MODEL,
    val aiApiKey: String = ""
) {
    val includeKeywordList: List<String> get() = splitWords(includeKeywords)
    val excludeKeywordList: List<String> get() = splitWords(excludeKeywords)
    val group1KeywordList: List<String> get() = splitWords(group1Keywords)
    val group2KeywordList: List<String> get() = splitWords(group2Keywords)

    val allHighlightKeywords: List<String>
        get() = (includeKeywordList + group1KeywordList).distinct().filter { it.length >= 2 }

    private fun splitWords(raw: String): List<String> =
        raw.split(",", "，", "\n").map { it.trim() }.filter { it.isNotEmpty() }

    companion object {
        const val DEFAULT_API_URL = "https://flash-api.jin10.com/get_flash_list"
        const val DEFAULT_APP_ID = "bVBF4FyRTn5NJF5n"
        const val DEFAULT_AI_URL = "https://api.deepseek.com/chat/completions"
        const val DEFAULT_AI_MODEL = "deepseek-chat"
    }
}

class SettingsStore(private val context: Context) {
    private object Keys {
        val ONLY_IMPORTANT_UI = booleanPreferencesKey("only_important_ui")
        val ACTIVE_TAB = intPreferencesKey("active_tab")
        val GROUP1_NAME = stringPreferencesKey("group1_name")
        val GROUP1_KEYWORDS = stringPreferencesKey("group1_keywords")
        val GROUP2_NAME = stringPreferencesKey("group2_name")
        val GROUP2_KEYWORDS = stringPreferencesKey("group2_keywords")
        val SRC_JIN10 = booleanPreferencesKey("src_jin10")
        val SRC_WSCN = booleanPreferencesKey("src_wscn")
        val SRC_CLS = booleanPreferencesKey("src_cls")
        val SRC_BLOOMBERG = booleanPreferencesKey("src_bloomberg")
        val SRC_WSJ = booleanPreferencesKey("src_wsj")
        val SRC_FT = booleanPreferencesKey("src_ft")
        val SRC_FED = booleanPreferencesKey("src_fed")
        val SRC_ECB = booleanPreferencesKey("src_ecb")
        val SRC_HKMA = booleanPreferencesKey("src_hkma")
        val CUSTOM_RSS_URL = stringPreferencesKey("custom_rss_url")
        val CUSTOM_RSS_NAME = stringPreferencesKey("custom_rss_name")
        val PUSH_ENABLED = booleanPreferencesKey("push_enabled")
        val PUSH_IMPORTANT_ONLY = booleanPreferencesKey("push_important_only")
        val WAKE_SCREEN_ON_ALERT = booleanPreferencesKey("wake_screen_on_alert")
        val PREMARKET_BRIEF = booleanPreferencesKey("premarket_brief")
        val WEEKEND_THROTTLE = booleanPreferencesKey("weekend_throttle")
        val POLL_INTERVAL = intPreferencesKey("poll_interval_seconds")
        val INCLUDE_KEYWORDS = stringPreferencesKey("include_keywords")
        val EXCLUDE_KEYWORDS = stringPreferencesKey("exclude_keywords")
        val QUIET_ENABLED = booleanPreferencesKey("quiet_hours_enabled")
        val QUIET_START = intPreferencesKey("quiet_start_hour")
        val QUIET_END = intPreferencesKey("quiet_end_hour")
        val THEME_MODE = intPreferencesKey("theme_mode")
        val FONT_SIZE_LEVEL = intPreferencesKey("font_size_level")
        val API_URL = stringPreferencesKey("api_url")
        val APP_ID = stringPreferencesKey("app_id_header")
        val AI_BASE_URL = stringPreferencesKey("ai_base_url")
        val AI_MODEL = stringPreferencesKey("ai_model")
        val AI_API_KEY = stringPreferencesKey("ai_api_key")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { p -> readFromPrefs(p) }

    private fun readFromPrefs(p: androidx.datastore.preferences.core.Preferences): AppSettings =
        AppSettings(
            onlyImportantUi = p[Keys.ONLY_IMPORTANT_UI] ?: false,
            activeTab = p[Keys.ACTIVE_TAB] ?: 0,
            group1Name = (p[Keys.GROUP1_NAME] ?: "龙头").let { if (it == "持仓") "龙头" else it },
            group1Keywords = p[Keys.GROUP1_KEYWORDS] ?: "英伟达,苹果,特斯拉,微软,茅台,宁德时代,比亚迪",
            group2Name = p[Keys.GROUP2_NAME] ?: "宏观",
            group2Keywords = p[Keys.GROUP2_KEYWORDS] ?: "美联储,降息,CPI,非农,央行,关税,LPR,美债",
            srcJin10 = p[Keys.SRC_JIN10] ?: true,
            srcWallstreetCn = p[Keys.SRC_WSCN] ?: true,
            srcCls = p[Keys.SRC_CLS] ?: true,
            srcBloomberg = p[Keys.SRC_BLOOMBERG] ?: true,
            srcWsj = p[Keys.SRC_WSJ] ?: true,
            srcFt = p[Keys.SRC_FT] ?: false,
            srcFed = p[Keys.SRC_FED] ?: true,
            srcEcb = p[Keys.SRC_ECB] ?: false,
            srcHkma = p[Keys.SRC_HKMA] ?: false,
            customRssUrl = p[Keys.CUSTOM_RSS_URL] ?: "",
            customRssName = p[Keys.CUSTOM_RSS_NAME] ?: "自定义RSS",
            pushEnabled = p[Keys.PUSH_ENABLED] ?: true,
            pushImportantOnly = p[Keys.PUSH_IMPORTANT_ONLY] ?: true,
            wakeScreenOnAlert = p[Keys.WAKE_SCREEN_ON_ALERT] ?: false,
            preMarketBriefEnabled = p[Keys.PREMARKET_BRIEF] ?: true,
            weekendThrottleEnabled = p[Keys.WEEKEND_THROTTLE] ?: true,
            pollIntervalSeconds = p[Keys.POLL_INTERVAL] ?: 30,
            includeKeywords = p[Keys.INCLUDE_KEYWORDS] ?: "美联储,降息,CPI,非农,关税,英伟达,突发,重磅",
            excludeKeywords = p[Keys.EXCLUDE_KEYWORDS] ?: "金十VIP,广告,直播间",
            quietHoursEnabled = p[Keys.QUIET_ENABLED] ?: false,
            quietStartHour = p[Keys.QUIET_START] ?: 23,
            quietEndHour = p[Keys.QUIET_END] ?: 7,
            themeMode = p[Keys.THEME_MODE] ?: 0,
            fontSizeLevel = p[Keys.FONT_SIZE_LEVEL] ?: 1,
            apiUrl = p[Keys.API_URL] ?: AppSettings.DEFAULT_API_URL,
            appIdHeader = p[Keys.APP_ID] ?: AppSettings.DEFAULT_APP_ID,
            aiBaseUrl = p[Keys.AI_BASE_URL] ?: AppSettings.DEFAULT_AI_URL,
            aiModel = p[Keys.AI_MODEL] ?: AppSettings.DEFAULT_AI_MODEL,
            aiApiKey = p[Keys.AI_API_KEY] ?: ""
        )

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val next = transform(readFromPrefs(p))
            p[Keys.ONLY_IMPORTANT_UI] = next.onlyImportantUi
            p[Keys.ACTIVE_TAB] = next.activeTab
            p[Keys.GROUP1_NAME] = next.group1Name.ifBlank { "龙头" }
            p[Keys.GROUP1_KEYWORDS] = next.group1Keywords
            p[Keys.GROUP2_NAME] = next.group2Name.ifBlank { "宏观" }
            p[Keys.GROUP2_KEYWORDS] = next.group2Keywords
            p[Keys.SRC_JIN10] = next.srcJin10
            p[Keys.SRC_WSCN] = next.srcWallstreetCn
            p[Keys.SRC_CLS] = next.srcCls
            p[Keys.SRC_BLOOMBERG] = next.srcBloomberg
            p[Keys.SRC_WSJ] = next.srcWsj
            p[Keys.SRC_FT] = next.srcFt
            p[Keys.SRC_FED] = next.srcFed
            p[Keys.SRC_ECB] = next.srcEcb
            p[Keys.SRC_HKMA] = next.srcHkma
            p[Keys.CUSTOM_RSS_URL] = next.customRssUrl.trim()
            p[Keys.CUSTOM_RSS_NAME] = next.customRssName.ifBlank { "自定义RSS" }
            p[Keys.PUSH_ENABLED] = next.pushEnabled
            p[Keys.PUSH_IMPORTANT_ONLY] = next.pushImportantOnly
            p[Keys.WAKE_SCREEN_ON_ALERT] = next.wakeScreenOnAlert
            p[Keys.PREMARKET_BRIEF] = next.preMarketBriefEnabled
            p[Keys.WEEKEND_THROTTLE] = next.weekendThrottleEnabled
            p[Keys.POLL_INTERVAL] = next.pollIntervalSeconds
            p[Keys.INCLUDE_KEYWORDS] = next.includeKeywords
            p[Keys.EXCLUDE_KEYWORDS] = next.excludeKeywords
            p[Keys.QUIET_ENABLED] = next.quietHoursEnabled
            p[Keys.QUIET_START] = next.quietStartHour
            p[Keys.QUIET_END] = next.quietEndHour
            p[Keys.THEME_MODE] = next.themeMode
            p[Keys.FONT_SIZE_LEVEL] = next.fontSizeLevel
            p[Keys.API_URL] = next.apiUrl.ifBlank { AppSettings.DEFAULT_API_URL }
            p[Keys.APP_ID] = next.appIdHeader.ifBlank { AppSettings.DEFAULT_APP_ID }
            p[Keys.AI_BASE_URL] = next.aiBaseUrl.ifBlank { AppSettings.DEFAULT_AI_URL }
            p[Keys.AI_MODEL] = next.aiModel.ifBlank { AppSettings.DEFAULT_AI_MODEL }
            p[Keys.AI_API_KEY] = next.aiApiKey.trim()
        }
    }
}
