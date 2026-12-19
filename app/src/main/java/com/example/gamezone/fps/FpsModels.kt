package com.example.gamezone.fps

import androidx.compose.ui.graphics.Color
import com.google.firebase.Timestamp

const val FPS_ROOM_AUTO_EXPIRE_MS = 15L * 60L * 1000L
const val FPS_PICKUP_RESPAWN_MS = 18_000L
const val FPS_UAV_STREAK_REQ = 3
const val FPS_UAV_DURATION_SEC = 10f
const val FPS_GRENADE_MAX = 2
const val FPS_GRENADE_RADIUS = 8.5f
const val FPS_GRENADE_MAX_DMG = 105
const val FPS_GRENADE_FUSE_SEC = 1.65f
const val FPS_CTF_TARGET_CAPTURES = 3

// Selectable 3D arenas with distinct layouts and lighting themes
enum class FpsMapId(
    val key: String,
    val label: String,
    val shortLabel: String,
    val tag: String,
    val description: String
) {
    SANDSTONE("SANDSTONE", "Sandstone", "SAND", "BALANCED", "96m desert compound with mid deck & arches"),
    WAREHOUSE("WAREHOUSE", "Warehouse CQB", "CQB", "TIGHT CQB", "56m close-quarters depot & container lanes"),
    RIDGE_OUTPOST("RIDGE_OUTPOST", "Ridge Outpost", "RIDGE", "SNIPER", "116m open valley with elevated sniper towers");

    companion object {
        fun fromKey(raw: String?): FpsMapId =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: SANDSTONE
    }
}

// Selectable game modes in Strike Zone 3D (synced across lobby and online matches)
enum class FpsGameMode(
    val key: String,
    val label: String,
    val shortLabel: String,
    val description: String,
    val isFreeForAll: Boolean
) {
    TDM("TDM", "Team Deathmatch", "TDM", "Blue CT vs Amber T", isFreeForAll = false),
    CTF("CTF", "Capture the Flag", "CTF", "Steal enemy flag & return home", isFreeForAll = false),
    FFA("FFA", "Free-for-All", "FFA", "Every player for themselves", isFreeForAll = true),
    GUN_GAME("GUN_GAME", "Gun Game", "GUN", "6-weapon kill ladder to Knife", isFreeForAll = true);

    companion object {
        fun fromKey(raw: String?): FpsGameMode =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: TDM
    }
}

enum class FpsWeaponSlot { PRIMARY, SECONDARY, MELEE }

// Bot difficulty presets controlling reaction speed, accuracy, movement, and burst cadence
enum class BotDifficulty(
    val key: String,
    val label: String,
    val reactionMinMs: Long,
    val reactionMaxMs: Long,
    val accuracyScale: Float,
    val moveSpeed: Float,
    val burstCount: Int,
    val burstGapMs: Long,
    val burstCooldownMinMs: Long,
    val burstCooldownMaxMs: Long
) {
    EASY(
        key = "EASY",
        label = "Easy",
        reactionMinMs = 650L,
        reactionMaxMs = 1100L,
        accuracyScale = 0.55f,
        moveSpeed = 3.6f,
        burstCount = 2,
        burstGapMs = 210L,
        burstCooldownMinMs = 950L,
        burstCooldownMaxMs = 1450L
    ),
    NORMAL(
        key = "NORMAL",
        label = "Normal",
        reactionMinMs = 360L,
        reactionMaxMs = 680L,
        accuracyScale = 0.85f,
        moveSpeed = 4.9f,
        burstCount = 3,
        burstGapMs = 150L,
        burstCooldownMinMs = 600L,
        burstCooldownMaxMs = 980L
    ),
    HARD(
        key = "HARD",
        label = "Hard",
        reactionMinMs = 160L,
        reactionMaxMs = 340L,
        accuracyScale = 1.22f,
        moveSpeed = 5.9f,
        burstCount = 4,
        burstGapMs = 115L,
        burstCooldownMinMs = 380L,
        burstCooldownMaxMs = 680L
    );

    companion object {
        fun fromKey(raw: String?): BotDifficulty =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: NORMAL
    }
}

