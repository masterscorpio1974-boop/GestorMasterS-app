package com.masters.gestoria.llm

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import net.ladenthin.llama.LlamaModel
import net.ladenthin.llama.parameters.InferenceParameters
import net.ladenthin.llama.parameters.ModelParameters
import java.io.File

/**
 * Motor de IA local: llama.cpp corriendo DENTRO de la app (AAR
 * net.ladenthin:llama-android:6.0.0, que empaqueta llama.cpp con sus
 * módulos nativos ARM). Nada de Ollama externo, nada de servidor, nada
 * simulado: si el modelo no está cargado, el chat lo dice y no inventa
 * respuestas.
 *
 * Se usa la API Java de llama.cpp directamente (LlamaModel.generate), NO
 * la fachada Kotlin llama-kotlin: esa librería está compilada con Kotlin
 * 2.4 y este proyecto usa Kotlin 1.9.24 por decisión de la Fase 1, así
 * que no se puede leer su metadato. El streaming es el mismo: el
 * LlamaIterable va entregando cada trozo de texto al generarse.
 */

data class MensajeChat(val rol: String, val contenido: String)

sealed class EstadoMotor {
    object SinModelo : EstadoMotor()
    object Cargando : EstadoMotor()
    data class Listo(val modelo: GgufModel) : EstadoMotor()
    data class Error(val mensaje: String) : EstadoMotor()
}

class LlamaEngine(private val appContext: Context) {

    @Volatile
    private var modelo: LlamaModel? = null

    @Volatile
    var modeloActual: GgufModel? = null
        private set

    val cargado: Boolean
        get() = modelo != null

    /**
     * Carga el GGUF en llama.cpp. Es una operación pesada (lee gigabytes de
     * pesos a RAM): corre en Dispatchers.IO. Devuelve el error REAL si
     * falla (poca RAM, archivo corrupto), nunca un estado falso de "listo".
     */
    suspend fun cargar(archivo: File, info: GgufModel): Result<Unit> {
        return try {
            if (!archivo.exists() || archivo.length() != info.tamanoBytes) {
                return Result.failure(
                    IllegalStateException(
                        "El archivo del modelo está incompleto. " +
                            "Vuelve a descargarlo."
                    )
                )
            }
            liberar()
            val parametros = ModelParameters()
                .setModel(archivo.absolutePath)
                .setGpuLayers(0)
                .setCtxSize(4096)
                .setThreads(Runtime.getRuntime().availableProcessors())
            val cargado = kotlinx.coroutines.withContext(Dispatchers.IO) {
                LlamaModel(parametros)
            }
            modelo = cargado
            modeloActual = info
            Result.success(Unit)
        } catch (e: Exception) {
            liberar()
            Result.failure(e)
        }
    }

    fun liberar() {
        try {
            modelo?.close()
        } catch (e: Exception) {
            // Al cerrar no se puede hacer más que ignorarlo.
        }
        modelo = null
        modeloActual = null
    }

    /**
     * Genera la respuesta token a token (streaming real de llama.cpp).
     * El prompt ya viene construido con la plantilla de chat.
     */
    fun generar(prompt: String, maxTokens: Int = 512): Flow<String> = flow {
        val m = modelo ?: throw IllegalStateException("Modelo no cargado")
        val params = InferenceParameters(prompt)
            .withTemperature(0.7f)
            .withNPredict(maxTokens)
            .withStopStrings("<|im_end|>")
        val iterable = m.generate(params)
        try {
            for (salida in iterable) {
                emit(salida.text)
            }
        } finally {
            // Cierra el slot nativo de generación aunque se cancele el flujo.
            iterable.close()
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Construye el prompt con la plantilla ChatML de Qwen3/Qwen3.5.
     * El sistema lleva los datos de la agenda (RAG) cuando los hay.
     * El turno del asistente arranca con el pensamiento vacío para que el
     * modelo responda directo, sin bloque <think>.
     */
    fun construirPrompt(
        sistema: String,
        historial: List<MensajeChat>,
        pregunta: String
    ): String {
        val sb = StringBuilder()
        sb.append("<|im_start|>system\n")
        sb.append(sistema)
        sb.append("<|im_end|>\n")
        for (turno in historial) {
            val contenido = quitarPensamiento(turno.contenido)
            sb.append("<|im_start|>${turno.rol}\n")
            sb.append(contenido)
            sb.append("<|im_end|>\n")
        }
        sb.append("<|im_start|>user\n")
        sb.append(pregunta)
        sb.append("<|im_end|>\n")
        sb.append("<|im_start|>assistant\n<think>\n\n</think>\n\n")
        return sb.toString()
    }

    /** Por si el modelo emite un bloque <think> de todos modos, se quita. */
    fun quitarPensamiento(texto: String): String {
        var limpio = texto
        while (true) {
            val inicio = limpio.indexOf("<think>")
            if (inicio == -1) break
            val fin = limpio.indexOf("</think>", inicio)
            limpio = if (fin == -1) {
                limpio.substring(0, inicio)
            } else {
                limpio.substring(0, inicio) + limpio.substring(fin + "</think>".length)
            }
        }
        return limpio.trim()
    }
}
