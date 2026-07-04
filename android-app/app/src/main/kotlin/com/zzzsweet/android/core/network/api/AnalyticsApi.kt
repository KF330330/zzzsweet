package com.zzzsweet.android.core.network.api

import com.zzzsweet.android.core.network.dto.ApiResponse
import com.zzzsweet.android.core.network.dto.EventsAcceptedData
import com.zzzsweet.android.core.network.dto.TrackEventsRequest
import retrofit2.http.Body
import retrofit2.http.POST

interface AnalyticsApi {

    @POST("analytics/events")
    suspend fun trackEvents(@Body body: TrackEventsRequest): ApiResponse<EventsAcceptedData>
}
