package com.zzzsweet.android.core.network.api

import com.zzzsweet.android.core.network.dto.ApiResponse
import com.zzzsweet.android.core.network.dto.ForgotPasswordRequest
import com.zzzsweet.android.core.network.dto.LoginRequest
import com.zzzsweet.android.core.network.dto.MessageData
import com.zzzsweet.android.core.network.dto.RefreshTokenRequest
import com.zzzsweet.android.core.network.dto.RegisterRequest
import com.zzzsweet.android.core.network.dto.ResendVerifyRequest
import com.zzzsweet.android.core.network.dto.ResetPasswordRequest
import com.zzzsweet.android.core.network.dto.TokenData
import com.zzzsweet.android.core.network.dto.UserData
import com.zzzsweet.android.core.network.dto.VerifyEmailRequest
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface AuthApi {

    @POST("auth/register")
    suspend fun register(@Body body: RegisterRequest): ApiResponse<UserData>

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): ApiResponse<TokenData>

    @POST("auth/refresh")
    suspend fun refresh(@Body body: RefreshTokenRequest): ApiResponse<TokenData>

    @POST("auth/verify-email")
    suspend fun verifyEmail(@Body body: VerifyEmailRequest): ApiResponse<MessageData>

    @POST("auth/resend-verify")
    suspend fun resendVerify(@Body body: ResendVerifyRequest): ApiResponse<MessageData>

    @POST("auth/forgot-password")
    suspend fun forgotPassword(@Body body: ForgotPasswordRequest): ApiResponse<MessageData>

    @POST("auth/reset-password")
    suspend fun resetPassword(@Body body: ResetPasswordRequest): ApiResponse<MessageData>

    @GET("auth/me")
    suspend fun me(): ApiResponse<UserData>
}
