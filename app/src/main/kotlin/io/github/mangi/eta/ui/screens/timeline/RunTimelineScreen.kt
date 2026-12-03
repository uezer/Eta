package io.github.mangi.eta.ui.screens.timeline

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.timeline.RunTimelineReportExporter
import io.github.mangi.eta.agent.timeline.TimelineStepStatus
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

private enum class TimelineTab(val zhLabel: String) {
    TIMELINE("执行时间线"),
    PLAYBACK("帧级回放"),
    SOURCES("来源溯源"),
}

@Composable
internal fun RunTimelineScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()
    val report = remember { RunTimelineReportExporter.buildDemoReport() }
    var tab by remember { mutableStateOf(TimelineTab.TIMELINE) }
    var frameIndex by remember { mutableIntStateOf(0) }

    fun copyExport(label: String, content: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, content))
        Toast.makeText(context, "已复制 $label 报告到剪贴板", Toast.LENGTH_SHORT).show()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_run_timeline),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .overScrollVertical(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = report.taskTitle,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${report.steps.size} 步 · ${RunTimelineReportExporter.formatDuration(report.totalDurationMs)} · ${report.totalTokens} tokens",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                text = "导出 Markdown",
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { copyExport("Markdown", RunTimelineReportExporter.exportMarkdown(report)) },
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = "导出 JSON",
                                onClick = { copyExport("JSON", RunTimelineReportExporter.exportJson(report)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            item(key = "tabs") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimelineTab.entries.forEach { t ->
                        val selected = tab == t
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (selected) MiuixTheme.colorScheme.primary
                                    else MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                )
                                .clickable { tab = t }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = t.zhLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            when (tab) {
                TimelineTab.TIMELINE -> {
                    items(report.steps, key = { it.stepIndex }) { step ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${step.stepIndex}. ${step.title}",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = step.status.zhLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = when (step.status) {
                                            TimelineStepStatus.OK -> Color(0xFF2E7D32)
                                            TimelineStepStatus.GUARDED, TimelineStepStatus.HANDOFF -> Color(0xFFE65100)
                                            TimelineStepStatus.FAILED -> MiuixTheme.colorScheme.error
                                        },
                                    )
                                }
                                Text(
                                    text = "${step.toolName} · ${RunTimelineReportExporter.formatDuration(step.durationMs)} · ${step.tokens} tok",
                                    fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Text(
                                    text = step.detail,
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
                TimelineTab.PLAYBACK -> {
                    val safeIdx = frameIndex.coerceIn(0, (report.steps.size - 1).coerceAtLeast(0))
                    val cur = report.steps.getOrNull(safeIdx)
                    if (cur != null) {
                        item(key = "playback_card") {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "帧 ${safeIdx + 1} / ${report.steps.size} · ${cur.title}",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                            .padding(16.dp),
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(text = cur.frameCaption.ifBlank { cur.detail }, fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurface)
                                            Text(text = "工具：${cur.toolName} · 耗时：${RunTimelineReportExporter.formatDuration(cur.durationMs)}", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        TextButton(
                                            text = "上一帧",
                                            enabled = safeIdx > 0,
                                            onClick = { frameIndex = (safeIdx - 1).coerceAtLeast(0) },
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            text = "下一帧",
                                            colors = ButtonDefaults.textButtonColorsPrimary(),
                                            enabled = safeIdx < report.steps.lastIndex,
                                            onClick = { frameIndex = (safeIdx + 1).coerceAtMost(report.steps.lastIndex) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                TimelineTab.SOURCES -> {
                    items(report.sources, key = { "${it.stepIndex}-${it.sourceRef}" }) { src ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "第 ${src.stepIndex} 步 · ${src.title}",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                                Text(
                                    text = src.sourceRef,
                                    fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Text(
                                    text = src.excerpt,
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
