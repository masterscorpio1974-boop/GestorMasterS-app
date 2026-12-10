package com.masters.gestoria.llm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.StatFs
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Descarga real del modelo GGUF desde Hugging Face.
 *
 * - Progreso real en bytes (nada simulado): se lee el Content-Length del
 *   servidor y se cuentan los bytes escritos.
 * - Pausa y reanudación de verdad: se guarda el archivo parcial (.part) y
 *   al reanudar se pide el resto con el encabezado HTTP Range.
 * - Verificación: tamaño exacto + SHA-256 contra el hash publicado del
 *   archivo + cabecera mágica GGUF. Si algo no coincide, el archivo se
 *   borra y se avisa.
 * - La descarga corre en un servicio en primer plano para que no se corte
 *   si se minimiza la app.
 * - La descarga SOBREVIVE al cambio de app: el servicio es
 *   START_REDELIVER_INTENT (si el sistema lo mata por poca RAM, lo
 *   revive y reanuda desde el .part) y el modelo en curso queda guardado
 *   en preferencias, así que al volver a abrir la app la pantalla ofrece
 *   "Reanudar descarga" con lo ya bajado, en vez de "Descargar" desde
 *   cero. Un archivo final ya descargado NUNCA se vuelve a bajar.
 */
enum class EstadoDescarga {
    SIN_DESCARGAR, DESCARGANDO, PAUSADO, VERIFICANDO, LISTO, ERROR
}

data class ProgresoDescarga(
    val estado: EstadoDescarga = EstadoDescarga.SIN_DESCARGAR,
    val modeloId: String? = null,
    val descargadosBytes: Long = 0,
    val totalBytes: Long = 0,
    val mensaje: String = "",
    val verificacion: String = ""
) {
    val porcentaje: Int
        get() = if (totalBytes > 0) ((descargadosBytes * 100) / totalBytes).toInt().coerceIn(0, 100) else 0
}

object DescargaStore {
    private val _estado = MutableStateFlow(ProgresoDescarga())
    val estado: StateFlow<ProgresoDescarga> = _estado.asStateFlow()

    fun actualizar(nuevo: ProgresoDescarga) {
        _estado.value = nuevo
    }

    fun actualizarProgreso(descargados: Long, total: Long) {
        val actual = _estado.value
        _estado.value = actual.copy(descargadosBytes = descargados, totalBytes = total)
    }
}

object ModelDownload {

    const val ACCION_INICIAR = "iniciar"
    const val ACCION_PAUSAR = "pausar"
    const val ACCION_CANCELAR = "cancelar"
    const val EXTRA_MODELO_ID = "modelo_id"
    const val EXTRA_ACCION = "accion"

    fun dirModelos(context: Context): File =
        File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    fun archivoModelo(context: Context, modelo: GgufModel): File =
        File(dirModelos(context), modelo.archivo)

    fun archivoParcial(context: Context, modelo: GgufModel): File =
        File(dirModelos(context), modelo.archivo + ".part")

    fun modeloDescargado(context: Context, modelo: GgufModel): Boolean {
        val f = archivoModelo(context, modelo)
        return f.exists() && f.length() == modelo.tamanoBytes
    }

    /** Cuántos bytes ya hay descargados de este modelo (.part), 0 si nada. */
    fun parcialDescargado(context: Context, modelo: GgufModel): Long {
        val p = archivoParcial(context, modelo)
        return if (p.exists()) p.length() else 0L
    }

    // El modelo cuya descarga estaba en curso queda guardado en
    // preferencias: si el sistema mata el servicio al cambiar de app, al
    // revivirlo sabe qué modelo reanudar sin volver a bajar lo ya bajado.
    private const val PREFS_DESCARGA = "gestoria_descarga"
    private const val CLAVE_EN_CURSO = "modelo_en_curso_id"

    fun guardarEnCurso(context: Context, modelo: GgufModel) {
        context.getSharedPreferences(PREFS_DESCARGA, Context.MODE_PRIVATE)
            .edit().putString(CLAVE_EN_CURSO, modelo.id).apply()
    }

    fun modeloEnCurso(context: Context): GgufModel? {
        val id = context.getSharedPreferences(PREFS_DESCARGA, Context.MODE_PRIVATE)
            .getString(CLAVE_EN_CURSO, null) ?: return null
        return ModelCatalog.porId(id)
    }

