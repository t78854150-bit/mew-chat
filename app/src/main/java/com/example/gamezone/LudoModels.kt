package com.example.gamezone

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlin.random.Random

/**
 * Exact 15x15 Ludo King-style board geometry and pure rules engine.
 * Seat 0 = Red (bottom-left), Seat 1 = Green (top-left),
 * Seat 2 = Yellow (top-right), Seat 3 = Blue (bottom-right).
 */
data class GridCoord(val col: Float, val row: Float)

enum class LudoMode(val key: String) {
    VS_AI_1V1("vs_ai_1v1"),
    ONLINE_FRIENDS("online_friends");

    companion object {
        fun fromKey(raw: String?): LudoMode =
            entries.firstOrNull { it.key == raw } ?: VS_AI_1V1
    }
}

enum class LudoSeatColor(
    val seat: Int,
    val label: String,
    val startTrackIndex: Int,
    val primaryHex: Long,
    val darkHex: Long,
    val lightHex: Long,
    val softHex: Long
) {
    RED(
        seat = 0,
        label = "Red",
        startTrackIndex = 0,
        primaryHex = 0xFFEF233C,
        darkHex = 0xFFA41623,
        lightHex = 0xFFFF6B7B,
        softHex = 0xFFFFE5E8
    ),
    GREEN(
        seat = 1,
        label = "Green",
        startTrackIndex = 13,
        primaryHex = 0xFF16A34A,
        darkHex = 0xFF0F6B32,
        lightHex = 0xFF4ADE80,
        softHex = 0xFFDCFCE7
    ),
    YELLOW(
        seat = 2,
        label = "Yellow",
        startTrackIndex = 26,
        primaryHex = 0xFFF59E0B,
        darkHex = 0xFFB45309,
        lightHex = 0xFFFDE047,
        softHex = 0xFFFEF3C7
    ),
    BLUE(
        seat = 3,
        label = "Blue",
        startTrackIndex = 39,
        primaryHex = 0xFF2563EB,
        darkHex = 0xFF1D4ED8,
        lightHex = 0xFF60A5FA,
        softHex = 0xFFDBEAFE
    );

    companion object {
        fun bySeat(seat: Int): LudoSeatColor =
            entries.firstOrNull { it.seat == seat } ?: RED
    }
}

data class LudoPlayerInfo(
    val seat: Int,
    val uid: String,
    val name: String,
    val avatarBase64: String = "",
    val isBot: Boolean = false
)

enum class LudoEventKind {
    NONE,
    ROLLED,
    ROLLED_SIX,
    TRIPLE_SIX_FORFEIT,
    NO_MOVES,
    MOVED,
    CAPTURED,
    REACHED_HOME,
    WON
}

data class LudoMoveResult(
    val state: LudoState,
    val movedSeat: Int,
    val movedTokenIndex: Int,
    val fromProgress: Int,
    val toProgress: Int,
    val capturedSeat: Int? = null,
    val capturedTokenIndex: Int? = null,
    val capturedTrackIndex: Int? = null,
    val reachedHome: Boolean = false,
    val wonSeat: Int? = null,
    val bonusTurn: Boolean = false,
    val eventKind: LudoEventKind = LudoEventKind.MOVED
)

data class LudoReactionEvent(
    val id: Long = System.currentTimeMillis(),
    val seat: Int = 0,
    val badgeKey: String = "gg",
    val text: String = ""
)

