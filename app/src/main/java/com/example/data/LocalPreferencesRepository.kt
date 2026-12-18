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
    val savedPhotoKeys: Set<String> = emptySet(),
    val mutedRoomIds: Set<String> = emptySet(),
    val fcmToken: String = ""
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
        val MUTED_ROOM_IDS = stringSetPreferencesKey("muted_room_ids")
        val FCM_TOKEN = stringPreferencesKey("fcm_token")
        val CACHED_ACCOUNT_JSON = stringPreferencesKey("cached_account_json")
        val KNOWN_CONTACTS_JSON = stringPreferencesKey("known_contacts_json")
        val AVATAR_CONFIG_JSON = stringPreferencesKey("world_avatar_config_json")
    }

    val avatarConfigFlow: Flow<String> = dataStore.data.map { prefs ->
        prefs[Keys.AVATAR_CONFIG_JSON].orEmpty()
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
            savedPhotoKeys = prefs[Keys.SAVED_PHOTO_KEYS] ?: emptySet(),
            mutedRoomIds = prefs[Keys.MUTED_ROOM_IDS] ?: emptySet(),
            fcmToken = prefs[Keys.FCM_TOKEN].orEmpty()
        )
    }

    val knownContactsFlow: Flow<List<PhoneDirectoryEntry>> = dataStore.data.map { prefs ->
        parseKnownContacts(prefs[Keys.KNOWN_CONTACTS_JSON].orEmpty())
    }

    suspend fun getSnapshot(): LocalSettings = settingsFlow.first()

    suspend fun setAvatarConfigJson(json: String) {
        dataStore.edit { it[Keys.AVATAR_CONFIG_JSON] = json.take(2048) }
    }

    suspend fun getAvatarConfigJson(): String =
        dataStore.data.first()[Keys.AVATAR_CONFIG_JSON].orEmpty()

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

    suspend fun setRoomMuted(roomId: String, muted: Boolean) {
        if (roomId.isBlank()) return
        dataStore.edit { prefs ->
            val existing = prefs[Keys.MUTED_ROOM_IDS] ?: emptySet()
            prefs[Keys.MUTED_ROOM_IDS] = if (muted) {
                (existing + roomId).take(120).toSet()
            } else {
                existing - roomId
            }
        }
    }

    suspend fun setFcmToken(token: String) {
        dataStore.edit { it[Keys.FCM_TOKEN] = token }
    }

    suspend fun saveCachedUserAccount(account: UserAccount) {
        val json = org.json.JSONObject().apply {
            put("id", account.id)
            put("userId", account.userId)
            put("displayName", account.displayName)
            put("phoneNumber", account.phoneNumber)
            put("phoneKey", account.phoneKey)
            put("avatarBase64", account.avatarBase64)
            put("avatarConfigJson", account.avatarConfigJson)
            put("e2eePublicKey", account.e2eePublicKey)
            put("encryptedPrivateKey", account.encryptedPrivateKey)
            put("fcmToken", account.fcmToken)
        }.toString()
        dataStore.edit {
            it[Keys.CACHED_ACCOUNT_JSON] = json
            if (account.avatarConfigJson.isNotBlank()) {
                it[Keys.AVATAR_CONFIG_JSON] = account.avatarConfigJson.take(2048)
            }
        }
    }

    suspend fun getCachedUserAccount(uid: String): UserAccount? {
        val raw = dataStore.data.first()[Keys.CACHED_ACCOUNT_JSON].orEmpty()
        if (raw.isBlank()) return null
        return runCatching {
            val obj = org.json.JSONObject(raw)
            val cachedUid = obj.optString("userId")
            if (cachedUid != uid) return@runCatching null
            UserAccount(
                id = obj.optString("id", uid),
                userId = cachedUid,
                displayName = obj.optString("displayName"),
                phoneNumber = obj.optString("phoneNumber"),
                phoneKey = obj.optString("phoneKey"),
                avatarBase64 = obj.optString("avatarBase64"),
                avatarConfigJson = obj.optString("avatarConfigJson"),
                e2eePublicKey = obj.optString("e2eePublicKey"),
                encryptedPrivateKey = obj.optString("encryptedPrivateKey"),
                fcmToken = obj.optString("fcmToken")
            )
        }.getOrNull()
    }

    suspend fun clearCachedUserAccount() {
        dataStore.edit {
            it.remove(Keys.CACHED_ACCOUNT_JSON)
            it.remove(Keys.FCM_TOKEN)
        }
    }

    suspend fun saveKnownContact(entry: PhoneDirectoryEntry) {
        if (entry.userId.isBlank()) return
        dataStore.edit { prefs ->
            val current = parseKnownContacts(prefs[Keys.KNOWN_CONTACTS_JSON].orEmpty())
                .filterNot { it.userId == entry.userId }
            val updated = (listOf(entry) + current).take(60)
            val arr = org.json.JSONArray()
            updated.forEach { item ->
                arr.put(
                    org.json.JSONObject().apply {
                        put("id", item.id)
                        put("userId", item.userId)
                        put("phoneKey", item.phoneKey)
                        put("phoneNumber", item.phoneNumber)
                        put("displayName", item.displayName)
                        put("avatarBase64", item.avatarBase64)
                        put("e2eePublicKey", item.e2eePublicKey)
                    }
                )
            }
            prefs[Keys.KNOWN_CONTACTS_JSON] = arr.toString()
        }
    }

    private fun parseKnownContacts(raw: String): List<PhoneDirectoryEntry> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val uid = obj.optString("userId")
                    if (uid.isBlank()) continue
                    add(
                        PhoneDirectoryEntry(
                            id = obj.optString("id", obj.optString("phoneKey")),
                            userId = uid,
                            phoneKey = obj.optString("phoneKey"),
                            phoneNumber = obj.optString("phoneNumber"),
                            displayName = obj.optString("displayName"),
                            avatarBase64 = obj.optString("avatarBase64"),
                            e2eePublicKey = obj.optString("e2eePublicKey")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
