package com.masters.gestoria.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.masters.gestoria.data.Contacto
import com.masters.gestoria.data.ContactoPrivado
import com.masters.gestoria.data.ContactoPrivadoClaro
import com.masters.gestoria.data.Crypto
import com.masters.gestoria.data.GestorDatabase
import com.masters.gestoria.data.Lista
import com.masters.gestoria.data.PrivateListManager
import com.masters.gestoria.device.DeviceChecker
import com.masters.gestoria.device.DeviceInfo
import com.masters.gestoria.license.LicenseManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.UUID

sealed class Pantalla {
    object Activacion : Pantalla()
    object Chat : Pantalla()
    object Agenda : Pantalla()
    object Privada : Pantalla()
    object Equipo : Pantalla()
    data class ListaDetalle(val listaId: String) : Pantalla()
    data class FormContacto(val listaId: String, val contactoId: String? = null) : Pantalla()
    data class FormPrivado(val contactoId: String? = null) : Pantalla()
}

enum class EstadoPrivada { SIN_CONTRASENA, BLOQUEADA, DESBLOQUEADA }

/**
 * Resultado de la búsqueda RAG del chat.
 * - contactos: contactos normales que coinciden (hasta 5 por tokens,
 *   hasta 10 si se pidió una lista entera).
 * - privados: contactos de la lista privada, SOLO si está desbloqueada
 *   en esta sesión.
 * - esPreguntaContacto: la pregunta pide datos de la agenda; entonces
 *   la respuesta es directa, sin pasar por el modelo.
 * - esPreguntaLista: se pidió una lista entera.
 * - listaNombre: nombre de la lista pedida, cuando aplica.
 * - terminoBuscado: lo que se buscó, para "No encontré a ... en tu agenda."
 * - nombresLista: listaId -> nombre de lista, para marcar cada ficha.
 * - hayMasEnLista: la lista pedida tiene más de 10 contactos.
 */
data class ResultadoRag(
    val contactos: List<Contacto>,
    val privados: List<ContactoPrivadoClaro>,
    val esPreguntaContacto: Boolean,
    val esPreguntaLista: Boolean = false,
    val listaNombre: String? = null,
    val terminoBuscado: String = "",
    val nombresLista: Map<String, String> = emptyMap(),
    val hayMasEnLista: Boolean = false
)

// Palabras sin contenido para buscar: verbos y artículos de la pregunta,
// saludos y palabras comunes; no son el nombre del contacto. Se comparan
// sin acentos y en minúsculas.
private val STOPWORDS = setOf(
    "a", "al", "algun", "alguna", "algunos", "algunas", "alguien", "algo",
    "ahora", "aun", "ayer", "ayuda", "bien", "buenas", "buenos", "busca",
    "buscame", "buscar", "claro", "como", "con", "cuenta", "cuentame",
    "cual", "cuales", "cuando", "cuanto", "cuanta", "cuantos", "cuantas",
    "dame", "de", "del", "dias", "dime", "disculpa", "donde", "el", "en",
    "ensename", "encuentra", "entonces", "es", "esa", "ese",
    "esta", "este", "estas", "estos", "explica", "explicame", "favor",
    "gracias", "hay", "hola", "hoy", "la", "las", "le", "les", "lo",
    "los", "luego", "mal", "manana", "mas", "me", "menos", "menu", "mi",
    "mis", "muestra", "muestrame", "muy", "no", "noches", "nueva",
    "nuevo", "o", "ok", "opciones", "oye", "para", "pasame", "perdon",
    "por", "porfa", "porque", "pues", "que", "quien", "quienes", "se",
    "si", "solo", "solamente", "son", "su", "sus", "tambien", "tampoco",
    "tardes", "te", "tengo", "tiene", "tienen", "tienes", "tu", "tus",
    "un", "una", "unos", "unas", "vale", "y", "ya",
    // Tipo de lista y campo: no son el nombre buscado.
    "cliente", "clientes", "proveedor", "proveedores", "paciente",
    "pacientes", "contacto", "contactos", "telefono", "numero",
    "correo", "email", "direccion", "whatsapp", "celular", "datos",
    "lista", "todos", "todas"
)