data class LudoState(
    val activeSeats: List<Int> = listOf(0, 2),
    val players: Map<Int, LudoPlayerInfo> = emptyMap(),
    // 4 seats x 4 tokens (-1 = yard, 0..50 = outer track, 51..55 = home lane, 56 = finished)
    val tokens: List<List<Int>> = List(4) { List(4) { -1 } },
    val currentSeat: Int = 0,
    val diceValue: Int = 6,
    val hasRolled: Boolean = false,
    val consecutiveSixes: Int = 0,
    val rankings: List<Int> = emptyList(),
    val winnerSeat: Int? = null,
    val statusText: String = "Tap the dice to roll!",
    val lastEvent: LudoEventKind = LudoEventKind.NONE,
    val version: Long = 0L
) {
    fun tokensForSeat(seat: Int): List<Int> =
        tokens.getOrNull(seat) ?: List(4) { -1 }

    fun homeCount(seat: Int): Int =
        tokensForSeat(seat).count { it >= LudoBoard.HOME_PROGRESS }

    fun yardCount(seat: Int): Int =
        tokensForSeat(seat).count { it < 0 }

    fun isFinished(seat: Int): Boolean = homeCount(seat) >= 4

    fun isGameOver(): Boolean = winnerSeat != null
}

object LudoBoard {
    const val GRID_SIZE = 15
    const val TRACK_LEN = 52
    const val HOME_LANE_START = 51
    const val HOME_PROGRESS = 56

    // Safe squares: all 4 start tiles + 4 star tiles
    val SAFE_TRACK_INDICES: Set<Int> = setOf(0, 8, 13, 21, 26, 34, 39, 47)
    val STAR_TRACK_INDICES: Set<Int> = setOf(8, 21, 34, 47)

    // Clockwise 52-square main track starting at Red's entry (6, 13)
    val MAIN_TRACK: List<GridCoord> = listOf(
        // Red arm up (0..4)
        GridCoord(6f, 13f), GridCoord(6f, 12f), GridCoord(6f, 11f), GridCoord(6f, 10f), GridCoord(6f, 9f),
        // Green arm bottom leftwards (5..10)
        GridCoord(5f, 8f), GridCoord(4f, 8f), GridCoord(3f, 8f), GridCoord(2f, 8f), GridCoord(1f, 8f), GridCoord(0f, 8f),
        // Left tip + Green arm top edge (11..12)
        GridCoord(0f, 7f), GridCoord(0f, 6f),
        // Green start rightwards (13..17)
        GridCoord(1f, 6f), GridCoord(2f, 6f), GridCoord(3f, 6f), GridCoord(4f, 6f), GridCoord(5f, 6f),
        // Top arm left upwards (18..23)
        GridCoord(6f, 5f), GridCoord(6f, 4f), GridCoord(6f, 3f), GridCoord(6f, 2f), GridCoord(6f, 1f), GridCoord(6f, 0f),
        // Top tip + Yellow arm top edge (24..25)
        GridCoord(7f, 0f), GridCoord(8f, 0f),
        // Yellow start downwards (26..30)
        GridCoord(8f, 1f), GridCoord(8f, 2f), GridCoord(8f, 3f), GridCoord(8f, 4f), GridCoord(8f, 5f),
        // Blue arm top rightwards (31..36)
        GridCoord(9f, 6f), GridCoord(10f, 6f), GridCoord(11f, 6f), GridCoord(12f, 6f), GridCoord(13f, 6f), GridCoord(14f, 6f),
        // Right tip + Blue arm bottom edge (37..38)
        GridCoord(14f, 7f), GridCoord(14f, 8f),
        // Blue start leftwards (39..43)
        GridCoord(13f, 8f), GridCoord(12f, 8f), GridCoord(11f, 8f), GridCoord(10f, 8f), GridCoord(9f, 8f),
        // Bottom arm right downwards (44..49)
        GridCoord(8f, 9f), GridCoord(8f, 10f), GridCoord(8f, 11f), GridCoord(8f, 12f), GridCoord(8f, 13f), GridCoord(8f, 14f),
        // Bottom tip + wrap edge back to (6,13) (50..51)
        GridCoord(7f, 14f), GridCoord(6f, 14f)
    )

