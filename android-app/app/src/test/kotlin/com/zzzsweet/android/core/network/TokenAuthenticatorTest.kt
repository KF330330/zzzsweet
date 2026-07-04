package com.zzzsweet.android.core.network

import com.google.gson.Gson
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
import io.mockk.verify
import okhttp3.Protocol
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.Request
import okhttp3.Response
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * TokenAuthenticator 401 自动刷新测试（MockWebServer 扮演 /auth/refresh 端点）。
 * 对应 02 卷 AND-AUTH token 刷新项。
 */
class TokenAuthenticatorTest {

    private lateinit var server: MockWebServer
    private lateinit var tokenStore: TokenStore
    private lateinit var authenticator: TokenAuthenticator

    private val oldTokens = Tokens("old-access", "old-refresh", 0L)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        tokenStore = mockk()
        authenticator = TokenAuthenticator(tokenStore, Gson()).apply {
            baseUrlOverride = server.url("/api/v1/").toString()
        }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun unauthorizedResponse(path: String, prior: Boolean = false): Response {
        val request = Request.Builder().url(server.url(path)).build()
        val builder = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
        if (prior) {
            builder.priorResponse(
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(401)
                    .message("Unauthorized")
                    .build()
            )
        }
        return builder.build()
    }

    private fun enqueueRefreshSuccess(access: String = "new-access", refresh: String = "new-refresh") {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"success": true, "data": {"access_token": "$access", "refresh_token": "$refresh", "token_type": "bearer", "expires_in": 3600}}"""
            )
        )
    }

    @Test
    fun `refresh endpoint itself 401 returns null`() {
        assertNull(authenticator.authenticate(null, unauthorizedResponse("/api/v1/auth/refresh")))
    }

    @Test
    fun `already retried request returns null`() {
        assertNull(authenticator.authenticate(null, unauthorizedResponse("/api/v1/password/status", prior = true)))
    }

    @Test
    fun `no stored token returns null`() {
        every { tokenStore.get() } returns null
        assertNull(authenticator.authenticate(null, unauthorizedResponse("/api/v1/password/status")))
    }

    @Test
    fun `successful refresh retries request with new bearer and saves tokens`() {
        every { tokenStore.get() } returns oldTokens
        every { tokenStore.save(any()) } just Runs
        enqueueRefreshSuccess()

        val newRequest = authenticator.authenticate(null, unauthorizedResponse("/api/v1/password/status"))

        assertEquals("Bearer new-access", newRequest?.header("Authorization"))
        verify {
            tokenStore.save(
                match { it.accessToken == "new-access" && it.refreshToken == "new-refresh" }
            )
        }
        val recorded = server.takeRequest()
        assertEquals("/api/v1/auth/refresh", recorded.path)
    }

    @Test
    fun `another thread already refreshed - reuse without calling server`() {
        val refreshed = Tokens("fresh-access", "fresh-refresh", 0L)
        every { tokenStore.get() } returns oldTokens andThen refreshed

        val newRequest = authenticator.authenticate(null, unauthorizedResponse("/api/v1/password/status"))

        assertEquals("Bearer fresh-access", newRequest?.header("Authorization"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `refresh failure clears login state and returns null`() {
        every { tokenStore.get() } returns oldTokens
        every { tokenStore.clear() } just Runs
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"detail": "invalid refresh token"}"""))

        assertNull(authenticator.authenticate(null, unauthorizedResponse("/api/v1/password/status")))
        verify { tokenStore.clear() }
    }
}
