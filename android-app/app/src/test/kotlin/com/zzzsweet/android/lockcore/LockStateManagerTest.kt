package com.zzzsweet.android.lockcore

import com.zzzsweet.android.core.storage.LockStateStore
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * LockStateManager 状态机单元测试。
 * 对应评测用例：AND-LOCK 进程恢复组（01 卷），状态转移 [unit] 项。
 */
class LockStateManagerTest {

    private lateinit var store: LockStateStore
    private lateinit var manager: LockStateManager

    @Before
    fun setUp() {
        store = mockk(relaxed = true)
        manager = LockStateManager(store)
    }

    // ── lock / unlock 状态转移 ──

    @Test
    fun `lock from IDLE succeeds and sets LOCKED`() {
        assertTrue(manager.lock())
        assertTrue(manager.isLocked())
        assertEquals(LockState.LOCKED, manager.state.value)
        assertNotNull(manager.lockedAt)
    }

    @Test
    fun `lock when already LOCKED returns false`() {
        assertTrue(manager.lock())
        assertFalse(manager.lock())
    }

    @Test
    fun `lock records testMode and persists state`() {
        manager.lock(testMode = true)
        assertTrue(manager.isTestMode)
        coVerify(timeout = 1000) { store.saveState("LOCKED", any()) }
    }

    @Test
    fun `lock clears previous delayEndTime`() {
        manager.setDelay(System.currentTimeMillis() + 60_000)
        assertTrue(manager.isInDelayPeriod())
        manager.lock()
        assertNull(manager.delayEndTime)
        assertFalse(manager.isInDelayPeriod())
        coVerify(timeout = 1000) { store.saveDelayEndTime(null) }
    }

    @Test
    fun `unlock from LOCKED succeeds and clears testMode and lockedAt`() {
        manager.lock(testMode = true)
        assertTrue(manager.unlock())
        assertEquals(LockState.IDLE, manager.state.value)
        assertFalse(manager.isTestMode)
        assertNull(manager.lockedAt)
        coVerify(timeout = 1000) { store.saveState("IDLE", null) }
    }

    @Test
    fun `unlock when IDLE returns false`() {
        assertFalse(manager.unlock())
    }

    // ── restore 持久化恢复（进程被杀场景） ──

    @Test
    fun `restore returns true and recovers LOCKED state`() = runTest {
        val lockedAt = System.currentTimeMillis() - 5_000
        coEvery { store.read() } returns LockStateStore.Persisted("LOCKED", lockedAt, null)
        assertTrue(manager.restore())
        assertTrue(manager.isLocked())
        assertEquals(lockedAt, manager.lockedAt)
    }

    @Test
    fun `restore returns false for IDLE state`() = runTest {
        coEvery { store.read() } returns LockStateStore.Persisted("IDLE", null, null)
        assertFalse(manager.restore())
        assertFalse(manager.isLocked())
    }

    @Test
    fun `restore keeps future delayEndTime`() = runTest {
        val future = System.currentTimeMillis() + 600_000
        coEvery { store.read() } returns LockStateStore.Persisted("IDLE", null, future)
        manager.restore()
        assertEquals(future, manager.delayEndTime)
        assertTrue(manager.isInDelayPeriod())
    }

    @Test
    fun `restore drops expired delayEndTime`() = runTest {
        val past = System.currentTimeMillis() - 1_000
        coEvery { store.read() } returns LockStateStore.Persisted("IDLE", null, past)
        manager.restore()
        assertNull(manager.delayEndTime)
        assertFalse(manager.isInDelayPeriod())
    }

    // ── 延迟解锁 ──

    @Test
    fun `setDelay enters delay period and persists`() {
        val end = System.currentTimeMillis() + 30 * 60_000
        manager.setDelay(end)
        assertTrue(manager.isInDelayPeriod())
        assertEquals(end, manager.delayEndTime)
        coVerify(timeout = 1000) { store.saveDelayEndTime(end) }
    }

    @Test
    fun `isInDelayPeriod auto-clears after expiry`() {
        manager.setDelay(System.currentTimeMillis() - 1)
        assertFalse(manager.isInDelayPeriod())
        assertNull(manager.delayEndTime)
        coVerify(timeout = 1000) { store.saveDelayEndTime(null) }
    }
}
