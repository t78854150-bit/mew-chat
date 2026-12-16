package com.example.ui.call

import android.content.Context
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.call.AgoraCallEngine
import com.example.call.AgoraTokenGenerator
import com.example.call.RemoteParticipantState
import com.example.data.CallRepository
import com.example.data.CallSession
import com.example.data.CallStatus
import com.example.data.CallType
import com.example.data.ChatRepository
import com.example.data.RoomMember
import com.example.data.UserAccount
import com.example.notifications.AppVisibilityTracker
import com.example.notifications.IncomingCallService
import com.example.notifications.NotificationHelper
import com.example.notifications.PushTriggerClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

private const val TAG = "CallViewModel"
private const val RING_TIMEOUT_MS = 45_000L
private const val STALE_RING_AGE_MS = 75_000L

data class OutgoingCallRequest(
    val roomId: String,
    val partnerUid: String,
    val partnerName: String,
    val partnerAvatarBase64: String,
    val callType: CallType
)

data class OutgoingGroupCallRequest(
    val roomId: String,
    val groupName: String,
    val groupAvatarBase64: String,
    val memberUids: List<String>,
    val callType: CallType
)

class CallViewModel(
    private val callRepo: CallRepository,
    private val chatRepo: ChatRepository,
    private val appContext: Context,
    val currentUserId: String,
    private val myAccountProvider: () -> UserAccount?
) : ViewModel() {

    val agoraEngine = AgoraCallEngine(appContext)

    private val _activeCall = MutableStateFlow<CallSession?>(null)
    val activeCall: StateFlow<CallSession?> = _activeCall.asStateFlow()

    private val _liveRoomCalls = MutableStateFlow<Map<String, CallSession>>(emptyMap())
    val liveRoomCalls: StateFlow<Map<String, CallSession>> = _liveRoomCalls.asStateFlow()

    private val _groupCallMembersByAgoraUid = MutableStateFlow<Map<Int, RoomMember>>(emptyMap())
    val groupCallMembersByAgoraUid: StateFlow<Map<Int, RoomMember>> = _groupCallMembersByAgoraUid.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isSpeakerOn = MutableStateFlow(false)
    val isSpeakerOn: StateFlow<Boolean> = _isSpeakerOn.asStateFlow()

    private val _isCameraEnabled = MutableStateFlow(true)
    val isCameraEnabled: StateFlow<Boolean> = _isCameraEnabled.asStateFlow()

    private val _callDurationSec = MutableStateFlow(0L)
    val callDurationSec: StateFlow<Long> = _callDurationSec.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    val joinedAgoraChannel: StateFlow<Boolean> = agoraEngine.joinedChannel
    val remoteVideoUid: StateFlow<Int?> = agoraEngine.remoteUid
    val remoteVideoActive: StateFlow<Boolean> = agoraEngine.remoteVideoActive
    val remoteAudioMuted: StateFlow<Boolean> = agoraEngine.remoteAudioMuted
    val localSpeaking: StateFlow<Boolean> = agoraEngine.localSpeaking
    val remoteSpeaking: StateFlow<Boolean> = agoraEngine.remoteSpeaking
    val remoteParticipants: StateFlow<Map<Int, RemoteParticipantState>> = agoraEngine.remoteParticipants
    val agoraError: StateFlow<String?> = agoraEngine.engineError

    private val dismissedCallIds = mutableSetOf<String>()
    private val markedRingedIds = mutableSetOf<String>()
    private var loadedMembersForCallId: String? = null
    private var pendingAutoAcceptCallId: String? = null
    private var joinedCallId: String? = null
    private var ringtone: Ringtone? = null
    private var toneGenerator: ToneGenerator? = null
    private var ringbackJob: Job? = null
    private var ringTimeoutJob: Job? = null
    private var durationTimerJob: Job? = null

    init {
        observeCalls()
    }

    private fun observeCalls() {
        viewModelScope.launch {
            callRepo.observeUserCalls(currentUserId)
                .catch { err ->
                    Log.w(TAG, "Call listener error", err)
                }
                .collect { calls ->
                    val now = System.currentTimeMillis()
                    val activeByRoom = calls
                        .filter { c ->
                            when (c.resolvedStatus()) {
                                CallStatus.ACCEPTED -> true
                                CallStatus.RINGING -> (now - c.startedClientMs) < STALE_RING_AGE_MS
                                CallStatus.DECLINED, CallStatus.ENDED, CallStatus.MISSED -> false
                            }
                        }
                        .groupBy { it.roomId }
                        .mapValuesNotNull { (_, list) -> list.maxByOrNull { it.startedClientMs } }
                    _liveRoomCalls.value = activeByRoom

                    val current = _activeCall.value
                    val tracked = current?.let { cur -> calls.firstOrNull { it.id == cur.id } }
                    if (tracked != null) {
                        val leftGroupCall = tracked.isGroupCall() &&
                            (tracked.id in dismissedCallIds ||
                                (tracked.resolvedStatus() == CallStatus.ACCEPTED &&
                                    currentUserId !in tracked.activeParticipantUids &&
                                    pendingAutoAcceptCallId != tracked.id))
                        if (leftGroupCall) {
                            cleanupSessionMedia()
                            _activeCall.value = null
                            return@collect
                        }
                        handleTrackedCallUpdate(tracked)
                        return@collect
                    }

                    val liveCall = calls.firstOrNull { c ->
                        c.id !in dismissedCallIds && when (c.resolvedStatus()) {
                            CallStatus.ACCEPTED -> {
                                if (c.isGroupCall()) {
                                    currentUserId in c.activeParticipantUids || pendingAutoAcceptCallId == c.id
                                } else {
                                    true
                                }
                            }
                            CallStatus.RINGING -> (now - c.startedClientMs) < STALE_RING_AGE_MS
                            CallStatus.DECLINED, CallStatus.ENDED, CallStatus.MISSED -> false
                        }
                    }

                    if (liveCall != null) {
                        handleTrackedCallUpdate(liveCall)
                    } else if (current != null && !current.isTerminal()) {
                        cleanupSessionMedia()
                        _activeCall.value = null
                    }
                }
        }
    }

    private fun handleTrackedCallUpdate(call: CallSession) {
        if (call.isGroupCall() &&
            call.resolvedStatus() == CallStatus.ACCEPTED &&
            currentUserId !in call.activeParticipantUids &&
            pendingAutoAcceptCallId != call.id
        ) {
            IncomingCallService.stop(appContext, call.id)
            cleanupSessionMedia()
            if (_activeCall.value?.id == call.id) {
                _activeCall.value = null
            }
            return
        }

        _activeCall.value = call
        if (call.isGroupCall() && loadedMembersForCallId != call.id) {
            loadedMembersForCallId = call.id
            viewModelScope.launch {
                val members = runCatching { chatRepo.fetchRoomMembersOnce(call.roomId) }.getOrNull().orEmpty()
                if (members.isNotEmpty()) {
                    _groupCallMembersByAgoraUid.value = members.associateBy {
                        AgoraTokenGenerator.uidToAgoraInt(it.userId)
                    }
                }
            }
        }

        val isCaller = call.callerId == currentUserId
        val isVideo = call.resolvedType() == CallType.VIDEO

        when (call.resolvedStatus()) {
            CallStatus.RINGING -> {
                if (isCaller) {
                    stopIncomingRingtone()
                    if (call.ringedAtMs > 0L) {
                        startOutgoingRingback(call)
                    } else {
                        stopOutgoingRingback()
                    }
                    startRingTimeout(call)
                    ensureJoinedAgora(call, isVideo)
                } else {
                    if (call.ringedAtMs <= 0L && markedRingedIds.add(call.id)) {
                        viewModelScope.launch {
                            callRepo.markCallRinging(call.id)
                        }
                    }
                    if (pendingAutoAcceptCallId == call.id) {
                        pendingAutoAcceptCallId = null
                        IncomingCallService.stop(appContext, call.id)
                        acceptIncomingCall()
                    } else if (AppVisibilityTracker.isAppForeground) {
                        if (!IncomingCallService.isRingingCall(call.id)) {
                            startIncomingRingtone()
                        }
                    } else {
                        stopIncomingRingtone()
                        val displayCaller = if (call.isGroupCall()) {
                            "${call.callerName} (${call.groupName.ifBlank { "Group" }})"
                        } else {
                            call.callerName
                        }
                        IncomingCallService.startRinging(
                            context = appContext,
                            callId = call.id,
                            roomId = call.roomId,
                            callerName = displayCaller,
                            callType = call.resolvedType()
                        )
                    }
                }
            }

            CallStatus.ACCEPTED -> {
                IncomingCallService.stop(appContext, call.id)
                stopIncomingRingtone()
                stopOutgoingRingback()
                ringTimeoutJob?.cancel()
                ensureJoinedAgora(call, isVideo)
                startCallDurationTimer(call)
            }

            CallStatus.DECLINED, CallStatus.ENDED, CallStatus.MISSED -> {
                IncomingCallService.stop(appContext, call.id)
                stopAllTones()
                ringTimeoutJob?.cancel()
                durationTimerJob?.cancel()
                agoraEngine.destroy()
                joinedCallId = null
                dismissedCallIds.add(call.id)
                if (pendingAutoAcceptCallId == call.id) {
                    pendingAutoAcceptCallId = null
                }
                viewModelScope.launch {
                    delay(1400L)
                    if (_activeCall.value?.id == call.id) {
                        _activeCall.value = null
                        _callDurationSec.value = 0L
                        _groupCallMembersByAgoraUid.value = emptyMap()
                        loadedMembersForCallId = null
                    }
                }
            }
        }
    }

    private fun ensureJoinedAgora(call: CallSession, isVideo: Boolean) {
        if (joinedCallId == call.id) return
        joinedCallId = call.id
        _isMuted.value = false
        _isSpeakerOn.value = isVideo
        _isCameraEnabled.value = isVideo

        val localUid = AgoraTokenGenerator.uidToAgoraInt(currentUserId)
        val started = agoraEngine.startAndJoin(
            channelName = call.channelName,
            localUid = localUid,
            isVideo = isVideo,
            speakerDefaultOn = isVideo
        )
        if (!started && AgoraTokenGenerator.resolvedAppId().isBlank()) {
            _statusBanner.value = "Agora App ID is missing in Secrets."
        }
    }

    fun initiateCall(request: OutgoingCallRequest) {
        if (!AgoraTokenGenerator.isConfigured()) {
            _statusBanner.value = "Agora App ID is not configured yet."
            return
        }
        val existing = _activeCall.value
        if (existing != null && !existing.isTerminal()) {
            _statusBanner.value = "A call is already active"
            return
        }

        viewModelScope.launch {
            val room = chatRepo.fetchRoomOnce(request.roomId)
            val members = room?.memberUids?.takeIf { it.size == 2 }
                ?: listOf(currentUserId, request.partnerUid).sorted()
            val myAcc = myAccountProvider()
            val myName = myAcc?.displayName?.ifBlank { myAcc.phoneNumber }.orEmpty().ifBlank { "Me" }
            val myAvatar = myAcc?.avatarBase64.orEmpty()

            callRepo.startCall(
                roomId = request.roomId,
                memberUids = members,
                callerName = myName,
                callerAvatarBase64 = myAvatar,
                calleeId = request.partnerUid,
                calleeName = request.partnerName,
                calleeAvatarBase64 = request.partnerAvatarBase64,
                callType = request.callType
            ).onSuccess { session ->
                handleTrackedCallUpdate(session)
                viewModelScope.launch {
                    PushTriggerClient.sendCallPush(
                        roomId = session.roomId,
                        recipientUid = request.partnerUid,
                        senderName = myName,
                        callId = session.id,
                        callType = request.callType,
                        channelName = session.channelName
                    )
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Couldn't start call"
            }
        }
    }

    fun initiateGroupCall(request: OutgoingGroupCallRequest) {
        if (!AgoraTokenGenerator.isConfigured()) {
            _statusBanner.value = "Agora App ID is not configured yet."
            return
        }
        val existing = _activeCall.value
        if (existing != null && !existing.isTerminal()) {
            _statusBanner.value = "A call is already active"
            return
        }
        val existingLiveRoomCall = _liveRoomCalls.value[request.roomId]
        if (existingLiveRoomCall != null && !existingLiveRoomCall.isTerminal()) {
            joinOngoingGroupCall(existingLiveRoomCall)
            return
        }

        viewModelScope.launch {
            val room = chatRepo.fetchRoomOnce(request.roomId)
            val members = (room?.memberUids?.takeIf { it.size >= 2 } ?: request.memberUids).distinct()
            if (members.size < 2 || currentUserId !in members) {
                _statusBanner.value = "Add at least 1 other member to start a group call"
                return@launch
            }
            val myAcc = myAccountProvider()
            val myName = myAcc?.displayName?.ifBlank { myAcc.phoneNumber }.orEmpty().ifBlank { "Me" }
            val myAvatar = myAcc?.avatarBase64.orEmpty()

            callRepo.startGroupCall(
                roomId = request.roomId,
                memberUids = members,
                callerName = myName,
                callerAvatarBase64 = myAvatar,
                groupName = request.groupName,
                groupAvatarBase64 = request.groupAvatarBase64,
                callType = request.callType
            ).onSuccess { session ->
                handleTrackedCallUpdate(session)
                val pushLabel = "$myName • ${session.groupName.ifBlank { "Group" }}"
                members.filter { it != currentUserId }.forEach { recipientUid ->
                    viewModelScope.launch {
                        PushTriggerClient.sendCallPush(
                            roomId = session.roomId,
                            recipientUid = recipientUid,
                            senderName = pushLabel,
                            callId = session.id,
                            callType = request.callType,
                            channelName = session.channelName
                        )
                    }
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Couldn't start group call"
            }
        }
    }

    fun joinOngoingGroupCall(call: CallSession) {
        if (!AgoraTokenGenerator.isConfigured()) {
            _statusBanner.value = "Agora App ID is not configured yet."
            return
        }
        val existing = _activeCall.value
        if (existing != null && !existing.isTerminal() && existing.id != call.id) {
            _statusBanner.value = "A call is already active"
            return
        }
        dismissedCallIds.remove(call.id)
        IncomingCallService.stop(appContext, call.id)
        stopIncomingRingtone()

        viewModelScope.launch {
            callRepo.joinGroupCall(call.id, call.activeParticipantUids).onSuccess {
                val joinedSession = call.copy(
                    status = CallStatus.ACCEPTED.name,
                    answeredAtMs = if (call.answeredAtMs > 0L) call.answeredAtMs else System.currentTimeMillis(),
                    activeParticipantUids = (call.activeParticipantUids + currentUserId).distinct()
                )
                handleTrackedCallUpdate(joinedSession)
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Couldn't join group call"
            }
        }
    }

    private fun isIncomingTarget(call: CallSession): Boolean =
        call.callerId != currentUserId && (call.isGroupCall() || call.calleeId == currentUserId)

    fun acceptCallById(callId: String) {
        if (callId.isBlank()) return
        IncomingCallService.stop(appContext, callId)
        val current = _activeCall.value
        if (current != null && current.id == callId) {
            if (isIncomingTarget(current) && current.resolvedStatus() == CallStatus.RINGING) {
                acceptIncomingCall()
            }
        } else {
            pendingAutoAcceptCallId = callId
        }
    }

    fun acceptIncomingCall() {
        val call = _activeCall.value ?: return
        if (!isIncomingTarget(call) || call.resolvedStatus() != CallStatus.RINGING) return
        IncomingCallService.stop(appContext, call.id)
        stopIncomingRingtone()
        viewModelScope.launch {
            val res = if (call.isGroupCall()) {
                callRepo.joinGroupCall(call.id, call.activeParticipantUids)
            } else {
                callRepo.acceptCall(call.id)
            }
            res.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Couldn't answer call"
            }
        }
    }

    fun declineIncomingCall() {
        val call = _activeCall.value ?: return
        if (!isIncomingTarget(call) || call.resolvedStatus() != CallStatus.RINGING) return
        IncomingCallService.stop(appContext, call.id)
        stopAllTones()
        dismissedCallIds.add(call.id)
        if (call.isGroupCall()) {
            _activeCall.value = null
            _callDurationSec.value = 0L
        } else {
            viewModelScope.launch {
                callRepo.declineCall(call.id)
            }
        }
    }

    fun endOrCancelCall() {
        val call = _activeCall.value ?: return
        IncomingCallService.stop(appContext, call.id)
        stopAllTones()
        ringTimeoutJob?.cancel()
        durationTimerJob?.cancel()
        agoraEngine.destroy()
        joinedCallId = null
        dismissedCallIds.add(call.id)

        val status = call.resolvedStatus()
        viewModelScope.launch {
            when {
                status == CallStatus.RINGING && call.callerId == currentUserId -> {
                    callRepo.cancelOrMissRingingCall(call.id, asMissed = false)
                    val myName = myAccountProvider()?.displayName?.ifBlank { "Mew Friend" } ?: "Mew Friend"
                    val recipients = if (call.isGroupCall()) {
                        call.memberUids.filter { it != currentUserId }
                    } else {
                        listOf(call.calleeId)
                    }
                    recipients.forEach { recipientUid ->
                        PushTriggerClient.sendCallCancelPush(
                            roomId = call.roomId,
                            recipientUid = recipientUid,
                            senderName = myName,
                            callId = call.id
                        )
                    }
                }
                status == CallStatus.RINGING && isIncomingTarget(call) -> {
                    if (!call.isGroupCall()) {
                        callRepo.declineCall(call.id)
                    }
                }
                status == CallStatus.ACCEPTED -> {
                    if (call.isGroupCall()) {
                        callRepo.leaveGroupCall(call.id, call.activeParticipantUids)
                    } else {
                        callRepo.endAcceptedCall(call.id)
                    }
                }
            }
            _activeCall.value = null
            _callDurationSec.value = 0L
            _groupCallMembersByAgoraUid.value = emptyMap()
            loadedMembersForCallId = null
        }
    }

    fun toggleMute() {
        val next = !_isMuted.value
        _isMuted.value = next
        agoraEngine.setMuted(next)
    }

    fun toggleSpeaker() {
        val next = !_isSpeakerOn.value
        _isSpeakerOn.value = next
        agoraEngine.setSpeakerphoneEnabled(next)
    }

    fun toggleCamera() {
        val call = _activeCall.value ?: return
        if (call.resolvedType() != CallType.VIDEO) return
        val next = !_isCameraEnabled.value
        _isCameraEnabled.value = next
        agoraEngine.setLocalVideoEnabled(next)
    }

    fun switchCamera() {
        agoraEngine.switchCamera()
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    private fun startOutgoingRingback(call: CallSession) {
        if (ringbackJob?.isActive == true) return
        ringbackJob = viewModelScope.launch {
            runCatching {
                val tg = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 55)
                toneGenerator = tg
                while (_activeCall.value?.id == call.id &&
                    _activeCall.value?.resolvedStatus() == CallStatus.RINGING &&
                    (_activeCall.value?.ringedAtMs ?: 0L) > 0L
                ) {
                    tg.startTone(ToneGenerator.TONE_SUP_RINGTONE, 1200)
                    delay(3400L)
                }
            }
        }
    }

    private fun startRingTimeout(call: CallSession) {
        if (ringTimeoutJob?.isActive == true) return
        ringTimeoutJob = viewModelScope.launch {
            delay(RING_TIMEOUT_MS)
            val current = _activeCall.value
            if (current != null &&
                current.id == call.id &&
                current.resolvedStatus() == CallStatus.RINGING &&
                current.callerId == currentUserId
            ) {
                callRepo.cancelOrMissRingingCall(call.id, asMissed = true)
                val myName = myAccountProvider()?.displayName?.ifBlank { "Mew Friend" } ?: "Mew Friend"
                val recipients = if (current.isGroupCall()) {
                    current.memberUids.filter { it != currentUserId }
                } else {
                    listOf(current.calleeId)
                }
                recipients.forEach { recipientUid ->
                    PushTriggerClient.sendCallCancelPush(
                        roomId = current.roomId,
                        recipientUid = recipientUid,
                        senderName = myName,
                        callId = current.id
                    )
                }
            }
        }
    }

    private fun startIncomingRingtone() {
        if (ringtone?.isPlaying == true) return
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val rt = RingtoneManager.getRingtone(appContext, uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                rt?.isLooping = true
            }
            rt?.play()
            ringtone = rt
        }
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (vibrator.hasVibrator()) {
                val pattern = longArrayOf(0, 650, 950)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(pattern, 0)
                }
            }
        }
    }

    private fun stopIncomingRingtone() {
        runCatching { ringtone?.stop() }
        ringtone = null
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.cancel()
        }
    }

    private fun stopOutgoingRingback() {
        ringbackJob?.cancel()
        ringbackJob = null
        runCatching {
            toneGenerator?.stopTone()
            toneGenerator?.release()
        }
        toneGenerator = null
    }

    private fun stopAllTones() {
        stopIncomingRingtone()
        stopOutgoingRingback()
    }

    private fun startCallDurationTimer(call: CallSession) {
        if (durationTimerJob?.isActive == true) return
        val startMs = call.answeredAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        durationTimerJob = viewModelScope.launch {
            while (_activeCall.value?.id == call.id &&
                _activeCall.value?.resolvedStatus() == CallStatus.ACCEPTED
            ) {
                _callDurationSec.value = ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        }
    }

    private fun cleanupSessionMedia() {
        stopAllTones()
        ringTimeoutJob?.cancel()
        durationTimerJob?.cancel()
        agoraEngine.destroy()
        joinedCallId = null
        _callDurationSec.value = 0L
        _groupCallMembersByAgoraUid.value = emptyMap()
        loadedMembersForCallId = null
    }

    override fun onCleared() {
        super.onCleared()
        cleanupSessionMedia()
    }
}

private inline fun <K, V, R : Any> Map<K, V>.mapValuesNotNull(transform: (Map.Entry<K, V>) -> R?): Map<K, R> {
    val out = LinkedHashMap<K, R>()
    for (entry in entries) {
        val v = transform(entry)
        if (v != null) out[entry.key] = v
    }
    return out
}
