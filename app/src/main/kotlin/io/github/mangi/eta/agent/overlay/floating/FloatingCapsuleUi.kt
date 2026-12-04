package io.github.mangi.eta.agent.overlay.floating

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val ARC_IN_MS = 260
private const val ARC_OUT_MS = 180
private const val ARC_STAGGER_MS = 26
private const val ARC_FROM_SCALE = 0.3f

/**
 * 闲置贴边半圆胶囊（对齐 Mika `CapsuleEdgeContent`）：
 * 宽度仅 20dp、高 40dp 的真实贴边半圆，带朝向屏幕内侧的小箭头，不遮挡底层 App 触控。
 */
@Composable
internal fun FloatingCapsuleEdgeTab(
    edgeRight: Boolean,
    activeRunCount: Int,
    idleOpacity: Float = 0.75f,
    onReveal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val surface = MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
    val stroke = if (activeRunCount > 0) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.outline.copy(alpha = 0.48f)
    }
    val tint = if (activeRunCount > 0) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurface
    }
    Box(
        modifier = modifier
            .width(20.dp)
            .height(40.dp)
            .clipToBounds()
            .alpha(if (activeRunCount > 0) maxOf(idleOpacity, 0.82f) else idleOpacity)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onReveal,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(if (edgeRight) size.width else 0f, size.height / 2f)
            drawCircle(color = surface, radius = size.height / 2f, center = center)
            drawCircle(
                color = stroke,
                radius = size.height / 2f - 1.dp.toPx(),
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = stringResource(R.string.floating_capsule_title),
            tint = tint,
            modifier = Modifier
                .size(14.dp)
                .graphicsLayer { rotationZ = if (edgeRight) 180f else 0f },
        )
    }
}

/**
 * 悬浮球本体（空闲点击展开扇形菜单，有任务进行中点击原地弹出任务卡片，长按始终展开扇形菜单，拖拽贴边停靠）。
 */
