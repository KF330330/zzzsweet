package com.zzzsweet.android.integration

import com.google.gson.Gson
import com.zzzsweet.android.core.network.api.SettingsApi
import com.zzzsweet.android.core.storage.SettingsStore
import com.zzzsweet.android.feature.auth.AuthRepository
import com.zzzsweet.android.feature.settings.SettingsRepository
import com.zzzsweet.android.feature.settings.SettingsViewModel
import com.zzzsweet.android.update.UpdateChecker
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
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
 * 信任邮箱「双验证码」全链路集成测试（安全核心）：真实 SettingsViewModel + SettingsRepository +
 * Retrofit/Gson，MockWebServer 扮后端。逐请求锁定 HTTP 契约，证明「改信任邮箱必须先验旧邮箱、再验新邮箱」，
 * 与 Mac/Electron 一致，临锁屏前偷改邮箱的绕过路径被堵。对应 02 卷 AND-SET 的 [integ] 项。
 */
class SettingsEmailFlowIntegrationTest {

    private lateinit var server: MockWebServer
    private lateinit var repo: SettingsRepository
    private lateinit var auth: AuthRepository
    private lateinit var updateChecker: UpdateChecker

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server = MockWebServer()
        server.start()
        val api = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(OkHttpClient())
            .addConverterFactory(GsonConverterFactory.create(Gson()))
            .build()
            .create(SettingsApi::class.java)
        repo = SettingsRepository(api, mockk<SettingsStore>(relaxed = true))
        auth = mockk(relaxed = true)
        updateChecker = mockk()
        coEvery { updateChecker.check() } returns null
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    private fun enqueue(code: Int, body: String) {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    private fun settingsJson(trustedEmail: String?): String {
        val emailField = if (trustedEmail == null) "" else "\"trusted_email\":\"$trustedEmail\","
        return """{"success":true,"data":{"lock_start_time":"23:00","lock_end_time":"07:00","enabled":true,$emailField"timezone":"Asia/Shanghai"}}"""
    }

    private fun codeJson(sentTo: String) =
        """{"success":true,"data":{"message":"已发送","sent_to":"$sentTo"}}"""

    private fun awaitUntil(message: String, timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(message, condition())
    }

    /** 用指定的当前信任邮箱启动 VM（init 会拉 GET /settings） */
    private fun startWith(trustedEmail: String?): SettingsViewModel {
        enqueue(200, settingsJson(trustedEmail))
        val vm = SettingsViewModel(
            repo, auth, updateChecker,
            mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        )
        awaitUntil("init 应加载到当前设置") { vm.uiState.value.settings != null }
        return vm
    }

    @Test
    fun `change existing email requires old-email code then new-email code`() {
        val vm = startWith("old@example.com")
        // 已有邮箱时初始未授权 → 弹窗处于「验证身份」步（authorizePhase 的输入条件）
        assertFalse("已有邮箱时初始不应已授权", vm.uiState.value.emailAuthorized)

        // 1) 授权步：发码到「当前信任邮箱」（不带 target_email）
        enqueue(200, codeJson("old@example.com"))
        vm.requestCode(null)
        awaitUntil("授权码应发出") { vm.uiState.value.codeSentTo != null }

        // 2) 授权校验：PUT /settings 只带验证码 → 拿到修改权限
        enqueue(200, settingsJson("old@example.com"))
        vm.verifyEmailAuthorize("111111")
        awaitUntil("旧邮箱验证通过 → emailAuthorized") { vm.uiState.value.emailAuthorized }
        assertFalse("授权成功 != 保存完成", vm.uiState.value.emailChangeSuccess)

        // 3) 新邮箱发码（带 target_email）
        enqueue(200, codeJson("new@example.com"))
        vm.requestCode("new@example.com")
        awaitUntil("新邮箱码应发出") { vm.uiState.value.codeSentTo == "new@example.com" }

        // 4) 保存：PUT /settings 带 trusted_email + 验证码
        enqueue(200, settingsJson("new@example.com"))
        vm.confirmEmailChange("new@example.com", "222222")
        awaitUntil("新邮箱验证 → 保存成功") { vm.uiState.value.emailChangeSuccess }
        assertEquals("new@example.com", vm.uiState.value.settings?.trustedEmail)

        // ── 逐请求校验 HTTP 契约（按到达顺序） ──
        val init = server.takeRequest()
        assertEquals("GET", init.method)
        assertEquals("/api/v1/settings", init.path)

        val authCode = server.takeRequest()
        assertEquals("/api/v1/settings/request-code", authCode.path)
        val authCodeBody = authCode.body.readUtf8()
        assertFalse("授权发码不得带 target_email（须发到当前信任邮箱，由后端决定）", authCodeBody.contains("target_email"))
        assertTrue(authCodeBody.contains("settings_change"))

        val authPut = server.takeRequest()
        assertEquals("PUT", authPut.method)
        assertEquals("/api/v1/settings", authPut.path)
        val authPutBody = authPut.body.readUtf8()
        assertTrue("授权步须带验证码", authPutBody.contains("verification_code"))
        assertFalse("授权步不得带 trusted_email（仅验身份，不改邮箱）", authPutBody.contains("trusted_email"))

        val newCode = server.takeRequest()
        assertEquals("/api/v1/settings/request-code", newCode.path)
        assertTrue("新邮箱发码须带 target_email", newCode.body.readUtf8().contains("\"target_email\":\"new@example.com\""))

        val savePut = server.takeRequest()
        assertEquals("PUT", savePut.method)
        val savePutBody = savePut.body.readUtf8()
        assertTrue(savePutBody.contains("\"trusted_email\":\"new@example.com\""))
        assertTrue(savePutBody.contains("verification_code"))
    }

    @Test
    fun `first-time setup is single step (only new-email code, no authorize)`() {
        val vm = startWith(null) // 尚未设置信任邮箱

        enqueue(200, codeJson("first@example.com"))
        vm.requestCode("first@example.com")
        awaitUntil("首设发码到新邮箱") { vm.uiState.value.codeSentTo == "first@example.com" }

        enqueue(200, settingsJson("first@example.com"))
        vm.confirmEmailChange("first@example.com", "333333")
        awaitUntil("首设保存成功") { vm.uiState.value.emailChangeSuccess }

        // 请求序列：init GET → request-code(带 target) → PUT(save)；无「授权 PUT」
        server.takeRequest() // init GET
        val code = server.takeRequest()
        assertEquals("/api/v1/settings/request-code", code.path)
        assertTrue(code.body.readUtf8().contains("\"target_email\":\"first@example.com\""))
        val put = server.takeRequest()
        assertEquals("PUT", put.method)
        assertTrue(put.body.readUtf8().contains("\"trusted_email\":\"first@example.com\""))
    }
}
