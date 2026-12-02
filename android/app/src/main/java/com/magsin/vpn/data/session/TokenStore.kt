package com.magsin.vpn.data.session

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Auth token storage backed by EncryptedSharedPreferences (AES256-GCM values,
 * key held in the Android Keystore). Excluded from backup in
 * data_extraction_rules.xml.
 */
@Singleton
class TokenStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs: SharedPreferences by lazy { createPrefs() }

    private fun createPrefs(): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            EncryptedSharedPreferences.create(
                context,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (e: Exception) {
            // A reset/rotated keystore entry invalidates the file. Dropping the
            // session is the only safe recovery: the user logs in again.
            context.deleteSharedPreferences(FILE_NAME)
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
    }

    @Synchronized
    fun save(token: String, username: String, recordId: String) {
        prefs.edit()
            .putString(KEY_TOKEN, token)
            .putString(KEY_USERNAME, username)
            .putString(KEY_RECORD_ID, recordId)
            .apply()
    }

    @Synchronized
    fun token(): String? = prefs.getString(KEY_TOKEN, null)

    @Synchronized
    fun username(): String? = prefs.getString(KEY_USERNAME, null)

    @Synchronized
    fun recordId(): String? = prefs.getString(KEY_RECORD_ID, null)

    @Synchronized
    fun isLoggedIn(): Boolean = !token().isNullOrBlank()

    @Synchronized
    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val FILE_NAME = "magsin_secure_prefs"
        const val KEY_TOKEN = "auth_token"
        const val KEY_USERNAME = "username"
        const val KEY_RECORD_ID = "record_id"
    }
}
