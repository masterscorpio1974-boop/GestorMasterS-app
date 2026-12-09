package com.masters.gestoria.license

import android.content.Context
import android.provider.Settings
import com.masters.gestoria.BuildConfig
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Licencia por equipo de GestorIA, 100% offline. MISMO esquema que
 * préstamos-app:
 *
 * - Cada teléfono tiene un código de equipo (8 caracteres, XXXX-XXXX)
 *   derivado de su ANDROID_ID.
 * - MASTER S genera la clave con su generador-licencias.py a partir de ese
 *   código y la misma clave secreta.
 * - La app verifica la clave en el propio teléfono. Si el APK se comparte a
 *   otro equipo, el código cambia y la clave ya no sirve.
 *
 * La clave secreta NO está en este archivo ni en el repo: llega en tiempo
 * de compilación (BuildConfig.LICENSE_SECRET) desde local.properties o desde
 * el secreto de GitHub GESTORIA_LICENSE_SECRET. Sin ella el build no compila.
 * La clave introducida por el usuario NO se guarda en claro: solo se guarda
 * si la app quedó activada (un booleano).
 */
object LicenseManager {
    private const val PREFS = "license_prefs"
    private const val KEY_ACTIVATED = "activated"

    /** Código del equipo, 8 caracteres en formato XXXX-XXXX. */
    fun deviceCode(context: Context): String {
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "unknown"
        return format8(sha256Hex(androidId).substring(0, 8))
    }

    /** Clave que le corresponde a este equipo. */
    fun expectedKey(context: Context): String = expectedKeyForCode(deviceCode(context))

    /** Clave que le corresponde a un código de equipo dado. */
    fun expectedKeyForCode(deviceCode: String): String {
        val clean = deviceCode.replace("[^A-Za-z0-9]".toRegex(), "").uppercase()
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(
            SecretKeySpec(
                BuildConfig.LICENSE_SECRET.toByteArray(Charsets.UTF_8),
                "HmacSHA256"
            )
        )
        val hash = mac.doFinal(clean.toByteArray(Charsets.UTF_8))
        return format8(bytesToHex(hash).substring(0, 8))
    }

    fun isActivated(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ACTIVATED, false)

    /** Devuelve true si la clave es la de este equipo, y guarda la activación. */
    fun activate(context: Context, key: String): Boolean {
        val clean = key.replace("[^A-Za-z0-9]".toRegex(), "").uppercase()
        if (clean == expectedKey(context).replace("-", "")) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_ACTIVATED, true).apply()
            return true
        }
        return false
    }

    private fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
        return bytesToHex(digest)
    }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    private fun format8(s: String): String {
        val u = s.uppercase()
        return u.substring(0, 4) + "-" + u.substring(4, 8)
    }
}
