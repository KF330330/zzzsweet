package com.zzzsweet.android.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zzzsweet.android.core.network.ApiResult
import com.zzzsweet.android.core.network.dto.SettingsData
import com.zzzsweet.android.core.network.dto.SettingsUpdateRequest
import com.zzzsweet.android.core.storage.UpdatePrefsStore
import com.zzzsweet.android.feature.auth.AuthRepository
import com.zzzsweet.android.lockcore.LockScheduleCalculator
import com.zzzsweet.android.lockcore.LockStateManager
import com.zzzsweet.android.lockcore.UninstallGuardState
import com.zzzsweet.android.update.ApkDownloader
import com.zzzsweet.android.update.DownloadState
import com.zzzsweet.android.update.UpdateChecker
import com.zzzsweet.android.update.VersionInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class SettingsUiState(
    val loading: Boolean = false,
    val error: String? = null,
    /** 离线：设置来自本地缓存（load 失败回落）。常驻提示，独立于瞬时 error，联网成功才清 */
    val offline: Boolean = false,
    val settings: SettingsData? = null,
    /** 验证码已发送到的邮箱（弹出输入验证码 UI） */
    val codeSentTo: String? = null,
    val codeSending: Boolean = false,
    val saveSuccess: Boolean = false,
    /** 改信任邮箱：旧邮箱验证码已通过、已拿到修改权限（进入编辑新邮箱阶段） */
    val emailAuthorized: Boolean = false,
    /** 改信任邮箱：新邮箱验证通过、保存成功（与通用 saveSuccess 分开，避免授权步被当成保存完成） */
    val emailChangeSuccess: Boolean = false,
    val loggedOut: Boolean = false,
    /** 检测到新版本（原始信息，供横幅判断"有无更新"） */
    val updateAvailable: VersionInfo.AndroidVersion? = null,
    /** 一键更新流程状态 */
    val update: UpdateUiState = UpdateUiState.Idle,
)

