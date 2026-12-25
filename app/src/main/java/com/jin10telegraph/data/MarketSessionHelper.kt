package com.jin10telegraph.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class MarketState {
    OPEN,      // 交易中（绿色）
    EXTENDED,  // 盘前 / 盘后 / 竞价（琥珀色）
    CLOSED     // 休市 / 午休（灰色）
}

data class MarketSessionInfo(
    val name: String,
    val statusText: String,
    val state: MarketState
)

data class RelativeTimeInfo(
    val label: String?,       // "刚刚" / "3分钟前" / null (>=60分钟不显示)
    val isFresh: Boolean      // 5 分钟内新到达快讯 -> 浅蓝高亮
)

object MarketSessionHelper {
    private val localTimeFmt = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    }

    fun getGlobalSessions(nowMs: Long = System.currentTimeMillis()): List<MarketSessionInfo> {
        return listOf(
            computeAShare(nowMs),
            computeHkShare(nowMs),
            computeUsShare(nowMs),
            computeEuShare(nowMs)
        )
    }

    fun parseLocalTimeMs(rawTime: String): Long {
        if (rawTime.isBlank()) return 0L
        return try {
            val sdf = localTimeFmt.get() ?: SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            sdf.timeZone = TimeZone.getDefault()
            sdf.parse(rawTime)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    fun computeRelativeTime(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): RelativeTimeInfo {
        if (timestampMs <= 0L) return RelativeTimeInfo(null, false)
        val diffMs = nowMs - timestampMs
        return when {
            diffMs < -120_000L -> RelativeTimeInfo(null, false)
            diffMs < 60_000L -> RelativeTimeInfo("刚刚", true)
            diffMs < 5 * 60_000L -> RelativeTimeInfo("${(diffMs / 60_000L).coerceAtLeast(1)}分钟前", true)
            diffMs < 60 * 60_000L -> RelativeTimeInfo("${diffMs / 60_000L}分钟前", false)
            else -> RelativeTimeInfo(null, false)
        }
    }

    fun computeRelativeTime(rawTime: String, nowMs: Long = System.currentTimeMillis()): RelativeTimeInfo =
        computeRelativeTime(parseLocalTimeMs(rawTime), nowMs)

    private fun calIn(tzId: String, nowMs: Long): Calendar {
        return Calendar.getInstance(TimeZone.getTimeZone(tzId)).apply {
            timeInMillis = nowMs
        }
    }

    private fun isWeekend(cal: Calendar): Boolean {
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        return dow == Calendar.SATURDAY || dow == Calendar.SUNDAY
    }

    private fun minutesOfDay(cal: Calendar): Int =
        cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

    private fun computeAShare(nowMs: Long): MarketSessionInfo {
        val cal = calIn("Asia/Shanghai", nowMs)
        if (isWeekend(cal)) return MarketSessionInfo("A股", "休市", MarketState.CLOSED)
        val m = minutesOfDay(cal)
        return when {
            m in 555 until 570 -> MarketSessionInfo("A股", "竞价", MarketState.EXTENDED)      // 09:15-09:30
            m in 570 until 690 -> MarketSessionInfo("A股", "交易中", MarketState.OPEN)        // 09:30-11:30
            m in 690 until 780 -> MarketSessionInfo("A股", "午休", MarketState.CLOSED)        // 11:30-13:00
            m in 780 until 900 -> MarketSessionInfo("A股", "交易中", MarketState.OPEN)        // 13:00-15:00
            else -> MarketSessionInfo("A股", "休市", MarketState.CLOSED)
        }
    }

    private fun computeHkShare(nowMs: Long): MarketSessionInfo {
        val cal = calIn("Asia/Hong_Kong", nowMs)
        if (isWeekend(cal)) return MarketSessionInfo("港股", "休市", MarketState.CLOSED)
        val m = minutesOfDay(cal)
        return when {
            m in 540 until 570 -> MarketSessionInfo("港股", "竞价", MarketState.EXTENDED)      // 09:00-09:30
            m in 570 until 720 -> MarketSessionInfo("港股", "交易中", MarketState.OPEN)        // 09:30-12:00
            m in 720 until 780 -> MarketSessionInfo("港股", "午休", MarketState.CLOSED)        // 12:00-13:00
            m in 780 until 960 -> MarketSessionInfo("港股", "交易中", MarketState.OPEN)        // 13:00-16:00
            else -> MarketSessionInfo("港股", "休市", MarketState.CLOSED)
        }
    }

    private fun computeUsShare(nowMs: Long): MarketSessionInfo {
        val cal = calIn("America/New_York", nowMs)
        if (isWeekend(cal)) return MarketSessionInfo("美股", "休市", MarketState.CLOSED)
        val m = minutesOfDay(cal)
        return when {
            m in 240 until 570 -> MarketSessionInfo("美股", "盘前", MarketState.EXTENDED)      // 04:00-09:30 ET
            m in 570 until 960 -> MarketSessionInfo("美股", "交易中", MarketState.OPEN)        // 09:30-16:00 ET
            m in 960 until 1200 -> MarketSessionInfo("美股", "盘后", MarketState.EXTENDED)     // 16:00-20:00 ET
            else -> MarketSessionInfo("美股", "休市", MarketState.CLOSED)
        }
    }

    private fun computeEuShare(nowMs: Long): MarketSessionInfo {
        val cal = calIn("Europe/London", nowMs)
        if (isWeekend(cal)) return MarketSessionInfo("欧股", "休市", MarketState.CLOSED)
        val m = minutesOfDay(cal)
        return when {
            m in 480 until 990 -> MarketSessionInfo("欧股", "交易中", MarketState.OPEN)        // 08:00-16:30 London
            else -> MarketSessionInfo("欧股", "休市", MarketState.CLOSED)
        }
    }
}