// Live graphics preset controlling shadows and particle counts
enum class GraphicsQuality(
    val key: String,
    val label: String,
    val enableShadows: Boolean,
    val sparkMultiplier: Float
) {
    LOW("LOW", "Low", enableShadows = false, sparkMultiplier = 0.35f),
    MEDIUM("MEDIUM", "Medium", enableShadows = true, sparkMultiplier = 0.7f),
    HIGH("HIGH", "High", enableShadows = true, sparkMultiplier = 1.25f);

    companion object {
        fun fromKey(raw: String?): GraphicsQuality =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: HIGH
    }
}

// DataStore-persisted player FPS controls and display preferences
data class FpsSettings(
    val lookSensitivity: Float = 0.22f,
    val adsSensitivity: Float = 0.12f,
    val baseFovDeg: Float = 72f,
    val invertY: Boolean = false,
    val graphicsQuality: GraphicsQuality = GraphicsQuality.HIGH,
    val leftHanded: Boolean = false,
    val showFps: Boolean = true,
    val vibrationEnabled: Boolean = true
)

// Selectable crosshair colors saved in the player's DataStore loadout
enum class FpsCrosshairColor(val key: String, val label: String, val colorHex: Long) {
    GREEN("GREEN", "Green", 0xFF22C55E),
    CYAN("CYAN", "Cyan", 0xFF38BDF8),
    AMBER("AMBER", "Amber", 0xFFFDE047),
    RED("RED", "Red", 0xFFEF4444),
    PINK("PINK", "Pink", 0xFFF472B6),
    WHITE("WHITE", "White", 0xFFFFFFFF);

    val color: Color get() = Color(colorHex)

    companion object {
        fun fromKey(raw: String?): FpsCrosshairColor =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: GREEN
    }
}

// Level-unlocked tactical weapon attachments selectable in Loadout
enum class FpsAttachmentId(
    val key: String,
    val label: String,
    val shortLabel: String,
    val description: String,
    val unlockLevel: Int
) {
    EXT_MAG("EXT_MAG", "Extended Mag", "EXT MAG", "+35% magazine capacity (+0.12s reload)", unlockLevel = 2),
    SILENCER("SILENCER", "Silencer", "SILENCER", "Muffled shot, -12% recoil, lower flash", unlockLevel = 3),
    SCOPE("SCOPE", "Tactical Scope", "SCOPE", "-28% ADS FOV zoom, -45% ADS spread", unlockLevel = 4);

    fun isUnlocked(level: Int): Boolean = level >= unlockLevel
}

// DataStore-persisted weapon loadout, attachments, and crosshair customization
data class FpsLoadout(
    val primaryWeapon: FpsWeapon = FpsWeapon.RIFLE,
    val secondaryWeapon: FpsWeapon = FpsWeapon.PISTOL,
    val crosshairColor: FpsCrosshairColor = FpsCrosshairColor.GREEN,
    val extendedMagEnabled: Boolean = false,
    val silencerEnabled: Boolean = false,
    val scopeEnabled: Boolean = false
) {
    fun slotWeapons(): List<FpsWeapon> = listOf(primaryWeapon, secondaryWeapon, FpsWeapon.KNIFE)

    fun hasActiveExtMag(level: Int): Boolean = extendedMagEnabled && FpsAttachmentId.EXT_MAG.isUnlocked(level)
    fun hasActiveSilencer(level: Int): Boolean = silencerEnabled && FpsAttachmentId.SILENCER.isUnlocked(level)
    fun hasActiveScope(level: Int): Boolean = scopeEnabled && FpsAttachmentId.SCOPE.isUnlocked(level)

    fun effectiveMagSize(weapon: FpsWeapon, level: Int): Int {
        if (weapon.isMelee || !hasActiveExtMag(level)) return weapon.magSize
        return kotlin.math.ceil(weapon.magSize * 1.35f).toInt()
    }

    fun effectiveReloadMs(weapon: FpsWeapon, level: Int): Long {
        if (weapon.isMelee || !hasActiveExtMag(level)) return weapon.reloadMs
        return weapon.reloadMs + 120L
    }

    fun effectiveAdsFov(weapon: FpsWeapon, level: Int): Float {
        if (weapon.isMelee || weapon.isFullScope || !hasActiveScope(level)) return weapon.adsFov
        return (weapon.adsFov * 0.72f).coerceAtLeast(24f)
    }

    fun effectiveAdsSpread(weapon: FpsWeapon, level: Int): Float {
        if (weapon.isMelee || !hasActiveScope(level)) return weapon.adsSpreadDeg
        return weapon.adsSpreadDeg * 0.55f
    }

    fun effectiveRecoilPitch(weapon: FpsWeapon, level: Int): Float {
        if (weapon.isMelee || !hasActiveSilencer(level)) return weapon.recoilKickPitch
        return weapon.recoilKickPitch * 0.88f
    }
}