// Verbos que delatan que se está buscando a alguien.
private val VERBOS_BUSQUEDA = setOf(
    "buscame", "busca", "buscar", "dame", "dime", "muestrame",
    "muestra", "ensename", "pasame", "encuentra",
    "tienes", "hay", "quien", "quienes"
)

// Palabras de pregunta con contenido ("qué le digo..."): con ellas la
// pregunta ya no es una búsqueda directa, aunque traiga un verbo.
private val PALABRAS_CONTENIDO = setOf(
    "que", "como", "cuando", "donde", "cuanto", "cuanta",
    "cuantos", "cuantas", "porque"
)

// Campos de contacto que delatan una pregunta de agenda.
private val CAMPOS_CONTACTO = setOf(
    "telefono", "numero", "correo", "email", "direccion",
    "whatsapp", "celular", "contacto", "datos"
)

// Palabra de tipo de lista -> tipo de Lista.
private val TIPOS_LISTA = mapOf(
    "clientes" to "CLIENTES", "cliente" to "CLIENTES",
    "proveedores" to "PROVEEDORES", "proveedor" to "PROVEEDORES",
    "pacientes" to "PACIENTES", "paciente" to "PACIENTES",
    "contactos" to "CONTACTOS", "contacto" to "CONTACTOS"
)

class GestorViewModel(app: Application) : AndroidViewModel(app) {
    private val db = GestorDatabase.get(app)
    private val dao = db.gestorDao()
    val privateManager = PrivateListManager(app)

    // Navegación: pila simple de pantallas. La principal es el Chat.
    private val _pila = MutableStateFlow<List<Pantalla>>(listOf(Pantalla.Chat))
    val pila: StateFlow<List<Pantalla>> = _pila.asStateFlow()
    val pantallaActual: Pantalla get() = _pila.value.last()

    fun navegar(p: Pantalla) {
        _pila.value = _pila.value + p
    }

    fun atras() {
        if (_pila.value.size > 1) _pila.value = _pila.value.dropLast(1)
    }

    fun irRaiz(p: Pantalla) {
        _pila.value = listOf(p)
    }

    // Licencia
    private val _activada = MutableStateFlow(LicenseManager.isActivated(app))
    val activada: StateFlow<Boolean> = _activada.asStateFlow()
    val codigoEquipo: String = LicenseManager.deviceCode(app)

    fun activarLicencia(clave: String): Boolean {
        val ok = LicenseManager.activate(getApplication(), clave)
        if (ok) _activada.value = true
        return ok
    }

    // Listas
    val listas: StateFlow<List<Lista>> = dao.getListas()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun contactosDeLista(listaId: String): Flow<List<Contacto>> =
        dao.getContactosDeLista(listaId)

    init {
        viewModelScope.launch {
            if (dao.countListas() == 0) {
                // Listas base de la especificación (§ 3.2).
                listOf(
                    Lista(id = nuevoId(), nombre = "Contactos", tipo = "CONTACTOS"),
                    Lista(id = nuevoId(), nombre = "Clientes", tipo = "CLIENTES"),
                    Lista(id = nuevoId(), nombre = "Proveedores", tipo = "PROVEEDORES"),
                    Lista(id = nuevoId(), nombre = "Pacientes", tipo = "PACIENTES")
                ).forEach { dao.insertLista(it) }
            }
        }
    }

    fun crearLista(nombre: String, tipo: String) {
        viewModelScope.launch {
            dao.insertLista(Lista(id = nuevoId(), nombre = nombre.trim(), tipo = tipo))
        }
    }

    fun borrarLista(lista: Lista) {
        viewModelScope.launch { dao.deleteLista(lista) }
    }

    // Contactos normales
    fun guardarContacto(contacto: Contacto) {
        viewModelScope.launch {
            val existente = dao.getContacto(contacto.id)
            if (existente == null) dao.insertContacto(contacto)
            else dao.updateContacto(contacto.copy(modificadoEn = System.currentTimeMillis()))
        }
    }

    fun borrarContacto(contacto: Contacto) {
        viewModelScope.launch { dao.deleteContacto(contacto) }
    }

    suspend fun contactoPorId(id: String): Contacto? = dao.getContacto(id)

    // Búsqueda (FTS; si falla, LIKE). Solo busca en contactos normales:
    // la lista privada nunca entra en búsquedas mientras está bloqueada.
    private val _resultadosBusqueda = MutableStateFlow<List<Contacto>?>(null)
    val resultadosBusqueda: StateFlow<List<Contacto>?> = _resultadosBusqueda.asStateFlow()

