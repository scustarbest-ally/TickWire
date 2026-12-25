package com.jin10telegraph.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.jin10telegraph.MainActivity
import com.jin10telegraph.R
import com.jin10telegraph.data.FlashItem

object NotificationHelper {
    const val CHANNEL_MONITOR = "channel_monitor_service"
    const val CHANNEL_IMPORTANT = "channel_important_flash_v2"
    const val CHANNEL_KEYWORD = "channel_keyword_alert_v2"
    const val CHANNEL_BRIEF = "channel_premarket_brief_v2"

    const val MONITOR_NOTIFICATION_ID = 1001
    const val SUMMARY_NOTIFICATION_ID = 2001
    const val BRIEF_NOTIFICATION_ID = 2099
    const val GROUP_KEY_FLASH = "com.jin10telegraph.GROUP_FLASH"

    const val EXTRA_FLASH_ID = "extra_flash_id"
    const val EXTRA_FLASH_TITLE = "extra_flash_title"
    const val EXTRA_FLASH_CONTENT = "extra_flash_content"
    const val EXTRA_FLASH_TIME = "extra_flash_time"
    const val EXTRA_FLASH_DATE = "extra_flash_date"
    const val EXTRA_FLASH_IMPORTANT = "extra_flash_important"
    const val EXTRA_FLASH_SOURCE = "extra_flash_source"
    const val EXTRA_FLASH_URL = "extra_flash_url"

    private const val MERGE_WINDOW_MS = 30_000L

    private data class RecentAlert(
        val notificationId: Int,
        var lastUpdatedMs: Long,
        val groupKey: String,
        val sampleText: String,
        val lines: MutableList<String>
    )

    private val recentAlerts = ArrayDeque<RecentAlert>()
    private val stackedHistory = ArrayDeque<String>()

