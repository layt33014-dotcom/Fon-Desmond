package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [VideoClipEntity::class], version = 1, exportSchema = false)
abstract class ClipCraftDatabase : RoomDatabase() {
    abstract fun videoClipDao(): VideoClipDao

    companion object {
        @Volatile
        private var instance: ClipCraftDatabase? = null

        fun getInstance(context: Context): ClipCraftDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ClipCraftDatabase::class.java,
                    "clipcraft_local.db"
                ).build().also { instance = it }
            }
        }
    }
}
