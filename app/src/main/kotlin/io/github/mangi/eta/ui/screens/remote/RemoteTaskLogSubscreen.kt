package io.github.mangi.eta.ui.screens.remote

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeClient
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.remote.RemoteServerState
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.StatusIdle
import io.github.mangi.eta.ui.components.StatusRunning
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.components.TopBarActionButton
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Waiting
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 远程任务记录子视图（对齐 Mika McpTaskLogScreen）。
 * 展示本机远程 HTTP / MCP 服务的请求统计与当前由 AgentRuntimeClient 维护的活跃运行任务。
 */
@Composable
internal fun RemoteTaskLogSubscreen(
    serverState: RemoteServerState,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val client = remember(context) { AgentRuntimeClient(context.applicationContext, AndroidAgentLogger) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var activeRuns by remember { mutableStateOf<List<AgentRuntimeWire.ActiveRunSnapshot>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selectedRun by remember { mutableStateOf<AgentRuntimeWire.ActiveRunSnapshot?>(null) }

    LaunchedEffect(reloadTick) {
        loading = true
        activeRuns = withContext(Dispatchers.IO) {
            when (val res = runCatching { client.queryActiveRuns() }.getOrNull()) {
                is AgentRuntimeClient.ActiveRunsQuery.Known -> res.runs
                else -> emptyList()
            }
        }
        loading = false
    }

    ScaffoldPage(
        title = "远程任务记录",
        onBack = onBack,
        actions = {
            TopBarActionButton(
                icon = MiuixIcons.Symbol.Refresh,
                contentDescription = "刷新",
                onClick = { reloadTick++ },
            )
        },
        overlay = {
            val detail = selectedRun
            GlassDialog(
                show = detail != null,
                backdrop = currentGlassOverlayBackdrop(),
                title = detail?.phase?.name ?: "任务详情",
                summary = detail?.let { formatRunOrigin(it) }.orEmpty(),
                onDismissRequest = { selectedRun = null },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (detail != null) {
                        Text(
                            text = detail.statusText.ifBlank { "无附加状态文本" },
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        if (detail.targetAppPackage.isNotBlank()) {
                            Text(
                                text = "目标应用：${detail.targetAppPackage}",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Text(
                            text = "任务 ID：${detail.runId}",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            text = "关闭",
                            minHeight = 36.dp,
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            onClick = { selectedRun = null },
                        )
                    }
                }
            }
        },
    ) {
        item(key = "remote_log_summary") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(top = 8.dp, bottom = 12.dp),
            ) {
                val dotColor = if (serverState.running) StatusSuccess else StatusIdle
                BasicComponent(
                    title = if (serverState.running) "服务运行中 · 端口 ${serverState.port}" else "远程服务未开启",
                    summary = "本次运行已处理 ${serverState.requestCount} 次电脑端 HTTP / MCP 请求",
                    startAction = {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(dotColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                        }
                    },
                )
            }
        }

        item(key = "remote_active_runs") {
            SmallTitle("当前活跃任务")
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 8.dp),
            ) {
                when {
                    loading -> {
                        BasicComponent(
                            title = "正在读取任务记录…",
                            startAction = {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Waiting),
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                        )
                    }
                    activeRuns.isEmpty() -> {
                        BasicComponent(
                            title = "还没有正在运行的远程任务",
                            summary = "电脑通过 CLI 或 MCP 发起、干预的任务会实时显示在这里",
                            startAction = {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Waiting),
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                        )
                    }
                    else -> {
                        activeRuns.forEach { run ->
                            BasicComponent(
                                title = run.statusText.ifBlank { run.operation.ifBlank { run.runId } },
                                summary = formatRunOrigin(run),
                                startAction = {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(StatusRunning.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Computer),
                                            contentDescription = null,
                                            tint = StatusRunning,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                },
                                onClick = { selectedRun = run },
                            )
                        }
                    }
                }
            }
            FooterHint("记录仅用于查看与排障，不会拦截任何远程或本机任务。点击单条任务可查看详细状态。")
        }
    }
}

private fun formatRunOrigin(run: AgentRuntimeWire.ActiveRunSnapshot): String {
    val time = if (run.startedAtEpochMs > 0L) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(run.startedAtEpochMs))
    } else ""
    val pkg = run.targetAppPackage.takeIf { it.isNotBlank() }
    return listOfNotNull(
        time.takeIf { it.isNotBlank() },
        run.phase.name,
        run.handoffSource.takeIf { it.isNotBlank() },
        pkg,
    ).joinToString(" · ")
}
