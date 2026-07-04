package com.zzzsweet.android.feature.lock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zzzsweet.android.core.analytics.AnalyticsTracker
import com.zzzsweet.android.core.network.ApiResult
import com.zzzsweet.android.core.network.api.DiaryApi
import com.zzzsweet.android.core.network.api.PasswordApi
import com.zzzsweet.android.core.network.dto.DiaryCreateRequest
import com.zzzsweet.android.core.network.dto.PasswordVerifyRequest
import com.zzzsweet.android.core.network.safeApiCall
import com.zzzsweet.android.core.storage.SettingsStore
import com.zzzsweet.android.feature.diary.DiaryImageUpload
import com.zzzsweet.android.lockcore.LockScheduleCalculator
import com.zzzsweet.android.lockcore.LockStateManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class LockUiState(
    /** 当前输入的密码（最多 6 位） */
    val input: String = "",
    val verifying: Boolean = false,
    val error: String? = null,
    /** 输错触发摇晃动画的信号（递增计数） */
    val shakeSignal: Int = 0,
    /** 后端防暴力锁定剩余秒数 */
    val blockedSeconds: Int = 0,
    /** 验证成功 → 显示延迟选择 */
    val verified: Boolean = false,
    /** 距离本时段结束的分钟数（决定延迟选项是否显示） */
    val minutesToPeriodEnd: Long = Long.MAX_VALUE,
    /** 重发冷却剩余秒数 */
    val resendCooldown: Int = 0,
    /** 重发已用次数/上限 */
    val resendUsed: Int = 0,
    val resendLimit: Int = 8,
    val resendLimitReached: Boolean = false,
    val resendMessage: String? = null,
    /** 解锁完成（带延迟分钟数，0 = 不延迟） */
    val unlocked: Boolean = false,
    /** 日记保存状态 */
    val diarySaving: Boolean = false,
    val diarySaved: Boolean = false,
    /** 日记照片（锁屏期间拍照加到日记） */
    val diaryImages: List<String> = emptyList(),
    val diaryUploading: Boolean = false,
)

