package com.dravix.browser.backup

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-based encryption of backup files: PBKDF2-HMAC-SHA256 (random salt) derives an AES-256 key, and AES-GCM
 * encrypts and authenticates the data. The header (magic, salt, IV, iteration count) is authenticated too.
 * File layout: "DRVBK1" | salt(16) | iv(12) | iterations(int32) | ciphertext+tag.
 */
object BackupCrypto {
    const val ITERATIONS = 600_000
    private const val MIN_ITERATIONS = 100_000
    private const val MAX_ITERATIONS = 2_000_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    const val MAX_FILE_BYTES = 20 * 1024 * 1024
    private val MAGIC = "DRVBK1".toByteArray(Charsets.US_ASCII)
    private val HEADER_BYTES = MAGIC.size + SALT_BYTES + IV_BYTES + 4

    fun encrypt(plain: ByteArray, password: CharArray, iterations: Int = ITERATIONS, random: SecureRandom = SecureRandom()): ByteArray {
        require(password.isNotEmpty()) { "password required" }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS)
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val header = ByteBuffer.allocate(HEADER_BYTES).put(MAGIC).put(salt).put(iv).putInt(iterations).array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(header)
        return header + cipher.doFinal(plain)
    }

    /** Throws [BackupException] for anything that is not a valid backup or has the wrong password. */
    fun decrypt(data: ByteArray, password: CharArray): ByteArray {
        if (data.size < HEADER_BYTES + TAG_BITS / 8 || data.size > MAX_FILE_BYTES) throw BackupException("This is not a DRAVIX backup.")
        if (!data.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw BackupException("This is not a DRAVIX backup.")
        val buf = ByteBuffer.wrap(data, MAGIC.size, HEADER_BYTES - MAGIC.size)
        val salt = ByteArray(SALT_BYTES).also { buf.get(it) }
        val iv = ByteArray(IV_BYTES).also { buf.get(it) }
        val iterations = buf.int
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) throw BackupException("This is not a DRAVIX backup.")
        if (password.isEmpty()) throw BackupException("Enter the backup password.")
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(data, 0, HEADER_BYTES)
            cipher.doFinal(data, HEADER_BYTES, data.size - HEADER_BYTES)
        } catch (e: GeneralSecurityException) {
            throw BackupException("Wrong password, or the file is damaged.")
        }
    }

    private fun key(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
