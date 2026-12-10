package com.masters.gestoria.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [Lista::class, Contacto::class, ContactoFts::class, ContactoPrivado::class, MensajeChat::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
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
                ).build().also { INSTANCE = it }
            }
    }
}