    fun areNotificationsEnabled(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    @Synchronized
    fun clearStackedHistory() {
        stackedHistory.clear()
        recentAlerts.clear()
    }

    @Suppress("DEPRECATION")
    fun wakeScreenBriefly(context: Context) {
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isInteractive) {
                val wl = pm.newWakeLock(
                    PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                    "TickWire:ScreenWake"
                )
                wl.setReferenceCounted(false)
                wl.acquire(3_000L)
            }
        } catch (_: Exception) {
        }
    }

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val monitorChannel = NotificationChannel(
            CHANNEL_MONITOR,
            "后台快讯监控（常驻）",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "保持 TickWire 后台轮询在线，静默不打扰"
            setShowBadge(false)
        }

        val importantChannel = NotificationChannel(
            CHANNEL_IMPORTANT,
            "市场快讯弹窗提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "权威信源重要快讯，支持横幅弹窗与锁屏显示"
            enableVibration(true)
            enableLights(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(defaultSound, audioAttrs)
        }

        val keywordChannel = NotificationChannel(
            CHANNEL_KEYWORD,
            "关键词强提醒（横幅）",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "命中关注关键词的快讯（支持横幅弹窗与穿透静默）"
            enableVibration(true)
            enableLights(true)
            vibrationPattern = longArrayOf(0, 220, 120, 220)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(defaultSound, audioAttrs)
        }

        val briefChannel = NotificationChannel(
            CHANNEL_BRIEF,
            "盘前定时简报",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "A 股盘前 09:00 与美股盘前 21:00 核心主线速览"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(defaultSound, audioAttrs)
        }

        manager.createNotificationChannel(monitorChannel)
        manager.createNotificationChannel(importantChannel)
        manager.createNotificationChannel(keywordChannel)
        manager.createNotificationChannel(briefChannel)
    }

    fun buildMonitorNotification(context: Context, statusText: String): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_telegraph)
            .setContentTitle("TickWire 多源实时监控中")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    fun buildFlashDetailIntent(context: Context, item: FlashItem, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_FLASH_ID, item.id)
            putExtra(EXTRA_FLASH_TITLE, item.title)
            putExtra(EXTRA_FLASH_CONTENT, item.content)
            putExtra(EXTRA_FLASH_TIME, item.displayTime)
            putExtra(EXTRA_FLASH_DATE, item.dateHeader)
            putExtra(EXTRA_FLASH_IMPORTANT, item.isImportant)
            putExtra(EXTRA_FLASH_SOURCE, item.source)
            putExtra(EXTRA_FLASH_URL, item.sourceUrl)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun notifyPreMarketBrief(context: Context, sessionTitle: String, summaryBody: String, dateStr: String, timeStr: String) {
        ensureChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val briefItem = FlashItem(
            id = "brief_${dateStr}_$timeStr",
            rawTime = "$dateStr $timeStr",
            dateHeader = dateStr,
            displayTime = timeStr,
            title = sessionTitle,
            content = summaryBody,
            isImportant = true,
            source = "盘前简报"
        )
        val pendingIntent = buildFlashDetailIntent(context, briefItem, BRIEF_NOTIFICATION_ID)
        val notif = NotificationCompat.Builder(context, CHANNEL_BRIEF)
            .setSmallIcon(R.drawable.ic_stat_telegraph)
            .setContentTitle("📋 $sessionTitle")
            .setContentText(summaryBody.lines().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(summaryBody))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        manager.notify(BRIEF_NOTIFICATION_ID, notif)
    }

    private fun countActiveChildren(manager: NotificationManager): Int {
        return try {
            manager.activeNotifications.count {
                it.id != MONITOR_NOTIFICATION_ID &&
                    it.id != SUMMARY_NOTIFICATION_ID &&
                    it.id != BRIEF_NOTIFICATION_ID &&
                    it.notification.group == GROUP_KEY_FLASH
            }
        } catch (_: Exception) {
            0
        }
    }

    @Synchronized
    fun notifyFlash(
        context: Context,
        item: FlashItem,
        matchedKeyword: String? = null,
        silent: Boolean = false
    ): String {
        ensureChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val now = System.currentTimeMillis()

        // 若用户已划掉之前的全部通知，自动清空旧叠放历史
        if (countActiveChildren(manager) == 0) {
            stackedHistory.clear()
        }

        while (recentAlerts.isNotEmpty() && now - recentAlerts.first().lastUpdatedMs > MERGE_WINDOW_MS) {
            recentAlerts.removeFirst()
        }

        val groupKey = matchedKeyword ?: item.title.take(8).ifBlank { item.content.take(8) }
        val existing = recentAlerts.lastOrNull { alert ->
            (groupKey.length >= 2 && alert.groupKey.equals(groupKey, ignoreCase = true)) ||
                bigramOverlap(alert.sampleText, item.fullText) >= 0.38
        }

        val channelId = if (matchedKeyword != null) CHANNEL_KEYWORD else CHANNEL_IMPORTANT
        val srcTag = "[${item.source}]"
        val shortTime = item.displayTime.take(5)
        val compactLine = "$shortTime $srcTag ${item.title.ifBlank { item.content }.take(46)}"

        if (existing != null) {
            existing.lastUpdatedMs = now
            existing.lines.add(0, "[${item.displayTime} $srcTag] ${item.fullText}")
            val mergedText = existing.lines.take(5).joinToString("\n\n")
            val mergedItem = item.copy(
                title = item.title.ifBlank { "同主题连续快讯 (${existing.lines.size}条)" },
                content = mergedText
            )
            val pendingIntent = buildFlashDetailIntent(context, mergedItem, existing.notificationId)

            val builder = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_stat_telegraph)
                .setContentTitle("⚡ 同主题更新 (${existing.lines.size}条) · $shortTime")
                .setContentText(item.fullText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(mergedText))
                .setGroup(GROUP_KEY_FLASH)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setWhen(now)
                .setShowWhen(true)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)

            if (silent) {
                builder.setSilent(true)
            } else {
                builder.setDefaults(NotificationCompat.DEFAULT_ALL)
            }

            manager.notify(existing.notificationId, builder.build())
            postOrUpdateGroupSummary(context, manager, channelId, compactLine)
            return "merged"
        }

        val notifId = item.id.hashCode().let {
            if (it == MONITOR_NOTIFICATION_ID || it == SUMMARY_NOTIFICATION_ID || it == BRIEF_NOTIFICATION_ID) it + 11 else it
        }
        val prefix = when {
            matchedKeyword != null -> "⚡ [$matchedKeyword] · $shortTime"
            item.isImportant -> "🔴 要闻 · $shortTime"
            else -> "📰 $srcTag · $shortTime"
        }
        val title = if (item.title.isNotBlank()) "$prefix  ${item.title}" else prefix
        val pendingIntent = buildFlashDetailIntent(context, item, notifId)

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_telegraph)
            .setContentTitle(title.trim())
            .setContentText(item.content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.fullText))
            .setGroup(GROUP_KEY_FLASH)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setWhen(now)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)

        if (silent) {
            builder.setSilent(true)
        } else {
            builder.setDefaults(NotificationCompat.DEFAULT_ALL)
        }

        recentAlerts.addLast(
            RecentAlert(
                notificationId = notifId,
                lastUpdatedMs = now,
                groupKey = groupKey,
                sampleText = item.fullText,
                lines = mutableListOf("[${item.displayTime} $srcTag] ${item.fullText}")
            )
        )

        manager.notify(notifId, builder.build())
        postOrUpdateGroupSummary(context, manager, channelId, compactLine)
        return "pushed"
    }

    private fun postOrUpdateGroupSummary(
        context: Context,
        manager: NotificationManager,
        channelId: String,
        latestLine: String
    ) {
        stackedHistory.addFirst(latestLine)
        while (stackedHistory.size > 10) {
            stackedHistory.removeLast()
        }

        val activeChildCount = countActiveChildren(manager)

        // 仅在 2 条及以上通知时创建静默叠放汇总，避免单条快讯的横幅弹窗被分组汇总抑制
        if (activeChildCount < 2) {
            manager.cancel(SUMMARY_NOTIFICATION_ID)
            return
        }

        val inboxStyle = NotificationCompat.InboxStyle()
            .setBigContentTitle("TickWire · ${activeChildCount} 条最新快讯")
            .setSummaryText("轻点展开叠放列表，点单条看全文")

        stackedHistory.take(7).forEach { line -> inboxStyle.addLine(line) }

        val openAppIntent = PendingIntent.getActivity(
            context,
            SUMMARY_NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val deleteIntent = PendingIntent.getBroadcast(
            context,
            SUMMARY_NOTIFICATION_ID + 1,
            Intent(context, NotificationDismissReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summaryNotification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_telegraph)
            .setContentTitle("TickWire · ${activeChildCount} 条最新快讯")
            .setContentText(latestLine)
            .setStyle(inboxStyle)
            .setNumber(activeChildCount)
            .setGroup(GROUP_KEY_FLASH)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .setDeleteIntent(deleteIntent)
            .build()

        manager.notify(SUMMARY_NOTIFICATION_ID, summaryNotification)
    }

    private fun bigramOverlap(a: String, b: String): Double {
        if (a.length < 4 || b.length < 4) return 0.0
        val setA = a.take(60).windowed(2).toSet()
        val setB = b.take(60).windowed(2).toSet()
        if (setA.isEmpty() || setB.isEmpty()) return 0.0
        val inter = setA.intersect(setB).size.toDouble()
        return inter / minOf(setA.size, setB.size)
    }

    fun sendTestStackNotifications(context: Context) {
        val ts = System.currentTimeMillis()
        val samples = listOf(
            FlashItem(
                id = "test_fed_${ts + 2}",
                rawTime = "2026-12-16 15:20:01",
                dateHeader = "2026-12-16",
                displayTime = "15:20:01",
                title = "美联储公布最新货币政策声明",
                content = "美联储重申将继续密切关注通胀与就业数据走势，保持政策灵活性。",
                isImportant = true,
                source = "美联储"
            ),
            FlashItem(
                id = "test_cn_${ts + 1}",
                rawTime = "2026-12-16 15:20:15",
                dateHeader = "2026-12-16",
                displayTime = "15:20:15",
                title = "央行：保持流动性合理充裕",
                content = "中国人民银行表示，将综合运用多种货币政策工具，促进社会综合融资成本稳中有降。",
                isImportant = true,
                source = "见闻"
            ),
            FlashItem(
                id = "test_us_$ts",
                rawTime = "2026-12-16 15:20:32",
                dateHeader = "2026-12-16",
                displayTime = "15:20:32",
                title = "英伟达公布新一代数据中心指引",
                content = "英伟达披露数据中心季度营收指引高于市场预期，盘前交投活跃。",
                isImportant = true,
                source = "Bloomberg"
            )
        )
        samples.forEachIndexed { idx, item ->
            val isNewest = idx == samples.lastIndex
            notifyFlash(
                context = context,
                item = item,
                matchedKeyword = if (isNewest) "英伟达" else null,
                silent = !isNewest
            )
        }
    }
}
