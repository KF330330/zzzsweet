package com.zzzsweet.android.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zzzsweet.android.core.network.ApiResult
import com.zzzsweet.android.core.network.api.PasswordApi
import com.zzzsweet.android.core.network.dto.PasswordVerifyRequest
import com.zzzsweet.android.core.network.dto.SendPasswordRequest
import com.zzzsweet.android.core.network.safeApiCall
import com.zzzsweet.android.core.storage.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LogoutUiState(
    val codeSending: Boolean = false,
    /** 验证码已发送到的（信任）邮箱；非空表示进入「输入验证码」阶段 */
    val codeSentTo: String? = null,
    val verifying: Boolean = false,
    val error: String? = null,
    /** 后端防暴力锁定剩余秒数（连错 5 次后 30 秒） */
    val blockedSeconds: Int = 0,
    /** 校验通过、已清本地登录态：Screen 据此导航回登录页 */
    val done: Boolean = false,
)

/**
 * 退出登录守卫（与 Mac 版一致）：开启锁保护时退出登录需信任人邮箱验证码，
 * 否则用户登出→重新注册即可绕过锁定。复用每日密码通道（purpose=exit 发「退出授权码」）。
 */
@HiltViewModel
class LogoutViewModel @Inject constructor(
    private val passwordApi: PasswordApi,
    private val authRepository: AuthRepository,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LogoutUiState())
    val uiState: StateFlow<LogoutUiState> = _uiState.asStateFlow()

    private var blockedJob: Job? = null

    /** 申请退出授权码（发到信任邮箱）。purpose=exit → 后端邮件文案为「退出授权码」 */
    fun requestCode() {
        _uiState.update { it.copy(codeSending = true, error = null) }
        viewModelScope.launch {
            val email = runCatching { settingsStore.current().trustedEmail }.getOrNull()
            when (val r = safeApiCall { passwordApi.send(SendPasswordRequest(purpose = "exit")) }) {
                is ApiResult.Success ->
                    if (r.data.data?.success == true) {
                        _uiState.update { it.copy(codeSending = false, codeSentTo = email ?: "信任邮箱") }
                    } else {
                        _uiState.update {
                            it.copy(codeSending = false, error = r.data.data?.message ?: "验证码发送失败，请稍后重试")
                        }
                    }
                is ApiResult.Error -> _uiState.update { it.copy(codeSending = false, error = r.message) }
            }
        }
    }

    /** 校验授权码：通过则清本地登录态（同 AuthRepository.logout）。语义同锁屏解锁，错误/锁定一致处理。 */
    fun verify(code: String) {
        if (_uiState.value.blockedSeconds > 0) return
        _uiState.update { it.copy(verifying = true, error = null) }
        viewModelScope.launch {
            when (val result = safeApiCall { passwordApi.verify(PasswordVerifyRequest(code)) }) {
                is ApiResult.Success -> {
                    val data = result.data.data
                    when {
                        data == null ->
                            _uiState.update { it.copy(verifying = false, error = "验证失败，请重试") }
                        data.success -> {
                            authRepository.logout()
                            _uiState.update { it.copy(verifying = false, done = true) }
                        }
                        data.isLocked -> {
                            _uiState.update { it.copy(verifying = false, blockedSeconds = data.remainingSeconds) }
                            startBlockedCountdown(data.remainingSeconds)
                        }
                        else -> _uiState.update {
                            it.copy(verifying = false, error = data.message ?: "验证码错误（已错 ${data.failedAttempts} 次）")
                        }
                    }
                }
                is ApiResult.Error -> _uiState.update { it.copy(verifying = false, error = result.message) }
            }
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
}
