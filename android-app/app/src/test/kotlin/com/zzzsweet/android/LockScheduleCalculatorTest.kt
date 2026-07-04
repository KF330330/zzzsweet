package com.zzzsweet.android

import com.zzzsweet.android.lockcore.LockScheduleCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class LockScheduleCalculatorTest {

    private fun minutes(hour: Int, minute: Int) = hour * 60 + minute

    private fun millisAt(hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    // ---- 同日区间 ----

    @Test
    fun `同日区间内返回 true`() {
        assertTrue(LockScheduleCalculator.isInPeriod(minutes(13, 30), "13:00", "15:00"))
    }

    @Test
    fun `同日区间外返回 false`() {
        assertFalse(LockScheduleCalculator.isInPeriod(minutes(12, 59), "13:00", "15:00"))
        assertFalse(LockScheduleCalculator.isInPeriod(minutes(15, 0), "13:00", "15:00"))
    }

    @Test
    fun `区间开始时刻含, 结束时刻不含`() {
        assertTrue(LockScheduleCalculator.isInPeriod(minutes(13, 0), "13:00", "15:00"))
        assertFalse(LockScheduleCalculator.isInPeriod(minutes(15, 0), "13:00", "15:00"))
    }

    // ---- 过夜区间 ----

    @Test
    fun `过夜区间 0 点前在区间内`() {
        assertTrue(LockScheduleCalculator.isInPeriod(minutes(23, 30), "23:00", "07:00"))
    }

    @Test
    fun `过夜区间 0 点后在区间内`() {
        assertTrue(LockScheduleCalculator.isInPeriod(minutes(3, 0), "23:00", "07:00"))
        assertTrue(LockScheduleCalculator.isInPeriod(minutes(6, 59), "23:00", "07:00"))
    }

    @Test
    fun `过夜区间白天不在区间内`() {
        assertFalse(LockScheduleCalculator.isInPeriod(minutes(12, 0), "23:00", "07:00"))
        assertFalse(LockScheduleCalculator.isInPeriod(minutes(7, 0), "23:00", "07:00"))
        assertFalse(LockScheduleCalculator.isInPeriod(minutes(22, 59), "23:00", "07:00"))
    }

    @Test
    fun `起止相同视为无效区间`() {
        assertFalse(LockScheduleCalculator.isInPeriod(minutes(10, 0), "10:00", "10:00"))
    }

    // ---- nextLockStart ----

    @Test
    fun `区间内 nextLockStart 返回当前时间`() {
        val now = millisAt(23, 30)
        assertEquals(now, LockScheduleCalculator.nextLockStart(now, "23:00", "07:00"))
    }

    @Test
    fun `区间前 nextLockStart 返回今天开始时刻`() {
        val now = millisAt(20, 0)
        val expected = millisAt(23, 0)
        assertEquals(expected, LockScheduleCalculator.nextLockStart(now, "23:00", "07:00"))
    }

    @Test
    fun `区间已过 nextLockStart 返回明天开始时刻`() {
        val now = millisAt(16, 0)
        val expected = millisAt(13, 0) + 24 * 3600 * 1000L
        assertEquals(expected, LockScheduleCalculator.nextLockStart(now, "13:00", "15:00"))
    }

    // ---- currentPeriodEnd ----

    @Test
    fun `同日区间结束时刻`() {
        val now = millisAt(13, 30)
        assertEquals(millisAt(15, 0), LockScheduleCalculator.currentPeriodEnd(now, "13:00", "15:00"))
    }

    @Test
    fun `过夜区间 0 点前结束时刻在明天`() {
        val now = millisAt(23, 30)
        val expected = millisAt(7, 0) + 24 * 3600 * 1000L
        assertEquals(expected, LockScheduleCalculator.currentPeriodEnd(now, "23:00", "07:00"))
    }

    @Test
    fun `过夜区间 0 点后结束时刻在今天`() {
        val now = millisAt(3, 0)
        assertEquals(millisAt(7, 0), LockScheduleCalculator.currentPeriodEnd(now, "23:00", "07:00"))
    }

    @Test
    fun `minutesUntilPeriodEnd 计算正确`() {
        val now = millisAt(6, 30)
        assertEquals(30L, LockScheduleCalculator.minutesUntilPeriodEnd(now, "23:00", "07:00"))
    }

    // ---- minutesUntilNextLockStart（更新时机门：≤30 分钟视为快锁屏）----

    @Test
    fun `区间内 minutesUntilNextLockStart 返回 0`() {
        val now = millisAt(23, 30)
        assertEquals(0L, LockScheduleCalculator.minutesUntilNextLockStart(now, "23:00", "07:00"))
    }

    @Test
    fun `临界 22-45 距 23-00 为 15 分钟`() {
        val now = millisAt(22, 45)
        assertEquals(15L, LockScheduleCalculator.minutesUntilNextLockStart(now, "23:00", "07:00"))
    }

    @Test
    fun `白天 14-00 距过夜区间 23-00 为 540 分钟`() {
        val now = millisAt(14, 0)
        assertEquals(540L, LockScheduleCalculator.minutesUntilNextLockStart(now, "23:00", "07:00"))
    }

    @Test
    fun `区间已过 minutesUntilNextLockStart 指向明天开始`() {
        val now = millisAt(16, 0)
        // 13:00–15:00 当天已过 → 下次为明天 13:00，距今 21 小时 = 1260 分钟
        assertEquals(1260L, LockScheduleCalculator.minutesUntilNextLockStart(now, "13:00", "15:00"))
    }
}
