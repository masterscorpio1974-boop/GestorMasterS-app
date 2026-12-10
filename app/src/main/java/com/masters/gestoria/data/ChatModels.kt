package com.masters.gestoria.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Historial del chat con el modelo local. Se guarda en Room como el resto
 * de los datos de la app: todo queda en el teléfono, nada sale a ningún
 * servidor.
 */
@Entity(tableName = "mensajes_chat")
data class MensajeChat(
    @PrimaryKey val id: String,
    val rol: String, // "user" o "assistant"
    val contenido: String,
    val modelo: String = "",
    val creadoEn: Long = System.currentTimeMillis()
)

@Dao
interface ChatDao {
    @Query("SELECT * FROM mensajes_chat ORDER BY creadoEn ASC LIMIT :limite")
    fun ultimosMensajes(limite: Int = 100): Flow<List<MensajeChat>>

    @Insert
    suspend fun insertar(mensaje: MensajeChat)

    @Query("DELETE FROM mensajes_chat")
    suspend fun borrarTodo()
}
