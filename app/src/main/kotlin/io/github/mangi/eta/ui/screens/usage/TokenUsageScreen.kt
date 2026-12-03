package io.github.mangi.eta.ui.screens.usage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.usage.TokenUsageQuery
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.TokenUsageRepository
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.model.formatCompactTokenCount
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class UsagePreset(val labelRes: Int, val range: TokenUsageQuery.UsageRange) {
    DAY(R.string.usage_range_24h, TokenUsageQuery.UsageRange.Last24Hours),
    WEEK(R.string.usage_range_7d, TokenUsageQuery.UsageRange.LastDays(7)),
    MONTH(R.string.usage_range_30d, TokenUsageQuery.UsageRange.LastDays(30)),
    QUARTER(R.string.usage_range_90d, TokenUsageQuery.UsageRange.LastDays(90)),
    ALL_400(R.string.usage_range_400d, TokenUsageQuery.UsageRange.LastDays(400)),
}

private val PROVIDER_PALETTE = listOf(
    Color(0xFF4F7CFF),
    Color(0xFF28A97F),
    Color(0xFFF09A36),
    Color(0xFF8C63EE),
    Color(0xFFE05E73),
    Color(0xFF1BA5B8),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TokenUsageScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows by remember(context) { TokenUsageRepository.observeAll(context) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val liveProvidersList by ProviderRepository.providersFlow()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val liveProviders = remember(liveProvidersList) {
        liveProvidersList.associate { it.id to it.name }
    }

    var selectedPreset by remember { mutableStateOf(UsagePreset.WEEK) }
    var selectedProviderId by remember { mutableStateOf<String?>(null) }
    var selectedBarIndex by remember { mutableIntStateOf(-1) }

    val report = remember(rows, selectedPreset, liveProviders) {
        TokenUsageQuery.report(
            rows = rows,
            range = selectedPreset.range,
            now = Instant.now(),
            zone = ZoneId.systemDefault(),
            liveProviders = liveProviders,
        )
    }

    ScaffoldPage(
        title = stringResource(R.string.route_token_usage),
        onBack = onBack,
        modifier = modifier,
    ) {
            item(key = "range_tabs") {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    UsagePreset.entries.forEach { preset ->
                        val active = selectedPreset == preset
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (active) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else MiuixTheme.colorScheme.surfaceContainer,
                                )
                                .clickable(role = Role.Button) {
                                    selectedPreset = preset
                                    selectedBarIndex = -1
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(preset.labelRes),
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            if (report.totals.tokens == 0L && report.totals.calls == 0L) {
                item(key = "empty_state") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 22.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.usage_empty_title),
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.usage_empty_body),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
                item(key = "totals_card") {
                    TotalsSummaryCard(totals = report.totals)
                }

                item(key = "trend_card") {
                    TrendChartCard(
                        report = report,
                        selectedBarIndex = selectedBarIndex,
                        onSelectBar = { idx ->
                            selectedBarIndex = if (selectedBarIndex == idx) -1 else idx
                        },
                    )
                }

                item(key = "providers_section") {
                    SmallTitle(text = stringResource(R.string.usage_by_provider))
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                        ) {
                            report.providers.forEachIndexed { index, provider ->
                                val color = PROVIDER_PALETTE[index % PROVIDER_PALETTE.size]
                                val selected = selectedProviderId == provider.id
                                ProviderUsageRow(
                                    provider = provider,
                                    color = color,
                                    selected = selected,
                                    onClick = {
                                        selectedProviderId = if (selected) null else provider.id
                                    },
                                )
                            }
                        }
                    }
                }

                item(key = "models_section") {
                    val filteredProviders = selectedProviderId?.let { id ->
                        report.providers.filter { it.id == id }
                    } ?: report.providers
                    val modelRows = filteredProviders
                        .flatMap { p -> p.models.map { m -> p to m } }
                        .sortedByDescending { it.second.totals.tokens }
                    val denom = filteredProviders.sumOf { it.totals.tokens }.coerceAtLeast(1L).toDouble()

                    SmallTitle(text = stringResource(R.string.usage_by_model))
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                        ) {
                            modelRows.forEach { (provider, model) ->
                                val sharePct = ((model.totals.tokens / denom) * 100).toInt()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = model.model,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${provider.name} · ${model.totals.calls} ${stringResource(R.string.usage_calls_unit)} · $sharePct%",
                                            fontSize = 12.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                    Text(
                                        text = formatCompactTokenCount(model.totals.tokens.toInt().coerceAtLeast(0)),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (BuildConfig.DEBUG) {
                item(key = "debug_usage_tools") {
                    SmallTitle(text = stringResource(R.string.usage_debug_title))
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                text = stringResource(R.string.usage_debug_seed),
                                onClick = {
                                    scope.launch {
                                        TokenUsageRepository.seedDebugDemoData(context)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            TextButton(
                                text = stringResource(R.string.usage_debug_clear),
                                onClick = {
                                    scope.launch {
                                        TokenUsageRepository.clearAll(context)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
    }
}

@Composable
private fun TotalsSummaryCard(totals: TokenUsageQuery.UsageTotals) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.usage_total_tokens),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = formatLargeCount(totals.tokens),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MetricMini(label = stringResource(R.string.usage_metric_input), value = formatLargeCount(totals.input))
                MetricMini(label = stringResource(R.string.usage_metric_output), value = formatLargeCount(totals.output))
                MetricMini(label = stringResource(R.string.usage_metric_cached), value = formatLargeCount(totals.cached))
                MetricMini(label = stringResource(R.string.usage_metric_calls), value = totals.calls.toString())
            }
        }
    }
}

@Composable
private fun MetricMini(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun TrendChartCard(
    report: TokenUsageQuery.UsageReport,
    selectedBarIndex: Int,
    onSelectBar: (Int) -> Unit,
) {
    val providerOrder = remember(report.providers) {
        report.providers.mapIndexed { idx, p -> p.id to PROVIDER_PALETTE[idx % PROVIDER_PALETTE.size] }.toMap()
    }
    val maxBucket = remember(report.series) {
        report.series.maxOfOrNull { it.tokens }?.coerceAtLeast(1L) ?: 1L
    }
    val emptyBarColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val selectedStroke = MiuixTheme.colorScheme.primary

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.usage_trend_title),
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                val selectedBucket = report.series.getOrNull(selectedBarIndex)
                if (selectedBucket != null) {
                    Text(
                        text = "${formatBucketLabel(selectedBucket, report.step)} · ${formatLargeCount(selectedBucket.tokens)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .pointerInput(report.series.size) {
                        detectTapGestures { offset ->
                            val count = report.series.size
                            if (count > 0) {
                                val idx = ((offset.x / size.width) * count).toInt().coerceIn(0, count - 1)
                                onSelectBar(idx)
                            }
                        }
                    },
            ) {
                val count = report.series.size
                if (count == 0) return@Canvas
                val slotWidth = size.width / count.toFloat()
                val barWidth = (slotWidth * 0.65f).coerceAtLeast(3f)
                val gapOffset = (slotWidth - barWidth) / 2f

                report.series.forEachIndexed { idx, bucket ->
                    val x = idx * slotWidth + gapOffset
                    if (bucket.tokens <= 0L) {
                        drawRoundRect(
                            color = emptyBarColor,
                            topLeft = Offset(x, size.height - 4f),
                            size = Size(barWidth, 4f),
                            cornerRadius = CornerRadius(2f, 2f),
                        )
                    } else {
                        var currentBottom = size.height
                        bucket.byProvider.entries.forEach { (pid, tokens) ->
                            val segH = ((tokens.toFloat() / maxBucket.toFloat()) * (size.height - 6f)).coerceAtLeast(2f)
                            val top = (currentBottom - segH).coerceAtLeast(0f)
                            val color = if (idx == selectedBarIndex) selectedStroke else (providerOrder[pid] ?: PROVIDER_PALETTE[0])
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(x, top),
                                size = Size(barWidth, currentBottom - top),
                                cornerRadius = CornerRadius(3f, 3f),
                            )
                            currentBottom = top
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderUsageRow(
    provider: TokenUsageQuery.ProviderUsage,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val sharePct = (provider.share * 100).toInt()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (provider.deleted) "${provider.name} (${stringResource(R.string.usage_deleted_badge)})" else provider.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${provider.totals.calls} ${stringResource(R.string.usage_calls_unit)} · $sharePct%",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Text(
            text = formatLargeCount(provider.totals.tokens),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}

private fun formatBucketLabel(
    bucket: TokenUsageQuery.UsageBucket,
    step: TokenUsageQuery.UsageStep,
): String = when (step) {
    TokenUsageQuery.UsageStep.Hour -> bucket.start.format(DateTimeFormatter.ofPattern("HH:00", Locale.ROOT))
    TokenUsageQuery.UsageStep.Day -> bucket.start.format(DateTimeFormatter.ofPattern("MM/dd", Locale.ROOT))
    TokenUsageQuery.UsageStep.Week -> {
        val start = bucket.start.format(DateTimeFormatter.ofPattern("MM/dd", Locale.ROOT))
        val end = bucket.lastDay?.format(DateTimeFormatter.ofPattern("MM/dd", Locale.ROOT)) ?: start
        "$start-$end"
    }
}

private fun formatLargeCount(value: Long): String = when {
    value >= 1_000_000L -> String.format(Locale.ROOT, "%.2fM", value / 1_000_000.0)
    value >= 1_000L -> String.format(Locale.ROOT, "%.1fK", value / 1_000.0)
    else -> value.toString()
}
