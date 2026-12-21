package com.salviapicalo.core.database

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
import com.salviapicalo.core.model.GenerationMode
import com.salviapicalo.core.model.GenerationRecordModel
import com.salviapicalo.core.model.ProviderHealthSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(tableName = "generation_history")
data class GenerationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mode: String,
    val beforeImagePath: String,
    val afterImagePath: String,
    val providerId: String,
    val providerName: String,
    val latencyMs: Long,
    val prompt: String,
    val isAiGenerated: Boolean = true,
    val isSandboxMock: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "provider_telemetry")
data class ProviderTelemetryEntity(
    @PrimaryKey val providerId: String,
    val emaLatencyMs: Double,
    val successCount: Int,
    val failureCount: Int,
    val cooldownUntilMs: Long,
    val lastPingOk: Boolean?,
    val lastPingMs: Long?
)

@Dao
interface GenerationDao {
    @Query("SELECT * FROM generation_history ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<GenerationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: GenerationEntity): Long

    @Query("SELECT * FROM generation_history WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): GenerationEntity?

    @Query("DELETE FROM generation_history WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ProviderTelemetryDao {
    @Query("SELECT * FROM provider_telemetry")
    fun observeAll(): Flow<List<ProviderTelemetryEntity>>

    @Query("SELECT * FROM provider_telemetry WHERE providerId = :providerId LIMIT 1")
    suspend fun get(providerId: String): ProviderTelemetryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProviderTelemetryEntity)
}

@Database(
    entities = [GenerationEntity::class, ProviderTelemetryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class SalviaDatabase : RoomDatabase() {
    abstract fun generationDao(): GenerationDao
    abstract fun telemetryDao(): ProviderTelemetryDao

    companion object {
        @Volatile
        private var instance: SalviaDatabase? = null

        fun getInstance(context: Context): SalviaDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SalviaDatabase::class.java,
                    "salvia_picalo.db"
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also { instance = it }
            }
    }
}

class SalviaHistoryRepository(private val dao: GenerationDao) {
    val allRecords: Flow<List<GenerationRecordModel>> = dao.observeAll().map { list ->
        list.map {
            GenerationRecordModel(
                id = it.id,
                mode = GenerationMode.fromKey(it.mode),
                beforeImagePath = it.beforeImagePath,
                afterImagePath = it.afterImagePath,
                providerId = it.providerId,
                providerName = it.providerName,
                latencyMs = it.latencyMs,
                prompt = it.prompt,
                isAiGenerated = it.isAiGenerated,
                isSandboxMock = it.isSandboxMock,
                createdAtMs = it.createdAtMs
            )
        }
    }

    suspend fun insert(record: GenerationRecordModel): Long = dao.insert(
        GenerationEntity(
            id = record.id,
            mode = record.mode.storageKey,
            beforeImagePath = record.beforeImagePath,
            afterImagePath = record.afterImagePath,
            providerId = record.providerId,
            providerName = record.providerName,
            latencyMs = record.latencyMs,
            prompt = record.prompt,
            isAiGenerated = record.isAiGenerated,
            isSandboxMock = record.isSandboxMock,
            createdAtMs = record.createdAtMs
        )
    )

    suspend fun getById(id: Long): GenerationRecordModel? {
        val it = dao.getById(id) ?: return null
        return GenerationRecordModel(
            id = it.id,
            mode = GenerationMode.fromKey(it.mode),
            beforeImagePath = it.beforeImagePath,
            afterImagePath = it.afterImagePath,
            providerId = it.providerId,
            providerName = it.providerName,
            latencyMs = it.latencyMs,
            prompt = it.prompt,
            isAiGenerated = it.isAiGenerated,
            isSandboxMock = it.isSandboxMock,
            createdAtMs = it.createdAtMs
        )
    }

    suspend fun deleteById(id: Long) = dao.deleteById(id)
}

class ProviderTelemetryRepository(private val dao: ProviderTelemetryDao) {
    val allSnapshots: Flow<Map<String, ProviderHealthSnapshot>> = dao.observeAll().map { list ->
        list.associate {
            it.providerId to ProviderHealthSnapshot(
                providerId = it.providerId,
                emaLatencyMs = it.emaLatencyMs,
                successCount = it.successCount,
                failureCount = it.failureCount,
                cooldownUntilMs = it.cooldownUntilMs,
                lastPingOk = it.lastPingOk,
                lastPingMs = it.lastPingMs
            )
        }
    }

    suspend fun getSnapshot(providerId: String): ProviderHealthSnapshot? {
        val e = dao.get(providerId) ?: return null
        return ProviderHealthSnapshot(
            providerId = e.providerId,
            emaLatencyMs = e.emaLatencyMs,
            successCount = e.successCount,
            failureCount = e.failureCount,
            cooldownUntilMs = e.cooldownUntilMs,
            lastPingOk = e.lastPingOk,
            lastPingMs = e.lastPingMs
        )
    }

    suspend fun recordSuccess(providerId: String, latencyMs: Long) {
        val prev = dao.get(providerId)
        val alpha = 0.35
        val newEma = if (prev == null || prev.emaLatencyMs <= 0.0) {
            latencyMs.toDouble()
        } else {
            alpha * latencyMs + (1.0 - alpha) * prev.emaLatencyMs
        }
        dao.upsert(
            ProviderTelemetryEntity(
                providerId = providerId,
                emaLatencyMs = newEma,
                successCount = (prev?.successCount ?: 0) + 1,
                failureCount = prev?.failureCount ?: 0,
                cooldownUntilMs = 0L,
                lastPingOk = prev?.lastPingOk,
                lastPingMs = prev?.lastPingMs
            )
        )
    }

    suspend fun recordFailure(providerId: String, cooldownDurationMs: Long = 90_000L) {
        val prev = dao.get(providerId)
        dao.upsert(
            ProviderTelemetryEntity(
                providerId = providerId,
                emaLatencyMs = prev?.emaLatencyMs ?: 9000.0,
                successCount = prev?.successCount ?: 0,
                failureCount = (prev?.failureCount ?: 0) + 1,
                cooldownUntilMs = System.currentTimeMillis() + cooldownDurationMs,
                lastPingOk = prev?.lastPingOk,
                lastPingMs = prev?.lastPingMs
            )
        )
    }

    suspend fun recordPing(providerId: String, ok: Boolean, latencyMs: Long) {
        val prev = dao.get(providerId)
        dao.upsert(
            ProviderTelemetryEntity(
                providerId = providerId,
                emaLatencyMs = prev?.emaLatencyMs ?: latencyMs.toDouble(),
                successCount = prev?.successCount ?: 0,
                failureCount = prev?.failureCount ?: 0,
                cooldownUntilMs = if (ok) 0L else (prev?.cooldownUntilMs ?: 0L),
                lastPingOk = ok,
                lastPingMs = latencyMs
            )
        )
    }
}