@Composable
internal fun FloatingCapsuleBall(
    activeRunCount: Int,
    idleDimmed: Boolean = false,
    idleOpacity: Float = 0.75f,
    onTap: () -> Unit,
    onLongPress: () -> Unit = onTap,
    onDragDelta: (dx: Float, dy: Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ballAlpha = if (idleDimmed && activeRunCount == 0) idleOpacity else 1f
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnDragDelta by rememberUpdatedState(onDragDelta)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    Box(
        modifier = modifier
            .size(48.dp)
            .alpha(ballAlpha)
            .shadow(6.dp, CircleShape, clip = false)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
            .border(
                width = if (activeRunCount > 0) 1.5.dp else 0.8.dp,
                color = if (activeRunCount > 0) {
                    MiuixTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.outline.copy(alpha = 0.3f)
                },
                shape = CircleShape,
            )
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var dragged = false
                        var dragEnded = false
                        var longPressed = false
                        var totalDist = 0f
                        val longPressJob = launch {
                            delay(longPressTimeoutMs)
                            if (!dragged) {
                                longPressed = true
                                currentOnLongPress()
                            }
                        }
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    longPressJob.cancel()
                                    if (dragged) {
                                        dragEnded = true
                                        currentOnDragEnd()
                                    } else if (!longPressed) {
                                        currentOnTap()
                                    }
                                    break
                                }
                                val delta = change.positionChange()
                                if (!dragged) {
                                    totalDist += hypot(delta.x, delta.y)
                                    if (totalDist >= slop) {
                                        longPressJob.cancel()
                                        if (!longPressed) {
                                            dragged = true
                                            change.consume()
                                            currentOnDragDelta(delta.x, delta.y)
                                        }
                                    }
                                } else {
                                    change.consume()
                                    currentOnDragDelta(delta.x, delta.y)
                                }
                            }
                        } finally {
                            longPressJob.cancel()
                            if (dragged && !dragEnded) {
                                currentOnDragEnd()
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = stringResource(R.string.floating_capsule_title),
            tint = MiuixTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        if (activeRunCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(17.dp)
                    .clip(CircleShape)
                    .background(MiuixTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = activeRunCount.coerceAtMost(9).toString(),
                    color = MiuixTheme.colorScheme.onPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 扇形快捷菜单（100% 对齐 Mika `CapsuleArc`）：
 * - 背景完全透明（无压暗遮罩、无中心 X 按钮），原悬浮球让开，点击周围空白即流畅缩回；
 * - 逐个错峰弹出（间隔 26ms，260ms 从 0.3x 长到 1x），收起时 180ms 倒序缩回胶囊中心；
 * - 支持用户自定义固定 4 格入口（A1c）；有任务时顶部插入状态项（若未在四格中）变成 6 项（165dp 半径）；
 * - 轻盈半透明玻璃圆按钮（46dp）+ 按钮靠屏幕内侧 8dp 玻璃胶囊标签。
 */
@Composable
internal fun FloatingCapsuleArcOverlay(
    edgeRight: Boolean,
    anchorX: Int,
    anchorY: Int,
    screenWidth: Int,
    screenHeight: Int,
    activeRunCount: Int,
    customSlots: List<FloatingArcAction> = FloatingArcSlotCodec.DEFAULT,
    showHideAction: Boolean = true,
    closing: Boolean,
    onAction: (FloatingArcAction) -> Unit,
    onRequestClose: () -> Unit,
    onClosed: () -> Unit,
) {
    val density = LocalDensity.current
    val topBound = with(density) { 48.dp.roundToPx() }
    val bottomBound = (screenHeight - with(density) { 48.dp.roundToPx() }).coerceAtLeast(topBound + 1)
    val buttonPx = with(density) { FloatingCapsuleGeometry.BUTTON_DP.dp.roundToPx() }
    val labelGapPx = with(density) { 8.dp.roundToPx() }
    val actions = remember(customSlots, activeRunCount, showHideAction) {
        FloatingArcSlotCodec.buildArcActions(customSlots, activeRunCount, showHideAction)
    }

    val slots = remember(actions, edgeRight, anchorX, anchorY, screenHeight, density.density) {
        FloatingCapsuleGeometry.layoutArc(
            actions = actions,
            edgeRight = edgeRight,
            anchorX = anchorX,
            anchorY = anchorY,
            topBound = topBound,
            bottomBound = bottomBound,
            density = density.density,
        )
    }

    val totalInMs = (ARC_IN_MS + (slots.size - 1).coerceAtLeast(0) * ARC_STAGGER_MS).toFloat()
    val shown = remember { Animatable(0f) }

    LaunchedEffect(closing) {
        if (!closing) {
            val remaining = (totalInMs * (1f - shown.value)).roundToInt().coerceAtLeast(1)
            shown.animateTo(1f, animationSpec = tween(durationMillis = remaining, easing = LinearEasing))
            shown.snapTo(1f)
        } else {
            val remaining = (ARC_OUT_MS * shown.value).roundToInt().coerceAtLeast(1)
            shown.animateTo(0f, animationSpec = tween(durationMillis = remaining, easing = LinearEasing))
            withFrameNanos { }
            shown.snapTo(0f)
            onClosed()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { if (!closing) onRequestClose() })
            },
    ) {
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                slots.forEachIndexed { index, slot ->
                    val rawP = ((shown.value * totalInMs - index * ARC_STAGGER_MS) / ARC_IN_MS).coerceIn(0f, 1f)
                    val p = FastOutSlowInEasing.transform(rawP)
                    ArcMenuRow(
                        action = slot.action,
                        edgeRight = edgeRight,
                        activeRunCount = activeRunCount,
                        modifier = Modifier.graphicsLayer {
                            translationX = (anchorX - slot.centerX) * (1f - p)
                            translationY = (anchorY - slot.centerY) * (1f - p)
                            val scale = ARC_FROM_SCALE + (1f - ARC_FROM_SCALE) * p
                            scaleX = scale
                            scaleY = scale
                            val baseAlpha = if (slot.action == FloatingArcAction.HIDE) 0.72f else 1f
                            alpha = (p * 2f).coerceAtMost(1f) * baseAlpha
                            val ox = if (size.width > 0f) (buttonPx / 2f) / size.width else 0.5f
                            transformOrigin = TransformOrigin(if (edgeRight) 1f - ox else ox, 0.5f)
                        },
                        onClick = { if (!closing) onAction(slot.action) },
                    )
                }
            },
        ) { measurables, constraints ->
            val loose = Constraints(0, constraints.maxWidth, 0, constraints.maxHeight)
            val placeables = measurables.map { it.measure(loose) }
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeables.forEachIndexed { index, placeable ->
                    val slot = slots[index]
                    val x = if (edgeRight) {
                        slot.centerX + buttonPx / 2 - placeable.width
                    } else {
                        slot.centerX - buttonPx / 2
                    }
                    val y = slot.centerY - placeable.height / 2
                    placeable.placeRelative(
                        x = x.coerceIn(labelGapPx, (screenWidth - placeable.width - labelGapPx).coerceAtLeast(0)),
                        y = y.coerceIn(0, (screenHeight - placeable.height).coerceAtLeast(0)),
                    )
                }
            }
        }
    }
}

