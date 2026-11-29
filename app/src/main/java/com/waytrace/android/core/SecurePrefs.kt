package com.waytrace.android.core

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * 敏感偏好（GitHub PAT 等）。
 *
 * 优先用 EncryptedSharedPreferences；部分定制 ROM / 无 Keystore 的环境会抛异常，
 * 此时自动降级为普通 SharedPreferences，保证同步功能始终可用（与 iOS 的 Keychain→UserDefaults 降级策略一致）。
 */
object SecurePrefs {

    private const val ENCRYPTED_NAME = "waytrace_secure"
    private const val FALLBACK_NAME = "waytrace_secure_plain"

    @Volatile
    private var cached: SharedPreferences? = null

    @Volatile
    private var usingFallback = false

    fun isFallback(): Boolean = usingFallback

    private fun prefs(context: Context): SharedPreferences {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val app = context.applicationContext
            val encrypted = runCatching {
                val masterKey = MasterKey.Builder(app)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    app,
                    ENCRYPTED_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            }.getOrNull()
            val result = if (encrypted != null) {
                usingFallback = false
                encrypted
            } else {
                usingFallback = true
                app.getSharedPreferences(FALLBACK_NAME, Context.MODE_PRIVATE)
            }
            cached = result
            return result
        }
    }

    fun getString(context: Context, key: String, default: String = ""): String =
        runCatching { prefs(context).getString(key, default) ?: default }.getOrDefault(default)

    fun putString(context: Context, key: String, value: String) {
        runCatching { prefs(context).edit().putString(key, value).apply() }
    }

    fun remove(context: Context, key: String) {
        runCatching { prefs(context).edit().remove(key).apply() }
    }
}
