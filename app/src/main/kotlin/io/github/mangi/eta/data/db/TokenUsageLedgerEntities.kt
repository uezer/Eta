package io.github.mangi.eta.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "token_usage_ledger",
    primaryKeys = ["bucket_hour", "day_offset_ms", "provider_id", "model", "purpose"],
    indices = [
        Index(value = ["bucket_hour"]),
    ],
)
internal data class TokenUsageLedgerEntity(
    @ColumnInfo(name = "bucket_hour") val bucketHour: Long,
    @ColumnInfo(name = "day_offset_ms") val dayOffsetMs: Long,
    @ColumnInfo(name = "provider_id") val providerId: String,
    @ColumnInfo(name = "provider_name") val providerName: String,
    val model: String,
    val purpose: String,
    @ColumnInfo(name = "input_tokens") val inputTokens: Long,
    @ColumnInfo(name = "output_tokens") val outputTokens: Long,
    @ColumnInfo(name = "cached_tokens") val cachedTokens: Long,
    @ColumnInfo(name = "reasoning_tokens") val reasoningTokens: Long,
    val calls: Long,
)

@Dao
internal interface TokenUsageLedgerDao {
    @Query("SELECT * FROM token_usage_ledger ORDER BY bucket_hour ASC")
    fun observeAll(): Flow<List<TokenUsageLedgerEntity>>

    @Query("SELECT * FROM token_usage_ledger ORDER BY bucket_hour ASC")
    suspend fun all(): List<TokenUsageLedgerEntity>

    @Query(
        "SELECT * FROM token_usage_ledger WHERE bucket_hour = :bucketHour AND day_offset_ms = :dayOffsetMs " +
            "AND provider_id = :providerId AND model = :model AND purpose = :purpose LIMIT 1",
    )
    suspend fun findCell(
        bucketHour: Long,
        dayOffsetMs: Long,
        providerId: String,
        model: String,
        purpose: String,
    ): TokenUsageLedgerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TokenUsageLedgerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<TokenUsageLedgerEntity>)

    @Query("DELETE FROM token_usage_ledger WHERE bucket_hour < :cutoffHour")
    suspend fun pruneOlderThan(cutoffHour: Long)

    @Query("DELETE FROM token_usage_ledger")
    suspend fun deleteAll()

    @Transaction
    suspend fun increment(
        bucketHour: Long,
        dayOffsetMs: Long,
        providerId: String,
        providerName: String,
        model: String,
        purpose: String,
        inputTokens: Long,
        outputTokens: Long,
        cachedTokens: Long,
        reasoningTokens: Long,
        calls: Long,
    ) {
        val existing = findCell(bucketHour, dayOffsetMs, providerId, model, purpose)
        val merged = if (existing == null) {
            TokenUsageLedgerEntity(
                bucketHour = bucketHour,
                dayOffsetMs = dayOffsetMs,
                providerId = providerId,
                providerName = providerName,
                model = model,
                purpose = purpose,
                inputTokens = inputTokens,
                outputTokens = outputTokens,
                cachedTokens = cachedTokens,
                reasoningTokens = reasoningTokens,
                calls = calls,
            )
        } else {
            existing.copy(
                providerName = providerName.ifBlank { existing.providerName },
                inputTokens = existing.inputTokens + inputTokens,
                outputTokens = existing.outputTokens + outputTokens,
                cachedTokens = existing.cachedTokens + cachedTokens,
                reasoningTokens = existing.reasoningTokens + reasoningTokens,
                calls = existing.calls + calls,
            )
        }
        upsert(merged)
    }
}