    fun buscar(texto: String) {
        viewModelScope.launch {
            val limpio = texto.trim()
            if (limpio.isEmpty()) {
                _resultadosBusqueda.value = null
                return@launch
            }
            val fts = limpio.split("\\s+".toRegex())
                .map { it.filter { c -> c.isLetterOrDigit() } }
                .filter { it.isNotEmpty() }
                .joinToString(" ") { "$it*" }
            _resultadosBusqueda.value = try {
                dao.buscarContactosFts(fts)
            } catch (e: Exception) {
                try {
                    dao.buscarContactosLike(limpio)
                } catch (e2: Exception) {
                    emptyList()
                }
            }
        }
    }

    fun limpiarBusqueda() {
        _resultadosBusqueda.value = null
    }

    /**
     * Búsqueda para el RAG del chat (Fase 2, corregida). El FTS viejo
     * metía TODAS las palabras de la pregunta en un MATCH con AND
     * implícito ("Búscame* a* Juan* Llanas*" nunca coincidía con
     * nada) y el índice FTS no tiene apellidos, así que "Llanas" no
     * podía coincidir nunca. Ahora se tokeniza la pregunta, se quitan
     * las palabras vacías y se busca cada token por separado con LIKE
     * (nombre, apellidos, teléfono, email, dirección y notas); los
     * resultados se juntan y se ordenan por cuántos tokens coincidió
     * cada contacto. Si se pide una lista entera ("quiénes son mis
     * clientes"), se devuelven sus contactos, hasta 10.
     * La lista privada solo entra si está desbloqueada en esta sesión.
     */
    suspend fun buscarParaChat(texto: String): ResultadoRag {
        val limpio = texto.trim()
        if (limpio.isEmpty()) return ResultadoRag(emptyList(), emptyList(), false)
        val norm = normalizar(limpio)
        val palabras = norm.split(" ").filter { it.isNotEmpty() }
        val tokens = tokenizar(limpio)

        // Listas y sus nombres (para marcar cada ficha con su lista).
        val listas = try {
            dao.getListasNormalesOnce()
        } catch (e: Exception) {
            emptyList()
        }
        val nombresLista = listas.associate { it.id to it.nombre }

        // 1. ¿Pide una lista entera? Solo si no hay un nombre concreto
        // en la pregunta ("quiénes son mis clientes" no tiene nombre;
        // "búscame a Juan, es de mis contactos" sí lo tiene).
        val tipoLista = detectarTipoLista(norm, palabras, tokens, listas)
        if (tipoLista != null) {
            val lista = listas.firstOrNull { it.tipo == tipoLista }
                ?: listas.firstOrNull { normalizar(it.nombre) == normalizar(tipoLista) }
            val todos = lista?.let {
                try {
                    dao.getContactosDeListaOnce(it.id)
                } catch (e: Exception) {
                    emptyList()
                }
            } ?: emptyList()
            val privados = if (tipoLista == "CONTACTOS" || norm.contains("privad")) {
                contactosPrivadosDesbloqueados().take(10)
            } else {
                emptyList()
            }
            return ResultadoRag(
                contactos = todos.take(10),
                privados = privados,
                esPreguntaContacto = true,
                esPreguntaLista = true,
                listaNombre = lista?.nombre,
                terminoBuscado = lista?.nombre ?: tipoLista,
                nombresLista = nombresLista,
                hayMasEnLista = todos.size > 10
            )
        }

        // 2. ¿Es pregunta de contactos? Campo ("teléfono", "correo"...),
        // verbo de búsqueda ("búscame", "dame"...) sin pregunta de
        // contenido ("qué le digo..."), o solo el nombre ("Juan Llanas").
        val tieneCampo = CAMPOS_CONTACTO.any { palabras.contains(it) }
        val tieneVerbo = VERBOS_BUSQUEDA.any { palabras.contains(it) }
        val tieneContenido = PALABRAS_CONTENIDO.any { palabras.contains(it) }
        val soloNombre = tokens.isNotEmpty() && tokens.size == palabras.size
        val esPreguntaContacto = tieneCampo || (tieneVerbo && !tieneContenido) || soloNombre

        // 3. Búsqueda por token con LIKE: un punto por cada token que
        // coincide con el contacto; se ordena por puntos y luego por nombre.
        val puntaje = mutableMapOf<String, Int>()
        val porId = mutableMapOf<String, Contacto>()
        for (token in tokens) {
            val variantes = linkedSetOf(token, sinAcentos(token))
                .filter { it.length >= 3 }
            val idsToken = mutableSetOf<String>()
            for (variante in variantes) {
                try {
                    for (c in dao.buscarContactosLikeToken(variante)) {
                        idsToken.add(c.id)
                        porId[c.id] = c
                    }
                } catch (e: Exception) {
                    // Si un token falla, los demás siguen buscando.
                }
            }
            for (id in idsToken) puntaje[id] = (puntaje[id] ?: 0) + 1
        }
        val contactos = puntaje.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy {
                        val c = porId[it.key]
                        "${c?.nombre.orEmpty()} ${c?.apellidos.orEmpty()}".lowercase()
                    }
            )
            .take(5)
            .mapNotNull { porId[it.key] }

