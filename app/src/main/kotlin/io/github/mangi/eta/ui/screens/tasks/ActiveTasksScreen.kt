package io.github.mangi.eta.ui.screens.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeClient
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Forward
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.icon.symbol.SmallWindow
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 后台屏幕 / 多任务进度面板（Phase 1 - A2）。
 *
 * 通过 [AgentRuntimeClient.queryActiveRuns] 跨进程订阅运行时所有活跃任务，
 * 展示执行阶段、虚拟屏标识、状态摘要、应用席位排队等待提示，并支持一键打开对话或停止任务。
 */
@Composable
internal fun ActiveTasksScreen(
    onBack: () -> Unit,
    onOpenConversation: (conversationId: String) -> Unit,
    onOpenOverlaySettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember(context) { AgentRuntimeClient(context.applicationContext, AndroidAgentLogger) }
    var runs by remember { mutableStateOf<List<AgentRuntimeWire.ActiveRunSnapshot>>(emptyList()) }
    var runtimeAvailable by remember { mutableStateOf(true) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(client) {
        while (isActive) {
            val result = withContext(Dispatchers.IO) { client.queryActiveRuns() }
            nowMs = System.currentTimeMillis()
            when (result) {
                is AgentRuntimeClient.ActiveRunsQuery.Known -> {
                    runtimeAvailable = true
                    runs = result.runs
                }
                AgentRuntimeClient.ActiveRunsQuery.Unavailable -> {
                    runtimeAvailable = false
                    runs = emptyList()
                }
            }
            delay(1_200L)
        }
    }

    ScaffoldPage(
        title = stringResource(R.string.active_tasks_title),
        onBack = onBack,
    ) {
        if (runs.isEmpty()) {
            item(key = "active_tasks_empty") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.ListView),
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = if (runtimeAvailable) {
                                stringResource(R.string.active_tasks_empty_title)
                            } else {
                                stringResource(R.string.active_tasks_runtime_idle_title)
                            },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.active_tasks_empty_summary),
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        TextButton(
                            text = stringResource(R.string.active_tasks_open_overlay_settings),
                            onClick = onOpenOverlaySettings,
                        )
                    }
                }
            }
        } else {
            item(key = "active_tasks_header") {
                SmallTitle(stringResource(R.string.active_tasks_running_section, runs.size))
            }
            items(
                count = runs.size,
                key = { runs[it].runId },
            ) { index ->
                val run = runs[index]
                ActiveRunCard(
                    run = run,
                    nowMs = nowMs,
                    onOpenConversation = { onOpenConversation(run.conversationId) },
                    onStop = {
                        scope.launch(Dispatchers.IO) {
                            client.cancelRun(run.runId)
                        }
                    },
                )
            }
            item(key = "active_tasks_footer") {
                FooterHint(text = stringResource(R.string.active_tasks_footer_hint))
            }
        }
    }
}

@Composable
private fun ActiveRunCard(
    run: AgentRuntimeWire.ActiveRunSnapshot,
    nowMs: Long,
    onOpenConversation: () -> Unit,
    onStop: () -> Unit,
) {
    val phaseLabel = when (run.phase) {
        AgentRuntimeWire.RunPhase.Preparing -> stringResource(R.string.active_tasks_phase_preparing)
        AgentRuntimeWire.RunPhase.Running -> stringResource(R.string.active_tasks_phase_running)
        AgentRuntimeWire.RunPhase.WaitingForGui -> stringResource(R.string.active_tasks_phase_waiting_gui)
        AgentRuntimeWire.RunPhase.Paused -> stringResource(R.string.active_tasks_phase_paused)
        AgentRuntimeWire.RunPhase.Committing -> stringResource(R.string.active_tasks_phase_committing)
    }
    val elapsedSeconds = if (run.startedAtEpochMs > 0L) {
        ((nowMs - run.startedAtEpochMs).coerceAtLeast(0L) / 1000L).toInt()
    } else {
        0
    }
    val elapsedText = if (elapsedSeconds >= 60) {
        "${elapsedSeconds / 60}m ${elapsedSeconds % 60}s"
    } else {
        "${elapsedSeconds}s"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 10.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PhasePill(
                        text = phaseLabel,
                        highlighted = run.phase == AgentRuntimeWire.RunPhase.Running,
                    )
                    if (run.virtualDisplayActive) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MiuixTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.SmallWindow),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = stringResource(R.string.active_tasks_virtual_display_badge),
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
                Text(
                    text = elapsedText,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }

            if (run.statusText.isNotBlank()) {
                Text(
                    text = run.statusText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (run.waitingForPackage.isNotBlank()) {
                Text(
                    text = stringResource(R.string.active_tasks_waiting_app, run.waitingForPackage),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (run.targetAppPackage.isNotBlank()) {
                Text(
                    text = stringResource(R.string.active_tasks_target_app, run.targetAppPackage),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onOpenConversation,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Forward),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(text = stringResource(R.string.active_tasks_open_chat), fontSize = 13.sp)
                }
                Button(
                    onClick = onStop,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Prohibit),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(text = stringResource(R.string.active_tasks_stop), fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun PhasePill(
    text: String,
    highlighted: Boolean,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (highlighted) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                else MiuixTheme.colorScheme.surfaceContainerHighest,
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}
