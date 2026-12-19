package com.example.gamezone.fps

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.fpsSettingsDataStore by preferencesDataStore(name = "strike_zone_fps_settings")

// Persists player FPS settings and weapon/crosshair loadout using Jetpack DataStore
class FpsSettingsStore(private val context: Context) {
    private object Keys {
        val LOOK_SENS = floatPreferencesKey("fps_look_sensitivity")
        val ADS_SENS = floatPreferencesKey("fps_ads_sensitivity")
        val BASE_FOV = floatPreferencesKey("fps_base_fov")
        val INVERT_Y = booleanPreferencesKey("fps_invert_y")
        val GRAPHICS = stringPreferencesKey("fps_graphics_quality")
        val LEFT_HANDED = booleanPreferencesKey("fps_left_handed")
        val SHOW_FPS = booleanPreferencesKey("fps_show_fps")
        val VIBRATION = booleanPreferencesKey("fps_vibration_enabled")
        // Loadout keys
        val PRIMARY_WEAPON = stringPreferencesKey("fps_loadout_primary")
        val SECONDARY_WEAPON = stringPreferencesKey("fps_loadout_secondary")
        val CROSSHAIR_COLOR = stringPreferencesKey("fps_loadout_crosshair_color")
        // Weapon attachment toggles (gated by player level at runtime)
        val EXT_MAG = booleanPreferencesKey("fps_loadout_ext_mag")
        val SILENCER = booleanPreferencesKey("fps_loadout_silencer")
        val SCOPE = booleanPreferencesKey("fps_loadout_scope")
    }

    val settingsFlow: Flow<FpsSettings> = context.fpsSettingsDataStore.data.map { prefs ->
        FpsSettings(
            lookSensitivity = (prefs[Keys.LOOK_SENS] ?: 0.22f).coerceIn(0.08f, 0.50f),
            adsSensitivity = (prefs[Keys.ADS_SENS] ?: 0.12f).coerceIn(0.04f, 0.35f),
            baseFovDeg = (prefs[Keys.BASE_FOV] ?: 72f).coerceIn(58f, 92f),
            invertY = prefs[Keys.INVERT_Y] ?: false,
            graphicsQuality = GraphicsQuality.fromKey(prefs[Keys.GRAPHICS]),
            leftHanded = prefs[Keys.LEFT_HANDED] ?: false,
            showFps = prefs[Keys.SHOW_FPS] ?: true,
            vibrationEnabled = prefs[Keys.VIBRATION] ?: true
        )
    }

    val loadoutFlow: Flow<FpsLoadout> = context.fpsSettingsDataStore.data.map { prefs ->
        val rawPrimary = FpsWeapon.fromKey(prefs[Keys.PRIMARY_WEAPON])
        val safePrimary = if (rawPrimary.slot == FpsWeaponSlot.PRIMARY) rawPrimary else FpsWeapon.RIFLE
        val rawSecondary = FpsWeapon.fromKey(prefs[Keys.SECONDARY_WEAPON])
        val safeSecondary = if (rawSecondary.slot == FpsWeaponSlot.SECONDARY) rawSecondary else FpsWeapon.PISTOL
        FpsLoadout(
            primaryWeapon = safePrimary,
            secondaryWeapon = safeSecondary,
            crosshairColor = FpsCrosshairColor.fromKey(prefs[Keys.CROSSHAIR_COLOR]),
            extendedMagEnabled = prefs[Keys.EXT_MAG] ?: false,
            silencerEnabled = prefs[Keys.SILENCER] ?: false,
            scopeEnabled = prefs[Keys.SCOPE] ?: false
        )
    }

    suspend fun save(settings: FpsSettings) {
        context.fpsSettingsDataStore.edit { prefs ->
            prefs[Keys.LOOK_SENS] = settings.lookSensitivity.coerceIn(0.08f, 0.50f)
            prefs[Keys.ADS_SENS] = settings.adsSensitivity.coerceIn(0.04f, 0.35f)
            prefs[Keys.BASE_FOV] = settings.baseFovDeg.coerceIn(58f, 92f)
            prefs[Keys.INVERT_Y] = settings.invertY
            prefs[Keys.GRAPHICS] = settings.graphicsQuality.key
            prefs[Keys.LEFT_HANDED] = settings.leftHanded
            prefs[Keys.SHOW_FPS] = settings.showFps
            prefs[Keys.VIBRATION] = settings.vibrationEnabled
        }
    }

    suspend fun saveLoadout(loadout: FpsLoadout) {
        context.fpsSettingsDataStore.edit { prefs ->
            prefs[Keys.PRIMARY_WEAPON] = loadout.primaryWeapon.name
            prefs[Keys.SECONDARY_WEAPON] = loadout.secondaryWeapon.name
            prefs[Keys.CROSSHAIR_COLOR] = loadout.crosshairColor.key
            prefs[Keys.EXT_MAG] = loadout.extendedMagEnabled
            prefs[Keys.SILENCER] = loadout.silencerEnabled
            prefs[Keys.SCOPE] = loadout.scopeEnabled
        }
    }
}
