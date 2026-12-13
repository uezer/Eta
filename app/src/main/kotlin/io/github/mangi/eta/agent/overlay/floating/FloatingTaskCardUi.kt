package io.github.mangi.eta.agent.overlay.floating

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.mangi.eta.agent.virtualdisplay.VirtualDisplaySnapshot
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Forward
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val CARD_IN_MS = 240
private const val CARD_OUT_MS = 180
private const val CARD_FROM_SCALE = 0.62f

private val TaskCardShape = RoundedCornerShape(22.dp)
private val MiniScreenShape = RoundedCornerShape(14.dp)

/**
 * 有任务进行中时原地弹出的浮窗任务卡片（Phase 1.5 - A1b，对齐 Mika `CapsuleCard` + `OverlayMotion`）：
 *
 * - 透明背景点击外部收起；240ms 从胶囊一侧缩放长出、180ms 缩回；
 * - 支持卡片四档缩放（[cardScale]）与标题栏拖拽移动位置；
 * - 顶部状态栏显示运行状态、实时计时、多任务切换胶囊、切到扇形菜单与收起按钮；
 * - 主体左侧在虚拟屏活跃时展示 104dp 实时微缩画面（点击放大至 300dp，再点还原），右侧展示目标 App / 排队信息与当前执行状态；
 * - 底部提供 Mika 同款「插话引导输入框 + 暂停/继续 + 停止按钮」以及「隐藏悬浮胶囊」快捷操作。
 */
