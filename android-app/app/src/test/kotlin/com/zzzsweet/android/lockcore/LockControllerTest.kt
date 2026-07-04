package com.zzzsweet.android.lockcore

import android.content.Context
import com.zzzsweet.android.core.network.api.PasswordApi
import com.zzzsweet.android.core.network.dto.ApiResponse
import com.zzzsweet.android.core.network.dto.SendPasswordData
import com.zzzsweet.android.core.storage.LocalSettings
import com.zzzsweet.android.core.storage.SettingsStore
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.spyk
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * LockController 锁屏序列编排测试：快速重试（30s×3）→ 通知 → 慢速重试（2min，到时段结束）。
 * runTest 虚拟时间跳过 delay，对应 01 卷 AND-LOCK 调度触发组的 [integ]/[unit] 项。
 */
class LockControllerTest {

    private lateinit var context: Context
    private lateinit var passwordApi: PasswordApi
    private lateinit var lockStateManager: LockStateManager
    private lateinit var settingsStore: SettingsStore
    private lateinit var controller: LockController

    @Before
    fun setUp() {
        context = mockk(relaxed = true)
        passwordApi = mockk()
        lockStateManager = mockk(relaxed = true)
        settingsStore = mockk()
        every { lockStateManager.isLocked() } returns false
        coEvery { settingsStore.current() } returns LocalSettings(enabled = true)
        mockkObject(LockScheduleCalculator)
        every { LockScheduleCalculator.isInPeriod(any(), any(), any()) } returns true
        // spyk：桩掉依赖 Android framework 的 showLockScreen / notifySendFailure
        controller = spyk(
            LockController(context, passwordApi, lockStateManager, settingsStore, mockk(relaxed = true)),
        )
        every { controller.showLockScreen() } just Runs
        every { controller.notifySendFailure() } just Runs
    }

    @After
    fun tearDown() {
        unmockkObject(LockScheduleCalculator)
    }

    private fun sendSucceeds() = ApiResponse(data = SendPasswordData(success = true))
    private fun sendFails() = ApiResponse(data = SendPasswordData(success = false))

    @Test
    fun `already locked returns true and re-shows lock screen without sending`() = runTest {
        every { lockStateManager.isLocked() } returns true
        assertTrue(controller.runLockSequence())
        verify { controller.showLockScreen() }
        coVerify(exactly = 0) { passwordApi.send(any()) }
    }

    @Test
    fun `first send success locks immediately`() = runTest {
        coEvery { passwordApi.send(any()) } returns sendSucceeds()
        assertTrue(controller.runLockSequence(testMode = false))
        verify { lockStateManager.lock(false) }
        verify { controller.showLockScreen() }
        coVerify(exactly = 1) { passwordApi.send(any()) }
    }

    @Test
    fun `fast retry succeeds on second attempt`() = runTest {
        coEvery { passwordApi.send(any()) } throws IOException("down") andThen sendSucceeds()
        assertTrue(controller.runLockSequence())
        coVerify(exactly = 2) { passwordApi.send(any()) }
        verify { lockStateManager.lock(false) }
    }

    @Test
    fun `all fast retries fail in testMode notifies once and gives up`() = runTest {
        coEvery { passwordApi.send(any()) } returns sendFails()
        assertFalse(controller.runLockSequence(testMode = true))
        // 立即 + 3 次快速重试 = 4 次
        coVerify(exactly = 4) { passwordApi.send(any()) }
        verify(exactly = 1) { controller.notifySendFailure() }
        verify(exactly = 0) { lockStateManager.lock(any()) }
    }

    @Test
    fun `slow retry locks when a later attempt succeeds`() = runTest {
        // 快速 4 次失败 + 慢速第 1 次失败 + 慢速第 2 次成功 = 6 次
        coEvery { passwordApi.send(any()) } returns sendFails() andThen
            sendFails() andThen sendFails() andThen sendFails() andThen
            sendFails() andThen sendSucceeds()
        assertTrue(controller.runLockSequence(testMode = false))
        coVerify(exactly = 6) { passwordApi.send(any()) }
        verify { lockStateManager.lock(false) }
    }

    @Test
    fun `slow retry stops when lock period ends`() = runTest {
        coEvery { passwordApi.send(any()) } returns sendFails()
        // 快速重试期间在时段内，进入慢速重试后时段结束
        every { LockScheduleCalculator.isInPeriod(any(), any(), any()) } returns false
        assertFalse(controller.runLockSequence(testMode = false))
        coVerify(exactly = 4) { passwordApi.send(any()) } // 只有快速重试的 4 次
        verify(exactly = 0) { lockStateManager.lock(any()) }
    }
}
