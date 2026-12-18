package com.example.world

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ChatRepository
import com.example.data.ChatRoom
import com.example.data.LocalPreferencesRepository
import com.example.data.MessageType
import com.example.data.RoomMember
import com.example.data.UserAccount
import com.example.data.WorldInviteCodec
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

data class SeatedTableUiSummary(
    val table: WorldGameTable,
    val mySeatIndex: Int,
    val seat0Name: String,
    val seat1Name: String,
    val hasRemoteOpponent: Boolean
)

class WorldViewModel(
    private val appContext: Context,
    private val chatRepo: ChatRepository,
    private val prefsRepo: LocalPreferencesRepository,
    val currentUserId: String,
    initialWorldId: String,
    private val userAccountFlow: StateFlow<UserAccount?>
) : ViewModel(), WorldSyncCallbacks {

    private val cleanWorldId = initialWorldId.ifBlank { "plaza_main" }
        .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        .take(48)

    private val localAgoraUid: Int = ((currentUserId.hashCode() and 0x7FFFFFFF) % 899_000) + 100_000

    private val _worldId = MutableStateFlow(cleanWorldId)
    val worldId: StateFlow<String> = _worldId.asStateFlow()

    val avatarConfig: StateFlow<WorldAvatarConfig> = combine(
        prefsRepo.avatarConfigFlow,
        userAccountFlow
    ) { localJson, account ->
        val raw = localJson.ifBlank { account?.avatarConfigJson.orEmpty() }
        if (raw.isNotBlank()) WorldAvatarConfig.fromJson(raw)
        else WorldAvatarConfig.defaultForUid(currentUserId)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        WorldAvatarConfig.defaultForUid(currentUserId)
    )

    private val _timeMode = MutableStateFlow(WorldTimeMode.NIGHT)
    val timeMode: StateFlow<WorldTimeMode> = _timeMode.asStateFlow()

    private val _cameraOrbitDeg = MutableStateFlow(0f)
    val cameraOrbitDeg: StateFlow<Float> = _cameraOrbitDeg.asStateFlow()

    private val _cameraPitchDeg = MutableStateFlow(26f)
    val cameraPitchDeg: StateFlow<Float> = _cameraPitchDeg.asStateFlow()

    private val _cameraZoom = MutableStateFlow(8.6f)
    val cameraZoom: StateFlow<Float> = _cameraZoom.asStateFlow()

    private val _localPlayer = MutableStateFlow(
        WorldPlayerState(
            uid = currentUserId,
            agoraUid = localAgoraUid,
            displayName = userAccountFlow.value?.displayName?.ifBlank { "Me" } ?: "Me",
            x = (Random.nextFloat() - 0.5f) * 2.0f,
            z = 7.6f + (Random.nextFloat() - 0.5f) * 1.2f,
            yawDeg = 180f,
            avatar = avatarConfig.value
        )
    )
    val localPlayer: StateFlow<WorldPlayerState> = _localPlayer.asStateFlow()

    private val _remotePlayers = MutableStateFlow<Map<String, WorldPlayerState>>(emptyMap())
    val remotePlayers: StateFlow<Map<String, WorldPlayerState>> = _remotePlayers.asStateFlow()

    private val _ballState = MutableStateFlow(ParkBallState(x = 11.5f, z = 15.0f))
    val ballState: StateFlow<ParkBallState> = _ballState.asStateFlow()

    private val _stars = MutableStateFlow(WorldMapCatalog.initialStars)
    val stars: StateFlow<List<CollectibleStar>> = _stars.asStateFlow()

    private val _starScore = MutableStateFlow(0)
    val starScore: StateFlow<Int> = _starScore.asStateFlow()

    private val _ludoStates = MutableStateFlow(
        WorldMapCatalog.tables
            .filter { it.gameType == WorldTableGameType.LUDO }
            .associate { it.id to LudoGameState(tableId = it.id) }
    )
    val ludoStates: StateFlow<Map<String, LudoGameState>> = _ludoStates.asStateFlow()

    private val _tttStates = MutableStateFlow(
        WorldMapCatalog.tables
            .filter { it.gameType == WorldTableGameType.TIC_TAC_TOE }
            .associate { it.id to TicTacToeState(tableId = it.id) }
    )
    val tttStates: StateFlow<Map<String, TicTacToeState>> = _tttStates.asStateFlow()

    private val _vsBotEnabled = MutableStateFlow(true)
    val vsBotEnabled: StateFlow<Boolean> = _vsBotEnabled.asStateFlow()

    private val _nearbyPrompt = MutableStateFlow<WorldPromptTarget?>(null)
    val nearbyPrompt: StateFlow<WorldPromptTarget?> = _nearbyPrompt.asStateFlow()

    private val _voiceEnabled = MutableStateFlow(false)
    val voiceEnabled: StateFlow<Boolean> = _voiceEnabled.asStateFlow()

    private val _syncConnected = MutableStateFlow(false)
    val syncConnected: StateFlow<Boolean> = _syncConnected.asStateFlow()

    private val _syncStatusNote = MutableStateFlow<String?>("Connecting to Mew World…")
    val syncStatusNote: StateFlow<String?> = _syncStatusNote.asStateFlow()

    private val _projectedTags = MutableStateFlow<List<ProjectedTagAnchor>>(emptyList())
    val projectedTags: StateFlow<List<ProjectedTagAnchor>> = _projectedTags.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    val playerCount: StateFlow<Int> = _remotePlayers
        .map { 1 + it.size }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1)

    val isSeatedOnBenchOnly: StateFlow<Boolean> = _localPlayer
        .map { it.seatId != null && it.seatedAtTableId == null }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val isSeatedAny: StateFlow<Boolean> = _localPlayer
        .map { it.seatId != null }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val seatedTableSummary: StateFlow<SeatedTableUiSummary?> = combine(
        _localPlayer,
        _remotePlayers
    ) { lp, remotes ->
        val tableId = lp.seatedAtTableId ?: return@combine null
        val table = WorldMapCatalog.tables.firstOrNull { it.id == tableId } ?: return@combine null
        val mySeat = lp.seatedAtSeatIndex.coerceIn(0, 1)
        val playersAtTable = remotes.values.filter { it.seatedAtTableId == table.id }
        val seat0Player = if (mySeat == 0) lp else playersAtTable.firstOrNull { it.seatedAtSeatIndex == 0 }
        val seat1Player = if (mySeat == 1) lp else playersAtTable.firstOrNull { it.seatedAtSeatIndex == 1 }
        SeatedTableUiSummary(
            table = table,
            mySeatIndex = mySeat,
            seat0Name = seat0Player?.displayName ?: "Mew Bot",
            seat1Name = seat1Player?.displayName ?: "Mew Bot",
            hasRemoteOpponent = playersAtTable.any { it.seatedAtSeatIndex == (1 - mySeat) }
        )
    }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private var joystickX = 0f
    private var joystickY = 0f
    private var jumpVelocity = 0f
    private var lastSentPosMs = 0L
    private var lastHelloMs = 0L

    @Volatile
    private var snapshotConsumer: ((WorldRenderSnapshot) -> Unit)? = null

    private var ludoPassJob: Job? = null
    private var botTurnJob: Job? = null

    private val syncEngine = WorldSyncEngine(appContext, this)

    init {
        viewModelScope.launch {
            avatarConfig.collect { cfg ->
                val changed = _localPlayer.value.avatar != cfg
                _localPlayer.update { it.copy(avatar = cfg) }
                if (changed && _syncConnected.value) {
                    broadcastHello()
                }
            }
        }
        viewModelScope.launch {
            userAccountFlow.collect { acc ->
                val cleanName = acc?.displayName?.trim()?.takeIf { it.isNotBlank() } ?: return@collect
                _localPlayer.update { it.copy(displayName = cleanName) }
            }
        }
        syncEngine.connect(cleanWorldId, localAgoraUid)
        startSimulationLoop()
    }

    private fun startSimulationLoop() {
        viewModelScope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                stepLocalPhysics(now)
                stepBallPhysics(now)
                refreshNearbyPrompt()
                cleanupExpiredBubblesAndStaleRemotes(now)

                if (now - lastSentPosMs >= 100L) {
                    lastSentPosMs = now
                    val lp = _localPlayer.value
                    syncEngine.sendPosition(
                        uid = lp.uid,
                        x = lp.x,
                        z = lp.z,
                        yaw = lp.yawDeg,
                        moving = lp.isMoving,
                        jumpOffset = lp.jumpOffset,
                        seatId = lp.seatId,
                        tableId = lp.seatedAtTableId,
                        seatIndex = lp.seatedAtSeatIndex
                    )
                }
                if (now - lastHelloMs >= 3200L) {
                    lastHelloMs = now
                    broadcastHello()
                }
                pushRenderSnapshot()
                delay(33L)
            }
        }
    }

    private fun broadcastHello() {
        val lp = _localPlayer.value
        syncEngine.sendHello(
            uid = lp.uid,
            name = lp.displayName,
            avatarJson = lp.avatar.toJson(),
            x = lp.x,
            z = lp.z,
            yaw = lp.yawDeg,
            seatId = lp.seatId,
            tableId = lp.seatedAtTableId,
            seatIndex = lp.seatedAtSeatIndex
        )
    }

    private fun stepLocalPhysics(now: Long) {
        val current = _localPlayer.value
        val dt = 0.033f

        // Jump physics
        var newJump = current.jumpOffset
        if (newJump > 0f || jumpVelocity > 0f) {
            newJump += jumpVelocity * dt
            jumpVelocity -= 15.5f * dt
            if (newJump <= 0f) {
                newJump = 0f
                jumpVelocity = 0f
            }
        }

        if (current.seatId != null) {
            // Stand up automatically if player pushes joystick hard while seated
            val mag = hypot(joystickX, joystickY)
            if (mag > 0.45f) {
                standUp()
                return
            }
            if (newJump != current.jumpOffset) {
                _localPlayer.update { it.copy(jumpOffset = newJump) }
            }
            return
        }

        val mag = hypot(joystickX, joystickY).coerceIn(0f, 1f)
        if (mag < 0.08f) {
            if (current.isMoving || newJump != current.jumpOffset) {
                _localPlayer.update { it.copy(isMoving = false, jumpOffset = newJump) }
            }
            return
        }

        val orbitRad = Math.toRadians(_cameraOrbitDeg.value.toDouble())
        val rightInput = joystickX
        val forwardInput = -joystickY
        val worldDirX = (rightInput * cos(orbitRad) + forwardInput * (-sin(orbitRad))).toFloat()
        val worldDirZ = (rightInput * (-sin(orbitRad)) + forwardInput * (-cos(orbitRad))).toFloat()

        val speed = 4.35f * mag
        var nextX = (current.x + worldDirX * speed * dt).coerceIn(
            -WorldMapCatalog.WORLD_HALF_EXTENT,
            WorldMapCatalog.WORLD_HALF_EXTENT
        )
        var nextZ = (current.z + worldDirZ * speed * dt).coerceIn(
            -WorldMapCatalog.WORLD_HALF_EXTENT,
            WorldMapCatalog.WORLD_HALF_EXTENT
        )

        val playerRadius = 0.34f
        WorldMapCatalog.obstacles.forEach { obs ->
            val dx = nextX - obs.x
            val dz = nextZ - obs.z
            val d = hypot(dx, dz)
            val minDist = obs.radius + playerRadius
            if (d < minDist) {
                val nx = if (d > 0.001f) dx / d else 0f
                val nz = if (d > 0.001f) dz / d else 1f
                nextX = obs.x + nx * minDist
                nextZ = obs.z + nz * minDist
            }
        }

        val targetYaw = Math.toDegrees(atan2(worldDirX.toDouble(), worldDirZ.toDouble())).toFloat()
        val nextPhase = (current.walkPhase + dt * 11f * mag) % (2f * PI.toFloat())

        _localPlayer.update {
            it.copy(
                x = nextX,
                z = nextZ,
                yawDeg = targetYaw,
                isMoving = true,
                walkPhase = nextPhase,
                jumpOffset = newJump
            )
        }

        // Check Star pickups
        val updatedStars = _stars.value.toMutableList()
        var picked = false
        for (i in updatedStars.indices) {
            val s = updatedStars[i]
            val available = s.collectedAtMs == 0L || (now - s.collectedAtMs) > 25_000L
            if (available && hypot(nextX - s.x, nextZ - s.z) < 0.85f) {
                updatedStars[i] = s.copy(collectedAtMs = now)
                _starScore.update { it + 10 }
                picked = true
                syncEngine.sendStarCollected(s.id, now)
            }
        }
        if (picked) {
            _stars.value = updatedStars
        }

        // Kick soccer ball if close
        val ball = _ballState.value
        val bdx = ball.x - nextX
        val bdz = ball.z - nextZ
        val bDist = hypot(bdx, bdz)
        if (bDist < 0.62f) {
            val kx = if (bDist > 0.01f) bdx / bDist else worldDirX
            val kz = if (bDist > 0.01f) bdz / bDist else worldDirZ
            val ballBound = WorldMapCatalog.WORLD_HALF_EXTENT - 0.8f
            val kicked = ParkBallState(
                x = (ball.x + kx * 0.14f).coerceIn(-ballBound, ballBound),
                z = (ball.z + kz * 0.14f).coerceIn(-ballBound, ballBound),
                vx = kx * 6.8f,
                vz = kz * 6.8f
            )
            _ballState.value = kicked
            syncEngine.sendBallKick(kicked.x, kicked.z, kicked.vx, kicked.vz)
        }
    }

    private fun stepBallPhysics(now: Long) {
        val ball = _ballState.value
        if (kotlin.math.abs(ball.vx) < 0.03f && kotlin.math.abs(ball.vz) < 0.03f) {
            if (ball.vx != 0f || ball.vz != 0f) {
                _ballState.value = ball.copy(vx = 0f, vz = 0f)
            }
            return
        }
        val dt = 0.033f
        var nx = ball.x + ball.vx * dt
        var nz = ball.z + ball.vz * dt
        var vx = ball.vx * 0.94f
        var vz = ball.vz * 0.94f

        val bound = WorldMapCatalog.WORLD_HALF_EXTENT - 0.6f
        if (nx > bound || nx < -bound) {
            nx = nx.coerceIn(-bound, bound)
            vx = -vx * 0.7f
        }
        if (nz > bound || nz < -bound) {
            nz = nz.coerceIn(-bound, bound)
            vz = -vz * 0.7f
        }
        // Bounce off central fountain
        val fd = hypot(nx, nz)
        if (fd < 2.35f) {
            val fx = if (fd > 0.01f) nx / fd else 0f
            val fz = if (fd > 0.01f) nz / fd else 1f
            nx = fx * 2.36f
            nz = fz * 2.36f
            vx = fx * 3.0f
            vz = fz * 3.0f
        }
        _ballState.value = ParkBallState(nx, nz, vx, vz)
    }

    private fun refreshNearbyPrompt() {
        val lp = _localPlayer.value
        if (lp.seatId != null) {
            _nearbyPrompt.value = null
            return
        }
        val occupiedSeatIds = _remotePlayers.value.values.mapNotNull { it.seatId }.toSet()
        var best: WorldPromptTarget? = null
        var bestDist = 2.25f

        WorldMapCatalog.tables.forEach { table ->
            listOf(table.seat0, table.seat1).forEachIndexed { idx, seat ->
                if (seat.seatId !in occupiedSeatIds) {
                    val d = hypot(lp.x - seat.x, lp.z - seat.z)
                    if (d < bestDist) {
                        bestDist = d
                        best = WorldPromptTarget(
                            labelEn = if (table.gameType == WorldTableGameType.LUDO) {
                                "Sit & Play Ludo (Seat ${idx + 1})"
                            } else {
                                "Sit & Play Tic-Tac-Toe (Seat ${idx + 1})"
                            },
                            labelBn = if (table.gameType == WorldTableGameType.LUDO) {
                                "লুডু খেলতে বসুন (সিট ${idx + 1})"
                            } else {
                                "টিকিট্যাক খেলতে বসুন (সিট ${idx + 1})"
                            },
                            seatPoint = seat,
                            table = table
                        )
                    }
                }
            }
        }

        WorldMapCatalog.benches.forEach { bench ->
            if (bench.seatId !in occupiedSeatIds) {
                val d = hypot(lp.x - bench.x, lp.z - bench.z)
                if (d < bestDist) {
                    bestDist = d
                    best = WorldPromptTarget(
                        labelEn = "Sit on Bench",
                        labelBn = "বেঞ্চে বসুন",
                        seatPoint = bench,
                        table = null
                    )
                }
            }
        }

        _nearbyPrompt.value = best
    }

    private fun cleanupExpiredBubblesAndStaleRemotes(now: Long) {
        _localPlayer.update { lp ->
            val clearBubble = lp.chatBubble.isNotEmpty() && now >= lp.chatBubbleExpiresAtMs
            val clearEmote = lp.emote != AvatarEmote.NONE && now >= lp.emoteExpiresAtMs
            if (clearBubble || clearEmote) {
                lp.copy(
                    chatBubble = if (clearBubble) "" else lp.chatBubble,
                    emote = if (clearEmote) AvatarEmote.NONE else lp.emote
                )
            } else lp
        }
        val remotes = _remotePlayers.value
        val staleKeys = remotes.filterValues { now - it.lastSeenMs > 18_000L }.keys
        if (staleKeys.isNotEmpty()) {
            _remotePlayers.update { map -> map - staleKeys }
        }
    }

    fun onJoystickMove(dx: Float, dy: Float) {
        joystickX = dx.coerceIn(-1f, 1f)
        joystickY = dy.coerceIn(-1f, 1f)
    }

    fun onOrbitDrag(deltaX: Float, deltaY: Float) {
        _cameraOrbitDeg.update { (it - deltaX * 0.35f) % 360f }
        _cameraPitchDeg.update { (it + deltaY * 0.22f).coerceIn(16f, 58f) }
        pushRenderSnapshot()
    }

    fun adjustZoom(delta: Float) {
        _cameraZoom.update { (it + delta).coerceIn(4.6f, 15.5f) }
        pushRenderSnapshot()
    }

    fun cycleTimeMode() {
        val next = _timeMode.value.next()
        setTimeMode(next)
    }

    fun setTimeMode(mode: WorldTimeMode) {
        if (_timeMode.value == mode) return
        _timeMode.value = mode
        pushRenderSnapshot()
        _toastMessage.value = when (mode) {
            WorldTimeMode.DAY -> "☀️ Daytime mode (${mode.labelBn})"
            WorldTimeMode.SUNSET -> "🌅 Sunset mode (${mode.labelBn})"
            WorldTimeMode.NIGHT -> "🌙 Night lighting (${mode.labelBn})"
        }
    }

    fun triggerJump() {
        if (_localPlayer.value.seatId != null) {
            standUp()
        }
        if (_localPlayer.value.jumpOffset <= 0.02f && jumpVelocity <= 0f) {
            jumpVelocity = 5.4f
        }
    }

    fun sitAtTarget(target: WorldPromptTarget) {
        val seat = target.seatPoint
        joystickX = 0f
        joystickY = 0f
        jumpVelocity = 0f
        _localPlayer.update {
            it.copy(
                x = seat.x,
                z = seat.z,
                yawDeg = seat.yawDeg,
                isMoving = false,
                jumpOffset = 0f,
                seatId = seat.seatId,
                seatedAtTableId = seat.tableId,
                seatedAtSeatIndex = seat.seatIndex
            )
        }
        broadcastHello()
        maybeScheduleBotTurn()
    }

    fun standUp() {
        val lp = _localPlayer.value
        if (lp.seatId == null) return
        botTurnJob?.cancel()
        // Step back slightly off seat
        val rad = Math.toRadians(lp.yawDeg.toDouble())
        val clampLim = WorldMapCatalog.WORLD_HALF_EXTENT - 0.8f
        val backX = (lp.x - sin(rad).toFloat() * 0.85f).coerceIn(-clampLim, clampLim)
        val backZ = (lp.z - cos(rad).toFloat() * 0.85f).coerceIn(-clampLim, clampLim)
        _localPlayer.update {
            it.copy(
                x = backX,
                z = backZ,
                seatId = null,
                seatedAtTableId = null,
                seatedAtSeatIndex = -1
            )
        }
        broadcastHello()
    }

    fun triggerEmote(emote: AvatarEmote) {
        val now = System.currentTimeMillis()
        _localPlayer.update {
            it.copy(emote = emote, emoteExpiresAtMs = now + 3_200L)
        }
        syncEngine.sendEmote(currentUserId, emote)
        if (emote == AvatarEmote.JUMP) {
            triggerJump()
        }
    }

    fun sendWorldChat(text: String) {
        val clean = text.trim().take(120)
        if (clean.isBlank()) return
        val now = System.currentTimeMillis()
        _localPlayer.update {
            it.copy(chatBubble = clean, chatBubbleExpiresAtMs = now + 5_500L)
        }
        syncEngine.sendChatBubble(currentUserId, clean)
    }

    fun setVoiceEnabled(enabled: Boolean) {
        _voiceEnabled.value = enabled
        _localPlayer.update { it.copy(isMicMuted = !enabled, isSpeaking = if (!enabled) false else it.isSpeaking) }
        syncEngine.setVoiceEnabled(enabled)
    }

    fun toggleVsBot() {
        _vsBotEnabled.update { !it }
        maybeScheduleBotTurn()
    }

    fun rollLudoDice(tableId: String) {
        val seat = _localPlayer.value.seatedAtSeatIndex
        val state = _ludoStates.value[tableId] ?: return
        if (seat != state.currentTurnSeat) return
        if (state.awaitingMove || state.pendingNoMovePass || state.winnerSeat != null) return

        val roll = Random.nextInt(1, 7)
        val updated = state.applyRoll(roll)
        _ludoStates.update { it + (tableId to updated) }
        syncEngine.sendLudoState(updated)

        if (updated.pendingNoMovePass) {
            scheduleLudoNoMovePass(tableId)
        } else {
            maybeScheduleBotTurn()
        }
    }

    fun moveLudoToken(tableId: String, tokenIndex: Int) {
        val seat = _localPlayer.value.seatedAtSeatIndex
        val state = _ludoStates.value[tableId] ?: return
        if (seat != state.currentTurnSeat) return
        val updated = state.applyTokenMove(seat, tokenIndex)
        if (updated == state) return
        _ludoStates.update { it + (tableId to updated) }
        syncEngine.sendLudoState(updated)
        maybeScheduleBotTurn()
    }

    fun resetLudoMatch(tableId: String) {
        val state = _ludoStates.value[tableId] ?: LudoGameState(tableId = tableId)
        val updated = state.reset(startingSeat = 0)
        _ludoStates.update { it + (tableId to updated) }
        syncEngine.sendLudoState(updated)
        maybeScheduleBotTurn()
    }

    private fun scheduleLudoNoMovePass(tableId: String) {
        ludoPassJob?.cancel()
        ludoPassJob = viewModelScope.launch {
            delay(900L)
            val current = _ludoStates.value[tableId] ?: return@launch
            if (!current.pendingNoMovePass) return@launch
            val passed = current.passTurnAfterNoMove()
            _ludoStates.update { it + (tableId to passed) }
            syncEngine.sendLudoState(passed)
            maybeScheduleBotTurn()
        }
    }

    fun playTicTacToeCell(tableId: String, cellIndex: Int) {
        val seat = _localPlayer.value.seatedAtSeatIndex
        val state = _tttStates.value[tableId] ?: return
        if (seat != state.currentTurnSeat) return
        val updated = state.applyMove(seat, cellIndex)
        if (updated == state) return
        _tttStates.update { it + (tableId to updated) }
        syncEngine.sendTicTacToeState(updated)
        maybeScheduleBotTurn()
    }

    fun nextTicTacToeRound(tableId: String) {
        val state = _tttStates.value[tableId] ?: TicTacToeState(tableId = tableId)
        val updated = state.nextRound()
        _tttStates.update { it + (tableId to updated) }
        syncEngine.sendTicTacToeState(updated)
        maybeScheduleBotTurn()
    }

    private fun opponentSeatedAt(tableId: String, botSeat: Int): Boolean =
        _remotePlayers.value.values.any { it.seatedAtTableId == tableId && it.seatedAtSeatIndex == botSeat }

    private fun maybeScheduleBotTurn() {
        val lp = _localPlayer.value
        val tableId = lp.seatedAtTableId ?: return
        val mySeat = lp.seatedAtSeatIndex
        if (mySeat !in 0..1) return
        val botSeat = 1 - mySeat
        if (!_vsBotEnabled.value || opponentSeatedAt(tableId, botSeat)) return

        val table = WorldMapCatalog.tables.firstOrNull { it.id == tableId } ?: return
        botTurnJob?.cancel()
        botTurnJob = viewModelScope.launch {
            if (table.gameType == WorldTableGameType.LUDO) {
                while (isActive) {
                    val s = _ludoStates.value[tableId] ?: break
                    if (s.winnerSeat != null || s.currentTurnSeat != botSeat) break
                    if (opponentSeatedAt(tableId, botSeat) || !_vsBotEnabled.value) break
                    if (s.pendingNoMovePass) {
                        delay(850L)
                        val passed = (_ludoStates.value[tableId] ?: break).passTurnAfterNoMove()
                        _ludoStates.update { it + (tableId to passed) }
                        break
                    } else if (!s.awaitingMove) {
                        delay(650L)
                        val rolled = s.applyRoll(Random.nextInt(1, 7))
                        _ludoStates.update { it + (tableId to rolled) }
                    } else {
                        delay(650L)
                        val pick = s.pickBestBotMove() ?: break
                        val moved = s.applyTokenMove(botSeat, pick)
                        _ludoStates.update { it + (tableId to moved) }
                    }
                }
            } else {
                delay(550L)
                val s = _tttStates.value[tableId] ?: return@launch
                if (s.winnerSeat != null || s.isDraw || s.currentTurnSeat != botSeat) return@launch
                if (opponentSeatedAt(tableId, botSeat) || !_vsBotEnabled.value) return@launch
                val pick = s.pickBestBotMove(botSeat) ?: return@launch
                val moved = s.applyMove(botSeat, pick)
                _tttStates.update { it + (tableId to moved) }
            }
        }
    }

    fun saveAvatarConfig(config: WorldAvatarConfig, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val json = config.toJson()
            _localPlayer.update { it.copy(avatar = config) }
            prefsRepo.setAvatarConfigJson(json)
            chatRepo.updateWorldAvatarConfig(json)
                .onSuccess {
                    broadcastHello()
                    _toastMessage.value = "3D Avatar saved!"
                    onDone()
                }
                .onFailure {
                    broadcastHello()
                    _toastMessage.value = "Avatar saved locally"
                    onDone()
                }
        }
    }

    fun sendInviteToChatRoom(room: ChatRoom, members: List<RoomMember>, partnerTitle: String) {
        viewModelScope.launch {
            val key = chatRepo.resolveRoomKey(room, members, currentUserId)
            if (key == null) {
                showToast("Couldn't access encrypted room key for $partnerTitle")
                return@launch
            }
            val myName = _localPlayer.value.displayName.ifBlank { "Mew Friend" }
            val payload = WorldInviteCodec.encode(
                worldId = cleanWorldId,
                inviterName = myName,
                worldTitle = "Mew World 3D Park"
            )
            chatRepo.sendEncryptedMessage(
                roomId = room.id,
                memberUids = room.memberUids,
                roomKey = key,
                type = MessageType.TEXT,
                plainText = payload,
                senderName = myName
            ).onSuccess {
                showToast("Invited $partnerTitle to Mew World!")
            }.onFailure { err ->
                showToast(err.localizedMessage ?: "Couldn't send invite")
            }
        }
    }

    fun attachRenderer(consumer: (WorldRenderSnapshot) -> Unit) {
        snapshotConsumer = consumer
        consumer(buildRenderSnapshot())
    }

    fun detachRenderer() {
        snapshotConsumer = null
    }

    private fun pushRenderSnapshot() {
        snapshotConsumer?.invoke(buildRenderSnapshot())
    }

    fun updateProjectedTags(tags: List<ProjectedTagAnchor>) {
        _projectedTags.value = tags
    }

    fun buildRenderSnapshot(): WorldRenderSnapshot {
        val table = _localPlayer.value.seatedAtTableId?.let { id ->
            WorldMapCatalog.tables.firstOrNull { it.id == id }
        }
        return WorldRenderSnapshot(
            localPlayer = _localPlayer.value,
            remotePlayers = _remotePlayers.value.values.toList(),
            timeMode = _timeMode.value,
            ball = _ballState.value,
            stars = _stars.value,
            ludoStates = _ludoStates.value,
            tttStates = _tttStates.value,
            cameraOrbitDeg = _cameraOrbitDeg.value,
            cameraPitchDeg = _cameraPitchDeg.value,
            cameraZoom = _cameraZoom.value,
            seatedFocusTable = table
        )
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    override fun onConnectionChanged(connected: Boolean, error: String?) {
        _syncConnected.value = connected
        _syncStatusNote.value = error ?: if (connected) "Live in Mew World" else null
        if (connected) {
            broadcastHello()
        }
    }

    override fun onRemoteUserJoined(agoraUid: Int) {
        broadcastHello()
        // Sync active games if we're seated
        _localPlayer.value.seatedAtTableId?.let { tid ->
            _ludoStates.value[tid]?.let { syncEngine.sendLudoState(it) }
            _tttStates.value[tid]?.let { syncEngine.sendTicTacToeState(it) }
        }
    }

    override fun onRemoteUserLeft(agoraUid: Int) {
        _remotePlayers.update { map ->
            map.filterValues { it.agoraUid != agoraUid }
        }
        maybeScheduleBotTurn()
    }

    override fun onPacketReceived(packet: WorldPacket) {
        val now = System.currentTimeMillis()
        when (packet) {
            is WorldPacket.Hello -> {
                if (packet.uid == currentUserId || packet.uid.isBlank()) return
                val avatar = WorldAvatarConfig.fromJson(packet.avatarJson)
                _remotePlayers.update { map ->
                    val existing = map[packet.uid]
                    map + (
                        packet.uid to (existing ?: WorldPlayerState(
                            uid = packet.uid,
                            agoraUid = packet.senderAgoraUid,
                            displayName = packet.name
                        )).copy(
                            agoraUid = packet.senderAgoraUid,
                            displayName = packet.name.ifBlank { existing?.displayName ?: "Friend" },
                            x = packet.x,
                            z = packet.z,
                            yawDeg = packet.yaw,
                            seatId = packet.seatId,
                            seatedAtTableId = packet.tableId,
                            seatedAtSeatIndex = packet.seatIndex,
                            avatar = avatar,
                            lastSeenMs = now
                        )
                    )
                }
            }
            is WorldPacket.Pos -> {
                if (packet.uid == currentUserId || packet.uid.isBlank()) return
                _remotePlayers.update { map ->
                    val existing = map[packet.uid] ?: WorldPlayerState(
                        uid = packet.uid,
                        agoraUid = packet.senderAgoraUid,
                        displayName = "Friend",
                        avatar = WorldAvatarConfig.defaultForUid(packet.uid)
                    )
                    val nextPhase = if (packet.moving) {
                        (existing.walkPhase + 0.42f) % (2f * PI.toFloat())
                    } else existing.walkPhase
                    map + (
                        packet.uid to existing.copy(
                            agoraUid = packet.senderAgoraUid,
                            x = existing.x + (packet.x - existing.x) * 0.55f,
                            z = existing.z + (packet.z - existing.z) * 0.55f,
                            yawDeg = packet.yaw,
                            isMoving = packet.moving,
                            walkPhase = nextPhase,
                            jumpOffset = packet.jumpOffset,
                            seatId = packet.seatId,
                            seatedAtTableId = packet.tableId,
                            seatedAtSeatIndex = packet.seatIndex,
                            lastSeenMs = now
                        )
                    )
                }
            }
            is WorldPacket.Chat -> {
                if (packet.uid == currentUserId) return
                _remotePlayers.update { map ->
                    val existing = map[packet.uid] ?: return@update map
                    map + (packet.uid to existing.copy(
                        chatBubble = packet.text,
                        chatBubbleExpiresAtMs = now + 5_500L,
                        lastSeenMs = now
                    ))
                }
            }
            is WorldPacket.Emote -> {
                if (packet.uid == currentUserId) return
                _remotePlayers.update { map ->
                    val existing = map[packet.uid] ?: return@update map
                    map + (packet.uid to existing.copy(
                        emote = packet.emote,
                        emoteExpiresAtMs = now + 3_200L,
                        lastSeenMs = now
                    ))
                }
            }
            is WorldPacket.Ball -> {
                _ballState.value = ParkBallState(packet.x, packet.z, packet.vx, packet.vz)
            }
            is WorldPacket.Star -> {
                _stars.update { list ->
                    list.map { if (it.id == packet.starId) it.copy(collectedAtMs = packet.collectedAtMs) else it }
                }
            }
            is WorldPacket.LudoSync -> {
                val incoming = packet.state
                _ludoStates.update { map ->
                    val cur = map[incoming.tableId]
                    if (cur == null || incoming.moveVersion >= cur.moveVersion || incoming.moveVersion == 0) {
                        map + (incoming.tableId to incoming)
                    } else map
                }
                if (incoming.pendingNoMovePass) {
                    scheduleLudoNoMovePass(incoming.tableId)
                }
            }
            is WorldPacket.TicTacToeSync -> {
                val incoming = packet.state
                _tttStates.update { map ->
                    val cur = map[incoming.tableId]
                    if (cur == null || incoming.moveVersion >= cur.moveVersion || incoming.moveVersion == 0) {
                        map + (incoming.tableId to incoming)
                    } else map
                }
            }
        }
    }

    override fun onSpeakingUsers(localSpeaking: Boolean, speakingAgoraUids: Set<Int>) {
        _localPlayer.update { it.copy(isSpeaking = _voiceEnabled.value && localSpeaking) }
        _remotePlayers.update { map ->
            map.mapValues { (_, p) ->
                p.copy(isSpeaking = p.agoraUid in speakingAgoraUids)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        ludoPassJob?.cancel()
        botTurnJob?.cancel()
        syncEngine.destroy()
    }
}
