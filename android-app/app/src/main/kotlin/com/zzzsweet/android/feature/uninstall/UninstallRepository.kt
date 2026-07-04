package com.zzzsweet.android.feature.uninstall

import com.zzzsweet.android.core.network.ApiResult
import com.zzzsweet.android.core.network.api.DeviceApi
import com.zzzsweet.android.core.network.dto.UninstallVerifyRequest
import com.zzzsweet.android.core.network.safeApiCall
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UninstallRepository @Inject constructor(
    private val deviceApi: DeviceApi,
) {

    /** 申请卸载授权码 → 返回发送到的（信任）邮箱 */
    suspend fun requestCode(): ApiResult<String?> =
        safeApiCall {
            val resp = deviceApi.requestUninstallCode()
            resp.data?.sentTo
        }

    /** 校验授权码：成功返回 Success(Unit)，错误/过期由后端 400 → safeApiCall 转 Error */
    suspend fun verify(code: String): ApiResult<Unit> =
        safeApiCall {
            deviceApi.verifyUninstall(UninstallVerifyRequest(code))
            Unit
        }
}
