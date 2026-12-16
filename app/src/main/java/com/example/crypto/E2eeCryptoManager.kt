package com.example.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

private const val TAG = "E2eeCrypto"
private const val KEY_PREFS = "mew_e2ee_keystore_prefs"
private const val ANDROID_KEYSTORE = "AndroidKeyStore"
private const val LOCAL_MASTER_ALIAS = "mew_chat_e2ee_local_master_v1"
private const val CIPHER_PREFIX = "E2EE:v1:"
private const val WRAP_PREFIX = "PKW1:"
private const val GCM_TAG_BITS = 128
private const val GCM_IV_BYTES = 12
private const val PBKDF2_ITERS = 65_536

data class E2eeIdentity(
    val publicKeyB64: String,
    val privateKey: PrivateKey
)

object E2eeCryptoManager {

    private val secureRandom = SecureRandom()
    private val roomKeyCache = ConcurrentHashMap<String, SecretKey>()

    fun getOrLoadLocalIdentity(context: Context, uid: String): E2eeIdentity? {
        if (uid.isBlank()) return null
        val prefs = context.applicationContext.getSharedPreferences(KEY_PREFS, Context.MODE_PRIVATE)
        val wrappedPriv = prefs.getString("priv_$uid", null)
        val pubB64 = prefs.getString("pub_$uid", null)
        if (!wrappedPriv.isNullOrBlank() && !pubB64.isNullOrBlank()) {
            val privBytes = unwrapLocally(wrappedPriv)
            if (privBytes != null) {
                val privKey = decodePrivateKey(privBytes)
                if (privKey != null) {
                    return E2eeIdentity(pubB64, privKey)
                }
            }
        }
        return null
    }

