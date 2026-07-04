package com.zzzsweet.android.core.network.dto

import com.google.gson.annotations.SerializedName

data class SettingsData(
    @SerializedName("lock_start_time") val lockStartTime: String,
    @SerializedName("lock_end_time") val lockEndTime: String,
    @SerializedName("enabled") val enabled: Boolean,
    @SerializedName("trusted_email") val trustedEmail: String? = null,
    @SerializedName("timezone") val timezone: String,
    @SerializedName("motivational_quotes") val motivationalQuotes: List<String> = emptyList(),
)

data class SettingsUpdateRequest(
    @SerializedName("lock_start_time") val lockStartTime: String? = null,
    @SerializedName("lock_end_time") val lockEndTime: String? = null,
    @SerializedName("enabled") val enabled: Boolean? = null,
    @SerializedName("trusted_email") val trustedEmail: String? = null,
    @SerializedName("timezone") val timezone: String? = null,
    @SerializedName("motivational_quotes") val motivationalQuotes: List<String>? = null,
    @SerializedName("verification_code") val verificationCode: String? = null,
)

data class RequestCodeRequest(
    @SerializedName("type") val type: String = "settings_change",
    @SerializedName("target_email") val targetEmail: String? = null,
)

data class RequestCodeData(
    @SerializedName("message") val message: String? = null,
    @SerializedName("sent_to") val sentTo: String? = null,
)
