package com.zzzsweet.android.core.network

import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

/**
 * safeApiCall 错误解析测试：后端 HTTPException {"detail": "..."} → 中文文案。
 * 对应 02 卷各 [unit] 错误提示项。
 */
class SafeApiCallTest {

    private fun httpException(code: Int, body: String): HttpException {
        val errorBody = body.toResponseBody("application/json".toMediaType())
        return HttpException(Response.error<Any>(code, errorBody))
    }

    @Test
    fun `success path wraps value`() = runTest {
        val result = safeApiCall { "ok" }
        assertTrue(result.isSuccess)
        assertEquals("ok", result.getOrNull())
    }

    @Test
    fun `http error with detail returns backend message`() = runTest {
        val result = safeApiCall<Any> {
            throw httpException(429, """{"detail": "重发过于频繁，请稍后再试"}""")
        }
        val error = result as ApiResult.Error
        assertEquals("重发过于频繁，请稍后再试", error.message)
        assertEquals(429, error.httpCode)
    }

    @Test
    fun `http error with non-json body falls back to code message`() = runTest {
        val result = safeApiCall<Any> {
            throw httpException(500, "<html>Internal Server Error</html>")
        }
        val error = result as ApiResult.Error
        assertEquals("请求失败 (500)", error.message)
        assertEquals(500, error.httpCode)
    }

    @Test
    fun `io exception returns network hint`() = runTest {
        val result = safeApiCall<Any> { throw IOException("timeout") }
        assertEquals("网络连接失败，请检查网络", (result as ApiResult.Error).message)
    }

    @Test
    fun `unknown exception returns its message`() = runTest {
        val result = safeApiCall<Any> { throw IllegalStateException("boom") }
        assertEquals("boom", (result as ApiResult.Error).message)
    }
}
