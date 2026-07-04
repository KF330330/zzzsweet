package com.zzzsweet.android.e2e

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zzzsweet.android.core.storage.LockStateStore
import com.zzzsweet.android.lockcore.LockStateManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 锁定状态恢复端到端测试（真实 DataStore 持久化）：
 * 模拟「锁定中进程被杀 → 进程重建 → restore 恢复 LOCKED」，即 01 卷 AND-LOCK 进程恢复组
 * 的自动化对应（AND-E2E-L3-08 的 [instr] 部分；真实杀进程仍需手测）。
 *
 * 运行：cd android-app && ./gradlew connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class LockRestoreE2eTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var store: LockStateStore

    @Before
    fun setUp() = runBlocking {
        store = LockStateStore(context)
        store.saveState("IDLE", null)
        store.saveDelayEndTime(null)
    }

    /** LockStateManager 的 persist 在内部 IO scope 异步执行，轮询等待落盘 */
    private fun awaitPersisted(expectedState: String) = runBlocking {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            if (store.read().state == expectedState) return@runBlocking
            delay(20)
        }
        assertEquals(expectedState, store.read().state)
    }

    @Test
    fun lockedState_survivesProcessRecreation() = runBlocking {
        // 第一个"进程"：锁定
        val manager1 = LockStateManager(store)
        assertTrue(manager1.lock(testMode = false))
        val lockedAt = manager1.lockedAt!!
        awaitPersisted("LOCKED")

        // 模拟进程重建：全新的 LockStateManager 实例从同一持久化恢复
        val manager2 = LockStateManager(store)
        assertFalse("恢复前应为 IDLE", manager2.isLocked())
        assertTrue("restore 应恢复 LOCKED", manager2.restore())
        assertTrue(manager2.isLocked())
        assertEquals(lockedAt, manager2.lockedAt)
    }

    @Test
    fun unlockedState_doesNotRestoreAsLocked() = runBlocking {
        val manager1 = LockStateManager(store)
        manager1.lock()
        awaitPersisted("LOCKED")
        manager1.unlock()
        awaitPersisted("IDLE")

        val manager2 = LockStateManager(store)
        assertFalse("解锁后重建进程不应恢复为 LOCKED", manager2.restore())
        assertFalse(manager2.isLocked())
    }

    @Test
    fun futureDelay_survivesRecreation_expiredDelayDropped() = runBlocking {
        // 未来的延迟期：进程重建后仍生效
        val future = System.currentTimeMillis() + 10 * 60_000
        val manager1 = LockStateManager(store)
        manager1.setDelay(future)
        val deadline = System.currentTimeMillis() + 5_000
        while (store.read().delayEndTime != future && System.currentTimeMillis() < deadline) delay(20)

        val manager2 = LockStateManager(store)
        manager2.restore()
        assertTrue("未到期的延迟应恢复", manager2.isInDelayPeriod())

        // 已过期的延迟：重建后被丢弃
        store.saveDelayEndTime(System.currentTimeMillis() - 1_000)
        val manager3 = LockStateManager(store)
        manager3.restore()
        assertFalse("已过期的延迟不应恢复", manager3.isInDelayPeriod())
        assertNull(manager3.delayEndTime)
    }
}