    // Colored home columns (progress 51..55 -> index 0..4) + center triangle goal (56 -> index 5)
    private val HOME_COLUMNS: Map<Int, List<GridCoord>> = mapOf(
        0 to listOf(
            GridCoord(7f, 13f), GridCoord(7f, 12f), GridCoord(7f, 11f),
            GridCoord(7f, 10f), GridCoord(7f, 9f), GridCoord(7f, 7.85f)
        ),
        1 to listOf(
            GridCoord(1f, 7f), GridCoord(2f, 7f), GridCoord(3f, 7f),
            GridCoord(4f, 7f), GridCoord(5f, 7f), GridCoord(6.15f, 7f)
        ),
        2 to listOf(
            GridCoord(7f, 1f), GridCoord(7f, 2f), GridCoord(7f, 3f),
            GridCoord(7f, 4f), GridCoord(7f, 5f), GridCoord(7f, 6.15f)
        ),
        3 to listOf(
            GridCoord(13f, 7f), GridCoord(12f, 7f), GridCoord(11f, 7f),
            GridCoord(10f, 7f), GridCoord(9f, 7f), GridCoord(7.85f, 7f)
        )
    )

    // 4 circular base pads inside each 6x6 corner yard (centered symmetrically inside the white tray)
    private val YARD_PADS: Map<Int, List<GridCoord>> = mapOf(
        0 to listOf( // Red bottom-left (cols 0..5, rows 9..14)
            GridCoord(1.65f, 10.65f), GridCoord(3.35f, 10.65f),
            GridCoord(1.65f, 12.35f), GridCoord(3.35f, 12.35f)
        ),
        1 to listOf( // Green top-left (cols 0..5, rows 0..5)
            GridCoord(1.65f, 1.65f), GridCoord(3.35f, 1.65f),
            GridCoord(1.65f, 3.35f), GridCoord(3.35f, 3.35f)
        ),
        2 to listOf( // Yellow top-right (cols 9..14, rows 0..5)
            GridCoord(10.65f, 1.65f), GridCoord(12.35f, 1.65f),
            GridCoord(10.65f, 3.35f), GridCoord(12.35f, 3.35f)
        ),
        3 to listOf( // Blue bottom-right (cols 9..14, rows 9..14)
            GridCoord(10.65f, 10.65f), GridCoord(12.35f, 10.65f),
            GridCoord(10.65f, 12.35f), GridCoord(12.35f, 12.35f)
        )
    )

    fun yardPadCoord(seat: Int, tokenIndex: Int): GridCoord =
        YARD_PADS[seat]?.getOrNull(tokenIndex.coerceIn(0, 3)) ?: GridCoord(2f, 11f)

    fun trackIndexFor(seat: Int, progress: Int): Int? {
        if (progress < 0 || progress >= HOME_LANE_START) return null
        val start = LudoSeatColor.bySeat(seat).startTrackIndex
        return (start + progress) % TRACK_LEN
    }

    fun isSafeSquare(trackIndex: Int): Boolean = trackIndex in SAFE_TRACK_INDICES

    fun cellCenterCoord(seat: Int, tokenIndex: Int, progress: Int): GridCoord {
        if (progress < 0) return yardPadCoord(seat, tokenIndex)
        if (progress in 0 until HOME_LANE_START) {
            val idx = trackIndexFor(seat, progress) ?: 0
            return MAIN_TRACK[idx]
        }
        val laneIdx = (progress - HOME_LANE_START).coerceIn(0, 5)
        return HOME_COLUMNS[seat]?.getOrNull(laneIdx) ?: GridCoord(7f, 7f)
    }

    fun homeColumnCoords(seat: Int): List<GridCoord> =
        HOME_COLUMNS[seat].orEmpty().take(5)
}

object LudoEngine {
    const val ROOM_AUTO_EXPIRE_MS = 15L * 60L * 1000L

    fun createLocalMatch(
        localUid: String,
        localName: String,
        localAvatarBase64: String = ""
    ): LudoState {
        val cleanName = localName.trim().ifBlank { "You" }.take(20)
        val seats = listOf(0, 2)
        val players = mapOf(
            0 to LudoPlayerInfo(0, localUid, cleanName, localAvatarBase64, isBot = false),
            2 to LudoPlayerInfo(2, "ai_mewchat", "MewChat AI", "", isBot = true)
        )
        return LudoState(
            activeSeats = seats,
            players = players,
            currentSeat = 0,
            diceValue = 6,
            hasRolled = false,
            statusText = "$cleanName's turn — Roll!"
        )
    }

