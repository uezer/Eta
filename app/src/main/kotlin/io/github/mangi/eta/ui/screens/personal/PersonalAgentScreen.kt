/*
 * Clean-slate Phase 5 (G1) PersonalAgentScreen, built 1:1 after Mika PersonalAgentScreen.kt.
 */
package io.github.mangi.eta.ui.screens.personal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.personal.EtaPersonalRuntime
import io.github.mangi.eta.personal.PersonalAgentCoordinator
import io.github.mangi.eta.personal.PersonalSystemException
import io.github.mangi.eta.personal.PersonalTask
import io.github.mangi.eta.ui.components.chat.DeskNeedCard
import io.github.mangi.eta.ui.components.chat.DeskNeedItem
import io.github.mangi.eta.ui.components.chat.DeskNeedKind
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class PersonalProfileTab(val label: String, val icon: ImageVector) {
    Tasks("任务", Icons.AutoMirrored.Rounded.List),
    Memory("长期记忆", Icons.Rounded.Book),
    Tools("能力", Icons.Rounded.AutoAwesome),
}

private data class PersonalTaskTone(val icon: ImageVector, val ink: Color, val fill: Color)

private fun personalTaskStatusLabel(status: String): String = when (status) {
    "running" -> "执行中"
    "queued" -> "排队中"
    "needs_you" -> "要你处理"
    "paused" -> "已暂停"
    "finishing" -> "整理结果中"
    "completed" -> "已完成"
    "cancelled" -> "已取消"
    "partial" -> "部分完成"
    else -> "未完成"
}

private fun personalTaskTone(task: PersonalTask, primary: Color): PersonalTaskTone = when (task.status) {
    "completed" -> PersonalTaskTone(Icons.Rounded.Check, Color(0xFF1B8A5A), Color(0xFF1B8A5A).copy(alpha = 0.14f))
    "needs_you", "paused", "partial" -> PersonalTaskTone(Icons.Rounded.Info, Color(0xFFE68A00), Color(0xFFE68A00).copy(alpha = 0.14f))
    "failed" -> PersonalTaskTone(Icons.Rounded.Info, Color(0xFFD93829), Color(0xFFD93829).copy(alpha = 0.14f))
    "cancelled" -> PersonalTaskTone(Icons.Rounded.Stop, Color(0xFF7A7A7A), Color(0xFF7A7A7A).copy(alpha = 0.12f))
    "queued" -> PersonalTaskTone(Icons.Rounded.Schedule, Color(0xFF7A7A7A), Color(0xFF7A7A7A).copy(alpha = 0.12f))
    else -> PersonalTaskTone(Icons.Rounded.AutoAwesome, primary, primary.copy(alpha = 0.14f))
}

