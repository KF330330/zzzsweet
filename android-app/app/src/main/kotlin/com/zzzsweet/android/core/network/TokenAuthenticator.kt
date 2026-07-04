package com.zzzsweet.android.core.network

import com.google.gson.Gson
import com.zzzsweet.android.BuildConfig
import com.zzzsweet.android.core.network.dto.ApiResponse
import com.zzzsweet.android.core.network.dto.TokenData
import com.google.gson.reflect.TypeToken
import okhttp3.Authenticator
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 401 时自动用 refresh_token 换新 token 并重试原请求。
 * 用独立的裸 OkHttpClient 调 /auth/refresh，避免与主 client 形成依赖环。
 * synchronized 防止并发请求同时刷新。
 */
@Singleton
class TokenAuthenticator @Inject constructor(
    private val tokenStore: TokenStore,
    private val gson: Gson,
) : Authenticator {

    private val refreshClient = OkHttpClient()

    /** 仅测试用：MockWebServer 需要把 refresh 请求指到本地端口；生产始终为 null */
    @androidx.annotation.VisibleForTesting
    internal var baseUrlOverride: String? = null

    override fun authenticate(route: Route?, response: Response): Request? {
        // 刷新接口本身 401，或已重试过 → 放弃，避免死循环
        if (response.request.url.encodedPath.endsWith("/auth/refresh")) return null
        if (response.priorResponse != null) return null

        val current = tokenStore.get() ?: return null

        synchronized(this) {
            // 别的线程可能已经刷新过了
            val latest = tokenStore.get() ?: return null
            if (latest.accessToken != current.accessToken) {
                return response.request.newBuilder()
                    .header("Authorization", "Bearer ${latest.accessToken}")
                    .build()
            }

            val refreshed = doRefresh(latest.refreshToken) ?: run {
                // refresh token 也失效：清空登录态
                tokenStore.clear()
                return null
            }
            tokenStore.save(refreshed)
            return response.request.newBuilder()
                .header("Authorization", "Bearer ${refreshed.accessToken}")
                .build()
        }
    }

    private fun doRefresh(refreshToken: String): Tokens? {
        return try {
            val body = gson.toJson(mapOf("refresh_token" to refreshToken))
                .toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url("${baseUrlOverride ?: BuildConfig.API_BASE_URL}auth/refresh")
                .post(body)
                .build()
            refreshClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val type = object : TypeToken<ApiResponse<TokenData>>() {}.type
                val parsed: ApiResponse<TokenData> = gson.fromJson(resp.body?.string(), type)
                val data = parsed.data ?: return null
                Tokens(
                    accessToken = data.accessToken,
                    refreshToken = data.refreshToken,
                    expiresAt = System.currentTimeMillis() + data.expiresIn * 1000,
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}
