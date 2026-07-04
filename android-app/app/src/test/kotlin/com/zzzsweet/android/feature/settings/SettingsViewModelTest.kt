package com.zzzsweet.android.feature.settings

import com.zzzsweet.android.core.network.ApiResult
import com.zzzsweet.android.core.network.dto.SettingsData
import com.zzzsweet.android.core.storage.UpdatePrefsStore
import com.zzzsweet.android.feature.auth.AuthRepository
import com.zzzsweet.android.lockcore.LockStateManager
import com.zzzsweet.android.lockcore.UninstallGuardState
import com.zzzsweet.android.update.ApkDownloader
import com.zzzsweet.android.update.DownloadState
import com.zzzsweet.android.update.UpdateChecker
import com.zzzsweet.android.update.VersionInfo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * SettingsViewModel 单元测试：聚焦第二轮 E1/E2 修复（BUG-20260611-05）。
 * - E1：refresh() 离线 load() 失败 → 回落 SettingsRepository.cachedSettings()，主页可见可交互
 * - E2：updateSettings() 失败 → error 上抛（弹窗/Snackbar 展示），不置 saveSuccess
 * 对应评测用例：AND-SET-L2-10 的 [unit] 项。
 */
class SettingsViewModelTest {

    private lateinit var dispatcher: TestDispatcher
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var authRepository: AuthRepository
    private lateinit var updateChecker: UpdateChecker
    private lateinit var apkDownloader: ApkDownloader
    private lateinit var lockStateManager: LockStateManager
    private lateinit var uninstallGuardState: UninstallGuardState
    private lateinit var updatePrefsStore: UpdatePrefsStore

    /** 区分性缓存值：刻意全异于 SettingsStore 默认（23:00/07:00/未设置/OFF），用来证明回落的是缓存而非默认 */
    private val cached = SettingsData(
        lockStartTime = "01:23",
        lockEndTime = "04:56",
        enabled = true,
        trustedEmail = "cached@example.com",
        timezone = "Asia/Shanghai",
    )

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        settingsRepository = mockk()
        authRepository = mockk(relaxed = true)
        updateChecker = mockk()
        // init{} 会调 updateChecker.check()；默认无更新，避免干扰
        coEvery { updateChecker.check() } returns null
        // 默认缓存桩，单测各自覆盖 load()
        coEvery { settingsRepository.cachedSettings() } returns cached
        apkDownloader = mockk(relaxed = true)
        lockStateManager = mockk(relaxed = true)
        uninstallGuardState = mockk(relaxed = true)
        updatePrefsStore = mockk(relaxed = true)
        // 默认未锁屏；更新时机门各用例自行覆盖
        every { lockStateManager.isLocked() } returns false
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newViewModel() = SettingsViewModel(
        settingsRepository, authRepository, updateChecker,
        apkDownloader, lockStateManager, uninstallGuardState, updatePrefsStore,
    )

    // ── E1：离线回落缓存 ──

    @Test
    fun `refresh offline falls back to cachedSettings`() = runTest(dispatcher) {
        coEvery { settingsRepository.load() } returns ApiResult.Error("网络连接失败，请检查网络")
        val vm = newViewModel()
        advanceUntilIdle()
        val state = vm.uiState.value
        // 回落到缓存而非 null（否则主页卡"加载中…"/开关禁用）
        assertEquals(cached, state.settings)
        assertFalse(state.loading)
        // 离线用独立 offline 标志做常驻横幅，不再写进瞬时 error 通道（E1a：避免被弹窗/clearError 清掉）
        assertTrue(state.offline)
        assertNull(state.error)
        coVerify(exactly = 1) { settingsRepository.cachedSettings() }
    }

    @Test
    fun `refresh offline surfaces distinct cached values not store defaults`() = runTest(dispatcher) {
        coEvery { settingsRepository.load() } returns ApiResult.Error("offline")
        val vm = newViewModel()
        advanceUntilIdle()
        val state = vm.uiState.value
        val s = state.settings
        assertNotNull(s)
        // 反默认锚点：任一不等于默认即证明显示的是缓存
        assertEquals("01:23", s!!.lockStartTime)
        assertEquals("04:56", s.lockEndTime)
        assertTrue(s.enabled)
        assertEquals("cached@example.com", s.trustedEmail)
        assertTrue(state.offline)
    }

    // ── E2：保存失败上抛 error，不置 saveSuccess ──

    @Test
    fun `updateSettings error surfaces error and keeps saveSuccess false`() = runTest(dispatcher) {
        coEvery { settingsRepository.load() } returns ApiResult.Success(cached)
        coEvery { settingsRepository.update(any()) } returns
            ApiResult.Error("网络连接失败，请检查网络")
        val vm = newViewModel()
        advanceUntilIdle()
        vm.updateSettings(lockStartTime = "22:00", lockEndTime = "06:00")
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals("网络连接失败，请检查网络", state.error)
        assertFalse(state.saveSuccess)
        assertFalse(state.loading)
    }

