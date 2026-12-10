package com.masters.gestoria.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.masters.gestoria.R
import com.masters.gestoria.data.Lista
import com.masters.gestoria.device.bytesAGb
import com.masters.gestoria.llm.ChatViewModel

@Composable
fun GestorApp(viewModel: GestorViewModel, chatViewModel: ChatViewModel) {
    val activada by viewModel.activada.collectAsState()
    val pila by viewModel.pila.collectAsState()
    val actual = pila.last()

    BackHandler(enabled = pila.size > 1) { viewModel.atras() }

    if (!activada) {
        ActivacionScreen(viewModel)
        return
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = actual is Pantalla.Chat,
                    onClick = { viewModel.irRaiz(Pantalla.Chat) },
                    icon = { Icon(Icons.Filled.Chat, contentDescription = "Chat con la IA") },
                    label = { Text("Chat") }
                )
                NavigationBarItem(
                    selected = actual is Pantalla.Agenda || actual is Pantalla.ListaDetalle || actual is Pantalla.FormContacto,
                    onClick = { viewModel.irRaiz(Pantalla.Agenda) },
                    icon = { Icon(Icons.Filled.List, contentDescription = "Agenda") },
                    label = { Text("Agenda") }
                )
                NavigationBarItem(
                    selected = actual is Pantalla.Privada || actual is Pantalla.FormPrivado,
                    onClick = { viewModel.irRaiz(Pantalla.Privada) },
                    icon = { Icon(Icons.Filled.Lock, contentDescription = "Lista privada") },
                    label = { Text("Privada") }
                )
                NavigationBarItem(
                    selected = actual is Pantalla.Equipo,
                    onClick = {
                        viewModel.cargarEquipo()
                        viewModel.irRaiz(Pantalla.Equipo)
                    },
                    icon = { Icon(Icons.Filled.Memory, contentDescription = "Equipo") },
                    label = { Text("Equipo") }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            CabeceraGestorIA()
            when (val p = actual) {
                is Pantalla.Chat -> ChatScreen(chatViewModel)
                is Pantalla.Agenda -> AgendaScreen(viewModel)
                is Pantalla.Privada -> PrivadaScreen(viewModel)
                is Pantalla.Equipo -> EquipoScreen(viewModel, chatViewModel)
                is Pantalla.ListaDetalle -> ListaDetalleScreen(viewModel, p.listaId)
                is Pantalla.FormContacto -> FormContactoScreen(viewModel, p.listaId, p.contactoId)
                is Pantalla.FormPrivado -> FormPrivadoScreen(viewModel, p.contactoId)
                is Pantalla.Activacion -> ActivacionScreen(viewModel)
            }
        }
    }
}

/**
 * Cabecera con el logo real de MASTER S (la S roja con la cara) y el nombre
 * de la app. Usa el PNG que MASTER S subió a res/drawable/logo_gestoria.png.
 */
