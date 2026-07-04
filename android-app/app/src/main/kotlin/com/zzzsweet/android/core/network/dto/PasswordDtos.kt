package com.zzzsweet.android.core.network.dto

import com.google.gson.annotations.SerializedName

data class PasswordVerifyRequest(
    @SerializedName("password") val password: String,
)

/** data 字段里的 success=true 表示密码正确 */
data class PasswordVerifyData(
    @SerializedName("success") val success: Boolean,
    @SerializedName("message") val message: String? = null,
    @SerializedName("failed_attempts") val failedAttempts: Int = 0,
    @SerializedName("is_locked") val isLocked: Boolean = false,
    @SerializedName("remaining_seconds") val remainingSeconds: Int = 0,
)

data class SendPasswordRequest(
    @SerializedName("purpose") val purpose: String = "lock",
)

data class SendPasswordData(
    @SerializedName("success") val success: Boolean,
    @SerializedName("message") val message: String? = null,
)

data class ResendPasswordData(
    @SerializedName("success") val success: Boolean,
    @SerializedName("message") val message: String? = null,
    @SerializedName("limit_reached") val limitReached: Boolean = false,
    @SerializedName("cooldown_remaining_seconds") val cooldownRemainingSeconds: Int? = null,
    @SerializedName("resend_used") val resendUsed: Int? = null,
    @SerializedName("resend_limit") val resendLimit: Int? = null,
)

data class PasswordStatusData(
    @SerializedName("date") val date: String,
    @SerializedName("is_sent") val isSent: Boolean,
    @SerializedName("sent_at") val sentAt: String? = null,
    @SerializedName("retry_count") val retryCount: Int = 0,
    @SerializedName("can_retry") val canRetry: Boolean = true,
)
