package com.jin10telegraph.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.RemoteViews
import com.jin10telegraph.MainActivity
import com.jin10telegraph.R
import com.jin10telegraph.data.FlashItem
import com.jin10telegraph.data.LocalCacheStore
import com.jin10telegraph.data.MarketSessionHelper
import com.jin10telegraph.data.MarketState
import com.jin10telegraph.data.MultiSourceAggregator
import com.jin10telegraph.data.NewsBus
import com.jin10telegraph.data.SettingsStore
import com.jin10telegraph.notify.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class TickWireWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateAllWidgets(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TOGGLE_WIDGET_MODE -> {
                toggleImportantOnlyMode(context)
                updateAllWidgets(context)
            }
            ACTION_REFRESH_WIDGET -> {
                if (!isRefreshing.compareAndSet(false, true)) return
                updateAllWidgets(context, refreshing = true)
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    var failed = false
                    try {
                        val settings = SettingsStore(context).settingsFlow.first()
                        val res = MultiSourceAggregator.fetchAllEnabled(settings)
                        res.onSuccess { list ->
                            NewsBus.mergeNewItems(context, list)
                            val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
                            NewsBus.setLastSyncText(fmt.format(Date()))
                        }.onFailure {
                            failed = true
                        }
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        isRefreshing.set(false)
                        updateAllWidgets(context, refreshing = false, refreshFailed = failed)
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "com.jin10telegraph.ACTION_REFRESH_WIDGET"
        const val ACTION_TOGGLE_WIDGET_MODE = "com.jin10telegraph.ACTION_TOGGLE_WIDGET_MODE"

        private const val WIDGET_PREFS = "tickwire_widget_prefs"
        private const val KEY_IMPORTANT_ONLY = "important_only"
        private val isRefreshing = AtomicBoolean(false)

        private fun isImportantOnlyMode(context: Context): Boolean {
            return context.getSharedPreferences(WIDGET_PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_IMPORTANT_ONLY, true)
        }

        private fun toggleImportantOnlyMode(context: Context): Boolean {
            val prefs = context.getSharedPreferences(WIDGET_PREFS, Context.MODE_PRIVATE)
            val next = !prefs.getBoolean(KEY_IMPORTANT_ONLY, true)
            prefs.edit().putBoolean(KEY_IMPORTANT_ONLY, next).apply()
            return next
        }

        private fun buildSessionBadgeText(): String {
            val sessions = MarketSessionHelper.getGlobalSessions()
            val open = sessions.firstOrNull { it.state == MarketState.OPEN }
            if (open != null) return "${open.name}${open.statusText}"
            val ext = sessions.firstOrNull { it.state == MarketState.EXTENDED }
            if (ext != null) return "${ext.name}${ext.statusText}"
            return "全球休市"
        }

        private fun formatItemLine(context: Context, item: FlashItem): CharSequence {
            val shortTime = item.displayTime.take(5)
            val sourceTag = if (item.corroboratedSources.isNotEmpty()) {
                "${item.source}+${item.corroboratedSources.size}"
            } else {
                item.source
            }
            val dot = if (item.isImportant) "● " else "• "
            val meta = "$shortTime $sourceTag  "
            val body = item.fullText.replace("\n", " ").trim()

            val sb = SpannableStringBuilder()
            val dotStart = sb.length
            sb.append(dot)
            val dotColor = if (item.isImportant) {
                context.getColor(R.color.widget_text_important)
            } else {
                context.getColor(R.color.widget_subtitle_color)
            }
            sb.setSpan(ForegroundColorSpan(dotColor), dotStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

            val metaStart = sb.length
            sb.append(meta)
            sb.setSpan(
                ForegroundColorSpan(context.getColor(R.color.widget_subtitle_color)),
                metaStart,
                sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(StyleSpan(Typeface.BOLD), metaStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

            val bodyStart = sb.length
            sb.append(body)
            val bodyColor = if (item.isImportant) {
                context.getColor(R.color.widget_text_important)
            } else {
                context.getColor(R.color.widget_text_primary)
            }
            sb.setSpan(ForegroundColorSpan(bodyColor), bodyStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            return sb
        }

        fun updateAllWidgets(
            context: Context,
            refreshing: Boolean = false,
            refreshFailed: Boolean = false
        ) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, TickWireWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            val importantOnly = isImportantOnlyMode(context)
            val allItems = NewsBus.items.value.ifEmpty { LocalCacheStore.loadCache(context) }
            val filteredItems = if (importantOnly) {
                allItems.filter { it.isImportant }.ifEmpty { allItems }
            } else {
                allItems
            }

            val syncText = when {
                refreshing -> "刷新中…"
                refreshFailed -> "同步失败"
                else -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            }
            val sessionBadge = buildSessionBadgeText()

            val rowIds = listOf(
                R.id.widget_item_1,
                R.id.widget_item_2,
                R.id.widget_item_3,
                R.id.widget_item_4
            )
            val dividerIds = listOf(
                R.id.widget_divider_1,
                R.id.widget_divider_2,
                R.id.widget_divider_3
            )

            val openAppIntent = PendingIntent.getActivity(
                context,
                3000,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val refreshPending = PendingIntent.getBroadcast(
                context,
                3001,
                Intent(context, TickWireWidgetProvider::class.java).apply {
                    action = ACTION_REFRESH_WIDGET
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val toggleModePending = PendingIntent.getBroadcast(
                context,
                3002,
                Intent(context, TickWireWidgetProvider::class.java).apply {
                    action = ACTION_TOGGLE_WIDGET_MODE
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            for (appWidgetId in ids) {
                val options = manager.getAppWidgetOptions(appWidgetId)
                val minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
                val maxVisibleRows = if (minHeightDp >= 150) 4 else 3
                val topItems = filteredItems.take(maxVisibleRows)

                val views = RemoteViews(context.packageName, R.layout.widget_tickwire)
                views.setTextViewText(R.id.widget_session_badge, sessionBadge)
                views.setTextViewText(R.id.widget_sync_time, syncText)
                views.setTextViewText(R.id.widget_mode_btn, if (importantOnly) "要闻" else "全部")
                views.setTextViewText(
                    R.id.widget_refresh_btn,
                    when {
                        refreshing -> "…"
                        refreshFailed -> "重试"
                        else -> "刷新"
                    }
                )

                views.setOnClickPendingIntent(R.id.widget_title, openAppIntent)
                views.setOnClickPendingIntent(R.id.widget_session_badge, openAppIntent)
                views.setOnClickPendingIntent(R.id.widget_mode_btn, toggleModePending)
                views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)

                rowIds.forEachIndexed { idx, viewId ->
                    val item: FlashItem? = if (idx < maxVisibleRows) topItems.getOrNull(idx) else null
                    if (item != null) {
                        views.setViewVisibility(viewId, View.VISIBLE)
                        views.setTextViewText(viewId, formatItemLine(context, item))
                        val detailIntent = NotificationHelper.buildFlashDetailIntent(context, item, 3100 + idx)
                        views.setOnClickPendingIntent(viewId, detailIntent)
                    } else if (idx == 0) {
                        views.setViewVisibility(viewId, View.VISIBLE)
                        views.setTextViewText(viewId, "点击右上角刷新获取最新快讯")
                        views.setTextColor(viewId, context.getColor(R.color.widget_subtitle_color))
                        views.setOnClickPendingIntent(viewId, openAppIntent)
                    } else {
                        views.setViewVisibility(viewId, View.GONE)
                    }

                    if (idx < dividerIds.size) {
                        val nextVisible = (idx + 1) < maxVisibleRows && topItems.getOrNull(idx + 1) != null
                        views.setViewVisibility(dividerIds[idx], if (nextVisible) View.VISIBLE else View.GONE)
                    }
                }

                manager.updateAppWidget(appWidgetId, views)
            }
        }
    }
}