@Composable
internal fun FloatingTaskCardOverlay(
    runs: List<AgentRuntimeWire.ActiveRunSnapshot>,
    virtualDisplay: VirtualDisplaySnapshot,
    mutedPackages: Set<String>,
    edgeRight: Boolean,
    cardScale: FloatingCapsuleCardScale,
    closing: Boolean,
    inputActive: Boolean,
    onOpenInput: () -> Unit,
    onSendSteer: (runId: String, text: String) -> Unit,
    onTogglePause: (runId: String, currentlyPaused: Boolean) -> Unit,
    onStopRun: (runId: String) -> Unit,
    onToggleMute: (packageName: String) -> Unit,
    onOpenConversation: (conversationId: String) -> Unit,
    onOpenArcMenu: () -> Unit,
    onDragCard: (dx: Float, dy: Float) -> Unit = { _, _ -> },
    onHideCapsule: () -> Unit = {},
    onRequestClose: () -> Unit,
    onClosed: () -> Unit,
) {
    var selectedIndex by remember { mutableIntStateOf(0) }
    val safeIndex = selectedIndex.coerceIn(0, (runs.size - 1).coerceAtLeast(0))
    val activeRun = runs.getOrNull(safeIndex)
    var zoomed by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var cardOffsetX by remember { mutableFloatStateOf(0f) }
    var cardOffsetY by remember { mutableFloatStateOf(0f) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(activeRun?.runId) {
        while (isActive) {
            nowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val shown = remember { Animatable(0f) }
    LaunchedEffect(closing) {
        if (!closing) {
            shown.animateTo(1f, tween(CARD_IN_MS, easing = FastOutSlowInEasing))
            shown.snapTo(1f)
        } else {
            shown.animateTo(0f, tween(CARD_OUT_MS, easing = FastOutLinearInEasing))
            withFrameNanos { }
            shown.snapTo(0f)
            onClosed()
        }
    }

    val baseDensity = LocalDensity.current
    val configuration = LocalConfiguration.current
    val maxOffsetXPx = with(baseDensity) { (configuration.screenWidthDp * 0.35f).dp.toPx() }
    val maxOffsetYPx = with(baseDensity) { (configuration.screenHeightDp * 0.35f).dp.toPx() }
    val scaledDensity = remember(baseDensity, cardScale) {
        Density(
            density = baseDensity.density * cardScale.factor,
            fontScale = baseDensity.fontScale * cardScale.factor,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { if (!closing) onRequestClose() })
            },
        contentAlignment = if (edgeRight) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        CompositionLocalProvider(LocalDensity provides scaledDensity) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(cardOffsetX.roundToInt(), cardOffsetY.roundToInt()) }
                    .padding(horizontal = 14.dp, vertical = 28.dp)
                    .graphicsLayer {
                        val v = shown.value
                        val s = CARD_FROM_SCALE + (1f - CARD_FROM_SCALE) * v
                        scaleX = s
                        scaleY = s
                        alpha = (v * 2f).coerceAtMost(1f)
                        transformOrigin = TransformOrigin(if (edgeRight) 1f else 0f, 0.5f)
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { /* 拦截卡片内点击，避免穿透关闭 */ }
                    },
            ) {
                val frame = virtualDisplay.frame
                if (zoomed && virtualDisplay.active && frame != null) {
                    ZoomedPreviewCard(
                        frame = frame,
                        aspectRatio = virtualDisplay.aspectRatio,
                        onDismiss = { zoomed = false },
                    )
                } else if (activeRun != null) {
                    TaskDetailCard(
                        runs = runs,
                        selectedIndex = safeIndex,
                        run = activeRun,
                        nowMs = nowMs,
                        virtualDisplay = virtualDisplay,
                        mutedPackages = mutedPackages,
                        inputActive = inputActive,
                        draft = draft,
                        onSelectIndex = { selectedIndex = it },
                        onZoomPreview = { zoomed = true },
                        onOpenInput = onOpenInput,
                        onDraftChange = { draft = it },
                        onSendSteer = {
                            val trimmed = draft.trim()
                            if (trimmed.isNotEmpty()) {
                                onSendSteer(activeRun.runId, trimmed)
                                draft = ""
                            }
                        },
                        onTogglePause = {
                            onTogglePause(activeRun.runId, activeRun.phase == AgentRuntimeWire.RunPhase.Paused)
                        },
                        onStop = { onStopRun(activeRun.runId) },
                        onToggleMute = onToggleMute,
                        onOpenConversation = { onOpenConversation(activeRun.conversationId) },
                        onOpenArcMenu = onOpenArcMenu,
                        onDragHeader = { dx, dy ->
                            cardOffsetX = (cardOffsetX + dx).coerceIn(-maxOffsetXPx, maxOffsetXPx)
                            cardOffsetY = (cardOffsetY + dy).coerceIn(-maxOffsetYPx, maxOffsetYPx)
                            onDragCard(dx, dy)
                        },
                        onHideCapsule = onHideCapsule,
                        onCollapse = onRequestClose,
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskDetailCard(
    runs: List<AgentRuntimeWire.ActiveRunSnapshot>,
    selectedIndex: Int,
    run: AgentRuntimeWire.ActiveRunSnapshot,
    nowMs: Long,
    virtualDisplay: VirtualDisplaySnapshot,
    mutedPackages: Set<String>,
    inputActive: Boolean,
    draft: String,
    onSelectIndex: (Int) -> Unit,
    onZoomPreview: () -> Unit,
    onOpenInput: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSendSteer: () -> Unit,
    onTogglePause: () -> Unit,
    onStop: () -> Unit,
    onToggleMute: (String) -> Unit,
    onOpenConversation: () -> Unit,
    onOpenArcMenu: () -> Unit,
    onDragHeader: (dx: Float, dy: Float) -> Unit,
    onHideCapsule: () -> Unit,
    onCollapse: () -> Unit,
) {
    val maxWidthDp = (LocalConfiguration.current.screenWidthDp * 0.88f).dp.coerceAtMost(356.dp)
    val surfaceColor = MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)
    val outlineColor = MiuixTheme.colorScheme.outline.copy(alpha = 0.34f)
    val isWaiting = run.waitingForPackage.isNotBlank()
    val isPaused = run.phase == AgentRuntimeWire.RunPhase.Paused
    val statusDotColor = if (isWaiting || isPaused) Color(0xFFF59E0B) else MiuixTheme.colorScheme.primary
    val elapsedLabel = formatElapsed(run.startedAtEpochMs, nowMs)
    val targetPkg = if (run.virtualDisplayActive && virtualDisplay.packageName.isNotBlank()) {
        virtualDisplay.packageName
    } else {
        run.targetAppPackage.ifBlank { virtualDisplay.packageName }
    }
    val isTargetAppMuted = targetPkg.isNotBlank() && targetPkg in mutedPackages
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(inputActive) {
        if (inputActive) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .widthIn(min = 264.dp, max = maxWidthDp)
            .shadow(14.dp, TaskCardShape, clip = false)
            .clip(TaskCardShape)
            .background(surfaceColor)
            .border(1.dp, outlineColor, TaskCardShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. 顶部状态栏（支持拖拽移动卡片位置）：拖动手柄 + 状态点 + 状态词 + 计时 + 快捷菜单 + 打开对话 + 收起
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDragHeader(dragAmount.x, dragAmount.y)
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.ListView),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp),
            )
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(statusDotColor),
            )
            Text(
                text = when {
                    isWaiting -> stringResource(R.string.floating_task_card_waiting)
                    isPaused -> stringResource(R.string.active_tasks_phase_paused)
                    else -> stringResource(R.string.floating_task_card_running)
                },
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (elapsedLabel.isNotEmpty()) {
                Text(
                    text = elapsedLabel,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            SmallHeaderIcon(
                icon = MiuixIcons.Symbol.GridView,
                contentDescription = stringResource(R.string.floating_task_card_shortcuts),
                onClick = onOpenArcMenu,
            )
            SmallHeaderIcon(
                icon = MiuixIcons.Symbol.Forward,
                contentDescription = stringResource(R.string.floating_task_card_open_all),
                onClick = onOpenConversation,
            )
            SmallHeaderIcon(
                icon = MiuixIcons.Symbol.Close1,
                contentDescription = stringResource(R.string.floating_task_card_collapse),
                onClick = onCollapse,
            )
        }

        // 2. 多任务切换条（有 2 个及以上活跃任务时显示）
        if (runs.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                runs.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    val chipBg = if (selected) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.surfaceContainer
                    }
                    val chipFg = if (selected) {
                        MiuixTheme.colorScheme.onPrimary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    }
                    val label = item.targetAppPackage.substringAfterLast('.').ifBlank {
                        stringResource(R.string.floating_task_card_tab_index, index + 1)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(chipBg)
                            .clickable { onSelectIndex(index) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = chipFg,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // 3. 主体区：左侧虚拟屏微缩画面（活跃时）+ 右侧执行状态与步骤
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            val previewFrame = virtualDisplay.frame
            if (virtualDisplay.active && previewFrame != null) {
                Box(
                    modifier = Modifier
                        .width(104.dp)
                        .aspectRatio(virtualDisplay.aspectRatio)
                        .clip(MiniScreenShape)
                        .background(MiuixTheme.colorScheme.surfaceContainer)
                        .border(1.dp, outlineColor, MiniScreenShape)
                        .clickable(onClick = onZoomPreview),
                ) {
                    Image(
                        bitmap = previewFrame,
                        contentDescription = stringResource(R.string.floating_task_card_preview_desc),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Text(
                        text = stringResource(R.string.floating_task_card_preview_badge),
                        fontSize = 10.sp,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(5.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(max = 188.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (targetPkg.isNotBlank()) {
                    val appLabel = virtualDisplay.appName.ifBlank { targetPkg }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(MiuixTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = appLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (virtualDisplay.active) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(MiuixTheme.colorScheme.surfaceContainer)
                                    .clickable { onToggleMute(targetPkg) }
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        painter = rememberSymbolPainter(
                                            if (isTargetAppMuted) {
                                                MiuixIcons.Symbol.VolumeOff
                                            } else {
                                                MiuixIcons.Symbol.VolumeUp
                                            },
                                        ),
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = stringResource(
                                            if (isTargetAppMuted) {
                                                R.string.floating_task_card_unmute
                                            } else {
                                                R.string.floating_task_card_mute
                                            },
                                        ),
                                        fontSize = 10.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = run.statusText.ifBlank {
                        stringResource(R.string.floating_task_card_status_fallback)
                    },
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                )

                if (run.waitingForPackage.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.floating_task_card_waiting_seat, run.waitingForPackage),
                        fontSize = 11.5.sp,
                        color = Color(0xFFD97706),
                    )
                }
            }
        }

        // 4. 底部插话引导输入栏 + 暂停/继续 + 停止按钮（对齐 Mika InputRow）
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainer)
                    .border(1.dp, outlineColor, RoundedCornerShape(19.dp))
                    .clickable(enabled = !inputActive, onClick = onOpenInput)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (inputActive) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BasicTextField(
                            value = draft,
                            onValueChange = onDraftChange,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester),
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { onSendSteer() }),
                            decorationBox = { inner ->
                                if (draft.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.floating_task_card_steer_hint),
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                inner()
                            },
                        )
                        if (draft.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(MiuixTheme.colorScheme.primary)
                                    .clickable(onClick = onSendSteer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Send),
                                    contentDescription = stringResource(R.string.floating_task_card_send),
                                    tint = MiuixTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = draft.ifBlank { stringResource(R.string.floating_task_card_steer_hint) },
                        fontSize = 13.sp,
                        color = if (draft.isBlank()) {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        } else {
                            MiuixTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (isPaused) {
                            MiuixTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                        } else {
                            MiuixTheme.colorScheme.surfaceContainer
                        },
                    )
                    .border(
                        width = 1.dp,
                        color = if (isPaused) {
                            MiuixTheme.colorScheme.primary.copy(alpha = 0.45f)
                        } else {
                            outlineColor
                        },
                        shape = CircleShape,
                    )
                    .clickable(onClick = onTogglePause),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = rememberSymbolPainter(
                        if (isPaused) MiuixIcons.Symbol.Play else MiuixIcons.Symbol.Pause,
                    ),
                    contentDescription = stringResource(
                        if (isPaused) {
                            R.string.floating_task_card_resume
                        } else {
                            R.string.floating_task_card_pause
                        },
                    ),
                    tint = if (isPaused) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.size(18.dp),
                )
            }

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFDC2626).copy(alpha = 0.14f))
                    .border(1.dp, Color(0xFFDC2626).copy(alpha = 0.35f), CircleShape)
                    .clickable(onClick = onStop),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Prohibit),
                    contentDescription = stringResource(R.string.floating_task_card_stop),
                    tint = Color(0xFFDC2626),
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // 5. 卡片底部快捷操作：隐藏悬浮胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onHideCapsule)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Hide),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = "${stringResource(R.string.floating_capsule_action_hide)}${stringResource(R.string.floating_capsule_title)}",
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun ZoomedPreviewCard(
    frame: ImageBitmap,
    aspectRatio: Float,
    onDismiss: () -> Unit,
) {
    val width = (LocalConfiguration.current.screenWidthDp * 0.72f).dp.coerceAtMost(300.dp)
    Box(
        modifier = Modifier
            .width(width)
            .aspectRatio(aspectRatio)
            .shadow(16.dp, TaskCardShape, clip = false)
            .clip(TaskCardShape)
            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MiuixTheme.colorScheme.outline.copy(alpha = 0.4f), TaskCardShape)
            .clickable(onClick = onDismiss),
    ) {
        Image(
            bitmap = frame,
            contentDescription = stringResource(R.string.floating_task_card_preview_desc),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        Text(
            text = stringResource(R.string.floating_task_card_zoom_hint),
            fontSize = 11.sp,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun SmallHeaderIcon(
    icon: VariableSymbol,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(icon),
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(16.dp),
        )
    }
}

private fun formatElapsed(startedAtEpochMs: Long, nowMs: Long): String {
    if (startedAtEpochMs <= 0L) return ""
    val seconds = ((nowMs - startedAtEpochMs).coerceAtLeast(0L) / 1000L).toInt()
    val min = seconds / 60
    val sec = seconds % 60
    return if (min > 0) "%d:%02d".format(min, sec) else "${sec}s"
}
