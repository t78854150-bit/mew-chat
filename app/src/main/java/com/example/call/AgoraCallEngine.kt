package com.example.call

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.SurfaceView
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.agora.rtc2.video.VideoCanvas
import io.agora.rtc2.video.VideoEncoderConfiguration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "AgoraCallEngine"

data class RemoteParticipantState(
    val uid: Int,
    val videoActive: Boolean = false,
    val audioMuted: Boolean = false,
    val speaking: Boolean = false
)

class AgoraCallEngine(private val appContext: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var rtcEngine: RtcEngine? = null
    private var activeIsVideo: Boolean = false

    private val _joinedChannel = MutableStateFlow(false)
    val joinedChannel: StateFlow<Boolean> = _joinedChannel.asStateFlow()

    private val _remoteUid = MutableStateFlow<Int?>(null)
    val remoteUid: StateFlow<Int?> = _remoteUid.asStateFlow()

    private val _remoteVideoActive = MutableStateFlow(false)
    val remoteVideoActive: StateFlow<Boolean> = _remoteVideoActive.asStateFlow()

    private val _remoteAudioMuted = MutableStateFlow(false)
    val remoteAudioMuted: StateFlow<Boolean> = _remoteAudioMuted.asStateFlow()

    private val _localSpeaking = MutableStateFlow(false)
    val localSpeaking: StateFlow<Boolean> = _localSpeaking.asStateFlow()

    private val _remoteSpeaking = MutableStateFlow(false)
    val remoteSpeaking: StateFlow<Boolean> = _remoteSpeaking.asStateFlow()

    private val _remoteParticipants = MutableStateFlow<Map<Int, RemoteParticipantState>>(emptyMap())
    val remoteParticipants: StateFlow<Map<Int, RemoteParticipantState>> = _remoteParticipants.asStateFlow()

    private val _engineError = MutableStateFlow<String?>(null)
    val engineError: StateFlow<String?> = _engineError.asStateFlow()

    private val eventHandler = object : IRtcEngineEventHandler() {
        override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
            mainHandler.post {
                _joinedChannel.value = true
                _engineError.value = null
            }
        }

        override fun onUserJoined(uid: Int, elapsed: Int) {
            mainHandler.post {
                val cur = _remoteParticipants.value
                if (!cur.containsKey(uid)) {
                    _remoteParticipants.value = cur + (uid to RemoteParticipantState(uid = uid))
                }
                if (_remoteUid.value == null) {
                    _remoteUid.value = uid
                }
            }
        }

        override fun onUserOffline(uid: Int, reason: Int) {
            mainHandler.post {
                val nextMap = _remoteParticipants.value - uid
                _remoteParticipants.value = nextMap
                if (_remoteUid.value == uid) {
                    val fallback = nextMap.values.firstOrNull()
                    _remoteUid.value = fallback?.uid
                    _remoteVideoActive.value = fallback?.videoActive == true
                    _remoteSpeaking.value = fallback?.speaking == true
                    _remoteAudioMuted.value = fallback?.audioMuted == true
                }
            }
        }

        override fun onUserMuteAudio(uid: Int, muted: Boolean) {
            mainHandler.post {
                val cur = _remoteParticipants.value
                val existing = cur[uid] ?: RemoteParticipantState(uid = uid)
                _remoteParticipants.value = cur + (uid to existing.copy(audioMuted = muted))
                if (_remoteUid.value == uid || _remoteUid.value == null) {
                    _remoteAudioMuted.value = muted
                }
            }
        }

        override fun onRemoteVideoStateChanged(
            uid: Int,
            state: Int,
            reason: Int,
            elapsed: Int
        ) {
            mainHandler.post {
                val videoOn = state == Constants.REMOTE_VIDEO_STATE_STARTING ||
                    state == Constants.REMOTE_VIDEO_STATE_DECODING
                val cur = _remoteParticipants.value
                val existing = cur[uid] ?: RemoteParticipantState(uid = uid)
                _remoteParticipants.value = cur + (uid to existing.copy(videoActive = videoOn))
                if (_remoteUid.value == null || _remoteUid.value == uid) {
                    _remoteUid.value = uid
                    _remoteVideoActive.value = videoOn
                }
            }
        }

        override fun onAudioVolumeIndication(
            speakers: Array<out AudioVolumeInfo>?,
            totalVolume: Int
        ) {
            mainHandler.post {
                val list = speakers.orEmpty()
                _localSpeaking.value = list.any { it.uid == 0 && it.volume > 18 }
                val activeRemoteUids = list.filter { it.uid != 0 && it.volume > 18 }.map { it.uid }.toSet()
                _remoteSpeaking.value = activeRemoteUids.isNotEmpty()
                val cur = _remoteParticipants.value
                if (cur.isNotEmpty()) {
                    _remoteParticipants.value = cur.mapValues { (uid, st) ->
                        st.copy(speaking = uid in activeRemoteUids)
                    }
                }
            }
        }

        override fun onError(err: Int) {
            Log.e(TAG, "Agora RTC error code: $err")
            val msg = when (err) {
                Constants.ERR_INVALID_APP_ID -> "Invalid Agora App ID configuration"
                Constants.ERR_INVALID_TOKEN, Constants.ERR_TOKEN_EXPIRED ->
                    "Agora token validation failed — check AGORA_APP_CERTIFICATE"
                else -> null
            }
            if (msg != null) {
                mainHandler.post { _engineError.value = msg }
            }
        }
    }

    fun startAndJoin(
        channelName: String,
        localUid: Int,
        isVideo: Boolean,
        speakerDefaultOn: Boolean
    ): Boolean {
        val appId = AgoraTokenGenerator.resolvedAppId()
        if (appId.isBlank()) {
            _engineError.value = "Agora App ID is not configured in Secrets."
            return false
        }

        destroy()
        activeIsVideo = isVideo
        _joinedChannel.value = false
        _remoteUid.value = null
        _remoteVideoActive.value = false
        _remoteAudioMuted.value = false
        _localSpeaking.value = false
        _remoteSpeaking.value = false
        _remoteParticipants.value = emptyMap()
        _engineError.value = null

        return runCatching {
            val config = RtcEngineConfig().apply {
                mContext = appContext.applicationContext
                mAppId = appId
                mEventHandler = eventHandler
                mChannelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION
            }
            val engine = RtcEngine.create(config)
            rtcEngine = engine

            engine.enableAudio()
            engine.enableAudioVolumeIndication(220, 3, true)
            engine.setDefaultAudioRoutetoSpeakerphone(speakerDefaultOn)
            engine.setEnableSpeakerphone(speakerDefaultOn)

            if (isVideo) {
                engine.enableVideo()
                engine.setVideoEncoderConfiguration(
                    VideoEncoderConfiguration(
                        VideoEncoderConfiguration.VD_640x480,
                        VideoEncoderConfiguration.FRAME_RATE.FRAME_RATE_FPS_15,
                        VideoEncoderConfiguration.STANDARD_BITRATE,
                        VideoEncoderConfiguration.ORIENTATION_MODE.ORIENTATION_MODE_ADAPTIVE
                    )
                )
                engine.startPreview()
            } else {
                engine.disableVideo()
            }

            val token = AgoraTokenGenerator.buildRtcToken(
                channelName = channelName,
                uid = localUid,
                expireSeconds = 3600
            )

            val options = ChannelMediaOptions().apply {
                channelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION
                clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                publishMicrophoneTrack = true
                publishCameraTrack = isVideo
                autoSubscribeAudio = true
                autoSubscribeVideo = isVideo
            }
            val result = engine.joinChannel(token, channelName, localUid, options)
            if (result != 0) {
                Log.e(TAG, "joinChannel returned error $result")
                _engineError.value = "Could not connect to Agora call channel ($result)"
                false
            } else {
                true
            }
        }.onFailure { err ->
            Log.e(TAG, "Failed to initialize Agora RtcEngine", err)
            _engineError.value = err.localizedMessage ?: "Failed to initialize call engine"
        }.getOrDefault(false)
    }

    fun attachLocalVideo(surfaceView: SurfaceView) {
        val engine = rtcEngine ?: return
        runCatching {
            engine.setupLocalVideo(
                VideoCanvas(surfaceView, VideoCanvas.RENDER_MODE_HIDDEN, 0)
            )
            engine.startPreview()
        }
    }

    fun attachRemoteVideo(surfaceView: SurfaceView, remoteUid: Int) {
        val engine = rtcEngine ?: return
        runCatching {
            engine.setupRemoteVideo(
                VideoCanvas(surfaceView, VideoCanvas.RENDER_MODE_HIDDEN, remoteUid)
            )
        }
    }

    fun setMuted(muted: Boolean) {
        runCatching { rtcEngine?.muteLocalAudioStream(muted) }
    }

    fun setSpeakerphoneEnabled(enabled: Boolean) {
        runCatching { rtcEngine?.setEnableSpeakerphone(enabled) }
    }

    fun setLocalVideoEnabled(enabled: Boolean) {
        val engine = rtcEngine ?: return
        runCatching {
            if (enabled) {
                engine.enableVideo()
                engine.muteLocalVideoStream(false)
                engine.startPreview()
            } else {
                engine.muteLocalVideoStream(true)
                engine.stopPreview()
            }
        }
    }

    fun switchCamera() {
        runCatching { rtcEngine?.switchCamera() }
    }

    fun destroy() {
        val engine = rtcEngine
        rtcEngine = null
        _joinedChannel.value = false
        _remoteUid.value = null
        _remoteVideoActive.value = false
        _remoteAudioMuted.value = false
        _localSpeaking.value = false
        _remoteSpeaking.value = false
        _remoteParticipants.value = emptyMap()
        if (engine != null) {
            runCatching { engine.stopPreview() }
            runCatching { engine.leaveChannel() }
            Thread {
                runCatching { RtcEngine.destroy() }
            }.start()
        }
    }
}
