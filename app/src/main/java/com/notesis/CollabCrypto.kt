package com.notesis

import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/*
 * End-to-end encryption for both LAN peer-to-peer sync and external Relay
 * transport. Envelope format and key derivation match tools/pc-client/crypto.mjs
 * byte-for-byte so Android tablets and PC clients exchange encrypted envelopes
 * seamlessly while any relay server sees only opaque ciphertext.
 */

internal data class EncryptedEnvelope(
    val version: Int = 1,
    val room: String,
    val sender: String,
    val seq: Long,
    val ephemeral: Boolean = false,
    val ivBase64: String,
    val ctBase64: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("v", version)
        .put("room", room)
        .put("sender", sender)
        .put("seq", seq)
        .put("ephemeral", ephemeral)
        .put("iv", ivBase64)
        .put("ct", ctBase64)

    companion object {
        fun fromJson(json: JSONObject): EncryptedEnvelope = EncryptedEnvelope(
            version = json.optInt("v", 1),
            room = json.getString("room"),
            sender = json.getString("sender"),
            seq = json.getLong("seq"),
            ephemeral = json.optBoolean("ephemeral", false),
            ivBase64 = json.getString("iv"),
            ctBase64 = json.getString("ct"),
        )
    }
}

internal object CollabCrypto {
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private val random = SecureRandom()

    /**
     * Derives the 256-bit room encryption key from [roomId] and [passphrase].
     * Matches `tools/pc-client/crypto.mjs:deriveRoomKey` byte-for-byte.
     */
    fun deriveRoomKey(roomId: String, passphrase: String): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest("notesis-room-v1:$roomId:$passphrase".toByteArray(Charsets.UTF_8))
    }

    /** Generates a fresh random 256-bit symmetric key. */
    fun generateRoomKey(): ByteArray = ByteArray(32).also(random::nextBytes)

    /** Generates a human-shareable 128-bit room passphrase (Base64URL). */
    fun generatePassphrase(): String {
        val bytes = ByteArray(16).also(random::nextBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun aadFor(room: String, sender: String, seq: Long): ByteArray =
        "notesis-v1|$room|$sender|$seq".toByteArray(Charsets.UTF_8)

    /** Encrypts [payload] with AES-256-GCM and authenticates envelope metadata via AAD. */
    fun encryptEnvelope(
        room: String,
        sender: String,
        seq: Long,
        key: ByteArray,
        payload: JSONObject,
        ephemeral: Boolean = false,
    ): EncryptedEnvelope {
        require(key.size == 32) { "AES-256 key must be 32 bytes" }
        val iv = ByteArray(GCM_IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(aadFor(room, sender, seq))
        val plaintext = payload.toString().toByteArray(Charsets.UTF_8)
        val ciphertextWithTag = cipher.doFinal(plaintext)
        val enc = Base64.getEncoder()
        return EncryptedEnvelope(
            version = 1,
            room = room,
            sender = sender,
            seq = seq,
            ephemeral = ephemeral,
            ivBase64 = enc.encodeToString(iv),
            ctBase64 = enc.encodeToString(ciphertextWithTag),
        )
    }

    /**
     * Decrypts and verifies [envelope] with [key]. Throws on wrong key,
     * tampered ciphertext, or tampered header fields (room/sender/seq).
     */
    fun decryptEnvelope(envelope: EncryptedEnvelope, key: ByteArray): JSONObject {
        require(envelope.version == 1) { "Unsupported envelope version: ${envelope.version}" }
        require(key.size == 32) { "AES-256 key must be 32 bytes" }
        val dec = Base64.getDecoder()
        val iv = dec.decode(envelope.ivBase64)
        val ctWithTag = dec.decode(envelope.ctBase64)
        require(iv.size == GCM_IV_BYTES && ctWithTag.size >= 16) { "Malformed encrypted envelope" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(aadFor(envelope.room, envelope.sender, envelope.seq))
        val plaintext = cipher.doFinal(ctWithTag)
        return JSONObject(String(plaintext, Charsets.UTF_8))
    }

    /** Generates an ephemeral P-256 ECDH keypair for direct peer key agreement. */
    fun generateEcdhKeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec("secp256r1"), random)
        return gen.generateKeyPair()
    }

    /** Encodes a public key as Base64 X.509 bytes for peer exchange. */
    fun encodePublicKey(pair: KeyPair): String =
        Base64.getEncoder().encodeToString(pair.public.encoded)

    /** Derives a shared 32-byte AES-256 session key from our ECDH keypair and peer's public key. */
    fun deriveSharedKey(ownPair: KeyPair, peerPublicBase64: String, roomId: String): ByteArray {
        val peerBytes = Base64.getDecoder().decode(peerPublicBase64)
        val peerPub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(peerBytes))
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(ownPair.private)
        ka.doPhase(peerPub, true)
        val shared = ka.generateSecret()
        // HKDF-Extract/Expand style binding to roomId with SHA-256.
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("notesis-ecdh-v1:$roomId".toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal(shared)
    }

    /** Signs [message] with HMAC-SHA256 and returns Base64URL signature. */
    fun hmacSign(secret: ByteArray, message: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret, "HmacSHA256"))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(message))
    }

    /** Constant-time HMAC-SHA256 verification. */
    fun hmacVerify(secret: ByteArray, message: ByteArray, signatureBase64Url: String): Boolean {
        val expected = runCatching { Base64.getUrlDecoder().decode(hmacSign(secret, message)) }.getOrNull() ?: return false
        val actual = runCatching { Base64.getUrlDecoder().decode(signatureBase64Url) }.getOrNull() ?: return false
        return MessageDigest.isEqual(expected, actual)
    }
}