@Composable
fun PersonalAgentScreen(
    onBack: () -> Unit,
    onOpenModelProviders: () -> Unit = {},
    onDelegateToMainChat: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val runtime = remember(context) { EtaPersonalRuntime.get(context) }
    val state by runtime.state.collectAsState()
    val busy by runtime.busy.collectAsState()
    val streamingReply by runtime.streamingReply.collectAsState()
    val runtimeError by runtime.error.collectAsState()
    val memoryText by runtime.memorySnapshot.collectAsState()
    val colors = MiuixTheme.colorScheme
    val scope = rememberCoroutineScope()

    var draft by rememberSaveable { mutableStateOf("") }
    var sendError by remember { mutableStateOf<String?>(null) }
    var showProfileDialog by rememberSaveable { mutableStateOf(false) }
    var selectedTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    var reviseInput by rememberSaveable { mutableStateOf("") }
    var newMemoryInput by rememberSaveable { mutableStateOf("") }
    var followLatest by rememberSaveable { mutableStateOf(true) }

    val messages = remember(state.messages) {
        state.messages.filter { it.role != "task" && it.conversationText().isNotBlank() }
    }
    val activeTasks = remember(state.tasks) { state.tasks.filterNot { it.terminal } }
    val hasDemo = remember(state.tasks, state.messages) {
        state.tasks.any { it.id.startsWith("demo-") } || state.messages.any { it.id.startsWith("demo-") }
    }
    val listState = rememberLazyListState()
    val zone = remember { ZoneId.systemDefault() }
    val dayFmt = remember { DateTimeFormatter.ofPattern("yyyy年M月d日") }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.layoutInfo }.collect { (scrolling, layout) ->
            if (scrolling) {
                followLatest = (layout.visibleItemsInfo.lastOrNull()?.index ?: 0) >= layout.totalItemsCount - 3
            }
        }
    }

    LaunchedEffect(messages.size, streamingReply.length) {
        if (followLatest && listState.layoutInfo.totalItemsCount > 0) {
            listState.scrollToItem(listState.layoutInfo.totalItemsCount - 1)
        }
    }

    fun submitMessage() {
        val text = draft.trim()
        if (text.isEmpty()) return
        draft = ""
        followLatest = true
        scope.launch {
            runCatching { runtime.send(text) }.onFailure { err ->
                draft = text
                sendError = (err as? PersonalSystemException)?.message ?: err.message ?: "发送失败"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding(),
    ) {
        PersonalHeader(
            active = activeTasks,
            hasDemo = hasDemo,
            onBack = onBack,
            onOpenProfile = {
                runtime.refreshMemorySnapshot()
                showProfileDialog = true
            },
            onTask = { selectedTaskId = it.id },
            onToggleDemo = {
                if (hasDemo) runtime.clearDemoPreview() else runtime.seedDemoPreview()
            },
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (messages.isEmpty() && !busy) {
                    item("welcome") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 60.dp, bottom = 40.dp, start = 12.dp, end = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "你的个人助手",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "直接发消息聊聊，或交代上网、操作手机、处理文件等任务；后台办事期间聊天照常继续。",
                                fontSize = 14.sp,
                                color = colors.onSurfaceVariantSummary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                            TextButton(
                                text = "检查主模型配置",
                                onClick = onOpenModelProviders,
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                    }
                }

                itemsIndexed(messages, key = { _, m -> m.id }) { idx, msg ->
                    val date = Instant.ofEpochMilli(msg.at).atZone(zone).toLocalDate()
                    val prevDate = messages.getOrNull(idx - 1)?.let {
                        Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate()
                    }
                    val linkedTask = msg.taskId?.let { id -> state.tasks.find { it.id == id } }
                    val isUser = msg.role == "user"
                    val text = msg.conversationText()

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                    ) {
                        if (date != prevDate) {
                            Text(
                                text = dayFmt.format(date),
                                fontSize = 11.sp,
                                color = colors.onSurfaceVariantSummary,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(vertical = 8.dp),
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        if (linkedTask != null) {
                            Text(
                                text = "${linkedTask.title} · ${personalTaskStatusLabel(linkedTask.status)}",
                                fontSize = 11.sp,
                                color = colors.onSurfaceVariantSummary,
                                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                            )
                        }
                        val bubbleShape = if (isUser) {
                            RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
                        } else {
                            RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
                        }
                        Box(
                            modifier = Modifier
                                .widthIn(max = if (isUser) 290.dp else 360.dp)
                                .background(
                                    color = if (isUser) colors.primary else colors.surfaceContainer,
                                    shape = bubbleShape,
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = text,
                                fontSize = 14.sp,
                                color = if (isUser) colors.onPrimary
                                else if (msg.error) Color(0xFFD93829)
                                else colors.onSurface,
                            )
                        }
                        if (isUser && !msg.handled) {
                            Text(
                                text = "已收到",
                                fontSize = 11.sp,
                                color = colors.onSurfaceVariantSummary,
                                modifier = Modifier.padding(top = 4.dp, end = 5.dp),
                            )
                        }
                        if (!isUser) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Eta Personal Reply", text))
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "复制",
                                        modifier = Modifier.size(16.dp),
                                        tint = colors.onSurfaceVariantSummary,
                                    )
                                }
                                if (linkedTask != null) {
                                    TextButton(text = "查看任务", onClick = { selectedTaskId = linkedTask.id })
                                }
                                if (msg.systemType == "no_model") {
                                    TextButton(text = "去配置主模型", onClick = onOpenModelProviders)
                                }
                            }
                        }
                    }
                }

                if (busy) {
                    item("streaming") {
                        Box(
                            modifier = Modifier
                                .background(
                                    colors.surfaceContainer,
                                    RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = streamingReply.ifBlank { "正在思考…" },
                                fontSize = 14.sp,
                                color = colors.onSurface,
                            )
                        }
                    }
                }

                activeTasks.filter { it.status == "needs_you" }.forEach { task ->
                    item("need-${task.id}") {
                        DeskNeedCard(
                            item = DeskNeedItem(
                                taskId = task.id,
                                title = task.title,
                                kind = DeskNeedKind.ANSWER,
                                prompt = task.detail.ifBlank { "后台任务需要你的补充指令。" },
                                footerHint = "回复直接传回该后台任务，不打断主对话",
                            ),
                            onAnswer = { reply -> runtime.reviseTask(task.id, reply) },
                            onCancel = { runtime.stopTask(task.id) },
                        )
                    }
                }
                item("bottom_anchor") { Spacer(Modifier.height(4.dp)) }
            }

            if (!followLatest && messages.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                        .shadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(colors.surfaceContainer)
                        .clickable {
                            followLatest = true
                            scope.launch {
                                val lastIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                                listState.scrollToItem(lastIdx)
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text("回到最新", fontSize = 12.sp, color = colors.primary)
                }
            }
        }

        PersonalComposer(
            text = draft,
            onTextChange = { draft = it },
            onSend = ::submitMessage,
        )
    }

    if (showProfileDialog) {
        PersonalProfileDialog(
            tasks = state.tasks,
            memoryText = memoryText,
            summaryText = state.summary,
            coveredCount = state.covered,
            newMemoryInput = newMemoryInput,
            onNewMemoryInputChange = { newMemoryInput = it },
            onAddMemory = {
                if (newMemoryInput.isNotBlank()) {
                    runtime.appendManualMemory(newMemoryInput)
                    newMemoryInput = ""
                }
            },
            onDismiss = { showProfileDialog = false },
            onTask = { task ->
                showProfileDialog = false
                selectedTaskId = task.id
            },
        )
    }

    val task: PersonalTask? = selectedTaskId?.let { id -> state.tasks.find { it.id == id } }
    if (task != null) {
        val tone = personalTaskTone(task, colors.primary)
        Dialog(
            onDismissRequest = { selectedTaskId = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(onClick = { selectedTaskId = null }),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 580.dp)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(colors.surface)
                        .clickable(enabled = false, onClick = {})
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                        .navigationBarsPadding(),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(tone.fill, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(tone.icon, contentDescription = null, modifier = Modifier.size(19.dp), tint = tone.ink)
                            }
                            Text(
                                text = personalTaskStatusLabel(task.status),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = tone.ink,
                            )
                        }
                        Text(
                            text = task.title,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        if (task.goal.isNotBlank() && task.goal != task.title) {
                            PersonalTaskSection("目标", task.goal)
                        }
                        if (task.detail.isNotBlank() && task.detail != task.goal && task.detail != task.result) {
                            PersonalTaskSection("进展", task.detail)
                        }
                        if (!task.result.isNullOrBlank()) {
                            PersonalTaskSection("结果", task.result)
                        }
                        if (!task.terminal) {
                            TextField(
                                value = reviseInput,
                                onValueChange = { reviseInput = it },
                                label = "补充或更正要求…",
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
                    Spacer(Modifier.height(12.dp))
                    if (!task.terminal && reviseInput.isNotBlank()) {
                        Button(
                            onClick = {
                                runtime.reviseTask(task.id, reviseInput)
                                reviseInput = ""
                            },
                            colors = ButtonDefaults.buttonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("补充要求")
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Button(
                        onClick = {
                            selectedTaskId = null
                            onDelegateToMainChat(task.goal)
                        },
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (task.status == "needs_you") "去处理这件事" else "转入主对话查看")
                    }
                    if (!task.terminal) {
                        TextButton(
                            text = "停止这件事",
                            onClick = {
                                runtime.stopTask(task.id)
                                selectedTaskId = null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    val errorToShow = sendError ?: runtimeError
    if (errorToShow != null) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = "提示",
            onDismissRequest = {
                sendError = null
                runtime.clearError()
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(errorToShow, fontSize = 13.sp)
                TextButton(
                    text = "知道了",
                    onClick = {
                        sendError = null
                        runtime.clearError()
                    },
                )
            }
        }
    }
}

@Composable
private fun PersonalHeader(
    active: List<PersonalTask>,
    hasDemo: Boolean,
    onBack: () -> Unit,
    onOpenProfile: () -> Unit,
    onTask: (PersonalTask) -> Unit,
    onToggleDemo: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 4.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
            }
        }

        if (BuildConfig.DEBUG) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp),
            ) {
                IconButton(onClick = onToggleDemo) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = if (hasDemo) "清除演示" else "演示预览",
                        tint = if (hasDemo) colors.primary else colors.onSurfaceVariantSummary,
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 250.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .shadow(6.dp, CircleShape)
                    .background(colors.surface, CircleShape)
                    .border(0.5.dp, colors.outline, CircleShape)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenProfile),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(colors.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "E",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary,
                    )
                }
            }
            Text(
                text = "Eta",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                modifier = Modifier.padding(top = 7.dp),
            )

            val head = active.firstOrNull()
            if (head != null) {
                val tone = personalTaskTone(head, colors.primary)
                val showAll = active.size > 1
                Row(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .heightIn(min = 32.dp)
                        .clip(CircleShape)
                        .background(tone.fill)
                        .clickable(role = Role.Button) { if (showAll) onOpenProfile() else onTask(head) }
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(tone.icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = tone.ink)
                    Text(
                        text = if (showAll) "${active.size} 件任务进行中" else head.detail.ifBlank { head.title },
                        fontSize = 12.sp,
                        color = tone.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(12.dp), tint = tone.ink)
                }
            }
        }
    }
}

