package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.AppThemeStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.util.UUID

private val Context.mewPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "mew_chat_prefs")

data class LocalSettings(
    val appTheme: AppThemeStyle = AppThemeStyle.LIGHT,
    val appLanguage: AppLanguage? = null,
    val notificationsEnabled: Boolean = true,
    val instantNotifications: Boolean = true,
    val discreetNotifications: Boolean = false,
    val appLockEnabled: Boolean = false,
    val biometricLockEnabled: Boolean = false,
    val chatSoundsEnabled: Boolean = true,
    val sendReadReceipts: Boolean = true,
    val disappearingTimer: DisappearingTimer = DisappearingTimer.OFF,
    val lastActiveEpochMs: Long = 0L,
    val cachedRoomId: String = "",
    val lastNotifiedClientMs: Long = 0L,
    val savedPhotoKeys: Set<String> = emptySet()
)

class LocalPreferencesRepository(private val context: Context) {
    private val dataStore = context.applicationContext.mewPrefsDataStore

    private object Keys {
        val APP_THEME = stringPreferencesKey("app_theme")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val INSTANT_NOTIFICATIONS = booleanPreferencesKey("instant_notifications")
        val DISCREET_NOTIFICATIONS = booleanPreferencesKey("discreet_notifications")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        val CHAT_SOUNDS_ENABLED = booleanPreferencesKey("chat_sounds_enabled")
        val SEND_READ_RECEIPTS = booleanPreferencesKey("send_read_receipts")
        val DISAPPEARING_TIMER = stringPreferencesKey("disappearing_timer")
        val LAST_ACTIVE_MS = longPreferencesKey("last_active_ms")
        val CACHED_ROOM_ID = stringPreferencesKey("cached_room_id")
        val LAST_NOTIFIED_CLIENT_MS = longPreferencesKey("last_notified_client_ms")
        val SAVED_PHOTO_KEYS = stringSetPreferencesKey("saved_photo_keys")
    }

    val settingsFlow: Flow<LocalSettings> = dataStore.data.map { prefs ->
        val pinHash = prefs[Keys.PIN_HASH].orEmpty()
        LocalSettings(
            appTheme = AppThemeStyle.fromKey(prefs[Keys.APP_THEME]),
            appLanguage = AppLanguage.fromCode(prefs[Keys.APP_LANGUAGE]),
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            instantNotifications = prefs[Keys.INSTANT_NOTIFICATIONS] ?: true,
            discreetNotifications = prefs[Keys.DISCREET_NOTIFICATIONS] ?: false,
            appLockEnabled = pinHash.isNotEmpty(),
            biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK] ?: false,
            chatSoundsEnabled = prefs[Keys.CHAT_SOUNDS_ENABLED] ?: true,
            sendReadReceipts = prefs[Keys.SEND_READ_RECEIPTS] ?: true,
            disappearingTimer = DisappearingTimer.fromKey(prefs[Keys.DISAPPEARING_TIMER]),
            lastActiveEpochMs = prefs[Keys.LAST_ACTIVE_MS] ?: 0L,
            cachedRoomId = prefs[Keys.CACHED_ROOM_ID].orEmpty(),
            lastNotifiedClientMs = prefs[Keys.LAST_NOTIFIED_CLIENT_MS] ?: 0L,
            savedPhotoKeys = prefs[Keys.SAVED_PHOTO_KEYS] ?: emptySet()
        )
    }

    suspend fun getSnapshot(): LocalSettings = settingsFlow.first()

    suspend fun setAppTheme(theme: AppThemeStyle) {
        dataStore.edit { it[Keys.APP_THEME] = theme.key }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        dataStore.edit { it[Keys.APP_LANGUAGE] = language.code }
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

    suspend fun setChatSoundsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.CHAT_SOUNDS_ENABLED] = enabled }
    }

    suspend fun setSendReadReceipts(enabled: Boolean) {
        dataStore.edit { it[Keys.SEND_READ_RECEIPTS] = enabled }
    }

    suspend fun setDisappearingTimer(timer: DisappearingTimer) {
        dataStore.edit { it[Keys.DISAPPEARING_TIMER] = timer.key }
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

    fun photoKeyFor(base64: String): String = sha256(base64.take(2048) + ":" + base64.length).take(24)

    suspend fun markPhotoSaved(photoKey: String) {
        dataStore.edit { prefs ->
            val existing = prefs[Keys.SAVED_PHOTO_KEYS] ?: emptySet()
            prefs[Keys.SAVED_PHOTO_KEYS] = (existing + photoKey).take(500).toSet()
        }
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
