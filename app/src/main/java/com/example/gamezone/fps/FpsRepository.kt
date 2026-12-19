package com.example.gamezone.fps

import android.content.Context
import com.example.R
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

/**
 * Firestore repository backing `/fpsRooms/{roomId}` (multiplayer sync for TDM,
 * FFA, and Gun Game, bot difficulty, pickups, grenades), `/fpsStats/{userId}`
 * (XP, level, combat stats, global leaderboard), and `/fpsMissions/{userId}`
 * (daily missions and XP claims).
 */
class FpsRepository(appContext: Context) {
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        appContext.getString(R.string.firestore_database_id)
    )
    private val col = db.collection("fpsRooms")
    private val statsCol = db.collection("fpsStats")
    private val missionsCol = db.collection("fpsMissions")

    // Returns current UTC date key (yyyy-MM-dd) so daily missions roll over consistently.
    fun todayUtcDateKey(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }

    suspend fun createRoom(
        hostUid: String,
        hostName: String,
        hostAvatarBase64: String,
        matchSize: FpsMatchSize,
        botDifficulty: BotDifficulty = BotDifficulty.NORMAL,
        gameMode: FpsGameMode = FpsGameMode.TDM,
        mapId: FpsMapId = FpsMapId.SANDSTONE
    ): Result<FpsRoomDoc> = runCatching {
        val roomId = generateRoomCode()
        FpsMap.setActiveMap(mapId)
        val spawn = FpsMap.spawnFor(FpsTeam.ALPHA, 0)
        val initialPlayer = FpsPlayerState(
            uid = hostUid,
            name = hostName.ifBlank { "Host" },
            team = FpsTeam.ALPHA,
            x = spawn.x, y = spawn.y, z = spawn.z, yawDeg = spawn.yawDeg
        )
        val initialMask = "1".repeat(FpsMap.mapData(mapId).pickupSpots.size)
        val targetKills = when (gameMode) {
            FpsGameMode.CTF -> FPS_CTF_TARGET_CAPTURES
            FpsGameMode.GUN_GAME -> FpsWeapon.gunGameLadder.size
            FpsGameMode.FFA -> matchSize.targetKills.coerceAtLeast(10)
            FpsGameMode.TDM -> matchSize.targetKills
        }
        val initialVotes = mapOf(hostUid to mapId.key)
        val payload = hashMapOf<String, Any>(
            "roomId" to roomId,
            "hostUid" to hostUid,
            "teamSize" to matchSize.teamSize,
            "status" to "WAITING",
            "gameMode" to gameMode.key,
            "mapId" to mapId.key,
            "mapVotes" to initialVotes,
            "ctfState" to "",
            "botDifficulty" to botDifficulty.key,
            "alphaScore" to 0,
            "bravoScore" to 0,
            "targetKills" to targetKills,
            "memberUids" to listOf(hostUid),
            "teamMap" to mapOf(hostUid to FpsTeam.ALPHA.key),
            "nameMap" to mapOf(hostUid to hostName.ifBlank { "Host" }.take(24)),
            "avatarMap" to mapOf(hostUid to hostAvatarBase64.take(24_000)),
            "players" to mapOf(hostUid to initialPlayer.encodePacket()),
            "pickupMask" to initialMask,
            "grenadeEvent" to "",
            "lastKillEvent" to "",
            "winnerTeam" to "",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        col.document(roomId).set(payload).await()
        FpsRoomDoc(
            roomId = roomId,
            hostUid = hostUid,
            teamSize = matchSize.teamSize,
            status = "WAITING",
            gameMode = gameMode.key,
            mapId = mapId.key,
            mapVotes = initialVotes,
            ctfState = "",
            botDifficulty = botDifficulty.key,
            targetKills = targetKills,
            memberUids = listOf(hostUid),
            teamMap = mapOf(hostUid to FpsTeam.ALPHA.key),
            nameMap = mapOf(hostUid to hostName.ifBlank { "Host" }),
            avatarMap = mapOf(hostUid to hostAvatarBase64),
            players = mapOf(hostUid to initialPlayer.encodePacket()),
            pickupMask = initialMask
        )
    }

    suspend fun joinRoom(
        roomId: String,
        uid: String,
        name: String,
        avatarBase64: String
    ): Result<FpsRoomDoc> = runCatching {
        val cleanId = roomId.uppercase().trim()
        val snap = col.document(cleanId).get().await()
        val room = parseDoc(snap) ?: error("Room $cleanId not found")
        if (uid in room.memberUids) return@runCatching room
        if (room.status != "WAITING") error("Match already started")
        val maxPlayers = room.teamSize * 2
        if (room.memberUids.size >= maxPlayers) error("Room is full ($maxPlayers/$maxPlayers)")

        val alphaCount = room.alphaMembers().size
        val bravoCount = room.bravoMembers().size
        val chosenTeam = if (alphaCount <= bravoCount && alphaCount < room.teamSize) {
            FpsTeam.ALPHA
        } else if (bravoCount < room.teamSize) {
            FpsTeam.BRAVO
        } else {
            FpsTeam.ALPHA
        }

        val slotIdx = if (chosenTeam == FpsTeam.ALPHA) alphaCount else bravoCount
        val sp = FpsMap.spawnFor(chosenTeam, slotIdx)
        val pState = FpsPlayerState(
            uid = uid,
            name = name.ifBlank { "Player" },
            team = chosenTeam,
            x = sp.x, y = sp.y, z = sp.z, yawDeg = sp.yawDeg
        )

        val updates = hashMapOf<String, Any>(
            "memberUids" to (room.memberUids + uid),
            "teamMap.$uid" to chosenTeam.key,
            "nameMap.$uid" to name.ifBlank { "Player" }.take(24),
            "avatarMap.$uid" to avatarBase64.take(24_000),
            "players.$uid" to pState.encodePacket(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        col.document(cleanId).update(updates).await()
        room.copy(
            memberUids = room.memberUids + uid,
            teamMap = room.teamMap + (uid to chosenTeam.key),
            nameMap = room.nameMap + (uid to name.ifBlank { "Player" }),
            players = room.players + (uid to pState.encodePacket())
        )
    }

    /** Host assigns a player to either Blue Squad (CT) or Amber Squad (T). */
    suspend fun assignPlayerTeam(roomId: String, targetUid: String, newTeam: FpsTeam): Result<Unit> = runCatching {
        val cleanId = roomId.uppercase().trim()
        val snap = col.document(cleanId).get().await()
        val room = parseDoc(snap) ?: error("Room not found")
        val sp = FpsMap.spawnFor(newTeam, 0)
        val existingPacket = room.players[targetUid]?.let { FpsPlayerState.decodePacket(targetUid, it) }
        val updatedState = (existingPacket ?: FpsPlayerState(targetUid, room.nameMap[targetUid] ?: "Player", newTeam))
            .copy(team = newTeam, x = sp.x, y = sp.y, z = sp.z, yawDeg = sp.yawDeg)

        col.document(cleanId).update(
            mapOf(
                "teamMap.$targetUid" to newTeam.key,
                "players.$targetUid" to updatedState.encodePacket(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    // Host updates bot difficulty inside the online lobby
    suspend fun updateBotDifficulty(roomId: String, difficulty: BotDifficulty): Result<Unit> = runCatching {
        col.document(roomId.uppercase().trim()).update(
            mapOf(
                "botDifficulty" to difficulty.key,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    // Host switches between TDM, CTF, FFA, and Gun Game while in the lobby
    suspend fun updateGameMode(roomId: String, mode: FpsGameMode): Result<Unit> = runCatching {
        val cleanId = roomId.uppercase().trim()
        val snap = col.document(cleanId).get().await()
        val room = parseDoc(snap) ?: error("Room not found")
        val targetKills = when (mode) {
            FpsGameMode.CTF -> FPS_CTF_TARGET_CAPTURES
            FpsGameMode.GUN_GAME -> FpsWeapon.gunGameLadder.size
            FpsGameMode.FFA -> room.matchSize().targetKills.coerceAtLeast(10)
            FpsGameMode.TDM -> room.matchSize().targetKills
        }
        col.document(cleanId).update(
            mapOf(
                "gameMode" to mode.key,
                "targetKills" to targetKills,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    // Any joined squad member can cast or change their map vote in the waiting lobby
    suspend fun voteMap(roomId: String, uid: String, mapId: FpsMapId): Result<Unit> = runCatching {
        col.document(roomId.uppercase().trim()).update(
            mapOf(
                "mapVotes.$uid" to mapId.key,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun selectMap(roomId: String, mapId: FpsMapId): Result<Unit> = runCatching {
        col.document(roomId.uppercase().trim()).update(
            mapOf(
                "mapId" to mapId.key,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    // Locks in the winning map from lobby votes and starts the match
    suspend fun startMatch(roomId: String): Result<FpsMapId> = runCatching {
        val cleanId = roomId.uppercase().trim()
        val snap = col.document(cleanId).get().await()
        val room = parseDoc(snap) ?: error("Room not found")
        val winnerMap = room.winningMapId()
        val initMask = "1".repeat(FpsMap.mapData(winnerMap).pickupSpots.size)
        col.document(cleanId).update(
            mapOf(
                "status" to "PLAYING",
                "mapId" to winnerMap.key,
                "pickupMask" to initMask,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        winnerMap
    }

    // Returns Result so the game loop can measure RTT ping and trigger auto-reconnect on failures.
    suspend fun pushPlayerState(
        roomId: String,
        localState: FpsPlayerState,
        extraBots: Map<String, FpsPlayerState> = emptyMap(),
        alphaScore: Int? = null,
        bravoScore: Int? = null,
        pickupMask: String? = null,
        ctfState: String? = null,
        grenadeEvent: String? = null,
        lastKillEvent: String? = null,
        finishedWinner: FpsTeam? = null
    ): Result<Unit> = runCatching {
        val map = hashMapOf<String, Any>(
            "players.${localState.uid}" to localState.encodePacket(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        for ((bUid, bState) in extraBots) {
            map["players.$bUid"] = bState.encodePacket()
        }
        if (alphaScore != null) map["alphaScore"] = alphaScore.coerceIn(0, 100)
        if (bravoScore != null) map["bravoScore"] = bravoScore.coerceIn(0, 100)
        if (!pickupMask.isNullOrBlank()) map["pickupMask"] = pickupMask.take(32)
        if (!ctfState.isNullOrBlank()) map["ctfState"] = ctfState.take(190)
        if (!grenadeEvent.isNullOrBlank()) map["grenadeEvent"] = grenadeEvent.take(140)
        if (!lastKillEvent.isNullOrBlank()) map["lastKillEvent"] = lastKillEvent.take(120)
        if (finishedWinner != null) {
            map["status"] = "FINISHED"
            map["winnerTeam"] = finishedWinner.key
        }
        col.document(roomId.uppercase().trim()).update(map).await()
    }

    suspend fun applyDamageToRemotePlayer(
        roomId: String,
        victimUid: String,
        damage: Int,
        killerName: String,
        killerTeam: FpsTeam,
        headshot: Boolean,
        weaponName: String
    ) {
        runCatching {
            val cleanId = roomId.uppercase().trim()
            val ref = col.document(cleanId)
            val snap = ref.get().await()
            val room = parseDoc(snap) ?: return@runCatching
            val raw = room.players[victimUid] ?: return@runCatching
            val victim = FpsPlayerState.decodePacket(victimUid, raw) ?: return@runCatching
            val newHp = (victim.hp - damage).coerceAtLeast(0)
            val updated = victim.copy(hp = newHp, alive = newHp > 0)
            val updates = hashMapOf<String, Any>(
                "players.$victimUid" to updated.encodePacket(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (newHp <= 0 && victim.hp > 0) {
                val aScore = room.alphaScore + if (killerTeam == FpsTeam.ALPHA) 1 else 0
                val bScore = room.bravoScore + if (killerTeam == FpsTeam.BRAVO) 1 else 0
                updates["alphaScore"] = aScore
                updates["bravoScore"] = bScore
                updates["lastKillEvent"] = "$killerName|${killerTeam.key}|${victim.name}|${victim.team.key}|$weaponName|${if (headshot) "1" else "0"}"
                if (!room.resolvedGameMode().isFreeForAll && (aScore >= room.targetKills || bScore >= room.targetKills)) {
                    updates["status"] = "FINISHED"
                    updates["winnerTeam"] = if (aScore >= room.targetKills) FpsTeam.ALPHA.key else FpsTeam.BRAVO.key
                }
            }
            ref.update(updates).await()
        }
    }

    suspend fun deleteRoom(roomId: String): Result<Unit> = runCatching {
        col.document(roomId.uppercase().trim()).delete().await()
    }

    fun observeRoom(roomId: String): Flow<FpsRoomDoc?> = callbackFlow {
        val cleanId = roomId.uppercase().trim()
        val reg: ListenerRegistration = col.document(cleanId).addSnapshotListener { snap, err ->
            if (err != null) {
                trySend(null)
                return@addSnapshotListener
            }
            trySend(if (snap != null && snap.exists()) parseDoc(snap) else null)
        }
        awaitClose { reg.remove() }
    }

    // Propagates snapshot listener errors so the match screen can trigger automatic reconnect.
    fun observeRoomWithStatus(roomId: String): Flow<Result<FpsRoomDoc?>> = callbackFlow {
        val cleanId = roomId.uppercase().trim()
        val reg: ListenerRegistration = col.document(cleanId).addSnapshotListener { snap, err ->
            if (err != null) {
                trySend(Result.failure(err))
                return@addSnapshotListener
            }
            trySend(Result.success(if (snap != null && snap.exists()) parseDoc(snap) else null))
        }
        awaitClose { reg.remove() }
    }

    // Saves match XP, level, and combat stats to the signed-in user's own `/fpsStats/{uid}` document
    suspend fun saveMatchResultStats(
        uid: String,
        displayName: String,
        avatarBase64: String,
        kills: Int,
        deaths: Int,
        headshots: Int,
        shotsHit: Int,
        won: Boolean,
        bestStreak: Int
    ): Result<Pair<FpsStats, Int>> = runCatching {
        val safeKills = kills.coerceAtLeast(0)
        val safeDeaths = deaths.coerceAtLeast(0)
        val safeHeadshots = headshots.coerceIn(0, safeKills)
        val safeShotsHit = shotsHit.coerceAtLeast(safeKills)
        val xpGained = (safeKills * 50) + (safeHeadshots * 25) + (if (won) 180 else 0) + 60

        val ref = statsCol.document(uid)
        val existing = parseStatsDoc(ref.get().await())
        val totalXp = (existing?.xp ?: 0) + xpGained
        val updated = FpsStats(
            userId = uid,
            displayName = displayName.ifBlank { existing?.displayName ?: "Player" }.take(30),
            avatarBase64 = avatarBase64.take(24_000).ifBlank { existing?.avatarBase64.orEmpty() },
            xp = totalXp,
            level = FpsStats.computeLevel(totalXp),
            kills = (existing?.kills ?: 0) + safeKills,
            deaths = (existing?.deaths ?: 0) + safeDeaths,
            headshots = (existing?.headshots ?: 0) + safeHeadshots,
            shotsHit = (existing?.shotsHit ?: 0) + safeShotsHit,
            matchesPlayed = (existing?.matchesPlayed ?: 0) + 1,
            matchesWon = (existing?.matchesWon ?: 0) + (if (won) 1 else 0),
            bestStreak = maxOf(existing?.bestStreak ?: 0, bestStreak.coerceAtLeast(0))
        )
        writeStatsDoc(updated)
        updated to xpGained
    }

    // Live observer for a single player's XP, level, and combat stats
    fun observeMyStats(uid: String): Flow<FpsStats?> = callbackFlow {
        val reg: ListenerRegistration = statsCol.document(uid).addSnapshotListener { snap, err ->
            if (err != null) {
                trySend(null)
                return@addSnapshotListener
            }
            trySend(if (snap != null && snap.exists()) parseStatsDoc(snap) else null)
        }
        awaitClose { reg.remove() }
    }

    // Global leaderboard ranked by total XP descending
    fun observeLeaderboard(limit: Long = 30L): Flow<List<FpsStats>> = callbackFlow {
        val reg: ListenerRegistration = statsCol
            .orderBy("xp", Query.Direction.DESCENDING)
            .limit(limit.coerceIn(1L, 100L))
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val rows = snap.documents.mapNotNull { parseStatsDoc(it) }
                trySend(rows)
            }
        awaitClose { reg.remove() }
    }

    // Observes the signed-in user's daily missions, resetting cleanly if the UTC date rolled over.
    fun observeDailyMissions(uid: String): Flow<FpsDailyMissionsDoc> = callbackFlow {
        val reg: ListenerRegistration = missionsCol.document(uid).addSnapshotListener { snap, err ->
            val today = todayUtcDateKey()
            if (err != null || snap == null || !snap.exists()) {
                trySend(FpsDailyMissionsDoc(userId = uid, dateKey = today))
                return@addSnapshotListener
            }
            val parsed = parseMissionsDoc(snap, uid)
            if (parsed.dateKey != today) {
                trySend(FpsDailyMissionsDoc(userId = uid, dateKey = today))
            } else {
                trySend(parsed)
            }
        }
        awaitClose { reg.remove() }
    }

    // Records post-match progress into `/fpsMissions/{uid}` for today's UTC date key.
    suspend fun recordMatchMissions(
        uid: String,
        kills: Int,
        headshots: Int,
        won: Boolean
    ): Result<FpsDailyMissionsDoc> = runCatching {
        val today = todayUtcDateKey()
        val ref = missionsCol.document(uid)
        val snap = ref.get().await()
        val base = if (snap.exists()) {
            val parsed = parseMissionsDoc(snap, uid)
            if (parsed.dateKey == today) parsed else FpsDailyMissionsDoc(userId = uid, dateKey = today)
        } else {
            FpsDailyMissionsDoc(userId = uid, dateKey = today)
        }
        val updated = base.copy(
            userId = uid,
            dateKey = today,
            matchesPlayed = (base.matchesPlayed + 1).coerceIn(0, 10_000),
            kills = (base.kills + kills.coerceAtLeast(0)).coerceIn(0, 100_000),
            headshots = (base.headshots + headshots.coerceAtLeast(0)).coerceIn(0, 100_000),
            wins = (base.wins + if (won) 1 else 0).coerceIn(0, 10_000)
        )
        writeMissionsDoc(updated)
        updated
    }

    // Validates completion and unclaimed status, marks mission claimed, and grants XP into `/fpsStats/{uid}`.
    suspend fun claimMissionReward(
        uid: String,
        displayName: String,
        avatarBase64: String,
        missionId: String
    ): Result<Pair<FpsDailyMissionsDoc, Int>> = runCatching {
        val def = FpsMissionCatalog.byId(missionId) ?: error("Unknown mission")
        val today = todayUtcDateKey()
        val ref = missionsCol.document(uid)
        val snap = ref.get().await()
        if (!snap.exists()) error("Mission progress not found")
        val current = parseMissionsDoc(snap, uid)
        if (current.dateKey != today) error("Daily missions reset — play a match first")
        if (!current.isComplete(def)) error("Mission not completed yet")
        if (current.isClaimed(def)) error("Reward already claimed")

        val updatedMissions = current.copy(
            claimedIds = (current.claimedIds + def.id).distinct().take(16)
        )
        writeMissionsDoc(updatedMissions)

        val statsRef = statsCol.document(uid)
        val existingStats = parseStatsDoc(statsRef.get().await())
        val newXp = ((existingStats?.xp ?: 0) + def.xpReward).coerceAtMost(10_000_000)
        val updatedStats = FpsStats(
            userId = uid,
            displayName = displayName.ifBlank { existingStats?.displayName ?: "Player" }.take(30),
            avatarBase64 = avatarBase64.take(24_000).ifBlank { existingStats?.avatarBase64.orEmpty() },
            xp = newXp,
            level = FpsStats.computeLevel(newXp),
            kills = existingStats?.kills ?: 0,
            deaths = existingStats?.deaths ?: 0,
            headshots = existingStats?.headshots ?: 0,
            shotsHit = existingStats?.shotsHit ?: 0,
            matchesPlayed = existingStats?.matchesPlayed ?: 0,
            matchesWon = existingStats?.matchesWon ?: 0,
            bestStreak = existingStats?.bestStreak ?: 0
        )
        writeStatsDoc(updatedStats)
        updatedMissions to def.xpReward
    }

    private suspend fun writeStatsDoc(updated: FpsStats) {
        val payload = hashMapOf<String, Any>(
            "userId" to updated.userId,
            "displayName" to updated.displayName,
            "avatarBase64" to updated.avatarBase64,
            "xp" to updated.xp,
            "level" to updated.level,
            "kills" to updated.kills,
            "deaths" to updated.deaths,
            "headshots" to updated.headshots,
            "shotsHit" to updated.shotsHit,
            "matchesPlayed" to updated.matchesPlayed,
            "matchesWon" to updated.matchesWon,
            "bestStreak" to updated.bestStreak,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        statsCol.document(updated.userId).set(payload).await()
    }

    private suspend fun writeMissionsDoc(doc: FpsDailyMissionsDoc) {
        val payload = hashMapOf<String, Any>(
            "userId" to doc.userId,
            "dateKey" to doc.dateKey,
            "matchesPlayed" to doc.matchesPlayed,
            "kills" to doc.kills,
            "headshots" to doc.headshots,
            "wins" to doc.wins,
            "claimedIds" to doc.claimedIds.take(16),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        missionsCol.document(doc.userId).set(payload).await()
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseDoc(snap: DocumentSnapshot): FpsRoomDoc? {
        if (!snap.exists()) return null
        val d = snap.data ?: return null
        return FpsRoomDoc(
            roomId = (d["roomId"] as? String).orEmpty().ifBlank { snap.id },
            hostUid = (d["hostUid"] as? String).orEmpty(),
            teamSize = (d["teamSize"] as? Number)?.toInt()?.coerceIn(1, 4) ?: 2,
            status = (d["status"] as? String).orEmpty().ifBlank { "WAITING" },
            gameMode = (d["gameMode"] as? String).orEmpty().ifBlank { FpsGameMode.TDM.key },
            mapId = (d["mapId"] as? String).orEmpty().ifBlank { FpsMapId.SANDSTONE.key },
            mapVotes = (d["mapVotes"] as? Map<*, *>)?.entries
                ?.mapNotNull { (k, v) -> (k as? String)?.let { ks -> ks to (v as? String ?: FpsMapId.SANDSTONE.key) } }
                ?.toMap().orEmpty(),
            ctfState = (d["ctfState"] as? String).orEmpty(),
            botDifficulty = (d["botDifficulty"] as? String).orEmpty().ifBlank { BotDifficulty.NORMAL.key },
            alphaScore = (d["alphaScore"] as? Number)?.toInt() ?: 0,
            bravoScore = (d["bravoScore"] as? Number)?.toInt() ?: 0,
            targetKills = (d["targetKills"] as? Number)?.toInt() ?: 14,
            memberUids = (d["memberUids"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
            teamMap = (d["teamMap"] as? Map<*, *>)?.entries
                ?.mapNotNull { (k, v) -> (k as? String)?.let { ks -> ks to (v as? String ?: "ALPHA") } }
                ?.toMap().orEmpty(),
            nameMap = (d["nameMap"] as? Map<*, *>)?.entries
                ?.mapNotNull { (k, v) -> (k as? String)?.let { ks -> ks to (v as? String ?: "Player") } }
                ?.toMap().orEmpty(),
            avatarMap = (d["avatarMap"] as? Map<*, *>)?.entries
                ?.mapNotNull { (k, v) -> (k as? String)?.let { ks -> ks to (v as? String ?: "") } }
                ?.toMap().orEmpty(),
            players = (d["players"] as? Map<*, *>)?.entries
                ?.mapNotNull { (k, v) -> (k as? String)?.let { ks -> ks to (v as? String ?: "") } }
                ?.toMap().orEmpty(),
            pickupMask = (d["pickupMask"] as? String).orEmpty(),
            grenadeEvent = (d["grenadeEvent"] as? String).orEmpty(),
            lastKillEvent = (d["lastKillEvent"] as? String).orEmpty(),
            winnerTeam = (d["winnerTeam"] as? String).orEmpty(),
            createdAt = snap.getTimestamp("createdAt"),
            updatedAt = snap.getTimestamp("updatedAt")
        )
    }

    private fun parseStatsDoc(snap: DocumentSnapshot): FpsStats? {
        if (!snap.exists()) return null
        val d = snap.data ?: return null
        val xp = (d["xp"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
        return FpsStats(
            userId = (d["userId"] as? String).orEmpty().ifBlank { snap.id },
            displayName = (d["displayName"] as? String).orEmpty().ifBlank { "Player" },
            avatarBase64 = (d["avatarBase64"] as? String).orEmpty(),
            xp = xp,
            level = (d["level"] as? Number)?.toInt()?.coerceAtLeast(1) ?: FpsStats.computeLevel(xp),
            kills = (d["kills"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            deaths = (d["deaths"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            headshots = (d["headshots"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            shotsHit = (d["shotsHit"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            matchesPlayed = (d["matchesPlayed"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            matchesWon = (d["matchesWon"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            bestStreak = (d["bestStreak"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            updatedAt = snap.getTimestamp("updatedAt")
        )
    }

    private fun parseMissionsDoc(snap: DocumentSnapshot, fallbackUid: String): FpsDailyMissionsDoc {
        val d = snap.data ?: return FpsDailyMissionsDoc(userId = fallbackUid, dateKey = todayUtcDateKey())
        return FpsDailyMissionsDoc(
            userId = (d["userId"] as? String).orEmpty().ifBlank { fallbackUid },
            dateKey = (d["dateKey"] as? String).orEmpty(),
            matchesPlayed = (d["matchesPlayed"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            kills = (d["kills"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            headshots = (d["headshots"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            wins = (d["wins"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
            claimedIds = (d["claimedIds"] as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
            updatedAt = snap.getTimestamp("updatedAt")
        )
    }

    private fun generateRoomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(6) {
            repeat(6) { append(chars[Random.nextInt(chars.length)]) }
        }
    }
}