@Composable
private fun CabeceraGestorIA() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.drawable.logo_gestoria),
            contentDescription = "Logo de GestorIA",
            modifier = Modifier.size(44.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = "GestorIA",
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "by MASTER S · tu asistente con IA local",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Activación por licencia (mismo esquema que préstamos-app).
// ---------------------------------------------------------------------------
@Composable
fun ActivacionScreen(viewModel: GestorViewModel) {
    var clave by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "GestorIA by MASTER S",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Agenda con IA local. Para usarla necesitas tu clave de activación. " +
                "La clave es por equipo: solo sirve en este teléfono.",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(24.dp))
        Text("Código de este equipo:", fontWeight = FontWeight.Bold)
        SelectionContainer {
            Text(
                viewModel.codigoEquipo,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            "Pásale este código a quien te vendió la app y te dará tu clave.",
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = clave,
            onValueChange = { clave = it; error = "" },
            label = { Text("Clave de activación (XXXX-XXXX)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (error.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(error, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                if (viewModel.activarLicencia(clave)) {
                    viewModel.irRaiz(Pantalla.Agenda)
                } else {
                    error = "Clave incorrecta para este equipo. Revísala y vuelve a intentar."
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.Check, contentDescription = null)
            Text("  Activar")
        }
    }
}

// ---------------------------------------------------------------------------
// Agenda: listas.
// ---------------------------------------------------------------------------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgendaScreen(viewModel: GestorViewModel) {
    val listas by viewModel.listas.collectAsState()
    var mostrarNueva by remember { mutableStateOf(false) }
    var listaABorrar by remember { mutableStateOf<Lista?>(null) }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { mostrarNueva = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Nueva lista")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Text(
                "Agenda",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Toca una lista para ver sus contactos.",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(12.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listas, key = { it.id }) { lista ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.navegar(Pantalla.ListaDetalle(lista.id)) },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                iconoLista(lista.tipo),
                                contentDescription = null,
                                modifier = Modifier.size(28.dp)
                            )
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(lista.nombre, fontWeight = FontWeight.Bold)
                                Text(
                                    nombreTipo(lista.tipo),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            IconButton(onClick = { listaABorrar = lista }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Borrar lista")
                            }
                        }
                    }
                }
            }
        }
    }

    if (mostrarNueva) DialogoNuevaLista(viewModel) { mostrarNueva = false }

    listaABorrar?.let { lista ->
        AlertDialog(
            onDismissRequest = { listaABorrar = null },
            title = { Text("Borrar lista") },
            text = {
                Text(
                    "Se borra la lista \"${lista.nombre}\" con TODOS sus contactos. " +
                        "Esto no se puede deshacer."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.borrarLista(lista)
                    listaABorrar = null
                }) { Text("Borrar") }
            },
            dismissButton = {
                TextButton(onClick = { listaABorrar = null }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun DialogoNuevaLista(viewModel: GestorViewModel, onCerrar: () -> Unit) {
    var nombre by remember { mutableStateOf("") }
    var tipo by remember { mutableStateOf("PERSONALIZADA") }
    val tipos = listOf("CONTACTOS", "CLIENTES", "PROVEEDORES", "PACIENTES", "PERSONALIZADA")

    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("Nueva lista") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = nombre,
                    onValueChange = { nombre = it },
                    label = { Text("Nombre de la lista") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Tipo:", fontWeight = FontWeight.Bold)
                tipos.forEach { t ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { tipo = t }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (tipo == t) Icons.Filled.Check else Icons.Filled.List,
                            contentDescription = null
                        )
                        Text("  ${nombreTipo(t)}")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = nombre.isNotBlank(),
                onClick = {
                    viewModel.crearLista(nombre, tipo)
                    onCerrar()
                }
            ) { Text("Crear") }
        },
        dismissButton = {
            TextButton(onClick = onCerrar) { Text("Cancelar") }
        }
    )
}

private fun iconoLista(tipo: String) = when (tipo) {
    "CONTACTOS" -> Icons.Filled.People
    "CLIENTES" -> Icons.Filled.Person
    "PROVEEDORES" -> Icons.Filled.Business
    "PACIENTES" -> Icons.Filled.Favorite
    else -> Icons.Filled.List
}

private fun nombreTipo(tipo: String) = when (tipo) {
    "CONTACTOS" -> "Contactos"
    "CLIENTES" -> "Clientes"
    "PROVEEDORES" -> "Proveedores"
    "PACIENTES" -> "Pacientes"
    else -> "Lista personalizada"
}

// ---------------------------------------------------------------------------
// Equipo: chequeo real (RAM, almacenamiento, CPU). Nada simulado.
// ---------------------------------------------------------------------------
@Composable
fun EquipoScreen(viewModel: GestorViewModel, chatViewModel: ChatViewModel) {
    val info by viewModel.deviceInfo.collectAsState()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                "Tu equipo",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text("Números reales, leídos de este teléfono ahora mismo.")
        }

        val i = info
        if (i == null) {
            item { Text("Leyendo datos del equipo…") }
        } else {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilaEquipo(Icons.Filled.Phone, "Modelo", "${i.fabricante} ${i.modelo}")
                        FilaEquipo(Icons.Filled.Phone, "Android", i.androidVersion)
                        FilaEquipo(
                            Icons.Filled.Memory, "RAM total",
                            "${bytesAGb(i.ramTotalBytes)} (${bytesAGb(i.ramLibreBytes)} libres)"
                        )
                        FilaEquipo(
                            Icons.Filled.Storage, "Almacenamiento libre",
                            "${bytesAGb(i.almacenamientoLibreBytes)} de ${bytesAGb(i.almacenamientoTotalBytes)}"
                        )
                        FilaEquipo(Icons.Filled.Memory, "Núcleos de CPU", "${i.nucleosCpu} núcleos")
                        FilaEquipo(Icons.Filled.Memory, "Arquitectura", i.abi)
                        FilaEquipo(Icons.Filled.Memory, "CPU", i.cpuModelo)
                    }
                }
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Modelo de IA que te conviene:", fontWeight = FontWeight.Bold)
                        Text(i.tierModelo)
                    }
                }
            }
        }
        // Descarga y estado del modelo (Fase 2): la misma sección del Chat.
        item { SeccionModelo(chatViewModel) }
    }
}

