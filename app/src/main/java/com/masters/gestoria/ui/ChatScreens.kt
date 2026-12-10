package com.masters.gestoria.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.masters.gestoria.device.bytesAGb
import com.masters.gestoria.llm.ChatViewModel
import com.masters.gestoria.llm.EstadoDescarga
import com.masters.gestoria.llm.EstadoMotor
import com.masters.gestoria.llm.GgufModel
import com.masters.gestoria.llm.ModelCatalog
import com.masters.gestoria.llm.bytesAMb

/**
 * Chat con el modelo local (Fase 2). La pantalla principal de la app: el
 * modelo siempre al frente. Nada aquí es simulado: si el modelo no está
 * descargado o cargado, la pantalla lo dice y el campo de chat queda
 * bloqueado hasta que sí lo esté.
 */
@Composable
fun ChatScreen(chat: ChatViewModel) {
    val estadoMotor by chat.estadoMotor.collectAsState()
    val mensajes by chat.mensajes.collectAsState()
    val generando by chat.generando.collectAsState()
    val parcial by chat.respuestaParcial.collectAsState()
    val ultimoRag by chat.ultimoRag.collectAsState()
    val aviso by chat.aviso.collectAsState()
    var texto by remember { mutableStateOf("") }
    val listaEstado = rememberLazyListState()

    val cargado = estadoMotor is EstadoMotor.Listo

    LaunchedEffect(mensajes.size, parcial) {
        val total = mensajes.size + if (parcial.isNotBlank()) 1 else 0
        if (total > 0) listaEstado.animateScrollToItem(total - 1)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Estado del modelo, siempre visible arriba del chat.
        SeccionModelo(chat)

        if (aviso.isNotBlank()) {
            Text(
                text = aviso,
                color = MaterialTheme.colorScheme.error,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        if (!cargado) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Para hablar con la IA, primero descarga el modelo " +
                        "y toca \"Cargar modelo\". Todo corre en tu teléfono, " +
                        "sin internet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp
                )
            }
        } else {
            LazyColumn(
                state = listaEstado,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(mensajes, key = { it.id }) { mensaje ->
                    BurbujaMensaje(
                        texto = mensaje.contenido,
                        esUsuario = mensaje.rol == "user"
                    )
                }
                if (generando) {
                    item {
                        if (parcial.isNotBlank()) {
                            BurbujaMensaje(texto = parcial, esUsuario = false)
                        } else {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "GestorIA está pensando…",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
            if (ultimoRag > 0 && !generando) {
                Text(
                    text = "Usó $ultimoRag dato(s) de tu agenda para responder.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 16.dp, bottom = 4.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = texto,
                onValueChange = { texto = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        if (cargado) "Pregúntale a GestorIA…"
                        else "Descarga y carga el modelo primero"
                    )
                },
                enabled = cargado && !generando,
                singleLine = false,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (texto.isNotBlank()) {
                            chat.enviar(texto)
                            texto = ""
                        }
                    }
                ),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = {
                    if (texto.isNotBlank()) {
                        chat.enviar(texto)
                        texto = ""
                    }
                },
                enabled = cargado && !generando && texto.isNotBlank()
            ) {
                Icon(
                    Icons.Default.Send,
                    contentDescription = "Enviar",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = { chat.borrarHistorial() },
                enabled = mensajes.isNotEmpty()
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Borrar historial",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun BurbujaMensaje(texto: String, esUsuario: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (esUsuario) Arrangement.End else Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .background(
                    color = if (esUsuario) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(
                text = texto,
                color = if (esUsuario) Color.White
                else MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp
            )
        }
    }
}

/**
 * Estado del modelo + descarga. Se usa en el Chat (arriba) y en la
 * pantalla Equipo (sección de IA). Adapta su contenido:
 * - Modelo cargado: fila compacta con el nombre y botón Liberar.
 * - Modelo descargado sin cargar: botón "Cargar modelo".
 * - Sin modelo: selector + descarga real con progreso, pausa y reanudación.
 */
@Composable
fun SeccionModelo(chat: ChatViewModel) {
    val estadoMotor by chat.estadoMotor.collectAsState()
    val seleccionado by chat.modeloSeleccionado.collectAsState()
    val descargado by chat.modeloDescargado.collectAsState()
    val descarga by chat.descarga.collectAsState()
    val aviso by chat.aviso.collectAsState()
    val ram by chat.ramTotalBytes.collectAsState()

    when (val estado = estadoMotor) {
        is EstadoMotor.Listo -> {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = estado.modelo.nombre,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "IA local lista · corre en tu teléfono, sin internet",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(onClick = { chat.liberarModelo() }) {
                        Text("Liberar")
                    }
                }
            }
        }
        EstadoMotor.Cargando -> {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Cargando el modelo en memoria… esto tarda unos segundos.")
                }
            }
        }
        is EstadoMotor.Error -> {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = estado.mensaje,
                        modifier = Modifier.weight(1f),
                        fontSize = 14.sp
                    )
                    OutlinedButton(onClick = { chat.cargarModelo() }) {
                        Text("Reintentar")
                    }
                }
            }
        }
        EstadoMotor.SinModelo -> {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Modelo de IA",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "El modelo se descarga una sola vez desde Hugging Face " +
                            "y queda en tu teléfono. Después el chat funciona sin internet.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    // RAM detectada de verdad en este equipo y el motivo de
                    // la sugerencia: así se ve que la app sí la está leyendo
                    // y no es un valor fijo igual en todos los teléfonos.
                    if (ram > 0) {
                        Text(
                            text = "RAM detectada en este equipo: ${bytesAGb(ram)}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = ModelCatalog.motivoSugerencia(ram),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    for (modelo in ModelCatalog.modelos) {
                        FilaModelo(
                            modelo = modelo,
                            seleccionado = seleccionado?.id == modelo.id,
                            cabe = ram <= 0 || ModelCatalog.cabeEn(modelo, ram),
                            onSeleccionar = { chat.seleccionarModelo(modelo) }
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    when (descarga.estado) {
                        EstadoDescarga.DESCARGANDO -> {
                            LinearProgressIndicator(
                                progress = { descarga.porcentaje / 100f },
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "${bytesAMb(descarga.descargadosBytes)} de " +
                                    "${bytesAMb(descarga.totalBytes)} " +
                                    "(${descarga.porcentaje}%)",
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row {
                                OutlinedButton(onClick = { chat.pausarDescarga() }) {
                                    Icon(Icons.Default.Pause, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Pausar")
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                OutlinedButton(onClick = { chat.cancelarDescarga() }) {
                                    Icon(Icons.Default.Close, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Cancelar")
                                }
                            }
                        }
                        EstadoDescarga.PAUSADO -> {
                            Text(
                                text = descarga.mensaje,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(onClick = { chat.iniciarDescarga() }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Reanudar descarga")
                            }
                        }
                        EstadoDescarga.VERIFICANDO -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Verificando el archivo (SHA-256)…", fontSize = 13.sp)
                            }
                        }
                        EstadoDescarga.LISTO -> {
                            Text(
                                text = descarga.verificacion,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        EstadoDescarga.ERROR -> {
                            Text(
                                text = descarga.mensaje,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(onClick = { chat.iniciarDescarga() }) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Reintentar")
                            }
                        }
                        EstadoDescarga.SIN_DESCARGAR -> {
                            // Sin descarga en curso: el botón depende de si ya
                            // hay un modelo en el disco.
                        }
                    }
                    if (descargado != null && descarga.estado != EstadoDescarga.DESCARGANDO) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { chat.cargarModelo() },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Text("Cargar modelo")
                        }
                    } else if (descargado == null &&
                        descarga.estado != EstadoDescarga.DESCARGANDO &&
                        descarga.estado != EstadoDescarga.VERIFICANDO
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { chat.iniciarDescarga() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            val sel = seleccionado
                            Text(
                                if (sel != null) "Descargar ${sel.nombre} (${sel.tamanoTexto})"
                                else "Descargar modelo"
                            )
                        }
                    }
                    if (aviso.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = aviso,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Descargas de Hugging Face (modelos Qwen, licencia Apache 2.0). " +
                            "El archivo se verifica con SHA-256 antes de usarse.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun FilaModelo(
    modelo: GgufModel,
    seleccionado: Boolean,
    cabe: Boolean,
    onSeleccionar: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = seleccionado,
            onClick = onSeleccionar,
            enabled = cabe
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${modelo.nombre} · ${modelo.tamanoTexto}",
                fontWeight = if (seleccionado) FontWeight.Bold else FontWeight.Normal,
                fontSize = 14.sp
            )
            Text(
                text = if (cabe) modelo.descripcion
                else "No cabe en este equipo: necesita " +
                    "${ModelCatalog.pisoRamGb(modelo).toInt()} GB de RAM detectados.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
