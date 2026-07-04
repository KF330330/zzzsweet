package com.zzzsweet.android.feature.lock

import com.zzzsweet.android.core.network.api.DiaryApi
import com.zzzsweet.android.core.network.api.PasswordApi
import com.zzzsweet.android.core.network.dto.ApiResponse
import com.zzzsweet.android.core.network.dto.DiaryData
import com.zzzsweet.android.core.network.dto.PasswordVerifyData
import com.zzzsweet.android.core.network.dto.ResendPasswordData
import com.zzzsweet.android.core.network.dto.UploadImageData
import com.zzzsweet.android.core.storage.LocalSettings
import com.zzzsweet.android.core.storage.SettingsStore
import com.zzzsweet.android.lockcore.LockScheduleCalculator
import com.zzzsweet.android.lockcore.LockStateManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
import java.io.IOException

/**
 * LockViewModel 单元测试：键盘输入、验证、防暴力倒计时、重发冷却/上限、延迟解锁、日记。
 * 对应评测用例：02 卷 AND-PWD / AND-EMAIL / AND-DELAY 的 [unit] 项。
 */
class LockViewModelTest {

    private lateinit var dispatcher: TestDispatcher
    private lateinit var passwordApi: PasswordApi
    private lateinit var diaryApi: DiaryApi
    private lateinit var lockStateManager: LockStateManager
    private lateinit var settingsStore: SettingsStore

    /** 本时段精确结束 epoch（now+120min），与 minutesUntilPeriodEnd=120 同基准；延迟封顶断言用 */
    private var mockPeriodEnd = 0L

    @Before
    fun setUp() {
        dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        passwordApi = mockk()
        diaryApi = mockk()
        lockStateManager = mockk(relaxed = true)
        settingsStore = mockk()
        coEvery { settingsStore.current() } returns LocalSettings()
        mockkObject(LockScheduleCalculator)
        every { LockScheduleCalculator.isInPeriod(any(), any(), any()) } returns true
        every { LockScheduleCalculator.minutesUntilPeriodEnd(any(), any(), any()) } returns 120L
        mockPeriodEnd = System.currentTimeMillis() + 120 * 60_000L
        every { LockScheduleCalculator.currentPeriodEnd(any(), any(), any()) } returns mockPeriodEnd
    }

    @After
    fun tearDown() {
        unmockkObject(LockScheduleCalculator)
        Dispatchers.resetMain()
    }

    private fun newViewModel() = LockViewModel(passwordApi, diaryApi, lockStateManager, settingsStore, mockk(relaxed = true)).apply { ioDispatcher = dispatcher }

    private fun verifyResponse(data: PasswordVerifyData?) = ApiResponse(success = true, data = data)

    private fun typeDigits(vm: LockViewModel, digits: String) {
        digits.forEach { vm.onDigit(it) }
    }

    // ── init ──

    @Test
    fun `init loads minutes to period end`() = runTest(dispatcher) {
        val vm = newViewModel()
        advanceUntilIdle()
        assertEquals(120L, vm.uiState.value.minutesToPeriodEnd)
    }

    // ── 键盘输入 ──

    @Test
    fun `onDigit accumulates up to 6 and ignores extra`() = runTest(dispatcher) {
        coEvery { passwordApi.verify(any()) } returns verifyResponse(PasswordVerifyData(success = true))
        val vm = newViewModel()
        typeDigits(vm, "12345")
        assertEquals("12345", vm.uiState.value.input)
        vm.onDigit('6') // 第 6 位触发 verify
        assertEquals("123456", vm.uiState.value.input)
        advanceUntilIdle()
        coVerify(exactly = 1) { passwordApi.verify(match { it.password == "123456" }) }
    }

    @Test
    fun `onDelete drops last digit`() = runTest(dispatcher) {
        val vm = newViewModel()
        typeDigits(vm, "123")
        vm.onDelete()
        assertEquals("12", vm.uiState.value.input)
    }

    // ── 验证 ──

