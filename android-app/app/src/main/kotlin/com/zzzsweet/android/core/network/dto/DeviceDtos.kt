package com.zzzsweet.android.core.network.dto

import com.google.gson.annotations.SerializedName

/** 卸载验证码校验请求 */
data class UninstallVerifyRequest(
    @SerializedName("code") val code: String,
)
