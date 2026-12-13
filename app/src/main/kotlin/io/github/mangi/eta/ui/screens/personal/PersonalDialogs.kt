package io.github.mangi.eta.ui.screens.personal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mangi.eta.personal.PersonalAgentCoordinator
import io.github.mangi.eta.personal.PersonalTask
import io.github.mangi.eta.ui.markdown.MarkdownTone
import io.github.mangi.eta.ui.markdown.StaticMarkdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Bookmark
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import java.io.File

internal enum class PersonalProfileTab(val label: String, val icon: VariableSymbol) {
    Tasks("任务", MiuixIcons.Symbol.ListView),
    Memory("记忆", MiuixIcons.Symbol.Bookmark),
    Skills("技能", MiuixIcons.Symbol.Ai),
}

@Composable
internal fun PersonalProfileDialog(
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
    val palette = rememberPersonalPalette()
    var selectedTab by rememberSaveable { mutableStateOf(PersonalProfileTab.Tasks) }
    val density = LocalDensity.current
    val maxContentHeight = if (selectedTab == PersonalProfileTab.Tasks) 300.dp else 520.dp

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (palette.isDark) 0.56f else 0.34f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(PersonalSpace.S12),
            contentAlignment = Alignment.Center,
        ) {
            val compact = maxHeight < 360.dp
            val showTabIcons = maxWidth >= 284.dp && density.fontScale <= 1.6f

            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .personalCardSurface(palette, PersonalShapes.Dialog, elevation = 10.dp)
                    .clip(PersonalShapes.Dialog)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(
                        horizontal = PersonalSpace.S12,
                        vertical = if (compact) PersonalSpace.S12 else PersonalSpace.S16,
                    ),
                verticalArrangement = Arrangement.spacedBy(if (compact) PersonalSpace.S8 else PersonalSpace.S12),
            ) {
                Box(Modifier.fillMaxWidth()) {
                    if (compact) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 40.dp),
                            horizontalArrangement = Arrangement.spacedBy(PersonalSpace.S8),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PersonalEtaLogo(size = 36.dp, palette = palette)
                            Text("Eta", style = PersonalType.Wordmark, color = palette.ink, maxLines = 1)
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = PersonalSpace.S4),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            PersonalEtaLogo(size = 52.dp, palette = palette)
                            Text(
                                text = "Eta",
                                style = PersonalType.Wordmark,
                                color = palette.ink,
                                modifier = Modifier.padding(top = PersonalSpace.S8),
                            )
                        }
                    }
                    Box(Modifier.align(Alignment.TopEnd)) {
                        PersonalBarIconButton(
                            icon = MiuixIcons.Symbol.Close1,
                            contentDescription = "关闭",
                            onClick = onDismiss,
                            palette = palette,
                        )
                    }
                }

                PersonalProfileTabs(
                    selected = selectedTab,
                    showIcons = showTabIcons,
                    palette = palette,
                    onSelect = { selectedTab = it },
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 136.dp, max = maxContentHeight),
                ) {
                    when (selectedTab) {
                        PersonalProfileTab.Tasks -> {
                            if (tasks.isEmpty()) {
                                Text(
                                    text = "还没有任务。",
                                    style = PersonalType.Body,
                                    color = palette.ink2,
                                    modifier = Modifier.align(Alignment.Center),
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = PersonalSpace.S8),
                                    verticalArrangement = Arrangement.spacedBy(PersonalSpace.S12),
                                ) {
                                    items(tasks.asReversed(), key = { it.id }) { task ->
                                        PersonalTaskCard(task = task, palette = palette, onClick = { onTask(task) })
                                    }
                                }
                            }
                        }

                        PersonalProfileTab.Memory -> {
                            key(selectedTab) {
                                PersonalMemoryTabContent(
                                    memoryText = memoryText,
                                    newMemoryInput = newMemoryInput,
                                    onNewMemoryInputChange = onNewMemoryInputChange,
                                    onAddMemory = onAddMemory,
                                    palette = palette,
                                )
                            }
                        }

                        PersonalProfileTab.Skills -> {
                            key(selectedTab) {
                                PersonalSkillsTabContent(
                                    summaryText = summaryText,
                                    coveredCount = coveredCount,
                                    palette = palette,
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
internal fun PersonalProfileTabs(
    selected: PersonalProfileTab,
    showIcons: Boolean,
    palette: PersonalPalette,
    onSelect: (PersonalProfileTab) -> Unit,
) {
    val labels = remember { PersonalProfileTab.entries.map { it.label } }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widest = with(density) {
            labels.maxOf { measurer.measure(it, PersonalType.Label, maxLines = 1).size.width }.toDp()
        }
        val slot = (maxWidth - 6.dp - 4.dp) / 3
        val stacked = widest + PersonalSpace.S4 * 2 + (if (showIcons) 20.dp else 0.dp) > slot

        val item: @Composable (PersonalProfileTab, String, Modifier) -> Unit = { tab, label, modifier ->
            val active = tab == selected
            val ink = if (active) palette.ink else palette.ink2
            Row(
                modifier = modifier
                    .heightIn(min = 42.dp)
                    .then(if (active) Modifier.personalCardSurface(palette, CircleShape, elevation = 1.dp) else Modifier)
                    .clip(CircleShape)
                    .selectable(selected = active, role = Role.Tab) { onSelect(tab) }
                    .padding(horizontal = PersonalSpace.S4),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showIcons) {
                    Icon(
                        painter = rememberSymbolPainter(tab.icon),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = ink,
                    )
                }
                Text(label, style = PersonalType.Label, color = ink, maxLines = 1)
            }
        }

        if (stacked) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .clip(PersonalShapes.Sheet)
                    .background(palette.fill)
                    .padding(3.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                PersonalProfileTab.entries.forEachIndexed { i, tab ->
                    item(tab, labels[i], Modifier.fillMaxWidth())
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .clip(CircleShape)
                    .background(palette.fill)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                PersonalProfileTab.entries.forEachIndexed { i, tab ->
                    item(tab, labels[i], Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PersonalMemoryTabContent(
    memoryText: String,
    newMemoryInput: String,
    onNewMemoryInputChange: (String) -> Unit,
    onAddMemory: () -> Unit,
    palette: PersonalPalette,
) {
    val context = LocalContext.current
    val entries = remember(memoryText) {
        memoryText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.removePrefix("- ").removePrefix("* ").trim() }
            .filter { it.isNotEmpty() }
            .toList()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = PersonalSpace.S8),
        verticalArrangement = Arrangement.spacedBy(PersonalSpace.S12),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(PersonalSpace.S8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = newMemoryInput,
                onValueChange = onNewMemoryInputChange,
                label = "写入 MEMORY.md 长期偏好…",
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = onAddMemory,
                enabled = newMemoryInput.isNotBlank(),
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text("记住")
            }
        }

        if (entries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "MEMORY.md 暂无长期记忆条目。",
                    style = PersonalType.Caption,
                    color = palette.ink2,
                )
            }
        } else {
            entries.asReversed().forEach { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(PersonalShapes.Card)
                        .background(palette.fill)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry,
                        style = PersonalType.Caption,
                        color = palette.ink,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Eta Memory", entry))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Copy),
                            contentDescription = "复制记忆",
                            modifier = Modifier.size(15.dp),
                            tint = palette.ink3,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonalSkillsTabContent(
    summaryText: String,
    coveredCount: Int,
    palette: PersonalPalette,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = PersonalSpace.S8),
        verticalArrangement = Arrangement.spacedBy(PersonalSpace.S8),
    ) {
        PersonalAgentCoordinator.TOOLS.forEach { spec ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(PersonalShapes.Card)
                    .background(palette.fill)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(spec.name, style = PersonalType.Label, color = palette.ink)
                Text(spec.description, style = PersonalType.Caption, color = palette.ink2)
            }
        }
        if (summaryText.isNotBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(PersonalShapes.Card)
                    .background(palette.accentSoft)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "会话摘要（已覆盖 $coveredCount 条）",
                    style = PersonalType.Label,
                    color = palette.accent,
                )
                Text(
                    text = summaryText.take(360),
                    style = PersonalType.Caption,
                    color = palette.ink2,
                )
            }
        }
    }
}

@Composable
internal fun PersonalTaskIcon(
    tone: PersonalTaskTone,
    contentDescription: String?,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(tone.fill, PersonalShapes.Chip),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(tone.icon),
            contentDescription = contentDescription,
            modifier = Modifier.size(19.dp),
            tint = tone.ink,
        )
    }
}

