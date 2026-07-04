package com.zzzsweet.android.core.storage

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zzzsweet.android.core.network.TokenStore
import com.zzzsweet.android.core.network.Tokens
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 三个持久化 Store 的真机 instrumented 测试（DataStore / EncryptedSharedPreferences 依赖
 * Android Keystore，无法在 JVM 上跑）。对应 01 卷进程恢复组 [instr] 项。
 *
 * 运行：cd android-app && ./gradlew connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class StoresTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private lateinit var settingsStore: SettingsStore
    private lateinit var lockStateStore: LockStateStore
    private lateinit var tokenStore: TokenStore

    @Before
    fun setUp() = runBlocking {
        settingsStore = SettingsStore(context)
        lockStateStore = LockStateStore(context)
        tokenStore = TokenStore(context)
        // 清场：测试 APK 与正式数据隔离，但同一测试进程内互相隔离
        settingsStore.clear()
        lockStateStore.saveState("IDLE", null)
        lockStateStore.saveDelayEndTime(null)
        tokenStore.clear()
    }

    // ── SettingsStore ──

    @Test
    fun settingsStore_roundtrip() = runBlocking {
        val settings = LocalSettings(
            lockStartTime = "22:30",
            lockEndTime = "06:45",
            enabled = true,
            trustedEmail = "guardian@example.com",
            timezone = "Asia/Shanghai",
        )
        settingsStore.save(settings)
        assertEquals(settings, settingsStore.current())
    }

    @Test
    fun settingsStore_nullTrustedEmail_removesKey() = runBlocking {
        settingsStore.save(LocalSettings(trustedEmail = "a@b.com"))
        settingsStore.save(LocalSettings(trustedEmail = null))
        assertNull(settingsStore.current().trustedEmail)
    }

    @Test
    fun settingsStore_clear_restoresDefaults() = runBlocking {
        settingsStore.save(LocalSettings(lockStartTime = "01:00", enabled = true))
        settingsStore.clear()
        val defaults = settingsStore.current()
        assertEquals("23:00", defaults.lockStartTime)
        assertEquals("07:00", defaults.lockEndTime)
        assertFalse(defaults.enabled)
    }

    // ── LockStateStore ──

    @Test
    fun lockStateStore_roundtrip() = runBlocking {
        val lockedAt = System.currentTimeMillis()
        lockStateStore.saveState("LOCKED", lockedAt)
        lockStateStore.saveDelayEndTime(lockedAt + 600_000)
        val persisted = lockStateStore.read()
        assertEquals("LOCKED", persisted.state)
        assertEquals(lockedAt, persisted.lockedAt)
        assertEquals(lockedAt + 600_000, persisted.delayEndTime)
    }

    @Test
    fun lockStateStore_nullValues_removeKeys() = runBlocking {
        lockStateStore.saveState("LOCKED", 123L)
        lockStateStore.saveDelayEndTime(456L)
        lockStateStore.saveState("IDLE", null)
        lockStateStore.saveDelayEndTime(null)
        val persisted = lockStateStore.read()
        assertEquals("IDLE", persisted.state)
        assertNull(persisted.lockedAt)
        assertNull(persisted.delayEndTime)
    }

    // ── TokenStore（真实 Keystore 加密） ──

    @Test
    fun tokenStore_roundtrip_withRealKeystore() {
        val tokens = Tokens("access-abc", "refresh-xyz", 1_900_000_000_000L)
        tokenStore.save(tokens)
        assertEquals(tokens, tokenStore.get())
        assertTrue(tokenStore.isLoggedIn())
    }

    @Test
    fun tokenStore_clear_logsOut() {
        tokenStore.save(Tokens("a", "r", 0L))
        tokenStore.clear()
        assertNull(tokenStore.get())
        assertFalse(tokenStore.isLoggedIn())
    }
}
