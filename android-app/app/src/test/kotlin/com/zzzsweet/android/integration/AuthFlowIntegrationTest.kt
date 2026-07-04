package com.zzzsweet.android.integration

import com.google.gson.Gson
import com.zzzsweet.android.core.network.ApiResult
import com.zzzsweet.android.core.network.AuthInterceptor
import com.zzzsweet.android.core.network.TokenAuthenticator
import com.zzzsweet.android.core.network.TokenStore
import com.zzzsweet.android.core.network.Tokens
import com.zzzsweet.android.core.network.api.AuthApi
import com.zzzsweet.android.core.network.dto.LoginRequest
import com.zzzsweet.android.core.network.dto.RegisterRequest
import com.zzzsweet.android.core.network.safeApiCall
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * 认证全链路集成测试：真实 Retrofit + Gson + AuthInterceptor + TokenAuthenticator，
 * MockWebServer 扮演后端。不 mock repository/api，验证完整网络栈。
 * 对应 02 卷 AND-AUTH 的 [integ] 项。
 */
class AuthFlowIntegrationTest {

    private lateinit var server: MockWebServer
    private lateinit var tokenStore: TokenStore
    private lateinit var authApi: AuthApi

    /** 进程内有状态 TokenStore 替身（EncryptedSharedPreferences 无法在 JVM 上运行） */
    private var storedTokens: Tokens? = null

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        storedTokens = null
        tokenStore = mockk()
        every { tokenStore.get() } answers { storedTokens }
        every { tokenStore.save(any()) } answers { storedTokens = firstArg() }
        every { tokenStore.clear() } answers { storedTokens = null }
        every { tokenStore.isLoggedIn() } answers { storedTokens != null }

        val gson = Gson()
        val authenticator = TokenAuthenticator(tokenStore, gson).apply {
            baseUrlOverride = server.url("/api/v1/").toString()
        }
        val client = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(tokenStore))
            .authenticator(authenticator)
            .build()
        authApi = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(AuthApi::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun enqueueJson(code: Int, body: String) {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    // ── 注册 / 登录 ──

    @Test
    fun `register sends snake_case body without auth header and parses user`() = runTest {
        storedTokens = Tokens("should-not-be-sent", "r", 0)
        enqueueJson(
            200,
            """{"success": true, "data": {"id": "u1", "email": "a@b.com", "email_verified": false}}"""
        )

        val result = safeApiCall { authApi.register(RegisterRequest("a@b.com", "secret123")) }

        assertTrue(result.isSuccess)
        assertEquals("u1", result.getOrNull()?.data?.id)
        val recorded = server.takeRequest()
        assertEquals("/api/v1/auth/register", recorded.path)
        assertNull("注册是无鉴权端点，不应带 Authorization", recorded.getHeader("Authorization"))
        val body = recorded.body.readUtf8()
        assertTrue(body.contains("\"email\":\"a@b.com\""))
        assertTrue(body.contains("\"password\":\"secret123\""))
    }

    @Test
    fun `login parses snake_case token fields`() = runTest {
        enqueueJson(
            200,
            """{"success": true, "data": {"access_token": "acc-1", "refresh_token": "ref-1", "token_type": "bearer", "expires_in": 3600}}"""
        )

        val result = safeApiCall { authApi.login(LoginRequest("a@b.com", "secret123")) }

        val data = result.getOrNull()?.data
        assertEquals("acc-1", data?.accessToken)
        assertEquals("ref-1", data?.refreshToken)
        assertEquals(3600L, data?.expiresIn)
    }

    @Test
    fun `login failure surfaces backend detail message`() = runTest {
        enqueueJson(401, """{"detail": "邮箱或密码错误"}""")

        val result = safeApiCall { authApi.login(LoginRequest("a@b.com", "wrong")) }

        val error = result as ApiResult.Error
        assertEquals("邮箱或密码错误", error.message)
        assertEquals(401, error.httpCode)
    }

    // ── 鉴权请求 ──

    @Test
    fun `authorized request carries bearer token from store`() = runTest {
        storedTokens = Tokens("acc-1", "ref-1", 0)
        enqueueJson(
            200,
            """{"success": true, "data": {"id": "u1", "email": "a@b.com", "email_verified": true}}"""
        )

        safeApiCall { authApi.me() }

        assertEquals("Bearer acc-1", server.takeRequest().getHeader("Authorization"))
    }

    // ── 401 自动刷新（核心：token 过期不打断业务请求） ──

    @Test
    fun `401 triggers refresh and retries original request with new token`() = runTest {
        storedTokens = Tokens("expired", "ref-1", 0)
        enqueueJson(401, """{"detail": "token expired"}""")
        enqueueJson(
            200,
            """{"success": true, "data": {"access_token": "acc-2", "refresh_token": "ref-2", "token_type": "bearer", "expires_in": 3600}}"""
        )
        enqueueJson(
            200,
            """{"success": true, "data": {"id": "u1", "email": "a@b.com", "email_verified": true}}"""
        )

        val result = safeApiCall { authApi.me() }

        assertTrue("刷新后重试应成功", result.isSuccess)
        assertEquals("a@b.com", result.getOrNull()?.data?.email)
        // 请求序列：me(旧token,401) → auth/refresh → me(新token)
        assertEquals("Bearer expired", server.takeRequest().getHeader("Authorization"))
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
        assertEquals("Bearer acc-2", server.takeRequest().getHeader("Authorization"))
        // 新 token 已落库
        assertEquals("acc-2", storedTokens?.accessToken)
    }

    @Test
    fun `refresh token also expired clears login state`() = runTest {
        storedTokens = Tokens("expired", "expired-refresh", 0)
        enqueueJson(401, """{"detail": "token expired"}""")
        enqueueJson(401, """{"detail": "invalid refresh token"}""")

        val result = safeApiCall { authApi.me() }

        val error = result as ApiResult.Error
        assertEquals(401, error.httpCode)
        assertNull("refresh 失败应清空登录态", storedTokens)
    }

    @Test
    fun `request without stored token proceeds anonymously and fails with 401`() = runTest {
        enqueueJson(401, """{"detail": "Not authenticated"}""")

        val result = safeApiCall { authApi.me() }

        assertNull(server.takeRequest().getHeader("Authorization"))
        assertEquals("Not authenticated", (result as ApiResult.Error).message)
        // 无 token 时 authenticator 不发起 refresh
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `server unreachable maps to network error message`() = runTest {
        server.shutdown()

        val result = safeApiCall { authApi.login(LoginRequest("a@b.com", "x")) }

        assertEquals("网络连接失败，请检查网络", (result as ApiResult.Error).message)
    }
}
