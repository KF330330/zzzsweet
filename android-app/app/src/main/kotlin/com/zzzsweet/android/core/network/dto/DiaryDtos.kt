package com.zzzsweet.android.core.network.dto

import com.google.gson.annotations.SerializedName

data class DiaryCreateRequest(
    @SerializedName("title") val title: String,
    @SerializedName("content") val content: String = "",
    @SerializedName("images") val images: List<String> = emptyList(),
)

data class DiaryUpdateRequest(
    @SerializedName("title") val title: String? = null,
    @SerializedName("content") val content: String? = null,
    @SerializedName("images") val images: List<String>? = null,
)

data class DiaryData(
    @SerializedName("id") val id: String,
    @SerializedName("title") val title: String,
    @SerializedName("content") val content: String? = null,
    // 可空：Gson 不应用 Kotlin 默认值，后端旧日记（无 images 字段或为 null）会被反序列化成 null，
    // 不能声明成非空 List 否则对其调 firstOrNull() 等扩展会抛 NPE（列表渲染崩溃，BUG-20260616）
    @SerializedName("images") val images: List<String>? = null,
    @SerializedName("created_at") val createdAt: String,
    @SerializedName("updated_at") val updatedAt: String,
)

/** POST /diaries/images 上传返回 */
data class UploadImageData(
    @SerializedName("url") val url: String,
)
