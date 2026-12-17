package com.example.data

import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object PinSecurityManager {
    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 8
    private const val SALT_BYTES = 16
    private const val HASH_ITERATIONS = 10_000
    private const val KEY_LENGTH_BITS = 256
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private val secureRandom = SecureRandom()

    fun isValidPinFormat(pin: String): Boolean {
        return pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it.isDigit() }
    }

    fun isPinConfigured(storedRecord: String?): Boolean {
        if (storedRecord.isNullOrBlank()) return false
        val parts = storedRecord.split(':', limit = 2)
        return parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()
    }

    fun hashPin(pin: String): String {
        require(isValidPinFormat(pin)) {
            "PIN must be $MIN_PIN_LENGTH to $MAX_PIN_LENGTH digits"
        }
        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        val digest = deriveKey(pin, salt)
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val hashB64 = Base64.encodeToString(digest, Base64.NO_WRAP)
        return "$saltB64:$hashB64"
    }

    fun verifyPin(pin: String, storedRecord: String?): Boolean {
        if (!isValidPinFormat(pin) || storedRecord.isNullOrBlank()) return false
        val parts = storedRecord.split(':', limit = 2)
        if (parts.size != 2) return false
        val salt = runCatching { Base64.decode(parts[0], Base64.NO_WRAP) }.getOrNull() ?: return false
        val expectedHash = runCatching { Base64.decode(parts[1], Base64.NO_WRAP) }.getOrNull() ?: return false
        if (salt.isEmpty() || expectedHash.isEmpty()) return false

        val pbkdf2Hash = deriveKey(pin, salt)
        if (MessageDigest.isEqual(expectedHash, pbkdf2Hash)) return true

        // Legacy fallback for PINs stored with the old iterative SHA-256 loop.
        val legacyHash = deriveKeyLegacy(pin, salt)
        return MessageDigest.isEqual(expectedHash, legacyHash)
    }

    private fun deriveKey(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, HASH_ITERATIONS, KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    @Suppress("unused")
    private fun deriveKeyLegacy(pin: String, salt: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        val pinBytes = pin.toByteArray(StandardCharsets.UTF_8)
        md.update(salt)
        var current = md.digest(pinBytes)
        repeat(HASH_ITERATIONS - 1) {
            md.reset()
            md.update(salt)
            current = md.digest(current)
        }
        return current
    }
}