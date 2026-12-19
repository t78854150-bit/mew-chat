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
 * Handles player physics, ramp elevation, weapons/ADS/reload, hitboxes, smart tactical AI bots,
 * bullet tracers, sparks, respawn, and online multiplayer state merging.
 */
class FpsGameEngine(
    val localUid: String,
    val localName: String,
    val localTeam: FpsTeam,
    val matchSize: FpsMatchSize,
    val isOnline: Boolean,
    val isHost: Boolean,
    private val sound: FpsSoundEngine,
    private val onOnlineDamageEvent: ((victimUid: String, damage: Int, killerName: String, headshot: Boolean, weaponName: String) -> Unit)? = null
) {
    private val lock = Any()
    private val rng = Random(System.currentTimeMillis())

    private val players = LinkedHashMap<String, FpsPlayerState>()
    private val botTargets = HashMap<String, Pair<Float, Float>>()
    private val botFireCooldowns = HashMap<String, Long>()

    private val tracers = CopyOnWriteArrayList<FpsTracer>()
    private val sparks = CopyOnWriteArrayList<FpsSpark>()
    private val killFeed = ArrayList<FpsKillFeedItem>()
    private var nextKillFeedId = 1L

    // Local control inputs written from Compose touch UI thread
    @Volatile var moveForward: Float = 0f
    @Volatile var moveRight: Float = 0f
    @Volatile var firingHeld: Boolean = false
    @Volatile var isScoped: Boolean = false
    @Volatile var isCrouching: Boolean = false

    // Pending jump/reload triggers
    @Volatile private var jumpRequested: Boolean = false

    // Local camera & weapon runtime state
    private var vy = 0f
    private var grounded = true
    private var currentWeapon = FpsWeapon.RIFLE
    private val ammoCounts = intArrayOf(
        FpsWeapon.RIFLE.magSize,
        FpsWeapon.SHOTGUN.magSize,
        FpsWeapon.SNIPER.magSize
    )
    private var lastFireMs = 0L
    private var reloadStartMs = 0L
    private var isReloading = false
    private var adsBlend = 0f
    private var recoilKick = 0f
    private var muzzleFlashMs = 0L
    private var hitMarkerAlpha = 0f
    private var hitMarkerHeadshot = false
    private var damageFlashAlpha = 0f
    private var walkPhase = 0f
    private var lastFootstepPhase = 0f

    private var alphaScore = 0
    private var bravoScore = 0
    private var timeLeftSec = 180f
    private var matchFinished = false
    private var winnerTeam: FpsTeam? = null
    private var lastKillEventSeen = ""

    @Volatile
    private var snapshot = FpsRenderSnapshot(
        localUid = localUid,
        localAlive = true,
        camX = 0f, camY = 1.62f, camZ = 0f,
        camYawDeg = 45f, camPitchDeg = 0f,
        fovDeg = 72f,
        weapon = FpsWeapon.RIFLE,
        isScoped = false,
        adsBlend = 0f,
        isReloading = false,
        reloadProgress = 0f,
        walkPhase = 0f,
        recoilKick = 0f,
        muzzleFlashActive = false,
        players = emptyList(),
        tracers = emptyList(),
        sparks = emptyList()
    )

    @Volatile
    var hudState = FpsHudState(localTeam = localTeam, targetKills = matchSize.targetKills)
        private set

    init {
        setupInitialRoster(emptyMap(), emptyMap())
    }

    fun setupInitialRoster(
        humanTeams: Map<String, FpsTeam>,
        humanNames: Map<String, String>
    ) {
        synchronized(lock) {
            players.clear()
            botTargets.clear()
            botFireCooldowns.clear()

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
                    hp = 100, alive = true
                )
            }

            // Add local user first
            addPlayer(localUid, localName, humanTeams[localUid] ?: localTeam, isBot = false)

            // Add online human teammates/enemies
            for ((uid, t) in humanTeams) {
                if (uid == localUid) continue
                addPlayer(uid, humanNames[uid] ?: "Player", t, isBot = false)
            }

            // Auto-fill remaining seats up to matchSize per team with smart Tactical AI Bots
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

            rebuildRenderSnapshot()
        }
    }

    /** Called by drag-to-look touch area on right half of 16:9 screen. */
    fun addLookDelta(dxPx: Float, dyPx: Float) {
        synchronized(lock) {
            val me = players[localUid] ?: return
            if (!me.alive || matchFinished) return
            val sensitivity = if (isScoped && currentWeapon.isFullScope) 0.085f else if (isScoped) 0.14f else 0.22f
            val newYaw = (me.yawDeg + dxPx * sensitivity + 3600f) % 360f
            val newPitch = (me.pitchDeg - dyPx * sensitivity).coerceIn(-68f, 68f)
            players[localUid] = me.copy(yawDeg = newYaw, pitchDeg = newPitch)
        }
    }

    fun requestJump() {
        jumpRequested = true
    }

    fun toggleScope() {
        isScoped = !isScoped
    }

    fun toggleCrouch() {
        isCrouching = !isCrouching
    }

    fun selectWeapon(weapon: FpsWeapon) {
        if (currentWeapon == weapon) return
        currentWeapon = weapon
        isReloading = false
        isScoped = false
        recoilKick = 0.22f
        sound.playReload()
    }

    fun startReload() {
        if (isReloading) return
        if (ammoCounts[currentWeapon.id] >= currentWeapon.magSize) return
        isReloading = true
        isScoped = false
        reloadStartMs = System.currentTimeMillis()
        sound.playReload()
    }

    fun getLocalPlayerState(): FpsPlayerState? = synchronized(lock) { players[localUid] }

    /** Syncs incoming Firestore online player positions, scores, and kill feed. */
    fun applyRemoteRoomState(room: FpsRoomDoc) {
        synchronized(lock) {
            alphaScore = maxOf(alphaScore, room.alphaScore)
            bravoScore = maxOf(bravoScore, room.bravoScore)
            if (room.status == "FINISHED" && !matchFinished) {
                matchFinished = true
                winnerTeam = FpsTeam.fromKey(room.winnerTeam)
                sound.playVictory()
            }
            val now = System.currentTimeMillis()
            for ((uid, raw) in room.players) {
                if (uid == localUid) {
                    // Check if remote shot dropped our HP
                    val remoteSelf = FpsPlayerState.decodePacket(uid, raw) ?: continue
                    val localSelf = players[localUid] ?: continue
                    if (remoteSelf.hp < localSelf.hp && localSelf.alive) {
                        damageFlashAlpha = 0.85f
                        players[localUid] = localSelf.copy(
                            hp = remoteSelf.hp,
                            alive = remoteSelf.hp > 0,
                            deaths = if (remoteSelf.hp <= 0) localSelf.deaths + 1 else localSelf.deaths,
                            respawnTimerSec = if (remoteSelf.hp <= 0) 3.0f else 0f
                        )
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
                    pushKillFeed(
                        parts[0],
                        FpsTeam.fromKey(parts[1]),
                        parts[2],
                        FpsTeam.fromKey(parts[3]),
                        parts[4],
                        parts.getOrNull(5) == "1"
                    )
                }
            }
        }
    }

    fun getBotStatesForSync(): Map<String, FpsPlayerState> = synchronized(lock) {
        players.filterValues { it.isBot }
    }

    fun getRenderSnapshot(): FpsRenderSnapshot = snapshot

    /** Advances game physics, AI bots, particles, and screen-space projections. */
    fun step(dt: Float, viewW: Int, viewH: Int, vpMatrix: FloatArray) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            if (!matchFinished) {
                timeLeftSec = (timeLeftSec - dt).coerceAtLeast(0f)
                if (timeLeftSec <= 0f) {
                    finishMatch(if (alphaScore >= bravoScore) FpsTeam.ALPHA else FpsTeam.BRAVO)
                }
            }

            // Smooth ADS zoom & recoil recovery
            val targetAds = if (isScoped && !isReloading) 1f else 0f
            adsBlend += (targetAds - adsBlend) * (dt * 14f).coerceAtMost(1f)
            recoilKick = (recoilKick - dt * 6.2f).coerceAtLeast(0f)
            hitMarkerAlpha = (hitMarkerAlpha - dt * 3.8f).coerceAtLeast(0f)
            damageFlashAlpha = (damageFlashAlpha - dt * 2.4f).coerceAtLeast(0f)

            // Reload completion
            if (isReloading) {
                val elapsed = now - reloadStartMs
                if (elapsed >= currentWeapon.reloadMs) {
                    ammoCounts[currentWeapon.id] = currentWeapon.magSize
                    isReloading = false
                }
            }

            // Local player movement & shooting
            updateLocalPlayer(dt, now)

            // Smart AI bots run locally in offline mode OR on the room host in online mode
            if (!isOnline || isHost) {
                updateBots(dt, now)
            }

            // Respawn countdowns & hit flash decay
            for ((uid, p) in players.entries.toList()) {
                val decayedFlash = (p.hitFlash - dt * 5f).coerceAtLeast(0f)
                if (!p.alive) {
                    val newTimer = p.respawnTimerSec - dt
                    if (newTimer <= 0f && !matchFinished) {
                        val sp = FpsMap.spawnFor(p.team, abs(uid.hashCode()) % 4)
                        players[uid] = p.copy(
                            x = sp.x, y = sp.y, z = sp.z, yawDeg = sp.yawDeg, pitchDeg = 0f,
                            hp = 100, alive = true, respawnTimerSec = 0f, hitFlash = 0f
                        )
                        if (uid == localUid) {
                            ammoCounts[0] = FpsWeapon.RIFLE.magSize
                            ammoCounts[1] = FpsWeapon.SHOTGUN.magSize
                            ammoCounts[2] = FpsWeapon.SNIPER.magSize
                            isReloading = false
                        }
                    } else {
                        players[uid] = p.copy(respawnTimerSec = newTimer.coerceAtLeast(0f), hitFlash = decayedFlash)
                    }
                } else if (decayedFlash != p.hitFlash) {
                    players[uid] = p.copy(hitFlash = decayedFlash)
                }
            }

            // Update tracers & sparks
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

            // Trim old kill feed entries
            killFeed.removeAll { now - it.createdAtMs > 6500L }

            // Project visible teammates & enemies to 2D screen overlay coordinates
            val me = players[localUid]
            val tags = ArrayList<ProjectedEnemyTag>()
            if (me != null) {
                val eyeY = me.y + if (isCrouching) FpsMap.EYE_HEIGHT_CROUCH else FpsMap.EYE_HEIGHT_STAND
                for (p in players.values) {
                    if (p.uid == localUid || !p.alive) continue
                    val dist = dist3(me.x, eyeY, me.z, p.x, p.y + 1.2f, p.z)
                    if (dist > 78f) continue
                    val isEnemy = p.team != me.team
                    if (isEnemy && !FpsMap.hasLineOfSight(me.x, eyeY, me.z, p.x, p.y + 1.4f, p.z)) continue
                    val pt = FpsGlRenderer.projectPointToScreen(vpMatrix, p.x, p.y + 2.15f, p.z) ?: continue
                    tags += ProjectedEnemyTag(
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
            hudState = FpsHudState(
                localTeam = curMe?.team ?: localTeam,
                hp = curMe?.hp ?: 0,
                alive = curMe?.alive ?: false,
                respawnSec = kotlin.math.ceil((curMe?.respawnTimerSec ?: 0f).toDouble()).toInt(),
                weapon = currentWeapon,
                ammoInMag = ammoCounts[currentWeapon.id],
                isReloading = isReloading,
                reloadProgress = if (isReloading) ((now - reloadStartMs).toFloat() / currentWeapon.reloadMs).coerceIn(0f, 1f) else 0f,
                isScoped = isScoped,
                isCrouching = isCrouching,
                alphaScore = alphaScore,
                bravoScore = bravoScore,
                targetKills = matchSize.targetKills,
                timeLeftSec = timeLeftSec.toInt(),
                myKills = curMe?.kills ?: 0,
                myDeaths = curMe?.deaths ?: 0,
                hitMarkerAlpha = hitMarkerAlpha,
                hitMarkerHeadshot = hitMarkerHeadshot,
                damageFlashAlpha = damageFlashAlpha,
                muzzleFlashActive = (now - muzzleFlashMs) in 0..65,
                killFeed = killFeed.toList(),
                projectedTags = tags,
                localX = curMe?.x ?: 0f,
                localZ = curMe?.z ?: 0f,
                localYawDeg = curMe?.yawDeg ?: 0f,
                minimapPlayers = players.values.toList(),
                matchFinished = matchFinished,
                winnerTeam = winnerTeam,
                scoreboard = players.values.sortedWith(compareBy({ it.team.ordinal }, { -it.kills }))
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

        val moveSpeed = when {
            isCrouching -> 4.3f
            isScoped -> 5.2f
            else -> 7.6f
        }
        val dx = (fwdX * moveForward + rightX * moveRight) * moveSpeed * dt
        val dz = (fwdZ * moveForward + rightZ * moveRight) * moveSpeed * dt

        val (nx, nz) = FpsMap.resolveMovement(me.x, me.y, me.z, me.x + dx, me.z + dz)

        // Vertical jump + gravity + ramp ground tracking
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

        players[localUid] = me.copy(x = nx, y = ny, z = nz, walkPhase = walkPhase)

        // Firing weapon
        if (firingHeld && !isReloading && (now - lastFireMs) >= currentWeapon.fireIntervalMs) {
            val ammo = ammoCounts[currentWeapon.id]
            if (ammo <= 0) {
                startReload()
            } else {
                fireLocalWeapon(now)
            }
        }
    }

    private fun fireLocalWeapon(now: Long) {
        val me = players[localUid] ?: return
        lastFireMs = now
        muzzleFlashMs = now
        ammoCounts[currentWeapon.id] = (ammoCounts[currentWeapon.id] - 1).coerceAtLeast(0)
        recoilKick = 1.0f
        sound.playWeaponShot(currentWeapon)

        val eyeY = me.y + if (isCrouching) FpsMap.EYE_HEIGHT_CROUCH else FpsMap.EYE_HEIGHT_STAND
        val spreadDeg = if (isScoped) currentWeapon.adsSpreadDeg else currentWeapon.baseSpreadDeg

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
                maxRange = currentWeapon.maxRange
            )

            // Spawn bright bullet tracer from right-hand gun muzzle offset
            val rx = cos(yawRad).toFloat()
            val rz = sin(yawRad).toFloat()
            tracers += FpsTracer(
                me.x + dx * 0.7f + rx * 0.18f,
                eyeY - 0.14f + dy * 0.7f,
                me.z + dz * 0.7f + rz * 0.18f,
                hit.hitX, hit.hitY, hit.hitZ,
                1f, 0.90f, 0.42f, 0.08f, 0.08f
            )

            // Impact sparks
            spawnSparks(hit.hitX, hit.hitY, hit.hitZ, isHitPlayer = hit.hitPlayerUid != null)

            if (hit.hitPlayerUid != null) {
                hitAny = true
                if (hit.isHeadshot) hitHead = true
                val dmg = (currentWeapon.damage * (if (hit.isHeadshot) currentWeapon.headshotMultiplier else 1f)).toInt()
                applyDamage(localUid, hit.hitPlayerUid, dmg, hit.isHeadshot, currentWeapon.shortName)
            }
        }

        if (hitAny) {
            hitMarkerAlpha = 1f
            hitMarkerHeadshot = hitHead
            sound.playHitMarker(hitHead)
        }

        // Authentic upward recoil kick
        val cur = players[localUid] ?: return
        players[localUid] = cur.copy(
            pitchDeg = (cur.pitchDeg + currentWeapon.recoilKickPitch * 0.52f).coerceIn(-68f, 68f),
            lastShotMs = now
        )

        if (ammoCounts[currentWeapon.id] == 0) {
            startReload()
        }
    }

    private fun updateBots(dt: Float, now: Long) {
        for (uid in players.keys.toList()) {
            val bot = players[uid] ?: continue
            if (!bot.isBot || !bot.alive || matchFinished) continue

            // Find closest visible enemy
            var target: FpsPlayerState? = null
            var bestDist = 56f
            for (other in players.values) {
                if (!other.alive || other.team == bot.team) continue
                val d = dist3(bot.x, bot.y, bot.z, other.x, other.y, other.z)
                if (d < bestDist && FpsMap.hasLineOfSight(bot.x, bot.y + 1.5f, bot.z, other.x, other.y + 1.4f, other.z)) {
                    bestDist = d
                    target = other
                }
            }

            var newX = bot.x
            var newZ = bot.z
            var newYaw = bot.yawDeg
            var lastShot = bot.lastShotMs

            if (target != null) {
                // Aim smoothly at enemy + slight tactical strafe
                val tx = target.x - bot.x
                val tz = target.z - bot.z
                newYaw = ((Math.toDegrees(atan2(tx.toDouble(), (-tz).toDouble()))).toFloat() + 360f) % 360f
                val strafeDir = if ((uid.hashCode() + (now / 1500L).toInt()) % 2 == 0) 1f else -1f
                val rightX = cos(Math.toRadians(newYaw.toDouble())).toFloat()
                val rightZ = sin(Math.toRadians(newYaw.toDouble())).toFloat()
                val moveStep = if (bestDist > 20f) 4.4f else 2.8f
                val stepX = (if (bestDist > 16f) tx / bestDist * 0.65f else 0f) + rightX * strafeDir * 0.72f
                val stepZ = (if (bestDist > 16f) tz / bestDist * 0.65f else 0f) + rightZ * strafeDir * 0.72f
                val res = FpsMap.resolveMovement(bot.x, bot.y, bot.z, bot.x + stepX * moveStep * dt, bot.z + stepZ * moveStep * dt)
                newX = res.first; newZ = res.second

                // Fire at enemy with fair reaction cooldown
                val cd = botFireCooldowns[uid] ?: 0L
                if (now >= cd) {
                    botFireCooldowns[uid] = now + rng.nextLong(420L, 860L)
                    lastShot = now
                    val hitChance = when {
                        bestDist < 14f -> 0.56f
                        bestDist < 28f -> 0.36f
                        else -> 0.22f
                    }
                    val endX = target.x + (rng.nextFloat() * 1.4f - 0.7f)
                    val endY = target.y + 1.25f + (rng.nextFloat() * 0.6f - 0.3f)
                    val endZ = target.z + (rng.nextFloat() * 1.4f - 0.7f)
                    tracers += FpsTracer(bot.x, bot.y + 1.3f, bot.z, endX, endY, endZ, 1f, 0.75f, 0.30f, 0.08f, 0.08f)
                    if (rng.nextFloat() < hitChance) {
                        val dmg = rng.nextInt(11, 19)
                        applyDamage(bot.uid, target.uid, dmg, false, "RIFLE")
                    }
                }
            } else {
                // Tactical lane patrol
                val wp = botTargets.getOrPut(uid) { FpsMap.botWaypoints[rng.nextInt(FpsMap.botWaypoints.size)] }
                val vx = wp.first - bot.x
                val vz = wp.second - bot.z
                val d = sqrt(vx * vx + vz * vz)
                if (d < 2.2f) {
                    botTargets[uid] = FpsMap.botWaypoints[rng.nextInt(FpsMap.botWaypoints.size)]
                } else {
                    newYaw = ((Math.toDegrees(atan2(vx.toDouble(), (-vz).toDouble()))).toFloat() + 360f) % 360f
                    val speed = 4.9f
                    val res = FpsMap.resolveMovement(bot.x, bot.y, bot.z, bot.x + (vx / d) * speed * dt, bot.z + (vz / d) * speed * dt)
                    newX = res.first; newZ = res.second
                }
            }

            val newY = FpsMap.floorHeightAt(newX, newZ, bot.y)
            players[uid] = bot.copy(
                x = newX,
                y = newY,
                z = newZ,
                yawDeg = newYaw,
                lastShotMs = lastShot,
                walkPhase = bot.walkPhase + dt * 1.25f
            )
        }
    }

    private fun applyDamage(
        killerUid: String,
        victimUid: String,
        damage: Int,
        headshot: Boolean,
        weaponName: String
    ) {
        val victim = players[victimUid] ?: return
        val killer = players[killerUid] ?: return
        if (!victim.alive || matchFinished) return

        val newHp = (victim.hp - damage).coerceAtLeast(0)
        if (victimUid == localUid) {
            damageFlashAlpha = 0.85f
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
            players[killerUid] = killer.copy(kills = killer.kills + 1)

            if (killer.team == FpsTeam.ALPHA) alphaScore++ else bravoScore++
            pushKillFeed(killer.name, killer.team, victim.name, victim.team, weaponName, headshot)

            if (killerUid == localUid) {
                sound.playKill()
            }

            if (alphaScore >= matchSize.targetKills) {
                finishMatch(FpsTeam.ALPHA)
            } else if (bravoScore >= matchSize.targetKills) {
                finishMatch(FpsTeam.BRAVO)
            }
        } else {
            players[victimUid] = victim.copy(hp = newHp, hitFlash = 1f)
        }
    }

    private fun finishMatch(winner: FpsTeam) {
        if (matchFinished) return
        matchFinished = true
        winnerTeam = winner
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

    private fun spawnSparks(x: Float, y: Float, z: Float, isHitPlayer: Boolean) {
        val count = if (isHitPlayer) 6 else 4
        val r = if (isHitPlayer) 1f else 0.96f
        val g = if (isHitPlayer) 0.35f else 0.86f
        val b = if (isHitPlayer) 0.16f else 0.52f
        repeat(count) {
            sparks += FpsSpark(
                x, y, z,
                (rng.nextFloat() * 2f - 1f) * 4.5f,
                rng.nextFloat() * 3.8f + 1.0f,
                (rng.nextFloat() * 2f - 1f) * 4.5f,
                r, g, b,
                0.24f
            )
        }
    }

    private fun rebuildRenderSnapshot() {
        val me = players[localUid] ?: return
        val eyeHeight = if (isCrouching) FpsMap.EYE_HEIGHT_CROUCH else FpsMap.EYE_HEIGHT_STAND
        val targetFov = 72f + (currentWeapon.adsFov - 72f) * adsBlend
        snapshot = FpsRenderSnapshot(
            localUid = localUid,
            localAlive = me.alive,
            camX = me.x,
            camY = me.y + eyeHeight + if (me.alive) 0f else 1.8f,
            camZ = me.z,
            camYawDeg = me.yawDeg,
            camPitchDeg = me.pitchDeg,
            fovDeg = targetFov,
            weapon = currentWeapon,
            isScoped = isScoped,
            adsBlend = adsBlend,
            isReloading = isReloading,
            reloadProgress = if (isReloading) ((System.currentTimeMillis() - reloadStartMs).toFloat() / currentWeapon.reloadMs).coerceIn(0f, 1f) else 0f,
            walkPhase = walkPhase,
            recoilKick = recoilKick,
            muzzleFlashActive = (System.currentTimeMillis() - muzzleFlashMs) in 0..65,
            players = players.values.toList(),
            tracers = tracers.toList(),
            sparks = sparks.toList()
        )
    }

    private fun dist3(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float): Float {
        val dx = x2 - x1; val dy = y2 - y1; val dz = z2 - z1
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}
