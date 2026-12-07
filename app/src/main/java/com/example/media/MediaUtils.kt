package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
    suspend fun compressUriToBase64(
        context: Context,
        uri: Uri,
        maxDimension: Int = 960,
        maxBytes: Int = 420_000
    ): String? = withContext(Dispatchers.IO) {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDimension * 2 || bounds.outHeight / sampleSize > maxDimension * 2) {
            sampleSize *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            rawBytes,
            0,
            rawBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sampleSize }
        ) ?: return@withContext null

        val ratio = minOf(1f, maxDimension.toFloat() / maxOf(decoded.width, decoded.height))
        val scaled = if (ratio < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * ratio).toInt().coerceAtLeast(1),
                (decoded.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else decoded

        var quality = 80
        var outBytes: ByteArray
        do {
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            outBytes = baos.toByteArray()
            quality -= 10
        } while (outBytes.size > maxBytes && quality >= 30)

        if (scaled !== decoded) decoded.recycle()
        scaled.recycle()
        Base64.encodeToString(outBytes, Base64.NO_WRAP)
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
    private var startMs: Long = 0L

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
            startMs = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            stopAndDiscard()
            false
        }
    }

    fun stopAndEncode(): Pair<String, Long>? {
        val r = recorder ?: return null
        val file = outputFile
        val duration = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
        recorder = null
        outputFile = null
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
    }
}

class VoiceNotePlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    private var currentId: String? = null
    private var tempFile: File? = null

    fun isPlaying(messageId: String): Boolean = currentId == messageId && player?.isPlaying == true

    fun toggle(
        messageId: String,
        base64Audio: String,
        onStateChange: (playingId: String?) -> Unit
    ) {
        if (currentId == messageId && player?.isPlaying == true) {
            stop()
            onStateChange(null)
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