@Composable
private fun ArcMenuRow(
    action: FloatingArcAction,
    edgeRight: Boolean,
    activeRunCount: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val label = when (action) {
        FloatingArcAction.PROGRESS -> if (activeRunCount > 0) {
            stringResource(R.string.floating_capsule_action_progress_count, activeRunCount)
        } else {
            stringResource(R.string.floating_capsule_action_progress)
        }
        FloatingArcAction.ASK_SCREEN -> stringResource(R.string.floating_capsule_action_ask_screen)
        FloatingArcAction.VOICE -> stringResource(R.string.floating_capsule_action_voice)
        FloatingArcAction.TYPE -> stringResource(R.string.floating_capsule_action_type)
        FloatingArcAction.OPEN_APP -> stringResource(R.string.floating_capsule_action_open_app)
        FloatingArcAction.HIDE -> stringResource(R.string.floating_capsule_action_hide)
    }
    val icon: ImageVector = when (action) {
        FloatingArcAction.PROGRESS -> Icons.Rounded.ViewAgenda
        FloatingArcAction.ASK_SCREEN -> Icons.Rounded.PictureInPictureAlt
        FloatingArcAction.VOICE -> Icons.Rounded.Mic
        FloatingArcAction.TYPE -> Icons.Rounded.Keyboard
        FloatingArcAction.OPEN_APP -> Icons.Rounded.ChatBubbleOutline
        FloatingArcAction.HIDE -> Icons.Rounded.VisibilityOff
    }
    val isPrimary = action == FloatingArcAction.ASK_SCREEN
    val isAccent = action == FloatingArcAction.PROGRESS && activeRunCount > 0
    val isQuiet = action == FloatingArcAction.HIDE

    val glassBg = MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f)
    val buttonBg = when {
        isPrimary -> MiuixTheme.colorScheme.primary
        isAccent -> MiuixTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
        else -> glassBg
    }
    val iconTint = when {
        isPrimary -> MiuixTheme.colorScheme.onPrimary
        isAccent -> MiuixTheme.colorScheme.primary
        isQuiet -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        else -> MiuixTheme.colorScheme.onSurface
    }

    val buttonBlock: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .size(FloatingCapsuleGeometry.BUTTON_DP.dp)
                .shadow(4.dp, CircleShape, clip = false)
                .clip(CircleShape)
                .background(buttonBg)
                .border(
                    width = 0.8.dp,
                    color = if (isPrimary) {
                        MiuixTheme.colorScheme.primary.copy(alpha = 0.35f)
                    } else {
                        MiuixTheme.colorScheme.outline.copy(alpha = 0.32f)
                    },
                    shape = CircleShape,
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }
    }

    val labelBlock: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .shadow(2.dp, RoundedCornerShape(999.dp), clip = false)
                .clip(RoundedCornerShape(999.dp))
                .background(glassBg)
                .border(
                    width = 0.7.dp,
                    color = MiuixTheme.colorScheme.outline.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(999.dp),
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (isPrimary || isAccent) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isQuiet) {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                } else {
                    MiuixTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (edgeRight) {
            labelBlock()
            buttonBlock()
        } else {
            buttonBlock()
            labelBlock()
        }
    }
}
