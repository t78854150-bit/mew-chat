package com.example.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.sin

class ChatSoundPlayer(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    private var lastPartnerTypingSoundMs: Long = 0L

    @Volatile
    private var lastKeyTapSoundMs: Long = 0L

    private val sentPcm: ShortArray by lazy {
        // Silky upward two-step bubble pop (540Hz -> 860Hz)
        synthesizeSweep(
            durationMs = 78,
            startHz = 540.0,
            endHz = 860.0,
            volume = 0.24
        )
    }

    private val receivedPcm: ShortArray by lazy {
        // Warm pleasant two-note chime (660Hz then 990Hz)
        val first = synthesizeTone(durationMs = 68, freqHz = 660.0, overtoneHz = 1320.0, volume = 0.24)
        val second = synthesizeTone(durationMs = 105, freqHz = 988.0, overtoneHz = 1976.0, volume = 0.22)
        first + second
    }

    private val partnerTypingPcm: ShortArray by lazy {
        // Gentle marimba/bubble pulse when friend starts typing
        synthesizeSweep(
            durationMs = 52,
            startHz = 420.0,
            endHz = 560.0,
            volume = 0.16
        )
    }

    private val keyTapPcm: ShortArray by lazy {
        // Ultra-soft droplet key tap while typing
        synthesizeSweep(
            durationMs = 20,
            startHz = 320.0,
            endHz = 230.0,
            volume = 0.12
        )
    }

    fun playSent() {
        playAsync(sentPcm)
    }

    fun playReceived() {
        playAsync(receivedPcm)
    }

    fun playPartnerTyping() {
        val now = System.currentTimeMillis()
        if (now - lastPartnerTypingSoundMs < 2400L) return
        lastPartnerTypingSoundMs = now
        playAsync(partnerTypingPcm)
    }

    fun playTypingTick() {
        val now = System.currentTimeMillis()
        if (now - lastKeyTapSoundMs < 55L) return
        lastKeyTapSoundMs = now
        playAsync(keyTapPcm)
    }

    private fun isDeviceSilent(): Boolean {
        return try {
            audioManager?.ringerMode == AudioManager.RINGER_MODE_SILENT
        } catch (_: Exception) {
            false
        }
    }

    private fun playAsync(pcm: ShortArray) {
        if (isDeviceSilent()) return
        executor.execute {
            var track: AudioTrack? = null
            try {
                val byteCount = pcm.size * 2
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(byteCount)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                val sleepMs = (pcm.size * 1000L / SAMPLE_RATE) + 35L
                Thread.sleep(sleepMs)
            } catch (_: Exception) {
                // Best-effort non-blocking UI feedback
            } finally {
                try {
                    track?.stop()
                } catch (_: Exception) {
                }
                try {
                    track?.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun release() {
        executor.shutdownNow()
    }

    private fun synthesizeSweep(
        durationMs: Int,
        startHz: Double,
        endHz: Double,
        volume: Double
    ): ShortArray {
        val count = (SAMPLE_RATE * durationMs / 1000).coerceAtLeast(1)
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = startHz + (endHz - startHz) * t
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = smoothEnvelope(t)
            val sample = sin(phase) * env * volume
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun synthesizeTone(
        durationMs: Int,
        freqHz: Double,
        overtoneHz: Double,
        volume: Double
    ): ShortArray {
        val count = (SAMPLE_RATE * durationMs / 1000).coerceAtLeast(1)
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val timeSec = i.toDouble() / SAMPLE_RATE
            val env = smoothEnvelope(t)
            val fundamental = sin(2.0 * PI * freqHz * timeSec)
            val overtone = 0.22 * sin(2.0 * PI * overtoneHz * timeSec)
            val sample = (fundamental + overtone) * env * volume
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun smoothEnvelope(t: Double): Double {
        val attack = (t / 0.12).coerceIn(0.0, 1.0)
        val decay = ((1.0 - t) / 0.88).coerceIn(0.0, 1.0)
        return attack * decay * decay
    }

    companion object {
        private const val SAMPLE_RATE = 24_000
    }
}
