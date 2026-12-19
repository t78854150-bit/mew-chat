package com.example.gamezone

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LocalPreferencesRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

class LudoViewModel(
    appContext: Context,
    private val prefsRepo: LocalPreferencesRepository,
    val mode: LudoMode,
    val onlineGameId: String,
    val localUid: String,
    val localName: String,
    val localAvatarBase64: String,
    initialPlayerCount: Int = 2
) : ViewModel() {

    private val appCtx = appContext.applicationContext
    private val repo = LudoRepository(appCtx)
    val soundEngine = LudoSoundEngine()

    private val _gameState = MutableStateFlow(
        if (mode == LudoMode.ONLINE_FRIENDS) {
            LudoState(
                activeSeats = LudoEngine.seatsForPlayerCount(initialPlayerCount),
                statusText = "Connecting to Ludo room…"
            )
        } else {
            LudoEngine.createLocalMatch(localUid, localName, localAvatarBase64)
        }
    )
    val gameState: StateFlow<LudoState> = _gameState.asStateFlow()

    private val _roomStatus = MutableStateFlow(if (mode == LudoMode.ONLINE_FRIENDS) "WAITING" else "PLAYING")
    val roomStatus: StateFlow<String> = _roomStatus.asStateFlow()

    private val _hostUid = MutableStateFlow(localUid)
    val hostUid: StateFlow<String> = _hostUid.asStateFlow()

    private val _localSeat = MutableStateFlow(0)
    val localSeat: StateFlow<Int> = _localSeat.asStateFlow()

    private val _soundEnabled = MutableStateFlow(true)
    val soundEnabled: StateFlow<Boolean> = _soundEnabled.asStateFlow()

    private val _isDiceRolling = MutableStateFlow(false)
    val isDiceRolling: StateFlow<Boolean> = _isDiceRolling.asStateFlow()

    private val _displayDiceFace = MutableStateFlow(6)
    val displayDiceFace: StateFlow<Int> = _displayDiceFace.asStateFlow()

    private val _slidingAnim = MutableStateFlow<SlidingTokenAnim?>(null)
    val slidingAnim: StateFlow<SlidingTokenAnim?> = _slidingAnim.asStateFlow()

    private val _captureBurst = MutableStateFlow<CaptureBurstEffect?>(null)
    val captureBurst: StateFlow<CaptureBurstEffect?> = _captureBurst.asStateFlow()

    private val _homeBurst = MutableStateFlow<HomeBurstEffect?>(null)
    val homeBurst: StateFlow<HomeBurstEffect?> = _homeBurst.asStateFlow()

    private val _activeReaction = MutableStateFlow<LudoReactionEvent?>(null)
    val activeReaction: StateFlow<LudoReactionEvent?> = _activeReaction.asStateFlow()

    private val _errorText = MutableStateFlow<String?>(null)
    val errorText: StateFlow<String?> = _errorText.asStateFlow()

    private var isAnimatingMove = false
    private var aiJob: Job? = null
    private var reactionJob: Job? = null
    private var lastObservedReactionSeq = 0L
    private var lastObservedVersion = -1L

    init {
        soundEngine.unlock()
        viewModelScope.launch {
            prefsRepo.settingsFlow.collect { settings ->
                _soundEnabled.value = settings.gameSoundEnabled
                soundEngine.soundEnabled = settings.gameSoundEnabled
            }
        }

        if (mode == LudoMode.ONLINE_FRIENDS) {
            connectOnlineRoom()
        } else {
            soundEngine.playTurnTick()
        }
    }

    private fun connectOnlineRoom() {
        viewModelScope.launch {
            repo.joinRoom(onlineGameId, localUid, localName, localAvatarBase64)
                .onSuccess { seat ->
                    _localSeat.value = seat
                    soundEngine.playInviteBeep()
                    LudoBackgroundSession.startWatching(
                        appContext = appCtx,
                        gameId = onlineGameId,
                        playerCount = _gameState.value.activeSeats.size,
                        localUid = localUid,
                        hostUid = _hostUid.value
                    )
                }
                .onFailure { err ->
                    _errorText.value = err.localizedMessage ?: "Couldn't join room $onlineGameId"
                }

            repo.observeGame(onlineGameId).collect { doc ->
                if (doc == null) return@collect
                _roomStatus.value = doc.status
                _hostUid.value = doc.hostUid
                LudoBackgroundSession.startWatching(
                    appContext = appCtx,
                    gameId = onlineGameId,
                    playerCount = doc.playerCount,
                    localUid = localUid,
                    hostUid = doc.hostUid
                )
                val seated = doc.seatUids.entries.firstOrNull { it.value == localUid }?.key?.toIntOrNull()
                if (seated != null) {
                    _localSeat.value = seated
                }

                if (doc.reactionSeq > lastObservedReactionSeq && doc.reactionBadge.isNotBlank()) {
                    lastObservedReactionSeq = doc.reactionSeq
                    showReactionBubble(doc.reactionSeat.toInt(), doc.reactionBadge, doc.reactionText)
                }

                if (doc.version != lastObservedVersion && !isAnimatingMove && !_isDiceRolling.value) {
                    val prev = _gameState.value
                    val incoming = doc.toLudoState()
                    val firstLoad = lastObservedVersion < 0L
                    lastObservedVersion = doc.version
                    _gameState.value = incoming
                    _displayDiceFace.value = incoming.diceValue

                    if (!firstLoad && doc.status == "PLAYING") {
                        when (incoming.lastEvent) {
                            LudoEventKind.WON -> soundEngine.playWinFanfare()
                            LudoEventKind.CAPTURED -> soundEngine.playCapture()
                            LudoEventKind.REACHED_HOME -> soundEngine.playHomeReached()
                            LudoEventKind.ROLLED_SIX -> soundEngine.playBonusSix()
                            LudoEventKind.MOVED -> soundEngine.playPawnMove()
                            LudoEventKind.NO_MOVES, LudoEventKind.TRIPLE_SIX_FORFEIT -> soundEngine.playTurnTick()
                            else -> if (prev.currentSeat != incoming.currentSeat) soundEngine.playTurnTick()
                        }
                    }
                    maybeScheduleBotTurn()
                }
            }
        }
    }

    fun toggleSound() {
        val next = !_soundEnabled.value
        _soundEnabled.value = next
        soundEngine.soundEnabled = next
        if (next) soundEngine.unlock()
        viewModelScope.launch { prefsRepo.setGameSoundEnabled(next) }
    }

    fun clearError() {
        _errorText.value = null
    }

    fun isLocalPlayersTurn(): Boolean {
        val st = _gameState.value
        if (st.isGameOver() || _roomStatus.value != "PLAYING") return false
        return if (mode == LudoMode.ONLINE_FRIENDS) {
            st.currentSeat == _localSeat.value
        } else {
            val player = st.players[st.currentSeat]
            player != null && !player.isBot
        }
    }

    fun currentLegalTokens(): List<Int> {
        val st = _gameState.value
        if (!isLocalPlayersTurn() || !st.hasRolled || _isDiceRolling.value || isAnimatingMove) return emptyList()
        return LudoEngine.legalTokenIndices(st, st.currentSeat, st.diceValue)
    }

    fun startOnlineGameWithBots() {
        if (mode != LudoMode.ONLINE_FRIENDS) return
        soundEngine.unlock()
        soundEngine.playBonusSix()
        viewModelScope.launch {
            repo.startWithBotsForEmptySeats(onlineGameId)
                .onFailure { _errorText.value = it.localizedMessage ?: "Couldn't start game" }
        }
    }

    fun onUserTapDice() {
        soundEngine.unlock()
        if (!isLocalPlayersTurn() || _gameState.value.hasRolled || _isDiceRolling.value || isAnimatingMove) return
        performDiceRoll(isBot = false)
    }

    fun onUserTapToken(tokenIndex: Int) {
        soundEngine.unlock()
        if (!isLocalPlayersTurn() || !_gameState.value.hasRolled || _isDiceRolling.value || isAnimatingMove) return
        performMove(tokenIndex, isBot = false)
    }

    fun restartLocalMatch() {
        soundEngine.unlock()
        aiJob?.cancel()
        isAnimatingMove = false
        _isDiceRolling.value = false
        _slidingAnim.value = null
        _captureBurst.value = null
        _homeBurst.value = null
        if (mode != LudoMode.ONLINE_FRIENDS) {
            val fresh = LudoEngine.createLocalMatch(localUid, localName, localAvatarBase64)
            _gameState.value = fresh
            _displayDiceFace.value = fresh.diceValue
            _roomStatus.value = "PLAYING"
            soundEngine.playTurnTick()
        }
    }

    /** Closes the room screen while keeping online rooms alive in the background (auto-expires in 15m if alone). */
    fun minimizeToBackground() {
        if (mode == LudoMode.ONLINE_FRIENDS) {
            LudoBackgroundSession.startWatching(
                appContext = appCtx,
                gameId = onlineGameId,
                playerCount = _gameState.value.activeSeats.size,
                localUid = localUid,
                hostUid = _hostUid.value
            )
        }
    }

    /** Fully terminates the online room (deletes it if host is still waiting). */
    fun closeOnlineRoomFully() {
        if (mode == LudoMode.ONLINE_FRIENDS) {
            LudoBackgroundSession.closeAndDeleteIfHost()
        }
    }

    fun sendQuickReaction(badgeKey: String, text: String) {
        soundEngine.unlock()
        val mySeat = _localSeat.value
        showReactionBubble(mySeat, badgeKey, text)
        soundEngine.playTurnTick()
        if (mode == LudoMode.ONLINE_FRIENDS) {
            viewModelScope.launch {
                repo.sendReaction(onlineGameId, mySeat, badgeKey, text)
            }
        }
    }

    private fun showReactionBubble(seat: Int, badgeKey: String, text: String) {
        reactionJob?.cancel()
        _activeReaction.value = LudoReactionEvent(System.currentTimeMillis(), seat, badgeKey, text)
        reactionJob = viewModelScope.launch {
            delay(2_600L)
            _activeReaction.value = null
        }
    }

    private fun performDiceRoll(isBot: Boolean) {
        viewModelScope.launch {
            _isDiceRolling.value = true
            soundEngine.playDiceRoll()

            // Crisp tumbling dice face cycle (~420ms)
            repeat(6) {
                _displayDiceFace.value = Random.nextInt(1, 7)
                delay(65L)
            }

            val rolled = LudoEngine.rollDice(_gameState.value)
            _displayDiceFace.value = rolled.diceValue
            _gameState.value = rolled
            _isDiceRolling.value = false

            when (rolled.lastEvent) {
                LudoEventKind.ROLLED_SIX -> soundEngine.playBonusSix()
                LudoEventKind.NO_MOVES, LudoEventKind.TRIPLE_SIX_FORFEIT -> soundEngine.playTurnTick()
                else -> Unit
            }

            if (mode == LudoMode.ONLINE_FRIENDS) {
                lastObservedVersion = rolled.version
                repo.pushState(onlineGameId, rolled)
            }

            // Friendly auto-move if player has only 1 legal move (super smooth Ludo King UX!)
            if (!isBot && rolled.hasRolled) {
                val legal = LudoEngine.legalTokenIndices(rolled, rolled.currentSeat, rolled.diceValue)
                if (legal.size == 1 && !rolled.isGameOver()) {
                    delay(260L)
                    performMove(legal.first(), isBot = false)
                    return@launch
                }
            }

            maybeScheduleBotTurn()
        }
    }

    private fun performMove(tokenIndex: Int, isBot: Boolean) {
        val current = _gameState.value
        val result = LudoEngine.applyMove(current, tokenIndex) ?: return
        isAnimatingMove = true

        viewModelScope.launch {
            // Animate smooth step-by-step slide/hop along the board!
            if (result.fromProgress < 0) {
                val from = LudoBoard.yardPadCoord(result.movedSeat, tokenIndex)
                val to = LudoBoard.cellCenterCoord(result.movedSeat, tokenIndex, 0)
                soundEngine.playPawnMove()
                animateSegment(result.movedSeat, tokenIndex, from, to, durationMs = 210L, isHop = true)
            } else {
                var p = result.fromProgress
                while (p < result.toProgress) {
                    val from = LudoBoard.cellCenterCoord(result.movedSeat, tokenIndex, p)
                    val to = LudoBoard.cellCenterCoord(result.movedSeat, tokenIndex, p + 1)
                    soundEngine.playPawnMove()
                    animateSegment(result.movedSeat, tokenIndex, from, to, durationMs = 120L, isHop = true)
                    p++
                }
            }

            _slidingAnim.value = null
            _gameState.value = result.state

            if (result.capturedTrackIndex != null && result.capturedSeat != null) {
                soundEngine.playCapture()
                _captureBurst.value = CaptureBurstEffect(
                    id = System.currentTimeMillis(),
                    trackIndex = result.capturedTrackIndex,
                    color = Color(LudoSeatColor.bySeat(result.capturedSeat).primaryHex)
                )
            } else if (result.reachedHome) {
                soundEngine.playHomeReached()
                _homeBurst.value = HomeBurstEffect(System.currentTimeMillis(), result.movedSeat)
            }

            if (result.wonSeat != null) {
                soundEngine.playWinFanfare()
            } else if (!result.bonusTurn) {
                delay(140L)
                soundEngine.playTurnTick()
            }

            if (mode == LudoMode.ONLINE_FRIENDS) {
                lastObservedVersion = result.state.version
                repo.pushState(onlineGameId, result.state)
            }

            isAnimatingMove = false
            maybeScheduleBotTurn()
        }
    }

    private suspend fun animateSegment(
        seat: Int,
        tokenIndex: Int,
        from: GridCoord,
        to: GridCoord,
        durationMs: Long,
        isHop: Boolean
    ) {
        val steps = (durationMs / 16L).coerceAtLeast(4L).toInt()
        val stepDelay = durationMs / steps
        for (i in 1..steps) {
            val frac = i.toFloat() / steps.toFloat()
            _slidingAnim.value = SlidingTokenAnim(seat, tokenIndex, from, to, frac, isHop)
            delay(stepDelay)
        }
    }

    private fun maybeScheduleBotTurn() {
        aiJob?.cancel()
        val st = _gameState.value
        if (st.isGameOver() || _roomStatus.value != "PLAYING" || isAnimatingMove || _isDiceRolling.value) return
        val currentPlayer = st.players[st.currentSeat] ?: return
        if (!currentPlayer.isBot) return

        // In online mode, only the host drives bots to avoid duplicate moves!
        if (mode == LudoMode.ONLINE_FRIENDS && _hostUid.value != localUid) return

        aiJob = viewModelScope.launch {
            delay(if (!st.hasRolled) 520L else 380L)
            val fresh = _gameState.value
            if (fresh.isGameOver() || fresh.players[fresh.currentSeat]?.isBot != true) return@launch
            if (!fresh.hasRolled) {
                performDiceRoll(isBot = true)
            } else {
                val pick = LudoEngine.chooseSmartAiMove(fresh) ?: return@launch
                performMove(pick, isBot = true)
            }
        }
    }

    override fun onCleared() {
        aiJob?.cancel()
        reactionJob?.cancel()
        soundEngine.release()
        super.onCleared()
    }
}