// Capture the Flag status synced in `/fpsRooms/{roomId}.ctfState`
enum class FpsFlagStatus(val key: String) {
    HOME("HOME"),
    CARRIED("CARRIED"),
    DROPPED("DROPPED");

    companion object {
        fun fromKey(raw: String?): FpsFlagStatus =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: HOME
    }
}

data class FpsFlagState(
    val team: FpsTeam,
    val status: FpsFlagStatus = FpsFlagStatus.HOME,
    val x: Float = 0f,
    val z: Float = 0f,
    val carrierUid: String = ""
) {
    fun encode(): String = listOf(
        status.key,
        "%.1f".format(java.util.Locale.US, x),
        "%.1f".format(java.util.Locale.US, z),
        carrierUid.replace("|", "").replace(",", "").take(64)
    ).joinToString(",")

    companion object {
        fun decode(team: FpsTeam, raw: String?): FpsFlagState? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split(",")
            if (parts.size < 3) return null
            return runCatching {
                FpsFlagState(
                    team = team,
                    status = FpsFlagStatus.fromKey(parts[0]),
                    x = parts[1].toFloat(),
                    z = parts[2].toFloat(),
                    carrierUid = parts.getOrNull(3).orEmpty()
                )
            }.getOrNull()
        }

        fun encodePair(alpha: FpsFlagState, bravo: FpsFlagState): String =
            "${alpha.encode()}|${bravo.encode()}"

        fun decodePair(raw: String?): Pair<FpsFlagState, FpsFlagState>? {
            if (raw.isNullOrBlank()) return null
            val halves = raw.split("|")
            if (halves.size < 2) return null
            val a = decode(FpsTeam.ALPHA, halves[0]) ?: return null
            val b = decode(FpsTeam.BRAVO, halves[1]) ?: return null
            return a to b
        }
    }
}

enum class FpsConnectionState(val label: String) {
    LOCAL("LOCAL"),
    CONNECTED("ONLINE"),
    RECONNECTING("RECONNECTING"),
    OFFLINE("OFFLINE")
}

// Daily mission blueprint stored and progressed per UTC date in `/fpsMissions/{userId}`
data class FpsMissionDef(
    val id: String,
    val title: String,
    val description: String,
    val target: Int,
    val xpReward: Int
)

object FpsMissionCatalog {
    const val ID_PLAY_2 = "play_2"
    const val ID_KILLS_15 = "kills_15"
    const val ID_HEADSHOTS_10 = "headshots_10"
    const val ID_WIN_3 = "win_3"

    val dailyMissions: List<FpsMissionDef> = listOf(
        FpsMissionDef(ID_PLAY_2, "Active Duty", "Complete 2 matches", target = 2, xpReward = 150),
        FpsMissionDef(ID_KILLS_15, "Sharp Shooter", "Score 15 eliminations", target = 15, xpReward = 200),
        FpsMissionDef(ID_HEADSHOTS_10, "Headhunter", "Land 10 headshots", target = 10, xpReward = 250),
        FpsMissionDef(ID_WIN_3, "Match Winner", "Win 3 matches", target = 3, xpReward = 350)
    )

