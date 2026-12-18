package com.example.world

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Pure, deterministic, multiplayer-syncable game logic for:
 *  1) 2-Player Ludo (opposite seats: Seat 0 = RED vs Seat 1 = BLUE)
 *  2) 2-Player Tic-Tac-Toe (Seat 0 = X vs Seat 1 = O)
 */
object WorldGamesLogic {

    // 52 outer-track coordinates (row, col) on classic 15x15 Ludo grid
    val OUTER_TRACK_COORDS: List<Pair<Int, Int>> = listOf(
        // Red start -> right along row 6 (0..4)
        6 to 1, 6 to 2, 6 to 3, 6 to 4, 6 to 5,
        // Up col 6 (5..10)
        5 to 6, 4 to 6, 3 to 6, 2 to 6, 1 to 6, 0 to 6,
        // Top middle (11)
        0 to 7,
        // Down col 8 (12..17)
        0 to 8, 1 to 8, 2 to 8, 3 to 8, 4 to 8, 5 to 8,
        // Right row 6 (18..23)
        6 to 9, 6 to 10, 6 to 11, 6 to 12, 6 to 13, 6 to 14,
        // Right middle (24)
        7 to 14,
        // Left row 8 (25..30) — Blue starts at index 26 (8,13)
        8 to 14, 8 to 13, 8 to 12, 8 to 11, 8 to 10, 8 to 9,
        // Down col 8 (31..36)
        9 to 8, 10 to 8, 11 to 8, 12 to 8, 13 to 8, 14 to 8,
        // Bottom middle (37)
        14 to 7,
        // Up col 6 (38..43)
        14 to 6, 13 to 6, 12 to 6, 11 to 6, 10 to 6, 9 to 6,
        // Left row 8 (44..49)
        8 to 5, 8 to 4, 8 to 3, 8 to 2, 8 to 1, 8 to 0,
        // Left middle & wrap corner (50..51)
        7 to 0, 6 to 0
    )

    val SAFE_TRACK_INDICES: Set<Int> = setOf(0, 8, 13, 21, 26, 34, 39, 47)
    val STAR_DECOR_INDICES: Set<Int> = setOf(8, 21, 34, 47)

    fun startTrackIndexForSeat(seat: Int): Int = if (seat == 0) 0 else 26

    /**
     * Converts token progress (1..51) for [seat] (0=RED, 1=BLUE) into shared outer track index (0..51),
     * or null if token is in yard (0), home stretch (52..56), or home goal (57).
     */
    fun toSharedTrackIndex(seat: Int, progress: Int): Int? {
        if (progress !in 1..51) return null
        return (startTrackIndexForSeat(seat) + progress - 1) % 52
    }

    /**
     * Returns exact (row, col) on the 15x15 Ludo grid for a token of [seat] (0=RED, 1=BLUE)
     * at [tokenIndex] (0..3) and [progress] (0..57).
     */
    fun tokenGridCoord(seat: Int, tokenIndex: Int, progress: Int): Pair<Float, Float> {
        if (progress <= 0) {
            // Home yard slots (top-left for RED, bottom-right for BLUE)
            val baseRow = if (seat == 0) 1.5f else 10.5f
            val baseCol = if (seat == 0) 1.5f else 10.5f
            val dr = if (tokenIndex < 2) 0f else 2f
            val dc = if (tokenIndex % 2 == 0) 0f else 2f
            return (baseRow + dr) to (baseCol + dc)
        }
        if (progress in 1..51) {
            val idx = toSharedTrackIndex(seat, progress) ?: 0
            val (r, c) = OUTER_TRACK_COORDS[idx]
            return r.toFloat() to c.toFloat()
        }
        if (progress in 52..56) {
            val step = progress - 52 // 0..4
            return if (seat == 0) {
                7f to (1f + step)
            } else {
                7f to (13f - step)
            }
        }
        // Finished inside center triangle (progress == 57)
        val jitter = (tokenIndex - 1.5f) * 0.28f
        return if (seat == 0) {
            (7f + jitter) to 6.35f
        } else {
            (7f + jitter) to 7.65f
        }
    }
}