    @Test
    fun `correct password sets verified`() = runTest(dispatcher) {
        coEvery { passwordApi.verify(any()) } returns verifyResponse(PasswordVerifyData(success = true))
        val vm = newViewModel()
        typeDigits(vm, "382947")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.verified)
        assertFalse(vm.uiState.value.verifying)
    }

    @Test
    fun `wrong password clears input, sets error and shake`() = runTest(dispatcher) {
        coEvery { passwordApi.verify(any()) } returns verifyResponse(
            PasswordVerifyData(success = false, message = "密码错误", failedAttempts = 1)
        )
        val vm = newViewModel()
        typeDigits(vm, "000000")
        advanceUntilIdle()
        val state = vm.uiState.value
        assertEquals("", state.input)
        assertEquals("密码错误", state.error)
        assertEquals(1, state.shakeSignal)
        assertFalse(state.verified)
    }

    @Test
    fun `network error during verify shows message`() = runTest(dispatcher) {
        coEvery { passwordApi.verify(any()) } throws IOException("no network")
        val vm = newViewModel()
        typeDigits(vm, "382947")
        advanceUntilIdle()
        assertEquals("网络连接失败，请检查网络", vm.uiState.value.error)
    }

    // ── 防暴力锁定倒计时（5 次错误 → 30s） ──

    @Test
    fun `locked response starts countdown that decrements per second`() = runTest(dispatcher) {
        coEvery { passwordApi.verify(any()) } returns verifyResponse(
            PasswordVerifyData(success = false, isLocked = true, remainingSeconds = 30)
        )
        val vm = newViewModel()
        typeDigits(vm, "000000")
        runCurrent() // 只执行验证响应，不推进虚拟时间（advanceUntilIdle 会把倒计时跑完）
        assertEquals(30, vm.uiState.value.blockedSeconds)
        advanceTimeBy(1_001)
        runCurrent()
        assertEquals(29, vm.uiState.value.blockedSeconds)
        advanceTimeBy(29_000)
        runCurrent()
        assertEquals(0, vm.uiState.value.blockedSeconds)
    }

    @Test
    fun `input ignored while blocked`() = runTest(dispatcher) {
        coEvery { passwordApi.verify(any()) } returns verifyResponse(
            PasswordVerifyData(success = false, isLocked = true, remainingSeconds = 30)
        )
        val vm = newViewModel()
        typeDigits(vm, "000000")
        runCurrent() // 保持 blockedSeconds=30，不推进倒计时
        vm.onDigit('1')
        assertEquals("", vm.uiState.value.input)
    }

    // ── 重发 ──

    @Test
    fun `resend success starts 60s cooldown and bumps used count`() = runTest(dispatcher) {
        coEvery { passwordApi.resend() } returns ApiResponse(
            data = ResendPasswordData(success = true, resendUsed = 2, resendLimit = 8)
        )
        val vm = newViewModel()
        vm.resend()
        runCurrent()
        val state = vm.uiState.value
        assertEquals(60, state.resendCooldown)
        assertEquals(2, state.resendUsed)
        assertEquals("新密码已发送，之前的密码已失效", state.resendMessage)
        advanceTimeBy(60_001)
        runCurrent()
        assertEquals(0, vm.uiState.value.resendCooldown)
    }

    @Test
    fun `resend during cooldown is no-op`() = runTest(dispatcher) {
        coEvery { passwordApi.resend() } returns ApiResponse(
            data = ResendPasswordData(success = true)
        )
        val vm = newViewModel()
        vm.resend()
        runCurrent() // 冷却 60s 开始，不推进
        vm.resend() // 冷却中
        runCurrent()
        coVerify(exactly = 1) { passwordApi.resend() }
    }

    @Test
    fun `resend limit reached disables permanently`() = runTest(dispatcher) {
        coEvery { passwordApi.resend() } returns ApiResponse(
            data = ResendPasswordData(
                success = false, limitReached = true,
                resendUsed = 8, resendLimit = 8, message = "已达上限",
            )
        )
        val vm = newViewModel()
        vm.resend()
        advanceUntilIdle()
        val state = vm.uiState.value
        assertTrue(state.resendLimitReached)
        assertEquals(8, state.resendUsed)
        vm.resend() // 上限后再点无效
        advanceUntilIdle()
        coVerify(exactly = 1) { passwordApi.resend() }
    }

    @Test
    fun `resend cooldown response uses server remaining seconds`() = runTest(dispatcher) {
        coEvery { passwordApi.resend() } returns ApiResponse(
            data = ResendPasswordData(
                success = false, cooldownRemainingSeconds = 42, message = "请稍候",
            )
        )
        val vm = newViewModel()
        vm.resend()
        runCurrent()
        assertEquals(42, vm.uiState.value.resendCooldown)
        assertEquals("请稍候", vm.uiState.value.resendMessage)
    }

    // ── 延迟解锁 ──

    @Test
    fun `confirmUnlock zero sets delay to exact end of current period`() = runTest(dispatcher) {
        val vm = newViewModel()
        advanceUntilIdle() // 等 init 协程算出 periodEndMillis=mockPeriodEnd（setUp 已 mock）
        vm.confirmUnlock(0)
        // "不用了，直接解锁"=结束本时段：延迟设到本时段【精确结束】，绝不溢出下一时段
        verify { lockStateManager.setDelay(mockPeriodEnd) }
        assertTrue(vm.uiState.value.unlocked)
    }

    @Test
    fun `confirmUnlock 30 sets delay about 30 minutes ahead`() = runTest(dispatcher) {
        val vm = newViewModel()
        advanceUntilIdle() // 让 periodEndMillis 就绪；30min < 120min 不被封顶
        val before = System.currentTimeMillis()
        vm.confirmUnlock(30)
        verify {
            lockStateManager.setDelay(
                match { it in (before + 29 * 60_000L)..(before + 31 * 60_000L) }
            )
        }
        assertTrue(vm.uiState.value.unlocked)
    }

    @Test
    fun `confirmUnlock caps delay to period end when minutes exceed remaining`() = runTest(dispatcher) {
        // 本时段仅剩 10 分钟，但用户选「使用 30 分钟」→ 必须封顶到时段结束，不溢出下一时段
        val nearEnd = System.currentTimeMillis() + 10 * 60_000L
        every { LockScheduleCalculator.currentPeriodEnd(any(), any(), any()) } returns nearEnd
        val vm = newViewModel()
        advanceUntilIdle()
        vm.confirmUnlock(30)
        verify { lockStateManager.setDelay(nearEnd) }
        assertTrue(vm.uiState.value.unlocked)
    }

    @Test
    fun `confirmUnlock writes no delay when not in period (periodEnd null)`() = runTest(dispatcher) {
        // 不在锁屏区间：periodEndMillis 保持 null → 任何选项都不得写出无封顶延迟（杜绝溢出）
        every { LockScheduleCalculator.isInPeriod(any(), any(), any()) } returns false
        val vm = newViewModel()
        advanceUntilIdle()
        vm.confirmUnlock(30)
        vm.confirmUnlock(0)
        verify(exactly = 0) { lockStateManager.setDelay(any()) }
        assertTrue(vm.uiState.value.unlocked)
    }

    // ── 日记 ──

    @Test
    fun `saveDiary blank content is no-op`() = runTest(dispatcher) {
        val vm = newViewModel()
        vm.saveDiary("   ")
        advanceUntilIdle()
        coVerify(exactly = 0) { diaryApi.create(any()) }
    }

    @Test
    fun `saveDiary success sets diarySaved`() = runTest(dispatcher) {
        coEvery { diaryApi.create(any()) } returns ApiResponse(
            data = mockk<DiaryData>(relaxed = true)
        )
        val vm = newViewModel()
        vm.saveDiary("今晚早睡")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.diarySaved)
        assertFalse(vm.uiState.value.diarySaving)
        coVerify { diaryApi.create(match { it.content == "今晚早睡" }) }
    }

    @Test
    fun `saveDiary failure clears saving without saved flag`() = runTest(dispatcher) {
        coEvery { diaryApi.create(any()) } throws IOException("no network")
        val vm = newViewModel()
        vm.saveDiary("今晚早睡")
        advanceUntilIdle()
        assertFalse(vm.uiState.value.diarySaved)
        assertFalse(vm.uiState.value.diarySaving)
    }

    // ── 日记照片（锁屏期拍照加日记） ──

    @Test
    fun `uploadDiaryImage success appends url to diaryImages`() = runTest(dispatcher) {
        coEvery { diaryApi.uploadImage(any()) } returns ApiResponse(data = UploadImageData("http://h/x.jpg"))
        val vm = newViewModel()
        val file = File.createTempFile("diary", ".jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        vm.uploadDiaryImage(file)
        advanceUntilIdle()
        assertEquals(listOf("http://h/x.jpg"), vm.uiState.value.diaryImages)
        assertFalse(vm.uiState.value.diaryUploading)
        file.delete()
    }

    @Test
    fun `saveDiary with only photo and no text still creates with images`() = runTest(dispatcher) {
        coEvery { diaryApi.uploadImage(any()) } returns ApiResponse(data = UploadImageData("http://h/p.jpg"))
        coEvery { diaryApi.create(any()) } returns ApiResponse(data = mockk<DiaryData>(relaxed = true))
        val vm = newViewModel()
        val file = File.createTempFile("diary", ".jpg").apply { writeBytes(byteArrayOf(9)) }
        vm.uploadDiaryImage(file)
        advanceUntilIdle()
        vm.saveDiary("") // 纯照片，无文字
        advanceUntilIdle()
        assertTrue(vm.uiState.value.diarySaved)
        coVerify { diaryApi.create(match { it.images == listOf("http://h/p.jpg") }) }
        file.delete()
    }

    @Test
    fun `removeDiaryImage drops the url`() = runTest(dispatcher) {
        coEvery { diaryApi.uploadImage(any()) } returns ApiResponse(data = UploadImageData("http://h/x.jpg"))
        val vm = newViewModel()
        val file = File.createTempFile("diary", ".jpg").apply { writeBytes(byteArrayOf(1)) }
        vm.uploadDiaryImage(file)
        advanceUntilIdle()
        vm.removeDiaryImage("http://h/x.jpg")
        assertTrue(vm.uiState.value.diaryImages.isEmpty())
        file.delete()
    }

    @Test
    fun `consumeDiarySaved clears saved flag and images`() = runTest(dispatcher) {
        coEvery { diaryApi.uploadImage(any()) } returns ApiResponse(data = UploadImageData("http://h/x.jpg"))
        coEvery { diaryApi.create(any()) } returns ApiResponse(data = mockk<DiaryData>(relaxed = true))
        val vm = newViewModel()
        val file = File.createTempFile("diary", ".jpg").apply { writeBytes(byteArrayOf(1)) }
        vm.uploadDiaryImage(file)
        advanceUntilIdle()
        vm.saveDiary("hi")
        advanceUntilIdle()
        vm.consumeDiarySaved()
        assertFalse(vm.uiState.value.diarySaved)
        assertTrue(vm.uiState.value.diaryImages.isEmpty())
        file.delete()
    }
}
