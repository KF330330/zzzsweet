package com.zzzsweet.android.core.network

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class Tokens(
    val accessToken: String,
    val refreshToken: String,
    /** unix 毫秒时间戳 */
    val expiresAt: Long,
)

/**
 * JWT 持久化（EncryptedSharedPreferences）。
 * 读写都是同步调用，供 OkHttp 拦截器在网络线程直接使用。
 */
@Singleton
class TokenStore @Inject constructor(
    @ApplicationContext context: Context,
) {

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "zzzsweet_tokens",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun get(): Tokens? {
        val access = prefs.getString(KEY_ACCESS, null) ?: return null
        val refresh = prefs.getString(KEY_REFRESH, null) ?: return null
        return Tokens(access, refresh, prefs.getLong(KEY_EXPIRES_AT, 0L))
    }

    fun save(tokens: Tokens) {
        prefs.edit {
            putString(KEY_ACCESS, tokens.accessToken)
            putString(KEY_REFRESH, tokens.refreshToken)
            putLong(KEY_EXPIRES_AT, tokens.expiresAt)
        }
    }

    fun clear() {
        prefs.edit { clear() }
    }

    fun isLoggedIn(): Boolean = get() != null

    private companion object {
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_EXPIRES_AT = "expires_at"
    }
}
