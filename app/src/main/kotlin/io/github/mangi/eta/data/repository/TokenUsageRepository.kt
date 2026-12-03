package io.github.mangi.eta.data.repository

import android.content.Context
import io.github.mangi.eta.agent.runtime.AgentTokenUsage
import io.github.mangi.eta.agent.usage.TokenUsageQuery
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.TokenUsageLedgerEntity
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

internal object TokenUsageRepository {
    fun observeAll(context: Context): Flow<List<TokenUsageLedgerEntity>> =
        EtaDatabase.get(context.applicationContext).tokenUsageLedgerDao().observeAll()

    suspend fun record(
        context: Context,
        providerId: String,
        providerName: String,
        model: String,
        purpose: String,
        usage: AgentTokenUsage?,
        calls: Int = 1,
        nowMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ) = withContext(Dispatchers.IO) {
        if (calls <= 0 && (usage == null || usage.isEmpty)) return@withContext
        val input = (usage?.inputTokens ?: 0).coerceAtLeast(0).toLong()
        val output = (usage?.outputTokens ?: 0).coerceAtLeast(0).toLong()
        val cached = (usage?.cachedTokens ?: 0).coerceAtLeast(0).toLong()
        val reasoning = (usage?.reasoningTokens ?: 0).coerceAtLeast(0).toLong()
        val bucketHour = Math.floorDiv(nowMs, TokenUsageQuery.HOUR_MS)
        val midnightMs = Instant.ofEpochMilli(nowMs)
            .atZone(zone)
            .toLocalDate()
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()
        val dayOffsetMs = (midnightMs - bucketHour * TokenUsageQuery.HOUR_MS).coerceAtLeast(0L)
        val dao = EtaDatabase.get(context.applicationContext).tokenUsageLedgerDao()
        dao.increment(
            bucketHour = bucketHour,
            dayOffsetMs = dayOffsetMs,
            providerId = providerId.ifBlank { "default" },
            providerName = providerName.ifBlank { providerId.ifBlank { "Default" } },
            model = model.ifBlank { "unknown" },
            purpose = purpose.ifBlank { AgentTokenUsage.REQUEST_KIND_CHAT },
            inputTokens = input,
            outputTokens = output,
            cachedTokens = cached,
            reasoningTokens = reasoning,
            calls = calls.coerceAtLeast(0).toLong(),
        )
        val cutoffHour = bucketHour - TokenUsageQuery.KEEP_DAYS * 24L
        dao.pruneOlderThan(cutoffHour)
    }

    suspend fun seedDebugDemoData(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
    ) = withContext(Dispatchers.IO) {
        val dao = EtaDatabase.get(context.applicationContext).tokenUsageLedgerDao()
        val nowHour = Math.floorDiv(nowMs, TokenUsageQuery.HOUR_MS)
        val entries = mutableListOf<TokenUsageLedgerEntity>()
        val providers = listOf(
            Triple("demo-openai", "OpenAI", "gpt-5"),
            Triple("demo-deepseek", "DeepSeek", "deepseek-chat"),
            Triple("demo-gemini", "Gemini", "gemini-2.5-pro"),
        )
        for (day in 0 until 90) {
            val baseHour = nowHour - day * 24L - 10L
            providers.forEachIndexed { idx, (pid, pname, model) ->
                val scale = ((day * 7 + idx * 13) % 11 + 2).toLong()
                entries += TokenUsageLedgerEntity(
                    bucketHour = baseHour - idx * 2L,
                    dayOffsetMs = 0L,
                    providerId = pid,
                    providerName = pname,
                    model = model,
                    purpose = if (day % 5 == 0 && idx == 0) "compaction" else "chat",
                    inputTokens = scale * 4_200L,
                    outputTokens = scale * 1_150L,
                    cachedTokens = scale * 1_600L,
                    reasoningTokens = if (idx != 1) scale * 480L else 0L,
                    calls = scale,
                )
            }
        }
        dao.upsertAll(entries)
    }

    suspend fun clearAll(context: Context) = withContext(Dispatchers.IO) {
        EtaDatabase.get(context.applicationContext).tokenUsageLedgerDao().deleteAll()
    }
}
