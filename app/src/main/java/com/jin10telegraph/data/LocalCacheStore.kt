package com.jin10telegraph.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object LocalCacheStore {
    private const val CACHE_FILE = "flash_cache_v4.json"
    private const val BOOKMARK_FILE = "flash_bookmarks_v4.json"
    private const val META_FILE = "flash_meta_v4.json"
    private const val SEEN_IDS_FILE = "seen_ids_v6.json"

    // 本地仅保留最近 48 小时且最多 200 条快讯（收藏夹独立永久保留）
    const val RETENTION_MS = 48L * 60L * 60L * 1000L
    const val MAX_CACHED_ITEMS = 200

    fun pruneToRecentTwoDays(items: List<FlashItem>, nowMs: Long = System.currentTimeMillis()): List<FlashItem> {
        val cutoff = nowMs - RETENTION_MS
        return items
            .filter { item ->
                val ts = item.effectiveTimestampMs
                ts == 0L || ts >= cutoff
            }
            .take(MAX_CACHED_ITEMS)
    }

    @Synchronized
    fun saveCache(context: Context, items: List<FlashItem>) {
        try {
            val pruned = pruneToRecentTwoDays(items)
            val arr = JSONArray()
            pruned.forEach { arr.put(it.toJson()) }
            File(context.filesDir, CACHE_FILE).writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun loadCache(context: Context): List<FlashItem> {
        val raw = readList(File(context.filesDir, CACHE_FILE))
        return pruneToRecentTwoDays(raw)
    }

    @Synchronized
    fun saveSeenIds(context: Context, ids: Collection<String>) {
        try {
            val arr = JSONArray()
            val tail = if (ids.size > 600) ids.drop(ids.size - 600) else ids
            tail.forEach { arr.put(it) }
            File(context.filesDir, SEEN_IDS_FILE).writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun loadSeenIds(context: Context): LinkedHashSet<String> {
        val out = LinkedHashSet<String>()
        try {
            val f = File(context.filesDir, SEEN_IDS_FILE)
            if (!f.exists()) return out
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            for (i in 0 until arr.length()) {
                val id = arr.optString(i, "")
                if (id.isNotBlank()) out.add(id)
            }
        } catch (_: Exception) {
        }
        return out
    }

    @Synchronized
    fun saveBookmarks(context: Context, items: List<FlashItem>) {
        try {
            val arr = JSONArray()
            items.forEach { arr.put(it.toJson()) }
            File(context.filesDir, BOOKMARK_FILE).writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun loadBookmarks(context: Context): List<FlashItem> =
        readList(File(context.filesDir, BOOKMARK_FILE))

    @Synchronized
    fun saveMeta(context: Context, key: String, value: String) {
        try {
            val f = File(context.filesDir, META_FILE)
            val obj = if (f.exists()) JSONObject(f.readText(Charsets.UTF_8)) else JSONObject()
            obj.put(key, value)
            f.writeText(obj.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun loadMeta(context: Context, key: String): String? {
        return try {
            val f = File(context.filesDir, META_FILE)
            if (!f.exists()) return null
            JSONObject(f.readText(Charsets.UTF_8)).optString(key, "").ifBlank { null }
        } catch (_: Exception) {
            null
        }
    }

    fun saveLastReadId(context: Context, id: String) = saveMeta(context, "lastReadId", id)
    fun loadLastReadId(context: Context): String? = loadMeta(context, "lastReadId")

    private fun readList(file: File): List<FlashItem> {
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val out = ArrayList<FlashItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val corArr = obj.optJSONArray("corroboratedSources")
                val corList = mutableListOf<String>()
                if (corArr != null) {
                    for (j in 0 until corArr.length()) {
                        val s = corArr.optString(j, "")
                        if (s.isNotBlank()) corList.add(s)
                    }
                }
                val rawTime = obj.optString("rawTime")
                val storedTs = obj.optLong("timestampMs", 0L)
                val ts = if (storedTs > 0L) storedTs else MarketSessionHelper.parseLocalTimeMs(rawTime)
                out.add(
                    FlashItem(
                        id = obj.optString("id"),
                        rawTime = rawTime,
                        dateHeader = obj.optString("dateHeader"),
                        displayTime = obj.optString("displayTime"),
                        title = obj.optString("title"),
                        content = obj.optString("content"),
                        isImportant = obj.optBoolean("isImportant", false),
                        source = obj.optString("source", "金十"),
                        sourceUrl = obj.optString("sourceUrl", ""),
                        corroboratedSources = corList,
                        timestampMs = ts
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun FlashItem.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("rawTime", rawTime)
        put("dateHeader", dateHeader)
        put("displayTime", displayTime)
        put("title", title)
        put("content", content)
        put("isImportant", isImportant)
        put("source", source)
        put("sourceUrl", sourceUrl)
        put("timestampMs", effectiveTimestampMs)
        if (corroboratedSources.isNotEmpty()) {
            val arr = JSONArray()
            corroboratedSources.forEach { arr.put(it) }
            put("corroboratedSources", arr)
        }
    }
}