    fun seatsForPlayerCount(count: Int): List<Int> = when (count) {
        2 -> listOf(0, 2)
        3 -> listOf(0, 1, 2)
        else -> listOf(0, 1, 2, 3)
    }

    fun legalTokenIndices(state: LudoState, seat: Int = state.currentSeat, roll: Int = state.diceValue): List<Int> {
        if (state.isGameOver() || seat != state.currentSeat) return emptyList()
        if (roll !in 1..6) return emptyList()
        val myTokens = state.tokensForSeat(seat)
        return myTokens.mapIndexedNotNull { idx, prog ->
            when {
                prog < 0 -> if (roll == 6) idx else null
                prog >= LudoBoard.HOME_PROGRESS -> null
                prog + roll <= LudoBoard.HOME_PROGRESS -> idx
                else -> null
            }
        }
    }

    fun nextActiveSeat(state: LudoState, fromSeat: Int): Int {
        val active = state.activeSeats.ifEmpty { listOf(0, 2) }
        val startIdx = active.indexOf(fromSeat).takeIf { it >= 0 } ?: 0
        for (offset in 1..active.size) {
            val candidate = active[(startIdx + offset) % active.size]
            if (!state.isFinished(candidate)) return candidate
        }
        return fromSeat
    }

    fun rollDice(state: LudoState, forcedRoll: Int? = null): LudoState {
        if (state.isGameOver() || state.hasRolled) return state
        val roll = (forcedRoll ?: Random.nextInt(1, 7)).coerceIn(1, 6)
        val seat = state.currentSeat
        val seatName = state.players[seat]?.name ?: LudoSeatColor.bySeat(seat).label
        val newSixStreak = if (roll == 6) state.consecutiveSixes + 1 else 0

        if (newSixStreak >= 3) {
            val next = nextActiveSeat(state, seat)
            val nextName = state.players[next]?.name ?: LudoSeatColor.bySeat(next).label
            return state.copy(
                diceValue = roll,
                hasRolled = false,
                consecutiveSixes = 0,
                currentSeat = next,
                statusText = "Three 6s! Turn passes to $nextName",
                lastEvent = LudoEventKind.TRIPLE_SIX_FORFEIT,
                version = state.version + 1
            )
        }

        val rolledState = state.copy(
            diceValue = roll,
            hasRolled = true,
            consecutiveSixes = newSixStreak,
            version = state.version + 1
        )
        val legal = legalTokenIndices(rolledState, seat, roll)
        if (legal.isEmpty()) {
            val next = nextActiveSeat(rolledState, seat)
            val nextName = rolledState.players[next]?.name ?: LudoSeatColor.bySeat(next).label
            return rolledState.copy(
                hasRolled = false,
                consecutiveSixes = 0,
                currentSeat = next,
                statusText = "No move for $seatName ($roll) — $nextName's turn",
                lastEvent = LudoEventKind.NO_MOVES
            )
        }

        return rolledState.copy(
            statusText = if (roll == 6) "$seatName rolled 6! Move & roll again!" else "$seatName rolled $roll — Tap a token",
            lastEvent = if (roll == 6) LudoEventKind.ROLLED_SIX else LudoEventKind.ROLLED
        )
    }