    fun byId(id: String): FpsMissionDef? = dailyMissions.firstOrNull { it.id == id }
}

data class FpsDailyMissionsDoc(
    val userId: String = "",
    val dateKey: String = "",
    val matchesPlayed: Int = 0,
    val kills: Int = 0,
    val headshots: Int = 0,
    val wins: Int = 0,
    val claimedIds: List<String> = emptyList(),
    val updatedAt: Timestamp? = null
) {
    fun progressFor(missionId: String): Int = when (missionId) {
        FpsMissionCatalog.ID_PLAY_2 -> matchesPlayed
        FpsMissionCatalog.ID_KILLS_15 -> kills
        FpsMissionCatalog.ID_HEADSHOTS_10 -> headshots
        FpsMissionCatalog.ID_WIN_3 -> wins
        else -> 0
    }

    fun isComplete(def: FpsMissionDef): Boolean = progressFor(def.id) >= def.target
    fun isClaimed(def: FpsMissionDef): Boolean = def.id in claimedIds
}

enum class FpsPickupType(val key: String, val label: String) {
    HEALTH("HEALTH", "+HP"),
    AMMO("AMMO", "AMMO")
}

data class FpsPickupSpot(
    val id: Int,
    val type: FpsPickupType,
    val x: Float,
    val y: Float,
    val z: Float
)

data class FpsPickupState(
    val spot: FpsPickupSpot,
    val available: Boolean = true,
    val respawnAtMs: Long = 0L
)

// Active parabolic 3D frag grenade projectile
data class FpsGrenade(
    val id: Long,
    val ownerUid: String,
    val ownerName: String,
    val ownerTeam: FpsTeam,
    var x: Float,
    var y: Float,
    var z: Float,
    var vx: Float,
    var vy: Float,
    var vz: Float,
    var fuseSec: Float = FPS_GRENADE_FUSE_SEC,
    var spinDeg: Float = 0f,
    val isRemoteVisualOnly: Boolean = false
)

// Red arc indicator pointing toward the world direction of incoming damage
data class FpsDamageIndicator(
    val relativeAngleDeg: Float = 0f,
    val alpha: Float = 0f
)

// Shown during respawn wait so players know who eliminated them and with what weapon
data class FpsDeathRecap(
    val killerName: String = "",
    val killerTeam: FpsTeam = FpsTeam.BRAVO,
    val weaponName: String = "RIFLE",
    val headshot: Boolean = false
)

// Firestore-backed XP, level, and combat stats for global leaderboard
data class FpsStats(
    val userId: String = "",
    val displayName: String = "Player",
    val avatarBase64: String = "",
    val xp: Int = 0,
    val level: Int = 1,
    val kills: Int = 0,
    val deaths: Int = 0,
    val headshots: Int = 0,
    val shotsHit: Int = 0,
    val matchesPlayed: Int = 0,
    val matchesWon: Int = 0,
    val bestStreak: Int = 0,
    val updatedAt: Timestamp? = null
) {
    val kdRatio: Float
        get() = if (deaths <= 0) kills.toFloat() else kills.toFloat() / deaths.toFloat()

    val headshotPercent: Int
        get() = if (kills <= 0) 0 else ((headshots * 100f) / kills).toInt().coerceIn(0, 100)

    val winRatePercent: Int
        get() = if (matchesPlayed <= 0) 0 else ((matchesWon * 100f) / matchesPlayed).toInt().coerceIn(0, 100)

    val xpPerLevel: Int get() = 500
    val xpIntoLevel: Int get() = xp % xpPerLevel
    val xpProgress: Float get() = (xpIntoLevel.toFloat() / xpPerLevel).coerceIn(0f, 1f)

    companion object {
        fun computeLevel(xp: Int): Int = (xp.coerceAtLeast(0) / 500) + 1
    }
}

