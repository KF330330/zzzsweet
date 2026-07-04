package com.zzzsweet.android.feature.settings

import com.zzzsweet.android.core.network.ApiResult
import com.zzzsweet.android.core.network.api.SettingsApi
import com.zzzsweet.android.core.network.dto.RequestCodeRequest
import com.zzzsweet.android.core.network.dto.SettingsData
import com.zzzsweet.android.core.network.dto.SettingsUpdateRequest
import com.zzzsweet.android.core.network.safeApiCall
import com.zzzsweet.android.core.storage.LocalSettings
import com.zzzsweet.android.core.storage.SettingsStore
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepository @Inject constructor(
    private val settingsApi: SettingsApi,
    private val settingsStore: SettingsStore,
) {

    /** 从后端拉取设置并刷新本地缓存（调度器依赖该缓存） */
    suspend fun load(): ApiResult<SettingsData> {
        val result = safeApiCall {
            val resp = settingsApi.get()
            resp.data ?: error(resp.error ?: "获取设置失败")
        }
        result.getOrNull()?.let { cacheLocally(it) }
        return result
    }

    suspend fun update(request: SettingsUpdateRequest): ApiResult<SettingsData> {
        val result = safeApiCall {
            val resp = settingsApi.update(request)
            resp.data ?: error(resp.error ?: "更新设置失败")
        }
        result.getOrNull()?.let { cacheLocally(it) }
        return result
    }

    suspend fun requestCode(targetEmail: String? = null): ApiResult<String?> =
        safeApiCall {
            val resp = settingsApi.requestCode(RequestCodeRequest(targetEmail = targetEmail))
            resp.data?.sentTo
        }

    /**
     * 离线兜底：读本地设置缓存映射为 SettingsData（缓存无 motivationalQuotes，给空列表）。
     * 供 ViewModel 在 load() 网络失败时回落，避免主页卡在"加载中…"且开关被禁用。
     * 仅读不写，不影响 load()/update() 的"仅成功才写缓存"逻辑。
     */
    suspend fun cachedSettings(): SettingsData {
        val local = settingsStore.current()
        return SettingsData(
            lockStartTime = local.lockStartTime,
            lockEndTime = local.lockEndTime,
            enabled = local.enabled,
            trustedEmail = local.trustedEmail,
            timezone = local.timezone,
        )
    }

    private suspend fun cacheLocally(data: SettingsData) {
        settingsStore.save(
            LocalSettings(
                lockStartTime = data.lockStartTime,
                lockEndTime = data.lockEndTime,
                enabled = data.enabled,
                trustedEmail = data.trustedEmail,
                timezone = data.timezone,
            )
        )
    }
}
