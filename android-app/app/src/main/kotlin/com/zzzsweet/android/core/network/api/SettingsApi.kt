package com.zzzsweet.android.core.network.api

import com.zzzsweet.android.core.network.dto.ApiResponse
import com.zzzsweet.android.core.network.dto.RequestCodeData
import com.zzzsweet.android.core.network.dto.RequestCodeRequest
import com.zzzsweet.android.core.network.dto.SettingsData
import com.zzzsweet.android.core.network.dto.SettingsUpdateRequest
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT

interface SettingsApi {

    @GET("settings")
    suspend fun get(): ApiResponse<SettingsData>

    @PUT("settings")
    suspend fun update(@Body body: SettingsUpdateRequest): ApiResponse<SettingsData>

    @POST("settings/request-code")
    suspend fun requestCode(@Body body: RequestCodeRequest): ApiResponse<RequestCodeData>
}
