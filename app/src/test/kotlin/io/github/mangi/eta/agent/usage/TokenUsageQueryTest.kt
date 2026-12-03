package io.github.mangi.eta.agent.usage

import io.github.mangi.eta.data.db.TokenUsageLedgerEntity
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenUsageQueryTest {
    @Test
    fun aggregates24HoursAnd90DaysWeeklyRollup() {
        val zone = ZoneId.of("UTC")
        val now = Instant.parse("2026-12-03T12:00:00Z")
        val nowHour = Math.floorDiv(now.toEpochMilli(), TokenUsageQuery.HOUR_MS)

        val rows = listOf(
            TokenUsageLedgerEntity(
                bucketHour = nowHour - 2,
                dayOffsetMs = 0L,
                providerId = "p1",
                providerName = "OpenAI",
                model = "gpt-5",
                purpose = "chat",
                inputTokens = 1_000L,
                outputTokens = 500L,
                cachedTokens = 300L,
                reasoningTokens = 100L,
                calls = 2L,
            ),
            TokenUsageLedgerEntity(
                bucketHour = nowHour - 30 * 24L,
                dayOffsetMs = 0L,
                providerId = "p2",
                providerName = "DeepSeek",
                model = "deepseek-chat",
                purpose = "compaction",
                inputTokens = 4_000L,
                outputTokens = 1_000L,
                cachedTokens = 0L,
                reasoningTokens = 0L,
                calls = 1L,
            ),
        )

        val dayReport = TokenUsageQuery.report(
            rows = rows,
            range = TokenUsageQuery.UsageRange.Last24Hours,
            now = now,
            zone = zone,
            liveProviders = mapOf("p1" to "OpenAI Live"),
        )
        assertEquals(TokenUsageQuery.UsageStep.Hour, dayReport.step)
        assertEquals(24, dayReport.series.size)
        assertEquals(1_500L, dayReport.totals.tokens)
        assertEquals(1, dayReport.providers.size)
        assertEquals("OpenAI Live", dayReport.providers.first().name)

        val quarterReport = TokenUsageQuery.report(
            rows = rows,
            range = TokenUsageQuery.UsageRange.LastDays(90),
            now = now,
            zone = zone,
            liveProviders = mapOf("p1" to "OpenAI Live"),
        )
        assertEquals(TokenUsageQuery.UsageStep.Week, quarterReport.step)
        assertEquals(6_500L, quarterReport.totals.tokens)
        assertEquals(2, quarterReport.providers.size)
        assertTrue(quarterReport.providers.first { it.id == "p2" }.deleted)
    }
}