data class LudoGameState(
    val tableId: String = "ludo_1",
    val redTokens: List<Int> = listOf(0, 0, 0, 0),   // Seat 0, progress 0..57
    val blueTokens: List<Int> = listOf(0, 0, 0, 0),  // Seat 1, progress 0..57
    val currentTurnSeat: Int = 0,
    val lastDice: Int? = null,
    val awaitingMove: Boolean = false,
    val pendingNoMovePass: Boolean = false,
    val consecutiveSixes: Int = 0,
    val winnerSeat: Int? = null,
    val statusNote: String = "Roll dice to start!",
    val moveVersion: Int = 0
) {
    fun tokensFor(seat: Int): List<Int> = if (seat == 0) redTokens else blueTokens

    fun legalTokenIndices(seat: Int = currentTurnSeat, dice: Int? = lastDice): List<Int> {
        if (winnerSeat != null || dice == null) return emptyList()
        val list = tokensFor(seat)
        return list.indices.filter { idx ->
            val p = list[idx]
            when {
                p == 0 -> dice == 6
                p in 1..56 -> p + dice <= 57
                else -> false
            }
        }
    }

    fun applyRoll(roll: Int): LudoGameState {
        if (winnerSeat != null || awaitingMove || pendingNoMovePass) return this
        val cleanRoll = roll.coerceIn(1, 6)
        val nextSixes = if (cleanRoll == 6) consecutiveSixes + 1 else 0
        if (nextSixes >= 3) {
            // Classic rule: three consecutive 6s forfeits turn cleanly
            return copy(
                lastDice = cleanRoll,
                awaitingMove = false,
                pendingNoMovePass = true,
                consecutiveSixes = 0,
                statusNote = "Three 6s in a row — turn passes!",
                moveVersion = moveVersion + 1
            )
        }
        val legal = legalTokenIndices(currentTurnSeat, cleanRoll)
        return if (legal.isEmpty()) {
            copy(
                lastDice = cleanRoll,
                awaitingMove = false,
                pendingNoMovePass = true,
                consecutiveSixes = nextSixes,
                statusNote = "Rolled $cleanRoll — no valid moves",
                moveVersion = moveVersion + 1
            )
        } else {
            copy(
                lastDice = cleanRoll,
                awaitingMove = true,
                pendingNoMovePass = false,
                consecutiveSixes = nextSixes,
                statusNote = if (cleanRoll == 6) "Rolled 6! Tap a glowing token" else "Rolled $cleanRoll — choose a token",
                moveVersion = moveVersion + 1
            )
        }
    }

    fun passTurnAfterNoMove(): LudoGameState {
        if (!pendingNoMovePass || winnerSeat != null) return this
        val nextSeat = 1 - currentTurnSeat
        return copy(
            currentTurnSeat = nextSeat,
            lastDice = null,
            awaitingMove = false,
            pendingNoMovePass = false,
            consecutiveSixes = 0,
            statusNote = if (nextSeat == 0) "Red's turn — roll dice" else "Blue's turn — roll dice",
            moveVersion = moveVersion + 1
        )
    }

    fun applyTokenMove(seat: Int, tokenIndex: Int): LudoGameState {
        if (winnerSeat != null || !awaitingMove || seat != currentTurnSeat) return this
        val dice = lastDice ?: return this
        if (tokenIndex !in legalTokenIndices(seat, dice)) return this

        val myList = tokensFor(seat).toMutableList()
        val oppSeat = 1 - seat
        val oppList = tokensFor(oppSeat).toMutableList()

        val oldP = myList[tokenIndex]
        val newP = if (oldP == 0) 1 else oldP + dice
        myList[tokenIndex] = newP

        var capturedCount = 0
        if (newP in 1..51) {
            val landedTrack = WorldGamesLogic.toSharedTrackIndex(seat, newP)
            if (landedTrack != null && landedTrack !in WorldGamesLogic.SAFE_TRACK_INDICES) {
                for (i in oppList.indices) {
                    val oppTrack = WorldGamesLogic.toSharedTrackIndex(oppSeat, oppList[i])
                    if (oppTrack == landedTrack) {
                        oppList[i] = 0
                        capturedCount++
                    }
                }
            }
        }

        val reachedHome = newP == 57
        val didWin = myList.all { it == 57 }

        val updatedRed = if (seat == 0) myList else oppList
        val updatedBlue = if (seat == 1) myList else oppList

        if (didWin) {
            return copy(
                redTokens = updatedRed,
                blueTokens = updatedBlue,
                awaitingMove = false,
                pendingNoMovePass = false,
                winnerSeat = seat,
                statusNote = if (seat == 0) "Red wins the Ludo match!" else "Blue wins the Ludo match!",
                moveVersion = moveVersion + 1
            )
        }

        val bonusRoll = (dice == 6) || (capturedCount > 0) || reachedHome
        val nextSeat = if (bonusRoll) seat else oppSeat
        val note = when {
            capturedCount > 0 -> "Captured opponent! Bonus roll!"
            reachedHome -> "Token reached Home! Bonus roll!"
            dice == 6 -> "Bonus roll for rolling 6!"
            nextSeat == 0 -> "Red's turn — roll dice"
            else -> "Blue's turn — roll dice"
        }

        return copy(
            redTokens = updatedRed,
            blueTokens = updatedBlue,
            currentTurnSeat = nextSeat,
            lastDice = null,
            awaitingMove = false,
            pendingNoMovePass = false,
            consecutiveSixes = if (bonusRoll) consecutiveSixes else 0,
            statusNote = note,
            moveVersion = moveVersion + 1
        )
    }

    fun pickBestBotMove(): Int? {
        val dice = lastDice ?: return null
        val legal = legalTokenIndices(currentTurnSeat, dice)
        if (legal.isEmpty()) return null
        val myTokens = tokensFor(currentTurnSeat)
        val oppSeat = 1 - currentTurnSeat
        val oppTokens = tokensFor(oppSeat)
        return legal.maxByOrNull { idx ->
            val oldP = myTokens[idx]
            val newP = if (oldP == 0) 1 else oldP + dice
            var score = newP
            if (newP == 57) score += 200
            if (oldP == 0) score += 90
            if (newP in 1..51) {
                val track = WorldGamesLogic.toSharedTrackIndex(currentTurnSeat, newP)
                if (track != null) {
                    if (track !in WorldGamesLogic.SAFE_TRACK_INDICES &&
                        oppTokens.any { WorldGamesLogic.toSharedTrackIndex(oppSeat, it) == track }
                    ) {
                        score += 180
                    }
                    if (track in WorldGamesLogic.SAFE_TRACK_INDICES) score += 35
                }
            }
            if (newP >= 52) score += 60
            score
        }
    }

    fun reset(startingSeat: Int = 0): LudoGameState = LudoGameState(
        tableId = tableId,
        currentTurnSeat = startingSeat,
        statusNote = if (startingSeat == 0) "New match! Red rolls first" else "New match! Blue rolls first",
        moveVersion = moveVersion + 1
    )

    fun toJson(): String = JSONObject().apply {
        put("tid", tableId)
        put("r", JSONArray(redTokens))
        put("b", JSONArray(blueTokens))
        put("t", currentTurnSeat)
        put("d", lastDice ?: -1)
        put("aw", awaitingMove)
        put("pn", pendingNoMovePass)
        put("s6", consecutiveSixes)
        put("w", winnerSeat ?: -1)
        put("sn", statusNote)
        put("mv", moveVersion)
    }.toString()

    companion object {
        fun fromJson(raw: String): LudoGameState? = runCatching {
            val obj = JSONObject(raw)
            val rArr = obj.getJSONArray("r")
            val bArr = obj.getJSONArray("b")
            val reds = List(4) { i -> rArr.optInt(i, 0).coerceIn(0, 57) }
            val blues = List(4) { i -> bArr.optInt(i, 0).coerceIn(0, 57) }
            val dRaw = obj.optInt("d", -1)
            val wRaw = obj.optInt("w", -1)
            LudoGameState(
                tableId = obj.optString("tid", "ludo_1"),
                redTokens = reds,
                blueTokens = blues,
                currentTurnSeat = obj.optInt("t", 0).coerceIn(0, 1),
                lastDice = if (dRaw in 1..6) dRaw else null,
                awaitingMove = obj.optBoolean("aw", false),
                pendingNoMovePass = obj.optBoolean("pn", false),
                consecutiveSixes = obj.optInt("s6", 0),
                winnerSeat = if (wRaw in 0..1) wRaw else null,
                statusNote = obj.optString("sn", ""),
                moveVersion = obj.optInt("mv", 0)
            )
        }.getOrNull()
    }
}

