package com.masters.gestoria.data

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cifrado de la lista privada de GestorIA, 100% offline.
 *
 * Mismo esquema que el respaldo de préstamos-app: AES-256-GCM con clave
 * derivada de la contraseña con PBKDF2-HMAC-SHA256 (100.000 iteraciones).
 *
 * Cada campo sensible se cifra por separado: el texto guardado es Base64 de
 * nonce (12 bytes) + ciphertext (con tag GCM de 128 bits al final).
 * La contraseña nunca se guarda: solo vive en memoria mientras la lista
 * está desbloqueada y se borra al bloquearse.
 */
object Crypto {
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val ITERATIONS = 100_000
    private const val KEY_BITS = 256

    /** Deriva la clave de 256 bits de la contraseña + sal fija por instalación. */
    fun deriveKey(password: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password, salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun randomSalt(bytes: Int = 16): ByteArray =
        ByteArray(bytes).also { SecureRandom().nextBytes(it) }

    /** Cifra un campo. Devuelve null si el texto está vacío (no se guarda nada). */
    fun encryptField(plain: String, key: ByteArray): String? {
        if (plain.isBlank()) return null
        val nonce = ByteArray(NONCE_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(TAG_BITS, nonce)
        )
        val cipherText = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val out = ByteArray(NONCE_BYTES + cipherText.size)
        System.arraycopy(nonce, 0, out, 0, NONCE_BYTES)
        System.arraycopy(cipherText, 0, out, NONCE_BYTES, cipherText.size)
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    /** Descifra un campo. Devuelve "" si el campo guardado es null o vacío. */
    fun decryptField(encoded: String?, key: ByteArray): String {
        if (encoded.isNullOrBlank()) return ""
        val bytes = try {
            Base64.decode(encoded, Base64.NO_WRAP)
        } catch (e: IllegalArgumentException) {
            return ""
        }
        if (bytes.size <= NONCE_BYTES) return ""
        val nonce = bytes.copyOfRange(0, NONCE_BYTES)
        val cipherText = bytes.copyOfRange(NONCE_BYTES, bytes.size)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(TAG_BITS, nonce)
            )
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        } catch (e: Exception) {
            // Contraseña incorrecta o dato alterado: GCM no distingue.
            ""
        }
    }
}