enum class FpsTeam(val key: String, val label: String, val shortLabel: String, val colorHex: Long) {
    ALPHA("ALPHA", "Blue Squad (CT)", "CT", 0xFF38BDF8),
    BRAVO("BRAVO", "Amber Squad (T)", "T", 0xFFF59E0B);

    val color: Color get() = Color(colorHex)
    fun opposite(): FpsTeam = if (this == ALPHA) BRAVO else ALPHA

    companion object {
        fun fromKey(raw: String?): FpsTeam =
            if (raw?.uppercase() == "BRAVO" || raw?.uppercase() == "T") BRAVO else ALPHA
    }
}

enum class FpsMatchSize(
    val teamSize: Int,
    val label: String,
    val totalSlots: Int,
    val targetKills: Int
) {
    V1(1, "1v1", 2, 8),
    V2(2, "2v2", 4, 14),
    V3(3, "3v3", 6, 20),
    V4(4, "4v4", 8, 25);

    companion object {
        fun fromTeamSize(size: Int): FpsMatchSize =
            entries.firstOrNull { it.teamSize == size } ?: V2
    }
}

enum class FpsWeapon(
    val id: Int,
    val label: String,
    val shortName: String,
    val slot: FpsWeaponSlot,
    val damage: Int,
    val headshotMultiplier: Float,
    val fireIntervalMs: Long,
    val magSize: Int,
    val reloadMs: Long,
    val adsFov: Float,
    val baseSpreadDeg: Float,
    val adsSpreadDeg: Float,
    val pellets: Int,
    val recoilKickPitch: Float,
    val isFullScope: Boolean,
    val isMelee: Boolean,
    val maxRange: Float,
    val moveSpeedBonus: Float
) {
    RIFLE(
        id = 0,
        label = "AKR-12 Rifle",
        shortName = "RIFLE",
        slot = FpsWeaponSlot.PRIMARY,
        damage = 28,
        headshotMultiplier = 1.9f,
        fireIntervalMs = 115L,
        magSize = 30,
        reloadMs = 1350L,
        adsFov = 46f,
        baseSpreadDeg = 1.4f,
        adsSpreadDeg = 0.25f,
        pellets = 1,
        recoilKickPitch = 1.15f,
        isFullScope = false,
        isMelee = false,
        maxRange = 110f,
        moveSpeedBonus = 0f
    ),
    SHOTGUN(
        id = 1,
        label = "M870 Tactical",
        shortName = "SHOTGUN",
        slot = FpsWeaponSlot.PRIMARY,
        damage = 19,
        headshotMultiplier = 1.6f,
        fireIntervalMs = 680L,
        magSize = 8,
        reloadMs = 1750L,
        adsFov = 54f,
        baseSpreadDeg = 5.4f,
        adsSpreadDeg = 3.2f,
        pellets = 6,
        recoilKickPitch = 4.2f,
        isFullScope = false,
        isMelee = false,
        maxRange = 36f,
        moveSpeedBonus = -0.35f
    ),
    SNIPER(
        id = 2,
        label = "AWM Sniper",
        shortName = "SNIPER",
        slot = FpsWeaponSlot.PRIMARY,
        damage = 96,
        headshotMultiplier = 2.0f,
        fireIntervalMs = 1180L,
        magSize = 5,
        reloadMs = 2000L,
        adsFov = 21f,
        baseSpreadDeg = 5.5f,
        adsSpreadDeg = 0.05f,
        pellets = 1,
        recoilKickPitch = 5.8f,
        isFullScope = true,
        isMelee = false,
        maxRange = 160f,
        moveSpeedBonus = -0.65f
    ),
    SMG(
        id = 3,
        label = "MP5-K SMG",
        shortName = "SMG",
        slot = FpsWeaponSlot.PRIMARY,
        damage = 19,
        headshotMultiplier = 1.75f,
        fireIntervalMs = 74L,
        magSize = 35,
        reloadMs = 1120L,
        adsFov = 50f,
        baseSpreadDeg = 2.3f,
        adsSpreadDeg = 0.75f,
        pellets = 1,
        recoilKickPitch = 0.78f,
        isFullScope = false,
        isMelee = false,
        maxRange = 68f,
        moveSpeedBonus = 0.55f
    ),
    PISTOL(
        id = 4,
        label = "USP-T Pistol",
        shortName = "PISTOL",
        slot = FpsWeaponSlot.SECONDARY,
        damage = 24,
        headshotMultiplier = 2.0f,
        fireIntervalMs = 215L,
        magSize = 12,
        reloadMs = 960L,
        adsFov = 56f,
        baseSpreadDeg = 1.8f,
        adsSpreadDeg = 0.45f,
        pellets = 1,
        recoilKickPitch = 1.35f,
        isFullScope = false,
        isMelee = false,
        maxRange = 58f,
        moveSpeedBonus = 0.8f
    ),
    KNIFE(
        id = 5,
        label = "Tactical Knife",
        shortName = "KNIFE",
        slot = FpsWeaponSlot.MELEE,
        damage = 65,
        headshotMultiplier = 1.6f,
        fireIntervalMs = 380L,
        magSize = 1,
        reloadMs = 0L,
        adsFov = 68f,
        baseSpreadDeg = 0.5f,
        adsSpreadDeg = 0.5f,
        pellets = 1,
        recoilKickPitch = 0.0f,
        isFullScope = false,
        isMelee = true,
        maxRange = 3.8f,
        moveSpeedBonus = 1.25f
    );

    companion object {
        val primaryOptions: List<FpsWeapon> = entries.filter { it.slot == FpsWeaponSlot.PRIMARY }
        val secondaryOptions: List<FpsWeapon> = entries.filter { it.slot == FpsWeaponSlot.SECONDARY }
        // Balanced Gun Game kill progression ladder ending on a Knife finish
        val gunGameLadder: List<FpsWeapon> = listOf(SMG, RIFLE, SHOTGUN, SNIPER, PISTOL, KNIFE)

        fun fromId(id: Int): FpsWeapon = entries.firstOrNull { it.id == id } ?: RIFLE
        fun fromKey(raw: String?): FpsWeapon =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) || it.shortName.equals(raw, ignoreCase = true) } ?: RIFLE
    }
}

