package com.zzzsweet.android.feature.uninstall

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zzzsweet.android.core.network.ApiResult
import com.zzzsweet.android.lockcore.DeviceAdminManager
import com.zzzsweet.android.lockcore.UninstallGuardState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UninstallUiState(
    val loading: Boolean = false,
    val codeSending: Boolean = false,
    /** 验证码已发送到的（信任）邮箱；非空表示进入「输入验证码」阶段 */
    val codeSentTo: String? = null,
    val error: String? = null,
    /** 校验通过：设备管理器已自停 + 放行窗口已开，Activity 据此拉起系统卸载 */
    val verified: Boolean = false,
)

@HiltViewModel
class UninstallViewModel @Inject constructor(
    private val repository: UninstallRepository,
    private val deviceAdminManager: DeviceAdminManager,
    private val uninstallGuardState: UninstallGuardState,
) : ViewModel() {

    private val _uiState = MutableStateFlow(UninstallUiState())
    val uiState: StateFlow<UninstallUiState> = _uiState.asStateFlow()

    fun requestCode() {
        _uiState.update { it.copy(codeSending = true, error = null) }
        viewModelScope.launch {
            when (val result = repository.requestCode()) {
                is ApiResult.Success ->
                    _uiState.update { it.copy(codeSending = false, codeSentTo = result.data ?: "信任邮箱") }
                is ApiResult.Error ->
                    _uiState.update { it.copy(codeSending = false, error = result.message) }
            }
        }
    }

    fun verify(code: String) {
        _uiState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            when (val result = repository.verify(code)) {
                is ApiResult.Success -> {
                    // 校验通过：先自停设备管理器（解除系统卸载拦截）+ 开放行窗口（无障碍守卫不再拦），
                    // 再让 Activity 拉起系统卸载弹窗。两步原子完成于校验之后。
                    deviceAdminManager.deactivate()
                    uninstallGuardState.allow()
                    _uiState.update { it.copy(loading = false, verified = true) }
                }
                is ApiResult.Error ->
                    _uiState.update { it.copy(loading = false, error = result.message) }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}