    fun limpiarEnCurso(context: Context) {
        context.getSharedPreferences(PREFS_DESCARGA, Context.MODE_PRIVATE)
            .edit().remove(CLAVE_EN_CURSO).apply()
    }

    /** Devuelve null si cabe, o un mensaje con los números reales si no cabe. */
    fun cabeEnEquipo(context: Context, modelo: GgufModel): String? {
        val stat = StatFs(context.filesDir.path)
        val libres = stat.availableBlocksLong * stat.blockSizeLong
        val necesario = modelo.tamanoBytes + 512L * 1024 * 1024
        if (libres >= necesario) return null
        return "No cabe: el modelo pesa ${modelo.tamanoTexto} y necesitas " +
            "${bytesAGbCorto(necesario)} libres, pero este teléfono tiene " +
            "${bytesAGbCorto(libres)} libres."
    }

    fun iniciar(context: Context, modelo: GgufModel) {
        val intent = Intent(context, ModelDownloadService::class.java).apply {
            putExtra(EXTRA_ACCION, ACCION_INICIAR)
            putExtra(EXTRA_MODELO_ID, modelo.id)
        }
        context.startForegroundService(intent)
    }

    fun pausar(context: Context) {
        val intent = Intent(context, ModelDownloadService::class.java).apply {
            putExtra(EXTRA_ACCION, ACCION_PAUSAR)
        }
        context.startService(intent)
    }

    fun cancelar(context: Context) {
        val intent = Intent(context, ModelDownloadService::class.java).apply {
            putExtra(EXTRA_ACCION, ACCION_CANCELAR)
        }
        context.startService(intent)
    }
}

fun bytesAGbCorto(bytes: Long): String {
    val gb = bytes / 1_073_741_824.0
    return if (gb >= 1.0) "%.2f GB".format(gb).replace(".", ",")
    else "%d MB".format(bytes / 1_048_576)
}

fun bytesAMb(bytes: Long): String = "%.1f MB".format(bytes / 1_048_576.0).replace(".", ",")

class ModelDownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var trabajo: Job? = null
    private var llamadaActual: okhttp3.Call? = null
    private var modeloActual: GgufModel? = null

    private val cliente = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .build()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.getStringExtra(ModelDownload.EXTRA_ACCION)) {
            ModelDownload.ACCION_INICIAR -> {
                val modelo = ModelCatalog.porId(
                    intent.getStringExtra(ModelDownload.EXTRA_MODELO_ID) ?: ""
                ) ?: return START_REDELIVER_INTENT
                iniciarDescarga(modelo)
            }
            ModelDownload.ACCION_PAUSAR -> pausarDescarga()
            ModelDownload.ACCION_CANCELAR -> cancelarDescarga()
            null -> {
                // El sistema mató el servicio (típico al cambiar de app en
                // un teléfono con poca RAM) y lo está reviviendo: se reanuda
                // la descarga que estaba en curso desde el .part, sin
                // volver a bajar lo ya descargado. Si ya no hay nada a
                // medias, no se hace nada.
                val modelo = ModelDownload.modeloEnCurso(this)
                if (modelo != null &&
                    ModelDownload.parcialDescargado(this, modelo) > 0 &&
                    !ModelDownload.modeloDescargado(this, modelo)
                ) {
                    iniciarDescarga(modelo)
                } else {
                    stopSelf()
                }
            }
        }
        // Si el sistema mata el servicio, lo revive con el mismo intent
        // para que la descarga continúe sola desde donde quedó.
        return START_REDELIVER_INTENT
    }

    private fun iniciarDescarga(modelo: GgufModel) {
        // Si ya se está descargando este mismo modelo, no se duplica.
        if (modeloActual?.id == modelo.id && trabajo?.isActive == true) return
        // El archivo final ya está completo y verificado: no se vuelve a
        // bajar. Solo se avisa que está listo para cargar.
        if (ModelDownload.modeloDescargado(this, modelo)) {
            ModelDownload.limpiarEnCurso(this)
            DescargaStore.actualizar(
                ProgresoDescarga(
                    estado = EstadoDescarga.LISTO,
                    modeloId = modelo.id,
                    descargadosBytes = ModelDownload.archivoModelo(this, modelo).length(),
                    totalBytes = modelo.tamanoBytes,
                    mensaje = "${modelo.nombre} ya estaba descargado.",
                    verificacion = "SHA-256 verificado con Hugging Face."
                )
            )
            detenerServicio()
            return
        }
        trabajo?.cancel()
        llamadaActual?.cancel()
        modeloActual = modelo
        // Se guarda qué modelo se está bajando: si el sistema mata el
        // servicio al cambiar de app, al revivirlo sabe qué reanudar.
        ModelDownload.guardarEnCurso(this, modelo)
        crearCanal()
        val notificacion = notificacionProgreso(modelo, 0, 0, modelo.tamanoBytes)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                ID_NOTIFICACION, notificacion,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            @Suppress("DEPRECATION")
            startForeground(ID_NOTIFICACION, notificacion)
        }
        DescargaStore.actualizar(
            ProgresoDescarga(
                estado = EstadoDescarga.DESCARGANDO,
                modeloId = modelo.id,
                totalBytes = modelo.tamanoBytes,
                mensaje = "Conectando con Hugging Face…"
            )
        )
        trabajo = scope.launch { descargar(modelo) }
    }

    private fun pausarDescarga() {
        llamadaActual?.cancel()
        trabajo?.cancel()
        val actual = DescargaStore.estado.value
        if (actual.estado == EstadoDescarga.DESCARGANDO) {
            DescargaStore.actualizar(
                actual.copy(
                    estado = EstadoDescarga.PAUSADO,
                    mensaje = "Pausado en ${bytesAMb(actual.descargadosBytes)}. " +
                        "Puedes reanudar sin perder lo descargado."
                )
            )
        }
        detenerServicio()
    }

    private fun cancelarDescarga() {
        llamadaActual?.cancel()
        trabajo?.cancel()
        val modelo = modeloActual
        if (modelo != null) {
            ModelDownload.archivoParcial(this, modelo).delete()
        }
        ModelDownload.limpiarEnCurso(this)
        DescargaStore.actualizar(ProgresoDescarga())
        detenerServicio()
    }

    private suspend fun descargar(modelo: GgufModel) {
        val parcial = ModelDownload.archivoParcial(this, modelo)
        val final = ModelDownload.archivoModelo(this, modelo)
        // Por si el servicio fue revivido después de que la descarga ya
        // terminó: el archivo final completo no se vuelve a bajar.
        if (ModelDownload.modeloDescargado(this, modelo)) {
            ModelDownload.limpiarEnCurso(this)
            DescargaStore.actualizar(
                ProgresoDescarga(
                    estado = EstadoDescarga.LISTO,
                    modeloId = modelo.id,
                    descargadosBytes = final.length(),
                    totalBytes = modelo.tamanoBytes,
                    mensaje = "${modelo.nombre} ya estaba descargado.",
                    verificacion = "SHA-256 verificado con Hugging Face."
                )
            )
            detenerServicio()
            return
        }
        try {
            var descargados = if (parcial.exists()) parcial.length() else 0L
            val peticion = Request.Builder()
                .url(modelo.urlDescarga)
                .apply {
                    if (descargados > 0) header("Range", "bytes=$descargados-")
                }
                .build()
            val llamada = cliente.newCall(peticion)
            llamadaActual = llamada
            val respuesta = llamada.execute()
            if (!respuesta.isSuccessful && respuesta.code != 206) {
                throw IOException("Hugging Face respondió HTTP ${respuesta.code}")
            }
            // Si el servidor no aceptó el Range (200 en vez de 206), se
            // vuelve a empezar desde cero para no mezclar bytes.
            if (respuesta.code == 200 && descargados > 0) {
                parcial.delete()
                descargados = 0
            }
            val totalServidor = respuesta.body?.contentLength() ?: -1L
            val total = when {
                respuesta.code == 206 && totalServidor > 0 -> descargados + totalServidor
                totalServidor > 0 -> totalServidor
                else -> modelo.tamanoBytes
            }
            DescargaStore.actualizar(
                ProgresoDescarga(
                    estado = EstadoDescarga.DESCARGANDO,
                    modeloId = modelo.id,
                    descargadosBytes = descargados,
                    totalBytes = total,
                    mensaje = "Descargando ${modelo.nombre}…"
                )
            )
            val cuerpo = respuesta.body ?: throw IOException("Respuesta vacía del servidor")
            val buffer = ByteArray(64 * 1024)
            var ultimoAviso = System.currentTimeMillis()
            FileOutputStream(parcial, descargados > 0).use { salida ->
                cuerpo.byteStream().use { entrada ->
                    while (true) {
                        val leidos = entrada.read(buffer)
                        if (leidos == -1) break
                        salida.write(buffer, 0, leidos)
                        descargados += leidos
                        val ahora = System.currentTimeMillis()
                        if (ahora - ultimoAviso > 400) {
                            ultimoAviso = ahora
                            DescargaStore.actualizarProgreso(descargados, total)
                            actualizarNotificacion(modelo, descargados, total)
                        }
                    }
                }
            }
            DescargaStore.actualizarProgreso(descargados, total)
            // ---- Verificación ----
            DescargaStore.actualizar(
                DescargaStore.estado.value.copy(
                    estado = EstadoDescarga.VERIFICANDO,
                    mensaje = "Verificando el archivo descargado…"
                )
            )
            val ok = verificar(parcial, modelo)
            if (!ok) {
                parcial.delete()
                ModelDownload.limpiarEnCurso(this)
                throw IOException(
                    "El archivo descargado no coincide con el original " +
                        "(tamaño o SHA-256). Se borró; inténtalo de nuevo."
                )
            }
            if (!parcial.renameTo(final)) {
                parcial.copyTo(final, overwrite = true)
                parcial.delete()
            }
            ModelDownload.limpiarEnCurso(this)
            DescargaStore.actualizar(
                ProgresoDescarga(
                    estado = EstadoDescarga.LISTO,
                    modeloId = modelo.id,
                    descargadosBytes = final.length(),
                    totalBytes = total,
                    mensaje = "${modelo.nombre} listo para cargar.",
                    verificacion = "SHA-256 verificado con Hugging Face."
                )
            )
        } catch (e: Exception) {
            // Cancelar por pausa no es un error: la pausa ya puso el estado.
            if (DescargaStore.estado.value.estado == EstadoDescarga.PAUSADO) {
                detenerServicio()
                return
            }
            DescargaStore.actualizar(
                DescargaStore.estado.value.copy(
                    estado = EstadoDescarga.ERROR,
                    mensaje = "Error al descargar: ${e.message ?: "error desconocido"}"
                )
            )
        } finally {
            llamadaActual = null
        }
        detenerServicio()
    }

    /** Tamaño exacto + SHA-256 + cabecera mágica GGUF. */
    private fun verificar(archivo: File, modelo: GgufModel): Boolean {
        if (!archivo.exists() || archivo.length() != modelo.tamanoBytes) return false
        FileInputStream(archivo).use { entrada ->
            val magia = ByteArray(4)
            if (entrada.read(magia) != 4) return false
            if (String(magia, Charsets.US_ASCII) != "GGUF") return false
        }
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(archivo).use { entrada ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val leidos = entrada.read(buffer)
                if (leidos == -1) break
                digest.update(buffer, 0, leidos)
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        return hash.equals(modelo.sha256, ignoreCase = true)
    }

    private fun detenerServicio() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            // El servicio puede no estar en primer plano (pausa rápida).
        }
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun crearCanal() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val canal = NotificationChannel(
            CANAL_ID,
            "Descarga de modelo",
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = "Progreso de la descarga del modelo de IA" }
        manager.createNotificationChannel(canal)
    }

    private fun notificacionProgreso(
        modelo: GgufModel,
        descargados: Long,
        total: Long,
        totalEsperado: Long
    ): android.app.Notification {
        val totalReal = if (total > 0) total else totalEsperado
        val pct = if (totalReal > 0) ((descargados * 100) / totalReal).toInt() else 0
        return NotificationCompat.Builder(this, CANAL_ID)
            .setContentTitle("Descargando ${modelo.nombre}")
            .setContentText("${bytesAMb(descargados)} de ${bytesAMb(totalReal)} ($pct%)")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setProgress(100, pct, false)
            .setOngoing(true)
            .build()
    }

    private fun actualizarNotificacion(modelo: GgufModel, descargados: Long, total: Long) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(
            ID_NOTIFICACION,
            notificacionProgreso(modelo, descargados, total, modelo.tamanoBytes)
        )
    }

    companion object {
        private const val CANAL_ID = "descarga_modelo"
        private const val ID_NOTIFICACION = 4101
    }
}
