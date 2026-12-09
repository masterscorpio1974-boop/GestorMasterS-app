package com.masters.gestoria.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.masters.gestoria.data.Contacto
import com.masters.gestoria.data.ContactoPrivadoClaro

// ---------------------------------------------------------------------------
// Contactos de una lista, con búsqueda.
// ---------------------------------------------------------------------------
@Composable
fun ListaDetalleScreen(viewModel: GestorViewModel, listaId: String) {
    val listas by viewModel.listas.collectAsState()
    val lista = listas.firstOrNull { it.id == listaId }
    val contactos by remember(listaId) { viewModel.contactosDeLista(listaId) }
        .collectAsState(initial = emptyList())
    val resultados by viewModel.resultadosBusqueda.collectAsState()
    var textoBusqueda by remember { mutableStateOf("") }
    var contactoABorrar by remember { mutableStateOf<Contacto?>(null) }

    LaunchedEffect(listaId) { viewModel.limpiarBusqueda() }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = {
                viewModel.navegar(Pantalla.FormContacto(listaId, null))
            }) {
                Icon(Icons.Filled.Add, contentDescription = "Nuevo contacto")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { viewModel.atras() }) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Atrás")
                }
                Text(
                    lista?.nombre ?: "Lista",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            OutlinedTextField(
                value = textoBusqueda,
                onValueChange = {
                    textoBusqueda = it
                    viewModel.buscar(it)
                },
                label = { Text("Buscar en la agenda") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))

            val mostrar = resultados ?: contactos
            if (mostrar.isEmpty()) {
                Text(
                    if (resultados != null) "No se encontró nada."
                    else "Todavía no hay contactos en esta lista."
                )
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(mostrar, key = { it.id }) { c ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.navegar(Pantalla.FormContacto(listaId, c.id))
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    listOf(c.nombre, c.apellidos).filter { it.isNotBlank() }
                                        .joinToString(" ").ifBlank { "(Sin nombre)" },
                                    fontWeight = FontWeight.Bold
                                )
                                if (c.telefono.isNotBlank()) Text(c.telefono)
                                if (c.email.isNotBlank()) Text(c.email)
                            }
                            IconButton(onClick = { contactoABorrar = c }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Borrar")
                            }
                        }
                    }
                }
            }
        }
    }

    contactoABorrar?.let { c ->
        AlertDialog(
            onDismissRequest = { contactoABorrar = null },
            title = { Text("Borrar contacto") },
            text = { Text("Se borra a ${c.nombre} ${c.apellidos}. Esto no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.borrarContacto(c)
                    contactoABorrar = null
                }) { Text("Borrar") }
            },
            dismissButton = {
                TextButton(onClick = { contactoABorrar = null }) { Text("Cancelar") }
            }
        )
    }
}

