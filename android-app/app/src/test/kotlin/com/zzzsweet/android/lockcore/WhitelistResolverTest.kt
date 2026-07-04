package com.zzzsweet.android.lockcore

import android.content.Context
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * WhitelistResolver 白名单解析测试：默认拨号/短信/输入法动态解析、固定包名、60s 缓存、异常隔离。
 * 对应 01 卷 AND-WL 组的 [unit] 项（真机行为见 [manual] 用例）。
 */
class WhitelistResolverTest {

    private lateinit var context: Context
    private lateinit var telecomManager: TelecomManager
    private lateinit var inputMethodManager: InputMethodManager
    private lateinit var resolver: WhitelistResolver

    @Before
    fun setUp() {
        context = mockk()
        telecomManager = mockk()
        inputMethodManager = mockk()
        mockkStatic(Telephony.Sms::class)

        every { context.getSystemService(Context.TELECOM_SERVICE) } returns telecomManager
        every { context.getSystemService(Context.INPUT_METHOD_SERVICE) } returns inputMethodManager
        every { telecomManager.defaultDialerPackage } returns "com.miui.dialer"
        every { Telephony.Sms.getDefaultSmsPackage(any()) } returns "com.miui.sms"
        val ime = mockk<InputMethodInfo> { every { packageName } returns "com.sohu.inputmethod.sogou" }
        every { inputMethodManager.enabledInputMethodList } returns listOf(ime)

        resolver = WhitelistResolver(context)
    }

    @After
    fun tearDown() {
        unmockkStatic(Telephony.Sms::class)
    }

    @Test
    fun `resolves default dialer, sms app and enabled IMEs`() {
        val allowed = resolver.allowedPackages()
        assertTrue(allowed.contains("com.miui.dialer"))
        assertTrue(allowed.contains("com.miui.sms"))
        assertTrue(allowed.contains("com.sohu.inputmethod.sogou"))
    }

    @Test
    fun `always contains known incall and system ignored packages`() {
        val allowed = resolver.allowedPackages()
        // 厂商 InCallUI（来电界面可能是独立包）
        assertTrue(allowed.contains("com.android.incallui"))
        assertTrue(allowed.contains("com.android.phone"))
        // 系统 UI / 权限弹窗不算离开锁屏
        assertTrue(allowed.contains("com.android.systemui"))
        assertTrue(allowed.contains("android"))
    }

    @Test
    fun `always allows known system camera packages for in-lock diary photos`() {
        // 动态默认相机解析在单测里因 packageManager 未打桩会被 runCatching 吞掉，
        // 已知相机包仍应恒定加入，保证锁屏期间系统相机被放行
        val allowed = resolver.allowedPackages()
        assertTrue(allowed.contains("com.android.camera"))
        assertTrue(allowed.contains("com.google.android.GoogleCamera"))
    }

    @Test
    fun `one source failing does not break the others`() {
        every { context.getSystemService(Context.TELECOM_SERVICE) } throws SecurityException("denied")
        val allowed = resolver.allowedPackages()
        assertFalse(allowed.contains("com.miui.dialer"))
        // 其余来源不受影响
        assertTrue(allowed.contains("com.miui.sms"))
        assertTrue(allowed.contains("com.android.systemui"))
    }

    @Test
    fun `second call within TTL uses cache without re-querying system services`() {
        resolver.allowedPackages()
        resolver.allowedPackages()
        verify(exactly = 1) { telecomManager.defaultDialerPackage }
    }

    @Test
    fun `invalidate forces re-resolve and picks up new default dialer`() {
        assertTrue(resolver.allowedPackages().contains("com.miui.dialer"))
        every { telecomManager.defaultDialerPackage } returns "com.other.dialer"
        resolver.invalidate()
        val allowed = resolver.allowedPackages()
        assertTrue("更换默认拨号器后应解析到新包", allowed.contains("com.other.dialer"))
        verify(exactly = 2) { telecomManager.defaultDialerPackage }
    }
}