data class FpsPlayerState(
    val uid: String,
    val name: String,
    val team: FpsTeam,
    val isBot: Boolean = false,
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val yawDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val hp: Int = 100,
    val alive: Boolean = true,
    val weaponId: Int = 0,
    val kills: Int = 0,
    val deaths: Int = 0,
    val lastShotMs: Long = 0L,
    val walkPhase: Float = 0f,
    val respawnTimerSec: Float = 0f,
    val hitFlash: Float = 0f,
    val crouchAmount: Float = 0f
) {
    /** Compact network packet for Firestore per-player sync. */
    fun encodePacket(): String {
        val safeName = name.replace("|", "").replace(",", "").take(18)
        return listOf(
            safeName,
            team.key,
            "%.2f".format(java.util.Locale.US, x),
            "%.2f".format(java.util.Locale.US, y),
            "%.2f".format(java.util.Locale.US, z),
            "%.1f".format(java.util.Locale.US, yawDeg),
            "%.1f".format(java.util.Locale.US, pitchDeg),
            hp.coerceIn(0, 100).toString(),
            if (alive) "1" else "0",
            weaponId.toString(),
            kills.toString(),
            deaths.toString(),
            lastShotMs.toString(),
            if (isBot) "1" else "0"
        ).joinToString(",")
    }

    companion object {
        fun decodePacket(uid: String, raw: String): FpsPlayerState? {
            val parts = raw.split(",")
            if (parts.size < 13) return null
            return runCatching {
                FpsPlayerState(
                    uid = uid,
                    name = parts[0].ifBlank { "Player" },
                    team = FpsTeam.fromKey(parts[1]),
                    x = parts[2].toFloat(),
                    y = parts[3].toFloat(),
                    z = parts[4].toFloat(),
                    yawDeg = parts[5].toFloat(),
                    pitchDeg = parts[6].toFloat(),
                    hp = parts[7].toInt().coerceIn(0, 100),
                    alive = parts[8] == "1",
                    weaponId = parts[9].toInt().coerceIn(0, FpsWeapon.entries.lastIndex),
                    kills = parts[10].toInt().coerceAtLeast(0),
                    deaths = parts[11].toInt().coerceAtLeast(0),
                    lastShotMs = parts[12].toLong().coerceAtLeast(0L),
                    isBot = parts.getOrNull(13) == "1"
                )
            }.getOrNull()
        }
    }
}

