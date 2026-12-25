package com.jin10telegraph.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import com.jin10telegraph.MainActivity
import com.jin10telegraph.R
import com.jin10telegraph.data.FlashItem
import com.jin10telegraph.data.LocalCacheStore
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

class TickWireWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_WIDGET) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val settings = SettingsStore(context).settingsFlow.first()
                    val res = MultiSourceAggregator.fetchAllEnabled(settings)
                    res.onSuccess { list ->
                        NewsBus.mergeNewItems(context, list)
                        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
                        NewsBus.setLastSyncText(fmt.format(Date()))
                    }
                    updateAllWidgets(context)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "com.jin10telegraph.ACTION_REFRESH_WIDGET"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, TickWireWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            val allItems = NewsBus.items.value.ifEmpty { LocalCacheStore.loadCache(context) }
            val topItems = allItems.filter { it.isImportant }.take(4).ifEmpty { allItems.take(4) }
            val syncText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

            val rowIds = listOf(
                R.id.widget_item_1,
                R.id.widget_item_2,
                R.id.widget_item_3,
                R.id.widget_item_4
            )

            for (appWidgetId in ids) {
                val views = RemoteViews(context.packageName, R.layout.widget_tickwire)
                views.setTextViewText(R.id.widget_sync_time, syncText)

                val openAppIntent = PendingIntent.getActivity(
                    context,
                    3000,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_title, openAppIntent)

                val refreshIntent = Intent(context, TickWireWidgetProvider::class.java).apply {
                    action = ACTION_REFRESH_WIDGET
                }
                val refreshPending = PendingIntent.getBroadcast(
                    context,
                    3001,
                    refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)

                rowIds.forEachIndexed { idx, viewId ->
                    val item: FlashItem? = topItems.getOrNull(idx)
                    if (item != null) {
                        val shortTime = item.displayTime.take(5)
                        val prefix = if (item.isImportant) "● " else "• "
                        views.setViewVisibility(viewId, View.VISIBLE)
                        views.setTextViewText(viewId, "$prefix[$shortTime·${item.source}] ${item.fullText}")
                        views.setTextColor(
                            viewId,
                            if (item.isImportant) Color.parseColor("#C81E1E") else Color.parseColor("#1E293B")
                        )
                        val detailIntent = NotificationHelper.buildFlashDetailIntent(context, item, 3100 + idx)
                        views.setOnClickPendingIntent(viewId, detailIntent)
                    } else if (idx == 0) {
                        views.setViewVisibility(viewId, View.VISIBLE)
                        views.setTextViewText(viewId, "点击右上角刷新获取最新要闻")
                        views.setTextColor(viewId, Color.parseColor("#64748B"))
                    } else {
                        views.setViewVisibility(viewId, View.GONE)
                    }
                }

                manager.updateAppWidget(appWidgetId, views)
            }
        }
    }
}
