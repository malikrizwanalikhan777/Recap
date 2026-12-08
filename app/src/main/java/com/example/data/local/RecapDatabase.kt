package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        GeminiApiKeyEntity::class,
        RenderedProjectEntity::class,
        FacebookPageEntity::class,
        PostedSourceVideoEntity::class,
        AutoPostCampaignEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class RecapDatabase : RoomDatabase() {
    abstract fun studioDao(): StudioDao

    companion object {
        @Volatile
        private var INSTANCE: RecapDatabase? = null

        fun getInstance(context: Context): RecapDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RecapDatabase::class.java,
                    "recapcut_studio.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
