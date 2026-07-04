package com.zzzsweet.android.core.network

import com.google.gson.Gson
import com.zzzsweet.android.core.network.dto.ApiErrorBody
import retrofit2.HttpException
import java.io.IOException

sealed class ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>()
    data class Error(val message: String, val httpCode: Int? = null) : ApiResult<Nothing>()

    val isSuccess: Boolean get() = this is Success
    fun getOrNull(): T? = (this as? Success)?.data
    fun errorOrNull(): String? = (this as? Error)?.message
}

private val gson = Gson()

/**
 * 统一包装 API 调用：
 * - HTTPException（4xx/5xx）→ 解析 {"detail": "..."} 取后端给的中文文案
 * - 网络异常 → 通用提示
 */
suspend fun <T> safeApiCall(block: suspend () -> T): ApiResult<T> {
    return try {
        ApiResult.Success(block())
    } catch (e: HttpException) {
        val detail = try {
            e.response()?.errorBody()?.string()
                ?.let { gson.fromJson(it, ApiErrorBody::class.java)?.detail }
        } catch (_: Exception) {
            null
        }
        ApiResult.Error(detail ?: "请求失败 (${e.code()})", e.code())
    } catch (e: IOException) {
        ApiResult.Error("网络连接失败，请检查网络")
    } catch (e: Exception) {
        ApiResult.Error(e.message ?: "未知错误")
    }
}
