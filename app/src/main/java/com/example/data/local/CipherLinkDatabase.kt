package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        PeerEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        LinkedDeviceEntity::class,
        PendingSyncEventEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class CipherLinkDatabase : RoomDatabase() {
    abstract fun peerDao(): PeerDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun linkedDeviceDao(): LinkedDeviceDao
    abstract fun pendingSyncEventDao(): PendingSyncEventDao

    companion object {
        private const val DB_NAME = "cipherlink_vault.db"

        @Volatile
        private var instance: CipherLinkDatabase? = null

        fun getInstance(context: Context): CipherLinkDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CipherLinkDatabase::class.java,
                    DB_NAME
                )
                    // Explicit WAL mode for concurrent non-blocking SQLite reads/writes
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
