package com.masters.gestoria.llm

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.masters.gestoria.data.GestorDatabase
import com.masters.gestoria.data.MensajeChat as MensajeChatDb
import com.masters.gestoria.device.DeviceChecker
import com.masters.gestoria.device.bytesAGb
import com.masters.gestoria.ui.GestorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Chat con el modelo local (llama.cpp) + RAG sobre la agenda.
 *
 * Reglas de honestidad (especificación § 3.4):
 * - El modelo solo LEE la agenda; nunca escribe en la base de datos.
 * - Si la pregunta es sobre un contacto y no hay coincidencias, al modelo
 *   se le dice explícitamente que no hay datos, para que responda que no
 *   lo encontró y NUNCA invente un teléfono o una dirección.
 * - La lista privada solo entra al contexto si está desbloqueada en esta
 *   sesión.
 */
class ChatViewModel(
    app: Application,
    private val gestor: GestorViewModel
) : AndroidViewModel(app) {

    private val db = GestorDatabase.get(app)
    private val chatDao = db.chatDao()
    private val prefs = app.getSharedPreferences("gestoria_modelo", Context.MODE_PRIVATE)
    private val motor = LlamaEngine(app)

    private val _estadoMotor = MutableStateFlow<EstadoMotor>(EstadoMotor.SinModelo)
    val estadoMotor: StateFlow<EstadoMotor> = _estadoMotor.asStateFlow()

    private val _modeloSeleccionado = MutableStateFlow<GgufModel?>(null)
    val modeloSeleccionado: StateFlow<GgufModel?> = _modeloSeleccionado.asStateFlow()

    private val _modeloDescargado = MutableStateFlow<GgufModel?>(null)
    val modeloDescargado: StateFlow<GgufModel?> = _modeloDescargado.asStateFlow()

    /** RAM total detectada en este equipo (totalMem real, no anunciada). */
    private val _ramTotalBytes = MutableStateFlow(0L)
    val ramTotalBytes: StateFlow<Long> = _ramTotalBytes.asStateFlow()

    /** Modelo que le conviene a este equipo según su RAM detectada. */
    private val _modeloSugerido = MutableStateFlow<GgufModel?>(null)
    val modeloSugerido: StateFlow<GgufModel?> = _modeloSugerido.asStateFlow()

    val descarga: StateFlow<ProgresoDescarga> = DescargaStore.estado

    val mensajes: StateFlow<List<MensajeChatDb>> = chatDao.ultimosMensajes(100)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _generando = MutableStateFlow(false)
    val generando: StateFlow<Boolean> = _generando.asStateFlow()

    private val _respuestaParcial = MutableStateFlow("")
    val respuestaParcial: StateFlow<String> = _respuestaParcial.asStateFlow()

    /** Cuántos datos de la agenda usó la última respuesta (0 = ninguno). */
    private val _ultimoRag = MutableStateFlow(0)
    val ultimoRag: StateFlow<Int> = _ultimoRag.asStateFlow()

    private val _aviso = MutableStateFlow("")
    val aviso: StateFlow<String> = _aviso.asStateFlow()

    init {
        viewModelScope.launch {
            // La RAM se lee una sola vez al abrir el chat, del equipo real.
            val ram = withContext(Dispatchers.IO) {
                DeviceChecker.read(getApplication()).ramTotalBytes
            }
            _ramTotalBytes.value = ram
            val sugerido = ModelCatalog.sugeridoPara(ram)
            _modeloSugerido.value = sugerido
            val elegidoId = prefs.getString("modelo_id", null)
            // Si había un modelo guardado pero ya no cabe en este equipo
            // (por ejemplo, se guardó en otro teléfono), se vuelve al sugerido.
            val elegido = elegidoId?.let { ModelCatalog.porId(it) }
                ?.takeIf { ModelCatalog.cabeEn(it, ram) } ?: sugerido
            _modeloSeleccionado.value = elegido
            // ¿Hay algún modelo ya descargado y verificado en el disco?
            val enDisco = ModelCatalog.modelos.firstOrNull {
                ModelDownload.modeloDescargado(getApplication(), it)
            }
            if (enDisco != null) {
                _modeloDescargado.value = enDisco
                _modeloSeleccionado.value = enDisco
                prefs.edit().putString("modelo_descargado_id", enDisco.id).apply()
            } else {
                // ¿Hay una descarga a medias (.part)? Pasa cuando el sistema
                // mató la app al cambiar a otra app: el archivo parcial
                // sigue en el disco, pero el estado en memoria se perdió.
                // Se restaura como PAUSADO con lo ya bajado, para que la
                // pantalla ofrezca "Reanudar descarga" en vez de
                // "Descargar" desde cero.
                val aMedias = ModelCatalog.modelos.firstOrNull {
                    ModelDownload.parcialDescargado(getApplication(), it) > 0
                }
                if (aMedias != null) {
                    val ya = ModelDownload.parcialDescargado(getApplication(), aMedias)
                    _modeloSeleccionado.value = aMedias
                    DescargaStore.actualizar(
                        ProgresoDescarga(
                            estado = EstadoDescarga.PAUSADO,
                            modeloId = aMedias.id,
                            descargadosBytes = ya,
                            totalBytes = aMedias.tamanoBytes,
                            mensaje = "Pausado en ${bytesAMb(ya)}. " +
                                "Puedes reanudar sin perder lo descargado."
                        )
                    )
                }
            }
            // Cuando la descarga termina bien, el modelo queda listo para cargar.
            // (Se observa aparte: el collect nunca termina.)
        }
        viewModelScope.launch {
            DescargaStore.estado.collect { progreso ->
                if (progreso.estado == EstadoDescarga.LISTO) {
                    val m = progreso.modeloId?.let { ModelCatalog.porId(it) }
                    if (m != null) {
                        _modeloDescargado.value = m
                        _modeloSeleccionado.value = m
                        prefs.edit().putString("modelo_descargado_id", m.id).apply()
                    }
                }
            }
        }
    }

    fun seleccionarModelo(modelo: GgufModel) {
        if (_generando.value) return
        // No se deja elegir un modelo que no cabe en este equipo: si el
        // usuario toca el más capaz sin tener RAM, no funcionaría.
        val ram = _ramTotalBytes.value
        if (ram > 0 && !ModelCatalog.cabeEn(modelo, ram)) {
            _aviso.value = "Ese modelo no cabe en este equipo: necesita " +
                "${ModelCatalog.pisoRamGb(modelo).toInt()} GB de RAM detectados " +
                "y este equipo tiene ${bytesAGb(ram)}."
            return
        }
        _modeloSeleccionado.value = modelo
        prefs.edit().putString("modelo_id", modelo.id).apply()
        _aviso.value = ""
    }

    fun iniciarDescarga() {
        val modelo = _modeloSeleccionado.value ?: return
        val app = getApplication<Application>()
        // Doble chequeo: aunque la selección ya lo filtra, nunca se
        // descarga un modelo que no cabe en la RAM de este equipo.
        val ram = _ramTotalBytes.value
        if (ram > 0 && !ModelCatalog.cabeEn(modelo, ram)) {
            _aviso.value = "Ese modelo no cabe en este equipo: necesita " +
                "${ModelCatalog.pisoRamGb(modelo).toInt()} GB de RAM detectados " +
                "y este equipo tiene ${bytesAGb(ram)}."
            return
        }
        if (ModelDownload.modeloDescargado(app, modelo)) {
            _modeloDescargado.value = modelo
            _aviso.value = "${modelo.nombre} ya está descargado. Toca \"Cargar modelo\"."
            return
        }
        val sinEspacio = ModelDownload.cabeEnEquipo(app, modelo)
        if (sinEspacio != null) {
            _aviso.value = sinEspacio
            return
        }
        _aviso.value = ""
        ModelDownload.iniciar(app, modelo)
    }

    fun pausarDescarga() {
        ModelDownload.pausar(getApplication())
    }

    fun cancelarDescarga() {
        ModelDownload.cancelar(getApplication())
        _aviso.value = "Descarga cancelada."
    }

    fun cargarModelo() {
        val modelo = _modeloDescargado.value ?: return
        if (_estadoMotor.value is EstadoMotor.Cargando) return
        val archivo = ModelDownload.archivoModelo(getApplication(), modelo)
        _estadoMotor.value = EstadoMotor.Cargando
        viewModelScope.launch {
            val resultado = motor.cargar(archivo, modelo)
            _estadoMotor.value = if (resultado.isSuccess) {
                EstadoMotor.Listo(modelo)
            } else {
                EstadoMotor.Error(
                    resultado.exceptionOrNull()?.message
                        ?: "No se pudo cargar el modelo."
                )
            }
        }
    }

    fun liberarModelo() {
        motor.liberar()
        _estadoMotor.value = EstadoMotor.SinModelo
    }

    fun enviar(texto: String) {
        val pregunta = texto.trim()
        if (pregunta.isEmpty() || _generando.value) return
        if (!motor.cargado) {
            _aviso.value = "Primero descarga y carga el modelo para poder chatear."
            return
        }
        val modelo = motor.modeloActual?.nombre ?: ""
        // Historial ANTES de guardar la pregunta, para no duplicarla en el prompt.
        val historialPrevio = mensajes.value
            .takeLast(10)
            .map { MensajeChat(it.rol, it.contenido) }
        viewModelScope.launch {
            chatDao.insertar(
                MensajeChatDb(
                    id = GestorViewModel.nuevoId(),
                    rol = "user",
                    contenido = pregunta,
                    modelo = modelo
                )
            )
            _generando.value = true
            _respuestaParcial.value = ""
            _ultimoRag.value = 0
            try {
                val (sistema, usados) = construirSistema(pregunta)
                _ultimoRag.value = usados
                val prompt = motor.construirPrompt(sistema, historialPrevio, pregunta)
                val parcial = StringBuilder()
                motor.generar(prompt).collect { token ->
                    parcial.append(token)
                    _respuestaParcial.value = motor.quitarPensamiento(parcial.toString())
                }
                val respuesta = motor.quitarPensamiento(parcial.toString()).trim()
                    .ifBlank { "El modelo no devolvió texto. Inténtalo de nuevo." }
                chatDao.insertar(
                    MensajeChatDb(
                        id = GestorViewModel.nuevoId(),
                        rol = "assistant",
                        contenido = respuesta,
                        modelo = modelo
                    )
                )
            } catch (e: Exception) {
                chatDao.insertar(
                    MensajeChatDb(
                        id = GestorViewModel.nuevoId(),
                        rol = "assistant",
                        contenido = "No pude responder: ${e.message ?: "error del modelo"}.",
                        modelo = modelo
                    )
                )
            } finally {
                _respuestaParcial.value = ""
                _generando.value = false
            }
        }
    }

    /**
     * RAG local: busca en la agenda con el texto de la pregunta y arma el
     * mensaje de sistema. Devuelve el sistema y cuántos contactos se usaron.
     */
    private suspend fun construirSistema(pregunta: String): Pair<String, Int> {
        val base = "Eres GestorIA, la asistente personal de MASTER S. " +
            "Respondes en español, claro y directo. Eres honesta: si no " +
            "sabes algo, lo dices. Nunca inventes teléfonos, direcciones, " +
            "correos ni datos de personas."
        val contactos = gestor.buscarParaChat(pregunta)
        val privados = gestor.contactosPrivadosDesbloqueados()
            .filter { c ->
                pregunta.split("\\s+".toRegex())
                    .filter { it.length >= 3 }
                    .any { palabra ->
                        (c.nombre + " " + c.apellidos + " " + c.telefono + " " + c.email)
                            .contains(palabra, ignoreCase = true)
                    }
            }.take(3)
        val usados = contactos.size + privados.size
        if (usados == 0) {
            val esPreguntaDeContacto = PREGUNTA_CONTACTO.any {
                pregunta.contains(it, ignoreCase = true)
            }
            return if (esPreguntaDeContacto) {
                (base + "\n\nNo encontré ningún contacto en la agenda que " +
                    "coincida con la pregunta. Dilo claramente y NO inventes " +
                    "ningún dato.") to 0
            } else {
                base to 0
            }
        }
        val lineas = StringBuilder()
        lineas.append(
            "\n\nDatos de su agenda (usa SOLO estos datos para responder " +
                "sobre contactos; si la pregunta no tiene que ver con ellos, ignóralos):"
        )
        for (c in contactos) {
            lineas.append("\n- ${c.nombre} ${c.apellidos}".trim())
            if (c.telefono.isNotBlank()) lineas.append(" | Tel: ${c.telefono}")
            if (c.email.isNotBlank()) lineas.append(" | Email: ${c.email}")
            if (c.direccion.isNotBlank()) lineas.append(" | Dirección: ${c.direccion}")
            if (c.notas.isNotBlank()) lineas.append(" | Notas: ${c.notas}")
        }
        for (c in privados) {
            lineas.append("\n- ${c.nombre} ${c.apellidos}".trim() + " (lista privada)")
            if (c.telefono.isNotBlank()) lineas.append(" | Tel: ${c.telefono}")
            if (c.email.isNotBlank()) lineas.append(" | Email: ${c.email}")
        }
        return (base + lineas.toString()) to usados
    }

    fun borrarHistorial() {
        viewModelScope.launch { chatDao.borrarTodo() }
    }

    fun archivoModeloSeleccionado(): File? {
        val modelo = _modeloSeleccionado.value ?: return null
        return ModelDownload.archivoModelo(getApplication(), modelo)
    }

    override fun onCleared() {
        motor.liberar()
        super.onCleared()
    }

    class Factory(
        private val app: Application,
        private val gestor: GestorViewModel
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ChatViewModel(app, gestor) as T
        }
    }

    companion object {
        private val PREGUNTA_CONTACTO = listOf(
            "teléfono", "telefono", "número", "numero", "contacto",
            "proveedor", "cliente", "paciente", "dirección", "direccion",
            "correo", "email", "whatsapp", "celular"
        )
    }
}