data class FpsRoomDoc(
    val roomId: String = "",
    val hostUid: String = "",
    val teamSize: Int = 2,
    val status: String = "WAITING",
    val gameMode: String = FpsGameMode.TDM.key,
    val mapId: String = FpsMapId.SANDSTONE.key,
    val mapVotes: Map<String, String> = emptyMap(),
    val ctfState: String = "",
    val botDifficulty: String = BotDifficulty.NORMAL.key,
    val alphaScore: Int = 0,
    val bravoScore: Int = 0,
    val targetKills: Int = 14,
    val memberUids: List<String> = emptyList(),
    val teamMap: Map<String, String> = emptyMap(),
    val nameMap: Map<String, String> = emptyMap(),
    val avatarMap: Map<String, String> = emptyMap(),
    val players: Map<String, String> = emptyMap(),
    val pickupMask: String = "",
    val grenadeEvent: String = "",
    val lastKillEvent: String = "",
    val winnerTeam: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun matchSize(): FpsMatchSize = FpsMatchSize.fromTeamSize(teamSize)
    fun resolvedGameMode(): FpsGameMode = FpsGameMode.fromKey(gameMode)
    fun resolvedMapId(): FpsMapId = FpsMapId.fromKey(mapId)
    fun resolvedDifficulty(): BotDifficulty = BotDifficulty.fromKey(botDifficulty)
    fun playerTeam(uid: String): FpsTeam = FpsTeam.fromKey(teamMap[uid])
    fun alphaMembers(): List<String> = memberUids.filter { playerTeam(it) == FpsTeam.ALPHA }
    fun bravoMembers(): List<String> = memberUids.filter { playerTeam(it) == FpsTeam.BRAVO }

    fun voteCountsByMap(): Map<FpsMapId, Int> {
        val counts = mutableMapOf<FpsMapId, Int>()
        FpsMapId.entries.forEach { counts[it] = 0 }
        for ((_, raw) in mapVotes) {
            val id = FpsMapId.fromKey(raw)
            counts[id] = (counts[id] ?: 0) + 1
        }
        return counts
    }

    fun winningMapId(): FpsMapId {
        if (mapVotes.isEmpty()) return resolvedMapId()
        val counts = voteCountsByMap()
        val maxVotes = counts.values.maxOrNull() ?: 0
        if (maxVotes <= 0) return resolvedMapId()
        val fallback = resolvedMapId()
        return if ((counts[fallback] ?: 0) == maxVotes) {
            fallback
        } else {
            FpsMapId.entries.maxByOrNull { counts[it] ?: 0 } ?: fallback
        }
    }
}

