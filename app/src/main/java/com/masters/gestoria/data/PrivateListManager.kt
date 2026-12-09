package com.masters.gestoria.data

import android.content.Context
import android.util.Base64
import java.security.MessageDigest

/**
 * Lista privada de GestorIA: contactos sensibles con contraseña.
 *
 * - Solo se guarda el hash SHA-256 de (sal + contraseña). La contraseña
 *   NUNCA se guarda en claro y si se olvida esos datos NO se pueden
 *   recuperar (la app lo avisa al crear la contraseña).
 * - La clave de cifrado (derivada con PBKDF2) vive solo en memoria mientras
 *   la lista está desbloqueada.
 * - La lista se bloquea sola a los 5 minutos de desbloqueada, o cuando el
 *   usuario toca "Bloquear lista".
 */
class PrivateListManager(context: Context) {
    private val prefs = context.getSharedPreferences("lista_privada", Context.MODE_PRIVATE)

    private var keyEnMemoria: ByteArray? = null
    private var desbloqueadaHasta: Long = 0

    companion object {
        /** La lista se vuelve a bloquear sola pasados estos minutos. */
        const val MINUTOS_DESBLOQUEO = 5L
    }

    fun hasPassword(): Boolean = prefs.contains("pass_hash")

    /** Crea la contraseña de la lista privada y la deja desbloqueada 5 minutos. */
    fun setPassword(password: CharArray): Boolean {
        if (hasPassword()) return false
        val salt = Crypto.randomSalt(16)
        prefs.edit()
            .putString("pass_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pass_hash", hash(password, salt))
            .apply()
        val key = Crypto.deriveKey(password, salt)
        password.fill('\u0000')
        keyEnMemoria?.fill(0)
        keyEnMemoria = key
        desbloqueadaHasta = System.currentTimeMillis() + MINUTOS_DESBLOQUEO * 60_000
        return true
    }

    fun isUnlocked(): Boolean {
        if (keyEnMemoria == null) return false
        if (System.currentTimeMillis() > desbloqueadaHasta) {
            lock()
            return false
        }
        return true
    }

    /** Verifica la contraseña y, si es correcta, desbloquea la lista 5 minutos. */
    fun unlock(password: CharArray): Boolean {
        val saltB64 = prefs.getString("pass_salt", null) ?: return false
        val savedHash = prefs.getString("pass_hash", null) ?: return false
        val salt = try {
            Base64.decode(saltB64, Base64.NO_WRAP)
        } catch (e: IllegalArgumentException) {
            return false
        }
        if (hash(password, salt) != savedHash) {
            password.fill('\u0000')
            return false
        }
        val key = Crypto.deriveKey(password, salt)
        password.fill('\u0000')
        keyEnMemoria?.fill(0)
        keyEnMemoria = key
        desbloqueadaHasta = System.currentTimeMillis() + MINUTOS_DESBLOQUEO * 60_000
        return true
    }

    /** Clave de cifrado en memoria, o null si la lista está bloqueada. */
    fun key(): ByteArray? {
        if (!isUnlocked()) return null
        return keyEnMemoria?.copyOf()
    }

    /** Bloquea la lista y borra la clave de la memoria. */
    fun lock() {
        keyEnMemoria?.fill(0)
        keyEnMemoria = null
        desbloqueadaHasta = 0
    }

    private fun hash(password: CharArray, salt: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        digest.update(String(password).toByteArray(Charsets.UTF_8))
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
