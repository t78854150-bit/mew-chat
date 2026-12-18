package com.example.world

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.call.AgoraTokenGenerator
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.DataStreamConfig
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

private const val WORLD_SYNC_TAG = "WorldSyncEngine"

sealed interface WorldPacket {
    data class Hello(
        val senderAgoraUid: Int,
        val uid: String,
        val name: String,
        val avatarJson: String,
        val x: Float,
        val z: Float,
        val yaw: Float,
        val seatId: String?,
        val tableId: String?,
        val seatIndex: Int
    ) : WorldPacket

    data class Pos(
        val senderAgoraUid: Int,
        val uid: String,
        val x: Float,
        val z: Float,
        val yaw: Float,
        val moving: Boolean,
        val jumpOffset: Float,
        val seatId: String?,
        val tableId: String?,
        val seatIndex: Int
    ) : WorldPacket

    data class Chat(val uid: String, val text: String) : WorldPacket
    data class Emote(val uid: String, val emote: AvatarEmote) : WorldPacket
    data class Ball(val x: Float, val z: Float, val vx: Float, val vz: Float) : WorldPacket
    data class Star(val starId: Int, val collectedAtMs: Long) : WorldPacket
    data class LudoSync(val state: LudoGameState) : WorldPacket
    data class TicTacToeSync(val state: TicTacToeState) : WorldPacket
}

interface WorldSyncCallbacks {
    fun onConnectionChanged(connected: Boolean, error: String?)
    fun onRemoteUserJoined(agoraUid: Int)
    fun onRemoteUserLeft(agoraUid: Int)
    fun onPacketReceived(packet: WorldPacket)
    fun onSpeakingUsers(localSpeaking: Boolean, speakingAgoraUids: Set<Int>)
}

