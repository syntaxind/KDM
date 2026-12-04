package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(entities = [DownloadEntity::class], version = 1, exportSchema = false)
@TypeConverters(DownloadTypeConverters::class)
abstract class KatalisDatabase : RoomDatabase() {
  abstract fun downloadDao(): DownloadDao

  companion object {
    @Volatile
    private var instance: KatalisDatabase? = null

    fun getInstance(context: Context): KatalisDatabase {
      return instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          KatalisDatabase::class.java,
          "katalis_downloads.db",
        ).build().also { instance = it }
      }
    }
  }
}