@Composable
internal fun PersonalTaskCard(
    task: PersonalTask,
    palette: PersonalPalette,
    onClick: () -> Unit,
) {
    val tone = personalTaskTone(task, palette)
    val summary = task.result?.takeIf { it.isNotBlank() } ?: task.detail.ifBlank { task.goal }
    val desc = remember(summary) { summary.lineSequence().firstOrNull().orEmpty() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .personalCardSurface(palette, PersonalShapes.Card, elevation = 1.dp)
            .clip(PersonalShapes.Card)
            .clickable(onClickLabel = "查看任务详情", role = Role.Button, onClick = onClick)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PersonalTaskIcon(tone, personalTaskStatusLabel(task.status).takeIf { task.iconOnlyStatus })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = task.title,
                style = PersonalType.BodyStrong,
                color = palette.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (desc.isNotBlank() && desc != task.title) {
                Text(
                    text = desc,
                    style = PersonalType.Caption,
                    color = palette.ink2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!task.iconOnlyStatus) {
                Text(
                    text = personalTaskStatusLabel(task.status),
                    style = PersonalType.Label,
                    color = tone.ink,
                )
            }
        }
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
            contentDescription = null,
            modifier = Modifier.size(PersonalSize.SmallIcon),
            tint = palette.ink3,
        )
    }
}

