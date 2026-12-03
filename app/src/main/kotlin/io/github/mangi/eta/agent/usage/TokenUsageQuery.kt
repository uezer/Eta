package io.github.mangi.eta.agent.usage

import io.github.mangi.eta.data.db.TokenUsageLedgerEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * 400 天 Token 用量统计与趋势聚合引擎（对齐 Mika `UsageQuery.kt`）。
 */
internal object TokenUsageQuery {
    const val HOUR_MS = 3_600_000L
    const val KEEP_DAYS = 400
    /** 按天分时最多柱数；超过后自动按周（7 天）合并。 */
    const val MAX_DAILY_BARS = 45

    sealed interface UsageRange {
        data object Last24Hours : UsageRange
        data class LastDays(val days: Int) : UsageRange
        data class Custom(val from: LocalDate, val to: LocalDate) : UsageRange
    }

    enum class UsageStep { Hour, Day, Week }

    data class UsageTotals(
        val input: Long = 0,
        val output: Long = 0,
        val cached: Long = 0,
        val reasoning: Long = 0,
        val calls: Long = 0,
    ) {
        val tokens: Long get() = input + output

        operator fun plus(other: UsageTotals): UsageTotals = UsageTotals(
            input = input + other.input,
            output = output + other.output,
            cached = cached + other.cached,
            reasoning = reasoning + other.reasoning,
            calls = calls + other.calls,
        )
    }

    data class UsageBucket(
        val start: LocalDateTime,
        val tokens: Long,
        val byProvider: Map<String, Long> = emptyMap(),
        val lastDay: LocalDate? = null,
    )

    data class PurposeUsage(
        val purpose: String,
        val totals: UsageTotals,
        val share: Double,
    )

    data class ModelUsage(
        val model: String,
        val totals: UsageTotals,
        val share: Double,
        val purposes: List<PurposeUsage>,
    )

    data class ProviderUsage(
        val id: String,
        val name: String,
        val deleted: Boolean,
        val totals: UsageTotals,
        val share: Double,
        val models: List<ModelUsage>,
        val order: Int = 0,
    )

    data class UsageReport(
        val range: UsageRange,
        val step: UsageStep,
        val totals: UsageTotals,
        val series: List<UsageBucket>,
        val providers: List<ProviderUsage>,
    ) {
        val hourly: Boolean get() = step == UsageStep.Hour
    }

