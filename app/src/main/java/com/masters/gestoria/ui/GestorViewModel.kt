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
     * Búsqueda para el RAG del chat (Fase 2): devuelve hasta 5 contactos
     * normales que coincidan con la pregunta. Es la misma búsqueda FTS de
     * la agenda; la lista privada NUNCA entra aquí.
     */
    suspend fun buscarParaChat(texto: String): List<Contacto> {
        val limpio = texto.trim()
        if (limpio.isEmpty()) return emptyList()
        val fts = limpio.split("\\s+".toRegex())
            .map { it.filter { c -> c.isLetterOrDigit() } }
            .filter { it.isNotEmpty() }
            .joinToString(" ") { "$it*" }
        return try {
            dao.buscarContactosFts(fts).take(5)
        } catch (e: Exception) {
            try {
                dao.buscarContactosLike(limpio).take(5)
            } catch (e2: Exception) {
                emptyList()
            }
        }
    }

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
