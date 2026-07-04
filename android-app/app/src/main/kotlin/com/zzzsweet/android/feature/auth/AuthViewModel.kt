package com.zzzsweet.android.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zzzsweet.android.core.network.ApiResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val loading: Boolean = false,
    val error: String? = null,
    /** 注册成功后待验证的邮箱（进入验证码页） */
    val pendingVerifyEmail: String? = null,
    /** 登录成功 */
    val loggedIn: Boolean = false,
    /** 验证邮箱成功 */
    val emailVerified: Boolean = false,
    /** 忘记密码：验证码已发送 */
    val resetCodeSent: Boolean = false,
    /** 重置密码成功 */
    val passwordReset: Boolean = false,
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun isLoggedIn(): Boolean = authRepository.isLoggedIn()

    fun register(email: String, password: String) {
        if (email.isBlank() || password.length < 6) {
            _uiState.update { it.copy(error = "请输入邮箱和至少 6 位密码") }
            return
        }
        launchWithLoading {
            when (val result = authRepository.register(email, password)) {
                is ApiResult.Success -> {
                    // 注册成功后自动登录，再进入邮箱验证页
                    when (authRepository.login(email, password)) {
                        is ApiResult.Success ->
                            _uiState.update { it.copy(loading = false, pendingVerifyEmail = email) }
                        is ApiResult.Error ->
                            _uiState.update { it.copy(loading = false, pendingVerifyEmail = email) }
                    }
                }
                is ApiResult.Error ->
                    _uiState.update { it.copy(loading = false, error = result.message) }
            }
        }
    }

    fun login(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(error = "请输入邮箱和密码") }
            return
        }
        launchWithLoading {
            when (val result = authRepository.login(email, password)) {
                is ApiResult.Success ->
                    _uiState.update { it.copy(loading = false, loggedIn = true) }
                is ApiResult.Error ->
                    _uiState.update { it.copy(loading = false, error = result.message) }
            }
        }
    }

    fun verifyEmail(code: String) {
        if (code.length != 6) {
            _uiState.update { it.copy(error = "请输入 6 位验证码") }
            return
        }
        launchWithLoading {
            when (val result = authRepository.verifyEmail(code)) {
                is ApiResult.Success ->
                    _uiState.update { it.copy(loading = false, emailVerified = true, loggedIn = true) }
                is ApiResult.Error ->
                    _uiState.update { it.copy(loading = false, error = result.message) }
            }
        }
    }

    fun resendVerify(email: String) {
        launchWithLoading {
            when (val result = authRepository.resendVerify(email)) {
                is ApiResult.Success ->
                    _uiState.update { it.copy(loading = false, error = null) }
                is ApiResult.Error ->
                    _uiState.update { it.copy(loading = false, error = result.message) }
            }
        }
    }

    fun forgotPassword(email: String) {
        if (email.isBlank()) {
            _uiState.update { it.copy(error = "请输入邮箱") }
            return
        }
        launchWithLoading {
            when (val result = authRepository.forgotPassword(email)) {
                is ApiResult.Success ->
                    _uiState.update { it.copy(loading = false, resetCodeSent = true) }
                is ApiResult.Error ->
                    _uiState.update { it.copy(loading = false, error = result.message) }
            }
        }
    }

    fun resetPassword(email: String, code: String, newPassword: String) {
        if (code.length != 6 || newPassword.length < 6) {
            _uiState.update { it.copy(error = "请输入 6 位验证码和至少 6 位新密码") }
            return
        }
        launchWithLoading {
            when (val result = authRepository.resetPassword(email, code, newPassword)) {
                is ApiResult.Success ->
                    _uiState.update { it.copy(loading = false, passwordReset = true) }
                is ApiResult.Error ->
                    _uiState.update { it.copy(loading = false, error = result.message) }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun consumeNavigation() {
        _uiState.update {
            it.copy(pendingVerifyEmail = null, emailVerified = false, resetCodeSent = false, passwordReset = false)
        }
    }

    private fun launchWithLoading(block: suspend () -> Unit) {
        _uiState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch { block() }
    }
}
