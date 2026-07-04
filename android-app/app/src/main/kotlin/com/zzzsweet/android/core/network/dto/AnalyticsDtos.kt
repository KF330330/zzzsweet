package com.zzzsweet.android.core.network.dto

import com.google.gson.annotations.SerializedName

/** event_category 只能是 user_behavior / system_event / error_event（后端 Literal 校验，否则整批 422） */
data class AnalyticsEventDto(
    @SerializedName("event_name") val eventName: String,
    @SerializedName("event_category") val eventCategory: String = "user_behavior",
    @SerializedName("timestamp") val timestamp: String? = null,
    @SerializedName("device_id") val deviceId: String? = null,
    @SerializedName("device_type") val deviceType: String? = null,
    @SerializedName("app_version") val appVersion: String? = null,
    @SerializedName("properties") val properties: Map<String, Any?> = emptyMap(),
)

data class TrackEventsRequest(
    @SerializedName("events") val events: List<AnalyticsEventDto>,
)

data class EventsAcceptedData(
    @SerializedName("accepted") val accepted: Int? = null,
)