@Composable
private fun PersonalComposer(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .background(colors.surfaceContainer, RoundedCornerShape(24.dp))
            .border(1.dp, colors.outline, RoundedCornerShape(24.dp))
            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) {
                Text(
                    text = "和个人助手聊聊，或交代一件任务…",
                    fontSize = 14.sp,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(fontSize = 14.sp, color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                maxLines = 4,
            )
        }
        val canSend = text.isNotBlank()
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (canSend) colors.primary else colors.surfaceContainerHigh)
                .clickable(enabled = canSend, onClick = onSend),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowUpward,
                contentDescription = "发送",
                modifier = Modifier.size(18.dp),
                tint = if (canSend) colors.onPrimary else colors.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun PersonalProfileDialog(
    tasks: List<PersonalTask>,
    memoryText: String,
    summaryText: String,
    coveredCount: Int,
    newMemoryInput: String,
    onNewMemoryInputChange: (String) -> Unit,
    onAddMemory: () -> Unit,
    onDismiss: () -> Unit,
    onTask: (PersonalTask) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    var selectedTab by rememberSaveable { mutableStateOf(PersonalProfileTab.Tasks) }
    val shape = RoundedCornerShape(28.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .shadow(12.dp, shape)
                    .background(colors.surface, shape)
                    .border(1.dp, colors.outline, shape)
                    .clip(shape)
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(colors.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("E", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                        }
                        Text(
                            text = "Eta",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    Box(Modifier.align(Alignment.TopEnd)) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "关闭")
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup()
                        .clip(CircleShape)
                        .background(colors.surfaceContainer)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    PersonalProfileTab.entries.forEach { tab ->
                        val active = tab == selectedTab
                        val ink = if (active) colors.onSurface else colors.onSurfaceVariantSummary
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .then(
                                    if (active) Modifier.shadow(2.dp, CircleShape).background(colors.surface, CircleShape)
                                    else Modifier,
                                )
                                .clip(CircleShape)
                                .selectable(selected = active, role = Role.Tab) { selectedTab = tab }
                                .padding(horizontal = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(tab.icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = ink)
                            Text(tab.label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ink, maxLines = 1)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 380.dp),
                ) {
                    when (selectedTab) {
                        PersonalProfileTab.Tasks -> {
                            if (tasks.isEmpty()) {
                                Text(
                                    text = "还没有委派过的后台任务",
                                    fontSize = 13.sp,
                                    color = colors.onSurfaceVariantSummary,
                                    modifier = Modifier.align(Alignment.Center),
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items(tasks.asReversed(), key = { it.id }) { task ->
                                        PersonalTaskCard(task = task, onClick = { onTask(task) })
                                    }
                                }
                            }
                        }

                        PersonalProfileTab.Memory -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TextField(
                                        value = newMemoryInput,
                                        onValueChange = onNewMemoryInputChange,
                                        label = "写入 MEMORY.md 长期偏好…",
                                        modifier = Modifier.weight(1f),
                                    )
                                    Button(onClick = onAddMemory) { Text("记住") }
                                }
                                Text(
                                    text = memoryText.ifBlank { "MEMORY.md 暂无长期记忆条目" }.take(1600),
                                    fontSize = 12.sp,
                                    color = colors.onSurfaceVariantSummary,
                                )
                            }
                        }

                        PersonalProfileTab.Tools -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PersonalAgentCoordinator.TOOLS.forEach { spec ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(colors.surfaceContainer, RoundedCornerShape(12.dp))
                                            .padding(12.dp),
                                    ) {
                                        Text(spec.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                                        Text(spec.description, fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                                    }
                                }
                                if (summaryText.isNotBlank()) {
                                    Text(
                                        text = "会话摘要（已覆盖 $coveredCount 条）：${summaryText.take(300)}",
                                        fontSize = 11.sp,
                                        color = colors.onSurfaceVariantSummary,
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

@Composable
private fun PersonalTaskCard(task: PersonalTask, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    val tone = personalTaskTone(task, colors.primary)
    val summary = task.result?.takeIf { it.isNotBlank() } ?: task.detail.ifBlank { task.goal }
    val desc = remember(summary) { summary.lineSequence().firstOrNull().orEmpty() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceContainer)
            .border(1.dp, colors.outline, RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(tone.fill, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(tone.icon, contentDescription = null, modifier = Modifier.size(19.dp), tint = tone.ink)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(task.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (desc.isNotBlank() && desc != task.title) {
                Text(desc, fontSize = 12.sp, color = colors.onSurfaceVariantSummary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (task.status != "completed" && task.status != "failed") {
                Text(personalTaskStatusLabel(task.status), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = tone.ink)
            }
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.onSurfaceVariantSummary)
    }
}

@Composable
private fun PersonalTaskSection(label: String, body: String) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceContainer, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.onSurfaceVariantSummary)
        Text(body, fontSize = 13.sp, color = colors.onSurface)
    }
}