    fun applyMove(state: LudoState, tokenIndex: Int): LudoMoveResult? {
        if (state.isGameOver() || !state.hasRolled) return null
        val seat = state.currentSeat
        val legal = legalTokenIndices(state, seat, state.diceValue)
        if (tokenIndex !in legal) return null

        val fromProg = state.tokensForSeat(seat)[tokenIndex]
        val toProg = if (fromProg < 0) 0 else fromProg + state.diceValue
        val mutableTokens = state.tokens.map { it.toMutableList() }.toMutableList()
        while (mutableTokens.size < 4) mutableTokens.add(MutableList(4) { -1 })
        mutableTokens[seat][tokenIndex] = toProg

        var capturedSeat: Int? = null
        var capturedTokenIndex: Int? = null
        var capturedTrackIndex: Int? = null

        val landingTrack = LudoBoard.trackIndexFor(seat, toProg)
        if (landingTrack != null && !LudoBoard.isSafeSquare(landingTrack)) {
            for (otherSeat in state.activeSeats) {
                if (otherSeat == seat) continue
                for (otherIdx in 0..3) {
                    val otherProg = mutableTokens[otherSeat][otherIdx]
                    val otherTrack = LudoBoard.trackIndexFor(otherSeat, otherProg)
                    if (otherTrack == landingTrack) {
                        mutableTokens[otherSeat][otherIdx] = -1
                        capturedSeat = otherSeat
                        capturedTokenIndex = otherIdx
                        capturedTrackIndex = landingTrack
                    }
                }
            }
        }

        val reachedHome = toProg == LudoBoard.HOME_PROGRESS
        val seatNowFinished = mutableTokens[seat].count { it >= LudoBoard.HOME_PROGRESS } >= 4
        val updatedRankings = if (seatNowFinished && seat !in state.rankings) {
            state.rankings + seat
        } else {
            state.rankings
        }

        val unfinished = state.activeSeats.filter { s ->
            mutableTokens[s].count { it >= LudoBoard.HOME_PROGRESS } < 4
        }
        val matchWonSeat = if (seatNowFinished && state.winnerSeat == null) {
            seat
        } else if (unfinished.size <= 1 && state.winnerSeat == null) {
            updatedRankings.firstOrNull() ?: unfinished.firstOrNull() ?: seat
        } else {
            state.winnerSeat
        }

        val seatName = state.players[seat]?.name ?: LudoSeatColor.bySeat(seat).label
        val bonusTurn = matchWonSeat == null &&
            !seatNowFinished &&
            (state.diceValue == 6 || capturedSeat != null || reachedHome)

        val nextSeat = when {
            matchWonSeat != null -> seat
            bonusTurn -> seat
            else -> {
                val tmp = state.copy(tokens = mutableTokens.map { it.toList() })
                nextActiveSeat(tmp, seat)
            }
        }
        val nextName = state.players[nextSeat]?.name ?: LudoSeatColor.bySeat(nextSeat).label

        val eventKind = when {
            matchWonSeat != null -> LudoEventKind.WON
            capturedSeat != null -> LudoEventKind.CAPTURED
            reachedHome -> LudoEventKind.REACHED_HOME
            bonusTurn -> LudoEventKind.ROLLED_SIX
            else -> LudoEventKind.MOVED
        }

        val status = when {
            matchWonSeat != null -> "${state.players[matchWonSeat]?.name ?: "Player"} wins!"
            capturedSeat != null -> "$seatName captured a pawn! Bonus roll!"
            reachedHome -> "$seatName reached Home! Bonus roll!"
            bonusTurn -> "$seatName gets a bonus roll!"
            else -> "$nextName's turn — Roll!"
        }

        val nextState = state.copy(
            tokens = mutableTokens.map { it.toList() },
            currentSeat = nextSeat,
            hasRolled = false,
            consecutiveSixes = if (bonusTurn && state.diceValue == 6) state.consecutiveSixes else 0,
            rankings = updatedRankings,
            winnerSeat = matchWonSeat,
            statusText = status,
            lastEvent = eventKind,
            version = state.version + 1
        )

        return LudoMoveResult(
            state = nextState,
            movedSeat = seat,
            movedTokenIndex = tokenIndex,
            fromProgress = fromProg,
            toProgress = toProg,
            capturedSeat = capturedSeat,
            capturedTokenIndex = capturedTokenIndex,
            capturedTrackIndex = capturedTrackIndex,
            reachedHome = reachedHome,
            wonSeat = matchWonSeat,
            bonusTurn = bonusTurn,
            eventKind = eventKind
        )
    }

