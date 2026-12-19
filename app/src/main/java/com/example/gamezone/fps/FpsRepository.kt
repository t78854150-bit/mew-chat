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
import kotlin.random.Random

/**
 * Firestore repository backing `/fpsRooms/{roomId}` (1v1–4v4 multiplayer sync,
 * bot difficulty, pickups, grenades) and `/fpsStats/{userId}` (XP, level, stats,
 * and global leaderboard).
 */
class FpsRepository(appContext: Context) {
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        appContext.getString(R.string.firestore_database_id)
    )
    private val col = db.collection("fpsRooms")
    private val statsCol = db.collection("fpsStats")

    suspend fun createRoom(
        hostUid: String,
        hostName: String,
        hostAvatarBase64: String,
        matchSize: FpsMatchSize,
        botDifficulty: BotDifficulty = BotDifficulty.NORMAL
    ): Result<FpsRoomDoc> = runCatching {
        val roomId = generateRoomCode()
        val spawn = FpsMap.spawnFor(FpsTeam.ALPHA, 0)
        val initialPlayer = FpsPlayerState(
            uid = hostUid,
            name = hostName.ifBlank { "Host" },
            team = FpsTeam.ALPHA,
            x = spawn.x, y = spawn.y, z = spawn.z, yawDeg = spawn.yawDeg
        )
        val initialMask = "1".repeat(FpsMap.pickupSpots.size)
        val payload = hashMapOf<String, Any>(
            "roomId" to roomId,
            "hostUid" to hostUid,
            "teamSize" to matchSize.teamSize,
            "status" to "WAITING",
            "botDifficulty" to botDifficulty.key,
            "alphaScore" to 0,
            "bravoScore" to 0,
            "targetKills" to matchSize.targetKills,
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
            botDifficulty = botDifficulty.key,
            targetKills = matchSize.targetKills,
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

    suspend fun startMatch(roomId: String): Result<Unit> = runCatching {
        col.document(roomId.uppercase().trim()).update(
            mapOf(
                "status" to "PLAYING",
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun pushPlayerState(
        roomId: String,
        localState: FpsPlayerState,
        extraBots: Map<String, FpsPlayerState> = emptyMap(),
        alphaScore: Int? = null,
        bravoScore: Int? = null,
        pickupMask: String? = null,
        grenadeEvent: String? = null,
        lastKillEvent: String? = null,
        finishedWinner: FpsTeam? = null
    ) {
        runCatching {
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
            if (!grenadeEvent.isNullOrBlank()) map["grenadeEvent"] = grenadeEvent.take(140)
            if (!lastKillEvent.isNullOrBlank()) map["lastKillEvent"] = lastKillEvent.take(120)
            if (finishedWinner != null) {
                map["status"] = "FINISHED"
                map["winnerTeam"] = finishedWinner.key
            }
            col.document(roomId.uppercase().trim()).update(map).await()
        }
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
                if (aScore >= room.targetKills || bScore >= room.targetKills) {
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
        ref.set(payload).await()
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

    @Suppress("UNCHECKED_CAST")
    private fun parseDoc(snap: DocumentSnapshot): FpsRoomDoc? {
        if (!snap.exists()) return null
        val d = snap.data ?: return null
        return FpsRoomDoc(
            roomId = (d["roomId"] as? String).orEmpty().ifBlank { snap.id },
            hostUid = (d["hostUid"] as? String).orEmpty(),
            teamSize = (d["teamSize"] as? Number)?.toInt()?.coerceIn(1, 4) ?: 2,
            status = (d["status"] as? String).orEmpty().ifBlank { "WAITING" },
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

    private fun generateRoomCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(6) {
            repeat(6) { append(chars[Random.nextInt(chars.length)]) }
        }
    }
}
