package com.zzzsweet.android.core.network

import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/** 给需要鉴权的请求注入 Bearer token */
@Singleton
class AuthInterceptor @Inject constructor(
    private val tokenStore: TokenStore,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val path = request.url.encodedPath

        // 无鉴权端点不加 header
        if (NO_AUTH_PATHS.any { path.endsWith(it) }) {
            return chain.proceed(request)
        }

        val tokens = tokenStore.get() ?: return chain.proceed(request)
        return chain.proceed(
            request.newBuilder()
                .header("Authorization", "Bearer ${tokens.accessToken}")
                .build()
        )
    }

    private companion object {
        val NO_AUTH_PATHS = listOf(
            "/auth/register",
            "/auth/login",
            "/auth/refresh",
            "/auth/forgot-password",
            "/auth/reset-password",
            "/auth/logout-challenge",
            "/auth/logout-verify",
        )
    }
}
