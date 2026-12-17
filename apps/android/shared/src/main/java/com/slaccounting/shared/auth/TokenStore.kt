package com.slaccounting.shared.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.slaccounting.shared.models.UserDto
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class TokenStore(context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    private val prefs: SharedPreferences = run {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            "sl_accounting_secure_auth",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    var accessToken: String?
        get() = prefs.getString("access_token", null)
        set(value) = prefs.edit().putString("access_token", value).apply()

    var refreshToken: String?
        get() = prefs.getString("refresh_token", null)
        set(value) = prefs.edit().putString("refresh_token", value).apply()

    var currentUser: UserDto?
        get() {
            val raw = prefs.getString("user_json", null) ?: return null
            return runCatching { json.decodeFromString<UserDto>(raw) }.getOrNull()
        }
        set(value) {
            if (value == null) {
                prefs.edit().remove("user_json").apply()
            } else {
                prefs.edit().putString("user_json", json.encodeToString(value)).apply()
            }
        }

    fun clear() {
        prefs.edit().clear().apply()
    }
}

