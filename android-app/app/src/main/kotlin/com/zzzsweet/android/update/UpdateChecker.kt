package com.zzzsweet.android.update

import android.util.Log
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.zzzsweet.android.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

data class VersionInfo(
    @SerializedName("version") val version: String? = null,
    @SerializedName("android") val android: AndroidVersion? = null,
) {
    data class AndroidVersion(
        @SerializedName("versionCode") val versionCode: Int = 0,
        @SerializedName("versionName") val versionName: String? = null,
        @SerializedName("downloadUrl") val downloadUrl: String? = null,
    )
}

/** 启动时检查 https://zzzsweet.com/version.json，versionCode 更高则提示更新 */
@Singleton
class UpdateChecker @Inject constructor(
    private val gson: Gson,
) {

    private val client = OkHttpClient()

    /** 有新版本时返回版本信息，否则 null */
    suspend fun check(): VersionInfo.AndroidVersion? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(VERSION_URL).build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val info = gson.fromJson(resp.body?.string(), VersionInfo::class.java)
                val android = info?.android ?: return@withContext null
                if (android.versionCode > BuildConfig.VERSION_CODE) android else null
            }
        }.onFailure {
            Log.w("ZzzSweet", "[UpdateChecker] check failed: $it")
        }.getOrNull()
    }

    private companion object {
        const val VERSION_URL = "https://zzzsweet.com/version.json"
    }
}