@Composable
internal fun PersonalTaskSheet(
    task: PersonalTask,
    reviseInput: String,
    onReviseInputChange: (String) -> Unit,
    onSubmitRevise: () -> Unit,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onStop: () -> Unit,
    onReplay: (() -> Unit)? = null,
) {
    val palette = rememberPersonalPalette()
    val tone = personalTaskTone(task, palette)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (palette.isDark) 0.56f else 0.34f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 580.dp)
                    .clip(PersonalShapes.SheetTop)
                    .background(palette.surface)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(horizontal = PersonalSpace.S20)
                    .navigationBarsPadding(),
            ) {
                // Drag indicator handle
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(palette.ink3.copy(alpha = 0.32f)),
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = PersonalSpace.S16),
                    verticalArrangement = Arrangement.spacedBy(PersonalSpace.S16),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PersonalTaskIcon(tone, personalTaskStatusLabel(task.status).takeIf { task.iconOnlyStatus })
                        if (!task.iconOnlyStatus) {
                            Text(
                                text = personalTaskStatusLabel(task.status),
                                style = PersonalType.Label,
                                color = tone.ink,
                            )
                        }
                    }

                    Text(
                        text = task.title,
                        style = PersonalType.LargeTitle,
                        color = palette.ink,
                    )

                    if (task.goal.isNotBlank() && task.goal != task.title) {
                        PersonalTaskSection("任务目标", task.goal, palette)
                    }
                    if (task.detail.isNotBlank() && task.detail != task.goal && task.detail != task.result) {
                        PersonalTaskSection("进展", task.detail, palette)
                    }
                    if (!task.result.isNullOrBlank()) {
                        PersonalTaskSection("任务结果", task.result, palette)
                    }
                    if (!task.terminal) {
                        TextField(
                            value = reviseInput,
                            onValueChange = onReviseInputChange,
                            label = "补充或更正要求…",
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                HorizontalDivider(color = palette.hair)

                if (!task.terminal && reviseInput.isNotBlank()) {
                    Button(
                        onClick = onSubmitRevise,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = PersonalSpace.S12)
                            .heightIn(min = PersonalSize.Button),
                    ) {
                        Text("发送补充要求", style = PersonalType.BodyStrong, color = palette.onAccent)
                    }
                }

                Button(
                    onClick = onOpen,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = PersonalSpace.S12, bottom = if (onReplay == null && task.terminal) PersonalSpace.S16 else PersonalSpace.S8)
                        .heightIn(min = PersonalSize.Button),
                ) {
                    Text(
                        text = if (task.status == "needs_you") "打开任务处理" else "查看执行过程",
                        style = PersonalType.BodyStrong,
                        color = palette.onAccent,
                    )
                }

                onReplay?.let { replay ->
                    PersonalTextLink(
                        text = "查看回放",
                        onClick = replay,
                        color = palette.accent,
                        style = PersonalType.Label,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = if (task.terminal) PersonalSpace.S8 else 2.dp),
                    )
                }

                if (!task.terminal) {
                    PersonalTextLink(
                        text = "停止这项任务",
                        onClick = onStop,
                        color = palette.bad,
                        style = PersonalType.Label,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = PersonalSpace.S8),
                    )
                }
            }
        }
    }
}

@Composable
internal fun PersonalTaskSection(
    label: String,
    body: String,
    palette: PersonalPalette,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.fill, PersonalShapes.Card)
            .padding(PersonalSpace.S16),
        verticalArrangement = Arrangement.spacedBy(PersonalSpace.S8),
    ) {
        Text(label, style = PersonalType.Label, color = palette.ink2)
        StaticMarkdown(content = body, tone = MarkdownTone.Answer)
    }
}

/**
 * Mika PersonalReplayDialog 1:1 Miuix KMP 实现：支持实时画面与录制帧回放、捏合缩放、自定义进度条。
 */
internal data class PersonalReplayFrame(
    val atMs: Long,
    val file: File,
)

