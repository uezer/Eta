package io.github.mangi.eta.ui.components.chat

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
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
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TrayStatusDot(item.priority)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${item.priority.zhLabel} · ${item.stepLabel}",
                                    fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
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
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrayStatusDot(priority: ChatTrayPriority) {
    val color = when (priority) {
        ChatTrayPriority.NEEDS_YOU -> Color(0xFFFF8F00)
        ChatTrayPriority.RUNNING -> MiuixTheme.colorScheme.primary
        ChatTrayPriority.QUEUED -> Color(0xFF9E9E9E)
    }
    Box(
        modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(color),
    )
}