@Composable
private fun FilaEquipo(icono: androidx.compose.ui.graphics.vector.ImageVector, etiqueta: String, valor: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icono, contentDescription = null, modifier = Modifier.size(20.dp))
        Text("  $etiqueta: ", fontWeight = FontWeight.Bold)
        Text(valor)
    }
}

// ---------------------------------------------------------------------------
// Lista privada.
// ---------------------------------------------------------------------------
@Composable
fun PrivadaScreen(viewModel: GestorViewModel) {
    val estado by viewModel.estadoPrivada.collectAsState()
    val contactos by viewModel.contactosPrivados.collectAsState()
    var password by remember { mutableStateOf("") }
    var confirmar by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(28.dp))
            Text(
                "  Lista privada",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
        }
        Text("Información sensible, cifrada con tu contraseña. Se bloquea sola a los 5 minutos.")
        Spacer(Modifier.height(16.dp))

        when (estado) {
            EstadoPrivada.SIN_CONTRASENA -> {
                Text(
                    "Todavía no tienes contraseña para la lista privada. " +
                        "Si la olvidas, esos datos NO se pueden recuperar.",
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Contraseña nueva") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmar,
                    onValueChange = { confirmar = it },
                    label = { Text("Repite la contraseña") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(12.dp))
                Button(
                    enabled = password.length >= 4 && password == confirmar,
                    onClick = {
                        if (password.length < 4) {
                            error = "La contraseña debe tener al menos 4 caracteres."
                        } else if (password != confirmar) {
                            error = "Las contraseñas no coinciden."
                        } else {
                            viewModel.crearContrasenaPrivada(password.toCharArray())
                            password = ""
                            confirmar = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Crear contraseña y abrir lista") }
            }

            EstadoPrivada.BLOQUEADA -> {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; error = "" },
                    label = { Text("Contraseña de la lista privada") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        if (!viewModel.desbloquearPrivada(password.toCharArray())) {
                            error = "Contraseña incorrecta."
                        }
                        password = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.LockOpen, contentDescription = null)
                    Text("  Desbloquear")
                }
            }

            EstadoPrivada.DESBLOQUEADA -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Desbloqueada (se bloquea sola en 5 min).", fontWeight = FontWeight.Bold)
                    TextButton(onClick = { viewModel.bloquearPrivada() }) { Text("Bloquear") }
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(contactos, key = { it.id }) { c ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.navegar(Pantalla.FormPrivado(c.id)) }
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    listOf(c.nombre, c.apellidos).filter { it.isNotBlank() }
                                        .joinToString(" ").ifBlank { "(Sin nombre)" },
                                    fontWeight = FontWeight.Bold
                                )
                                if (c.telefono.isNotBlank()) Text(c.telefono)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { viewModel.navegar(Pantalla.FormPrivado(null)) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Text("  Nuevo contacto privado")
                }
            }
        }
    }
}