@Composable
internal fun PersonalReplayDialog(
    frames: List<PersonalReplayFrame>?,
    liveFrame: Bitmap?,
    isLive: Boolean,
    onDismiss: () -> Unit,
) {
    val palette = rememberPersonalPalette()
    val recorded = frames.orEmpty()
    val first = recorded.firstOrNull()?.atMs ?: 0L
    val duration = recorded.lastOrNull()?.let { (it.atMs - first).coerceAtLeast(0L) } ?: 0L
    var seekPosition by remember { mutableStateOf<Long?>(null) }
    var playing by remember { mutableStateOf(false) }
    val position = seekPosition?.coerceIn(0L, duration) ?: duration

    LaunchedEffect(playing, duration) {
        while (playing) {
            delay(100)
            val next = (seekPosition ?: duration) + 100
            if (next >= duration) {
                seekPosition = null
                playing = false
            } else {
                seekPosition = next
            }
        }
    }

    val latestFrame = liveFrame?.takeUnless { it.isRecycled }
    val showLive = isLive && seekPosition == null && latestFrame != null
    val file = if (showLive) {
        null
    } else {
        val index = recorded.binarySearchBy(first + position) { it.atMs }
        recorded.getOrNull(if (index >= 0) index else -index - 2)?.file
    }
    val recordedFrame by produceState<Bitmap?>(null, file) {
        if (file != null) {
            value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path) }
        }
    }
    val image = if (showLive) latestFrame else recordedFrame ?: latestFrame

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(PersonalSpace.S12),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("手机画面", style = PersonalType.Title, color = palette.ink)
                PersonalBarIconButton(
                    icon = MiuixIcons.Symbol.Close1,
                    contentDescription = "关闭",
                    onClick = onDismiss,
                    palette = palette,
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
                contentAlignment = Alignment.Center,
            ) {
                if (image != null) {
                    ZoomableReplayFrame(
                        bitmap = image,
                        contentDescription = if (showLive) "实时手机画面" else "录制的任务画面",
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = if (frames == null || isLive || file != null) "正在加载画面…" else "还没有可播放的画面。",
                        style = PersonalType.Body,
                        color = palette.ink2,
                    )
                }
            }

            ReplayTimelineBar(
                fraction = if (duration > 0L) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 1f,
                enabled = duration > 0L,
                palette = palette,
                onSeekFraction = { frac ->
                    playing = false
                    val target = (frac * duration).toLong().coerceIn(0L, duration)
                    seekPosition = if (target >= duration) null else target
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isLive && seekPosition == null) {
                    Text(
                        text = "实时",
                        style = PersonalType.Hint,
                        color = palette.accent,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(enabled = duration > 0L, role = Role.Button) {
                                if (position >= duration) seekPosition = 0L
                                playing = !playing
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(
                                if (playing) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play,
                            ),
                            contentDescription = if (playing) "暂停" else "播放",
                            modifier = Modifier.size(18.dp),
                            tint = if (duration > 0L) palette.accent else palette.ink3,
                        )
                        Text(
                            text = if (playing) "暂停" else "播放",
                            style = PersonalType.Label,
                            color = if (duration > 0L) palette.accent else palette.ink3,
                        )
                    }
                }

                Text(
                    text = "${formatReplayTime(position)} / ${formatReplayTime(duration)}",
                    style = PersonalType.Hint,
                    color = palette.ink2,
                )

                if (isLive && seekPosition != null) {
                    PersonalTextLink(
                        text = "回到实时",
                        onClick = {
                            playing = false
                            seekPosition = null
                        },
                        color = palette.accent,
                        style = PersonalType.Label,
                    )
                } else {
                    Spacer(Modifier.width(48.dp))
                }
            }
        }
    }
}

@Composable
private fun ZoomableReplayFrame(
    bitmap: Bitmap,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Image(
        bitmap = remember(bitmap) { bitmap.asImageBitmap() },
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 4f)
                    scale = nextScale
                    offset = if (nextScale <= 1f) Offset.Zero else offset + pan
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}

@Composable
private fun ReplayTimelineBar(
    fraction: Float,
    enabled: Boolean,
    palette: PersonalPalette,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(28.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { pos ->
                    if (size.width > 0) onSeekFraction((pos.x / size.width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    if (size.width > 0) onSeekFraction((change.position.x / size.width).coerceIn(0f, 1f))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
            val cy = size.height / 2f
            val trackWidth = size.width
            val activeX = trackWidth * fraction.coerceIn(0f, 1f)
            drawLine(
                color = palette.fill,
                start = Offset(0f, cy),
                end = Offset(trackWidth, cy),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = if (enabled) palette.accent else palette.ink3.copy(alpha = 0.4f),
                start = Offset(0f, cy),
                end = Offset(activeX, cy),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )
            if (enabled) {
                drawCircle(
                    color = palette.accent,
                    radius = 7.dp.toPx(),
                    center = Offset(activeX, cy),
                )
            }
        }
    }
}

private fun formatReplayTime(ms: Long): String {
    val seconds = (ms / 1_000L).coerceAtLeast(0L)
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
