package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

object MediaUtils {

    suspend fun loadEditableBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int = 1800
    ): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = true
                    val maxSide = maxOf(info.size.width, info.size.height)
                    if (maxSide > maxDimension && maxSide > 0) {
                        val scale = maxDimension.toFloat() / maxSide
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
                var sampleSize = 1
                while (bounds.outWidth / sampleSize > maxDimension * 2 ||
                    bounds.outHeight / sampleSize > maxDimension * 2
                ) {
                    sampleSize *= 2
                }
                BitmapFactory.decodeByteArray(
                    rawBytes,
                    0,
                    rawBytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sampleSize }
                )
            } ?: return@withContext null

            val ratio = minOf(1f, maxDimension.toFloat() / maxOf(rawBitmap.width, rawBitmap.height))
            if (ratio < 1f) {
                val scaled = Bitmap.createScaledBitmap(
                    rawBitmap,
                    (rawBitmap.width * ratio).toInt().coerceAtLeast(1),
                    (rawBitmap.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== rawBitmap) rawBitmap.recycle()
                scaled
            } else {
                rawBitmap
            }
        } catch (_: Exception) {
            null
        }
    }

    fun rotateBitmap90(bitmap: Bitmap): Bitmap {
        val matrix = Matrix().apply { postRotate(90f) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    fun cropBitmapNormalized(
        bitmap: Bitmap,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ): Bitmap {
        val l = (leftFrac.coerceIn(0f, 0.95f) * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
        val t = (topFrac.coerceIn(0f, 0.95f) * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
        val r = (rightFrac.coerceIn(0.05f, 1f) * bitmap.width).toInt().coerceIn(l + 1, bitmap.width)
        val b = (bottomFrac.coerceIn(0.05f, 1f) * bitmap.height).toInt().coerceIn(t + 1, bitmap.height)
        return Bitmap.createBitmap(bitmap, l, t, (r - l).coerceAtLeast(1), (b - t).coerceAtLeast(1))
    }

    suspend fun compressBitmapToBase64(
        bitmap: Bitmap,
        maxDimension: Int = 960,
        maxBytes: Int = 240_000,
        startQuality: Int = 82
    ): String = withContext(Dispatchers.Default) {
        val ratio = minOf(1f, maxDimension.toFloat() / maxOf(bitmap.width, bitmap.height))
        val scaled = if (ratio < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else bitmap

        var quality = startQuality
        var outBytes: ByteArray
        do {
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            outBytes = baos.toByteArray()
            quality -= 8
        } while (outBytes.size > maxBytes && quality >= 30)

        if (scaled !== bitmap) scaled.recycle()
        Base64.encodeToString(outBytes, Base64.NO_WRAP)
    }

    suspend fun compressUriToBase64(
        context: Context,
        uri: Uri,
        maxDimension: Int = 960,
        maxBytes: Int = 420_000
    ): String? {
        val bmp = loadEditableBitmap(context, uri, maxDimension) ?: return null
        val encoded = compressBitmapToBase64(bmp, maxDimension, maxBytes)
        bmp.recycle()
        return encoded
    }

    fun decodeBase64Bitmap(base64: String): Bitmap? = try {
        if (base64.isBlank()) null
        else {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    } catch (_: Exception) {
        null
    }

    suspend fun saveBase64ImageToGallery(context: Context, base64: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                val filename = "mew_chat_${System.currentTimeMillis()}.jpg"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MewChat")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext false
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return@withContext false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                true
            } catch (_: Exception) {
                false
            }
        }
}

class VoiceNoteRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var segmentStartMs: Long = 0L
    private var accumulatedMs: Long = 0L
    private var paused: Boolean = false

    fun start(): Boolean {
        stopAndDiscard()
        return try {
            val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            r.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(24_000)
                setAudioSamplingRate(16_000)
                setMaxDuration(120_000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = r
            outputFile = file
            accumulatedMs = 0L
            segmentStartMs = System.currentTimeMillis()
            paused = false
            true
        } catch (_: Exception) {
            stopAndDiscard()
            false
        }
    }

    fun pause(): Boolean {
        val r = recorder ?: return false
        if (paused) return true
        return try {
            r.pause()
            accumulatedMs += (System.currentTimeMillis() - segmentStartMs).coerceAtLeast(0L)
            paused = true
            true
        } catch (_: Exception) {
            false
        }
    }

    fun resume(): Boolean {
        val r = recorder ?: return false
        if (!paused) return true
        return try {
            r.resume()
            segmentStartMs = System.currentTimeMillis()
            paused = false
            true
        } catch (_: Exception) {
            false
        }
    }

    fun isPaused(): Boolean = paused

    fun currentElapsedMs(): Long {
        if (recorder == null) return 0L
        return if (paused) {
            accumulatedMs
        } else {
            accumulatedMs + (System.currentTimeMillis() - segmentStartMs).coerceAtLeast(0L)
        }
    }

    fun getNormalizedAmplitude(): Float {
        if (recorder == null || paused) return 0.14f
        val maxAmp = try {
            recorder?.maxAmplitude ?: 0
        } catch (_: Exception) {
            0
        }
        return ((maxAmp / 18_000f).coerceIn(0f, 1f) * 0.85f + 0.15f).coerceIn(0.15f, 1f)
    }

    fun stopAndEncode(): Pair<String, Long>? {
        val r = recorder ?: return null
        val file = outputFile
        val duration = currentElapsedMs().coerceAtLeast(0L)
        recorder = null
        outputFile = null
        accumulatedMs = 0L
        paused = false
        return try {
            r.stop()
            r.release()
            if (file != null && file.exists() && file.length() > 1000L && file.length() <= 480_000L) {
                val b64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                file.delete()
                b64 to duration
            } else {
                file?.delete()
                null
            }
        } catch (_: Exception) {
            try { r.release() } catch (_: Exception) {}
            file?.delete()
            null
        }
    }

    fun stopAndDiscard() {
        try {
            recorder?.stop()
        } catch (_: Exception) {}
        try {
            recorder?.release()
        } catch (_: Exception) {}
        recorder = null
        outputFile?.delete()
        outputFile = null
        accumulatedMs = 0L
        segmentStartMs = 0L
        paused = false
    }
}

class VoiceNotePlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    private var currentId: String? = null
    private var tempFile: File? = null
    private var playbackSpeed: Float = 1f

    fun activeMessageId(): String? = currentId

    fun isPlaying(messageId: String): Boolean = currentId == messageId && player?.isPlaying == true

    fun currentPositionMs(): Int = try {
        player?.currentPosition ?: 0
    } catch (_: Exception) {
        0
    }

    fun currentDurationMs(): Int = try {
        player?.duration ?: 0
    } catch (_: Exception) {
        0
    }

    fun currentSpeed(): Float = playbackSpeed

    fun cycleSpeed(): Float {
        playbackSpeed = when (playbackSpeed) {
            1f -> 1.5f
            1.5f -> 2f
            else -> 1f
        }
        applySpeed()
        return playbackSpeed
    }

    private fun applySpeed() {
        val mp = player ?: return
        try {
            if (mp.isPlaying) {
                mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed)
            }
        } catch (_: Exception) {
        }
    }

    fun seekToFraction(messageId: String, fraction: Float) {
        if (currentId != messageId) return
        val mp = player ?: return
        try {
            val dur = mp.duration
            if (dur > 0) {
                val target = (dur * fraction.coerceIn(0f, 1f)).toInt()
                mp.seekTo(target)
            }
        } catch (_: Exception) {
        }
    }

    fun toggle(
        messageId: String,
        base64Audio: String,
        onStateChange: (playingId: String?) -> Unit
    ) {
        if (currentId == messageId && player != null) {
            val mp = player!!
            if (mp.isPlaying) {
                try {
                    mp.pause()
                } catch (_: Exception) {}
                onStateChange(null)
            } else {
                try {
                    mp.start()
                    applySpeed()
                    onStateChange(messageId)
                } catch (_: Exception) {
                    stop()
                    onStateChange(null)
                }
            }
            return
        }
        stop()
        try {
            val bytes = Base64.decode(base64Audio, Base64.DEFAULT)
            val file = File(context.cacheDir, "play_$messageId.m4a")
            FileOutputStream(file).use { it.write(bytes) }
            tempFile = file
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    stop()
                    onStateChange(null)
                }
                start()
            }
            player = mp
            currentId = messageId
            applySpeed()
            onStateChange(messageId)
        } catch (_: Exception) {
            stop()
            onStateChange(null)
        }
    }

    fun stop() {
        try { player?.stop() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
        player = null
        currentId = null
        tempFile?.delete()
        tempFile = null
    }
}
