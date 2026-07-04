package com.zzzsweet.android.integration

import com.google.gson.Gson
import com.zzzsweet.android.core.network.api.DiaryApi
import com.zzzsweet.android.core.network.api.PasswordApi
import com.zzzsweet.android.core.storage.LocalSettings
import com.zzzsweet.android.core.storage.SettingsStore
import com.zzzsweet.android.feature.lock.LockViewModel
import com.zzzsweet.android.lockcore.LockScheduleCalculator
import com.zzzsweet.android.lockcore.LockStateManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * 密码验证/重发全流程集成测试：真实 LockViewModel + 真实 Retrofit + Gson 解析后端格式 JSON，
 * MockWebServer 扮演后端。验证 UI 状态机对真实响应（含 snake_case 字段）的处理。
 * 对应 02 卷 AND-PWD / AND-EMAIL 的 [integ] 项。
 */
class PasswordFlowIntegrationTest {

    private lateinit var server: MockWebServer
    private lateinit var passwordApi: PasswordApi
    private lateinit var viewModel: LockViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server = MockWebServer()
        server.start()
        passwordApi = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(OkHttpClient())
            .addConverterFactory(GsonConverterFactory.create(Gson()))
            .build()
            .create(PasswordApi::class.java)

        val settingsStore = mockk<SettingsStore>()
        coEvery { settingsStore.current() } returns LocalSettings()
        mockkObject(LockScheduleCalculator)
        every { LockScheduleCalculator.isInPeriod(any(), any(), any()) } returns true
        every { LockScheduleCalculator.minutesUntilPeriodEnd(any(), any(), any()) } returns 120L

        viewModel = LockViewModel(
            passwordApi,
            mockk<DiaryApi>(),
            mockk<LockStateManager>(relaxed = true),
            settingsStore,
            mockk(relaxed = true),
        )
    }

    @After
    fun tearDown() {
        unmockkObject(LockScheduleCalculator)
        server.shutdown()
        Dispatchers.resetMain()
    }

    private fun enqueueJson(code: Int, body: String) {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    /** 等待真实网络回调更新 UI 状态（unconfined dispatcher 在 OkHttp 线程恢复） */
    private fun awaitUntil(message: String, timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(message, condition())
    }

    private fun typeDigits(digits: String) {
        digits.forEach { viewModel.onDigit(it) }
    }

    // ── 验证 ──

    @Test
    fun `verify success end to end sets verified`() {
        enqueueJson(200, """{"success": true, "data": {"success": true, "message": "解锁成功"}}""")

        typeDigits("382947")

        awaitUntil("应解析后端响应并置 verified") { viewModel.uiState.value.verified }
        val recorded = server.takeRequest()
        assertEquals("/api/v1/password/verify", recorded.path)
        assertTrue(recorded.body.readUtf8().contains("\"password\":\"382947\""))
    }

    @Test
    fun `verify wrong password parses snake_case failed_attempts and shows message`() {
        enqueueJson(
            200,
            """{"success": true, "data": {"success": false, "message": "密码错误，已错 2 次", "failed_attempts": 2, "is_locked": false, "remaining_seconds": 0}}"""
        )

        typeDigits("000000")

        awaitUntil("应显示后端错误文案") { viewModel.uiState.value.error == "密码错误，已错 2 次" }
        assertEquals("", viewModel.uiState.value.input)
        assertEquals(1, viewModel.uiState.value.shakeSignal)
    }

    @Test
    fun `verify brute-force locked parses remaining_seconds into countdown`() {
        enqueueJson(
            200,
            """{"success": true, "data": {"success": false, "message": "尝试次数过多", "failed_attempts": 5, "is_locked": true, "remaining_seconds": 30}}"""
        )

        typeDigits("000000")

        awaitUntil("应进入 30s 防暴力倒计时") { viewModel.uiState.value.blockedSeconds == 30 }
        // 倒计时期间键盘输入被忽略
        viewModel.onDigit('1')
        assertEquals("", viewModel.uiState.value.input)
    }

    // ── 重发 ──

    @Test
    fun `resend success end to end starts cooldown and updates used count`() {
        enqueueJson(
            200,
            """{"success": true, "data": {"success": true, "message": "新密码已发送", "limit_reached": false, "resend_used": 3, "resend_limit": 8}}"""
        )

        viewModel.resend()

        awaitUntil("应更新重发次数") { viewModel.uiState.value.resendUsed == 3 }
        assertEquals(60, viewModel.uiState.value.resendCooldown)
        assertEquals("/api/v1/password/resend", server.takeRequest().path)
    }

    @Test
    fun `resend limit reached parses limit_reached flag`() {
        enqueueJson(
            200,
            """{"success": true, "data": {"success": false, "message": "已达上限 (8/8)", "limit_reached": true, "resend_used": 8, "resend_limit": 8}}"""
        )

        viewModel.resend()

        awaitUntil("应永久禁用重发") { viewModel.uiState.value.resendLimitReached }
        assertEquals(8, viewModel.uiState.value.resendUsed)
        assertEquals("已达上限 (8/8)", viewModel.uiState.value.resendMessage)
    }

    @Test
    fun `resend http 429 surfaces backend detail`() {
        enqueueJson(429, """{"detail": "重发过于频繁，请稍后再试"}""")

        viewModel.resend()

        awaitUntil("应展示后端 detail 文案") {
            viewModel.uiState.value.resendMessage == "重发过于频繁，请稍后再试"
        }
    }
}
