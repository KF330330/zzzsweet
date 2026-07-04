package com.zzzsweet.android.lockcore

import java.util.Calendar

/**
 * 锁屏时段纯计算逻辑（无 Android 依赖，可单元测试）。
 * 时间格式 "HH:mm"，支持跨 0 点的过夜区间（如 23:00–07:00）。
 */
object LockScheduleCalculator {

    data class HmTime(val hour: Int, val minute: Int) {
        val totalMinutes: Int get() = hour * 60 + minute
    }

    fun parse(time: String): HmTime {
        val parts = time.split(":")
        return HmTime(parts[0].toInt(), parts[1].toInt())
    }

    /** 当前时间是否落在锁屏区间内 */
    fun isInPeriod(nowMinutes: Int, start: String, end: String): Boolean {
        val s = parse(start).totalMinutes
        val e = parse(end).totalMinutes
        return when {
            s == e -> false // 起止相同视为无效区间
            s < e -> nowMinutes in s until e // 同日区间，如 13:00–15:00
            else -> nowMinutes >= s || nowMinutes < e // 过夜区间，如 23:00–07:00
        }
    }

    fun isInPeriod(nowMillis: Long, start: String, end: String): Boolean =
        isInPeriod(minutesOfDay(nowMillis), start, end)

    /** 下一次锁屏开始时刻（epoch millis）。若当前已在区间内，返回当前时间。 */
    fun nextLockStart(nowMillis: Long, start: String, end: String): Long {
        if (isInPeriod(nowMillis, start, end)) return nowMillis
        val s = parse(start)
        val cal = calendarAt(nowMillis).apply {
            set(Calendar.HOUR_OF_DAY, s.hour)
            set(Calendar.MINUTE, s.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    /** 本次锁屏区间的结束时刻（epoch millis）。仅在区间内调用有意义。 */
    fun currentPeriodEnd(nowMillis: Long, start: String, end: String): Long {
        val e = parse(end)
        val cal = calendarAt(nowMillis).apply {
            set(Calendar.HOUR_OF_DAY, e.hour)
            set(Calendar.MINUTE, e.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        // 过夜区间且当前在 0 点前（如 23:30，end=07:00）→ 结束时间在明天
        if (cal.timeInMillis <= nowMillis) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    /** 距离本区间结束的剩余分钟数 */
    fun minutesUntilPeriodEnd(nowMillis: Long, start: String, end: String): Long =
        (currentPeriodEnd(nowMillis, start, end) - nowMillis) / 60_000

    /** 距下一次锁屏开始的剩余分钟数；当前已在锁屏区间内返回 0（供"更新前判断是否快锁屏"用） */
    fun minutesUntilNextLockStart(nowMillis: Long, start: String, end: String): Long {
        if (isInPeriod(nowMillis, start, end)) return 0
        return (nextLockStart(nowMillis, start, end) - nowMillis) / 60_000
    }

    private fun minutesOfDay(millis: Long): Int {
        val cal = calendarAt(millis)
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    private fun calendarAt(millis: Long): Calendar =
        Calendar.getInstance().apply { timeInMillis = millis }
}
