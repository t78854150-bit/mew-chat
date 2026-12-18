package com.example.world

import com.example.data.WorldInviteCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldGamesLogicTest {

    @Test
    fun avatarConfig_defaultForUid_isDeterministicAndValid() {
        val a1 = WorldAvatarConfig.defaultForUid("user_alpha_42")
        val a2 = WorldAvatarConfig.defaultForUid("user_alpha_42")
        assertEquals(a1, a2)
        assertTrue(a1.skinToneIndex in WorldAvatarPalette.skinTones.indices)
        assertTrue(a1.bodyScale in 0.86f..1.16f)
    }

    @Test
    fun worldTimeMode_cyclesBetweenDaySunsetAndNight() {
        assertEquals(WorldTimeMode.DAY, WorldTimeMode.NIGHT.next())
        assertEquals(WorldTimeMode.SUNSET, WorldTimeMode.DAY.next())
        assertEquals(WorldTimeMode.NIGHT, WorldTimeMode.SUNSET.next())
    }

    @Test
    fun worldInviteCodec_encodesAndParsesCleanly_andRejectsNonInvites() {
        val encoded = WorldInviteCodec.encode(
            worldId = "mw_room123",
            inviterName = "Rafi",
            worldTitle = "Night Plaza"
        )
        val parsed = WorldInviteCodec.parse(encoded)
        assertNotNull(parsed)
        assertEquals("mw_room123", parsed!!.worldId)
        assertEquals("Rafi", parsed.inviterName)
        assertEquals("Night Plaza", parsed.worldTitle)

        assertNull(WorldInviteCodec.parse("Hello normal chat message"))
        assertNull(WorldInviteCodec.parse("[MEW_WORLD_INVITE|]"))
    }

    @Test
    fun ludo_nonSixInYardCannotMove_andSixOpensToken() {
        val initial = LudoGameState(tableId = "ludo_1", currentTurnSeat = 0)

        val rolledFour = initial.applyRoll(4)
        assertTrue(rolledFour.pendingNoMovePass)
        assertTrue(rolledFour.legalTokenIndices().isEmpty())

        val passed = rolledFour.passTurnAfterNoMove()
        assertEquals(1, passed.currentTurnSeat)
        assertNull(passed.lastDice)

        val rolledSix = passed.applyRoll(6)
        assertTrue(rolledSix.awaitingMove)
        assertEquals(listOf(0, 1, 2, 3), rolledSix.legalTokenIndices())

        val movedOut = rolledSix.applyTokenMove(seat = 1, tokenIndex = 0)
        assertEquals(1, movedOut.blueTokens[0])
        assertEquals(1, movedOut.currentTurnSeat)
    }

    @Test
    fun ludo_safeStarSquareProtectsOpponent_whileNormalSquareCapturesAndGrantsBonusRoll() {
        // Red starts at track 0, Blue starts at track 26.
        // Blue progress 9 => track (26 + 9 - 1) % 52 = 34 (SAFE STAR SQUARE).
        // Red progress 35 => track (0 + 35 - 1) % 52 = 34 (SAFE STAR SQUARE).
        val safeSetup = LudoGameState(
            redTokens = listOf(30, 0, 0, 0),
            blueTokens = listOf(9, 0, 0, 0),
            currentTurnSeat = 0
        ).applyRoll(5)

        val afterSafeLanding = safeSetup.applyTokenMove(seat = 0, tokenIndex = 0)
        assertEquals(35, afterSafeLanding.redTokens[0])
        assertEquals(9, afterSafeLanding.blueTokens[0])
        assertEquals(1, afterSafeLanding.currentTurnSeat)

        // Now test unsafe square: Red at 28, rolls 4 -> progress 32 => track 31 (unsafe).
        // Blue progress 6 => track (26 + 6 - 1) % 52 = 31 (unsafe).
        val captureSetup = LudoGameState(
            redTokens = listOf(28, 0, 0, 0),
            blueTokens = listOf(6, 0, 0, 0),
            currentTurnSeat = 0
        ).applyRoll(4)

        val afterCapture = captureSetup.applyTokenMove(seat = 0, tokenIndex = 0)
        assertEquals(32, afterCapture.redTokens[0])
        assertEquals(0, afterCapture.blueTokens[0])
        assertEquals(0, afterCapture.currentTurnSeat)
    }

    @Test
    fun ludo_threeConsecutiveSixesPassTurn_andExact57WinsMatch() {
        val twoSixes = LudoGameState(
            redTokens = listOf(10, 0, 0, 0),
            currentTurnSeat = 0,
            consecutiveSixes = 2
        ).applyRoll(6)
        assertTrue(twoSixes.pendingNoMovePass)
        assertEquals(0, twoSixes.consecutiveSixes)

        val almostWon = LudoGameState(
            redTokens = listOf(57, 57, 57, 54),
            blueTokens = listOf(12, 0, 0, 0),
            currentTurnSeat = 0
        )
        val rolledFive = almostWon.applyRoll(5)
        assertTrue(rolledFive.pendingNoMovePass)

        val rolledThree = almostWon.applyRoll(3)
        val wonState = rolledThree.applyTokenMove(seat = 0, tokenIndex = 3)
        assertEquals(0, wonState.winnerSeat)
        assertEquals(listOf(57, 57, 57, 57), wonState.redTokens)
    }

    @Test
    fun ticTacToe_winDetection_drawDetection_nextRound_andBotBlocking() {
        var game = TicTacToeState(tableId = "ttt_1")
        game = game.applyMove(0, 0) // X
        game = game.applyMove(1, 3) // O
        game = game.applyMove(0, 1) // X
        game = game.applyMove(1, 4) // O
        game = game.applyMove(0, 2) // X wins top row

        assertEquals(0, game.winnerSeat)
        assertEquals(listOf(0, 1, 2), game.winningLine)
        assertEquals(1, game.scoreSeat0)
        assertEquals(0, game.scoreSeat1)

        val round2 = game.nextRound()
        assertEquals(1, round2.currentTurnSeat)
        assertEquals(1, round2.scoreSeat0)
        assertNull(round2.winnerSeat)
        assertTrue(round2.cells.all { it == -1 })

        val threatBoard = TicTacToeState(
            cells = listOf(
                0, 0, -1,
                -1, 1, -1,
                -1, -1, -1
            ),
            currentTurnSeat = 1
        )
        assertEquals(2, threatBoard.pickBestBotMove(botSeat = 1))

        val preDraw = TicTacToeState(
            cells = listOf(
                0, 1, 0,
                0, 1, 1,
                1, 0, -1
            ),
            currentTurnSeat = 0
        )
        val drawn = preDraw.applyMove(0, 8)
        assertTrue(drawn.isDraw)
        assertNull(drawn.winnerSeat)
    }
}