    fun generateAndStoreIdentity(context: Context, uid: String): E2eeIdentity {
        val kp = generateEcKeyPair()
        val pubB64 = Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP)
        saveLocalIdentity(context, uid, pubB64, kp.private)
        return E2eeIdentity(pubB64, kp.private)
    }

    fun getOrCreateLocalIdentity(context: Context, uid: String): E2eeIdentity {
        return getOrLoadLocalIdentity(context, uid) ?: generateAndStoreIdentity(context, uid)
    }

    fun saveLocalIdentity(context: Context, uid: String, publicKeyB64: String, privateKey: PrivateKey) {
        if (uid.isBlank()) return
        val prefs = context.applicationContext.getSharedPreferences(KEY_PREFS, Context.MODE_PRIVATE)
        val wrappedPriv = wrapLocally(privateKey.encoded)
        prefs.edit()
            .putString("pub_$uid", publicKeyB64)
            .putString("priv_$uid", wrappedPriv)
            .apply()
        roomKeyCache.keys.removeIf { it.startsWith("$uid|") }
    }

    fun wrapPrivateKeyWithPassword(
        privateKey: PrivateKey,
        password: String,
        uid: String
    ): String {
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val wrappingKey = derivePasswordKey(password, uid, salt)
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val encrypted = cipher.doFinal(privateKey.encoded)
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val cipherB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return "$WRAP_PREFIX$saltB64:$ivB64:$cipherB64"
    }

    fun unwrapPrivateKeyWithPassword(
        wrappedPayload: String,
        password: String,
        uid: String
    ): PrivateKey? {
        if (!wrappedPayload.startsWith(WRAP_PREFIX)) return null
        return runCatching {
            val parts = wrappedPayload.removePrefix(WRAP_PREFIX).split(":")
            if (parts.size != 3) return null
            val salt = Base64.decode(parts[0], Base64.NO_WRAP)
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val encrypted = Base64.decode(parts[2], Base64.NO_WRAP)
            val wrappingKey = derivePasswordKey(password, uid, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(encrypted)
            decodePrivateKey(plainBytes)
        }.onFailure {
            Log.w(TAG, "Failed to unwrap private key backup: ${it.message}")
        }.getOrNull()
    }

    private const val GROUP_WRAP_PREFIX = "GK1:"
    private const val INVITE_WRAP_PREFIX = "IK1:"

    fun generateGroupSecretKey(): SecretKey {
        val bytes = ByteArray(32).also { secureRandom.nextBytes(it) }
        return SecretKeySpec(bytes, "AES")
    }

    fun wrapGroupKeyForMember(
        myIdentity: E2eeIdentity,
        recipientPublicKeyB64: String,
        groupKey: SecretKey,
        roomId: String
    ): String {
        if (recipientPublicKeyB64.isBlank() || roomId.isBlank()) return ""
        return runCatching {
            val recipientPub = decodePublicKey(recipientPublicKeyB64) ?: return ""
            val agreement = KeyAgreement.getInstance("ECDH")
            agreement.init(myIdentity.privateKey)
            agreement.doPhase(recipientPub, true)
            val sharedSecret = agreement.generateSecret()
            val wrapBytes = hkdfSha256(
                ikm = sharedSecret,
                salt = roomId.toByteArray(Charsets.UTF_8),
                info = "MewChat-GroupKeyWrap-v1|$roomId".toByteArray(Charsets.UTF_8)
            )
            val wrapKey = SecretKeySpec(wrapBytes, "AES")
            val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, wrapKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(roomId.toByteArray(Charsets.UTF_8))
            val encrypted = cipher.doFinal(groupKey.encoded)
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            val payloadB64 = Base64.encodeToString(combined, Base64.NO_WRAP)
            "$GROUP_WRAP_PREFIX${myIdentity.publicKeyB64}:$payloadB64"
        }.onFailure {
            Log.w(TAG, "wrapGroupKeyForMember failed: ${it.message}")
        }.getOrDefault("")
    }

    fun unwrapGroupKeyFromMember(
        myIdentity: E2eeIdentity,
        wrappedPayload: String,
        roomId: String
    ): SecretKey? {
        if (!wrappedPayload.startsWith(GROUP_WRAP_PREFIX) || roomId.isBlank()) return null
        return runCatching {
            val rest = wrappedPayload.removePrefix(GROUP_WRAP_PREFIX)
            val splitIdx = rest.indexOf(':')
            if (splitIdx <= 0) return null
            val senderPubB64 = rest.substring(0, splitIdx)
            val combined = Base64.decode(rest.substring(splitIdx + 1), Base64.NO_WRAP)
            if (combined.size <= GCM_IV_BYTES + 16) return null
            val senderPub = decodePublicKey(senderPubB64) ?: return null
            val agreement = KeyAgreement.getInstance("ECDH")
            agreement.init(myIdentity.privateKey)
            agreement.doPhase(senderPub, true)
            val sharedSecret = agreement.generateSecret()
            val wrapBytes = hkdfSha256(
                ikm = sharedSecret,
                salt = roomId.toByteArray(Charsets.UTF_8),
                info = "MewChat-GroupKeyWrap-v1|$roomId".toByteArray(Charsets.UTF_8)
            )
            val wrapKey = SecretKeySpec(wrapBytes, "AES")
            val iv = combined.copyOfRange(0, GCM_IV_BYTES)
            val cipherText = combined.copyOfRange(GCM_IV_BYTES, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, wrapKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(roomId.toByteArray(Charsets.UTF_8))
            val rawGroupKey = cipher.doFinal(cipherText)
            if (rawGroupKey.size != 32) return null
            SecretKeySpec(rawGroupKey, "AES")
        }.onFailure {
            Log.w(TAG, "unwrapGroupKeyFromMember failed for room=$roomId: ${it.message}")
        }.getOrNull()
    }

    fun wrapGroupKeyForInviteCode(
        inviteCode: String,
        groupKey: SecretKey,
        roomId: String
    ): String {
        val cleanCode = inviteCode.trim().uppercase()
        if (cleanCode.length < 8 || roomId.isBlank()) return ""
        return runCatching {
            val wrapBytes = hkdfSha256(
                ikm = cleanCode.toByteArray(Charsets.UTF_8),
                salt = roomId.toByteArray(Charsets.UTF_8),
                info = "MewChat-InviteWrap-v1|$roomId".toByteArray(Charsets.UTF_8)
            )
            val wrapKey = SecretKeySpec(wrapBytes, "AES")
            val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, wrapKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(roomId.toByteArray(Charsets.UTF_8))
            val encrypted = cipher.doFinal(groupKey.encoded)
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            INVITE_WRAP_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrDefault("")
    }

    fun unwrapGroupKeyFromInviteCode(
        inviteCode: String,
        wrappedPayload: String,
        roomId: String
    ): SecretKey? {
        val cleanCode = inviteCode.trim().uppercase()
        if (!wrappedPayload.startsWith(INVITE_WRAP_PREFIX) || cleanCode.length < 8 || roomId.isBlank()) {
            return null
        }
        return runCatching {
            val combined = Base64.decode(wrappedPayload.removePrefix(INVITE_WRAP_PREFIX), Base64.NO_WRAP)
            if (combined.size <= GCM_IV_BYTES + 16) return null
            val wrapBytes = hkdfSha256(
                ikm = cleanCode.toByteArray(Charsets.UTF_8),
                salt = roomId.toByteArray(Charsets.UTF_8),
                info = "MewChat-InviteWrap-v1|$roomId".toByteArray(Charsets.UTF_8)
            )
            val wrapKey = SecretKeySpec(wrapBytes, "AES")
            val iv = combined.copyOfRange(0, GCM_IV_BYTES)
            val cipherText = combined.copyOfRange(GCM_IV_BYTES, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, wrapKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(roomId.toByteArray(Charsets.UTF_8))
            val rawGroupKey = cipher.doFinal(cipherText)
            if (rawGroupKey.size != 32) return null
            SecretKeySpec(rawGroupKey, "AES")
        }.getOrNull()
    }

    fun saveCachedGroupKey(context: Context?, uid: String, roomId: String, groupKey: SecretKey) {
        if (uid.isBlank() || roomId.isBlank()) return
        roomKeyCache["GRP|$uid|$roomId"] = groupKey
        if (context != null) {
            val wrapped = wrapLocally(groupKey.encoded)
            context.applicationContext
                .getSharedPreferences(KEY_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString("grp_${uid}_$roomId", wrapped)
                .apply()
        }
    }

    fun loadCachedGroupKey(context: Context?, uid: String, roomId: String): SecretKey? {
        if (uid.isBlank() || roomId.isBlank()) return null
        val cacheKey = "GRP|$uid|$roomId"
        roomKeyCache[cacheKey]?.let { return it }
        if (context == null) return null
        val stored = context.applicationContext
            .getSharedPreferences(KEY_PREFS, Context.MODE_PRIVATE)
            .getString("grp_${uid}_$roomId", null)
            .orEmpty()
        if (stored.isBlank()) return null
        val raw = unwrapLocally(stored) ?: return null
        if (raw.size != 32) return null
        val key = SecretKeySpec(raw, "AES")
        roomKeyCache[cacheKey] = key
        return key
    }

    fun deriveRoomSecretKey(
        myUid: String,
        myPrivateKey: PrivateKey,
        partnerPublicKeyB64: String,
        roomId: String
    ): SecretKey? {
        if (partnerPublicKeyB64.isBlank() || roomId.isBlank()) return null
        val cacheKey = "$myUid|$roomId|$partnerPublicKeyB64"
        roomKeyCache[cacheKey]?.let { return it }

        return runCatching {
            val partnerPub = decodePublicKey(partnerPublicKeyB64) ?: return null
            val agreement = KeyAgreement.getInstance("ECDH")
            agreement.init(myPrivateKey)
            agreement.doPhase(partnerPub, true)
            val sharedSecret = agreement.generateSecret()
            val aesBytes = hkdfSha256(
                ikm = sharedSecret,
                salt = roomId.toByteArray(Charsets.UTF_8),
                info = "MewChat-E2EE-v1|$roomId".toByteArray(Charsets.UTF_8)
            )
            val secretKey = SecretKeySpec(aesBytes, "AES")
            roomKeyCache[cacheKey] = secretKey
            secretKey
        }.onFailure {
            Log.w(TAG, "ECDH key derivation failed: ${it.message}")
        }.getOrNull()
    }

    fun encryptText(plainText: String, roomKey: SecretKey, roomId: String): String {
        if (plainText.isEmpty()) return ""
        return encryptBytes(plainText.toByteArray(Charsets.UTF_8), roomKey, roomId)
    }

    fun decryptText(cipherOrPlain: String, roomKey: SecretKey?, roomId: String): String {
        if (cipherOrPlain.isEmpty()) return ""
        if (!cipherOrPlain.startsWith(CIPHER_PREFIX)) {
            return cipherOrPlain
        }
        if (roomKey == null) return "🔒 Waiting for friend's security key…"
        val plainBytes = decryptBytes(cipherOrPlain, roomKey, roomId)
            ?: return "🔒 Encrypted message"
        return String(plainBytes, Charsets.UTF_8)
    }

    fun encryptMediaBase64(plainBase64: String, roomKey: SecretKey, roomId: String): String {
        if (plainBase64.isEmpty()) return ""
        val rawBytes = runCatching { Base64.decode(plainBase64, Base64.DEFAULT) }.getOrNull()
            ?: plainBase64.toByteArray(Charsets.UTF_8)
        return encryptBytes(rawBytes, roomKey, roomId)
    }

    fun decryptMediaBase64(cipherOrPlain: String, roomKey: SecretKey?, roomId: String): String {
        if (cipherOrPlain.isEmpty()) return ""
        if (!cipherOrPlain.startsWith(CIPHER_PREFIX)) {
            return cipherOrPlain
        }
        if (roomKey == null) return ""
        val plainBytes = decryptBytes(cipherOrPlain, roomKey, roomId) ?: return ""
        return Base64.encodeToString(plainBytes, Base64.NO_WRAP)
    }

    fun isEncryptedPayload(value: String): Boolean = value.startsWith(CIPHER_PREFIX)

    fun computeSafetyFingerprint(pubKeyA: String, pubKeyB: String): String {
        if (pubKeyA.isBlank() || pubKeyB.isBlank()) return ""
        val ordered = listOf(pubKeyA.trim(), pubKeyB.trim()).sorted()
        val digest = MessageDigest.getInstance("SHA-256").digest(
            (ordered[0] + "|" + ordered[1]).toByteArray(Charsets.UTF_8)
        )
        val digits = buildString(60) {
            for (i in 0 until 30) {
                val b = digest[i % digest.size].toInt() and 0xFF
                val b2 = digest[(i + 7) % digest.size].toInt() and 0xFF
                val num = ((b shl 8) or b2) % 100
                append(num.toString().padStart(2, '0'))
            }
        }
        return digits.chunked(5).take(12).joinToString("  ")
    }

    private fun encryptBytes(plainBytes: ByteArray, roomKey: SecretKey, roomId: String): String {
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, roomKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(roomId.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(plainBytes)
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return CIPHER_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptBytes(payload: String, roomKey: SecretKey, roomId: String): ByteArray? {
        return runCatching {
            val encoded = payload.removePrefix(CIPHER_PREFIX)
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= GCM_IV_BYTES + 16) return null
            val iv = combined.copyOfRange(0, GCM_IV_BYTES)
            val cipherText = combined.copyOfRange(GCM_IV_BYTES, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, roomKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(roomId.toByteArray(Charsets.UTF_8))
            cipher.doFinal(cipherText)
        }.onFailure {
            Log.w(TAG, "Decrypt failed for room=$roomId: ${it.message}")
        }.getOrNull()
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray): ByteArray {
        val extractMac = Mac.getInstance("HmacSHA256")
        extractMac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = extractMac.doFinal(ikm)

        val expandMac = Mac.getInstance("HmacSHA256")
        expandMac.init(SecretKeySpec(prk, "HmacSHA256"))
        expandMac.update(info)
        expandMac.update(byteArrayOf(0x01))
        return expandMac.doFinal().copyOfRange(0, 32)
    }

    private fun generateEcKeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        return gen.generateKeyPair()
    }

    private fun decodePublicKey(pubB64: String): PublicKey? = runCatching {
        val bytes = Base64.decode(pubB64, Base64.NO_WRAP)
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
    }.getOrNull()

    private fun decodePrivateKey(privBytes: ByteArray): PrivateKey? = runCatching {
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(privBytes))
    }.getOrNull()

    private fun derivePasswordKey(password: String, uid: String, salt: ByteArray): SecretKey {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec((password + ":" + uid).toCharArray(), salt, PBKDF2_ITERS, 256)
        val raw = factory.generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }

    private fun getOrCreateKeystoreMasterKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(LOCAL_MASTER_ALIAS, null) as? SecretKey
        if (existing != null) return@runCatching existing

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            LOCAL_MASTER_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        keyGen.generateKey()
    }.getOrNull()

    private fun wrapLocally(plainBytes: ByteArray): String {
        val master = getOrCreateKeystoreMasterKey()
        if (master != null) {
            runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, master)
                val iv = cipher.iv
                val encrypted = cipher.doFinal(plainBytes)
                val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
                val encB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
                return "KS1:$ivB64:$encB64"
            }
        }
        return "RAW:" + Base64.encodeToString(plainBytes, Base64.NO_WRAP)
    }

    private fun unwrapLocally(stored: String): ByteArray? {
        if (stored.startsWith("KS1:")) {
            val master = getOrCreateKeystoreMasterKey() ?: return null
            return runCatching {
                val parts = stored.removePrefix("KS1:").split(":")
                if (parts.size != 2) return null
                val iv = Base64.decode(parts[0], Base64.NO_WRAP)
                val enc = Base64.decode(parts[1], Base64.NO_WRAP)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, master, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.doFinal(enc)
            }.getOrNull()
        }
        if (stored.startsWith("RAW:")) {
            return runCatching { Base64.decode(stored.removePrefix("RAW:"), Base64.NO_WRAP) }.getOrNull()
        }
        return null
    }
}
