package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.J2meGame

@Database(entities = [J2meGame::class], version = 4, exportSchema = false)
abstract class KafeDatabase : RoomDatabase() {
    abstract fun gameDao(): GameDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE j2me_games ADD COLUMN platform TEXT NOT NULL DEFAULT 'J2ME'")
                db.execSQL("ALTER TABLE j2me_games ADD COLUMN symbianUid INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE j2me_games ADD COLUMN symbianPackagePath TEXT")
                db.execSQL("ALTER TABLE j2me_games ADD COLUMN linkedJ2meId TEXT")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE j2me_games ADD COLUMN soundBank TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE j2me_games ADD COLUMN shaderPreset TEXT")
            }
        }

        @Volatile
        private var INSTANCE: KafeDatabase? = null

        fun getInstance(context: Context): KafeDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KafeDatabase::class.java,
                    "kafeme_j2me_vault.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .enableMultiInstanceInvalidation()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
