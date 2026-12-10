package com.masters.gestoria.llm

/**
 * Catálogo de modelos GGUF para GestorIA.
 *
 * Todos son modelos Instruct/base de Qwen con plantilla de chat (ChatML) y
 * licencia Apache 2.0 (uso comercial permitido). Los tamaños y los hashes
 * SHA-256 se leyeron del API de Hugging Face el 2026-12-09 (los hashes son
 * los LFS oid del archivo en el repo) y se verifican al descargar.
 *
 * La descarga NUNCA va dentro del APK: el modelo se baja aparte desde
 * Hugging Face la primera vez.
 */
data class GgufModel(
    val id: String,
    val nombre: String,
    val repo: String,
    val archivo: String,
    val tamanoBytes: Long,
    val tamanoTexto: String,
    val sha256: String,
    val licencia: String,
    val minRamGb: Double
) {
    val urlDescarga: String
        get() = "https://huggingface.co/$repo/resolve/main/$archivo?download=true"
    val urlPagina: String
        get() = "https://huggingface.co/$repo"
    val descripcion: String
        get() = when (id) {
            "qwen3-0.6b" -> "El más ligero. Para teléfonos con poca RAM (3–5 GB)."
            "qwen3-1.7b" -> "Recomendado para 6 GB de RAM. Responde bien y rápido."
            else -> "El más capaz. Solo para 8 GB de RAM o más."
        }
}

object ModelCatalog {

    val modelos: List<GgufModel> = listOf(
        GgufModel(
            id = "qwen3-0.6b",
            nombre = "Qwen3-0.6B",
            repo = "bartowski/Qwen_Qwen3-0.6B-GGUF",
            archivo = "Qwen_Qwen3-0.6B-Q4_K_M.gguf",
            tamanoBytes = 484_220_320L,
            tamanoTexto = "~0.48 GB",
            sha256 = "9acfc1e001311f34b4252001b626f2e466d592a42065f66571bff3790d4e1b14",
            licencia = "Apache 2.0",
            minRamGb = 3.0
        ),
        GgufModel(
            id = "qwen3-1.7b",
            nombre = "Qwen3-1.7B",
            repo = "bartowski/Qwen_Qwen3-1.7B-GGUF",
            archivo = "Qwen_Qwen3-1.7B-Q4_K_M.gguf",
            tamanoBytes = 1_282_439_584L,
            tamanoTexto = "~1.28 GB",
            sha256 = "72c5c3cb38fa32d5256e2fe30d03e7a64c6c79e668ad84057e3bd66e250b24fb",
            licencia = "Apache 2.0",
            minRamGb = 6.0
        ),
        GgufModel(
            id = "qwen3.5-4b",
            nombre = "Qwen3.5-4B",
            repo = "ggml-org/Qwen3.5-4B-GGUF",
            archivo = "Qwen3.5-4B-Q4_K_M.gguf",
            tamanoBytes = 3_032_091_584L,
            tamanoTexto = "~3.03 GB",
            sha256 = "217002fa8008ef4fc6d548353a3aebef055a96e6ff8e0e2c0953ef8254a89c14",
            licencia = "Apache 2.0",
            minRamGb = 8.0
        )
    )

    fun porId(id: String): GgufModel? = modelos.firstOrNull { it.id == id }

    /**
     * Piso de RAM *detectada* (totalMem) para que un modelo quepa.
     *
     * OJO: Android reporta en totalMem la RAM usable, ~0,5–1 GB menos que
     * la RAM anunciada de fábrica. Un teléfono de 6 GB anuncia 6 pero
     * totalMem da ~5,5; una Pad de 8 GB da ~7,4. Por eso los pisos se
     * miden sobre lo detectado y no sobre lo anunciado: 5,0 para el 1.7B
     * (≈6 GB anunciados) y 8,0 para el 4B. Con 7,4 GB detectados la Pad
     * queda en 1.7B, que es lo correcto para ella.
     */
    fun pisoRamGb(modelo: GgufModel): Double = when (modelo.id) {
        "qwen3-0.6b" -> 0.0
        "qwen3-1.7b" -> 5.0
        else -> 8.0
    }

    /** true si el modelo cabe en este equipo según su RAM detectada. */
    fun cabeEn(modelo: GgufModel, ramTotalBytes: Long): Boolean {
        val ramGb = ramTotalBytes / 1_073_741_824.0
        return ramGb >= pisoRamGb(modelo)
    }

    /**
     * El mejor modelo que cabe en el equipo según su RAM total detectada.
     * Bandas (RAM detectada): menos de 5 GB -> 0.6B; 5–7,9 GB -> 1.7B;
     * 8 GB o más -> 4B. En RAM anunciada eso es ~3–5 GB -> 0.6B,
     * 6–7 GB -> 1.7B y 8 GB o más -> 4B, porque totalMem da ~1 GB menos
     * que lo anunciado.
     */
    fun sugeridoPara(ramTotalBytes: Long): GgufModel {
        return modelos.filter { cabeEn(it, ramTotalBytes) }
            .maxByOrNull { pisoRamGb(it) } ?: modelos[0]
    }

    /** Texto que explica la sugerencia con los números reales del equipo. */
    fun motivoSugerencia(ramTotalBytes: Long): String {
        val ramGb = ramTotalBytes / 1_073_741_824.0
        val ramTexto = "%.1f GB".format(ramGb).replace(".", ",")
        val sugerido = sugeridoPara(ramTotalBytes)
        return "Este equipo tiene $ramTexto de RAM detectados, por eso " +
            "te conviene el ${sugerido.nombre}."
    }
}
