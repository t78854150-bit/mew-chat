package com.example.gamezone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LudoEngineTest {

    @Test
    fun mainTrack_has52UniqueSquares_andSafeStarsAreValid() {
        assertEquals(52, LudoBoard.MAIN_TRACK.size)
        assertEquals(52, LudoBoard.MAIN_TRACK.distinct().size)
        assertTrue(LudoBoard.SAFE_TRACK_INDICES.all { it in 0 until 52 })
    }

    @Test
    fun nonSixCannotLeaveYard_andSixOpensTokenWithBonusTurn() {
        assertEquals(15L * 60L * 1000L, LudoEngine.ROOM_AUTO_EXPIRE_MS)
        val initial = LudoEngine.createLocalMatch("u1", "You")
        val rolled3 = LudoEngine.rollDice(initial, forcedRoll = 3)
        // With no moves, turn automatically passes to AI (seat 2)
        assertEquals(2, rolled3.currentSeat)
        assertEquals(LudoEventKind.NO_MOVES, rolled3.lastEvent)

        val rolled6 = LudoEngine.rollDice(initial, forcedRoll = 6)
        assertEquals(0, rolled6.currentSeat)
        assertEquals(listOf(0, 1, 2, 3), LudoEngine.legalTokenIndices(rolled6))

        val moved = LudoEngine.applyMove(rolled6, 0)!!
        assertEquals(0, moved.toProgress)
        assertTrue(moved.bonusTurn)
        assertEquals(0, moved.state.currentSeat)
    }

    @Test
    fun safeStarProtectsOpponent_whileNormalSquareCaptures() {
        // Red (seat 0) progress 7 -> track 7. Roll 1 -> track 8 (SAFE star).
        // Yellow (seat 2) start 26 -> track 8 means progress = (8 - 26 + 52) % 52 = 34.
        val safeState = LudoState(
            activeSeats = listOf(0, 2),
            tokens = listOf(
                listOf(7, -1, -1, -1),
                listOf(-1, -1, -1, -1),
                listOf(34, -1, -1, -1),
                listOf(-1, -1, -1, -1)
            ),
            currentSeat = 0,
            diceValue = 1,
            hasRolled = true
        )
        val safeMove = LudoEngine.applyMove(safeState, 0)!!
        assertNull(safeMove.capturedSeat)
        assertEquals(34, safeMove.state.tokensForSeat(2)[0])

        // Non-safe capture: Red progress 8 -> track 9. Yellow progress 35 -> track 9.
        val capState = safeState.copy(
            tokens = listOf(
                listOf(8, -1, -1, -1),
                listOf(-1, -1, -1, -1),
                listOf(35, -1, -1, -1),
                listOf(-1, -1, -1, -1)
            ),
            diceValue = 1
        )
        val capMove = LudoEngine.applyMove(capState, 0)!!
        assertEquals(2, capMove.capturedSeat)
        assertEquals(-1, capMove.state.tokensForSeat(2)[0])
        assertTrue(capMove.bonusTurn)
    }

    @Test
    fun threeConsecutiveSixes_forfeitTurn_andExact56Wins() {
        val twoSixes = LudoState(
            activeSeats = listOf(0, 2),
            currentSeat = 0,
            consecutiveSixes = 2,
            hasRolled = false
        )
        val thirdSix = LudoEngine.rollDice(twoSixes, forcedRoll = 6)
        assertEquals(2, thirdSix.currentSeat)
        assertEquals(0, thirdSix.consecutiveSixes)
        assertEquals(LudoEventKind.TRIPLE_SIX_FORFEIT, thirdSix.lastEvent)

        val almostWin = LudoState(
            activeSeats = listOf(0, 2),
            tokens = listOf(
                listOf(56, 56, 56, 54),
                listOf(-1, -1, -1, -1),
                listOf(10, -1, -1, -1),
                listOf(-1, -1, -1, -1)
            ),
            currentSeat = 0,
            diceValue = 2,
            hasRolled = true
        )
        val winMove = LudoEngine.applyMove(almostWin, 3)!!
        assertEquals(0, winMove.wonSeat)
        assertEquals(0, winMove.state.winnerSeat)
        assertEquals(LudoEventKind.WON, winMove.eventKind)
    }

    @Test
    fun smartAi_prefersWinningOrCapture() {
        val state = LudoState(
            activeSeats = listOf(0, 2),
            tokens = listOf(
                listOf(56, 56, 56, 53),
                listOf(-1, -1, -1, -1),
                listOf(1, 5, -1, -1),
                listOf(-1, -1, -1, -1)
            ),
            currentSeat = 0,
            diceValue = 3,
            hasRolled = true
        )
        assertEquals(3, LudoEngine.chooseSmartAiMove(state))
    }

    @Test
    fun ludoInviteCodec_roundTripsCorrectly() {
        val encoded = LudoInviteCodec.encode("AB12CD", "Tanjim", 4)
        val parsed = LudoInviteCodec.parse(encoded)
        assertNotNull(parsed)
        assertEquals("AB12CD", parsed!!.gameId)
        assertEquals("Tanjim", parsed.hostName)
        assertEquals(4, parsed.playerCount)
        assertNull(LudoInviteCodec.parse("Normal hello message"))
    }
}
