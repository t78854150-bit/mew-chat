package com.example.gamezone.fps

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Low-latency procedural PCM sound synthesizer for Strike Zone 3D FPS.
 * All sounds are punchy, under 1 second, and balanced for comfortable mobile volume.
 */
class FpsSoundEngine {
    private val sampleRate = 22_050
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    var soundEnabled: Boolean = true

    private val riflePcm by lazy { synthRifleShot() }
    private val shotgunPcm by lazy { synthShotgunBoom() }
    private val sniperPcm by lazy { synthSniperCrack() }
    private val reloadPcm by lazy { synthReloadClick() }
    private val hitMarkerPcm by lazy { synthHitMarker() }
    private val headshotPcm by lazy { synthHeadshotDing() }
    private val killPcm by lazy { synthKillChime() }
    private val footstepPcm by lazy { synthFootstep() }
    private val victoryPcm by lazy { synthVictoryFanfare() }
    private val explosionPcm by lazy { synthExplosion() }
    private val pickupPcm by lazy { synthPickupChime() }
    private val uavPcm by lazy { synthUavPing() }
    private val smgPcm by lazy { synthSmgShot() }
    private val pistolPcm by lazy { synthPistolShot() }
    private val knifePcm by lazy { synthKnifeSwing() }
    private val tierUpPcm by lazy { synthTierUp() }
    private val silencedPcm by lazy { synthSilencedShot() }
    private val flagPickupPcm by lazy { synthFlagPickup() }
    private val flagCapturePcm by lazy { synthFlagCapture() }
    private val flagReturnPcm by lazy { synthFlagReturn() }

    fun unlock() {
        executor.execute {
            runCatching { playNow(ShortArray(256)) }
        }
    }

    fun playWeaponShot(weapon: FpsWeapon, silenced: Boolean = false) {
        if (silenced && !weapon.isMelee) {
            playAsync(silencedPcm)
            return
        }
        when (weapon) {
            FpsWeapon.RIFLE -> playAsync(riflePcm)
            FpsWeapon.SHOTGUN -> playAsync(shotgunPcm)
            FpsWeapon.SNIPER -> playAsync(sniperPcm)
            FpsWeapon.SMG -> playAsync(smgPcm)
            FpsWeapon.PISTOL -> playAsync(pistolPcm)
            FpsWeapon.KNIFE -> playAsync(knifePcm)
        }
    }

    fun playReload() = playAsync(reloadPcm)
    fun playHitMarker(headshot: Boolean) = playAsync(if (headshot) headshotPcm else hitMarkerPcm)
    fun playKill() = playAsync(killPcm)
    fun playFootstep() = playAsync(footstepPcm)
    fun playVictory() = playAsync(victoryPcm)
    fun playExplosion() = playAsync(explosionPcm)
    fun playPickup() = playAsync(pickupPcm)
    fun playUavOnline() = playAsync(uavPcm)
    fun playTierUp() = playAsync(tierUpPcm)
    fun playFlagPickup() = playAsync(flagPickupPcm)
    fun playFlagCapture() = playAsync(flagCapturePcm)
    fun playFlagReturn() = playAsync(flagReturnPcm)

    fun release() {
        runCatching { executor.shutdownNow() }
    }

    private fun playAsync(pcm: ShortArray) {
        if (!soundEnabled) return
        executor.execute { runCatching { playNow(pcm) } }
    }

    private fun playNow(samples: ShortArray) {
        val bytes = samples.size * 2
        val minBytes = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(bytes)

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
            val ms = ((samples.size * 1000L) / sampleRate) + 30L
            Thread.sleep(ms.coerceAtMost(950L))
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun synthRifleShot(): ShortArray {
        val n = (sampleRate * 0.14f).toInt()
        val out = ShortArray(n)
        val rng = Random(11)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val noiseEnv = exp(-t * 38.0)
            val thump = sin(2.0 * PI * (180.0 - 110.0 * (t / 0.14)) * t) * exp(-t * 32.0)
            val crack = (rng.nextDouble() * 2.0 - 1.0) * noiseEnv
            out[i] = clamp((crack * 0.65 + thump * 0.55) * 0.36)
        }
        return out
    }

