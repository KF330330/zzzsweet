package com.zzzsweet.android.core.network.api

import com.zzzsweet.android.core.network.dto.ApiResponse
import com.zzzsweet.android.core.network.dto.DiaryCreateRequest
import com.zzzsweet.android.core.network.dto.DiaryData
import com.zzzsweet.android.core.network.dto.DiaryUpdateRequest
import com.zzzsweet.android.core.network.dto.MessageData
import com.zzzsweet.android.core.network.dto.UploadImageData
import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path

interface DiaryApi {

    @GET("diaries")
    suspend fun list(): ApiResponse<List<DiaryData>>

    @Multipart
    @POST("diaries/images")
    suspend fun uploadImage(@Part file: MultipartBody.Part): ApiResponse<UploadImageData>

    @GET("diaries/{id}")
    suspend fun get(@Path("id") id: String): ApiResponse<DiaryData>

    @POST("diaries")
    suspend fun create(@Body body: DiaryCreateRequest): ApiResponse<DiaryData>

    @PUT("diaries/{id}")
    suspend fun update(@Path("id") id: String, @Body body: DiaryUpdateRequest): ApiResponse<DiaryData>

    @DELETE("diaries/{id}")
    suspend fun delete(@Path("id") id: String): ApiResponse<MessageData>
}
