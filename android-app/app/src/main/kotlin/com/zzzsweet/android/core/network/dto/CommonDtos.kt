package com.zzzsweet.android.core.network.dto

import com.google.gson.annotations.SerializedName

/**
 * 后端统一响应包裹：{"success": bool, "data": ..., "error": ..., "timestamp": ...}
 * 注意：HTTPException 错误（4xx/5xx）返回的是 {"detail": "..."}，不走此结构。
 */
data class ApiResponse<T>(
    @SerializedName("success") val success: Boolean = true,
    @SerializedName("data") val data: T? = null,
    @SerializedName("error") val error: String? = null,
)

/** FastAPI HTTPException 错误体 */
data class ApiErrorBody(
    @SerializedName("detail") val detail: String? = null,
)

data class MessageData(
    @SerializedName("message") val message: String? = null,
)