data class FpsKillFeedItem(
    val id: Long,
    val killerName: String,
    val killerTeam: FpsTeam,
    val victimName: String,
    val victimTeam: FpsTeam,
    val weaponName: String,
    val headshot: Boolean,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class ProjectedEnemyTag(
    val uid: String,
    val name: String,
    val team: FpsTeam,
    val hp: Int,
    val screenX: Float,
    val screenY: Float,
    val distance: Float,
    val isEnemy: Boolean
)

data class FpsHudState(
    val mapId: FpsMapId = FpsMapId.SANDSTONE,
    val gameMode: FpsGameMode = FpsGameMode.TDM,
    val localTeam: FpsTeam = FpsTeam.ALPHA,
    val hp: Int = 100,
    val alive: Boolean = true,
    val respawnSec: Int = 0,
    val spectatingUid: String? = null,
    val spectatingName: String? = null,
    val spectatingHp: Int = 0,
    val canCycleSpectate: Boolean = false,
    val weapon: FpsWeapon = FpsWeapon.RIFLE,
    val ammoInMag: Int = 30,
    val effectiveMagSize: Int = 30,
    val grenadesLeft: Int = FPS_GRENADE_MAX,
    val gunGameTier: Int = 0,
    val gunGameMaxTier: Int = FpsWeapon.gunGameLadder.size,
    val tierUpBannerText: String = "",
    val tierUpBannerAlpha: Float = 0f,
    val alphaFlag: FpsFlagState? = null,
    val bravoFlag: FpsFlagState? = null,
    val flagBannerText: String = "",
    val flagBannerAlpha: Float = 0f,
    val isReloading: Boolean = false,
    val reloadProgress: Float = 0f,
    val isScoped: Boolean = false,
    val isCrouching: Boolean = false,
    val alphaScore: Int = 0,
    val bravoScore: Int = 0,
    val targetKills: Int = 14,
    val timeLeftSec: Int = 180,
    val myKills: Int = 0,
    val myDeaths: Int = 0,
    val myHeadshots: Int = 0,
    val myShotsHit: Int = 0,
    val myStreak: Int = 0,
    val myBestStreak: Int = 0,
    val uavRemainingSec: Float = 0f,
    val uavBannerAlpha: Float = 0f,
    val hitMarkerAlpha: Float = 0f,
    val hitMarkerHeadshot: Boolean = false,
    val damageFlashAlpha: Float = 0f,
    val damageIndicator: FpsDamageIndicator = FpsDamageIndicator(),
    val deathRecap: FpsDeathRecap? = null,
    val pickupBannerText: String = "",
    val pickupBannerAlpha: Float = 0f,
    val muzzleFlashActive: Boolean = false,
    val fpsEstimate: Int = 60,
    val pingMs: Int = -1,
    val connectionState: FpsConnectionState = FpsConnectionState.LOCAL,
    val reconnectAttempt: Int = 0,
    val killFeed: List<FpsKillFeedItem> = emptyList(),
    val projectedTags: List<ProjectedEnemyTag> = emptyList(),
    val localX: Float = 0f,
    val localZ: Float = 0f,
    val localYawDeg: Float = 0f,
    val minimapPlayers: List<FpsPlayerState> = emptyList(),
    val minimapPickups: List<FpsPickupState> = emptyList(),
    val matchFinished: Boolean = false,
    val winnerTeam: FpsTeam? = null,
    val winnerUid: String? = null,
    val winnerName: String = "",
    val scoreboard: List<FpsPlayerState> = emptyList()
)

data class FpsInvitePayload(
    val roomId: String,
    val hostName: String,
    val teamSize: Int
)

object FpsInviteCodec {
    private const val PREFIX = "[MEW_FPS_INVITE|"

    fun encode(roomId: String, hostName: String, teamSize: Int): String {
        val cleanHost = hostName.replace("|", " ").replace("]", " ").trim().take(24).ifBlank { "Friend" }
        val cleanId = roomId.uppercase().filter { it.isLetterOrDigit() }.take(12)
        val size = teamSize.coerceIn(1, 4)
        return "${PREFIX}${cleanId}|${size}|${cleanHost}]"
    }

    fun parse(rawText: String?): FpsInvitePayload? {
        val txt = rawText?.trim().orEmpty()
        if (!txt.startsWith(PREFIX) || !txt.endsWith("]")) return null
        val inner = txt.removePrefix(PREFIX).removeSuffix("]")
        val parts = inner.split("|")
        if (parts.size < 3) return null
        val roomId = parts[0].trim().uppercase()
        val size = parts[1].toIntOrNull()?.coerceIn(1, 4) ?: return null
        val host = parts.subList(2, parts.size).joinToString("|").trim().ifBlank { "Friend" }
        if (roomId.length < 4) return null
        return FpsInvitePayload(roomId = roomId, hostName = host, teamSize = size)
    }
}
