package com.example.gamezone

import android.content.Context
import com.example.R
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

/**
 * Real-time Firestore multiplayer repository for Ludo friend rooms (`ludoGames/{gameId}`).
 * Uses the project's named Firestore database via `R.string.firestore_database_id`.
 */
class LudoRepository(private val appContext: Context) {
    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
    }

    private val gamesCol get() = db.collection("ludoGames")

    fun generateGameId(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { chars[Random.nextInt(chars.length)] }.joinToString("")
    }

    suspend fun createRoom(
        hostUid: String,
        hostName: String,
        hostAvatarBase64: String,
        playerCount: Int,
        requestedGameId: String = generateGameId()
    ): Result<LudoRoomDoc> {
        val cleanId = requestedGameId.uppercase().replace(Regex("[^A-Z0-9_]"), "").take(16).ifBlank { generateGameId() }
        val safeCount = playerCount.coerceIn(2, 4)
        val activeSeats = LudoEngine.seatsForPlayerCount(safeCount).map { it.toLong() }
        val cleanName = hostName.trim().ifBlank { "Player 1" }.take(24)
        val cleanAvatar = hostAvatarBase64.take(200_000)

        return try {
            val payload = hashMapOf(
                "gameId" to cleanId,
                "hostUid" to hostUid,
                "playerCount" to safeCount,
                "activeSeats" to activeSeats,
                "memberUids" to listOf(hostUid),
                "seatUids" to mapOf("0" to hostUid),
                "seatNames" to mapOf("0" to cleanName),
                "seatAvatars" to mapOf("0" to cleanAvatar),
                "seatBots" to mapOf("0" to false),
                "status" to "WAITING",
                "tokensCsv" to LudoRoomDoc.encodeTokens(List(4) { List(4) { -1 } }),
                "currentSeat" to 0L,
                "diceValue" to 6L,
                "hasRolled" to false,
                "consecutiveSixes" to 0L,
                "rankings" to emptyList<Long>(),
                "winnerSeat" to -1L,
                "statusText" to "Waiting for friends to join ($cleanId)…",
                "lastEvent" to LudoEventKind.NONE.name,
                "reactionSeq" to 0L,
                "reactionSeat" to 0L,
                "reactionBadge" to "",
                "reactionText" to "",
                "version" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            gamesCol.document(cleanId).set(payload).await()
            val created = gamesCol.document(cleanId).get().await().toObject(LudoRoomDoc::class.java)
                ?: LudoRoomDoc(
                    id = cleanId,
                    gameId = cleanId,
                    hostUid = hostUid,
                    playerCount = safeCount,
                    activeSeats = activeSeats,
                    memberUids = listOf(hostUid),
                    seatUids = mapOf("0" to hostUid),
                    seatNames = mapOf("0" to cleanName),
                    seatAvatars = mapOf("0" to cleanAvatar),
                    seatBots = mapOf("0" to false),
                    status = "WAITING"
                )
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun joinRoom(
        gameId: String,
        uid: String,
        name: String,
        avatarBase64: String
    ): Result<Int> {
        val cleanId = gameId.uppercase().replace(Regex("[^A-Z0-9_]"), "").take(16)
        if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("Invalid game code"))
        val cleanName = name.trim().ifBlank { "Friend" }.take(24)
        val cleanAvatar = avatarBase64.take(200_000)
        val ref = gamesCol.document(cleanId)

        return try {
            val assignedSeat = db.runTransaction { tx ->
                val snap = tx.get(ref)
                if (!snap.exists()) throw IllegalStateException("Game room $cleanId not found")
                val doc = snap.toObject(LudoRoomDoc::class.java)
                    ?: throw IllegalStateException("Game room unreadable")

                // Already seated? Return existing seat cleanly.
                val existingEntry = doc.seatUids.entries.firstOrNull { it.value == uid }
                if (existingEntry != null) {
                    return@runTransaction existingEntry.key.toIntOrNull() ?: 0
                }

                val active = doc.activeSeats.map { it.toInt() }.ifEmpty { LudoEngine.seatsForPlayerCount(doc.playerCount) }
                val openSeat = active.firstOrNull { seat ->
                    doc.seatUids[seat.toString()].isNullOrBlank() && doc.seatBots[seat.toString()] != true
                } ?: throw IllegalStateException("This Ludo room is already full")

                val newSeatUids = doc.seatUids.toMutableMap().apply { put(openSeat.toString(), uid) }
                val newSeatNames = doc.seatNames.toMutableMap().apply { put(openSeat.toString(), cleanName) }
                val newSeatAvatars = doc.seatAvatars.toMutableMap().apply { put(openSeat.toString(), cleanAvatar) }
                val newSeatBots = doc.seatBots.toMutableMap().apply { put(openSeat.toString(), false) }
                val newMembers = (doc.memberUids + uid).distinct()
                val allFilled = active.all { s ->
                    !newSeatUids[s.toString()].isNullOrBlank() || newSeatBots[s.toString()] == true
                }
                val newStatus = if (allFilled) "PLAYING" else doc.status
                val statusMsg = if (allFilled) {
                    val starter = newSeatNames[doc.currentSeat.toString()].orEmpty().ifBlank { "Red" }
                    "Match started! $starter's turn!"
                } else {
                    "$cleanName joined! Waiting for more players…"
                }

                tx.update(
                    ref,
                    mapOf(
                        "memberUids" to newMembers,
                        "seatUids" to newSeatUids,
                        "seatNames" to newSeatNames,
                        "seatAvatars" to newSeatAvatars,
                        "seatBots" to newSeatBots,
                        "status" to newStatus,
                        "statusText" to statusMsg,
                        "version" to doc.version + 1L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                openSeat
            }.await()
            Result.success(assignedSeat)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun startWithBotsForEmptySeats(gameId: String): Result<Unit> {
        val ref = gamesCol.document(gameId)
        val botNames = mapOf(1 to "Mew Bot", 2 to "MewChat AI", 3 to "Leo Bot")
        return try {
            db.runTransaction { tx ->
                val snap = tx.get(ref)
                val doc = snap.toObject(LudoRoomDoc::class.java) ?: return@runTransaction
                val active = doc.activeSeats.map { it.toInt() }.ifEmpty { LudoEngine.seatsForPlayerCount(doc.playerCount) }
                val newNames = doc.seatNames.toMutableMap()
                val newBots = doc.seatBots.toMutableMap()
                val newUids = doc.seatUids.toMutableMap()
                for (seat in active) {
                    val key = seat.toString()
                    if (newUids[key].isNullOrBlank() && newBots[key] != true) {
                        newUids[key] = "bot_$seat"
                        newNames[key] = botNames[seat] ?: "AI Bot"
                        newBots[key] = true
                    }
                }
                val starter = newNames[doc.currentSeat.toString()].orEmpty().ifBlank { "Red" }
                tx.update(
                    ref,
                    mapOf(
                        "seatUids" to newUids,
                        "seatNames" to newNames,
                        "seatBots" to newBots,
                        "status" to "PLAYING",
                        "statusText" to "Game started! $starter's turn!",
                        "version" to doc.version + 1L,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeGame(gameId: String): Flow<LudoRoomDoc?> = callbackFlow {
        val cleanId = gameId.uppercase().replace(Regex("[^A-Z0-9_]"), "").take(16)
        if (cleanId.isBlank()) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val listener = gamesCol.document(cleanId).addSnapshotListener { snap, err ->
            if (err != null) {
                trySend(null)
                return@addSnapshotListener
            }
            trySend(snap?.toObject(LudoRoomDoc::class.java))
        }
        awaitClose { listener.remove() }
    }

    suspend fun pushState(gameId: String, state: LudoState): Result<Unit> {
        return try {
            val statusStr = if (state.winnerSeat != null) "FINISHED" else "PLAYING"
            gamesCol.document(gameId).update(
                mapOf(
                    "status" to statusStr,
                    "tokensCsv" to LudoRoomDoc.encodeTokens(state.tokens),
                    "currentSeat" to state.currentSeat.toLong(),
                    "diceValue" to state.diceValue.toLong(),
                    "hasRolled" to state.hasRolled,
                    "consecutiveSixes" to state.consecutiveSixes.toLong(),
                    "rankings" to state.rankings.map { it.toLong() },
                    "winnerSeat" to (state.winnerSeat?.toLong() ?: -1L),
                    "statusText" to state.statusText.take(120),
                    "lastEvent" to state.lastEvent.name,
                    "version" to state.version,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendReaction(
        gameId: String,
        seat: Int,
        badgeKey: String,
        text: String
    ): Result<Unit> {
        return try {
            val seq = System.currentTimeMillis()
            gamesCol.document(gameId).update(
                mapOf(
                    "reactionSeq" to seq,
                    "reactionSeat" to seat.toLong(),
                    "reactionBadge" to badgeKey.take(16),
                    "reactionText" to text.take(40),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteRoom(gameId: String): Result<Unit> {
        val cleanId = gameId.uppercase().replace(Regex("[^A-Z0-9_]"), "").take(16)
        if (cleanId.isBlank()) return Result.success(Unit)
        return try {
            gamesCol.document(cleanId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
