package com.example.gamezone

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Low-latency procedural PCM sound synthesizer for Ludo Game Zone.
 * All clips are under 1 second with soft, pleasant volume and zero external assets.
 */
class LudoSoundEngine {
    private val sampleRate = 22_050
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    var soundEnabled: Boolean = true

    @Volatile
    private var unlocked: Boolean = false

    // Pre-synthesized crisp PCM buffers (<1s each)
    private val diceRollPcm: ShortArray by lazy { synthDiceRoll() }
    private val pawnMovePcm: ShortArray by lazy { synthPawnMove() }
    private val capturePcm: ShortArray by lazy { synthCapture() }
    private val homePcm: ShortArray by lazy { synthHomeReached() }
    private val bonusSixPcm: ShortArray by lazy { synthBonusSix() }
    private val winPcm: ShortArray by lazy { synthWinFanfare() }
    private val turnTickPcm: ShortArray by lazy { synthTurnTick() }
    private val inviteBeepPcm: ShortArray by lazy { synthInviteBeep() }

    /** Must be called on the user's Start/Join tap to warm up audio output immediately. */
    fun unlock() {
        if (unlocked) return
        unlocked = true
        executor.execute {
            runCatching {
                val tiny = ShortArray(256)
                playPcmNow(tiny)
            }
        }
    }

    fun playDiceRoll() = playAsync(diceRollPcm)
    fun playPawnMove() = playAsync(pawnMovePcm)
    fun playCapture() = playAsync(capturePcm)
    fun playHomeReached() = playAsync(homePcm)
    fun playBonusSix() = playAsync(bonusSixPcm)
    fun playWinFanfare() = playAsync(winPcm)
    fun playTurnTick() = playAsync(turnTickPcm)
    fun playInviteBeep() = playAsync(inviteBeepPcm)

    fun release() {
        runCatching { executor.shutdownNow() }
    }

    private fun playAsync(pcm: ShortArray) {
        if (!soundEnabled) return
        unlocked = true
        executor.execute {
            runCatching { playPcmNow(pcm) }
        }
    }

    private fun playPcmNow(samples: ShortArray) {
        val bufferBytes = samples.size * 2
        val minBytes = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(bufferBytes)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(minBytes)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        try {
            track.write(samples, 0, samples.size)
            track.play()
            val durationMs = ((samples.size * 1000L) / sampleRate) + 45L
            Thread.sleep(durationMs.coerceAtMost(1_000L))
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    /** "gorgor" wooden rattle dice shake (~430ms) */
    private fun synthDiceRoll(): ShortArray {
        val n = (sampleRate * 0.43f).toInt()
        val out = ShortArray(n)
        val hitTimes = listOf(0.0f, 0.065f, 0.13f, 0.19f, 0.26f, 0.34f)
        val rng = Random(42)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            var sample = 0.0
            for (hit in hitTimes) {
                val dt = t - hit
                if (dt >= 0f && dt < 0.055f) {
                    val env = exp(-dt * 85.0)
                    val tone = sin(2.0 * PI * (310.0 + (hit * 240.0)) * dt)
                    val noise = (rng.nextDouble() * 2.0 - 1.0) * 0.55
                    sample += (tone * 0.55 + noise * 0.45) * env
                }
            }
            out[i] = clampSample(sample * 0.34)
        }
        return out
    }

    /** Crisp short "tik" wooden pawn step (~75ms) */
    private fun synthPawnMove(): ShortArray {
        val n = (sampleRate * 0.075f).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val env = exp(-t * 62.0)
            val freq = 620.0 + 380.0 * exp(-t * 50.0)
            val s = sin(2.0 * PI * freq * t) * env
            out[i] = clampSample(s * 0.28)
        }
        return out
    }

    /** Punchy capture "pop + whoosh" (~290ms) */
    private fun synthCapture(): ShortArray {
        val n = (sampleRate * 0.29f).toInt()
        val out = ShortArray(n)
        val rng = Random(9)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val popEnv = exp(-t * 28.0)
            val pop = sin(2.0 * PI * (480.0 - 290.0 * (t / 0.29)) * t) * popEnv
            val whooshEnv = sin(PI * (t / 0.29).coerceIn(0.0, 1.0)) * 0.42
            val noise = (rng.nextDouble() * 2.0 - 1.0) * whooshEnv
            out[i] = clampSample((pop * 0.72 + noise * 0.45) * 0.38)
        }
        return out
    }

    /** Ascending warm 3-note chime when pawn reaches Home (~480ms) */
    private fun synthHomeReached(): ShortArray {
        val notes = listOf(523.25 to 0.0f, 659.25 to 0.11f, 783.99 to 0.22f)
        return synthChime(notes, 0.48f, 0.30)
    }

    /** Bright extra-turn "ding" on rolling 6 (~260ms) */
    private fun synthBonusSix(): ShortArray {
        val notes = listOf(880.0 to 0.0f, 1174.66 to 0.075f)
        return synthChime(notes, 0.26f, 0.28)
    }

    /** Celebratory victory fanfare (~820ms, under 1s) */
    private fun synthWinFanfare(): ShortArray {
        val notes = listOf(
            523.25 to 0.00f,
            659.25 to 0.13f,
            783.99 to 0.26f,
            1046.50 to 0.40f
        )
        return synthChime(notes, 0.82f, 0.34)
    }

    /** Soft subtle turn-change tick (~65ms) */
    private fun synthTurnTick(): ShortArray {
        val n = (sampleRate * 0.065f).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val env = exp(-t * 78.0)
            val s = sin(2.0 * PI * 440.0 * t) * env
            out[i] = clampSample(s * 0.18)
        }
        return out
    }

    /** Clean double-ping Ludo invite notification beep (~220ms) */
    private fun synthInviteBeep(): ShortArray {
        val notes = listOf(698.46 to 0.0f, 932.33 to 0.095f)
        return synthChime(notes, 0.22f, 0.26)
    }

    private fun synthChime(
        notes: List<Pair<Double, Float>>,
        totalSec: Float,
        volume: Double
    ): ShortArray {
        val n = (sampleRate * totalSec).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            var mix = 0.0
            for ((freq, start) in notes) {
                val dt = t - start
                if (dt >= 0f) {
                    val env = exp(-dt * 9.5) * (1.0 - exp(-dt * 240.0))
                    val fundamental = sin(2.0 * PI * freq * dt)
                    val overtone = sin(2.0 * PI * freq * 2.0 * dt) * 0.22
                    mix += (fundamental + overtone) * env
                }
            }
            out[i] = clampSample(mix * volume)
        }
        return out
    }

    private fun clampSample(v: Double): Short =
        (v.coerceIn(-0.98, 0.98) * Short.MAX_VALUE).toInt().toShort()
}
