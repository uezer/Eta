package io.github.mangi.eta.ui.screens.timeline

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.archive.AgentRunArchiveStore
import io.github.mangi.eta.agent.runtime.ipc.AgentEvent
import io.github.mangi.eta.agent.timeline.RunTimelineReport
import io.github.mangi.eta.agent.timeline.RunTimelineReportExporter
import io.github.mangi.eta.agent.timeline.SourceCitation
import io.github.mangi.eta.agent.timeline.TimelineStepEntry
import io.github.mangi.eta.agent.timeline.TimelineStepStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Maintenance
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.io.File
import kotlin.math.roundToInt

private enum class TimelineTab(val zhLabel: String) {
    TIMELINE("执行时间线"),
    PLAYBACK("帧级回放"),
    SOURCES("来源溯源"),
}

private data class TimelineReportBundle(
    val report: RunTimelineReport,
    val screenshotByStepIndex: Map<Int, String> = emptyMap(),
    val isDemo: Boolean = false,
)

private val PLAYBACK_SPEEDS = listOf(0.5f, 1.0f, 2.0f)
private const val BASE_PLAYBACK_INTERVAL_MS = 1_600L

@Composable
internal fun RunTimelineScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()

    var bundles by remember { mutableStateOf<List<TimelineReportBundle>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var selectedRunIndex by remember { mutableIntStateOf(0) }
    var tab by remember { mutableStateOf(TimelineTab.TIMELINE) }
    var frameIndex by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }

    var pendingSaveContent by remember { mutableStateOf<String?>(null) }

    val saveMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val content = pendingSaveContent
        pendingSaveContent = null
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                Toast.makeText(context, "已保存 Markdown 报告", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "保存失败：${it.localizedMessage.orEmpty()}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val saveJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val content = pendingSaveContent
        pendingSaveContent = null
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                Toast.makeText(context, "已保存 JSON 报告", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "保存失败：${it.localizedMessage.orEmpty()}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(context) {
        val archived = withContext(Dispatchers.IO) {
            AgentRunArchiveStore.list(context)
                .sortedByDescending { it.createdAt }
                .map { projectArchivedRun(it) }
        }
        bundles = archived
        selectedRunIndex = 0
        loaded = true
    }

    val currentBundle = bundles.getOrNull(selectedRunIndex.coerceIn(0, (bundles.size - 1).coerceAtLeast(0)))
    val report = currentBundle?.report

    LaunchedEffect(selectedRunIndex, report?.runId) {
        frameIndex = 0
        isPlaying = false
    }

    LaunchedEffect(tab) {
        if (tab != TimelineTab.PLAYBACK) {
            isPlaying = false
        }
    }

    LaunchedEffect(isPlaying, playbackSpeed, report?.runId, report?.steps?.size) {
        val stepsCount = report?.steps?.size ?: 0
        if (!isPlaying || stepsCount <= 1) return@LaunchedEffect
        val intervalMs = (BASE_PLAYBACK_INTERVAL_MS / playbackSpeed).toLong().coerceAtLeast(350L)
        while (isPlaying) {
            delay(intervalMs)
            if (frameIndex < stepsCount - 1) {
                frameIndex += 1
            } else {
                isPlaying = false
            }
        }
    }

    fun copyExport(label: String, content: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, content))
        Toast.makeText(context, "已复制 $label 报告到剪贴板", Toast.LENGTH_SHORT).show()
    }

    fun shareReportFile(fileName: String, mimeType: String, content: String) {
        runCatching {
            val dir = File(context.cacheDir, "shared_reports").apply { mkdirs() }
            val file = File(dir, fileName)
            file.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(sendIntent, "分享任务报告"))
        }.onFailure {
            Toast.makeText(context, "分享失败：${it.localizedMessage.orEmpty()}", Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_run_timeline),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (BuildConfig.DEBUG) {
                        IconButton(
                            onClick = {
                                val demo = TimelineReportBundle(
                                    report = RunTimelineReportExporter.buildDemoReport(),
                                    isDemo = true,
                                )
                                val existingIdx = bundles.indexOfFirst { it.isDemo }
                                if (existingIdx >= 0) {
                                    selectedRunIndex = existingIdx
                                } else {
                                    bundles = listOf(demo) + bundles
                                    selectedRunIndex = 0
                                }
                                Toast.makeText(context, "已加载 Debug 演示报告", Toast.LENGTH_SHORT).show()
                            },
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Maintenance),
                                contentDescription = "生成演示报告",
                            )
                        }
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
            if (!loaded) {
                item(key = "loading") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "正在读取历史运行记录…",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else if (report == null) {
                item(key = "empty_runs") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "暂无历史运行记录",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "当 Eta 在后台完成任务执行并归档后，这里会自动展示完整的执行时间线、帧级回放与来源溯源报告。",
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
                if (bundles.size > 1) {
                    item(key = "run_selector") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            bundles.forEachIndexed { idx, item ->
                                val selected = idx == selectedRunIndex
                                val chipLabel = buildString {
                                    if (item.isDemo) append("[演示] ")
                                    append(item.report.taskTitle.take(18))
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            if (selected) MiuixTheme.colorScheme.primary
                                            else MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        )
                                        .clickable { selectedRunIndex = idx }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = chipLabel,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "header") {
                    val safeFileId = report.runId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "run" }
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
                                    text = "分享 Markdown",
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    onClick = {
                                        shareReportFile(
                                            fileName = "eta_report_$safeFileId.md",
                                            mimeType = "text/markdown",
                                            content = RunTimelineReportExporter.exportMarkdown(report),
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = "分享 JSON",
                                    onClick = {
                                        shareReportFile(
                                            fileName = "eta_report_$safeFileId.json",
                                            mimeType = "application/json",
                                            content = RunTimelineReportExporter.exportJson(report),
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    text = "保存 MD",
                                    onClick = {
                                        pendingSaveContent = RunTimelineReportExporter.exportMarkdown(report)
                                        saveMarkdownLauncher.launch("eta_report_$safeFileId.md")
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = "保存 JSON",
                                    onClick = {
                                        pendingSaveContent = RunTimelineReportExporter.exportJson(report)
                                        saveJsonLauncher.launch("eta_report_$safeFileId.json")
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = "复制 MD",
                                    onClick = {
                                        copyExport("Markdown", RunTimelineReportExporter.exportMarkdown(report))
                                    },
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
                        if (report.steps.isEmpty()) {
                            item(key = "timeline_empty") {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "本次运行未记录具体工具执行步骤。",
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.padding(16.dp),
                                    )
                                }
                            }
                        } else {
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
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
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
                    }

                    TimelineTab.PLAYBACK -> {
                        val safeIdx = frameIndex.coerceIn(0, (report.steps.size - 1).coerceAtLeast(0))
                        val cur = report.steps.getOrNull(safeIdx)
                        if (cur != null) {
                            val frameScreenshotRef = currentBundle.screenshotByStepIndex[cur.stepIndex]
                            item(key = "playback_card") {
                                val frameBitmap = remember(frameScreenshotRef) {
                                    decodeFrameBitmap(frameScreenshotRef)
                                }
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = "帧 ${safeIdx + 1} / ${report.steps.size} · ${cur.title}",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MiuixTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                PLAYBACK_SPEEDS.forEach { spd ->
                                                    val active = playbackSpeed == spd
                                                    val spdLabel = if (spd == 1.0f) "1×" else if (spd == 2.0f) "2×" else "0.5×"
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(999.dp))
                                                            .background(
                                                                if (active) MiuixTheme.colorScheme.primary
                                                                else MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                                            )
                                                            .clickable { playbackSpeed = spd }
                                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                                    ) {
                                                        Text(
                                                            text = spdLabel,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = if (active) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (frameBitmap != null) {
                                            Image(
                                                bitmap = frameBitmap.asImageBitmap(),
                                                contentDescription = cur.title,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(220.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                                .padding(14.dp),
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(
                                                    text = cur.frameCaption.ifBlank { cur.detail },
                                                    fontSize = 14.sp,
                                                    color = MiuixTheme.colorScheme.onSurface,
                                                )
                                                Text(
                                                    text = "工具：${cur.toolName} · 耗时：${RunTimelineReportExporter.formatDuration(cur.durationMs)}",
                                                    fontSize = 12.sp,
                                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                )
                                            }
                                        }

                                        if (report.steps.size > 1) {
                                            Slider(
                                                value = safeIdx.toFloat(),
                                                onValueChange = { v ->
                                                    isPlaying = false
                                                    frameIndex = v.roundToInt().coerceIn(0, report.steps.lastIndex)
                                                },
                                                valueRange = 0f..report.steps.lastIndex.toFloat(),
                                                steps = (report.steps.size - 2).coerceAtLeast(0),
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            TextButton(
                                                text = "上一帧",
                                                enabled = safeIdx > 0,
                                                onClick = {
                                                    isPlaying = false
                                                    frameIndex = (safeIdx - 1).coerceAtLeast(0)
                                                },
                                                modifier = Modifier.weight(1f),
                                            )
                                            IconButton(
                                                onClick = {
                                                    if (!isPlaying && safeIdx >= report.steps.lastIndex) {
                                                        frameIndex = 0
                                                    }
                                                    isPlaying = !isPlaying
                                                },
                                            ) {
                                                Icon(
                                                    painter = rememberSymbolPainter(
                                                        if (isPlaying) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play,
                                                    ),
                                                    contentDescription = if (isPlaying) "暂停播放" else "自动播放",
                                                    tint = MiuixTheme.colorScheme.primary,
                                                )
                                            }
                                            TextButton(
                                                text = "下一帧",
                                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                                enabled = safeIdx < report.steps.lastIndex,
                                                onClick = {
                                                    isPlaying = false
                                                    frameIndex = (safeIdx + 1).coerceAtMost(report.steps.lastIndex)
                                                },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    TimelineTab.SOURCES -> {
                        if (report.sources.isEmpty()) {
                            item(key = "sources_empty") {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "本次运行未采集到外部引用来源。",
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.padding(16.dp),
                                    )
                                }
                            }
                        } else {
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
    }
}

private fun projectArchivedRun(archived: AgentRunArchiveStore.ArchivedRun): TimelineReportBundle {
    val runId = archived.result.runId.ifBlank { archived.handoff.id }
    val title = archived.result.transcript
        .firstOrNull { it.role.equals("user", ignoreCase = true) && it.content.isNotBlank() }
        ?.content?.trim()?.lineSequence()?.firstOrNull()?.take(48)
        ?: archived.result.content.trim().lineSequence().firstOrNull()?.take(48)?.takeIf { it.isNotBlank() }
        ?: "历史运行 #${runId.take(6)}"

    val steps = mutableListOf<TimelineStepEntry>()
    val sources = mutableListOf<SourceCitation>()
    val screenshots = linkedMapOf<Int, String>()
    var totalTokens = 0
    var totalDurationMs = 0L
    val pendingToolArgs = mutableMapOf<String, String>()
    var stepCounter = 0

    archived.events.forEach { ev ->
        when (ev) {
            is AgentEvent.ToolStarted -> {
                pendingToolArgs[ev.toolCallId] = ev.argsPreview
            }
            is AgentEvent.ToolFinished -> {
                stepCounter += 1
                val args = pendingToolArgs.remove(ev.toolCallId).orEmpty()
                val status = when {
                    ev.success == false -> TimelineStepStatus.FAILED
                    ev.name.contains("present_to_user", ignoreCase = true) ||
                        ev.name.contains("handoff", ignoreCase = true) -> TimelineStepStatus.HANDOFF
                    ev.name.contains("guard", ignoreCase = true) ||
                        ev.name.contains("pacing", ignoreCase = true) -> TimelineStepStatus.GUARDED
                    else -> TimelineStepStatus.OK
                }
                steps += TimelineStepEntry(
                    stepIndex = stepCounter,
                    title = ev.command?.takeIf { it.isNotBlank() }?.take(36) ?: ev.name,
                    toolName = ev.name,
                    durationMs = 0L,
                    status = status,
                    detail = ev.resultSummary.ifBlank { args }.ifBlank { "已完成工具调用 ${ev.name}" },
                    frameCaption = if (ev.imageCount > 0) "附带 ${ev.imageCount} 张屏幕截图" else ev.resultSummary.take(80),
                )
            }
            is AgentEvent.HostedToolFinished -> {
                stepCounter += 1
                steps += TimelineStepEntry(
                    stepIndex = stepCounter,
                    title = ev.name,
                    toolName = ev.name,
                    durationMs = 0L,
                    status = if (ev.success) TimelineStepStatus.OK else TimelineStepStatus.FAILED,
                    detail = if (ev.success) "托管工具执行完成" else "托管工具执行失败",
                )
            }
            is AgentEvent.AssistantBlockEnd -> {
                ev.elapsedMs?.let { totalDurationMs += it }
                if (ev.sources.isNotEmpty()) {
                    val refStep = stepCounter.coerceAtLeast(1)
                    ev.sources.forEach { src ->
                        sources += SourceCitation(
                            stepIndex = refStep,
                            title = src.title.ifBlank { src.url },
                            sourceRef = src.url,
                            excerpt = src.title.ifBlank { src.url },
                        )
                    }
                }
            }
            is AgentEvent.UsageReceived -> {
                val u = ev.usage
                totalTokens += (u.inputTokens ?: 0) + (u.outputTokens ?: 0)
                totalDurationMs += (u.llmMs ?: 0L) + (u.toolMs ?: 0L)
            }
            is AgentEvent.RunFailed -> {
                stepCounter += 1
                steps += TimelineStepEntry(
                    stepIndex = stepCounter,
                    title = "执行中断",
                    toolName = "runtime",
                    durationMs = 0L,
                    status = TimelineStepStatus.FAILED,
                    detail = ev.reason.ifBlank { "任务运行失败" },
                )
            }
            else -> Unit
        }
    }

    if (steps.isEmpty()) {
        steps += TimelineStepEntry(
            stepIndex = 1,
            title = if (archived.result.ok) "完成回复" else "运行异常",
            toolName = "respond",
            durationMs = totalDurationMs,
            status = if (archived.result.ok) TimelineStepStatus.OK else TimelineStepStatus.FAILED,
            detail = archived.result.content.ifBlank { archived.result.error.orEmpty() }.ifBlank { "无详细输出" },
            tokens = totalTokens,
        )
    }

    archived.userImagePreviews.forEachIndexed { index, preview ->
        val stepIdx = steps.getOrNull(index)?.stepIndex ?: steps.firstOrNull()?.stepIndex ?: return@forEachIndexed
        screenshots[stepIdx] = preview
    }

    return TimelineReportBundle(
        report = RunTimelineReport(
            runId = runId,
            taskTitle = title,
            finishedAtMs = archived.createdAt,
            totalDurationMs = totalDurationMs,
            totalTokens = totalTokens,
            steps = steps,
            sources = sources.distinctBy { "${it.stepIndex}-${it.sourceRef}" },
        ),
        screenshotByStepIndex = screenshots,
        isDemo = false,
    )
}

private fun decodeFrameBitmap(ref: String?): Bitmap? {
    if (ref.isNullOrBlank()) return null
    return runCatching {
        when {
            ref.startsWith("data:image/") -> {
                val comma = ref.indexOf(',')
                if (comma < 0) return null
                val bytes = Base64.decode(ref.substring(comma + 1), Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
            else -> {
                val file = File(ref)
                if (file.isFile) BitmapFactory.decodeFile(file.absolutePath) else null
            }
        }
    }.getOrNull()
}