    private fun synthShotgunBoom(): ShortArray {
        val n = (sampleRate * 0.28f).toInt()
        val out = ShortArray(n)
        val rng = Random(22)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val noiseEnv = exp(-t * 16.0)
            val bass = sin(2.0 * PI * (115.0 - 65.0 * (t / 0.28)) * t) * exp(-t * 14.0)
            val blast = (rng.nextDouble() * 2.0 - 1.0) * noiseEnv
            out[i] = clamp((blast * 0.72 + bass * 0.68) * 0.40)
        }
        return out
    }

    private fun synthSniperCrack(): ShortArray {
        val n = (sampleRate * 0.34f).toInt()
        val out = ShortArray(n)
        val rng = Random(33)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val snap = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 24.0)
            val echo = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 8.5) * 0.35
            val punch = sin(2.0 * PI * (150.0 - 95.0 * (t / 0.34)) * t) * exp(-t * 19.0)
            out[i] = clamp((snap * 0.72 + punch * 0.62 + echo) * 0.42)
        }
        return out
    }

    private fun synthReloadClick(): ShortArray {
        val n = (sampleRate * 0.24f).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            var s = 0.0
            listOf(0.0f to 1120.0, 0.12f to 1480.0).forEach { (start, freq) ->
                val dt = t - start
                if (dt >= 0f && dt < 0.07f) {
                    s += sin(2.0 * PI * freq * dt) * exp(-dt * 85.0)
                }
            }
            out[i] = clamp(s * 0.24)
        }
        return out
    }

    private fun synthHitMarker(): ShortArray {
        val n = (sampleRate * 0.055f).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val s = sin(2.0 * PI * 1950.0 * t) * exp(-t * 95.0)
            out[i] = clamp(s * 0.26)
        }
        return out
    }

    private fun synthHeadshotDing(): ShortArray {
        val n = (sampleRate * 0.18f).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val s = (sin(2.0 * PI * 1680.0 * t) + 0.5 * sin(2.0 * PI * 2520.0 * t)) * exp(-t * 28.0)
            out[i] = clamp(s * 0.30)
        }
        return out
    }

    private fun synthKillChime(): ShortArray =
        synthChime(listOf(659.25 to 0.0f, 987.77 to 0.09f), 0.26f, 0.28)

    private fun synthFootstep(): ShortArray {
        val n = (sampleRate * 0.06f).toInt()
        val out = ShortArray(n)
        val rng = Random(44)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val s = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 72.0)
            out[i] = clamp(s * 0.12)
        }
        return out
    }

    private fun synthVictoryFanfare(): ShortArray =
        synthChime(listOf(523.25 to 0f, 659.25 to 0.12f, 783.99 to 0.24f, 1046.5 to 0.38f), 0.80f, 0.32)

    // Deep punchy frag grenade detonation (~580ms)
    private fun synthExplosion(): ShortArray {
        val n = (sampleRate * 0.58f).toInt()
        val out = ShortArray(n)
        val rng = Random(77)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val rumble = sin(2.0 * PI * (82.0 - 44.0 * (t / 0.58)) * t) * exp(-t * 5.2)
            val blast = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 6.8)
            out[i] = clamp((rumble * 0.82 + blast * 0.70) * 0.45)
        }
        return out
    }

    // Bright pickup confirmation chime (~240ms)
    private fun synthPickupChime(): ShortArray =
        synthChime(listOf(587.33 to 0f, 880.0 to 0.08f), 0.24f, 0.25)

    // High-tech UAV radar activation double-ping (~380ms)
    private fun synthUavPing(): ShortArray =
        synthChime(listOf(1046.5 to 0f, 1318.5 to 0.11f, 1567.98 to 0.22f), 0.38f, 0.28)

    // Snappy high-cyclic SMG pop (~95ms)
    private fun synthSmgShot(): ShortArray {
        val n = (sampleRate * 0.095f).toInt()
        val out = ShortArray(n)
        val rng = Random(55)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val noise = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 54.0)
            val pop = sin(2.0 * PI * (240.0 - 140.0 * (t / 0.095)) * t) * exp(-t * 46.0)
            out[i] = clamp((noise * 0.62 + pop * 0.50) * 0.32)
        }
        return out
    }

    // Crisp suppressed tactical pistol snap (~115ms)
    private fun synthPistolShot(): ShortArray {
        val n = (sampleRate * 0.115f).toInt()
        val out = ShortArray(n)
        val rng = Random(66)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val snap = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 48.0)
            val body = sin(2.0 * PI * (210.0 - 120.0 * (t / 0.115)) * t) * exp(-t * 38.0)
            out[i] = clamp((snap * 0.55 + body * 0.58) * 0.33)
        }
        return out
    }

    // Quick metallic knife whoosh (~150ms)
    private fun synthKnifeSwing(): ShortArray {
        val n = (sampleRate * 0.15f).toInt()
        val out = ShortArray(n)
        val rng = Random(88)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val env = sin(PI * (t / 0.15f)).coerceAtLeast(0.0)
            val whoosh = (rng.nextDouble() * 2.0 - 1.0) * env
            val glint = sin(2.0 * PI * (680.0 + 1100.0 * (t / 0.15f)) * t) * env * 0.25
            out[i] = clamp((whoosh * 0.55 + glint) * 0.28)
        }
        return out
    }

    // Bright Gun Game weapon promotion chime (~300ms)
    private fun synthTierUp(): ShortArray =
        synthChime(listOf(587.33 to 0f, 880.0 to 0.08f, 1174.66 to 0.16f), 0.30f, 0.28)

    // Muffled suppressed puff for weapons equipped with the Silencer attachment (~85ms)
    private fun synthSilencedShot(): ShortArray {
        val n = (sampleRate * 0.085f).toInt()
        val out = ShortArray(n)
        val rng = Random(99)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            val puff = (rng.nextDouble() * 2.0 - 1.0) * exp(-t * 62.0)
            val tick = sin(2.0 * PI * (150.0 - 80.0 * (t / 0.085)) * t) * exp(-t * 58.0)
            out[i] = clamp((puff * 0.45 + tick * 0.42) * 0.22)
        }
        return out
    }

    // Crisp rising flag grab alert (~260ms)
    private fun synthFlagPickup(): ShortArray =
        synthChime(listOf(523.25 to 0f, 783.99 to 0.09f), 0.26f, 0.28)

    // Celebratory team capture fanfare (~480ms)
    private fun synthFlagCapture(): ShortArray =
        synthChime(listOf(523.25 to 0f, 659.25 to 0.09f, 783.99 to 0.18f, 1046.5 to 0.27f), 0.48f, 0.30)

    // Soft reassuring flag return chime (~220ms)
    private fun synthFlagReturn(): ShortArray =
        synthChime(listOf(659.25 to 0f, 523.25 to 0.08f), 0.22f, 0.24)

    private fun synthChime(notes: List<Pair<Double, Float>>, totalSec: Float, vol: Double): ShortArray {
        val n = (sampleRate * totalSec).toInt()
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / sampleRate
            var mix = 0.0
            for ((f, start) in notes) {
                val dt = t - start
                if (dt >= 0f) {
                    mix += sin(2.0 * PI * f * dt) * exp(-dt * 11.0) * (1.0 - exp(-dt * 240.0))
                }
            }
            out[i] = clamp(mix * vol)
        }
        return out
    }

    private fun clamp(v: Double): Short =
        (v.coerceIn(-0.98, 0.98) * Short.MAX_VALUE).toInt().toShort()
}