/** 应用内一键更新的多态状态（横幅据此渲染） */
sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data class Available(val info: VersionInfo.AndroidVersion) : UpdateUiState
    data class Downloading(val percent: Int, val indeterminate: Boolean) : UpdateUiState
    data class ReadyToInstall(val apk: File, val info: VersionInfo.AndroidVersion) : UpdateUiState
    data class NeedsUnknownSources(val apk: File, val info: VersionInfo.AndroidVersion) : UpdateUiState
    /** 快锁屏/锁屏中：本次更新推迟到锁屏结束后再提醒 */
    data class DeferredUntilUnlock(val info: VersionInfo.AndroidVersion) : UpdateUiState
    data class Error(val message: String, val info: VersionInfo.AndroidVersion) : UpdateUiState
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val authRepository: AuthRepository,
    private val updateChecker: UpdateChecker,
    private val apkDownloader: ApkDownloader,
    private val lockStateManager: LockStateManager,
    private val uninstallGuardState: UninstallGuardState,
    private val updatePrefsStore: UpdatePrefsStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private var downloadJob: Job? = null

    init {
        refresh()
        viewModelScope.launch {
            updateChecker.check()?.let { info ->
                _uiState.update {
                    it.copy(updateAvailable = info, update = UpdateUiState.Available(info))
                }
            }
        }
    }

    /**
     * 一键更新入口。先过"时机门"：快锁屏（≤30 分钟）或正在锁屏 → 推迟到锁屏结束后再提醒，
     * 绝不打断锁屏；否则应用内下载 APK，下载完成后由 UI 拉起系统安装器。
     */
    fun startUpdate() {
        val info = currentUpdateInfo() ?: return
        val url = info.downloadUrl ?: return
        if (shouldDeferForLock()) {
            viewModelScope.launch { updatePrefsStore.setPendingUpdateAfterLock(true) }
            _uiState.update { it.copy(update = UpdateUiState.DeferredUntilUnlock(info)) }
            return
        }
        val dest = apkDownloader.targetFile(info.versionName, info.versionCode)
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            apkDownloader.download(url, dest).collect { st ->
                when (st) {
                    is DownloadState.Progress ->
                        _uiState.update { it.copy(update = UpdateUiState.Downloading(st.percent, st.indeterminate)) }
                    is DownloadState.Done ->
                        _uiState.update { it.copy(update = UpdateUiState.ReadyToInstall(st.file, info)) }
                    is DownloadState.Failed ->
                        _uiState.update { it.copy(update = UpdateUiState.Error(st.message, info)) }
                }
            }
        }
    }

    fun cancelUpdate() {
        downloadJob?.cancel()
        val info = currentUpdateInfo() ?: return
        _uiState.update { it.copy(update = UpdateUiState.Available(info)) }
    }

    /** 用户点"安装"前调用：开卸载守卫短窗，兜底防个别 ROM 安装弹窗文案误触发卸载守卫 */
    fun allowInstallGuard() {
        uninstallGuardState.allow(INSTALL_GUARD_WINDOW_MS)
    }

    fun onNeedsUnknownSources(apk: File, info: VersionInfo.AndroidVersion) {
        _uiState.update { it.copy(update = UpdateUiState.NeedsUnknownSources(apk, info)) }
    }

    /** 是否应推迟更新：正在锁屏，或已启用且距下次锁屏 ≤30 分钟 */
    private fun shouldDeferForLock(): Boolean {
        if (lockStateManager.isLocked()) return true
        val s = _uiState.value.settings ?: return false
        if (!s.enabled || s.trustedEmail.isNullOrBlank()) return false
        val mins = LockScheduleCalculator.minutesUntilNextLockStart(
            System.currentTimeMillis(), s.lockStartTime, s.lockEndTime
        )
        return mins <= LOCK_IMMINENT_MINUTES
    }

    private fun currentUpdateInfo(): VersionInfo.AndroidVersion? =
        when (val u = _uiState.value.update) {
            is UpdateUiState.Available -> u.info
            is UpdateUiState.ReadyToInstall -> u.info
            is UpdateUiState.NeedsUnknownSources -> u.info
            is UpdateUiState.DeferredUntilUnlock -> u.info
            is UpdateUiState.Error -> u.info
            else -> _uiState.value.updateAvailable
        }

    fun refresh() {
        _uiState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            when (val result = settingsRepository.load()) {
                is ApiResult.Success ->
                    _uiState.update { it.copy(loading = false, settings = result.data, offline = false) }
                is ApiResult.Error -> {
                    // 离线兜底：回落本地缓存，让主页可见可交互（时段卡可点、开关解禁），
                    // 而不是卡在"加载中…"；改设置仍需联网，届时各操作会给明确报错。
                    // 离线状态用独立的 offline 标志做常驻横幅，不写进 error——否则会被弹窗/
                    // clearError/requestCode 清掉或污染瞬时报错通道（实测 E1a）。
                    val cached = settingsRepository.cachedSettings()
                    _uiState.update {
                        it.copy(
                            loading = false,
                            settings = it.settings ?: cached,
                            offline = true,
                        )
                    }
                }
            }
        }
    }

    /** 修改信任邮箱 / 锁屏时段前，先申请验证码（发送到信任邮箱或新邮箱） */
    fun requestCode(targetEmail: String? = null) {
        _uiState.update { it.copy(codeSending = true, error = null) }
        viewModelScope.launch {
            when (val result = settingsRepository.requestCode(targetEmail)) {
                is ApiResult.Success ->
                    _uiState.update {
                        // 发码成功=已联网：清离线横幅
                        it.copy(codeSending = false, codeSentTo = result.data ?: targetEmail ?: "信任邮箱", offline = false)
                    }
                is ApiResult.Error ->
                    _uiState.update { it.copy(codeSending = false, error = result.message) }
            }
        }
    }

    /**
     * 是否需要验证码：修改信任邮箱必须；已设信任邮箱后改时段也必须。
     * 与后端 settings.py 规则保持一致。
     */
    fun needsCodeForTimeChange(): Boolean =
        !_uiState.value.settings?.trustedEmail.isNullOrBlank()

    fun updateSettings(
        lockStartTime: String? = null,
        lockEndTime: String? = null,
        enabled: Boolean? = null,
        trustedEmail: String? = null,
        verificationCode: String? = null,
    ) {
        _uiState.update { it.copy(loading = true, error = null, saveSuccess = false) }
        viewModelScope.launch {
            val request = SettingsUpdateRequest(
                lockStartTime = lockStartTime,
                lockEndTime = lockEndTime,
                enabled = enabled,
                trustedEmail = trustedEmail,
                verificationCode = verificationCode,
            )
            when (val result = settingsRepository.update(request)) {
                is ApiResult.Success ->
                    _uiState.update {
                        // 更新成功=已联网：清离线横幅（refresh 只在 init 调一次，否则横幅会虚假残留）
                        it.copy(loading = false, settings = result.data, saveSuccess = true, codeSentTo = null, offline = false)
                    }
                is ApiResult.Error ->
                    _uiState.update { it.copy(loading = false, error = result.message) }
            }
        }
    }

    /**
     * 改信任邮箱第一步：用「当前信任邮箱」收到的验证码校验身份，拿到修改权限。
     * 只带 verification_code（不带 trusted_email）调 PUT /settings，后端校验 settings_change 码。
     * 成功不置 saveSuccess（避免被当成"保存完成"关弹窗），而是置 emailAuthorized 进入编辑阶段。
     */
    fun verifyEmailAuthorize(code: String) {
        _uiState.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val request = SettingsUpdateRequest(verificationCode = code)
            when (val result = settingsRepository.update(request)) {
                is ApiResult.Success ->
                    _uiState.update {
                        it.copy(
                            loading = false,
                            settings = result.data,
                            emailAuthorized = true,
                            codeSentTo = null, // 进入下一步前清空，让用户给新邮箱重新发码
                            offline = false,
                        )
                    }
                is ApiResult.Error ->
                    _uiState.update { it.copy(loading = false, error = result.message) }
            }
        }
    }

    /**
     * 改信任邮箱第二步：用「新邮箱」收到的验证码确认并保存新信任邮箱。
     * 成功置 emailChangeSuccess（与通用 saveSuccess 分开）。
     */
    fun confirmEmailChange(newEmail: String, code: String) {
        _uiState.update { it.copy(loading = true, error = null, emailChangeSuccess = false) }
        viewModelScope.launch {
            val request = SettingsUpdateRequest(trustedEmail = newEmail, verificationCode = code)
            when (val result = settingsRepository.update(request)) {
                is ApiResult.Success ->
                    _uiState.update {
                        it.copy(
                            loading = false,
                            settings = result.data,
                            emailChangeSuccess = true,
                            codeSentTo = null,
                            offline = false,
                        )
                    }
                is ApiResult.Error ->
                    _uiState.update { it.copy(loading = false, error = result.message) }
            }
        }
    }

    /** 关闭/退出改邮箱弹窗时复位整条流程 */
    fun resetEmailFlow() {
        _uiState.update {
            it.copy(emailAuthorized = false, emailChangeSuccess = false, codeSentTo = null, error = null)
        }
    }

    fun logout() {
        viewModelScope.launch {
            authRepository.logout()
            _uiState.update { it.copy(loggedOut = true) }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun dismissCodeInput() {
        _uiState.update { it.copy(codeSentTo = null) }
    }

    fun consumeSaveSuccess() {
        _uiState.update { it.copy(saveSuccess = false) }
    }

    private companion object {
        /** 距下次锁屏 ≤ 此分钟数即视为"快锁屏"，推迟更新（用户选定：更新让步于锁屏） */
        const val LOCK_IMMINENT_MINUTES = 30L
        /** 拉起系统安装器前开的卸载守卫短窗 */
        const val INSTALL_GUARD_WINDOW_MS = 60_000L
    }
}
