package com.aistudio.rakanstudio.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MotionProjectEntity::class,
        ChapterNoteEntity::class,
        LedgerEntryEntity::class,
        CheckStateEntity::class,
        CustomLocationEntity::class,
        ImportedAudioEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class RakanDatabase : RoomDatabase() {
    abstract fun motionProjectDao(): MotionProjectDao
    abstract fun chapterNoteDao(): ChapterNoteDao
    abstract fun ledgerEntryDao(): LedgerEntryDao
    abstract fun checkStateDao(): CheckStateDao
    abstract fun customLocationDao(): CustomLocationDao
    abstract fun importedAudioDao(): ImportedAudioDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_locations (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        category TEXT NOT NULL,
                        skyHex TEXT NOT NULL,
                        groundHex TEXT NOT NULL,
                        blocksJson TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS imported_audio (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        filePath TEXT NOT NULL,
                        mimeType TEXT NOT NULL,
                        durationMs INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        @Volatile
        private var INSTANCE: RakanDatabase? = null

        fun getInstance(context: Context): RakanDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RakanDatabase::class.java,
                    "rakan_studio_local.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
