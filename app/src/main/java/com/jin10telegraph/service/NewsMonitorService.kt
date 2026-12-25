package com.jin10telegraph.service

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.jin10telegraph.data.AiBriefService
import com.jin10telegraph.data.AppSettings
import com.jin10telegraph.data.FlashItem
import com.jin10telegraph.data.LocalCacheStore
import com.jin10telegraph.data.MultiSourceAggregator
import com.jin10telegraph.data.NewsBus
import com.jin10telegraph.data.SettingsStore
import com.jin10telegraph.notify.NotificationHelper
import com.jin10telegraph.widget.TickWireWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class NewsMonitorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null
    private val seenIds = LinkedHashSet<String>()
    private var initialized = false

    private val isNetworkAvailable = AtomicBoolean(true)
    private val wakeSignal = Channel<WakeReason>(Channel.CONFLATED)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private enum class WakeReason { POLL_NOW, RESET_TIMER }

    override fun onCreate() {
        super.onCreate()
        NewsBus.hydrateFromDisk(applicationContext)

        val persistedSeen = LocalCacheStore.loadSeenIds(applicationContext)
        if (persistedSeen.isNotEmpty()) {
            seenIds.addAll(persistedSeen)
            initialized = true
        } else if (NewsBus.items.value.isNotEmpty()) {
            NewsBus.items.value.forEach { seenIds.add(it.id) }
            LocalCacheStore.saveSeenIds(applicationContext, seenIds)
            initialized = true
        }

        NotificationHelper.ensureChannels(this)
        val notification = NotificationHelper.buildMonitorNotification(this, "正在连接多信源快讯…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NotificationHelper.MONITOR_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NotificationHelper.MONITOR_NOTIFICATION_ID, notification)
        }
        NewsBus.setServiceRunning(true)
        registerNetworkMonitor()
        startPolling()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                cancelWakeAlarm()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TEST_BRIEF -> {
                serviceScope.launch {
                    val settings = SettingsStore(applicationContext).settingsFlow.first()
                    sendPreMarketBrief(settings, "盘前要闻简报（测试）")
                }
            }
            ACTION_POLL_TICK, ACTION_SYNC_NOW -> {
                wakeSignal.trySend(WakeReason.POLL_NOW)
            }
            ACTION_RESET_TIMER -> {
                wakeSignal.trySend(WakeReason.RESET_TIMER)
            }
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        NewsBus.addPushLog("⚠️ 系统前台时长触发轮换，已安排自动恢复")
        scheduleWakeAlarm(30_000L)
        stopSelf(startId)
    }

    private fun registerNetworkMonitor() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = cm.activeNetwork
            val caps = if (active != null) cm.getNetworkCapabilities(active) else null
            isNetworkAvailable.set(caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)

            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val wasOffline = !isNetworkAvailable.getAndSet(true)
                    if (wasOffline) {
                        wakeSignal.trySend(WakeReason.POLL_NOW)
                    }
                }

                override fun onLost(network: Network) {
                    isNetworkAvailable.set(false)
                    NewsBus.setLastSyncText("无网络，等待恢复")
                }
            }
            cm.registerDefaultNetworkCallback(cb)
            networkCallback = cb
        } catch (_: Exception) {
            isNetworkAvailable.set(true)
        }
    }

    private fun startPolling() {
        val store = SettingsStore(applicationContext)
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        pollJob?.cancel()
        pollJob = serviceScope.launch {
            while (isActive) {
                val settings = store.settingsFlow.first()
                if (!settings.pushEnabled) {
                    cancelWakeAlarm()
                    stopSelf()
                    break
                }

                if (!isNetworkAvailable.get()) {
                    updateMonitorBar("无网络 · 等待恢复后自动补拉")
                    scheduleWakeAlarm(30_000L)
                    withTimeoutOrNull(30_000L) { wakeSignal.receive() }
                    continue
                }

                val isWeekendOff = settings.weekendThrottleEnabled && isWeekendClosed()
                val effectiveIntervalSec = if (isWeekendOff) 300 else settings.pollIntervalSeconds.coerceAtLeast(5)

                val wakeLock = acquireBriefWakeLock()
                try {
                    val result = MultiSourceAggregator.fetchAllEnabled(
                        settings = settings,
                        onBatchReady = { partial ->
                            NewsBus.mergeNewItems(applicationContext, partial)
                        }
                    )

                    result.onSuccess { items ->
                        val syncTime = timeFmt.format(Date())
                        NewsBus.setLastSyncText(syncTime)
                        NewsBus.mergeNewItems(applicationContext, items)
                        TickWireWidgetProvider.updateAllWidgets(applicationContext)

                        val modeTag = if (isWeekendOff) "休市省电(5分)" else "${effectiveIntervalSec}s"
                        updateMonitorBar("最近同步 $syncTime · $modeTag")

                        if (!initialized) {
                            items.forEach { seenIds.add(it.id) }
                            LocalCacheStore.saveSeenIds(applicationContext, seenIds)
                            initialized = true
                            NewsBus.addPushLog("ℹ️ 首次初始化完成，已记录 ${seenIds.size} 条基准快讯")
                        } else {
                            val fresh = items.filter { !seenIds.contains(it.id) }.reversed()
                            if (fresh.isNotEmpty()) {
                                fresh.forEach { item ->
                                    seenIds.add(item.id)
                                    if (seenIds.size > 1500) {
                                        val firstKey = seenIds.firstOrNull()
                                        if (firstKey != null) seenIds.remove(firstKey)
                                    }
                                }
                                LocalCacheStore.saveSeenIds(applicationContext, seenIds)

                                // 若用户正在 App 前台浏览，直接静默更新列表，避免刚打开软件就弹出一大堆通知
                                if (NewsBus.isAppInForeground.value) {
                                    NewsBus.addPushLog("👁️ 前台阅读中，已静默同步 ${fresh.size} 条新快讯")
                                } else {
                                    dispatchBackgroundBatch(fresh, settings)
                                }
                            }
                        }

                        if (settings.preMarketBriefEnabled) {
                            checkAndSendScheduledBrief(settings)
                        }
                    }.onFailure { err ->
                        NewsBus.setLastSyncText("同步失败: ${err.message ?: "网络异常"}")
                    }
                } finally {
                    releaseWakeLock(wakeLock)
                }

                var waitMs = effectiveIntervalSec * 1000L
                while (isActive) {
                    scheduleWakeAlarm(waitMs)
                    val reason = withTimeoutOrNull(waitMs) { wakeSignal.receive() }
                    if (reason == WakeReason.RESET_TIMER) {
                        val latest = store.settingsFlow.first()
                        val latestWeekendOff = latest.weekendThrottleEnabled && isWeekendClosed()
                        val latestSec = if (latestWeekendOff) 300 else latest.pollIntervalSeconds.coerceAtLeast(5)
                        waitMs = latestSec * 1000L
                        updateMonitorBar("轮询周期 ${latestSec}s · 运行中")
                        continue
                    }
                    break
                }
            }
        }
    }

    /**
     * 后台/息屏批量推送：
     * 1. 先按屏蔽词、关键词白名单、静默时段、仅标红规则过滤出待推送队列；
     * 2. 若断网/休眠恢复后积压超过 5 条，仅推送最新 5 条叠放展示，彻底杜绝弹窗轰炸；
     * 3. 同一批次内仅最新 1 条发声/震动，其余静默入栈叠放。
     */
    private fun dispatchBackgroundBatch(fresh: List<FlashItem>, settings: AppSettings) {
        val qualifying = mutableListOf<Pair<FlashItem, String?>>()

        for (item in fresh) {
            val text = item.fullText
            val preview = "[${item.source}] ${text.take(26)}"

            if (settings.excludeKeywordList.any { kw -> text.contains(kw, ignoreCase = true) }) {
                NewsBus.addPushLog("⛔ 屏蔽词拦截: $preview")
                continue
            }

            val matchedKeyword = settings.includeKeywordList.firstOrNull { kw ->
                text.contains(kw, ignoreCase = true)
            }
            if (matchedKeyword != null) {
                qualifying.add(item to matchedKeyword)
                continue
            }

            if (settings.quietHoursEnabled && isInQuietHours(settings.quietStartHour, settings.quietEndHour)) {
                NewsBus.addPushLog("🌙 静默时段拦截: $preview")
                continue
            }

            val isCorroborated = item.corroboratedSources.isNotEmpty()
            if (settings.pushImportantOnly && !item.isImportant && !isCorroborated) {
                NewsBus.addPushLog("⛔ 非标红已过滤: $preview")
                continue
            }

            qualifying.add(item to null)
        }

        if (qualifying.isEmpty()) return

        val toPost = if (qualifying.size > MAX_BURST_NOTIFICATIONS) {
            NewsBus.addPushLog("📦 积压 ${qualifying.size} 条，已折叠保留最新 $MAX_BURST_NOTIFICATIONS 条叠放")
            qualifying.takeLast(MAX_BURST_NOTIFICATIONS)
        } else {
            qualifying
        }

        toPost.forEachIndexed { idx, (item, matchedKw) ->
            val isNewest = idx == toPost.lastIndex
            val status = NotificationHelper.notifyFlash(
                context = applicationContext,
                item = item,
                matchedKeyword = matchedKw,
                silent = !isNewest
            )
            val preview = "[${item.source}] ${item.fullText.take(26)}"
            val corTag = if (item.corroboratedSources.isNotEmpty()) "(+${item.corroboratedCount}源印证)" else ""
            val label = when {
                status == "merged" -> "🔄 合并推送$corTag"
                matchedKw != null -> "✅ 关键词推送[$matchedKw]$corTag"
                else -> "✅ 已推送$corTag"
            }
            NewsBus.addPushLog("$label: $preview")
        }

        if (settings.wakeScreenOnAlert) {
            NotificationHelper.wakeScreenBriefly(applicationContext)
        }
    }

    private fun acquireBriefWakeLock(): PowerManager.WakeLock? {
        return try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TickWire:PollWakeLock").apply {
                setReferenceCounted(false)
                acquire(12_000L)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun releaseWakeLock(wl: PowerManager.WakeLock?) {
        try {
            if (wl?.isHeld == true) wl.release()
        } catch (_: Exception) {
        }
    }

    private fun wakeAlarmIntent(): PendingIntent {
        val intent = Intent(applicationContext, PollWakeReceiver::class.java)
        return PendingIntent.getBroadcast(
            applicationContext,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun scheduleWakeAlarm(delayMs: Long) {
        try {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val triggerAt = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(5_000L)
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, wakeAlarmIntent())
        } catch (_: Exception) {
        }
    }

    private fun cancelWakeAlarm() {
        try {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.cancel(wakeAlarmIntent())
        } catch (_: Exception) {
        }
    }

    private suspend fun checkAndSendScheduledBrief(settings: AppSettings) {
        val cal = Calendar.getInstance()
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) return

        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)

        if (hour == 9 && minute in 0..15) {
            val last = LocalCacheStore.loadMeta(applicationContext, "lastAShareBriefDate")
            if (last != todayStr) {
                LocalCacheStore.saveMeta(applicationContext, "lastAShareBriefDate", todayStr)
                sendPreMarketBrief(settings, "A股盘前核心主线简报 ($todayStr)")
            }
        }

        if (hour == 21 && minute in 0..15) {
            val last = LocalCacheStore.loadMeta(applicationContext, "lastUsBriefDate")
            if (last != todayStr) {
                LocalCacheStore.saveMeta(applicationContext, "lastUsBriefDate", todayStr)
                sendPreMarketBrief(settings, "美股盘前核心主线简报 ($todayStr)")
            }
        }
    }

    private suspend fun sendPreMarketBrief(settings: AppSettings, sessionTitle: String) {
        val items = NewsBus.items.value
        val now = Date()
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
        val timeStr = SimpleDateFormat("HH:mm", Locale.US).format(now)

        val summaryBody = if (settings.aiApiKey.isNotBlank()) {
            AiBriefService.summarizeMarket(items, settings).getOrElse {
                buildLocalDigest(items)
            }
        } else {
            buildLocalDigest(items)
        }

        NotificationHelper.notifyPreMarketBrief(
            context = applicationContext,
            sessionTitle = sessionTitle,
            summaryBody = summaryBody,
            dateStr = dateStr,
            timeStr = timeStr
        )
    }

    private fun buildLocalDigest(items: List<FlashItem>): String {
        val top = items.filter { it.isImportant }.take(6).ifEmpty { items.take(6) }
        if (top.isEmpty()) return "暂无最新要闻，请打开 App 刷新查看。"
        return top.mapIndexed { idx, item ->
            "${idx + 1}. [${item.displayTime.take(5)} · ${item.source}] ${item.fullText.take(90)}"
        }.joinToString("\n\n")
    }

    private fun updateMonitorBar(text: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(
            NotificationHelper.MONITOR_NOTIFICATION_ID,
            NotificationHelper.buildMonitorNotification(applicationContext, text)
        )
    }

    private fun isWeekendClosed(): Boolean {
        val cal = Calendar.getInstance()
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val min = cal.get(Calendar.MINUTE)
        return when (dow) {
            Calendar.SATURDAY -> hour >= 6
            Calendar.SUNDAY -> true
            Calendar.MONDAY -> hour < 8 || (hour == 8 && min < 30)
            else -> false
        }
    }

    private fun isInQuietHours(startHour: Int, endHour: Int): Boolean {
        val nowHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (startHour <= endHour) {
            nowHour in startHour until endHour
        } else {
            nowHour >= startHour || nowHour < endHour
        }
    }

    override fun onDestroy() {
        cancelWakeAlarm()
        try {
            val cb = networkCallback
            if (cb != null) {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                cm.unregisterNetworkCallback(cb)
            }
        } catch (_: Exception) {
        }
        NewsBus.setServiceRunning(false)
        pollJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.jin10telegraph.ACTION_STOP"
        const val ACTION_TEST_BRIEF = "com.jin10telegraph.ACTION_TEST_BRIEF"
        const val ACTION_POLL_TICK = "com.jin10telegraph.ACTION_POLL_TICK"
        const val ACTION_SYNC_NOW = "com.jin10telegraph.ACTION_SYNC_NOW"
        const val ACTION_RESET_TIMER = "com.jin10telegraph.ACTION_RESET_TIMER"
        private const val ALARM_REQUEST_CODE = 3001
        private const val MAX_BURST_NOTIFICATIONS = 5

        fun start(context: Context) {
            try {
                val intent = Intent(context, NewsMonitorService::class.java)
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, NewsMonitorService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun triggerTestBrief(context: Context) {
            val intent = Intent(context, NewsMonitorService::class.java).apply {
                action = ACTION_TEST_BRIEF
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun triggerPollTick(context: Context) {
            try {
                val intent = Intent(context, NewsMonitorService::class.java).apply {
                    action = ACTION_POLL_TICK
                }
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
            }
        }

        fun resetPollTimer(context: Context) {
            try {
                val intent = Intent(context, NewsMonitorService::class.java).apply {
                    action = ACTION_RESET_TIMER
                }
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }
}