// ---------------------------------------------------------------------------
// Alta / edición de un contacto normal.
// ---------------------------------------------------------------------------
@Composable
fun FormContactoScreen(viewModel: GestorViewModel, listaId: String, contactoId: String?) {
    var cargado by remember { mutableStateOf<Contacto?>(null) }
    var nombre by remember { mutableStateOf("") }
    var apellidos by remember { mutableStateOf("") }
    var telefono by remember { mutableStateOf("") }
    var tieneWhatsapp by remember { mutableStateOf(false) }
    var numeroWhatsapp by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var direccion by remember { mutableStateOf("") }
    var ubicacion by remember { mutableStateOf("") }
    var notas by remember { mutableStateOf("") }

    LaunchedEffect(contactoId) {
        if (contactoId != null) {
            viewModel.contactoPorId(contactoId)?.let { c ->
                cargado = c
                nombre = c.nombre
                apellidos = c.apellidos
                telefono = c.telefono
                tieneWhatsapp = c.tieneWhatsapp
                numeroWhatsapp = c.numeroWhatsapp
                email = c.email
                direccion = c.direccion
                ubicacion = c.ubicacionTexto
                notas = c.notas
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { viewModel.atras() }) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Atrás")
            }
            Text(
                if (contactoId == null) "Nuevo contacto" else "Editar contacto",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                OutlinedTextField(
                    value = nombre, onValueChange = { nombre = it },
                    label = { Text("Nombre *") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apellidos, onValueChange = { apellidos = it },
                    label = { Text("Apellidos") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = telefono, onValueChange = { telefono = it },
                    label = { Text("Teléfono") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Tiene WhatsApp", Modifier.weight(1f))
                    Switch(checked = tieneWhatsapp, onCheckedChange = { tieneWhatsapp = it })
                }
                if (tieneWhatsapp) {
                    OutlinedTextField(
                        value = numeroWhatsapp, onValueChange = { numeroWhatsapp = it },
                        label = { Text("Número de WhatsApp") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = email, onValueChange = { email = it },
                    label = { Text("Email") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = direccion, onValueChange = { direccion = it },
                    label = { Text("Dirección") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ubicacion, onValueChange = { ubicacion = it },
                    label = { Text("Ubicación (texto o link de Maps)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notas, onValueChange = { notas = it },
                    label = { Text("Notas") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    enabled = nombre.isNotBlank(),
                    onClick = {
                        val ahora = System.currentTimeMillis()
                        viewModel.guardarContacto(
                            Contacto(
                                id = cargado?.id ?: GestorViewModel.nuevoId(),
                                listaId = listaId,
                                nombre = nombre.trim(),
                                apellidos = apellidos.trim(),
                                telefono = telefono.trim(),
                                tieneWhatsapp = tieneWhatsapp,
                                numeroWhatsapp = numeroWhatsapp.trim(),
                                email = email.trim(),
                                direccion = direccion.trim(),
                                ubicacionTexto = ubicacion.trim(),
                                notas = notas.trim(),
                                creadoEn = cargado?.creadoEn ?: ahora,
                                modificadoEn = ahora
                            )
                        )
                        viewModel.atras()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Guardar") }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Alta / edición de un contacto privado (se cifra al guardar).
// ---------------------------------------------------------------------------
@Composable
fun FormPrivadoScreen(viewModel: GestorViewModel, contactoId: String?) {
    val contactos by viewModel.contactosPrivados.collectAsState()
    var nombre by remember { mutableStateOf("") }
    var apellidos by remember { mutableStateOf("") }
    var telefono by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var direccion by remember { mutableStateOf("") }
    var ubicacion by remember { mutableStateOf("") }
    var notas by remember { mutableStateOf("") }
    var tieneWhatsapp by remember { mutableStateOf(false) }
    var cargado by remember { mutableStateOf<ContactoPrivadoClaro?>(null) }

    LaunchedEffect(contactoId) {
        if (contactoId != null) {
            contactos.firstOrNull { it.id == contactoId }?.let { c ->
                cargado = c
                nombre = c.nombre
                apellidos = c.apellidos
                telefono = c.telefono
                email = c.email
                direccion = c.direccion
                ubicacion = c.ubicacionTexto
                notas = c.notas
                tieneWhatsapp = c.tieneWhatsapp
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { viewModel.atras() }) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Atrás")
            }
            Text(
                if (contactoId == null) "Nuevo contacto privado" else "Editar contacto privado",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }
        Text("Todo lo que escribas aquí se guarda cifrado con tu contraseña.")
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                OutlinedTextField(
                    value = nombre, onValueChange = { nombre = it },
                    label = { Text("Nombre *") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apellidos, onValueChange = { apellidos = it },
                    label = { Text("Apellidos") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = telefono, onValueChange = { telefono = it },
                    label = { Text("Teléfono") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Tiene WhatsApp", Modifier.weight(1f))
                    Switch(checked = tieneWhatsapp, onCheckedChange = { tieneWhatsapp = it })
                }
                OutlinedTextField(
                    value = email, onValueChange = { email = it },
                    label = { Text("Email") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = direccion, onValueChange = { direccion = it },
                    label = { Text("Dirección") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ubicacion, onValueChange = { ubicacion = it },
                    label = { Text("Ubicación") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notas, onValueChange = { notas = it },
                    label = { Text("Notas") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    enabled = nombre.isNotBlank(),
                    onClick = {
                        val ahora = System.currentTimeMillis()
                        viewModel.guardarContactoPrivado(
                            ContactoPrivadoClaro(
                                id = cargado?.id ?: GestorViewModel.nuevoId(),
                                nombre = nombre.trim(),
                                apellidos = apellidos.trim(),
                                telefono = telefono.trim(),
                                email = email.trim(),
                                direccion = direccion.trim(),
                                ubicacionTexto = ubicacion.trim(),
                                notas = notas.trim(),
                                tieneWhatsapp = tieneWhatsapp,
                                creadoEn = cargado?.creadoEn ?: ahora,
                                modificadoEn = ahora
                            )
                        )
                        viewModel.atras()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Guardar cifrado") }
            }
        }
    }
}
