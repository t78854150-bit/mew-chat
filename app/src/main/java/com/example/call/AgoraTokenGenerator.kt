package com.example.call

import android.util.Base64
import com.example.BuildConfig
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.TreeMap
import java.util.zip.Deflater
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Generates Agora AccessToken2 ("007") RTC tokens from BuildConfig secrets injected via `.env` / Secrets Panel.
 * Note: Client-side token generation is intended only for prototyping/direct builds where no separate
 * backend token server is deployed; for large-scale production, mint tokens on a backend server.
 */
object AgoraTokenGenerator {

    private const val VERSION = "007"
    private const val SERVICE_TYPE_RTC: Short = 1
    private const val PRIVILEGE_JOIN_CHANNEL: Short = 1
    private const val PRIVILEGE_PUBLISH_AUDIO_STREAM: Short = 2
    private const val PRIVILEGE_PUBLISH_VIDEO_STREAM: Short = 3
    private const val PRIVILEGE_PUBLISH_DATA_STREAM: Short = 4

    private val random = SecureRandom()

    fun resolvedAppId(): String =
        BuildConfig.AGORA_APP_ID.trim().takeUnless {
            it.isBlank() || it == "AGORA_APP_ID_DEFAULT_VALUE"
        }.orEmpty()

    private fun resolvedAppCertificate(): String =
        BuildConfig.AGORA_APP_CERTIFICATE.trim().takeUnless {
            it.isBlank() || it == "AGORA_APP_CERTIFICATE_DEFAULT_VALUE"
        }.orEmpty()

    fun isConfigured(): Boolean = resolvedAppId().isNotBlank()

    /**
     * Converts a Firebase UID string into a stable non-zero positive 31-bit integer UID for Agora RTC.
     */
    fun uidToAgoraInt(firebaseUid: String): Int {
        var h = 2166136261.toInt()
        for (ch in firebaseUid) {
            h = (h xor ch.code) * 16777619
        }
        val positive = h and 0x7FFFFFFF
        return if (positive == 0) 1 else positive
    }

    /**
     * Builds an AccessToken2 ("007") token if App Certificate is configured, or null when App Certificate is absent.
     */
    fun buildRtcToken(
        channelName: String,
        uid: Int,
        expireSeconds: Int = 3600
    ): String? {
        val appId = resolvedAppId()
        val appCertificate = resolvedAppCertificate()
        if (appId.isBlank() || appCertificate.isBlank() || channelName.isBlank()) {
            return null
        }

        val issueTs = (System.currentTimeMillis() / 1000L).toInt()
        val salt = random.nextInt(99_999_999) + 1
        val uidStr = if (uid == 0) "" else uid.toUInt().toString()

        val privileges = TreeMap<Short, Int>().apply {
            put(PRIVILEGE_JOIN_CHANNEL, expireSeconds)
            put(PRIVILEGE_PUBLISH_AUDIO_STREAM, expireSeconds)
            put(PRIVILEGE_PUBLISH_VIDEO_STREAM, expireSeconds)
            put(PRIVILEGE_PUBLISH_DATA_STREAM, expireSeconds)
        }

        val signingBuf = LeByteWriter().apply {
            putString(appId)
            putInt(issueTs)
            putInt(expireSeconds)
            putInt(salt)
            putShort(1.toShort()) // service count = 1 (ServiceRtc)
            // ServiceRtc.pack(): type, privileges, channelName, uidStr
            putShort(SERVICE_TYPE_RTC)
            putPrivileges(privileges)
            putString(channelName)
            putString(uidStr)
        }.toByteArray()

        val issueTsBytes = LeByteWriter().apply { putInt(issueTs) }.toByteArray()
        val saltBytes = LeByteWriter().apply { putInt(salt) }.toByteArray()

        val intermediate = hmacSha256(
            key = issueTsBytes,
            message = appCertificate.toByteArray(StandardCharsets.UTF_8)
        )
        val signingKey = hmacSha256(
            key = saltBytes,
            message = intermediate
        )
        val signature = hmacSha256(
            key = signingKey,
            message = signingBuf
        )

        val uncompressed = ByteArrayOutputStream().apply {
            val sigPacked = LeByteWriter().apply { putBytes(signature) }.toByteArray()
            write(sigPacked)
            write(signingBuf)
        }.toByteArray()

        val compressed = zlibCompress(uncompressed)
        val encoded = Base64.encodeToString(compressed, Base64.NO_WRAP)
        return "$VERSION$encoded"
    }

    private fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(message)
    }

    private fun zlibCompress(input: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream(input.size)
        val buf = ByteArray(512)
        while (!deflater.finished()) {
            val count = deflater.deflate(buf)
            if (count > 0) out.write(buf, 0, count)
        }
        deflater.end()
        return out.toByteArray()
    }

    private class LeByteWriter {
        private val out = ByteArrayOutputStream(256)

        fun putShort(value: Short) {
            val bb = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
            bb.putShort(value)
            out.write(bb.array())
        }

        fun putInt(value: Int) {
            val bb = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            bb.putInt(value)
            out.write(bb.array())
        }

        fun putBytes(bytes: ByteArray) {
            putShort(bytes.size.toShort())
            out.write(bytes)
        }

        fun putString(value: String) {
            putBytes(value.toByteArray(StandardCharsets.UTF_8))
        }

        fun putPrivileges(map: TreeMap<Short, Int>) {
            putShort(map.size.toShort())
            for ((k, v) in map) {
                putShort(k)
                putInt(v)
            }
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }
}
