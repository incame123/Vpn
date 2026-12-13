package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "connection_history")
data class ConnectionHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val serverId: String,
    val serverName: String,
    val countryName: String,
    val protocolName: String,
    val startedAtEpochMs: Long,
    val durationSeconds: Long,
    val outcome: String,
    val note: String
)

@Entity(tableName = "notification_logs")
data class NotificationLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val eventType: String,
    val title: String,
    val message: String,
    val timestampEpochMs: Long
)

@Entity(tableName = "authorized_servers")
data class AuthorizedServerEntity(
    @PrimaryKey val id: String,
    val providerId: String,
    val providerName: String,
    val name: String,
    val countryCode: String,
    val countryName: String,
    val regionCity: String?,
    val hostname: String,
    val ipAddress: String?,
    val protocol: String,
    val transport: String,
    val port: Int,
    val isAvailable: Boolean,
    val measuredPingMs: Int?,
    val reportedPingMs: Int?,
    val reportedSpeedBps: Long?,
    val qualityScore: Long,
    val activeSessions: Int?,
    val uptimePercent: Int?,
    val loadPercent: Int?,
    val logPolicy: String?,
    val operatorName: String?,
    val lastCheckedEpochMs: Long,
    val expiresAtEpochMs: Long?,
    val isApprovedProvider: Boolean,
    val hasValidConfig: Boolean,
    val encryptedOvpnPayload: String,
    val lastUsedEpochMs: Long,
    val recentSuccessCount: Int
)

@Dao
interface ConnectionHistoryDao {
    @Query("SELECT * FROM connection_history ORDER BY startedAtEpochMs DESC LIMIT 200")
    fun observeAll(): Flow<List<ConnectionHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ConnectionHistoryEntity): Long

    @Query("DELETE FROM connection_history")
    suspend fun clearAll()
}

@Dao
interface NotificationLogDao {
    @Query("SELECT * FROM notification_logs ORDER BY timestampEpochMs DESC LIMIT 100")
    fun observeAll(): Flow<List<NotificationLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: NotificationLogEntity): Long

    @Query("DELETE FROM notification_logs")
    suspend fun clearAll()
}

@Dao
interface AuthorizedServerDao {
    @Query("SELECT * FROM authorized_servers ORDER BY qualityScore DESC, name ASC")
    fun observeAll(): Flow<List<AuthorizedServerEntity>>

    @Query("SELECT * FROM authorized_servers ORDER BY qualityScore DESC")
    suspend fun getAllSnapshot(): List<AuthorizedServerEntity>

    @Query("SELECT * FROM authorized_servers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AuthorizedServerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(servers: List<AuthorizedServerEntity>)

    @Query("DELETE FROM authorized_servers")
    suspend fun clearAllServers()

    @Query("UPDATE authorized_servers SET measuredPingMs = :pingMs, isAvailable = :available, lastCheckedEpochMs = :checkedAt WHERE id = :id")
    suspend fun updateReachability(id: String, pingMs: Int?, available: Boolean, checkedAt: Long)

    @Query("UPDATE authorized_servers SET lastUsedEpochMs = :usedAt, recentSuccessCount = recentSuccessCount + :deltaSuccess WHERE id = :id")
    suspend fun recordUsage(id: String, usedAt: Long, deltaSuccess: Int)
}

@Database(
    entities = [
        ConnectionHistoryEntity::class,
        NotificationLogEntity::class,
        AuthorizedServerEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class VyroxDatabase : RoomDatabase() {
    abstract fun connectionHistoryDao(): ConnectionHistoryDao
    abstract fun notificationLogDao(): NotificationLogDao
    abstract fun authorizedServerDao(): AuthorizedServerDao

    companion object {
        @Volatile
        private var INSTANCE: VyroxDatabase? = null

        fun getInstance(context: Context): VyroxDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VyroxDatabase::class.java,
                    "vyrox_vpn_local.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
