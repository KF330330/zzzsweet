package com.zzzsweet.android.core.network.api

import com.zzzsweet.android.core.network.dto.ApiResponse
import com.zzzsweet.android.core.network.dto.MessageData
import com.zzzsweet.android.core.network.dto.RequestCodeData
import com.zzzsweet.android.core.network.dto.UninstallVerifyRequest
import retrofit2.http.Body
import retrofit2.http.POST

interface DeviceApi {

    /** 申请卸载授权码（后端发送到信任邮箱） */
    @POST("device/uninstall/request-code")
    suspend fun requestUninstallCode(): ApiResponse<RequestCodeData>

    /** 校验卸载授权码（错误/过期时后端返回 400，由 safeApiCall 转 Error） */
    @POST("device/uninstall/verify")
    suspend fun verifyUninstall(@Body body: UninstallVerifyRequest): ApiResponse<MessageData>
}