        // 4. Privados desbloqueados que coincidan con algún token.
        val privados = contactosPrivadosDesbloqueados()
            .filter { c ->
                val textoPrivado = normalizar(
                    "${c.nombre} ${c.apellidos} ${c.telefono} ${c.email} " +
                        "${c.direccion} ${c.notas}"
                )
                tokens.any { t -> textoPrivado.contains(sinAcentos(t).lowercase()) }
            }.take(3)

        return ResultadoRag(
            contactos = contactos,
            privados = privados,
            esPreguntaContacto = esPreguntaContacto,
            terminoBuscado = tokens.joinToString(" "),
            nombresLista = nombresLista
        )
    }

    /**
     * Detecta si la pregunta pide una lista entera y devuelve su tipo
     * (CLIENTES, PROVEEDORES, PACIENTES, CONTACTOS) o el nombre de una
     * lista personalizada. Si no es pregunta de lista, devuelve null.
     * Regla: tiene que nombrar el tipo y no traer un nombre concreto
     * (los tokens vacíos delatan "quiénes son mis clientes"); las
     * personalizadas se piden por nombre con la palabra "lista".
     */
    private fun detectarTipoLista(
        norm: String,
        palabras: List<String>,
        tokens: List<String>,
        listas: List<Lista>
    ): String? {
        if (tokens.isEmpty()) {
            for ((palabra, tipo) in TIPOS_LISTA) {
                if (palabras.contains(palabra)) return tipo
            }
        }
        if (norm.contains("lista")) {
            for (lista in listas) {
                if (lista.tipo != "PERSONALIZADA") continue
                val nombreNorm = normalizar(lista.nombre)
                if (nombreNorm.split(" ").any { it.length >= 3 && palabras.contains(it) }) {
                    return lista.nombre
                }
            }
        }
        return null
    }

    /** Minúsculas, sin acentos ni signos, con un solo espacio entre palabras. */
    private fun normalizar(texto: String): String =
        sinAcentos(texto.lowercase())
            .replace("[^a-z0-9 ]".toRegex(), " ")
            .split("\\s+".toRegex())
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    private fun sinAcentos(texto: String): String =
        Normalizer.normalize(texto, Normalizer.Form.NFD)
            .replace("\\p{Mn}+".toRegex(), "")

    /**
     * Palabras con contenido de la pregunta: se quitan las palabras
     * vacías y las de menos de 3 letras. El token conserva su escritura
     * original para buscarlo con LIKE (así "José" coincide con "José").
     */
    private fun tokenizar(texto: String): List<String> =
        texto.split("\\s+".toRegex())
            .map { it.filter { c -> c.isLetterOrDigit() } }
            .filter { it.isNotEmpty() }
            .filter { sinAcentos(it).lowercase() !in STOPWORDS }
            .filter { it.length >= 3 }

    /**
     * Contactos privados ya descifrados, SOLO si la lista está desbloqueada
     * en esta sesión. Si está bloqueada, devuelve lista vacía: el chat no
     * ve nunca los datos privados bloqueados.
     */
    fun contactosPrivadosDesbloqueados(): List<ContactoPrivadoClaro> =
        if (estadoPrivada.value == EstadoPrivada.DESBLOQUEADA) {
            contactosPrivados.value
        } else {
            emptyList()
        }

    // Lista privada
    private val _estadoPrivada = MutableStateFlow(
        if (privateManager.hasPassword()) EstadoPrivada.BLOQUEADA
        else EstadoPrivada.SIN_CONTRASENA
    )
    val estadoPrivada: StateFlow<EstadoPrivada> = _estadoPrivada.asStateFlow()

    private val _contactosPrivados = MutableStateFlow<List<ContactoPrivadoClaro>>(emptyList())
    val contactosPrivados: StateFlow<List<ContactoPrivadoClaro>> = _contactosPrivados.asStateFlow()

    fun crearContrasenaPrivada(password: CharArray): Boolean {
        val ok = privateManager.setPassword(password)
        if (ok) {
            _estadoPrivada.value = EstadoPrivada.DESBLOQUEADA
            refrescarPrivados()
        }
        return ok
    }

    fun desbloquearPrivada(password: CharArray): Boolean {
        val ok = privateManager.unlock(password)
        if (ok) {
            _estadoPrivada.value = EstadoPrivada.DESBLOQUEADA
            refrescarPrivados()
        }
        return ok
    }

    fun bloquearPrivada() {
        privateManager.lock()
        _contactosPrivados.value = emptyList()
        _estadoPrivada.value = EstadoPrivada.BLOQUEADA
    }

    fun refrescarPrivados() {
        val key = privateManager.key() ?: run {
            _estadoPrivada.value = EstadoPrivada.BLOQUEADA
            _contactosPrivados.value = emptyList()
            return
        }
        viewModelScope.launch {
            _contactosPrivados.value = dao.getContactosPrivados().map { c ->
                ContactoPrivadoClaro(
                    id = c.id,
                    nombre = Crypto.decryptField(c.nombreEnc, key),
                    apellidos = Crypto.decryptField(c.apellidosEnc, key),
                    telefono = Crypto.decryptField(c.telefonoEnc, key),
                    email = Crypto.decryptField(c.emailEnc, key),
                    direccion = Crypto.decryptField(c.direccionEnc, key),
                    ubicacionTexto = Crypto.decryptField(c.ubicacionEnc, key),
                    notas = Crypto.decryptField(c.notasEnc, key),
                    tieneWhatsapp = c.tieneWhatsapp,
                    creadoEn = c.creadoEn,
                    modificadoEn = c.modificadoEn
                )
            }
        }
    }

    fun guardarContactoPrivado(claro: ContactoPrivadoClaro) {
        val key = privateManager.key() ?: return
        viewModelScope.launch {
            val existente = dao.getContactoPrivado(claro.id)
            val cifrado = ContactoPrivado(
                id = claro.id,
                nombreEnc = Crypto.encryptField(claro.nombre, key),
                apellidosEnc = Crypto.encryptField(claro.apellidos, key),
                telefonoEnc = Crypto.encryptField(claro.telefono, key),
                emailEnc = Crypto.encryptField(claro.email, key),
                direccionEnc = Crypto.encryptField(claro.direccion, key),
                ubicacionEnc = Crypto.encryptField(claro.ubicacionTexto, key),
                notasEnc = Crypto.encryptField(claro.notas, key),
                tieneWhatsapp = claro.tieneWhatsapp,
                creadoEn = claro.creadoEn,
                modificadoEn = System.currentTimeMillis()
            )
            if (existente == null) dao.insertContactoPrivado(cifrado)
            else dao.updateContactoPrivado(cifrado)
            refrescarPrivados()
        }
    }

    fun borrarContactoPrivado(claro: ContactoPrivadoClaro) {
        viewModelScope.launch {
            dao.getContactoPrivado(claro.id)?.let { dao.deleteContactoPrivado(it) }
            refrescarPrivados()
        }
    }

    // Chequeo del equipo (números reales, leídos en el momento).
    private val _deviceInfo = MutableStateFlow<DeviceInfo?>(null)
    val deviceInfo: StateFlow<DeviceInfo?> = _deviceInfo.asStateFlow()

    fun cargarEquipo() {
        viewModelScope.launch {
            _deviceInfo.value = DeviceChecker.read(getApplication())
        }
    }

    companion object {
        fun nuevoId(): String = UUID.randomUUID().toString()
    }

    class Factory(private val app: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GestorViewModel(app) as T
        }
    }
}
