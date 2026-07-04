package com.zzzsweet.android.feature.auth

import com.zzzsweet.android.core.analytics.AnalyticsTracker
import com.zzzsweet.android.core.network.ApiResult
import com.zzzsweet.android.core.network.TokenStore
import com.zzzsweet.android.core.network.Tokens
import com.zzzsweet.android.core.network.api.AuthApi
import com.zzzsweet.android.core.network.dto.ForgotPasswordRequest
import com.zzzsweet.android.core.network.dto.LoginRequest
import com.zzzsweet.android.core.network.dto.RegisterRequest
import com.zzzsweet.android.core.network.dto.ResendVerifyRequest
import com.zzzsweet.android.core.network.dto.ResetPasswordRequest
import com.zzzsweet.android.core.network.dto.UserData
import com.zzzsweet.android.core.network.dto.VerifyEmailRequest
import com.zzzsweet.android.core.network.safeApiCall
import com.zzzsweet.android.core.storage.SettingsStore
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val authApi: AuthApi,
    private val tokenStore: TokenStore,
    private val settingsStore: SettingsStore,
    private val analyticsTracker: AnalyticsTracker,
) {

    fun isLoggedIn(): Boolean = tokenStore.isLoggedIn()

    suspend fun register(email: String, password: String): ApiResult<UserData> =
        safeApiCall {
            val resp = authApi.register(RegisterRequest(email, password))
            resp.data ?: error(resp.error ?: "注册失败")
        }

    suspend fun login(email: String, password: String): ApiResult<Unit> =
        safeApiCall {
            val resp = authApi.login(LoginRequest(email, password))
            val data = resp.data ?: error(resp.error ?: "登录失败")
            tokenStore.save(
                Tokens(
                    accessToken = data.accessToken,
                    refreshToken = data.refreshToken,
                    expiresAt = System.currentTimeMillis() + data.expiresIn * 1000,
                )
            )
            analyticsTracker.track("app.active", props = mapOf("trigger" to "login"))
        }

    suspend fun verifyEmail(code: String): ApiResult<Unit> =
        safeApiCall {
            authApi.verifyEmail(VerifyEmailRequest(code))
            Unit
        }

    suspend fun resendVerify(email: String): ApiResult<Unit> =
        safeApiCall {
            authApi.resendVerify(ResendVerifyRequest(email))
            Unit
        }

    suspend fun forgotPassword(email: String): ApiResult<Unit> =
        safeApiCall {
            authApi.forgotPassword(ForgotPasswordRequest(email))
            Unit
        }

    suspend fun resetPassword(email: String, code: String, newPassword: String): ApiResult<Unit> =
        safeApiCall {
            authApi.resetPassword(ResetPasswordRequest(email, code, newPassword))
            Unit
        }

    suspend fun me(): ApiResult<UserData> =
        safeApiCall {
            val resp = authApi.me()
            resp.data ?: error(resp.error ?: "获取用户信息失败")
        }

    suspend fun logout() {
        tokenStore.clear()
        settingsStore.clear()
    }
}
