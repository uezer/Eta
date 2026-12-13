/*
 * Clean-slate Phase 5 (G1) PersonalAgentScreen, built 1:1 after Mika PersonalAgentScreen.kt:
 * - Centered PersonalHeader: top-left back button + centered 58dp Eta badge + "Eta" wordmark + active task pill
 * - Centered welcome state + date-grouped symmetrical bubbles + Markdown replies + bottom pill PersonalComposer
 * - 3-Tab Segmented Profile Dialog (Tasks / Memory / Skills) + bottom-sheet Task detail
 */
package io.github.mangi.eta.ui.screens.personal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.personal.EtaPersonalRuntime
import io.github.mangi.eta.personal.PersonalSystemException
import io.github.mangi.eta.personal.PersonalTask
import io.github.mangi.eta.ui.components.chat.DeskNeedCard
import io.github.mangi.eta.ui.components.chat.DeskNeedItem
import io.github.mangi.eta.ui.components.chat.DeskNeedKind
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.markdown.MarkdownTone
import io.github.mangi.eta.ui.markdown.StaticMarkdown
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.ArrowDown
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
private fun rememberPersonalDayFormatter(): DateTimeFormatter {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }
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
    val palette = rememberPersonalPalette()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    var draft by rememberSaveable { mutableStateOf("") }
    var sendError by remember { mutableStateOf<String?>(null) }
    var showProfileDialog by rememberSaveable { mutableStateOf(false) }
    var selectedTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    var reviseInput by rememberSaveable { mutableStateOf("") }
    var newMemoryInput by rememberSaveable { mutableStateOf("") }
    var followLatest by rememberSaveable { mutableStateOf(true) }
    var composerHeight by remember { mutableIntStateOf(0) }
    var previousComposerHeight by remember { mutableIntStateOf(0) }

    val messages = remember(state.messages) {
        state.messages.filter { it.role != "task" && it.conversationText().isNotBlank() }
    }
    val activeTasks = remember(state.tasks) { state.tasks.filterNot { it.terminal } }
    val hasDemo = remember(state.tasks, state.messages) {
        state.tasks.any { it.id.startsWith("demo-") } || state.messages.any { it.id.startsWith("demo-") }
    }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = messages.size)
    var previousMessageCount by rememberSaveable { mutableIntStateOf(messages.size) }
    val zone = remember { ZoneId.systemDefault() }
    val dayFormat = rememberPersonalDayFormatter()

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.layoutInfo }.collect { (scrolling, layout) ->
            if (scrolling) {
                followLatest = (layout.visibleItemsInfo.lastOrNull()?.index ?: 0) >= layout.totalItemsCount - 3
            }
        }
    }

    LaunchedEffect(messages.size, streamingReply.length, busy) {
        val countChanged = previousMessageCount != messages.size
        previousMessageCount = messages.size
        if ((countChanged || busy) && followLatest && listState.layoutInfo.totalItemsCount > 0) {
            listState.scrollToItem(listState.layoutInfo.totalItemsCount - 1)
        }
    }

    LaunchedEffect(composerHeight) {
        val growth = composerHeight - previousComposerHeight
        previousComposerHeight = composerHeight
        if (growth > 0 && followLatest && !listState.isScrollInProgress) {
            listState.scrollBy(growth.toFloat())
        }
    }

    LaunchedEffect(selectedTaskId) {
        reviseInput = ""
    }

    fun submitMessage() {
        val text = draft.trim()
        if (text.isEmpty()) return
        draft = ""
        keyboard?.hide()
        followLatest = true
        scope.launch {
            runCatching { runtime.send(text) }.onFailure { err ->
                draft = text
                sendError = (err as? PersonalSystemException)?.message ?: err.message ?: "发送失败，请再试一次。"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .statusBarsPadding(),
    ) {
        PersonalHeader(
            active = activeTasks,
            hasDemo = hasDemo,
            palette = palette,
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
                contentPadding = PaddingValues(horizontal = PersonalSpace.Page, vertical = PersonalSpace.S12),
                verticalArrangement = Arrangement.spacedBy(PersonalSpace.S12),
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
                                text = "从这里，一直聊下去。",
                                style = PersonalType.LargeTitle,
                                color = palette.ink,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "想法、日常，和你交给我的事。\n随时回来，都能接着讲。",
                                style = PersonalType.Body,
                                color = palette.ink2,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = PersonalSpace.S12),
                            )
                            PersonalTextLink(
                                text = "查看当前模型",
                                onClick = onOpenModelProviders,
                                color = palette.accent,
                                style = PersonalType.Label,
                                modifier = Modifier.padding(top = PersonalSpace.S16),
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
                                text = dayFormat.format(date),
                                style = PersonalType.Micro,
                                color = palette.ink3,
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(vertical = PersonalSpace.S8),
                            )
                            Spacer(Modifier.height(PersonalSpace.S12))
                        }

                        if (linkedTask != null) {
                            Text(
                                text = "${linkedTask.title} · ${personalTaskStatusLabel(linkedTask.status)}",
                                style = PersonalType.Micro,
                                color = palette.ink2,
                                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                            )
                        }

                        val bubbleModifier = Modifier
                            .fillMaxWidth(if (isUser) 0.8f else 1f)
                            .wrapContentWidth(if (isUser) Alignment.End else Alignment.Start)
                            .background(
                                color = if (isUser) palette.accent else palette.answer,
                                shape = if (isUser) PersonalShapes.UserBubble else PersonalShapes.AnswerBubble,
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp)

                        if (isUser) {
                            Text(
                                text = text,
                                style = PersonalType.Body,
                                color = palette.onAccent,
                                modifier = bubbleModifier,
                            )
                        } else {
                            PersonalReplyBubble(
                                text = text,
                                isError = msg.error,
                                palette = palette,
                                bubbleModifier = bubbleModifier,
                                linkedTask = linkedTask,
                                isNoModel = msg.systemType == "no_model",
                                onOpenTask = { linkedTask?.let { selectedTaskId = it.id } },
                                onOpenModelProviders = onOpenModelProviders,
                            )
                        }

                        if (isUser && !msg.handled) {
                            Text(
                                text = "已收到",
                                style = PersonalType.Micro,
                                color = palette.ink3,
                                modifier = Modifier.padding(top = 4.dp, end = 5.dp),
                            )
                        }
                    }
                }

                if (busy) {
                    item("streaming") {
                        PersonalStreamingBubble(
                            text = streamingReply,
                            palette = palette,
                        )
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

            androidx.compose.animation.AnimatedVisibility(
                visible = !followLatest && messages.isNotEmpty(),
                enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .personalFloatShadow(palette, CircleShape, elevation = 4.dp)
                        .clip(CircleShape)
                        .background(palette.surface)
                        .border(0.5.dp, palette.edge, CircleShape)
                        .clickable(role = Role.Button) {
                            followLatest = true
                            scope.launch {
                                val lastIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                                listState.scrollToItem(lastIdx)
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.ArrowDown),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = palette.accent,
                    )
                    Text("回到最新消息", style = PersonalType.Hint, color = palette.accent)
                }
            }
        }

        PersonalComposer(
            text = draft,
            busy = busy,
            hasHistory = messages.isNotEmpty(),
            palette = palette,
            onTextChange = { draft = it },
            onSend = ::submitMessage,
            modifier = Modifier.onSizeChanged { composerHeight = it.height },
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

    val selectedTask = selectedTaskId?.let { id -> state.tasks.find { it.id == id } }
    if (selectedTask != null) {
        PersonalTaskSheet(
            task = selectedTask,
            reviseInput = reviseInput,
            onReviseInputChange = { reviseInput = it },
            onSubmitRevise = {
                if (reviseInput.isNotBlank()) {
                    runtime.reviseTask(selectedTask.id, reviseInput)
                    reviseInput = ""
                }
            },
            onDismiss = { selectedTaskId = null },
            onOpen = {
                selectedTaskId = null
                onDelegateToMainChat(selectedTask.goal)
            },
            onStop = {
                runtime.stopTask(selectedTask.id)
                selectedTaskId = null
            },
        )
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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(errorToShow, style = PersonalType.Caption, color = palette.ink)
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    PersonalTextLink(
                        text = "知道了",
                        color = palette.accent,
                        onClick = {
                            sendError = null
                            runtime.clearError()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonalHeader(
    active: List<PersonalTask>,
    hasDemo: Boolean,
    palette: PersonalPalette,
    onBack: () -> Unit,
    onOpenProfile: () -> Unit,
    onTask: (PersonalTask) -> Unit,
    onToggleDemo: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PersonalSpace.Page, vertical = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 4.dp),
        ) {
            PersonalBarIconButton(
                icon = MiuixIcons.Symbol.Back,
                contentDescription = "返回",
                onClick = onBack,
                palette = palette,
            )
        }

        if (BuildConfig.DEBUG) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp),
            ) {
                PersonalBarIconButton(
                    icon = MiuixIcons.Symbol.Ai,
                    contentDescription = if (hasDemo) "清除演示" else "演示预览",
                    onClick = onToggleDemo,
                    palette = palette,
                    tint = if (hasDemo) palette.accent else palette.ink2,
                )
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
                    .personalFloatShadow(palette, CircleShape, elevation = 6.dp)
                    .background(palette.surface, CircleShape)
                    .border(0.5.dp, palette.edge, CircleShape)
                    .clip(CircleShape)
                    .clickable(
                        onClickLabel = "查看活动",
                        role = Role.Button,
                        onClick = onOpenProfile,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                PersonalEtaLogo(size = 52.dp, palette = palette)
            }
            Text(
                text = "Eta",
                style = PersonalType.Wordmark,
                color = palette.ink,
                modifier = Modifier.padding(top = 7.dp),
            )

            val head = active.firstOrNull()
            if (head != null) {
                val tone = personalTaskTone(head, palette)
                val showAll = active.size > 1
                Row(
                    modifier = Modifier
                        .padding(top = PersonalSpace.S4)
                        .heightIn(min = 32.dp)
                        .clip(PersonalShapes.Pill)
                        .background(tone.fill)
                        .clickable(role = Role.Button) {
                            if (showAll) onOpenProfile() else onTask(head)
                        }
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(tone.icon),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = tone.ink,
                    )
                    Text(
                        text = if (showAll) "${active.size} 个任务进行中" else head.detail.ifBlank { head.title },
                        style = PersonalType.Hint,
                        color = tone.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = tone.ink,
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonalReplyBubble(
    text: String,
    isError: Boolean,
    palette: PersonalPalette,
    bubbleModifier: Modifier,
    linkedTask: PersonalTask?,
    isNoModel: Boolean,
    onOpenTask: () -> Unit,
    onOpenModelProviders: () -> Unit,
) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    Column {
        Box(modifier = bubbleModifier) {
            SelectionContainer {
                if (isError) {
                    Text(text = text, style = PersonalType.Body, color = palette.bad)
                } else {
                    StaticMarkdown(content = text, tone = MarkdownTone.Answer)
                }
            }
        }
        Row(
            modifier = Modifier.padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(onClickLabel = "复制", role = Role.Button) {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Eta Personal Reply", text))
                        copied = true
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = rememberSymbolPainter(if (copied) MiuixIcons.Symbol.Ok else MiuixIcons.Symbol.Copy),
                    contentDescription = if (copied) "已复制" else "复制",
                    modifier = Modifier.size(17.dp),
                    tint = if (copied) palette.ok else palette.ink2,
                )
            }
            if (linkedTask != null) {
                PersonalTextLink(
                    text = "查看任务",
                    onClick = onOpenTask,
                    color = palette.accent,
                    style = PersonalType.Hint,
                )
            }
            if (isNoModel) {
                PersonalTextLink(
                    text = "查看当前模型",
                    onClick = onOpenModelProviders,
                    color = palette.accent,
                    style = PersonalType.Hint,
                )
            }
        }
    }
}

@Composable
private fun PersonalStreamingBubble(
    text: String,
    palette: PersonalPalette,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentWidth(Alignment.Start)
            .background(palette.answer, PersonalShapes.AnswerBubble)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        if (text.isBlank()) {
            val transition = rememberInfiniteTransition(label = "personal-thinking")
            val dot1 by transition.animateFloat(
                initialValue = 0.28f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "dot1",
            )
            val dot2 by transition.animateFloat(
                initialValue = 0.28f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(520, delayMillis = 150, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "dot2",
            )
            val dot3 by transition.animateFloat(
                initialValue = 0.28f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(520, delayMillis = 300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "dot3",
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp),
            ) {
                listOf(dot1, dot2, dot3).forEach { a ->
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .alpha(a)
                            .clip(CircleShape)
                            .background(palette.ink2),
                    )
                }
            }
        } else {
            StaticMarkdown(content = text, tone = MarkdownTone.Answer)
        }
    }
}

@Composable
private fun PersonalComposer(
    text: String,
    busy: Boolean,
    hasHistory: Boolean,
    palette: PersonalPalette,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canSend = text.isNotBlank()
    val fade = remember(palette.bg) {
        Brush.verticalGradient(0f to palette.bg.copy(alpha = 0f), 0.25f to palette.bg, 1f to palette.bg)
    }
    val sendInteraction = remember { MutableInteractionSource() }
    val sendPressed by sendInteraction.collectIsPressedAsState()
    val sendScale by animateFloatAsState(
        targetValue = if (sendPressed && canSend) 0.90f else 1f,
        animationSpec = tween(120),
        label = "send-scale",
    )
    val sendBg by animateColorAsState(
        targetValue = if (canSend) palette.ink else palette.neutralSoft,
        animationSpec = tween(160),
        label = "send-bg",
    )
    val sendTint by animateColorAsState(
        targetValue = if (canSend) palette.bg else palette.ink3,
        animationSpec = tween(160),
        label = "send-tint",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(fade)
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(
                start = PersonalSpace.ComposerInset,
                end = PersonalSpace.ComposerInset,
                top = 10.dp,
                bottom = 6.dp,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .personalFloatShadow(palette, PersonalShapes.Composer, elevation = 6.dp)
                .clip(PersonalShapes.Composer)
                .background(palette.surface)
                .border(0.5.dp, palette.edge, PersonalShapes.Composer)
                .heightIn(min = PersonalSize.Composer)
                .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (text.isEmpty()) {
                    Text(
                        text = if (hasHistory) "继续聊，或交代一件任务…" else "和 Eta 聊聊，或交代一件任务…",
                        style = PersonalType.Body,
                        color = palette.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = onTextChange,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = PersonalType.Body.copy(
                        color = palette.ink,
                        textDirection = TextDirection.Content,
                    ),
                    cursorBrush = SolidColor(palette.accent),
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (canSend) onSend()
                    }),
                )
            }

            AnimatedContent(
                targetState = busy && !canSend,
                transitionSpec = {
                    (fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.85f)) togetherWith
                        (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.85f))
                },
                label = "composer-action",
            ) { showWorking ->
                if (showWorking) {
                    val pulseTransition = rememberInfiniteTransition(label = "composer-busy")
                    val pulse by pulseTransition.animateFloat(
                        initialValue = 0.45f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
                        label = "composer-busy-alpha",
                    )
                    Box(
                        modifier = Modifier
                            .size(PersonalSize.IconButton)
                            .clip(CircleShape)
                            .background(palette.accentSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .alpha(pulse)
                                .clip(RoundedCornerShape(3.dp))
                                .background(palette.accent),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(PersonalSize.IconButton)
                            .scale(sendScale)
                            .clip(CircleShape)
                            .background(sendBg)
                            .clickable(
                                interactionSource = sendInteraction,
                                indication = null,
                                enabled = canSend,
                                onClickLabel = "发送",
                                role = Role.Button,
                                onClick = onSend,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Send),
                            contentDescription = "发送",
                            modifier = Modifier.size(20.dp),
                            tint = sendTint,
                        )
                    }
                }
            }
        }
    }
}