data class TicTacToeState(
    val tableId: String = "ttt_1",
    val cells: List<Int> = List(9) { -1 }, // -1 empty, 0 = X (Seat 0), 1 = O (Seat 1)
    val currentTurnSeat: Int = 0,
    val winnerSeat: Int? = null,
    val winningLine: List<Int> = emptyList(),
    val isDraw: Boolean = false,
    val scoreSeat0: Int = 0,
    val scoreSeat1: Int = 0,
    val startingSeat: Int = 0,
    val moveVersion: Int = 0
) {
    fun applyMove(seat: Int, cellIndex: Int): TicTacToeState {
        if (winnerSeat != null || isDraw || seat != currentTurnSeat) return this
        if (cellIndex !in 0..8 || cells[cellIndex] != -1) return this
        val nextCells = cells.toMutableList()
        nextCells[cellIndex] = seat

        val winLine = WIN_LINES.firstOrNull { (a, b, c) ->
            nextCells[a] == seat && nextCells[b] == seat && nextCells[c] == seat
        }
        if (winLine != null) {
            return copy(
                cells = nextCells,
                winnerSeat = seat,
                winningLine = winLine,
                scoreSeat0 = if (seat == 0) scoreSeat0 + 1 else scoreSeat0,
                scoreSeat1 = if (seat == 1) scoreSeat1 + 1 else scoreSeat1,
                moveVersion = moveVersion + 1
            )
        }
        val draw = nextCells.none { it == -1 }
        return copy(
            cells = nextCells,
            currentTurnSeat = if (draw) currentTurnSeat else 1 - seat,
            isDraw = draw,
            moveVersion = moveVersion + 1
        )
    }

    fun pickBestBotMove(botSeat: Int = 1): Int? {
        if (winnerSeat != null || isDraw) return null
        val humanSeat = 1 - botSeat
        val empty = cells.indices.filter { cells[it] == -1 }
        if (empty.isEmpty()) return null
        // 1. Win immediately if possible
        for (idx in empty) {
            val test = cells.toMutableList().apply { this[idx] = botSeat }
            if (WIN_LINES.any { (a, b, c) -> test[a] == botSeat && test[b] == botSeat && test[c] == botSeat }) {
                return idx
            }
        }
        // 2. Block human winning move
        for (idx in empty) {
            val test = cells.toMutableList().apply { this[idx] = humanSeat }
            if (WIN_LINES.any { (a, b, c) -> test[a] == humanSeat && test[b] == humanSeat && test[c] == humanSeat }) {
                return idx
            }
        }
        // 3. Center, then corners, then edges
        if (4 in empty) return 4
        listOf(0, 2, 6, 8).firstOrNull { it in empty }?.let { return it }
        return empty.firstOrNull()
    }

    fun nextRound(): TicTacToeState {
        val nextStart = 1 - startingSeat
        return copy(
            cells = List(9) { -1 },
            currentTurnSeat = nextStart,
            startingSeat = nextStart,
            winnerSeat = null,
            winningLine = emptyList(),
            isDraw = false,
            moveVersion = moveVersion + 1
        )
    }

    fun toJson(): String = JSONObject().apply {
        put("tid", tableId)
        put("c", JSONArray(cells))
        put("t", currentTurnSeat)
        put("w", winnerSeat ?: -1)
        put("wl", JSONArray(winningLine))
        put("dr", isDraw)
        put("s0", scoreSeat0)
        put("s1", scoreSeat1)
        put("st", startingSeat)
        put("mv", moveVersion)
    }.toString()

    companion object {
        val WIN_LINES = listOf(
            listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
            listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
            listOf(0, 4, 8), listOf(2, 4, 6)
        )

        fun fromJson(raw: String): TicTacToeState? = runCatching {
            val obj = JSONObject(raw)
            val cArr = obj.getJSONArray("c")
            val cells = List(9) { i -> cArr.optInt(i, -1) }
            val wlArr = obj.optJSONArray("wl")
            val winLine = if (wlArr != null) {
                List(wlArr.length()) { i -> wlArr.optInt(i, -1) }.filter { it in 0..8 }
            } else emptyList()
            val wRaw = obj.optInt("w", -1)
            TicTacToeState(
                tableId = obj.optString("tid", "ttt_1"),
                cells = cells,
                currentTurnSeat = obj.optInt("t", 0).coerceIn(0, 1),
                winnerSeat = if (wRaw in 0..1) wRaw else null,
                winningLine = winLine,
                isDraw = obj.optBoolean("dr", false),
                scoreSeat0 = obj.optInt("s0", 0),
                scoreSeat1 = obj.optInt("s1", 0),
                startingSeat = obj.optInt("st", 0).coerceIn(0, 1),
                moveVersion = obj.optInt("mv", 0)
            )
        }.getOrNull()
    }
}
