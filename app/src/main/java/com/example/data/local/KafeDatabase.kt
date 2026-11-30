package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.J2meGame

@Database(entities = [J2meGame::class], version = 1, exportSchema = false)
abstract class KafeDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao

    companion object {
        @Volatile
        private var INSTANCE: KafeDatabase? = null

        fun getInstance(context: Context): KafeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KafeDatabase::class.java,
                    "kafeme_j2me_vault.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