@HiltViewModel
class LockViewModel @Inject constructor(
    private val passwordApi: PasswordApi,
    private val diaryApi: DiaryApi,
    private val lockStateManager: LockStateManager,
    private val settingsStore: SettingsStore,
    private val analyticsTracker: AnalyticsTracker,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LockUiState())
    val uiState: StateFlow<LockUiState> = _uiState.asStateFlow()

    private var cooldownJob: Job? = null
    private var blockedJob: Job? = null

    /** 图片压缩所在调度器（默认后台 IO；单测注入测试调度器，使 advanceUntilIdle 可推进） */
    internal var ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    /** 本时段精确结束时刻（epoch millis）；不在区间时为 null。延迟解锁封顶用，避免溢出下一时段 */
    private var periodEndMillis: Long? = null

    val isTestMode: Boolean get() = lockStateManager.isTestMode

    init {
        viewModelScope.launch {
            val settings = settingsStore.current()
            val now = System.currentTimeMillis()
            if (LockScheduleCalculator.isInPeriod(now, settings.lockStartTime, settings.lockEndTime)) {
                periodEndMillis = LockScheduleCalculator.currentPeriodEnd(
                    now, settings.lockStartTime, settings.lockEndTime
                )
                val minutes = LockScheduleCalculator.minutesUntilPeriodEnd(
                    now, settings.lockStartTime, settings.lockEndTime
                )
                _uiState.update { it.copy(minutesToPeriodEnd = minutes) }
            } else {
                periodEndMillis = null
                _uiState.update { it.copy(minutesToPeriodEnd = 0L) }
            }
        }
    }

    fun onDigit(digit: Char) {
        val state = _uiState.value
        if (state.verifying || state.blockedSeconds > 0 || state.input.length >= 6) return
        val newInput = state.input + digit
        _uiState.update { it.copy(input = newInput, error = null) }
        if (newInput.length == 6) verify(newInput)
    }

    fun onDelete() {
        _uiState.update {
            if (it.input.isEmpty()) it else it.copy(input = it.input.dropLast(1), error = null)
        }
    }

    private fun verify(password: String) {
        _uiState.update { it.copy(verifying = true, error = null) }
        viewModelScope.launch {
            when (val result = safeApiCall { passwordApi.verify(PasswordVerifyRequest(password)) }) {
                is ApiResult.Success -> {
                    val data = result.data.data
                    when {
                        data == null ->
                            failVerify("验证失败，请重试")
                        data.success -> {
                            _uiState.update { it.copy(verifying = false, verified = true) }
                            analyticsTracker.track("lock.unlock_success", props = mapOf("method" to "api"))
                        }
                        data.isLocked -> {
                            _uiState.update {
                                it.copy(verifying = false, input = "", blockedSeconds = data.remainingSeconds)
                            }
                            startBlockedCountdown(data.remainingSeconds)
                        }
                        else ->
                            failVerify(data.message ?: "密码错误（已错 ${data.failedAttempts} 次）")
                    }
                }
                is ApiResult.Error -> failVerify(result.message)
            }
        }
    }

    private fun failVerify(message: String) {
        _uiState.update {
            it.copy(verifying = false, input = "", error = message, shakeSignal = it.shakeSignal + 1)
        }
    }

    private fun startBlockedCountdown(seconds: Int) {
        blockedJob?.cancel()
        blockedJob = viewModelScope.launch {
            var remaining = seconds
            while (remaining > 0) {
                delay(1_000)
                remaining--
                _uiState.update { it.copy(blockedSeconds = remaining) }
            }
        }
    }

    fun resend() {
        val state = _uiState.value
        if (state.resendCooldown > 0 || state.resendLimitReached) return
        analyticsTracker.track("password.resend_clicked")
        viewModelScope.launch {
            when (val result = safeApiCall { passwordApi.resend() }) {
                is ApiResult.Success -> {
                    val data = result.data.data
                    when {
                        data == null -> _uiState.update { it.copy(resendMessage = "重发失败，请重试") }
                        data.limitReached -> _uiState.update {
                            it.copy(
                                resendLimitReached = true,
                                resendUsed = data.resendUsed ?: it.resendUsed,
                                resendLimit = data.resendLimit ?: it.resendLimit,
                                resendMessage = data.message,
                            )
                        }
                        data.cooldownRemainingSeconds != null -> {
                            _uiState.update { it.copy(resendMessage = data.message) }
                            startResendCooldown(data.cooldownRemainingSeconds)
                        }
                        data.success -> {
                            _uiState.update {
                                it.copy(
                                    resendUsed = data.resendUsed ?: (it.resendUsed + 1),
                                    resendLimit = data.resendLimit ?: it.resendLimit,
                                    resendMessage = "新密码已发送，之前的密码已失效",
                                )
                            }
                            startResendCooldown(60)
                        }
                        else -> _uiState.update { it.copy(resendMessage = data.message ?: "重发失败") }
                    }
                }
                is ApiResult.Error ->
                    _uiState.update { it.copy(resendMessage = result.message) }
            }
        }
    }

    private fun startResendCooldown(seconds: Int) {
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            var remaining = seconds
            _uiState.update { it.copy(resendCooldown = remaining) }
            while (remaining > 0) {
                delay(1_000)
                remaining--
                _uiState.update { it.copy(resendCooldown = remaining) }
            }
        }
    }

    /**
     * 延迟选择完成。延迟截止时间一律**封顶到本时段精确结束**（periodEndMillis，由 init 算好），
     * 绝不溢出到下一时段——否则下一时段会被调度器 isInDelayPeriod 短路而不锁/晚锁。
     * - delayMinutes>0：延迟该分钟数，但不超过本时段结束；到点重新锁屏。
     * - delayMinutes==0（"不用了，直接解锁"）：结束本次锁屏时段——延迟设到本时段精确结束，
     *   时段内不再重锁（watchdog 经 isInDelayPeriod 短路）；到结束点 delay 与区间同时失效，
     *   无尾缝、不溢出；下一时段 delayEndTime 已过期自动清除，照常锁。
     */
    fun confirmUnlock(delayMinutes: Int) {
        val now = System.currentTimeMillis()
        val periodEnd = periodEndMillis
        // periodEnd 为 null 时一律不写延迟：理论上不可达（confirmUnlock 经 verified 网络门控触发、
        // init 的本地快照早已就绪；不在区间时 DelaySelector 也不渲染 N 分钟选项），此处兜底杜绝任何
        // 无封顶的延迟值写出——交由调度器按 isInPeriod 判定。
        if (delayMinutes > 0 && periodEnd != null) {
            // 封顶到本时段精确结束，绝不溢出下一时段
            lockStateManager.setDelay(minOf(now + delayMinutes * 60_000L, periodEnd))
        } else if (periodEnd != null && periodEnd > now) {
            // "不用了，直接解锁" = 结束本时段：延迟到精确结束（不溢出、无尾缝）
            lockStateManager.setDelay(periodEnd)
        }
        _uiState.update { it.copy(unlocked = true) }
    }

    fun saveDiary(content: String) {
        val images = _uiState.value.diaryImages
        // 允许纯文字、纯照片、或图文都有；全空才拦
        if (content.isBlank() && images.isEmpty()) return
        _uiState.update { it.copy(diarySaving = true, diarySaved = false) }
        viewModelScope.launch {
            val title = "睡前随记 " + java.text.SimpleDateFormat(
                "yyyy-MM-dd HH:mm", java.util.Locale.getDefault()
            ).format(java.util.Date())
            when (
                safeApiCall {
                    diaryApi.create(DiaryCreateRequest(title = title, content = content, images = images))
                }
            ) {
                is ApiResult.Success -> {
                    _uiState.update { it.copy(diarySaving = false, diarySaved = true) }
                    analyticsTracker.track("diary.saved", props = mapOf("from" to "lock_screen"))
                }
                is ApiResult.Error ->
                    _uiState.update { it.copy(diarySaving = false) }
            }
        }
    }

    /** 锁屏日记拍照/选图上传，成功追加到 diaryImages */
    fun uploadDiaryImage(file: File) {
        _uiState.update { it.copy(diaryUploading = true) }
        viewModelScope.launch {
            val toUpload = withContext(ioDispatcher) { DiaryImageUpload.compressForUpload(file) }
            when (val r = DiaryImageUpload.upload(diaryApi, toUpload)) {
                is ApiResult.Success ->
                    _uiState.update { it.copy(diaryUploading = false, diaryImages = it.diaryImages + r.data) }
                is ApiResult.Error ->
                    _uiState.update { it.copy(diaryUploading = false) }
            }
        }
    }

    fun removeDiaryImage(url: String) {
        _uiState.update { it.copy(diaryImages = it.diaryImages - url) }
    }

    fun consumeDiarySaved() {
        _uiState.update { it.copy(diarySaved = false, diaryImages = emptyList()) }
    }
}
