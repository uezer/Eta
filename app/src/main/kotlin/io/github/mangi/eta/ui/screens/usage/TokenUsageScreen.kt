package io.github.mangi.eta.ui.screens.usage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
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
    val isZh = remember { Locale.getDefault().language == "zh" }
    val zone = remember { ZoneId.systemDefault() }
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

    val nowInstant = remember(rows, selectedPreset) { Instant.now() }
    val today = remember(nowInstant, zone) { nowInstant.atZone(zone).toLocalDate() }
    val report = remember(rows, selectedPreset, liveProviders, nowInstant, zone) {
        TokenUsageQuery.report(
            rows = rows,
            range = selectedPreset.range,
            now = nowInstant,
            zone = zone,
            liveProviders = liveProviders,
        )
    }

    // 切换时间范围后，若已选服务商在当前区间内无用量则重置为全部。
    LaunchedEffect(report) {
        val current = selectedProviderId ?: return@LaunchedEffect
        if (report.providers.none { it.id == current }) {
            selectedProviderId = null
        }
    }

    val providerColorMap = remember(report.providers) {
        report.providers.mapIndexed { idx, provider ->
            provider.id to PROVIDER_PALETTE[idx % PROVIDER_PALETTE.size]
        }.toMap()
    }

    ScaffoldPage(
        title = stringResource(R.string.route_token_usage),
        onBack = onBack,
        modifier = modifier,
    ) {
        item(key = "range_tabs") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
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
                Text(
                    text = formatRangeSubtitle(report.range, today, isZh),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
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
                    providerColors = providerColorMap,
                    selectedProviderId = selectedProviderId,
                    selectedBarIndex = selectedBarIndex,
                    today = today,
                    isZh = isZh,
                    onSelectBar = { idx ->
                        selectedBarIndex = if (selectedBarIndex == idx) -1 else idx
                    },
                )
            }

            item(key = "providers_section") {
                val maxProviderTokens = report.providers.maxOfOrNull { it.totals.tokens }?.coerceAtLeast(1L) ?: 1L
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SmallTitle(text = stringResource(R.string.usage_by_provider))
                    Text(
                        text = if (isZh) "点击筛选模型" else "Tap to filter",
                        fontSize = 11.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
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
                        report.providers.forEach { provider ->
                            val color = providerColorMap[provider.id] ?: PROVIDER_PALETTE[0]
                            val selected = selectedProviderId == provider.id
                            val dimmed = selectedProviderId != null && !selected
                            val displayName = if (provider.deleted) {
                                "${provider.name} (${stringResource(R.string.usage_deleted_badge)})"
                            } else {
                                provider.name
                            }
                            UsageRankRow(
                                title = displayName,
                                subtitle = "${provider.totals.calls} ${stringResource(R.string.usage_calls_unit)}",
                                color = color,
                                fraction = provider.totals.tokens.toFloat() / maxProviderTokens.toFloat(),
                                tokens = provider.totals.tokens,
                                share = provider.share,
                                monospaceTitle = false,
                                muted = provider.deleted,
                                selected = selected,
                                dimmed = dimmed,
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
                    .sortedWith(
                        compareByDescending<Pair<TokenUsageQuery.ProviderUsage, TokenUsageQuery.ModelUsage>> {
                            it.second.totals.tokens
                        }.thenByDescending { it.second.totals.calls },
                    )
                val denom = filteredProviders.sumOf { it.totals.tokens }.coerceAtLeast(1L).toDouble()
                val maxModelTokens = modelRows.maxOfOrNull { it.second.totals.tokens }?.coerceAtLeast(1L) ?: 1L
                val selectedProviderLabel = selectedProviderId?.let { id ->
                    report.providers.firstOrNull { it.id == id }?.name
                } ?: if (isZh) "全部服务商" else "All providers"

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SmallTitle(text = stringResource(R.string.usage_by_model))
                    Text(
                        text = selectedProviderLabel,
                        fontSize = 11.5.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ProviderFilterChip(
                                label = if (isZh) "全部" else "All",
                                selected = selectedProviderId == null,
                                deleted = false,
                                onClick = { selectedProviderId = null },
                            )
                            report.providers.forEach { provider ->
                                val chipLabel = if (provider.deleted) {
                                    "${provider.name} (${stringResource(R.string.usage_deleted_badge)})"
                                } else {
                                    provider.name
                                }
                                ProviderFilterChip(
                                    label = chipLabel,
                                    selected = selectedProviderId == provider.id,
                                    deleted = provider.deleted,
                                    onClick = { selectedProviderId = provider.id },
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                        ) {
                            modelRows.forEach { (provider, model) ->
                                val share = if (denom <= 0.0) 0.0 else model.totals.tokens.toDouble() / denom
                                val color = providerColorMap[provider.id] ?: PROVIDER_PALETTE[0]
                                UsageRankRow(
                                    title = model.model,
                                    subtitle = "${provider.name} · ${model.totals.calls} ${stringResource(R.string.usage_calls_unit)}",
                                    color = color,
                                    fraction = model.totals.tokens.toFloat() / maxModelTokens.toFloat(),
                                    tokens = model.totals.tokens,
                                    share = share,
                                    monospaceTitle = true,
                                    muted = false,
                                    selected = false,
                                    dimmed = false,
                                    onClick = null,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "usage_footer_note") {
                Text(
                    text = if (isZh) {
                        "仅统计本机模型接口返回的输入与输出 Token（含对话与上下文压缩），账本自动保留最近 ${TokenUsageQuery.KEEP_DAYS} 天记录。"
                    } else {
                        "Counts reflect model-reported input and output tokens across chats and compactions. The local ledger retains the last ${TokenUsageQuery.KEEP_DAYS} days."
                    },
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                )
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
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = formatLargeCount(totals.tokens),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Token",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrendChartCard(
    report: TokenUsageQuery.UsageReport,
    providerColors: Map<String, Color>,
    selectedProviderId: String?,
    selectedBarIndex: Int,
    today: LocalDate,
    isZh: Boolean,
    onSelectBar: (Int) -> Unit,
) {
    val niceTop = remember(report.series) {
        niceAxisMax(report.series.maxOfOrNull { it.tokens } ?: 0L)
    }
    val gridColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val emptyBarColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val gutterWidth = 42.dp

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
                    fontWeight = FontWeight.SemiBold,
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
                } else {
                    Text(
                        text = formatStepLabel(report.step, isZh),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }

            if (report.providers.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    report.providers.forEach { provider ->
                        val color = providerColors[provider.id] ?: PROVIDER_PALETTE[0]
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(color),
                            )
                            Text(
                                text = provider.name,
                                fontSize = 11.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .height(140.dp),
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(report.series.size) {
                            detectTapGestures { offset ->
                                val count = report.series.size
                                val plotWidth = (size.width - gutterWidth.toPx()).coerceAtLeast(1f)
                                if (count > 0 && offset.x <= plotWidth) {
                                    val idx = ((offset.x / plotWidth) * count).toInt().coerceIn(0, count - 1)
                                    onSelectBar(idx)
                                }
                            }
                        },
                ) {
                    val count = report.series.size
                    if (count == 0) return@Canvas
                    val plotWidth = (size.width - gutterWidth.toPx()).coerceAtLeast(1f)
                    val h = size.height
                    val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                    listOf(0f, 0.5f).forEach { ratio ->
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, h * ratio),
                            end = Offset(plotWidth, h * ratio),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dash,
                        )
                    }
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, h),
                        end = Offset(plotWidth, h),
                        strokeWidth = 1.dp.toPx(),
                    )

                    val gap = 2.dp.toPx()
                    val colWidth = ((plotWidth - gap * (count - 1)) / count).coerceAtLeast(2f)
                    val stepX = if (count > 1) (plotWidth - colWidth) / (count - 1) else 0f

                    report.series.forEachIndexed { idx, bucket ->
                        val x = idx * stepX
                        val isBarSelected = idx == selectedBarIndex
                        if (bucket.tokens <= 0L) {
                            drawRoundRect(
                                color = emptyBarColor,
                                topLeft = Offset(x, h - 3.dp.toPx()),
                                size = Size(colWidth, 3.dp.toPx()),
                                cornerRadius = CornerRadius(2f, 2f),
                            )
                        } else {
                            val entries = bucket.byProvider.entries.filter { it.value > 0L }
                            var bottom = h
                            entries.forEachIndexed { segIdx, (pid, tokens) ->
                                val isTop = segIdx == entries.lastIndex
                                val segH = ((tokens.toFloat() / niceTop.toFloat()) * h).coerceAtLeast(2f)
                                val drawnH = if (isTop) segH else (segH - gap * 0.5f).coerceAtLeast(1f)
                                val top = (bottom - drawnH).coerceAtLeast(0f)
                                val baseColor = providerColors[pid] ?: PROVIDER_PALETTE[0]
                                val color = when {
                                    selectedProviderId != null && selectedProviderId != pid -> baseColor.copy(alpha = 0.25f)
                                    selectedBarIndex >= 0 && !isBarSelected -> baseColor.copy(alpha = 0.45f)
                                    else -> baseColor
                                }
                                if (isTop) {
                                    val r = 4.dp.toPx().coerceAtMost(colWidth / 2f).coerceAtMost(bottom - top)
                                    drawPath(
                                        path = Path().apply {
                                            addRoundRect(
                                                RoundRect(
                                                    left = x,
                                                    top = top,
                                                    right = x + colWidth,
                                                    bottom = bottom,
                                                    topLeftCornerRadius = CornerRadius(r, r),
                                                    topRightCornerRadius = CornerRadius(r, r),
                                                ),
                                            )
                                        },
                                        color = color,
                                    )
                                } else {
                                    drawRect(
                                        color = color,
                                        topLeft = Offset(x, top),
                                        size = Size(colWidth, (bottom - top).coerceAtLeast(0f)),
                                    )
                                }
                                bottom -= segH
                            }
                        }
                    }
                }

                Text(
                    text = formatLargeCount(niceTop),
                    fontSize = 10.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(y = (-6).dp)
                        .width(38.dp),
                )
                Text(
                    text = formatLargeCount(niceTop / 2L),
                    fontSize = 10.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .offset(y = (-6).dp)
                        .width(38.dp),
                )
            }

            if (report.series.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = gutterWidth),
                ) {
                    Text(
                        text = formatAxisTick(report.series.first(), report.step, today, isLast = false, isZh = isZh),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                    if (report.series.size > 2) {
                        val mid = report.series[report.series.size / 2]
                        Text(
                            text = formatAxisTick(mid, report.step, today, isLast = false, isZh = isZh),
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                    if (report.series.size > 1) {
                        Text(
                            text = formatAxisTick(report.series.last(), report.step, today, isLast = true, isZh = isZh),
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.align(Alignment.CenterEnd),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderFilterChip(
    label: String,
    selected: Boolean,
    deleted: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainerHigh
    val fg = when {
        selected -> MiuixTheme.colorScheme.onPrimary
        deleted -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        else -> MiuixTheme.colorScheme.onSurface
    }
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun UsageRankRow(
    title: String,
    subtitle: String,
    color: Color,
    fraction: Float,
    tokens: Long,
    share: Double,
    monospaceTitle: Boolean,
    muted: Boolean,
    selected: Boolean,
    dimmed: Boolean,
    onClick: (() -> Unit)?,
) {
    val trackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
            .then(
                if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier,
            )
            .alpha(if (dimmed) 0.42f else 1f)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            Text(
                text = title,
                fontSize = if (monospaceTitle) 13.sp else 14.sp,
                fontFamily = if (monospaceTitle) FontFamily.Monospace else FontFamily.Default,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (muted) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatLargeCount(tokens),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(trackColor),
            ) {
                Canvas(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
                    val w = (size.width * fraction.coerceIn(0f, 1f)).coerceAtLeast(3.dp.toPx())
                    val r = 4.dp.toPx().coerceAtMost(w / 2f)
                    drawPath(
                        path = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    left = 0f,
                                    top = 0f,
                                    right = w,
                                    bottom = size.height,
                                    topRightCornerRadius = CornerRadius(r, r),
                                    bottomRightCornerRadius = CornerRadius(r, r),
                                ),
                            )
                        },
                        color = color,
                    )
                }
            }
            Text(
                text = "$subtitle · ${formatSharePercent(share)}",
                fontSize = 11.5.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
    }
}

private fun formatRangeSubtitle(
    range: TokenUsageQuery.UsageRange,
    today: LocalDate,
    isZh: Boolean,
): String {
    fun fmtDate(d: LocalDate): String = when {
        isZh && d.year == today.year -> "${d.monthValue}月${d.dayOfMonth}日"
        isZh -> "${d.year}年${d.monthValue}月${d.dayOfMonth}日"
        d.year == today.year -> d.format(DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH))
        else -> d.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH))
    }
    return when (range) {
        TokenUsageQuery.UsageRange.Last24Hours -> if (isZh) "过去 24 小时" else "Past 24 hours"
        is TokenUsageQuery.UsageRange.LastDays -> {
            val from = today.minusDays((range.days.coerceIn(1, TokenUsageQuery.KEEP_DAYS) - 1).toLong())
            if (isZh) "${fmtDate(from)} 至今天" else "${fmtDate(from)} – Today"
        }
        is TokenUsageQuery.UsageRange.Custom -> {
            val from = if (range.from.isAfter(range.to)) range.to else range.from
            val to = if (range.from.isAfter(range.to)) range.from else range.to
            if (from == to) fmtDate(from) else "${fmtDate(from)} – ${fmtDate(to)}"
        }
    }
}

private fun formatStepLabel(step: TokenUsageQuery.UsageStep, isZh: Boolean): String = when (step) {
    TokenUsageQuery.UsageStep.Hour -> if (isZh) "按小时" else "Hourly"
    TokenUsageQuery.UsageStep.Day -> if (isZh) "按天" else "Daily"
    TokenUsageQuery.UsageStep.Week -> if (isZh) "按周" else "Weekly"
}

private fun formatAxisTick(
    bucket: TokenUsageQuery.UsageBucket,
    step: TokenUsageQuery.UsageStep,
    today: LocalDate,
    isLast: Boolean,
    isZh: Boolean,
): String = when {
    step == TokenUsageQuery.UsageStep.Hour && isLast -> if (isZh) "现在" else "Now"
    step == TokenUsageQuery.UsageStep.Hour -> bucket.start.format(DateTimeFormatter.ofPattern("HH:00", Locale.ROOT))
    bucket.start.toLocalDate() == today -> if (isZh) "今天" else "Today"
    else -> "${bucket.start.monthValue}/${bucket.start.dayOfMonth}"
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

private fun formatSharePercent(share: Double): String {
    if (share > 0.0 && share < 0.01) return "<1%"
    return "${(share * 100.0).roundToInt()}%"
}

/** 网格线的顶: 不小于 [max] 的 1、2、4、6、8、10 乘 10 的幂，使一半处的刻度也为整数。 */
private fun niceAxisMax(max: Long): Long {
    if (max <= 0L) return 1L
    var scale = 1L
    while (scale <= Long.MAX_VALUE / 10L && scale * 10L < max) {
        scale *= 10L
    }
    return listOf(1L, 2L, 4L, 6L, 8L, 10L)
        .map { it * scale }
        .firstOrNull { it >= max }
        ?: max
}

private fun formatLargeCount(value: Long): String {
    val safe = value.coerceAtLeast(0L)
    return when {
        safe >= 1_000_000_000L -> String.format(Locale.ROOT, "%.2fB", safe / 1_000_000_000.0)
        safe >= 1_000_000L -> String.format(Locale.ROOT, "%.2fM", safe / 1_000_000.0)
        safe >= 1_000L -> String.format(Locale.ROOT, "%.1fK", safe / 1_000.0)
        else -> safe.toString()
    }
}