    /**
     * Strategic AI move picker for MewChat AI and bots.
     * Prioritizes: Winning/Home > Capturing > Escaping Danger > Opening Yard on 6 > Safe Star > Advance Lead.
     */
    fun chooseSmartAiMove(state: LudoState): Int? {
        val seat = state.currentSeat
        val legal = legalTokenIndices(state, seat, state.diceValue)
        if (legal.isEmpty()) return null
        if (legal.size == 1) return legal.first()

        val myTokens = state.tokensForSeat(seat)
        return legal.maxByOrNull { idx ->
            val from = myTokens[idx]
            val to = if (from < 0) 0 else from + state.diceValue
            var score = to * 2.0

            if (to == LudoBoard.HOME_PROGRESS) score += 260.0
            if (to >= LudoBoard.HOME_LANE_START && from < LudoBoard.HOME_LANE_START) score += 95.0
            if (from < 0 && state.diceValue == 6) score += 110.0

            val toTrack = LudoBoard.trackIndexFor(seat, to)
            val fromTrack = LudoBoard.trackIndexFor(seat, from)

            if (toTrack != null && !LudoBoard.isSafeSquare(toTrack)) {
                val capturesOpponent = state.activeSeats.any { other ->
                    other != seat && state.tokensForSeat(other).any { op ->
                        LudoBoard.trackIndexFor(other, op) == toTrack
                    }
                }
                if (capturesOpponent) score += 220.0
            }

            if (toTrack != null && LudoBoard.isSafeSquare(toTrack)) {
                score += 65.0
            }

            // Reward moving out of immediate danger behind us (within 1..6 tiles)
            if (fromTrack != null && !LudoBoard.isSafeSquare(fromTrack)) {
                val threatened = state.activeSeats.any { other ->
                    other != seat && state.tokensForSeat(other).any { op ->
                        val ot = LudoBoard.trackIndexFor(other, op) ?: return@any false
                        val dist = (fromTrack - ot + LudoBoard.TRACK_LEN) % LudoBoard.TRACK_LEN
                        dist in 1..6
                    }
                }
                if (threatened) score += 55.0
            }

            // Avoid stepping right into an opponent's 1..6 range on a non-safe tile
            if (toTrack != null && !LudoBoard.isSafeSquare(toTrack)) {
                val risky = state.activeSeats.any { other ->
                    other != seat && state.tokensForSeat(other).any { op ->
                        val ot = LudoBoard.trackIndexFor(other, op) ?: return@any false
                        val dist = (toTrack - ot + LudoBoard.TRACK_LEN) % LudoBoard.TRACK_LEN
                        dist in 1..6
                    }
                }
                if (risky) score -= 28.0
            }

            score
        } ?: legal.first()
    }
}

object LudoQuickChat {
    data class QuickPhrase(val badgeKey: String, val label: String)

    val reactions: List<QuickPhrase> = listOf(
        QuickPhrase("clap", "Nice!"),
        QuickPhrase("laugh", "Haha!"),
        QuickPhrase("fire", "On fire!"),
        QuickPhrase("wow", "Whoa!"),
        QuickPhrase("luck", "Good luck!"),
        QuickPhrase("gg", "GG!")
    )
}

data class LudoInvitePayload(
    val gameId: String,
    val hostName: String,
    val playerCount: Int
)

object LudoInviteCodec {
    private const val PREFIX = "[MEW_LUDO_INVITE|"

    fun encode(gameId: String, hostName: String, playerCount: Int): String {
        val cleanId = gameId.replace("|", "").replace("]", "").trim().take(24)
        val cleanHost = hostName.replace("|", " ").replace("]", " ").trim().ifBlank { "Friend" }.take(24)
        val count = playerCount.coerceIn(2, 4)
        return "$PREFIX$cleanId|$cleanHost|$count]\nJoin my Ludo King match ($count Players) in Mew Chat Game Zone!"
    }

