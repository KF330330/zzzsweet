package com.zzzsweet.android.core.network.api

import com.zzzsweet.android.core.network.dto.ApiResponse
import com.zzzsweet.android.core.network.dto.PasswordStatusData
import com.zzzsweet.android.core.network.dto.PasswordVerifyData
import com.zzzsweet.android.core.network.dto.PasswordVerifyRequest
import com.zzzsweet.android.core.network.dto.ResendPasswordData
import com.zzzsweet.android.core.network.dto.SendPasswordData
import com.zzzsweet.android.core.network.dto.SendPasswordRequest
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface PasswordApi {

    @GET("password/status")
    suspend fun status(): ApiResponse<PasswordStatusData>

    @POST("password/send")
    suspend fun send(@Body body: SendPasswordRequest = SendPasswordRequest()): ApiResponse<SendPasswordData>

    @POST("password/verify")
    suspend fun verify(@Body body: PasswordVerifyRequest): ApiResponse<PasswordVerifyData>

    @POST("password/resend")
    suspend fun resend(): ApiResponse<ResendPasswordData>
}
