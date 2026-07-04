package com.zzzsweet.android.integration

import android.content.Context
import com.google.gson.Gson
import com.zzzsweet.android.core.network.AuthInterceptor
import com.zzzsweet.android.core.network.TokenStore
import com.zzzsweet.android.core.network.Tokens
import com.zzzsweet.android.core.network.api.PasswordApi
import com.zzzsweet.android.core.storage.LocalSettings
import com.zzzsweet.android.core.storage.LockStateStore
import com.zzzsweet.android.core.storage.SettingsStore
import com.zzzsweet.android.lockcore.LockController
import com.zzzsweet.android.lockcore.LockScheduleCalculator
import com.zzzsweet.android.lockcore.LockStateManager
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
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * 锁屏全流程集成测试：真实 LockStateManager + 真实 LockController + 真实 Retrofit 栈，
 * MockWebServer 扮演后端 /password/send。覆盖：到点发送→锁定、快速/慢速重试、时段结束放弃。
 * 对应 01 卷 AND-LOCK 调度触发组的 [integ] 项。
 */
class LockFlowIntegrationTest {

    private lateinit var server: MockWebServer
    private lateinit var lockStateStore: LockStateStore
    private lateinit var lockStateManager: LockStateManager
    private lateinit var settingsStore: SettingsStore
    private lateinit var controller: LockController

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        lockStateStore = mockk(relaxed = true)
        lockStateManager = LockStateManager(lockStateStore) // 真实状态机
        settingsStore = mockk()
        coEvery { settingsStore.current() } returns LocalSettings(enabled = true)
        mockkObject(LockScheduleCalculator)
        every { LockScheduleCalculator.isInPeriod(any(), any(), any()) } returns true

        val tokenStore = mockk<TokenStore>()
        every { tokenStore.get() } returns Tokens("acc", "ref", 0)
        val gson = Gson()
        val passwordApi = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(OkHttpClient.Builder().addInterceptor(AuthInterceptor(tokenStore)).build())
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(PasswordApi::class.java)

        val context = mockk<Context>(relaxed = true)
        controller = spyk(LockController(context, passwordApi, lockStateManager, settingsStore, mockk(relaxed = true)))
        every { controller.showLockScreen() } just Runs
        every { controller.notifySendFailure() } just Runs
    }

    @After
    fun tearDown() {
        unmockkObject(LockScheduleCalculator)
        server.shutdown()
    }

    private fun enqueueSendSuccess() {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"success": true, "data": {"success": true, "message": "密码已发送"}}""")
        )
    }

    private fun enqueueServerError() {
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"detail": "internal error"}"""))
    }

    private fun enqueueBusinessFailure() {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"success": true, "data": {"success": false, "message": "发送失败"}}""")
        )
    }

    @Test
    fun `send success locks and persists LOCKED state`() = runTest {
        enqueueSendSuccess()

        assertTrue(controller.runLockSequence(testMode = false))

        assertTrue(lockStateManager.isLocked())
        verify { controller.showLockScreen() }
        coVerify(timeout = 1000) { lockStateStore.saveState("LOCKED", any()) }

        val recorded = server.takeRequest()
        assertEquals("/api/v1/password/send", recorded.path)
        assertEquals("Bearer acc", recorded.getHeader("Authorization"))
        assertTrue("purpose=lock 标记新锁屏周期", recorded.body.readUtf8().contains("\"purpose\":\"lock\""))
    }

    @Test
    fun `http 500 then success on fast retry locks`() = runTest {
        enqueueServerError()
        enqueueSendSuccess()

        assertTrue(controller.runLockSequence(testMode = false))

        assertEquals(2, server.requestCount)
        assertTrue(lockStateManager.isLocked())
    }

    @Test
    fun `business-level failure body counts as failure`() = runTest {
        enqueueBusinessFailure()
        enqueueSendSuccess()

        assertTrue(controller.runLockSequence(testMode = false))

        assertEquals(2, server.requestCount)
    }

    @Test
    fun `all fast retries fail in testMode gives up with one notification`() = runTest {
        repeat(4) { enqueueServerError() }

        assertFalse(controller.runLockSequence(testMode = true))

        assertEquals(4, server.requestCount) // 立即 + 3 次快速重试
        assertFalse(lockStateManager.isLocked())
        verify(exactly = 1) { controller.notifySendFailure() }
    }

    @Test
    fun `slow retry eventually locks when backend recovers`() = runTest {
        repeat(5) { enqueueServerError() } // 4 次快速 + 1 次慢速失败
        enqueueSendSuccess()               // 第 2 次慢速成功

        assertTrue(controller.runLockSequence(testMode = false))

        assertEquals(6, server.requestCount)
        assertTrue(lockStateManager.isLocked())
        verify(exactly = 1) { controller.notifySendFailure() }
    }

    @Test
    fun `slow retry stops when lock period ends`() = runTest {
        repeat(4) { enqueueServerError() }
        every { LockScheduleCalculator.isInPeriod(any(), any(), any()) } returns false

        assertFalse(controller.runLockSequence(testMode = false))

        assertEquals(4, server.requestCount)
        assertFalse(lockStateManager.isLocked())
    }

    @Test
    fun `already locked skips sending and re-shows lock screen`() = runTest {
        lockStateManager.lock()

        assertTrue(controller.runLockSequence())

        assertEquals(0, server.requestCount)
        verify { controller.showLockScreen() }
    }

    @Test
    fun `unlock returns to IDLE and persists`() = runTest {
        enqueueSendSuccess()
        controller.runLockSequence()

        controller.unlock()

        assertFalse(lockStateManager.isLocked())
        coVerify(timeout = 1000) { lockStateStore.saveState("IDLE", null) }
    }
}
