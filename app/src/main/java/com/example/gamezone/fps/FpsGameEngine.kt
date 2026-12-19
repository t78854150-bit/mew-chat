package com.example.gamezone.fps

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Real-time simulation engine for Strike Zone 3D FPS (60Hz fixed-feeling tick).
 * Supports TDM, Free-for-All, and Gun Game modes, 6 balanced weapons (including SMG,
 * Pistol, and Knife), smarter tactical bots, DataStore loadout & settings, pickups,
 * frag grenades, 3-kill UAV radar, directional damage arcs, death recap, and ping status.
 */
class FpsGameEngine(
    val localUid: String,
    val localName: String,
    val localTeam: FpsTeam,
    val matchSize: FpsMatchSize,
    val isOnline: Boolean,
    @Volatile var isHost: Boolean,
    initialGameMode: FpsGameMode = FpsGameMode.TDM,
    initialMapId: FpsMapId = FpsMapId.SANDSTONE,
    initialBotDifficulty: BotDifficulty = BotDifficulty.NORMAL,
    initialLoadout: FpsLoadout = FpsLoadout(),
    initialPlayerLevel: Int = 1,
    private val sound: FpsSoundEngine,
    private val onOnlineDamageEvent: ((victimUid: String, damage: Int, killerName: String, headshot: Boolean, weaponName: String) -> Unit)? = null,
    private val onOnlineGrenadeThrown: ((eventCsv: String) -> Unit)? = null,
    private val onHapticEvent: ((kind: HapticKind) -> Unit)? = null
) {
    enum class HapticKind { SHOOT, HIT, HEADSHOT, DAMAGE }

    private enum class BotState { PATROL, ENGAGE, SEARCH_LAST_SEEN, RETREAT }

    private class BotMemory {
        var state: BotState = BotState.PATROL
        var lastSeenX: Float = 0f
        var lastSeenZ: Float = 0f
        var searchTimerSec: Float = 0f
        var reactionReadyAtMs: Long = 0L
        var hadTarget: Boolean = false
        var burstRemaining: Int = 0
        var nextFireMs: Long = 0L
        var waypointX: Float = 0f
        var waypointZ: Float = 0f
        var hasWaypoint: Boolean = false
    }

    private val lock = Any()
    private val rng = Random(System.currentTimeMillis())

    @Volatile var settings: FpsSettings = FpsSettings()
    @Volatile var botDifficulty: BotDifficulty = initialBotDifficulty
    @Volatile var gameMode: FpsGameMode = initialGameMode
    @Volatile var activeMapId: FpsMapId = initialMapId
    @Volatile var pingMs: Int = -1
    @Volatile var connectionState: FpsConnectionState = if (isOnline) FpsConnectionState.CONNECTED else FpsConnectionState.LOCAL
    @Volatile var reconnectAttempt: Int = 0

    private var loadout: FpsLoadout = initialLoadout
    private var playerLevel: Int = initialPlayerLevel.coerceAtLeast(1)

    private val players = LinkedHashMap<String, FpsPlayerState>()
    private val botMemories = HashMap<String, BotMemory>()
    private val gunGameTiers = HashMap<String, Int>()
    private val pickupStates = ArrayList<FpsPickupState>(12)
    private val grenades = ArrayList<FpsGrenade>(8)
    private var nextGrenadeId = 1L

    private val tracers = CopyOnWriteArrayList<FpsTracer>()
    private val sparks = CopyOnWriteArrayList<FpsSpark>()
    private val killFeed = ArrayList<FpsKillFeedItem>(6)
    private var nextKillFeedId = 1L

    // Local control inputs written from Compose touch UI thread
    @Volatile var moveForward: Float = 0f
    @Volatile var moveRight: Float = 0f
    @Volatile var firingHeld: Boolean = false
    @Volatile var isScoped: Boolean = false
    @Volatile var isCrouching: Boolean = false
    @Volatile private var jumpRequested: Boolean = false
    @Volatile private var grenadeRequested: Boolean = false

    // Local camera, weapon, streak & stats state
    private var vy = 0f
    private var grounded = true
    private var currentWeapon: FpsWeapon = if (initialGameMode == FpsGameMode.GUN_GAME) {
        FpsWeapon.gunGameLadder.first()
    } else {
        initialLoadout.primaryWeapon
    }
    private val ammoCounts = IntArray(FpsWeapon.entries.size) { FpsWeapon.fromId(it).magSize }
    private var grenadesLeft = FPS_GRENADE_MAX
    private var lastFireMs = 0L
    private var reloadStartMs = 0L
    private var isReloading = false
    private var adsBlend = 0f
    private var recoilKick = 0f
    private var muzzleFlashMs = 0L
    private var hitMarkerAlpha = 0f
    private var hitMarkerHeadshot = false
    private var damageFlashAlpha = 0f
    private var damageIndicator = FpsDamageIndicator()
    private var deathRecap: FpsDeathRecap? = null
    private var pickupBannerText = ""
    private var pickupBannerAlpha = 0f
    private var tierUpBannerText = ""
    private var tierUpBannerAlpha = 0f
    private var flagBannerText = ""
    private var flagBannerAlpha = 0f
    private var spectateIdx = 0
    private var alphaFlag: FpsFlagState? = null
    private var bravoFlag: FpsFlagState? = null
    private var walkPhase = 0f
    private var lastFootstepPhase = 0f

    private var myHeadshots = 0
    private var myShotsHit = 0
    private var myStreak = 0
    private var myBestStreak = 0
    private var uavRemainingSec = 0f
    private var uavBannerAlpha = 0f

    private var alphaScore = 0
    private var bravoScore = 0
    private var timeLeftSec = 180f
    private var matchFinished = false
    private var winnerTeam: FpsTeam? = null
    private var winnerUid: String? = null
    private var winnerName: String = ""
    private var lastKillEventSeen = ""
    private var lastGrenadeEventSeen = ""
    private var fpsSmooth = 60f

    // Pre-allocated lists to avoid per-frame allocations inside the render snapshot
    private val playersSnapBuffer = ArrayList<FpsPlayerState>(10)
    private val pickupsSnapBuffer = ArrayList<FpsPickupState>(12)
    private val grenadesSnapBuffer = ArrayList<FpsGrenade>(8)
    private val tagsBuffer = ArrayList<ProjectedEnemyTag>(10)
    private val spectateCandidates = ArrayList<FpsPlayerState>(4)

    @Volatile
    private var snapshot = FpsRenderSnapshot(
        localUid = localUid,
        localAlive = true,
        camX = 0f, camY = 1.62f, camZ = 0f,
        camYawDeg = 45f, camPitchDeg = 0f,
        fovDeg = 72f,
        weapon = currentWeapon,
        isScoped = false,
        adsBlend = 0f,
        isReloading = false,
        reloadProgress = 0f,
        walkPhase = 0f,
        recoilKick = 0f,
        muzzleFlashActive = false,
        enableShadows = true,
        players = emptyList(),
        pickups = emptyList(),
        grenades = emptyList(),
        tracers = emptyList(),
        sparks = emptyList()
    )

    @Volatile
    var hudState = FpsHudState(
        gameMode = initialGameMode,
        localTeam = localTeam,
        weapon = currentWeapon,
        ammoInMag = ammoCounts[currentWeapon.id],
        targetKills = matchSize.targetKills,
        connectionState = connectionState
    )
        private set

    init {
        FpsMap.setActiveMap(initialMapId)
        rebuildPickupsForActiveMap()
        resetFlagsForActiveMap()
        setupInitialRoster(emptyMap(), emptyMap())
    }

    private fun rebuildPickupsForActiveMap() {
        pickupStates.clear()
        FpsMap.pickupSpots.forEach { spot ->
            pickupStates += FpsPickupState(spot = spot, available = true, respawnAtMs = 0L)
        }
    }

    private fun resetFlagsForActiveMap() {
        if (gameMode == FpsGameMode.CTF) {
            val aSpot = FpsMap.flagSpotFor(FpsTeam.ALPHA)
            val bSpot = FpsMap.flagSpotFor(FpsTeam.BRAVO)
            alphaFlag = FpsFlagState(FpsTeam.ALPHA, FpsFlagStatus.HOME, aSpot.first, aSpot.second, "")
            bravoFlag = FpsFlagState(FpsTeam.BRAVO, FpsFlagStatus.HOME, bSpot.first, bSpot.second, "")
        } else {
            alphaFlag = null
            bravoFlag = null
        }
    }

    private fun targetScoreForMode(): Int = when (gameMode) {
        FpsGameMode.CTF -> FPS_CTF_TARGET_CAPTURES
        FpsGameMode.GUN_GAME -> FpsWeapon.gunGameLadder.size
        FpsGameMode.FFA -> matchSize.targetKills.coerceAtLeast(10)
        FpsGameMode.TDM -> matchSize.targetKills
    }

    private fun isEnemyPair(a: FpsPlayerState, b: FpsPlayerState): Boolean {
        if (a.uid == b.uid) return false
        return if (gameMode.isFreeForAll) true else a.team != b.team
    }

    private fun refillAllAmmo() {
        for (w in FpsWeapon.entries) {
            ammoCounts[w.id] = loadout.effectiveMagSize(w, playerLevel)
        }
    }

    fun applyLoadout(newLoadout: FpsLoadout) = applyLoadoutAndLevel(newLoadout, playerLevel)

    // Applies weapon selection plus level-gated attachments live
    fun applyLoadoutAndLevel(newLoadout: FpsLoadout, newLevel: Int) {
        synchronized(lock) {
            val prevMag = loadout.effectiveMagSize(currentWeapon, playerLevel)
            loadout = newLoadout
            playerLevel = newLevel.coerceAtLeast(1)
            val nextMag = loadout.effectiveMagSize(currentWeapon, playerLevel)
            if (nextMag > prevMag && ammoCounts[currentWeapon.id] == prevMag) {
                ammoCounts[currentWeapon.id] = nextMag
            } else {
                ammoCounts[currentWeapon.id] = ammoCounts[currentWeapon.id].coerceAtMost(nextMag)
            }
            if (gameMode == FpsGameMode.GUN_GAME) return
            val allowed = loadout.slotWeapons()
            if (currentWeapon !in allowed) {
                currentWeapon = loadout.primaryWeapon
                isReloading = false
                isScoped = false
            }
        }
    }

    // Cycles spectator camera to the previous/next alive teammate while dead in team matches
    fun cycleSpectate(delta: Int) {
        synchronized(lock) {
            spectateIdx += delta
        }
    }

    fun encodeCtfState(): String = synchronized(lock) {
        val a = alphaFlag ?: return@synchronized ""
        val b = bravoFlag ?: return@synchronized ""
        FpsFlagState.encodePair(a, b)
    }

    fun setupInitialRoster(
        humanTeams: Map<String, FpsTeam>,
        humanNames: Map<String, String>
    ) {
        synchronized(lock) {
            players.clear()
            botMemories.clear()
            gunGameTiers.clear()

            var alphaSlot = 0
            var bravoSlot = 0

            fun addPlayer(uid: String, name: String, team: FpsTeam, isBot: Boolean) {
                val idx = if (team == FpsTeam.ALPHA) alphaSlot++ else bravoSlot++
                val sp = FpsMap.spawnFor(team, idx)
                players[uid] = FpsPlayerState(
                    uid = uid,
                    name = name,
                    team = team,
                    isBot = isBot,
                    x = sp.x, y = sp.y, z = sp.z,
                    yawDeg = sp.yawDeg, pitchDeg = 0f,
                    hp = 100, alive = true,
                    weaponId = if (gameMode == FpsGameMode.GUN_GAME) FpsWeapon.gunGameLadder.first().id else currentWeapon.id
                )
                gunGameTiers[uid] = 0
            }

            addPlayer(localUid, localName, humanTeams[localUid] ?: localTeam, isBot = false)

            for ((uid, t) in humanTeams) {
                if (uid == localUid) continue
                addPlayer(uid, humanNames[uid] ?: "Player", t, isBot = false)
            }

            val alphaBotNames = listOf("GhostCT", "Valkyrie", "Spectre", "Ranger")
            val bravoBotNames = listOf("ViperT", "Nomad", "Shadow", "Falcon")
            while (alphaSlot < matchSize.teamSize) {
                val bUid = "bot_a_$alphaSlot"
                addPlayer(bUid, alphaBotNames[alphaSlot % alphaBotNames.size], FpsTeam.ALPHA, isBot = true)
            }
            while (bravoSlot < matchSize.teamSize) {
                val bUid = "bot_b_$bravoSlot"
                addPlayer(bUid, bravoBotNames[bravoSlot % bravoBotNames.size], FpsTeam.BRAVO, isBot = true)
            }

            if (gameMode == FpsGameMode.GUN_GAME) {
                currentWeapon = FpsWeapon.gunGameLadder.first()
            }
            refillAllAmmo()
            rebuildRenderSnapshot()
        }
    }

    /** Called by drag-to-look touch area on screen using live sensitivity & invert-Y settings. */
    fun addLookDelta(dxPx: Float, dyPx: Float) {
        synchronized(lock) {
            val me = players[localUid] ?: return
            if (!me.alive || matchFinished) return
            val s = settings
            val sens = when {
                isScoped && currentWeapon.isFullScope -> s.adsSensitivity * 0.65f
                isScoped -> s.adsSensitivity
                else -> s.lookSensitivity
            }
            val ySign = if (s.invertY) 1f else -1f
            val newYaw = (me.yawDeg + dxPx * sens + 3600f) % 360f
            val newPitch = (me.pitchDeg + dyPx * sens * ySign).coerceIn(-68f, 68f)
            players[localUid] = me.copy(yawDeg = newYaw, pitchDeg = newPitch)
        }
    }

    fun requestJump() {
        jumpRequested = true
    }

    fun requestThrowGrenade() {
        grenadeRequested = true
    }

    fun toggleScope() {
        if (currentWeapon.isMelee) return
        isScoped = !isScoped
    }

    fun toggleCrouch() {
        isCrouching = !isCrouching
    }

    fun selectWeapon(weapon: FpsWeapon) {
        synchronized(lock) {
            // Gun Game locks your active weapon to your current kill tier
            if (gameMode == FpsGameMode.GUN_GAME) return
            if (currentWeapon == weapon) return
            currentWeapon = weapon
            isReloading = false
            isScoped = false
            recoilKick = 0.22f
            sound.playReload()
        }
    }

    fun startReload() {
        synchronized(lock) {
            if (isReloading || currentWeapon.isMelee) return
            val cap = loadout.effectiveMagSize(currentWeapon, playerLevel)
            if (ammoCounts[currentWeapon.id] >= cap) return
            isReloading = true
            isScoped = false
            reloadStartMs = System.currentTimeMillis()
            sound.playReload()
        }
    }

    fun getLocalPlayerState(): FpsPlayerState? = synchronized(lock) { players[localUid] }

    // Encodes active pickup mask for lightweight Firestore sync (1 = available, 0 = respawning)
    fun encodePickupMask(): String = synchronized(lock) {
        val sb = StringBuilder(pickupStates.size)
        for (i in pickupStates.indices) {
            sb.append(if (pickupStates[i].available) '1' else '0')
        }
        sb.toString()
    }

    fun applyRemoteRoomState(room: FpsRoomDoc) {
        synchronized(lock) {
            val remoteMap = room.resolvedMapId()
            if (remoteMap != activeMapId) {
                activeMapId = remoteMap
                FpsMap.setActiveMap(remoteMap)
                rebuildPickupsForActiveMap()
                resetFlagsForActiveMap()
            }
            botDifficulty = room.resolvedDifficulty()
            val prevMode = gameMode
            gameMode = room.resolvedGameMode()
            if (prevMode != gameMode) {
                resetFlagsForActiveMap()
            }
            alphaScore = maxOf(alphaScore, room.alphaScore)
            bravoScore = maxOf(bravoScore, room.bravoScore)
            // Sync CTF flags from host on non-host clients
            if (!isHost && gameMode == FpsGameMode.CTF && room.ctfState.isNotBlank()) {
                val pair = FpsFlagState.decodePair(room.ctfState)
                if (pair != null) {
                    alphaFlag = pair.first
                    bravoFlag = pair.second
                }
            }
            if (room.status == "FINISHED" && !matchFinished) {
                matchFinished = true
                if (gameMode.isFreeForAll) {
                    val top = players.values.maxByOrNull { it.kills }
                    winnerUid = top?.uid
                    winnerName = top?.name.orEmpty().ifBlank { room.winnerTeam }
                    winnerTeam = top?.team ?: FpsTeam.fromKey(room.winnerTeam)
                } else {
                    winnerTeam = FpsTeam.fromKey(room.winnerTeam)
                    winnerName = winnerTeam?.label.orEmpty()
                }
                sound.playVictory()
            }
            // Sync pickup availability mask from host
            if (!isHost && room.pickupMask.length == pickupStates.size) {
                val now = System.currentTimeMillis()
                for (i in pickupStates.indices) {
                    val avail = room.pickupMask[i] == '1'
                    if (pickupStates[i].available != avail) {
                        pickupStates[i] = pickupStates[i].copy(
                            available = avail,
                            respawnAtMs = if (avail) 0L else now + FPS_PICKUP_RESPAWN_MS
                        )
                    }
                }
            }
            // Spawn remote player's frag grenade arc visually
            if (room.grenadeEvent.isNotBlank() && room.grenadeEvent != lastGrenadeEventSeen) {
                lastGrenadeEventSeen = room.grenadeEvent
                val parts = room.grenadeEvent.split(",")
                if (parts.size >= 9 && parts[0] != localUid) {
                    runCatching {
                        grenades += FpsGrenade(
                            id = nextGrenadeId++,
                            ownerUid = parts[0],
                            ownerName = parts[1],
                            ownerTeam = FpsTeam.fromKey(parts[2]),
                            x = parts[3].toFloat(),
                            y = parts[4].toFloat(),
                            z = parts[5].toFloat(),
                            vx = parts[6].toFloat(),
                            vy = parts[7].toFloat(),
                            vz = parts[8].toFloat(),
                            isRemoteVisualOnly = true
                        )
                    }
                }
            }
            val now = System.currentTimeMillis()
            for ((uid, raw) in room.players) {
                if (uid == localUid) {
                    val remoteSelf = FpsPlayerState.decodePacket(uid, raw) ?: continue
                    val localSelf = players[localUid] ?: continue
                    if (remoteSelf.hp < localSelf.hp && localSelf.alive) {
                        triggerDamageFeedback(null)
                        players[localUid] = localSelf.copy(
                            hp = remoteSelf.hp,
                            alive = remoteSelf.hp > 0,
                            deaths = if (remoteSelf.hp <= 0) localSelf.deaths + 1 else localSelf.deaths,
                            respawnTimerSec = if (remoteSelf.hp <= 0) 3.0f else 0f
                        )
                        if (remoteSelf.hp <= 0) {
                            myStreak = 0
                            dropFlagIfCarriedBy(localUid)
                        }
                    }
                    continue
                }
                val decoded = FpsPlayerState.decodePacket(uid, raw) ?: continue
                if (!isHost && decoded.isBot) {
                    players[uid] = decoded
                } else if (!decoded.isBot) {
                    val prev = players[uid]
                    if (prev != null && decoded.lastShotMs > prev.lastShotMs && now - decoded.lastShotMs < 600L) {
                        spawnRemoteTracer(decoded)
                    }
                    players[uid] = decoded
                }
            }
            if (room.lastKillEvent.isNotBlank() && room.lastKillEvent != lastKillEventSeen) {
                lastKillEventSeen = room.lastKillEvent
                val parts = room.lastKillEvent.split("|")
                if (parts.size >= 5) {
                    val kName = parts[0]
                    val kTeam = FpsTeam.fromKey(parts[1])
                    val vName = parts[2]
                    val vTeam = FpsTeam.fromKey(parts[3])
                    val wep = parts[4]
                    val hs = parts.getOrNull(5) == "1"
                    pushKillFeed(kName, kTeam, vName, vTeam, wep, hs)
                    if (vName == localName) {
                        deathRecap = FpsDeathRecap(kName, kTeam, wep, hs)
                    }
                }
            }
        }
    }

    fun getBotStatesForSync(): Map<String, FpsPlayerState> = synchronized(lock) {
        players.filterValues { it.isBot }
    }

    fun getRenderSnapshot(): FpsRenderSnapshot = snapshot

    /** Advances game physics, smart AI bots, pickups, grenades, UAV radar, Gun Game tiers, and HUD. */
    fun step(dt: Float, viewW: Int, viewH: Int, vpMatrix: FloatArray) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val instFps = if (dt > 0.0005f) (1f / dt).coerceIn(1f, 144f) else 60f
            fpsSmooth += (instFps - fpsSmooth) * 0.12f

            if (!matchFinished) {
                timeLeftSec = (timeLeftSec - dt).coerceAtLeast(0f)
                if (timeLeftSec <= 0f) {
                    if (gameMode.isFreeForAll) {
                        val leader = players.values.maxByOrNull { it.kills }
                        finishFfaMatch(leader)
                    } else {
                        finishMatch(if (alphaScore >= bravoScore) FpsTeam.ALPHA else FpsTeam.BRAVO)
                    }
                }
            }

            val targetAds = if (isScoped && !isReloading && !currentWeapon.isMelee) 1f else 0f
            adsBlend += (targetAds - adsBlend) * (dt * 14f).coerceAtMost(1f)
            recoilKick = (recoilKick - dt * 6.2f).coerceAtLeast(0f)
            hitMarkerAlpha = (hitMarkerAlpha - dt * 3.8f).coerceAtLeast(0f)
            damageFlashAlpha = (damageFlashAlpha - dt * 2.4f).coerceAtLeast(0f)
            pickupBannerAlpha = (pickupBannerAlpha - dt * 1.1f).coerceAtLeast(0f)
            tierUpBannerAlpha = (tierUpBannerAlpha - dt * 0.85f).coerceAtLeast(0f)
            flagBannerAlpha = (flagBannerAlpha - dt * 0.75f).coerceAtLeast(0f)
            uavBannerAlpha = (uavBannerAlpha - dt * 0.7f).coerceAtLeast(0f)
            uavRemainingSec = (uavRemainingSec - dt).coerceAtLeast(0f)
            if (damageIndicator.alpha > 0f) {
                damageIndicator = damageIndicator.copy(alpha = (damageIndicator.alpha - dt * 0.9f).coerceAtLeast(0f))
            }

            val effReloadMs = loadout.effectiveReloadMs(currentWeapon, playerLevel)
            if (isReloading && (now - reloadStartMs) >= effReloadMs) {
                ammoCounts[currentWeapon.id] = loadout.effectiveMagSize(currentWeapon, playerLevel)
                isReloading = false
            }

            updateLocalPlayer(dt, now)
            updatePickups(now)
            updateGrenades(dt)

            if (!isOnline || isHost) {
                updateBots(dt, now)
                if (gameMode == FpsGameMode.CTF && !matchFinished) {
                    updateCtfFlags()
                }
            }

            // Respawn countdowns & hit flash decay
            for ((uid, p) in players.entries.toList()) {
                val decayedFlash = (p.hitFlash - dt * 5f).coerceAtLeast(0f)
                if (!p.alive) {
                    val newTimer = p.respawnTimerSec - dt
                    if (newTimer <= 0f && !matchFinished) {
                        val sp = if (gameMode.isFreeForAll) {
                            FpsMap.spawnFor(
                                if (rng.nextBoolean()) FpsTeam.ALPHA else FpsTeam.BRAVO,
                                rng.nextInt(4)
                            )
                        } else {
                            FpsMap.spawnFor(p.team, abs(uid.hashCode()) % 4)
                        }
                        players[uid] = p.copy(
                            x = sp.x, y = sp.y, z = sp.z, yawDeg = sp.yawDeg, pitchDeg = 0f,
                            hp = 100, alive = true, respawnTimerSec = 0f, hitFlash = 0f
                        )
                        if (uid == localUid) {
                            refillAllAmmo()
                            grenadesLeft = FPS_GRENADE_MAX
                            isReloading = false
                            deathRecap = null
                        }
                    } else {
                        players[uid] = p.copy(respawnTimerSec = newTimer.coerceAtLeast(0f), hitFlash = decayedFlash)
                    }
                } else if (decayedFlash != p.hitFlash) {
                    players[uid] = p.copy(hitFlash = decayedFlash)
                }
            }

            tracers.forEach { it.life -= dt }
            tracers.removeIf { it.life <= 0f }
            sparks.forEach {
                it.x += it.vx * dt
                it.y += it.vy * dt
                it.z += it.vz * dt
                it.vy -= 12f * dt
                it.life -= dt
            }
            sparks.removeIf { it.life <= 0f }
            killFeed.removeAll { now - it.createdAtMs > 6500L }

            // Project visible enemies/teammates to screen overlay tags
            tagsBuffer.clear()
            val me = players[localUid]
            if (me != null) {
                val eyeY = me.y + if (isCrouching) FpsMap.EYE_HEIGHT_CROUCH else FpsMap.EYE_HEIGHT_STAND
                for (p in players.values) {
                    if (p.uid == localUid || !p.alive) continue
                    val dist = dist3(me.x, eyeY, me.z, p.x, p.y + 1.2f, p.z)
                    if (dist > 78f) continue
                    val isEnemy = isEnemyPair(me, p)
                    if (isEnemy && !FpsMap.hasLineOfSight(me.x, eyeY, me.z, p.x, p.y + 1.4f, p.z)) continue
                    val pt = FpsGlRenderer.projectPointToScreen(vpMatrix, p.x, p.y + 2.15f, p.z) ?: continue
                    tagsBuffer += ProjectedEnemyTag(
                        uid = p.uid,
                        name = p.name,
                        team = p.team,
                        hp = p.hp,
                        screenX = pt.first,
                        screenY = pt.second,
                        distance = dist,
                        isEnemy = isEnemy
                    )
                }
            }

            rebuildRenderSnapshot()

            val curMe = players[localUid]
            val spectatingTarget = resolveSpectateTarget(curMe)
            val board = if (gameMode.isFreeForAll) {
                players.values.sortedWith(compareBy({ -it.kills }, { it.deaths }))
            } else {
                players.values.sortedWith(compareBy({ it.team.ordinal }, { -it.kills }))
            }
            val effReload = loadout.effectiveReloadMs(currentWeapon, playerLevel)
            hudState = FpsHudState(
                mapId = activeMapId,
                gameMode = gameMode,
                localTeam = curMe?.team ?: localTeam,
                hp = curMe?.hp ?: 0,
                alive = curMe?.alive ?: false,
                respawnSec = kotlin.math.ceil((curMe?.respawnTimerSec ?: 0f).toDouble()).toInt(),
                spectatingUid = spectatingTarget?.uid,
                spectatingName = spectatingTarget?.name,
                spectatingHp = spectatingTarget?.hp ?: 0,
                canCycleSpectate = spectateCandidates.size > 1,
                weapon = currentWeapon,
                ammoInMag = ammoCounts[currentWeapon.id],
                effectiveMagSize = loadout.effectiveMagSize(currentWeapon, playerLevel),
                grenadesLeft = grenadesLeft,
                gunGameTier = gunGameTiers[localUid] ?: 0,
                gunGameMaxTier = FpsWeapon.gunGameLadder.size,
                tierUpBannerText = tierUpBannerText,
                tierUpBannerAlpha = tierUpBannerAlpha,
                alphaFlag = alphaFlag,
                bravoFlag = bravoFlag,
                flagBannerText = flagBannerText,
                flagBannerAlpha = flagBannerAlpha,
                isReloading = isReloading,
                reloadProgress = if (isReloading && effReload > 0L) {
                    ((now - reloadStartMs).toFloat() / effReload).coerceIn(0f, 1f)
                } else 0f,
                isScoped = isScoped,
                isCrouching = isCrouching,
                alphaScore = alphaScore,
                bravoScore = bravoScore,
                targetKills = targetScoreForMode(),
                timeLeftSec = timeLeftSec.toInt(),
                myKills = curMe?.kills ?: 0,
                myDeaths = curMe?.deaths ?: 0,
                myHeadshots = myHeadshots,
                myShotsHit = myShotsHit,
                myStreak = myStreak,
                myBestStreak = myBestStreak,
                uavRemainingSec = uavRemainingSec,
                uavBannerAlpha = uavBannerAlpha,
                hitMarkerAlpha = hitMarkerAlpha,
                hitMarkerHeadshot = hitMarkerHeadshot,
                damageFlashAlpha = damageFlashAlpha,
                damageIndicator = damageIndicator,
                deathRecap = deathRecap,
                pickupBannerText = pickupBannerText,
                pickupBannerAlpha = pickupBannerAlpha,
                muzzleFlashActive = !currentWeapon.isMelee && (now - muzzleFlashMs) in 0..65,
                fpsEstimate = fpsSmooth.toInt(),
                pingMs = pingMs,
                connectionState = connectionState,
                reconnectAttempt = reconnectAttempt,
                killFeed = killFeed.toList(),
                projectedTags = tagsBuffer.toList(),
                localX = curMe?.x ?: 0f,
                localZ = curMe?.z ?: 0f,
                localYawDeg = curMe?.yawDeg ?: 0f,
                minimapPlayers = playersSnapBuffer.toList(),
                minimapPickups = pickupsSnapBuffer.toList(),
                matchFinished = matchFinished,
                winnerTeam = winnerTeam,
                winnerUid = winnerUid,
                winnerName = winnerName,
                scoreboard = board
            )
        }
    }

    private fun updateLocalPlayer(dt: Float, now: Long) {
        val me = players[localUid] ?: return
        if (!me.alive || matchFinished) return

        val yawRad = Math.toRadians(me.yawDeg.toDouble())
        val fwdX = sin(yawRad).toFloat()
        val fwdZ = -cos(yawRad).toFloat()
        val rightX = cos(yawRad).toFloat()
        val rightZ = sin(yawRad).toFloat()

        val baseSpeed = when {
            isCrouching -> 4.3f
            isScoped -> 5.2f
            else -> 7.6f
        }
        val moveSpeed = (baseSpeed + currentWeapon.moveSpeedBonus).coerceAtLeast(3.8f)
        val dx = (fwdX * moveForward + rightX * moveRight) * moveSpeed * dt
        val dz = (fwdZ * moveForward + rightZ * moveRight) * moveSpeed * dt

        val (nx, nz) = FpsMap.resolveMovement(me.x, me.y, me.z, me.x + dx, me.z + dz)

        val floorY = FpsMap.floorHeightAt(nx, nz, me.y)
        if (jumpRequested && grounded) {
            vy = 7.4f
            grounded = false
        }
        jumpRequested = false

        var ny = me.y + vy * dt
        vy -= 19.5f * dt
        if (ny <= floorY) {
            ny = floorY
            vy = 0f
            grounded = true
        } else {
            grounded = false
        }

        val moved = abs(dx) + abs(dz) > 0.008f
        if (moved && grounded) {
            walkPhase += dt * (if (isCrouching) 0.9f else 1.45f)
            if (walkPhase - lastFootstepPhase > 0.65f) {
                lastFootstepPhase = walkPhase
                sound.playFootstep()
            }
        }

        players[localUid] = me.copy(x = nx, y = ny, z = nz, walkPhase = walkPhase, weaponId = currentWeapon.id)

        if (grenadeRequested) {
            grenadeRequested = false
            throwLocalGrenade()
        }

        if (firingHeld && !isReloading && (now - lastFireMs) >= currentWeapon.fireIntervalMs) {
            val ammo = ammoCounts[currentWeapon.id]
            if (!currentWeapon.isMelee && ammo <= 0) startReload() else fireLocalWeapon(now)
        }
    }

    // Launches a parabolic frag grenade along the player's camera look direction
    private fun throwLocalGrenade() {
        val me = players[localUid] ?: return
        if (grenadesLeft <= 0 || !me.alive || matchFinished) return
        grenadesLeft--
        val yawRad = Math.toRadians(me.yawDeg.toDouble())
        val pitchRad = Math.toRadians((me.pitchDeg + 14f).coerceIn(-45f, 70f).toDouble())
        val speed = 19.5f
        val vx = (sin(yawRad) * cos(pitchRad)).toFloat() * speed
        val vy0 = sin(pitchRad).toFloat() * speed + 3.8f
        val vz = (-cos(yawRad) * cos(pitchRad)).toFloat() * speed
        val sx = me.x + sin(yawRad).toFloat() * 0.65f
        val sy = me.y + 1.42f
        val sz = me.z - cos(yawRad).toFloat() * 0.65f

        grenades += FpsGrenade(
            id = nextGrenadeId++,
            ownerUid = localUid,
            ownerName = localName,
            ownerTeam = me.team,
            x = sx, y = sy, z = sz,
            vx = vx, vy = vy0, vz = vz,
            fuseSec = FPS_GRENADE_FUSE_SEC
        )
        sound.playReload()
        onHapticEvent?.invoke(HapticKind.SHOOT)
        if (isOnline) {
            val safeOwner = localName.replace(",", "").replace("|", "").take(18).ifBlank { "Player" }
            val csv = "$localUid,$safeOwner,${me.team.key},%.1f,%.1f,%.1f,%.1f,%.1f,%.1f,${System.currentTimeMillis()}"
                .format(java.util.Locale.US, sx, sy, sz, vx, vy0, vz)
            onOnlineGrenadeThrown?.invoke(csv)
        }
    }

    private fun updatePickups(now: Long) {
        val me = players[localUid]
        for (i in pickupStates.indices) {
            val ps = pickupStates[i]
            if (!ps.available) {
                if (now >= ps.respawnAtMs) {
                    pickupStates[i] = ps.copy(available = true, respawnAtMs = 0L)
                }
                continue
            }
            val spot = ps.spot
            if (me != null && me.alive) {
                val d = dist3(me.x, me.y + 0.7f, me.z, spot.x, spot.y, spot.z)
                if (d < 1.85f) {
                    val consumed = when (spot.type) {
                        FpsPickupType.HEALTH -> {
                            if (me.hp < 100) {
                                players[localUid] = me.copy(hp = (me.hp + 45).coerceAtMost(100))
                                pickupBannerText = "+45 HP MEDKIT"
                                pickupBannerAlpha = 1f
                                true
                            } else false
                        }
                        FpsPickupType.AMMO -> {
                            refillAllAmmo()
                            grenadesLeft = (grenadesLeft + 1).coerceAtMost(FPS_GRENADE_MAX)
                            isReloading = false
                            pickupBannerText = "AMMO + GRENADE REFILLED"
                            pickupBannerAlpha = 1f
                            true
                        }
                    }
                    if (consumed) {
                        pickupStates[i] = ps.copy(available = false, respawnAtMs = now + FPS_PICKUP_RESPAWN_MS)
                        sound.playPickup()
                        continue
                    }
                }
            }
            if ((!isOnline || isHost) && spot.type == FpsPickupType.HEALTH) {
                for ((bUid, bot) in players) {
                    if (!bot.isBot || !bot.alive || bot.hp >= 75) continue
                    if (dist3(bot.x, bot.y + 0.7f, bot.z, spot.x, spot.y, spot.z) < 1.8f) {
                        players[bUid] = bot.copy(hp = (bot.hp + 45).coerceAtMost(100))
                        pickupStates[i] = ps.copy(available = false, respawnAtMs = now + FPS_PICKUP_RESPAWN_MS)
                        break
                    }
                }
            }
        }
    }

    private fun updateGrenades(dt: Float) {
        val it = grenades.iterator()
        while (it.hasNext()) {
            val g = it.next()
            g.fuseSec -= dt
            g.spinDeg += dt * 420f
            val nx = g.x + g.vx * dt
            val ny = g.y + g.vy * dt
            val nz = g.z + g.vz * dt
            g.vy -= 21f * dt

            val floorY = FpsMap.floorHeightAt(nx, nz, g.y)
            if (ny <= floorY + 0.14f) {
                g.y = floorY + 0.14f
                g.vy = abs(g.vy) * 0.42f
                g.vx *= 0.68f
                g.vz *= 0.68f
            } else {
                g.y = ny
            }
            val res = FpsMap.resolveMovement(g.x, g.y, g.z, nx, nz)
            if (res.first != nx) g.vx = -g.vx * 0.5f
            if (res.second != nz) g.vz = -g.vz * 0.5f
            g.x = res.first
            g.z = res.second

            if (g.fuseSec <= 0f) {
                it.remove()
                detonateGrenade(g)
            }
        }
    }

    private fun detonateGrenade(g: FpsGrenade) {
        sound.playExplosion()
        spawnSparks(g.x, g.y + 0.4f, g.z, isHitPlayer = true, countOverride = 18)
        if (g.isRemoteVisualOnly) return

        var hitAnyEnemy = false
        for (p in players.values.toList()) {
            if (!p.alive) continue
            val d = dist3(g.x, g.y + 0.5f, g.z, p.x, p.y + 0.9f, p.z)
            if (d > FPS_GRENADE_RADIUS) continue
            val isSelf = p.uid == g.ownerUid
            if (!isSelf && !gameMode.isFreeForAll && p.team == g.ownerTeam) continue
            val falloff = (1f - (d / FPS_GRENADE_RADIUS)).coerceIn(0f, 1f)
            val dmg = (FPS_GRENADE_MAX_DMG * falloff).toInt().let { if (isSelf) (it * 0.35f).toInt() else it }
            if (dmg > 0) {
                applyDamage(g.ownerUid, p.uid, dmg, false, "FRAG", g.x, g.z)
                if (!isSelf) hitAnyEnemy = true
            }
        }
        if (hitAnyEnemy && g.ownerUid == localUid) {
            hitMarkerAlpha = 1f
            hitMarkerHeadshot = false
            onHapticEvent?.invoke(HapticKind.HIT)
        }
    }

    private fun fireLocalWeapon(now: Long) {
        val me = players[localUid] ?: return
        val silenced = loadout.hasActiveSilencer(playerLevel)
        lastFireMs = now
        if (!currentWeapon.isMelee) {
            if (!silenced) muzzleFlashMs = now
            ammoCounts[currentWeapon.id] = (ammoCounts[currentWeapon.id] - 1).coerceAtLeast(0)
        }
        recoilKick = 1.0f
        sound.playWeaponShot(currentWeapon, silenced = silenced)
        onHapticEvent?.invoke(HapticKind.SHOOT)

        val eyeY = me.y + if (isCrouching) FpsMap.EYE_HEIGHT_CROUCH else FpsMap.EYE_HEIGHT_STAND
        val spreadDeg = if (isScoped) {
            loadout.effectiveAdsSpread(currentWeapon, playerLevel)
        } else {
            currentWeapon.baseSpreadDeg
        }

        var hitAny = false
        var hitHead = false

        repeat(currentWeapon.pellets) {
            val yawJit = (rng.nextFloat() * 2f - 1f) * spreadDeg
            val pitchJit = (rng.nextFloat() * 2f - 1f) * spreadDeg
            val yawRad = Math.toRadians((me.yawDeg + yawJit).toDouble())
            val pitchRad = Math.toRadians((me.pitchDeg + pitchJit).toDouble())
            val dx = (sin(yawRad) * cos(pitchRad)).toFloat()
            val dy = sin(pitchRad).toFloat()
            val dz = (-cos(yawRad) * cos(pitchRad)).toFloat()

            val hit = FpsMap.castShot(
                ox = me.x, oy = eyeY, oz = me.z,
                dx = dx, dy = dy, dz = dz,
                shooterUid = localUid,
                shooterTeam = me.team,
                players = players.values,
                maxRange = currentWeapon.maxRange,
                allowAllTargets = gameMode.isFreeForAll
            )

            if (!currentWeapon.isMelee) {
                val rx = cos(yawRad).toFloat()
                val rz = sin(yawRad).toFloat()
                tracers += FpsTracer(
                    me.x + dx * 0.7f + rx * 0.18f,
                    eyeY - 0.14f + dy * 0.7f,
                    me.z + dz * 0.7f + rz * 0.18f,
                    hit.hitX, hit.hitY, hit.hitZ,
                    1f, 0.90f, 0.42f, 0.08f, 0.08f
                )
            }

            if (!currentWeapon.isMelee || hit.hitPlayerUid != null) {
                spawnSparks(hit.hitX, hit.hitY, hit.hitZ, isHitPlayer = hit.hitPlayerUid != null)
            }

            if (hit.hitPlayerUid != null) {
                hitAny = true
                myShotsHit++
                if (hit.isHeadshot) hitHead = true
                val dmg = (currentWeapon.damage * (if (hit.isHeadshot) currentWeapon.headshotMultiplier else 1f)).toInt()
                applyDamage(localUid, hit.hitPlayerUid, dmg, hit.isHeadshot, currentWeapon.shortName, me.x, me.z)
            }
        }

        if (hitAny) {
            hitMarkerAlpha = 1f
            hitMarkerHeadshot = hitHead
            sound.playHitMarker(hitHead)
            onHapticEvent?.invoke(if (hitHead) HapticKind.HEADSHOT else HapticKind.HIT)
        }

        val cur = players[localUid] ?: return
        val effRecoil = loadout.effectiveRecoilPitch(currentWeapon, playerLevel)
        players[localUid] = cur.copy(
            pitchDeg = (cur.pitchDeg + effRecoil * 0.52f).coerceIn(-68f, 68f),
            lastShotMs = now
        )

        if (!currentWeapon.isMelee && ammoCounts[currentWeapon.id] == 0) startReload()
    }

    // Smarter AI state machine supporting TDM, FFA, Gun Game, difficulty presets, search & retreat
    private fun updateBots(dt: Float, now: Long) {
        val diff = botDifficulty
        for (uid in players.keys.toList()) {
            val bot = players[uid] ?: continue
            if (!bot.isBot || !bot.alive || matchFinished) continue
            val mem = botMemories.getOrPut(uid) { BotMemory() }

            var target: FpsPlayerState? = null
            var bestDist = 62f
            for (other in players.values) {
                if (!other.alive || !isEnemyPair(bot, other)) continue
                val d = dist3(bot.x, bot.y, bot.z, other.x, other.y, other.z)
                if (d < bestDist && FpsMap.hasLineOfSight(bot.x, bot.y + 1.5f, bot.z, other.x, other.y + 1.4f, other.z)) {
                    bestDist = d
                    target = other
                }
            }

            if (bot.hp < 30 && target != null) {
                mem.state = BotState.RETREAT
                mem.lastSeenX = target.x
                mem.lastSeenZ = target.z
                val cover = FpsMap.nearestCoverWaypointAwayFrom(bot.x, bot.z, target.x, target.z)
                mem.waypointX = cover.first
                mem.waypointZ = cover.second
                mem.hasWaypoint = true
            } else if (target != null) {
                if (!mem.hadTarget) {
                    val delay = rng.nextLong(diff.reactionMinMs, diff.reactionMaxMs + 1L)
                    mem.reactionReadyAtMs = now + delay
                    mem.burstRemaining = diff.burstCount
                }
                mem.hadTarget = true
                mem.state = BotState.ENGAGE
                mem.lastSeenX = target.x
                mem.lastSeenZ = target.z
                mem.searchTimerSec = 3.6f
            } else {
                mem.hadTarget = false
                if (mem.state == BotState.ENGAGE) {
                    mem.state = BotState.SEARCH_LAST_SEEN
                    mem.searchTimerSec = 3.6f
                }
            }

            var newX = bot.x
            var newZ = bot.z
            var newYaw = bot.yawDeg
            var lastShot = bot.lastShotMs
            var botWeaponId = bot.weaponId

            when (mem.state) {
                BotState.RETREAT -> {
                    val tx = mem.waypointX - bot.x
                    val tz = mem.waypointZ - bot.z
                    val d = sqrt(tx * tx + tz * tz)
                    if (d > 1.8f) {
                        newYaw = ((Math.toDegrees(atan2(tx.toDouble(), (-tz).toDouble()))).toFloat() + 360f) % 360f
                        val res = FpsMap.resolveMovement(bot.x, bot.y, bot.z, bot.x + (tx / d) * diff.moveSpeed * 1.12f * dt, bot.z + (tz / d) * diff.moveSpeed * 1.12f * dt)
                        newX = res.first; newZ = res.second
                    } else {
                        mem.state = BotState.PATROL
                        mem.hasWaypoint = false
                    }
                }
                BotState.ENGAGE -> {
                    val t = target ?: continue
                    val wep = if (gameMode == FpsGameMode.GUN_GAME) {
                        val tier = (gunGameTiers[uid] ?: 0).coerceIn(0, FpsWeapon.gunGameLadder.lastIndex)
                        FpsWeapon.gunGameLadder[tier]
                    } else {
                        when {
                            bestDist < 10f -> FpsWeapon.SHOTGUN
                            bestDist < 18f -> FpsWeapon.SMG
                            bestDist > 32f -> FpsWeapon.SNIPER
                            else -> FpsWeapon.RIFLE
                        }
                    }
                    botWeaponId = wep.id

                    val tx = t.x - bot.x
                    val tz = t.z - bot.z
                    newYaw = ((Math.toDegrees(atan2(tx.toDouble(), (-tz).toDouble()))).toFloat() + 360f) % 360f
                    val strafeDir = if ((uid.hashCode() + (now / 1350L).toInt()) % 2 == 0) 1f else -1f
                    val rightX = cos(Math.toRadians(newYaw.toDouble())).toFloat()
                    val rightZ = sin(Math.toRadians(newYaw.toDouble())).toFloat()
                    val spd = diff.moveSpeed * 0.72f
                    val approach = when {
                        wep.isMelee -> 1.15f
                        wep == FpsWeapon.SHOTGUN && bestDist > 7f -> 0.7f
                        bestDist > 26f -> 0.4f
                        else -> 0f
                    }
                    val sx = (tx / bestDist.coerceAtLeast(0.1f)) * approach + rightX * strafeDir * (if (wep.isMelee) 0.25f else 0.78f)
                    val sz = (tz / bestDist.coerceAtLeast(0.1f)) * approach + rightZ * strafeDir * (if (wep.isMelee) 0.25f else 0.78f)
                    val res = FpsMap.resolveMovement(bot.x, bot.y, bot.z, bot.x + sx * spd * dt, bot.z + sz * spd * dt)
                    newX = res.first; newZ = res.second

                    val canHit = !wep.isMelee || bestDist <= 3.6f
                    if (canHit && now >= mem.reactionReadyAtMs && now >= mem.nextFireMs) {
                        lastShot = now
                        val baseHit = when {
                            wep.isMelee -> 0.65f
                            bestDist < 14f -> 0.56f
                            bestDist < 30f -> 0.36f
                            else -> 0.24f
                        }
                        val hitChance = (baseHit * diff.accuracyScale).coerceIn(0.12f, 0.88f)
                        if (!wep.isMelee) {
                            val endX = t.x + (rng.nextFloat() * 1.4f - 0.7f)
                            val endY = t.y + 1.25f + (rng.nextFloat() * 0.6f - 0.3f)
                            val endZ = t.z + (rng.nextFloat() * 1.4f - 0.7f)
                            tracers += FpsTracer(bot.x, bot.y + 1.3f, bot.z, endX, endY, endZ, 1f, 0.75f, 0.30f, 0.08f, 0.08f)
                        }
                        if (rng.nextFloat() < hitChance) {
                            val dmg = when (wep) {
                                FpsWeapon.SHOTGUN -> rng.nextInt(14, 24)
                                FpsWeapon.SNIPER -> rng.nextInt(26, 42)
                                FpsWeapon.SMG -> rng.nextInt(8, 13)
                                FpsWeapon.PISTOL -> rng.nextInt(9, 15)
                                FpsWeapon.KNIFE -> rng.nextInt(38, 56)
                                FpsWeapon.RIFLE -> rng.nextInt(10, 17)
                            }
                            applyDamage(bot.uid, t.uid, dmg, false, wep.shortName, bot.x, bot.z)
                        }
                        mem.burstRemaining--
                        if (mem.burstRemaining > 0) {
                            mem.nextFireMs = now + diff.burstGapMs
                        } else {
                            mem.burstRemaining = diff.burstCount
                            mem.nextFireMs = now + rng.nextLong(diff.burstCooldownMinMs, diff.burstCooldownMaxMs + 1L)
                        }
                    }
                }
                BotState.SEARCH_LAST_SEEN -> {
                    mem.searchTimerSec -= dt
                    val vx = mem.lastSeenX - bot.x
                    val vz = mem.lastSeenZ - bot.z
                    val d = sqrt(vx * vx + vz * vz)
                    if (d > 2.2f) {
                        newYaw = ((Math.toDegrees(atan2(vx.toDouble(), (-vz).toDouble()))).toFloat() + 360f) % 360f
                        val res = FpsMap.resolveMovement(bot.x, bot.y, bot.z, bot.x + (vx / d) * diff.moveSpeed * dt, bot.z + (vz / d) * diff.moveSpeed * dt)
                        newX = res.first; newZ = res.second
                    } else {
                        newYaw = (bot.yawDeg + sin(mem.searchTimerSec * 3f) * 65f * dt + 360f) % 360f
                    }
                    if (mem.searchTimerSec <= 0f) {
                        mem.state = BotState.PATROL
                        mem.hasWaypoint = false
                    }
                }
                BotState.PATROL -> {
                    if (gameMode == FpsGameMode.CTF) {
                        val goal = ctfBotObjectiveFor(bot)
                        if (goal != null) {
                            mem.waypointX = goal.first
                            mem.waypointZ = goal.second
                            mem.hasWaypoint = true
                        }
                    }
                    if (!mem.hasWaypoint) {
                        val wp = FpsMap.botWaypoints[rng.nextInt(FpsMap.botWaypoints.size)]
                        mem.waypointX = wp.first
                        mem.waypointZ = wp.second
                        mem.hasWaypoint = true
                    }
                    val vx = mem.waypointX - bot.x
                    val vz = mem.waypointZ - bot.z
                    val d = sqrt(vx * vx + vz * vz)
                    if (d < 2.2f) {
                        mem.hasWaypoint = false
                    } else {
                        newYaw = ((Math.toDegrees(atan2(vx.toDouble(), (-vz).toDouble()))).toFloat() + 360f) % 360f
                        val res = FpsMap.resolveMovement(bot.x, bot.y, bot.z, bot.x + (vx / d) * diff.moveSpeed * dt, bot.z + (vz / d) * diff.moveSpeed * dt)
                        newX = res.first; newZ = res.second
                    }
                }
            }

            val newY = FpsMap.floorHeightAt(newX, newZ, bot.y)
            players[uid] = bot.copy(
                x = newX,
                y = newY,
                z = newZ,
                yawDeg = newYaw,
                weaponId = botWeaponId,
                lastShotMs = lastShot,
                walkPhase = bot.walkPhase + dt * (diff.moveSpeed / 4f)
            )
        }
    }

    private fun triggerDamageFeedback(attackerPos: Pair<Float, Float>?) {
        damageFlashAlpha = 0.85f
        onHapticEvent?.invoke(HapticKind.DAMAGE)
        val me = players[localUid] ?: return
        if (attackerPos != null) {
            val ax = attackerPos.first - me.x
            val az = attackerPos.second - me.z
            val worldAngle = Math.toDegrees(atan2(ax.toDouble(), (-az).toDouble())).toFloat()
            val rel = ((worldAngle - me.yawDeg + 540f) % 360f) - 180f
            damageIndicator = FpsDamageIndicator(relativeAngleDeg = rel, alpha = 1f)
        } else {
            damageIndicator = FpsDamageIndicator(relativeAngleDeg = 0f, alpha = 0.85f)
        }
    }

    private fun applyDamage(
        killerUid: String,
        victimUid: String,
        damage: Int,
        headshot: Boolean,
        weaponName: String,
        attackerX: Float,
        attackerZ: Float
    ) {
        val victim = players[victimUid] ?: return
        val killer = players[killerUid] ?: return
        if (!victim.alive || matchFinished) return

        val newHp = (victim.hp - damage).coerceAtLeast(0)
        if (victimUid == localUid) {
            triggerDamageFeedback(attackerX to attackerZ)
        }

        if (isOnline && !victim.isBot && killerUid == localUid) {
            onOnlineDamageEvent?.invoke(victimUid, damage, killer.name, headshot, weaponName)
        }

        if (newHp <= 0) {
            players[victimUid] = victim.copy(
                hp = 0,
                alive = false,
                deaths = victim.deaths + 1,
                respawnTimerSec = 3.0f,
                hitFlash = 1f
            )
            dropFlagIfCarriedBy(victimUid)
            val updatedKiller = killer.copy(kills = killer.kills + 1)
            players[killerUid] = updatedKiller

            // CTF scores come from flag captures, not kills
            if (!gameMode.isFreeForAll && gameMode != FpsGameMode.CTF) {
                if (killer.team == FpsTeam.ALPHA) alphaScore++ else bravoScore++
            }
            pushKillFeed(killer.name, killer.team, victim.name, victim.team, weaponName, headshot)

            if (victimUid == localUid) {
                myStreak = 0
                deathRecap = FpsDeathRecap(killer.name, killer.team, weaponName, headshot)
            }

            if (killerUid == localUid) {
                sound.playKill()
                if (headshot) myHeadshots++
                myStreak++
                if (myStreak > myBestStreak) myBestStreak = myStreak
                if (myStreak == FPS_UAV_STREAK_REQ) {
                    uavRemainingSec = FPS_UAV_DURATION_SEC
                    uavBannerAlpha = 1f
                    sound.playUavOnline()
                }
            }

            // Win-condition handling per mode
            when (gameMode) {
                FpsGameMode.TDM -> {
                    if (alphaScore >= matchSize.targetKills) finishMatch(FpsTeam.ALPHA)
                    else if (bravoScore >= matchSize.targetKills) finishMatch(FpsTeam.BRAVO)
                }
                FpsGameMode.CTF -> {
                    // Capturing flags awards score & victory in updateCtfFlags()
                }
                FpsGameMode.FFA -> {
                    if (updatedKiller.kills >= matchSize.targetKills) {
                        finishFfaMatch(updatedKiller)
                    }
                }
                FpsGameMode.GUN_GAME -> {
                    val curTier = gunGameTiers[killerUid] ?: 0
                    val nextTier = curTier + 1
                    if (nextTier >= FpsWeapon.gunGameLadder.size) {
                        finishFfaMatch(updatedKiller)
                    } else {
                        gunGameTiers[killerUid] = nextTier
                        val nextWep = FpsWeapon.gunGameLadder[nextTier]
                        players[killerUid] = updatedKiller.copy(weaponId = nextWep.id)
                        if (killerUid == localUid) {
                            currentWeapon = nextWep
                            ammoCounts[nextWep.id] = loadout.effectiveMagSize(nextWep, playerLevel)
                            isReloading = false
                            isScoped = false
                            tierUpBannerText = "TIER ${nextTier + 1}/${FpsWeapon.gunGameLadder.size} • ${nextWep.shortName}!"
                            tierUpBannerAlpha = 1f
                            sound.playTierUp()
                        }
                    }
                }
            }
        } else {
            players[victimUid] = victim.copy(hp = newHp, hitFlash = 1f)
        }
    }

    // Returns CTF objective coordinates so bots actively steal, return, and capture flags
    private fun ctfBotObjectiveFor(bot: FpsPlayerState): Pair<Float, Float>? {
        val ownFlag = if (bot.team == FpsTeam.ALPHA) alphaFlag else bravoFlag
        val enemyFlag = if (bot.team == FpsTeam.ALPHA) bravoFlag else alphaFlag
        val ownHome = FpsMap.flagSpotFor(bot.team)
        return when {
            enemyFlag?.status == FpsFlagStatus.CARRIED && enemyFlag.carrierUid == bot.uid -> ownHome
            ownFlag?.status == FpsFlagStatus.DROPPED -> ownFlag.x to ownFlag.z
            enemyFlag != null && enemyFlag.status != FpsFlagStatus.CARRIED -> enemyFlag.x to enemyFlag.z
            else -> null
        }
    }

    private fun dropFlagIfCarriedBy(uid: String) {
        if (gameMode != FpsGameMode.CTF) return
        val dead = players[uid] ?: return
        val a = alphaFlag
        if (a != null && a.status == FpsFlagStatus.CARRIED && a.carrierUid == uid) {
            alphaFlag = a.copy(status = FpsFlagStatus.DROPPED, x = dead.x, z = dead.z, carrierUid = "")
            showFlagBanner("BLUE FLAG DROPPED")
        }
        val b = bravoFlag
        if (b != null && b.status == FpsFlagStatus.CARRIED && b.carrierUid == uid) {
            bravoFlag = b.copy(status = FpsFlagStatus.DROPPED, x = dead.x, z = dead.z, carrierUid = "")
            showFlagBanner("AMBER FLAG DROPPED")
        }
    }

    private fun updateCtfFlags() {
        var a = alphaFlag ?: return
        var b = bravoFlag ?: return
        val aHome = FpsMap.flagSpotFor(FpsTeam.ALPHA)
        val bHome = FpsMap.flagSpotFor(FpsTeam.BRAVO)

        // Sync carried coordinates with live carriers (drop if carrier vanished or died)
        if (a.status == FpsFlagStatus.CARRIED) {
            val c = players[a.carrierUid]
            a = if (c != null && c.alive) a.copy(x = c.x, z = c.z) else a.copy(status = FpsFlagStatus.DROPPED, carrierUid = "")
        }
        if (b.status == FpsFlagStatus.CARRIED) {
            val c = players[b.carrierUid]
            b = if (c != null && c.alive) b.copy(x = c.x, z = c.z) else b.copy(status = FpsFlagStatus.DROPPED, carrierUid = "")
        }

        for (p in players.values) {
            if (!p.alive) continue
            val isAlpha = p.team == FpsTeam.ALPHA
            val distA = dist2(p.x, p.z, a.x, a.z)
            val distB = dist2(p.x, p.z, b.x, b.z)

            if (isAlpha) {
                if (a.status == FpsFlagStatus.DROPPED && distA < 2.8f) {
                    a = a.copy(status = FpsFlagStatus.HOME, x = aHome.first, z = aHome.second, carrierUid = "")
                    showFlagBanner("BLUE FLAG RETURNED")
                    sound.playFlagReturn()
                }
                if (b.status != FpsFlagStatus.CARRIED && distB < 2.8f) {
                    b = b.copy(status = FpsFlagStatus.CARRIED, x = p.x, z = p.z, carrierUid = p.uid)
                    showFlagBanner("${p.name.uppercase()} TOOK AMBER FLAG!")
                    sound.playFlagPickup()
                }
                if (b.status == FpsFlagStatus.CARRIED && b.carrierUid == p.uid &&
                    a.status == FpsFlagStatus.HOME && dist2(p.x, p.z, aHome.first, aHome.second) < 3.2f
                ) {
                    alphaScore++
                    b = b.copy(status = FpsFlagStatus.HOME, x = bHome.first, z = bHome.second, carrierUid = "")
                    showFlagBanner("BLUE SQUAD CAPTURED THE FLAG!")
                    sound.playFlagCapture()
                    if (alphaScore >= FPS_CTF_TARGET_CAPTURES) finishMatch(FpsTeam.ALPHA)
                }
            } else {
                if (b.status == FpsFlagStatus.DROPPED && distB < 2.8f) {
                    b = b.copy(status = FpsFlagStatus.HOME, x = bHome.first, z = bHome.second, carrierUid = "")
                    showFlagBanner("AMBER FLAG RETURNED")
                    sound.playFlagReturn()
                }
                if (a.status != FpsFlagStatus.CARRIED && distA < 2.8f) {
                    a = a.copy(status = FpsFlagStatus.CARRIED, x = p.x, z = p.z, carrierUid = p.uid)
                    showFlagBanner("${p.name.uppercase()} TOOK BLUE FLAG!")
                    sound.playFlagPickup()
                }
                if (a.status == FpsFlagStatus.CARRIED && a.carrierUid == p.uid &&
                    b.status == FpsFlagStatus.HOME && dist2(p.x, p.z, bHome.first, bHome.second) < 3.2f
                ) {
                    bravoScore++
                    a = a.copy(status = FpsFlagStatus.HOME, x = aHome.first, z = aHome.second, carrierUid = "")
                    showFlagBanner("AMBER SQUAD CAPTURED THE FLAG!")
                    sound.playFlagCapture()
                    if (bravoScore >= FPS_CTF_TARGET_CAPTURES) finishMatch(FpsTeam.BRAVO)
                }
            }
        }
        alphaFlag = a
        bravoFlag = b
    }

    private fun showFlagBanner(text: String) {
        flagBannerText = text
        flagBannerAlpha = 1f
    }

    private fun resolveSpectateTarget(me: FpsPlayerState?): FpsPlayerState? {
        spectateCandidates.clear()
        if (me == null || me.alive || gameMode.isFreeForAll || matchFinished) return null
        for (p in players.values) {
            if (p.uid != localUid && p.alive && p.team == me.team) {
                spectateCandidates.add(p)
            }
        }
        if (spectateCandidates.isEmpty()) return null
        val idx = ((spectateIdx % spectateCandidates.size) + spectateCandidates.size) % spectateCandidates.size
        return spectateCandidates[idx]
    }

    private fun dist2(x1: Float, z1: Float, x2: Float, z2: Float): Float {
        val dx = x2 - x1
        val dz = z2 - z1
        return sqrt(dx * dx + dz * dz)
    }

    private fun finishMatch(winner: FpsTeam) {
        if (matchFinished) return
        matchFinished = true
        winnerTeam = winner
        winnerName = winner.label
        firingHeld = false
        sound.playVictory()
    }

    private fun finishFfaMatch(winner: FpsPlayerState?) {
        if (matchFinished) return
        matchFinished = true
        winnerUid = winner?.uid
        winnerTeam = winner?.team
        winnerName = winner?.name.orEmpty().ifBlank { "Champion" }
        firingHeld = false
        sound.playVictory()
    }

    private fun pushKillFeed(
        killerName: String,
        killerTeam: FpsTeam,
        victimName: String,
        victimTeam: FpsTeam,
        weaponName: String,
        headshot: Boolean
    ) {
        killFeed.add(
            0,
            FpsKillFeedItem(nextKillFeedId++, killerName, killerTeam, victimName, victimTeam, weaponName, headshot)
        )
        if (killFeed.size > 4) killFeed.removeAt(killFeed.lastIndex)
    }

    private fun spawnRemoteTracer(p: FpsPlayerState) {
        val yr = Math.toRadians(p.yawDeg.toDouble())
        val dx = sin(yr).toFloat()
        val dz = -cos(yr).toFloat()
        tracers += FpsTracer(p.x, p.y + 1.32f, p.z, p.x + dx * 28f, p.y + 1.25f, p.z + dz * 28f, 1f, 0.78f, 0.32f, 0.08f, 0.08f)
    }

    private fun spawnSparks(x: Float, y: Float, z: Float, isHitPlayer: Boolean, countOverride: Int? = null) {
        val baseCount = countOverride ?: if (isHitPlayer) 6 else 4
        val count = (baseCount * settings.graphicsQuality.sparkMultiplier).toInt().coerceAtLeast(1)
        val r = if (isHitPlayer) 1f else 0.96f
        val g = if (isHitPlayer) 0.35f else 0.86f
        val b = if (isHitPlayer) 0.16f else 0.52f
        repeat(count) {
            sparks += FpsSpark(
                x, y, z,
                (rng.nextFloat() * 2f - 1f) * 4.8f,
                rng.nextFloat() * 4.2f + 1.2f,
                (rng.nextFloat() * 2f - 1f) * 4.8f,
                r, g, b,
                if (countOverride != null) 0.42f else 0.24f
            )
        }
    }

    private fun rebuildRenderSnapshot() {
        val me = players[localUid] ?: return
        val eyeHeight = if (isCrouching) FpsMap.EYE_HEIGHT_CROUCH else FpsMap.EYE_HEIGHT_STAND
        val baseFov = settings.baseFovDeg.coerceIn(58f, 92f)
        val effAdsFov = loadout.effectiveAdsFov(currentWeapon, playerLevel)
        val targetFov = baseFov + (effAdsFov - baseFov) * adsBlend

        // Follow alive teammate with a crisp over-the-shoulder spectate camera when dead in team modes
        val spec = resolveSpectateTarget(me)
        val camX: Float
        val camY: Float
        val camZ: Float
        val camYaw: Float
        val camPitch: Float
        if (spec != null) {
            val sr = Math.toRadians(spec.yawDeg.toDouble())
            val rawCamX = spec.x - sin(sr).toFloat() * 3.1f
            val rawCamZ = spec.z + cos(sr).toFloat() * 3.1f
            val clamped = FpsMap.resolveMovement(spec.x, spec.y + 1.4f, spec.z, rawCamX, rawCamZ)
            camX = clamped.first
            camY = spec.y + 2.25f
            camZ = clamped.second
            camYaw = spec.yawDeg
            camPitch = -10f
        } else {
            camX = me.x
            camY = me.y + eyeHeight + if (me.alive) 0f else 1.8f
            camZ = me.z
            camYaw = me.yawDeg
            camPitch = me.pitchDeg
        }

        val effReload = loadout.effectiveReloadMs(currentWeapon, playerLevel)

        playersSnapBuffer.clear()
        playersSnapBuffer.addAll(players.values)
        pickupsSnapBuffer.clear()
        pickupsSnapBuffer.addAll(pickupStates)
        grenadesSnapBuffer.clear()
        grenadesSnapBuffer.addAll(grenades)

        snapshot = FpsRenderSnapshot(
            mapId = activeMapId,
            localUid = if (spec != null) spec.uid else localUid,
            localAlive = me.alive,
            camX = camX,
            camY = camY,
            camZ = camZ,
            camYawDeg = camYaw,
            camPitchDeg = camPitch,
            fovDeg = if (spec != null) 70f else targetFov,
            weapon = currentWeapon,
            isScoped = isScoped,
            adsBlend = adsBlend,
            isReloading = isReloading,
            reloadProgress = if (isReloading && effReload > 0L) {
                ((System.currentTimeMillis() - reloadStartMs).toFloat() / effReload).coerceIn(0f, 1f)
            } else 0f,
            walkPhase = walkPhase,
            recoilKick = recoilKick,
            muzzleFlashActive = !currentWeapon.isMelee && (System.currentTimeMillis() - muzzleFlashMs) in 0..65,
            enableShadows = settings.graphicsQuality.enableShadows,
            silencerActive = loadout.hasActiveSilencer(playerLevel),
            scopeActive = loadout.hasActiveScope(playerLevel),
            extMagActive = loadout.hasActiveExtMag(playerLevel),
            alphaFlag = alphaFlag,
            bravoFlag = bravoFlag,
            players = playersSnapBuffer.toList(),
            pickups = pickupsSnapBuffer.toList(),
            grenades = grenadesSnapBuffer.toList(),
            tracers = tracers.toList(),
            sparks = sparks.toList()
        )
    }

    private fun dist3(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float): Float {
        val dx = x2 - x1; val dy = y2 - y1; val dz = z2 - z1
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}