    @Test
    fun `successful update clears offline banner after offline start`() = runTest(dispatcher) {
        // 离线起步（init refresh 失败）→ offline=true；refresh 只在 init 调一次
        coEvery { settingsRepository.load() } returns ApiResult.Error("offline")
        coEvery { settingsRepository.update(any()) } returns ApiResult.Success(cached)
        val vm = newViewModel()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.offline)
        // 网络恢复后一次成功更新应清掉离线横幅（否则虚假残留）
        vm.updateSettings(enabled = true)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.offline)
    }

    // ── 基线 sanity：在线成功正常写入 ──

    @Test
    fun `refresh success sets settings without error`() = runTest(dispatcher) {
        coEvery { settingsRepository.load() } returns ApiResult.Success(cached)
        val vm = newViewModel()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals(cached, state.settings)
        assertFalse(state.loading)
        assertEquals(null, state.error)
        assertFalse(state.offline)
        // 在线成功不应走缓存回落
        coVerify(exactly = 0) { settingsRepository.cachedSettings() }
    }

    // ── 信任邮箱双验证码状态机 ──

    @Test
    fun `verifyEmailAuthorize success grants edit permission but not save`() = runTest(dispatcher) {
        coEvery { settingsRepository.load() } returns ApiResult.Success(cached)
        coEvery { settingsRepository.update(any()) } returns ApiResult.Success(cached)
        val vm = newViewModel()
        advanceUntilIdle()
        assertFalse("初始未授权", vm.uiState.value.emailAuthorized)
        vm.verifyEmailAuthorize("111111")
        advanceUntilIdle()
        assertTrue("旧邮箱验证通过 → 拿到修改权限", vm.uiState.value.emailAuthorized)
        assertFalse("授权 != 保存完成", vm.uiState.value.emailChangeSuccess)
        assertNull("进入下一步前清空已发码状态", vm.uiState.value.codeSentTo)
    }

    @Test
    fun `verifyEmailAuthorize failure keeps unauthorized and surfaces error`() = runTest(dispatcher) {
        coEvery { settingsRepository.load() } returns ApiResult.Success(cached)
        coEvery { settingsRepository.update(any()) } returns ApiResult.Error("验证码错误或已过期")
        val vm = newViewModel()
        advanceUntilIdle()
        vm.verifyEmailAuthorize("000000")
        advanceUntilIdle()
        assertFalse("旧邮箱验证失败不应拿到修改权限（绕过被堵）", vm.uiState.value.emailAuthorized)
        assertEquals("验证码错误或已过期", vm.uiState.value.error)
    }

    @Test
    fun `confirmEmailChange success sets emailChangeSuccess and updates email`() = runTest(dispatcher) {
        val updated = cached.copy(trustedEmail = "new@example.com")
        coEvery { settingsRepository.load() } returns ApiResult.Success(cached)
        coEvery { settingsRepository.update(any()) } returns ApiResult.Success(updated)
        val vm = newViewModel()
        advanceUntilIdle()
        vm.confirmEmailChange("new@example.com", "222222")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.emailChangeSuccess)
        assertEquals("new@example.com", vm.uiState.value.settings?.trustedEmail)
    }

    @Test
    fun `resetEmailFlow clears authorize and change flags`() = runTest(dispatcher) {
        coEvery { settingsRepository.load() } returns ApiResult.Success(cached)
        coEvery { settingsRepository.update(any()) } returns ApiResult.Success(cached)
        val vm = newViewModel()
        advanceUntilIdle()
        vm.verifyEmailAuthorize("111111")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.emailAuthorized)
        vm.resetEmailFlow()
        assertFalse(vm.uiState.value.emailAuthorized)
        assertFalse(vm.uiState.value.emailChangeSuccess)
        assertNull(vm.uiState.value.codeSentTo)
    }

    // ── 自更新时机门（用户选定：更新让步于锁屏）──

    private val updateInfo = VersionInfo.AndroidVersion(
        versionCode = 999,
        versionName = "9.9.9",
        downloadUrl = "https://zzzsweet.com/ZzzSweet-9.9.9.apk",
    )

    @Test
    fun `startUpdate defers and marks pending when locked`() = runTest(dispatcher) {
        coEvery { settingsRepository.load() } returns ApiResult.Success(cached)
        coEvery { updateChecker.check() } returns updateInfo
        every { lockStateManager.isLocked() } returns true
        val vm = newViewModel()
        advanceUntilIdle()

        vm.startUpdate()
        advanceUntilIdle()

        assertTrue(
            "锁屏中应推迟更新",
            vm.uiState.value.update is UpdateUiState.DeferredUntilUnlock,
        )
        coVerify { updatePrefsStore.setPendingUpdateAfterLock(true) }
        // 推迟时绝不触发下载
        verify(exactly = 0) { apkDownloader.download(any(), any()) }
    }

    @Test
    fun `startUpdate downloads to ReadyToInstall when no lock threat`() = runTest(dispatcher) {
        // enabled=false → 无锁屏威胁，直接更新（不依赖具体时刻，确定性）
        coEvery { settingsRepository.load() } returns ApiResult.Success(cached.copy(enabled = false))
        coEvery { updateChecker.check() } returns updateInfo
        every { lockStateManager.isLocked() } returns false
        val apkFile = File.createTempFile("ZzzSweet-test", ".apk").apply { deleteOnExit() }
        every { apkDownloader.targetFile(any(), any()) } returns apkFile
        every { apkDownloader.download(any(), any()) } returns
            flowOf(DownloadState.Progress(50, false), DownloadState.Done(apkFile))
        val vm = newViewModel()
        advanceUntilIdle()

        vm.startUpdate()
        advanceUntilIdle()

        val u = vm.uiState.value.update
        assertTrue("应进入可安装态，实际=$u", u is UpdateUiState.ReadyToInstall)
        assertEquals(apkFile, (u as UpdateUiState.ReadyToInstall).apk)
        coVerify(exactly = 0) { updatePrefsStore.setPendingUpdateAfterLock(true) }
    }
}
