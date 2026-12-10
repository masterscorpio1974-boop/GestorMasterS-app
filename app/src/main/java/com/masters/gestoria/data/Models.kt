package com.masters.gestoria.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

// ---------------------------------------------------------------------------
// Listas: contactos, clientes, proveedores, pacientes y personalizadas.
// Una lista puede marcarse como privada: sus contactos NO van a la tabla
// normal, van a contactos_privados con los campos cifrados.
// ---------------------------------------------------------------------------
@Entity(tableName = "listas")
data class Lista(
    @PrimaryKey val id: String, // yyyyMMddHHmmssSSS
    val nombre: String,
    // CONTACTOS, CLIENTES, PROVEEDORES, PACIENTES, PERSONALIZADA
    val tipo: String = "PERSONALIZADA",
    val privada: Boolean = false,
    val creadaEn: Long = System.currentTimeMillis()
)

// ---------------------------------------------------------------------------
// Contactos normales. La búsqueda rápida (FTS) cubre nombre, teléfono,
// email, notas y dirección.
// ---------------------------------------------------------------------------
@Entity(
    tableName = "contactos",
    foreignKeys = [
        ForeignKey(
            entity = Lista::class,
            parentColumns = ["id"],
            childColumns = ["listaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("listaId")]
)
data class Contacto(
    @PrimaryKey val id: String, // yyyyMMddHHmmssSSS
    val listaId: String,
    val nombre: String,
    val apellidos: String = "",
    val telefono: String = "",
    val tieneWhatsapp: Boolean = false,
    val numeroWhatsapp: String = "",
    val email: String = "",
    val direccion: String = "",
    val ubicacionTexto: String = "",
    val latitud: Double? = null,
    val longitud: Double? = null,
    val notas: String = "",
    val fotoRuta: String = "",
    val creadoEn: Long = System.currentTimeMillis(),
    val modificadoEn: Long = System.currentTimeMillis()
)

// Índice de texto completo sobre la tabla de contactos. Room genera los
// triggers que lo mantienen sincronizado con la tabla.
@Fts4(contentEntity = Contacto::class)
@Entity(tableName = "contactos_fts")
data class ContactoFts(
    @PrimaryKey @ColumnInfo(name = "rowid") val rowid: Int,
    val nombre: String,
    val telefono: String,
    val email: String,
    val notas: String,
    val direccion: String
)

// ---------------------------------------------------------------------------
// Contactos privados: cada campo sensible va cifrado con AES-256-GCM
// (ver Crypto.kt). Aquí solo se guardan textos Base64, nunca datos en claro.
// La contraseña NUNCA se guarda: solo su hash con sal (PrivateListManager).
// ---------------------------------------------------------------------------
@Entity(tableName = "contactos_privados")
data class ContactoPrivado(
    @PrimaryKey val id: String, // yyyyMMddHHmmssSSS
    val nombreEnc: String?,
    val apellidosEnc: String?,
    val telefonoEnc: String?,
    val emailEnc: String?,
    val direccionEnc: String?,
    val ubicacionEnc: String?,
    val notasEnc: String?,
    val tieneWhatsapp: Boolean = false,
    val creadoEn: Long = System.currentTimeMillis(),
    val modificadoEn: Long = System.currentTimeMillis()
)

/** Contacto privado ya descifrado, solo vive en memoria mientras está desbloqueado. */
data class ContactoPrivadoClaro(
    val id: String,
    val nombre: String = "",
    val apellidos: String = "",
    val telefono: String = "",
    val email: String = "",
    val direccion: String = "",
    val ubicacionTexto: String = "",
    val notas: String = "",
    val tieneWhatsapp: Boolean = false,
    val creadoEn: Long = 0,
    val modificadoEn: Long = 0
)

@Dao
interface GestorDao {
    // Listas
    @Query("SELECT * FROM listas ORDER BY privada ASC, creadaEn ASC")
    fun getListas(): Flow<List<Lista>>

    @Query("SELECT * FROM listas WHERE id = :id")
    suspend fun getLista(id: String): Lista?

    @Query("SELECT * FROM listas WHERE privada = 0 ORDER BY creadaEn ASC")
    suspend fun getListasNormalesOnce(): List<Lista>

    @Insert
    suspend fun insertLista(lista: Lista)

    @Update
    suspend fun updateLista(lista: Lista)

    @Delete
    suspend fun deleteLista(lista: Lista)

    @Query("SELECT COUNT(*) FROM listas")
    suspend fun countListas(): Int

    // Contactos normales
    @Query("SELECT * FROM contactos WHERE listaId = :listaId ORDER BY nombre COLLATE NOCASE ASC")
    fun getContactosDeLista(listaId: String): Flow<List<Contacto>>

    @Query("SELECT * FROM contactos WHERE id = :id")
    suspend fun getContacto(id: String): Contacto?

    @Insert
    suspend fun insertContacto(contacto: Contacto)

    @Update
    suspend fun updateContacto(contacto: Contacto)

    @Delete
    suspend fun deleteContacto(contacto: Contacto)

    // Búsqueda por texto completo. El texto ya viene sanitizado
    // (solo letras, dígitos y espacios, con * al final de cada palabra).
    @Query(
        "SELECT * FROM contactos WHERE rowid IN " +
            "(SELECT rowid FROM contactos_fts WHERE contactos_fts MATCH :ftsQuery) " +
            "ORDER BY nombre COLLATE NOCASE ASC"
    )
    suspend fun buscarContactosFts(ftsQuery: String): List<Contacto>

    // Respaldo de la búsqueda si FTS falla: LIKE simple.
    @Query(
        "SELECT * FROM contactos WHERE nombre LIKE '%' || :texto || '%' " +
            "OR telefono LIKE '%' || :texto || '%' " +
            "OR email LIKE '%' || :texto || '%' " +
            "OR notas LIKE '%' || :texto || '%' " +
            "ORDER BY nombre COLLATE NOCASE ASC"
    )
    suspend fun buscarContactosLike(texto: String): List<Contacto>

    // Búsqueda por LIKE de UN solo token: cubre nombre y apellidos
    // (el índice FTS no tiene apellidos, así que "Llanas" no podía
    // coincidir nunca por FTS), teléfono, email, dirección y notas.
    // La usa el RAG del chat, un token a la vez.
    @Query(
        "SELECT * FROM contactos WHERE nombre LIKE '%' || :token || '%' " +
            "OR apellidos LIKE '%' || :token || '%' " +
            "OR telefono LIKE '%' || :token || '%' " +
            "OR email LIKE '%' || :token || '%' " +
            "OR direccion LIKE '%' || :token || '%' " +
            "OR notas LIKE '%' || :token || '%' " +
            "ORDER BY nombre COLLATE NOCASE ASC"
    )
    suspend fun buscarContactosLikeToken(token: String): List<Contacto>

    // Contactos de una lista en una sola lectura (sin Flow): para el
    // RAG del chat cuando se pide una lista entera.
    @Query("SELECT * FROM contactos WHERE listaId = :listaId ORDER BY nombre COLLATE NOCASE ASC")
    suspend fun getContactosDeListaOnce(listaId: String): List<Contacto>

    // Contactos privados (siempre cifrados; nunca se buscan por texto).
    @Query("SELECT * FROM contactos_privados ORDER BY creadoEn DESC")
    suspend fun getContactosPrivados(): List<ContactoPrivado>

    @Query("SELECT * FROM contactos_privados WHERE id = :id")
    suspend fun getContactoPrivado(id: String): ContactoPrivado?

    @Insert
    suspend fun insertContactoPrivado(contacto: ContactoPrivado)

    @Update
    suspend fun updateContactoPrivado(contacto: ContactoPrivado)

    @Delete
    suspend fun deleteContactoPrivado(contacto: ContactoPrivado)
}
