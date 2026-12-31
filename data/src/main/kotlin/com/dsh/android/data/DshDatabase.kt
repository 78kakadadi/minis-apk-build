package com.dsh.android.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val modelRef: String?,
    val status: String,
    val pinned: Boolean
)

@Entity(tableName = "messages", indices = [Index("sessionId")])
data class MessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val status: String,
    val partsJson: String,
    val createdAt: Long,
    val errorCode: String?,
    val errorMessage: String?,
    val errorRetriable: Boolean?
)

@Entity(tableName = "session_events", primaryKeys = ["sessionId", "seq"], indices = [Index("sessionId")])
data class SessionEventEntity(
    val sessionId: String,
    val seq: Long,
    val type: String,
    val payloadJson: String,
    val timestamp: Long
)

@Entity(tableName = "api_keys_meta")
data class ApiKeyMetaEntity(
    @PrimaryKey val alias: String,
    val name: String,
    val provider: String,
    val masked: String,
    val createdAt: Long,
    val lastTestedAt: Long?,
    val testStatus: String?
)

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): SessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SessionEntity)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, id ASC")
    fun observeBySession(sessionId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, id ASC")
    suspend fun findBySession(sessionId: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<MessageEntity>)

    @Query("DELETE FROM messages WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: String)
}

@Dao
interface SessionEventDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SessionEventEntity)

    @Query("SELECT * FROM session_events WHERE sessionId = :sessionId ORDER BY seq ASC")
    suspend fun findBySession(sessionId: String): List<SessionEventEntity>

    @Query("SELECT MAX(seq) FROM session_events WHERE sessionId = :sessionId")
    suspend fun maxSeq(sessionId: String): Long?

    @Query("DELETE FROM session_events WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: String)
}

@Dao
interface ApiKeyMetaDao {
    @Query("SELECT * FROM api_keys_meta ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<ApiKeyMetaEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ApiKeyMetaEntity)

    @Query("DELETE FROM api_keys_meta WHERE alias = :alias")
    suspend fun delete(alias: String)
}

@Database(
    entities = [SessionEntity::class, MessageEntity::class, SessionEventEntity::class, ApiKeyMetaEntity::class],
    version = 1,
    exportSchema = true
)
abstract class DshDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao

    abstract fun messageDao(): MessageDao

    abstract fun sessionEventDao(): SessionEventDao

    abstract fun apiKeyMetaDao(): ApiKeyMetaDao

    companion object {
        fun build(context: Context, name: String = "dsh.db"): DshDatabase =
            Room.databaseBuilder(context.applicationContext, DshDatabase::class.java, name)
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
