package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.util.UUID

private val Context.mewPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "mew_chat_prefs")

data class LocalSettings(
    val darkTheme: Boolean = true,
    val wallpaperIndex: Int = 0,
    val notificationsEnabled: Boolean = true,
    val instantNotifications: Boolean = true,
    val discreetNotifications: Boolean = false,
    val appLockEnabled: Boolean = false,
    val biometricLockEnabled: Boolean = false,
    val lastActiveEpochMs: Long = 0L,
    val cachedRoomId: String = "",
    val lastNotifiedClientMs: Long = 0L
)

class LocalPreferencesRepository(private val context: Context) {
    private val dataStore = context.applicationContext.mewPrefsDataStore

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val WALLPAPER_INDEX = intPreferencesKey("wallpaper_index")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val INSTANT_NOTIFICATIONS = booleanPreferencesKey("instant_notifications")
        val DISCREET_NOTIFICATIONS = booleanPreferencesKey("discreet_notifications")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        val LAST_ACTIVE_MS = longPreferencesKey("last_active_ms")
        val CACHED_ROOM_ID = stringPreferencesKey("cached_room_id")
        val LAST_NOTIFIED_CLIENT_MS = longPreferencesKey("last_notified_client_ms")
    }

    val settingsFlow: Flow<LocalSettings> = dataStore.data.map { prefs ->
        val pinHash = prefs[Keys.PIN_HASH].orEmpty()
        LocalSettings(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            wallpaperIndex = prefs[Keys.WALLPAPER_INDEX] ?: 0,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            instantNotifications = prefs[Keys.INSTANT_NOTIFICATIONS] ?: true,
            discreetNotifications = prefs[Keys.DISCREET_NOTIFICATIONS] ?: false,
            appLockEnabled = pinHash.isNotEmpty(),
            biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK] ?: false,
            lastActiveEpochMs = prefs[Keys.LAST_ACTIVE_MS] ?: 0L,
            cachedRoomId = prefs[Keys.CACHED_ROOM_ID].orEmpty(),
            lastNotifiedClientMs = prefs[Keys.LAST_NOTIFIED_CLIENT_MS] ?: 0L
        )
    }

    suspend fun getSnapshot(): LocalSettings = settingsFlow.first()

    suspend fun setDarkTheme(enabled: Boolean) {
        dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setWallpaperIndex(index: Int) {
        dataStore.edit { it[Keys.WALLPAPER_INDEX] = index.coerceIn(0, 4) }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setInstantNotifications(enabled: Boolean) {
        dataStore.edit { it[Keys.INSTANT_NOTIFICATIONS] = enabled }
    }

    suspend fun setDiscreetNotifications(enabled: Boolean) {
        dataStore.edit { it[Keys.DISCREET_NOTIFICATIONS] = enabled }
    }

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.BIOMETRIC_LOCK] = enabled }
    }

    suspend fun setPin(pin: String) {
        val salt = UUID.randomUUID().toString()
        val hash = sha256(salt + pin)
        dataStore.edit {
            it[Keys.PIN_SALT] = salt
            it[Keys.PIN_HASH] = hash
        }
    }

    suspend fun verifyPin(pin: String): Boolean {
        val prefs = dataStore.data.first()
        val salt = prefs[Keys.PIN_SALT].orEmpty()
        val expected = prefs[Keys.PIN_HASH].orEmpty()
        if (salt.isEmpty() || expected.isEmpty()) return false
        return sha256(salt + pin) == expected
    }

    suspend fun clearPin() {
        dataStore.edit {
            it.remove(Keys.PIN_SALT)
            it.remove(Keys.PIN_HASH)
            it[Keys.BIOMETRIC_LOCK] = false
        }
    }

    suspend fun updateLastActiveMs(epochMs: Long) {
        dataStore.edit { it[Keys.LAST_ACTIVE_MS] = epochMs }
    }

    suspend fun setCachedRoomId(roomId: String) {
        dataStore.edit { it[Keys.CACHED_ROOM_ID] = roomId }
    }

    suspend fun updateLastNotifiedClientMs(clientMs: Long) {
        dataStore.edit { prefs ->
            val prev = prefs[Keys.LAST_NOTIFIED_CLIENT_MS] ?: 0L
            if (clientMs > prev) {
                prefs[Keys.LAST_NOTIFIED_CLIENT_MS] = clientMs
            }
        }
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
