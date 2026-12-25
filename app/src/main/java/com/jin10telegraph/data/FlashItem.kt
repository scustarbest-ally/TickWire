package com.jin10telegraph.data

data class FlashItem(
    val id: String,
    val rawTime: String,      // "2026-12-15 22:15:30" (local time)
    val dateHeader: String,   // "2026-12-15"
    val displayTime: String,  // "22:15:30"
    val title: String,        // Optional 【标题】 or RSS headline
    val content: String,      // Cleaned body text
    val isImportant: Boolean,
    val source: String = "金十",
    val sourceUrl: String = "",
    val corroboratedSources: List<String> = emptyList(),
    val timestampMs: Long = 0L
) {
    val fullText: String
        get() = if (title.isNotBlank()) "【$title】$content" else content

    val corroboratedCount: Int
        get() = corroboratedSources.size

    val allSourcesLabel: String
        get() = if (corroboratedSources.isEmpty()) source
        else (listOf(source) + corroboratedSources).distinct().joinToString(" + ")

    val effectiveTimestampMs: Long
        get() = if (timestampMs > 0L) timestampMs else MarketSessionHelper.parseLocalTimeMs(rawTime)
}
