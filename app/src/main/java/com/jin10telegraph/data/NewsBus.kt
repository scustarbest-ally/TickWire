package com.jin10telegraph.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
object NewsBus {
    private val mergeDispatcher = Dispatchers.Default.limitedParallelism(1)
    private val busScope = CoroutineScope(SupervisorJob() + mergeDispatcher)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pendingSaveJob: Job? = null

    private val _items = MutableStateFlow<List<FlashItem>>(emptyList())
    val items: StateFlow<List<FlashItem>> = _items.asStateFlow()

    private val _bookmarks = MutableStateFlow<List<FlashItem>>(emptyList())
    val bookmarks: StateFlow<List<FlashItem>> = _bookmarks.asStateFlow()

    private val _lastReadId = MutableStateFlow<String?>(null)
    val lastReadId: StateFlow<String?> = _lastReadId.asStateFlow()

    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

    private val _isAppInForeground = MutableStateFlow(false)
    val isAppInForeground: StateFlow<Boolean> = _isAppInForeground.asStateFlow()

    private val _lastSyncText = MutableStateFlow("未同步")
    val lastSyncText: StateFlow<String> = _lastSyncText.asStateFlow()

    private val _selectedFlash = MutableStateFlow<FlashItem?>(null)
    val selectedFlash: StateFlow<FlashItem?> = _selectedFlash.asStateFlow()

    private val _pushLogs = MutableStateFlow<List<String>>(emptyList())
    val pushLogs: StateFlow<List<String>> = _pushLogs.asStateFlow()

    private var hydrated = false

    @Synchronized
    fun hydrateFromDisk(context: Context) {
        if (hydrated) return
        hydrated = true
        val cached = LocalCacheStore.loadCache(context)
        if (cached.isNotEmpty() && _items.value.isEmpty()) {
            _items.value = cached
        }
        _bookmarks.value = LocalCacheStore.loadBookmarks(context)
        _lastReadId.value = LocalCacheStore.loadLastReadId(context)
    }

    /**
     * 彻底脱离 UI 主线程执行去重合并 + 48 小时/200 条上限裁剪 + 400ms 防抖异步写盘，
     * 避免多源并发回传时造成主线程掉帧卡顿。
     */
    fun mergeNewItems(context: Context, incoming: List<FlashItem>, appendOlder: Boolean = false) {
        if (incoming.isEmpty()) return
        val appCtx = context.applicationContext
        busScope.launch {
            val current = _items.value
            val combined = if (appendOlder) current + incoming else incoming + current
            val deduped = MultiSourceAggregator.deduplicateAcrossSources(combined)
            val pruned = if (appendOlder) {
                deduped.take(LocalCacheStore.MAX_CACHED_ITEMS + 60)
            } else {
                LocalCacheStore.pruneToRecentTwoDays(deduped)
            }
            _items.value = pruned
            scheduleDebouncedSave(appCtx, pruned)
        }
    }

    private fun scheduleDebouncedSave(context: Context, snapshot: List<FlashItem>) {
        pendingSaveJob?.cancel()
        pendingSaveJob = ioScope.launch {
            delay(400L)
            LocalCacheStore.saveCache(context, snapshot)
        }
    }

    @Synchronized
    fun addPushLog(message: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val updated = listOf("[$ts] $message") + _pushLogs.value
        _pushLogs.value = updated.take(30)
    }

    fun clearPushLogs() {
        _pushLogs.value = emptyList()
    }

    fun toggleBookmark(context: Context, item: FlashItem) {
        val appCtx = context.applicationContext
        val current = _bookmarks.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.id == item.id }
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
        } else {
            current.add(0, item)
        }
        _bookmarks.value = current
        ioScope.launch { LocalCacheStore.saveBookmarks(appCtx, current) }
    }

    fun clearBookmarks(context: Context) {
        val appCtx = context.applicationContext
        _bookmarks.value = emptyList()
        ioScope.launch { LocalCacheStore.saveBookmarks(appCtx, emptyList()) }
    }

    fun markTopAsRead(context: Context) {
        val appCtx = context.applicationContext
        val topId = _items.value.firstOrNull()?.id ?: return
        if (_lastReadId.value != topId) {
            _lastReadId.value = topId
            ioScope.launch { LocalCacheStore.saveLastReadId(appCtx, topId) }
        }
    }

    fun findById(id: String): FlashItem? =
        _items.value.firstOrNull { it.id == id } ?: _bookmarks.value.firstOrNull { it.id == id }

    fun openFlashDetail(item: FlashItem?) {
        _selectedFlash.value = item
    }

    fun setServiceRunning(running: Boolean) {
        _serviceRunning.value = running
    }

    fun setAppInForeground(inForeground: Boolean) {
        _isAppInForeground.value = inForeground
    }

    fun setLastSyncText(text: String) {
        _lastSyncText.value = text
    }
}