    fun report(
        rows: List<TokenUsageLedgerEntity>,
        range: UsageRange,
        now: Instant,
        zone: ZoneId,
        liveProviders: Map<String, String>,
    ): UsageReport {
        val nowHour = Math.floorDiv(now.toEpochMilli(), HOUR_MS)
        val today = now.atZone(zone).toLocalDate()
        val starts: List<LocalDateTime>
        val lastDays: List<LocalDate?>
        val step: UsageStep
        val slotForRow: (TokenUsageLedgerEntity) -> Int?

        when (range) {
            UsageRange.Last24Hours -> {
                val firstHour = nowHour - 23
                step = UsageStep.Hour
                starts = (0 until 24).map { i ->
                    LocalDateTime.ofInstant(Instant.ofEpochMilli((firstHour + i) * HOUR_MS), zone)
                }
                lastDays = starts.map { null }
                slotForRow = { row -> (row.bucketHour - firstHour).takeIf { it in 0..23 }?.toInt() }
            }
            is UsageRange.LastDays, is UsageRange.Custom -> {
                val (from, to) = resolveDateRange(range, today)
                val dayCount = ChronoUnit.DAYS.between(from, to).toInt().coerceAtLeast(0) + 1
                val groupDays = if (dayCount > MAX_DAILY_BARS) 7 else 1
                step = if (groupDays == 7) UsageStep.Week else UsageStep.Day
                val bars = (dayCount + groupDays - 1) / groupDays
                starts = (0 until bars).map { from.plusDays(it.toLong() * groupDays).atStartOfDay() }
                lastDays = if (groupDays == 1) {
                    starts.map { null }
                } else {
                    (0 until bars).map { i ->
                        val end = from.plusDays(i.toLong() * groupDays + groupDays - 1)
                        if (end.isAfter(to)) to else end
                    }
                }
                slotForRow = { row ->
                    val cellMs = row.bucketHour * HOUR_MS + row.dayOffsetMs
                    val localDate = Instant.ofEpochMilli(cellMs).atZone(zone).toLocalDate()
                    if (localDate.isBefore(from) || localDate.isAfter(to)) null
                    else (ChronoUnit.DAYS.between(from, localDate).toInt() / groupDays)
                }
            }
        }

        val bucketProviderTotals = Array(starts.size) { linkedMapOf<String, Long>() }
        val byProviderModelPurpose = linkedMapOf<String, LinkedHashMap<String, LinkedHashMap<String, UsageTotals>>>()
        val storedNames = linkedMapOf<String, String>()
        var grandTotals = UsageTotals()

        for (row in rows) {
            val idx = slotForRow(row) ?: continue
            val rowTotals = UsageTotals(
                input = row.inputTokens,
                output = row.outputTokens,
                cached = row.cachedTokens,
                reasoning = row.reasoningTokens,
                calls = row.calls,
            )
            grandTotals += rowTotals
            val pid = row.providerId.ifBlank { "unknown" }
            if (row.providerName.isNotBlank()) {
                storedNames.putIfAbsent(pid, row.providerName)
            }
            val map = bucketProviderTotals[idx]
            map[pid] = (map[pid] ?: 0L) + rowTotals.tokens

            val modelMap = byProviderModelPurpose.getOrPut(pid) { linkedMapOf() }
            val purposeMap = modelMap.getOrPut(row.model.ifBlank { "unknown" }) { linkedMapOf() }
            val prev = purposeMap[row.purpose] ?: UsageTotals()
            purposeMap[row.purpose] = prev + rowTotals
        }

        val series = starts.mapIndexed { i, start ->
            val byProvider = bucketProviderTotals[i]
            UsageBucket(
                start = start,
                tokens = byProvider.values.sum(),
                byProvider = byProvider,
                lastDay = lastDays[i],
            )
        }

        val liveOrder = liveProviders.keys.withIndex().associate { it.value to it.index }
        val grandTokens = grandTotals.tokens.coerceAtLeast(1L).toDouble()

        val providers = byProviderModelPurpose.entries.map { (pid, modelsMap) ->
            var providerTotals = UsageTotals()
            val modelItems = modelsMap.entries.map { (modelName, purposeMap) ->
                var modelTotals = UsageTotals()
                purposeMap.values.forEach { modelTotals += it }
                providerTotals += modelTotals
                val modelDenom = modelTotals.tokens.coerceAtLeast(1L).toDouble()
                val purposes = purposeMap.entries
                    .map { (purpose, pt) ->
                        PurposeUsage(
                            purpose = purpose,
                            totals = pt,
                            share = if (modelTotals.tokens == 0L) 0.0 else pt.tokens / modelDenom,
                        )
                    }
                    .sortedByDescending { it.totals.tokens }
                ModelUsage(
                    model = modelName,
                    totals = modelTotals,
                    share = 0.0,
                    purposes = purposes,
                )
            }
            val provDenom = providerTotals.tokens.coerceAtLeast(1L).toDouble()
            val finalizedModels = modelItems
                .map { it.copy(share = if (providerTotals.tokens == 0L) 0.0 else it.totals.tokens / provDenom) }
                .sortedByDescending { it.totals.tokens }
            val liveName = liveProviders[pid]
            ProviderUsage(
                id = pid,
                name = liveName ?: storedNames[pid] ?: pid,
                deleted = liveName == null,
                totals = providerTotals,
                share = if (grandTotals.tokens == 0L) 0.0 else providerTotals.tokens / grandTokens,
                models = finalizedModels,
                order = liveOrder[pid] ?: Int.MAX_VALUE,
            )
        }.sortedByDescending { it.totals.tokens }

        return UsageReport(
            range = range,
            step = step,
            totals = grandTotals,
            series = series,
            providers = providers,
        )
    }

    private fun resolveDateRange(range: UsageRange, today: LocalDate): Pair<LocalDate, LocalDate> =
        when (range) {
            is UsageRange.LastDays -> {
                val days = range.days.coerceIn(1, KEEP_DAYS)
                today.minusDays((days - 1).toLong()) to today
            }
            is UsageRange.Custom -> {
                if (range.from.isAfter(range.to)) range.to to range.from else range.from to range.to
            }
            UsageRange.Last24Hours -> today to today
        }
}
