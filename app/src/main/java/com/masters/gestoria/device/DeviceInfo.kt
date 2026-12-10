package com.masters.gestoria.device

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.io.File

/**
 * Chequeo real del equipo. Todos los números se leen del teléfono en el
 * momento de abrir la pantalla: nada simulado, nada hardcodeado.
 */
data class DeviceInfo(
    val modelo: String,
    val fabricante: String,
    val androidVersion: String,
    val ramTotalBytes: Long,
    val ramLibreBytes: Long,
    val almacenamientoLibreBytes: Long,
    val almacenamientoTotalBytes: Long,
    val nucleosCpu: Int,
    val abi: String,
    val cpuModelo: String
) {
    // Tier de RAM según la tabla de modelos. Los pisos son los mismos que
    // en ModelCatalog.sugeridoPara (RAM detectada, no anunciada: totalMem
    // da ~1 GB menos que lo anunciado, por eso el 1.7B empieza en 5,0).
    val tierModelo: String
        get() {
            val ramGb = ramTotalBytes / 1_073_741_824.0
            val ramTexto = "%.1f GB".format(ramGb).replace(".", ",")
            return when {
                ramGb >= 8 -> "Qwen3.5-4B (Q4_K_M, ~3.03 GB) — este equipo tiene $ramTexto de RAM detectados."
                ramGb >= 5 -> "Qwen3-1.7B (Q4_K_M, ~1.28 GB) — este equipo tiene $ramTexto de RAM detectados."
                else -> "Qwen3-0.6B (Q4_K_M, ~0.48 GB) — este equipo tiene $ramTexto de RAM detectados."
            }
        }
}

object DeviceChecker {
    fun read(context: Context): DeviceInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mem)

        val stat = StatFs(Environment.getDataDirectory().path)
        val blockSize = stat.blockSizeLong
        val libres = stat.availableBlocksLong * blockSize
        val total = stat.blockCountLong * blockSize

        return DeviceInfo(
            modelo = Build.MODEL ?: "Sin modelo",
            fabricante = Build.MANUFACTURER ?: "",
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            ramTotalBytes = mem.totalMem,
            ramLibreBytes = mem.availMem,
            almacenamientoLibreBytes = libres,
            almacenamientoTotalBytes = total,
            nucleosCpu = Runtime.getRuntime().availableProcessors(),
            abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "sin ABI",
            cpuModelo = leerCpuModelo()
        )
    }

    /** Lee el modelo del CPU de /proc/cpuinfo (lo que el kernel reporta). */
    private fun leerCpuModelo(): String {
        return try {
            File("/proc/cpuinfo").bufferedReader().useLines { lines ->
                lines.firstOrNull { it.startsWith("Hardware") || it.startsWith("model name") }
                    ?.substringAfter(":", "")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: "No reportado por el sistema"
            }
        } catch (e: Exception) {
            "No reportado por el sistema"
        }
    }
}

/** Formatea bytes a GB con 1 decimal, en español. */
fun bytesAGb(bytes: Long): String {
    val gb = bytes / 1_073_741_824.0
    return "%.1f GB".format(gb).replace(".", ",")
}