class WorldSyncEngine(
    private val appContext: Context,
    private val callbacks: WorldSyncCallbacks
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val engineLock = Any()
    private var rtcEngine: RtcEngine? = null
    @Volatile
    private var dataStreamId: Int = -1
    @Volatile
    private var isJoined = false
    @Volatile
    private var isDestroyed = false

    private val eventHandler = object : IRtcEngineEventHandler() {
        override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
            if (isDestroyed) return
            mainHandler.post {
                if (isDestroyed) return@post
                isJoined = true
                callbacks.onConnectionChanged(true, null)
            }
        }

        override fun onUserJoined(uid: Int, elapsed: Int) {
            if (isDestroyed) return
            mainHandler.post {
                if (!isDestroyed) callbacks.onRemoteUserJoined(uid)
            }
        }

        override fun onUserOffline(uid: Int, reason: Int) {
            if (isDestroyed) return
            mainHandler.post {
                if (!isDestroyed) callbacks.onRemoteUserLeft(uid)
            }
        }

        override fun onStreamMessage(uid: Int, streamId: Int, data: ByteArray?) {
            if (isDestroyed) return
            val raw = data?.toString(StandardCharsets.UTF_8) ?: return
            val packet = decodePacket(uid, raw) ?: return
            mainHandler.post {
                if (!isDestroyed) callbacks.onPacketReceived(packet)
            }
        }

        override fun onAudioVolumeIndication(speakers: Array<out AudioVolumeInfo>?, totalVolume: Int) {
            if (isDestroyed) return
            val list = speakers.orEmpty()
            val local = list.any { it.uid == 0 && it.volume > 18 }
            val remotes = list.filter { it.uid != 0 && it.volume > 18 }.map { it.uid }.toSet()
            mainHandler.post {
                if (!isDestroyed) callbacks.onSpeakingUsers(local, remotes)
            }
        }

        override fun onError(err: Int) {
            if (isDestroyed) return
            Log.w(WORLD_SYNC_TAG, "Agora world error=$err")
            val msg = when (err) {
                Constants.ERR_INVALID_APP_ID -> "Agora App ID missing — offline solo world active"
                Constants.ERR_INVALID_TOKEN, Constants.ERR_TOKEN_EXPIRED -> "World sync token check failed"
                else -> null
            }
            if (msg != null) {
                mainHandler.post {
                    if (!isDestroyed) callbacks.onConnectionChanged(false, msg)
                }
            }
        }
    }

    fun connect(worldId: String, localAgoraUid: Int): Boolean {
        isDestroyed = false
        val appId = AgoraTokenGenerator.resolvedAppId()
        if (appId.isBlank()) {
            mainHandler.post {
                if (!isDestroyed) {
                    callbacks.onConnectionChanged(false, "Solo Park Mode (Agora App ID not configured)")
                }
            }
            return false
        }
        val channel = sanitizeChannelName("mw_$worldId")
        rtcLifecycleExecutor.execute {
            val stale = synchronized(engineLock) {
                val prev = rtcEngine
                rtcEngine = null
                isJoined = false
                dataStreamId = -1
                prev
            }
            if (stale != null) {
                runCatching { stale.leaveChannel() }
                runCatching { RtcEngine.destroy() }
            }
            if (isDestroyed) return@execute

            runCatching {
                val config = RtcEngineConfig().apply {
                    mContext = appContext.applicationContext
                    mAppId = appId
                    mEventHandler = eventHandler
                    mChannelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION
                }
                val engine = RtcEngine.create(config)
                if (isDestroyed) {
                    runCatching { engine.leaveChannel() }
                    runCatching { RtcEngine.destroy() }
                    return@execute
                }
                synchronized(engineLock) {
                    rtcEngine = engine
                }

                engine.enableAudio()
                engine.disableVideo()
                engine.enableAudioVolumeIndication(260, 3, true)
                engine.setDefaultAudioRoutetoSpeakerphone(true)
                engine.setEnableSpeakerphone(true)
                // Start with mic muted until user enables World Voice Chat
                engine.muteLocalAudioStream(true)

                val dsConfig = DataStreamConfig().apply {
                    syncWithAudio = false
                    ordered = true
                }
                dataStreamId = engine.createDataStream(dsConfig)

                val token = AgoraTokenGenerator.buildRtcToken(
                    channelName = channel,
                    uid = localAgoraUid,
                    expireSeconds = 7200
                )
                val options = ChannelMediaOptions().apply {
                    channelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION
                    clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                    publishMicrophoneTrack = true
                    publishCameraTrack = false
                    autoSubscribeAudio = true
                    autoSubscribeVideo = false
                }
                val res = engine.joinChannel(token, channel, localAgoraUid, options)
                if (res != 0 && !isDestroyed) {
                    mainHandler.post {
                        if (!isDestroyed) {
                            callbacks.onConnectionChanged(false, "Multiplayer offline ($res) — solo mode active")
                        }
                    }
                }
            }.onFailure { err ->
                Log.w(WORLD_SYNC_TAG, "Failed to start world sync", err)
                if (!isDestroyed) {
                    mainHandler.post {
                        if (!isDestroyed) callbacks.onConnectionChanged(false, "Solo mode active")
                    }
                }
            }
        }
        return true
    }

    fun setVoiceEnabled(enabled: Boolean) {
        if (isDestroyed) return
        val engine = synchronized(engineLock) { rtcEngine } ?: return
        runCatching {
            engine.muteLocalAudioStream(!enabled)
        }
    }

    fun sendHello(
        uid: String,
        name: String,
        avatarJson: String,
        x: Float,
        z: Float,
        yaw: Float,
        seatId: String?,
        tableId: String?,
        seatIndex: Int
    ) {
        val json = JSONObject().apply {
            put("t", "hi")
            put("u", uid)
            put("n", name.take(24))
            put("av", avatarJson.take(512))
            put("x", round2(x))
            put("z", round2(z))
            put("y", round1(yaw))
            if (!seatId.isNullOrBlank()) put("s", seatId)
            if (!tableId.isNullOrBlank()) put("tb", tableId)
            if (seatIndex >= 0) put("si", seatIndex)
        }.toString()
        sendRaw(json)
    }

    fun sendPosition(
        uid: String,
        x: Float,
        z: Float,
        yaw: Float,
        moving: Boolean,
        jumpOffset: Float,
        seatId: String?,
        tableId: String?,
        seatIndex: Int
    ) {
        val json = JSONObject().apply {
            put("t", "p")
            put("u", uid)
            put("x", round2(x))
            put("z", round2(z))
            put("y", round1(yaw))
            put("m", if (moving) 1 else 0)
            if (jumpOffset > 0.02f) put("j", round2(jumpOffset))
            if (!seatId.isNullOrBlank()) put("s", seatId)
            if (!tableId.isNullOrBlank()) put("tb", tableId)
            if (seatIndex >= 0) put("si", seatIndex)
        }.toString()
        sendRaw(json)
    }

    fun sendChatBubble(uid: String, text: String) {
        val clean = text.trim().take(120)
        if (clean.isBlank()) return
        val json = JSONObject().apply {
            put("t", "c")
            put("u", uid)
            put("m", clean)
        }.toString()
        sendRaw(json)
    }

    fun sendEmote(uid: String, emote: AvatarEmote) {
        val json = JSONObject().apply {
            put("t", "e")
            put("u", uid)
            put("e", emote.ordinal)
        }.toString()
        sendRaw(json)
    }

    fun sendBallKick(x: Float, z: Float, vx: Float, vz: Float) {
        val json = JSONObject().apply {
            put("t", "b")
            put("x", round2(x))
            put("z", round2(z))
            put("vx", round2(vx))
            put("vz", round2(vz))
        }.toString()
        sendRaw(json)
    }

    fun sendStarCollected(starId: Int, collectedAtMs: Long) {
        val json = JSONObject().apply {
            put("t", "st")
            put("id", starId)
            put("at", collectedAtMs)
        }.toString()
        sendRaw(json)
    }

    fun sendLudoState(state: LudoGameState) {
        val json = JSONObject().apply {
            put("t", "lg")
            put("g", state.toJson())
        }.toString()
        sendRaw(json)
    }

    fun sendTicTacToeState(state: TicTacToeState) {
        val json = JSONObject().apply {
            put("t", "tg")
            put("g", state.toJson())
        }.toString()
        sendRaw(json)
    }

    private fun sendRaw(payload: String) {
        if (isDestroyed || !isJoined) return
        val streamId = dataStreamId
        if (streamId < 0) return
        val engine = synchronized(engineLock) { rtcEngine } ?: return
        val bytes = payload.toByteArray(StandardCharsets.UTF_8)
        if (bytes.size > 980) return
        runCatching {
            engine.sendStreamMessage(streamId, bytes)
        }
    }

    private fun decodePacket(senderAgoraUid: Int, raw: String): WorldPacket? {
        return runCatching {
            val obj = JSONObject(raw)
            when (obj.optString("t")) {
                "hi" -> WorldPacket.Hello(
                    senderAgoraUid = senderAgoraUid,
                    uid = obj.optString("u"),
                    name = obj.optString("n", "Friend"),
                    avatarJson = obj.optString("av"),
                    x = obj.optDouble("x", 0.0).toFloat(),
                    z = obj.optDouble("z", 5.5).toFloat(),
                    yaw = obj.optDouble("y", 180.0).toFloat(),
                    seatId = obj.optString("s").ifBlank { null },
                    tableId = obj.optString("tb").ifBlank { null },
                    seatIndex = obj.optInt("si", -1)
                )
                "p" -> WorldPacket.Pos(
                    senderAgoraUid = senderAgoraUid,
                    uid = obj.optString("u"),
                    x = obj.optDouble("x", 0.0).toFloat(),
                    z = obj.optDouble("z", 5.5).toFloat(),
                    yaw = obj.optDouble("y", 180.0).toFloat(),
                    moving = obj.optInt("m", 0) == 1,
                    jumpOffset = obj.optDouble("j", 0.0).toFloat(),
                    seatId = obj.optString("s").ifBlank { null },
                    tableId = obj.optString("tb").ifBlank { null },
                    seatIndex = obj.optInt("si", -1)
                )
                "c" -> WorldPacket.Chat(
                    uid = obj.optString("u"),
                    text = obj.optString("m")
                )
                "e" -> WorldPacket.Emote(
                    uid = obj.optString("u"),
                    emote = AvatarEmote.entries.getOrElse(obj.optInt("e", 0)) { AvatarEmote.NONE }
                )
                "b" -> WorldPacket.Ball(
                    x = obj.optDouble("x", 4.0).toFloat(),
                    z = obj.optDouble("z", 2.8).toFloat(),
                    vx = obj.optDouble("vx", 0.0).toFloat(),
                    vz = obj.optDouble("vz", 0.0).toFloat()
                )
                "st" -> WorldPacket.Star(
                    starId = obj.optInt("id", -1),
                    collectedAtMs = obj.optLong("at", System.currentTimeMillis())
                )
                "lg" -> LudoGameState.fromJson(obj.optString("g"))?.let { WorldPacket.LudoSync(it) }
                "tg" -> TicTacToeState.fromJson(obj.optString("g"))?.let { WorldPacket.TicTacToeSync(it) }
                else -> null
            }
        }.getOrNull()
    }

    private fun sanitizeChannelName(raw: String): String {
        val clean = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        return clean.take(64).ifBlank { "mw_plaza_main" }
    }

    private fun round1(v: Float): Double = ((v * 10f).toInt() / 10.0)
    private fun round2(v: Float): Double = ((v * 100f).toInt() / 100.0)

    fun destroy() {
        isDestroyed = true
        isJoined = false
        dataStreamId = -1
        mainHandler.removeCallbacksAndMessages(null)
        val engine = synchronized(engineLock) {
            val prev = rtcEngine
            rtcEngine = null
            prev
        }
        if (engine != null) {
            rtcLifecycleExecutor.execute {
                runCatching { engine.leaveChannel() }
                runCatching { RtcEngine.destroy() }
            }
        }
    }

    companion object {
        private val rtcLifecycleExecutor = Executors.newSingleThreadExecutor()
    }
}