    fun parse(rawText: String?): LudoInvitePayload? {
        if (rawText.isNullOrBlank()) return null
        val trimmed = rawText.trim()
        if (!trimmed.startsWith(PREFIX)) return null
        val closeIdx = trimmed.indexOf(']')
        if (closeIdx <= PREFIX.length) return null
        val parts = trimmed.substring(PREFIX.length, closeIdx).split('|')
        val gameId = parts.getOrNull(0)?.trim().orEmpty()
        if (gameId.isBlank()) return null
        val host = parts.getOrNull(1)?.trim().orEmpty().ifBlank { "Friend" }
        val count = parts.getOrNull(2)?.trim()?.toIntOrNull()?.coerceIn(2, 4) ?: 2
        return LudoInvitePayload(gameId = gameId, hostName = host, playerCount = count)
    }
}

@Keep
@IgnoreExtraProperties
data class LudoRoomDoc(
    @DocumentId val id: String = "",
    val gameId: String = "",
    val hostUid: String = "",
    val playerCount: Int = 2,
    val activeSeats: List<Long> = listOf(0L, 2L),
    val memberUids: List<String> = emptyList(),
    val seatUids: Map<String, String> = emptyMap(),
    val seatNames: Map<String, String> = emptyMap(),
    val seatAvatars: Map<String, String> = emptyMap(),
    val seatBots: Map<String, Boolean> = emptyMap(),
    val status: String = "WAITING", // WAITING, PLAYING, FINISHED
    val tokensCsv: String = "-1,-1,-1,-1|-1,-1,-1,-1|-1,-1,-1,-1|-1,-1,-1,-1",
    val currentSeat: Long = 0L,
    val diceValue: Long = 6L,
    val hasRolled: Boolean = false,
    val consecutiveSixes: Long = 0L,
    val rankings: List<Long> = emptyList(),
    val winnerSeat: Long = -1L,
    val statusText: String = "Waiting for friends…",
    val lastEvent: String = "NONE",
    val reactionSeq: Long = 0L,
    val reactionSeat: Long = 0L,
    val reactionBadge: String = "",
    val reactionText: String = "",
    val version: Long = 1L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun decodeTokens(): List<List<Int>> {
        val groups = tokensCsv.split("|")
        return List(4) { seatIdx ->
            val raw = groups.getOrNull(seatIdx).orEmpty().split(",")
            List(4) { tokIdx -> raw.getOrNull(tokIdx)?.trim()?.toIntOrNull() ?: -1 }
        }
    }

    fun toLudoState(): LudoState {
        val active = activeSeats.map { it.toInt() }.ifEmpty { LudoEngine.seatsForPlayerCount(playerCount) }
        val playerMap = mutableMapOf<Int, LudoPlayerInfo>()
        for (seat in active) {
            val key = seat.toString()
            val uid = seatUids[key].orEmpty()
            val name = seatNames[key].orEmpty().ifBlank { LudoSeatColor.bySeat(seat).label }
            val avatar = seatAvatars[key].orEmpty()
            val isBot = seatBots[key] == true
            if (uid.isNotBlank() || isBot) {
                playerMap[seat] = LudoPlayerInfo(
                    seat = seat,
                    uid = uid.ifBlank { "bot_$seat" },
                    name = name,
                    avatarBase64 = avatar,
                    isBot = isBot
                )
            }
        }
        return LudoState(
            activeSeats = active,
            players = playerMap,
            tokens = decodeTokens(),
            currentSeat = currentSeat.toInt(),
            diceValue = diceValue.toInt().coerceIn(1, 6),
            hasRolled = hasRolled,
            consecutiveSixes = consecutiveSixes.toInt().coerceIn(0, 3),
            rankings = rankings.map { it.toInt() },
            winnerSeat = winnerSeat.takeIf { it >= 0L }?.toInt(),
            statusText = statusText,
            lastEvent = runCatching { LudoEventKind.valueOf(lastEvent) }.getOrDefault(LudoEventKind.NONE),
            version = version
        )
    }

    companion object {
        fun encodeTokens(tokens: List<List<Int>>): String =
            (0..3).joinToString("|") { s ->
                val row = tokens.getOrNull(s) ?: List(4) { -1 }
                (0..3).joinToString(",") { t -> (row.getOrNull(t) ?: -1).toString() }
            }
    }
}
