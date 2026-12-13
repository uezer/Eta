package io.github.mangi.eta.ui.components.chat

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeClient
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.CollapseList
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

internal enum class ChatTrayPriority(val rank: Int, val zhLabel: String) {
    NEEDS_YOU(0, "要你处理"),
    RUNNING(1, "执行中"),
    QUEUED(2, "排队中"),
}

internal data class ChatTrayTaskItem(
    val runId: String,
    val conversationId: String,
    val title: String,
    val stepLabel: String,
    val priority: ChatTrayPriority,
    val updatedAtMs: Long,
)

/**
 * 对话页紧凑任务托盘排序器，严格对齐 Mika `DeskTray.kt`（Apache-2.0）：
 * 要你处理（Paused / WaitingForGui）> 执行中（Running）> 排队中（waitingForPackage / Preparing），
 * 同优先级按开始时间降序。
 */
internal object ChatTaskTrayOrdering {
    fun sort(items: List<ChatTrayTaskItem>): List<ChatTrayTaskItem> =
        items.sortedWith(
            compareBy<ChatTrayTaskItem> { it.priority.rank }
                .thenByDescending { it.updatedAtMs },
        )

    fun fromSnapshots(snapshots: List<AgentRuntimeWire.ActiveRunSnapshot>): List<ChatTrayTaskItem> =
        sort(
            snapshots.map { snap ->
                val priority = when {
                    snap.phase == AgentRuntimeWire.RunPhase.Paused ||
                        snap.phase == AgentRuntimeWire.RunPhase.WaitingForGui -> ChatTrayPriority.NEEDS_YOU
                    snap.waitingForPackage.isNotBlank() ||
                        snap.phase == AgentRuntimeWire.RunPhase.Preparing -> ChatTrayPriority.QUEUED
                    else -> ChatTrayPriority.RUNNING
                }
                val title = snap.targetAppPackage.substringAfterLast('.').ifBlank { "后台任务" }
                val step = when {
                    snap.waitingForPackage.isNotBlank() -> "排队等待 ${snap.waitingForPackage.substringAfterLast('.')}"
                    snap.statusText.isNotBlank() -> snap.statusText
                    else -> priority.zhLabel
                }
                ChatTrayTaskItem(
                    runId = snap.runId,
                    conversationId = snap.conversationId,
                    title = title,
                    stepLabel = step,
                    priority = priority,
                    updatedAtMs = snap.startedAtEpochMs,
                )
            },
        )
}

@Composable
internal fun ChatTaskTrayHost(
    topInset: Dp,
    modifier: Modifier = Modifier,
    onJumpToConversation: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember(context) { AgentRuntimeClient(context.applicationContext, AndroidAgentLogger) }
    var runs by remember { mutableStateOf<List<AgentRuntimeWire.ActiveRunSnapshot>>(emptyList()) }

    LaunchedEffect(client) {
        while (isActive) {
            val result = withContext(Dispatchers.IO) { client.queryActiveRuns() }
            runs = when (result) {
                is AgentRuntimeClient.ActiveRunsQuery.Known -> result.runs
                AgentRuntimeClient.ActiveRunsQuery.Unavailable -> emptyList()
            }
            delay(1_500L)
        }
    }

    val ordered = remember(runs) { ChatTaskTrayOrdering.fromSnapshots(runs) }
    if (ordered.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val head = ordered.first()

    val nowMs by produceState(initialValue = System.currentTimeMillis(), ordered.isNotEmpty()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = topInset + 6.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TrayStatusDot(head.priority)
                Text(
                    text = head.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = "· ${head.stepLabel}",
                    fontSize = 12.sp,
                    color = if (head.priority == ChatTrayPriority.NEEDS_YOU) {
                        Color(0xFFE65100)
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (head.updatedAtMs > 0L) {
                    Text(
                        text = formatElapsedClock((nowMs - head.updatedAtMs).coerceAtLeast(0L)),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
                if (ordered.size > 1) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "+${ordered.size - 1}",
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                Icon(
                    painter = rememberSymbolPainter(
                        if (expanded) MiuixIcons.Symbol.CollapseList else MiuixIcons.Symbol.ExpandList,
                    ),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(18.dp),
                )
            }

            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ordered.forEach { item ->
                        val elapsed = if (item.updatedAtMs > 0L) {
                            formatElapsedClock((nowMs - item.updatedAtMs).coerceAtLeast(0L))
                        } else {
                            ""
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .clickable(enabled = item.conversationId.isNotBlank()) {
                                    onJumpToConversation(item.conversationId)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TrayStatusDot(item.priority)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = item.title,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (elapsed.isNotEmpty()) {
                                        Text(
                                            text = elapsed,
                                            fontSize = 11.sp,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                }
                                Text(
                                    text = "${item.priority.zhLabel} · ${item.stepLabel}",
                                    fontSize = 11.sp,
                                    color = if (item.priority == ChatTrayPriority.NEEDS_YOU) {
                                        Color(0xFFE65100)
                                    } else {
                                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = {
                                    scope.launch(Dispatchers.IO) {
                                        client.cancelRun(item.runId)
                                    }
                                },
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Prohibit),
                                    contentDescription = "停止任务",
                                    tint = MiuixTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 对齐 Mika `DeskTray.kt`：执行中外扩蓝圈、要你处理呼吸橙晕、排队静止灰点。 */
@Composable
private fun TrayStatusDot(priority: ChatTrayPriority) {
    val color = when (priority) {
        ChatTrayPriority.NEEDS_YOU -> Color(0xFFFF8F00)
        ChatTrayPriority.RUNNING -> MiuixTheme.colorScheme.primary
        ChatTrayPriority.QUEUED -> Color(0xFF9E9E9E)
    }
    val progress = if (priority == ChatTrayPriority.QUEUED) {
        0f
    } else {
        val spec = if (priority == ChatTrayPriority.RUNNING) {
            infiniteRepeatable<Float>(tween(1_600, easing = LinearEasing))
        } else {
            infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse)
        }
        rememberInfiniteTransition(label = "chat-tray-dot")
            .animateFloat(initialValue = 0f, targetValue = 1f, animationSpec = spec, label = "chat-tray-dot-t")
            .value
    }
    Box(
        modifier = Modifier
            .size(8.dp)
            .drawBehind {
                val radius = size.minDimension / 2f
                when (priority) {
                    ChatTrayPriority.RUNNING -> drawCircle(
                        color = color.copy(alpha = 0.7f * (1f - progress)),
                        radius = (radius + 4.dp.toPx()) * (0.5f + 0.9f * progress),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                    ChatTrayPriority.NEEDS_YOU -> drawCircle(
                        color = color.copy(alpha = 0.25f - 0.2f * progress),
                        radius = (radius + 4.dp.toPx()) * (1f + 0.3f * progress),
                    )
                    ChatTrayPriority.QUEUED -> Unit
                }
            }
            .clip(CircleShape)
            .background(color),
    )
}

private fun formatElapsedClock(elapsedMs: Long): String {
    val totalSec = (elapsedMs / 1_000L).coerceAtLeast(0L)
    val minutes = totalSec / 60L
    val seconds = totalSec % 60L
    return String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
}
