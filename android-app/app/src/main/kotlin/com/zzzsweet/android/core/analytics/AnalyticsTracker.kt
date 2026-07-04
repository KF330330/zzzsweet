package com.zzzsweet.android.core.analytics

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import android.util.Log
import com.zzzsweet.android.BuildConfig
import com.zzzsweet.android.core.network.TokenStore
import com.zzzsweet.android.core.network.api.AnalyticsApi
import com.zzzsweet.android.core.network.dto.AnalyticsEventDto
import com.zzzsweet.android.core.network.dto.TrackEventsRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 事件上报，唯一埋点入口（fire-and-forget）。
 * 埋点绝不允许影响主流程：未登录直接丢弃，网络/服务端错误全部吞掉。
 */
@Singleton
class AnalyticsTracker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: AnalyticsApi,
    private val tokenStore: TokenStore,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val deviceId: String? by lazy { resolveDeviceId() }

    @SuppressLint("HardwareIds")
    private fun resolveDeviceId(): String? =
        runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()

    fun track(
        name: String,
        category: String = "user_behavior",
        props: Map<String, Any?> = emptyMap(),
    ) {
        if (!tokenStore.isLoggedIn()) return
        scope.launch {
            runCatching {
                api.trackEvents(
                    TrackEventsRequest(
                        listOf(
                            AnalyticsEventDto(
                                eventName = name,
                                eventCategory = category,
                                timestamp = isoNowUtc(),
                                deviceId = deviceId,
                                deviceType = "android",
                                appVersion = BuildConfig.VERSION_NAME,
                                properties = props,
                            )
                        )
                    )
                )
            }.onFailure { Log.d(TAG, "track $name failed: $it") }
        }
    }

    /** 后端用 datetime.fromisoformat 解析；勿用 Instant.toString()（可能带纳秒 9 位导致解析失败） */
    private fun isoNowUtc(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

    private companion object {
        const val TAG = "ZzzSweet"
    }
}
