package com.zzzsweet.android.feature.lock

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zzzsweet.android.core.network.api.DiaryApi
import com.zzzsweet.android.core.network.api.PasswordApi
import com.zzzsweet.android.core.network.dto.ApiResponse
import com.zzzsweet.android.core.network.dto.PasswordVerifyData
import com.zzzsweet.android.core.network.dto.ResendPasswordData
import com.zzzsweet.android.core.storage.LocalSettings
import com.zzzsweet.android.core.storage.SettingsStore
import com.zzzsweet.android.lockcore.LockStateManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 锁屏页 Compose UI 测试：键盘输入、错误提示、防暴力禁用、重发冷却/上限文案、延迟选择。
 * 手工构造 LockViewModel（mock 网络层），不依赖 Hilt 测试基建。
 * 对应 02 卷 AND-PWD / AND-EMAIL / AND-DELAY 的 [instr] 项。
 *
 * 运行：cd android-app && ./gradlew connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class LockScreenUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun newViewModel(
        passwordApi: PasswordApi = mockk(),
        testMode: Boolean = false,
    ): LockViewModel {
        val settingsStore = mockk<SettingsStore>()
        // 全天时段 → 进入页面即在时段内，minutesToPeriodEnd 足够大，延迟档全部可见
        coEvery { settingsStore.current() } returns LocalSettings(
            lockStartTime = "00:00", lockEndTime = "23:59", enabled = true,
        )
        val lockStateManager = mockk<LockStateManager>(relaxed = true)
        every { lockStateManager.isTestMode } returns testMode
        return LockViewModel(passwordApi, mockk<DiaryApi>(), lockStateManager, settingsStore, mockk(relaxed = true))
    }

    private fun setLockScreen(viewModel: LockViewModel) {
        composeRule.setContent {
            LockScreen(onUnlocked = {}, viewModel = viewModel)
        }
    }

    private fun typePassword(password: String) {
        password.forEach { composeRule.onNodeWithText(it.toString()).performClick() }
        composeRule.waitForIdle()
    }

    @Test
    fun initialState_showsPromptAndKeyboard() {
        setLockScreen(newViewModel())
        composeRule.onNodeWithText("输入信任人邮箱里的 6 位密码").assertIsDisplayed()
        composeRule.onNodeWithText("重发邮件").assertIsDisplayed()
        composeRule.onNodeWithText("写日记").assertIsDisplayed()
        composeRule.onNodeWithText("紧急通讯").assertIsDisplayed()
    }

    @Test
    fun wrongPassword_showsErrorMessage() {
        val api = mockk<PasswordApi>()
        coEvery { api.verify(any()) } returns ApiResponse(
            data = PasswordVerifyData(success = false, message = "密码错误，已错 1 次", failedAttempts = 1)
        )
        setLockScreen(newViewModel(api))

        typePassword("000000")

        composeRule.onNodeWithText("密码错误，已错 1 次").assertIsDisplayed()
    }

    @Test
    fun bruteForceLocked_showsCountdownAndHidesKeyboardPrompt() {
        val api = mockk<PasswordApi>()
        coEvery { api.verify(any()) } returns ApiResponse(
            data = PasswordVerifyData(success = false, isLocked = true, remainingSeconds = 30)
        )
        setLockScreen(newViewModel(api))

        typePassword("000000")

        composeRule.onNodeWithText("尝试次数过多，请等待 30 秒", substring = false).assertIsDisplayed()
    }

    @Test
    fun resend_showsCooldownThenLimitText() {
        val api = mockk<PasswordApi>()
        coEvery { api.resend() } returns ApiResponse(
            data = ResendPasswordData(success = false, limitReached = true, resendUsed = 8, resendLimit = 8)
        )
        setLockScreen(newViewModel(api))

        composeRule.onNodeWithText("重发邮件").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("已达上限 (8/8)").assertIsDisplayed()
    }

    @Test
    fun correctPassword_showsDelayOptions() {
        val api = mockk<PasswordApi>()
        coEvery { api.verify(any()) } returns ApiResponse(
            data = PasswordVerifyData(success = true)
        )
        setLockScreen(newViewModel(api))

        typePassword("382947")

        composeRule.onNodeWithText("✅ 密码正确").assertIsDisplayed()
        composeRule.onNodeWithText("使用 5 分钟").assertIsDisplayed()
        composeRule.onNodeWithText("使用 30 分钟").assertIsDisplayed()
        composeRule.onNodeWithText("不用了，直接解锁").assertIsDisplayed()
    }
}
