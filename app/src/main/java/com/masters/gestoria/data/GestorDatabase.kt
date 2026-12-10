package com.masters.gestoria.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migración manual 1 -> 2: la única diferencia entre v1 y v2 es la tabla
 * nueva `mensajes_chat` (historial del chat). No se toca ninguna tabla
 * existente, así la agenda y la lista privada del usuario se conservan.
 *
 * No se usa AutoMigration porque la v1 se compiló con exportSchema = false
 * y no existe el esquema JSON de la v1 con el que compararla (por eso el
 * build fallaba con "Cannot create auto migrations when exportSchema is
 * false"). La migración manual no necesita ese JSON.
 */
val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `mensajes_chat` (" +
                "`id` TEXT NOT NULL, " +
                "`rol` TEXT NOT NULL, " +
                "`contenido` TEXT NOT NULL, " +
                "`modelo` TEXT NOT NULL, " +
                "`creadoEn` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))"
        )
    }
}

@Database(
    entities = [Lista::class, Contacto::class, ContactoFts::class, ContactoPrivado::class, MensajeChat::class],
    version = 2,
    exportSchema = false
)
abstract class GestorDatabase : RoomDatabase() {
    abstract fun gestorDao(): GestorDao
    abstract fun chatDao(): ChatDao

    companion object {
        @Volatile
        private var INSTANCE: GestorDatabase? = null

        fun get(context: Context): GestorDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    GestorDatabase::class.java,
                    "gestoria.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
    }
}
