package io.github.mangi.eta.ui.components.chat

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.virtualdisplay.VirtualDisplayController
import io.github.mangi.eta.agent.virtualdisplay.VirtualDisplaySnapshot
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val PipCollapsedWidth = 96.dp
private val PipExpandedWidth = 220.dp
private val PipEase = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
private val NeedsYouAccent = Color(0xFFF59E0B)

/**
 * 聊天页可拖拽实时画中画小窗（Phase 1.5 - A2b，对齐 Mika `AgentPip` + `PipPhysics` + `AppMuter`）：
 *
 * - 虚拟屏活跃时自动浮在对话页右下角（避开顶栏与输入框）；
 * - 收起态 96dp：1:1 跟手拖拽，松手按速度投射落点并以临界阻尼弹簧吸到最近四角；轻点展开；
 * - 展开态 220dp（横屏 320dp，支持双指捏合缩放 0.65x–1.8x 与右下角 `− / + / ↺` 显式缩放按钮）：
 *   - 直接在画面上点击/滑动即可接管操作虚拟屏；
 *   - 左上角提供虚拟屏「返回键」按钮，右上角支持「后台 App 一键静音/恢复声音」「一键全屏投射接管」「收起」「关闭」；
 * - 等待用户介入（NeedsYou / 用户接管）时呈现橙色呼吸光晕与呼吸边框；
 * - 关闭小窗后右下角保留「显示画面」小胶囊，随时点击再打开。
 */
@Composable
internal fun ChatVirtualDisplayPipHost(
    topInset: Dp,
    bottomInset: Dp = 96.dp,
    modifier: Modifier = Modifier,
    needsAttention: Boolean = false,
    onVirtualDisplayBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val snapshot by VirtualDisplayController.snapshots.collectAsStateWithLifecycle()
    val mutedPackages by VirtualDisplayController.mutedPackages.collectAsStateWithLifecycle()

    if (!snapshot.active) return

    var expanded by rememberSaveable { mutableStateOf(false) }
    var closed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(expanded) {
        VirtualDisplayController.setStageExpanded(expanded)
    }

    val isMuted = snapshot.packageName.isNotBlank() && snapshot.packageName in mutedPackages
    val needsYou = needsAttention || snapshot.userControlling

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val topInsetPx = with(density) { topInset.toPx() }
        val bottomInsetPx = with(density) { bottomInset.toPx() }

        // 关闭小窗后右下角保留小胶囊按钮（等待用户介入时橙色呼吸提示）
        AnimatedVisibility(
            visible = closed,
            modifier = Modifier.align(Alignment.BottomEnd),
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
        ) {
            val closedBreath = if (needsYou) {
                rememberInfiniteTransition(label = "pipClosedBreathe").animateFloat(
                    initialValue = 1f,
                    targetValue = 0.45f,
                    animationSpec = infiniteRepeatable(tween(1000), RepeatMode.Reverse),
                    label = "pipClosedBreathe",
                ).value
            } else {
                1f
            }
            Row(
                modifier = Modifier
                    .padding(end = 12.dp, bottom = bottomInset + 12.dp)
                    .shadow(6.dp, RoundedCornerShape(999.dp), clip = false)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f))
                    .border(
                        width = if (needsYou) 2.dp else 0.8.dp,
                        color = if (needsYou) {
                            NeedsYouAccent.copy(alpha = closedBreath)
                        } else {
                            MiuixTheme.colorScheme.outline.copy(alpha = 0.35f)
                        },
                        shape = RoundedCornerShape(999.dp),
                    )
                    .clickable {
                        closed = false
                        if (needsYou) expanded = true
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (needsYou) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .alpha(closedBreath)
                            .clip(CircleShape)
                            .background(NeedsYouAccent),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PictureInPictureAlt,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Text(
                    text = stringResource(
                        if (needsYou) R.string.chat_pip_taking_over else R.string.chat_pip_reopen,
                    ),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (needsYou) NeedsYouAccent else MiuixTheme.colorScheme.onSurface,
                )
            }
        }

        // 展开态轻压暗背景，点外侧收起
        AnimatedVisibility(
            visible = !closed && expanded,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.14f))
                    .pointerInput(Unit) {
                        detectTapGestures { expanded = false }
                    },
            )
        }

        AnimatedVisibility(
            visible = !closed,
            enter = fadeIn(tween(240)),
            exit = fadeOut(tween(220)),
        ) {
            ChatPipWindow(
                snapshot = snapshot,
                expanded = expanded,
                isMuted = isMuted,
                needsYou = needsYou,
                areaWidth = constraints.maxWidth.toFloat(),
                areaHeight = constraints.maxHeight.toFloat(),
                topInsetPx = topInsetPx,
                bottomInsetPx = bottomInsetPx,
                onExpand = { expanded = true },
                onCollapse = { expanded = false },
                onClose = {
                    expanded = false
                    closed = true
                },
                onToggleMute = {
                    if (snapshot.packageName.isNotBlank()) {
                        VirtualDisplayController.togglePackageMute(context, snapshot.packageName)
                    }
                },
                onFullscreenTakeover = {
                    expanded = false
                    VirtualDisplayController.handoffToMainDisplay(context)
                },
                onVirtualDisplayBack = {
                    if (onVirtualDisplayBack != null) {
                        onVirtualDisplayBack()
                    } else {
                        // 在虚拟屏左侧边缘注入返回滑动手势，避免误触主屏返回
                        VirtualDisplayController.setUserControlling(true)
                        VirtualDisplayController.dispatchUserSwipeOnCanvas(
                            startX = 0.02f,
                            startY = 0.5f,
                            endX = 0.36f,
                            endY = 0.5f,
                            durationMs = 220,
                        )
                    }
                },
                onTapFrame = { nx, ny, longPress ->
                    VirtualDisplayController.setUserControlling(true)
                    VirtualDisplayController.dispatchUserTapOnCanvas(nx, ny, longPress)
                },
                onSwipeFrame = { x1, y1, x2, y2, durationMs ->
                    VirtualDisplayController.setUserControlling(true)
                    VirtualDisplayController.dispatchUserSwipeOnCanvas(x1, y1, x2, y2, durationMs)
                },
                onReleaseControl = {
                    VirtualDisplayController.setUserControlling(false)
                },
            )
        }
    }
}

@Composable
private fun ChatPipWindow(
    snapshot: VirtualDisplaySnapshot,
    expanded: Boolean,
    isMuted: Boolean,
    needsYou: Boolean,
    areaWidth: Float,
    areaHeight: Float,
    topInsetPx: Float,
    bottomInsetPx: Float,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onClose: () -> Unit,
    onToggleMute: () -> Unit,
    onFullscreenTakeover: () -> Unit,
    onVirtualDisplayBack: () -> Unit,
    onTapFrame: (Float, Float, Boolean) -> Unit,
    onSwipeFrame: (Float, Float, Float, Float, Int) -> Unit,
    onReleaseControl: () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var expandedScale by rememberSaveable { mutableFloatStateOf(1f) }
    var pinching by remember { mutableStateOf(false) }

    val landscapeFrame = snapshot.width > snapshot.height
    val heightOverWidth = if (snapshot.width > 0 && snapshot.height > 0) {
        snapshot.height.toFloat() / snapshot.width.toFloat()
    } else {
        2.15f
    }

    val targetSize = run {
        val marginPx = with(density) { 24.dp.toPx() }
        val availW = (areaWidth - marginPx).coerceAtLeast(1f)
        val availH = (areaHeight - topInsetPx - bottomInsetPx - marginPx).coerceAtLeast(1f)
        val baseDp = when {
            landscapeFrame -> if (expanded) 320.dp else 200.dp
            else -> if (expanded) PipExpandedWidth else PipCollapsedWidth
        }
        val insetDp = if (expanded) 8.dp else 6.dp
        val requestedPx = with(density) { (baseDp * if (expanded) ChatPipSizing.scale(expandedScale) else 1f).toPx() }
        val fitted = ChatPipSizing.fit(
            baseWidth = requestedPx,
            aspect = heightOverWidth,
            availableWidth = availW,
            availableHeight = availH,
            inset = with(density) { insetDp.toPx() },
        )
        with(density) { fitted.width.toDp() to fitted.height.toDp() }
    }

    val sizeSpec = if (pinching) snap<Dp>() else tween(320, easing = PipEase)
    val w by animateDpAsState(targetSize.first, sizeSpec, label = "pipW")
    val h by animateDpAsState(targetSize.second, sizeSpec, label = "pipH")
    val wPx = with(density) { w.toPx() }
    val hPx = with(density) { h.toPx() }

    val collapsedShare by animateFloatAsState(
        targetValue = if (expanded) 0f else 1f,
        animationSpec = tween(320, easing = PipEase),
        label = "pipInset",
    )
    val (restTop, restBottom) = ChatPipPhysics.restingInsets(
        collapsedTop = topInsetPx,
        collapsedBottom = bottomInsetPx,
        safeTop = WindowInsets.statusBars.getTop(density).toFloat(),
        safeBottom = WindowInsets.navigationBars.getBottom(density).toFloat(),
        collapsedShare = collapsedShare,
    )
    val marginPx = with(density) { 12.dp.toPx() }
    val bounds = ChatPipPhysics.Bounds(
        width = areaWidth,
        height = areaHeight,
        pipWidth = wPx,
        pipHeight = hPx,
        margin = marginPx,
        top = restTop,
        bottom = restBottom,
    )

    var corner by remember { mutableStateOf(ChatPipPhysics.Corner.BottomEnd) }
    val initialPos = bounds.position(corner)
    var posX by remember { mutableFloatStateOf(initialPos.first) }
    var posY by remember { mutableFloatStateOf(initialPos.second) }
    var dragging by remember { mutableStateOf(false) }
    var snapJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(expanded, wPx, hPx, restTop, restBottom, areaWidth, areaHeight) {
        if (!dragging) {
            val (tx, ty) = if (expanded) {
                ((areaWidth - wPx) / 2f).coerceAtLeast(marginPx) to
                    ((areaHeight - hPx) / 2f).coerceAtLeast(restTop + marginPx)
            } else {
                bounds.position(corner)
            }
            posX = tx
            posY = ty
        }
    }

    fun startSpringSnap(vx: Float, vy: Float) {
        snapJob?.cancel()
        val targetCorner = ChatPipPhysics.snapCorner(posX, posY, vx, vy, bounds)
        corner = targetCorner
        val (tx, ty) = bounds.position(targetCorner)
        val spring = ChatPipPhysics.Spring()
        snapJob = scope.launch {
            var mx = ChatPipPhysics.Motion(posX, vx)
            var my = ChatPipPhysics.Motion(posY, vy)
            var lastNs = withFrameNanos { it }
            while (!spring.settled(mx, tx) || !spring.settled(my, ty)) {
                val nowNs = withFrameNanos { it }
                val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.032f)
                lastNs = nowNs
                mx = spring.step(mx, tx, dt)
                my = spring.step(my, ty, dt)
                posX = mx.position
                posY = my.position
            }
            posX = tx
            posY = ty
        }
    }

    val shape = RoundedCornerShape(if (expanded) 20.dp else 16.dp)
    val breath = if (needsYou) {
        rememberInfiniteTransition(label = "pipBreathe").animateFloat(
            initialValue = 1f,
            targetValue = 0.5f,
            animationSpec = infiniteRepeatable(tween(1000), RepeatMode.Reverse),
            label = "pipBreathe",
        ).value
    } else {
        1f
    }
    val borderColor = if (needsYou) {
        NeedsYouAccent.copy(alpha = breath)
    } else {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.72f)
    }
    val borderWidth = if (needsYou) 2.dp else if (expanded) 1.5.dp else 1.2.dp

    Box(
        modifier = Modifier.offset { IntOffset(posX.roundToInt(), posY.roundToInt()) },
    ) {
        if (needsYou) {
            // 对齐 Mika AgentPip：等待用户介入 / 接管时在窗口外沿叠加橙色呼吸光晕
            Box(
                modifier = Modifier
                    .offset((-5).dp, (-5).dp)
                    .size(w + 10.dp, h + 10.dp)
                    .alpha(breath)
                    .blur(10.dp)
                    .background(NeedsYouAccent.copy(alpha = 0.55f), shape),
            )
        }

        Box(
            modifier = Modifier
                .size(w, h)
                .shadow(if (expanded) 16.dp else 8.dp, shape, clip = false)
                .clip(shape)
                .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                .border(width = borderWidth, color = borderColor, shape = shape)
                .pointerInput(expanded) {
                    if (!expanded) {
                        // 收起态：拖拽 1:1 跟手 + 松手速度投射吸附四角；轻点展开
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            snapJob?.cancel()
                            val tracker = VelocityTracker()
                            var moved = 0f
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (moved < slop) {
                                        onExpand()
                                    } else {
                                        dragging = false
                                        val vel = tracker.calculateVelocity()
                                        startSpringSnap(vel.x, vel.y)
                                    }
                                    break
                                }
                                val delta = change.positionChange()
                                moved += hypot(delta.x, delta.y)
                                if (moved >= slop) {
                                    dragging = true
                                    change.consume()
                                    posX = (posX + delta.x).coerceIn(0f, (areaWidth - wPx).coerceAtLeast(0f))
                                    posY = (posY + delta.y).coerceIn(0f, (areaHeight - hPx).coerceAtLeast(0f))
                                    tracker.addPosition(
                                        change.uptimeMillis,
                                        androidx.compose.ui.geometry.Offset(posX, posY),
                                    )
                                }
                            }
                        }
                    } else {
                        // 展开态：双指捏合调整小窗缩放，单指点/滑直接接管虚拟屏（忽略已被顶部/底部按钮消费的点击）
                        val slop = viewConfiguration.touchSlop
                        val longPressMs = viewConfiguration.longPressTimeoutMillis
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true)
                            val startPos = down.position
                            val downAt = SystemClock.uptimeMillis()
                            var lastPos = startPos
                            var multiTouch = false
                            var cancelledByChild = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.size >= 2) {
                                    multiTouch = true
                                    pinching = true
                                    val zoom = event.calculateZoom()
                                    if (zoom != 1f) {
                                        expandedScale = ChatPipSizing.scale(expandedScale * zoom)
                                    }
                                    pressed.forEach { it.consume() }
                                    continue
                                }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed) {
                                    cancelledByChild = true
                                    if (!change.pressed) break
                                    continue
                                }
                                lastPos = change.position
                                if (!change.pressed) {
                                    if (multiTouch) {
                                        pinching = false
                                    } else if (!cancelledByChild && size.width > 0 && size.height > 0) {
                                        val dist = hypot(lastPos.x - startPos.x, lastPos.y - startPos.y)
                                        val elapsed = (SystemClock.uptimeMillis() - downAt).toInt().coerceIn(80, 1200)
                                        if (dist < slop) {
                                            val nx = (lastPos.x / size.width).coerceIn(0f, 1f)
                                            val ny = (lastPos.y / size.height).coerceIn(0f, 1f)
                                            onTapFrame(nx, ny, elapsed >= longPressMs)
                                        } else {
                                            onSwipeFrame(
                                                (startPos.x / size.width).coerceIn(0f, 1f),
                                                (startPos.y / size.height).coerceIn(0f, 1f),
                                                (lastPos.x / size.width).coerceIn(0f, 1f),
                                                (lastPos.y / size.height).coerceIn(0f, 1f),
                                                elapsed.coerceIn(140, 800),
                                            )
                                        }
                                    }
                                    break
                                }
                            }
                        }
                    }
                },
        ) {
            val frame = snapshot.frame
            if (frame != null) {
                Image(
                    bitmap = frame,
                    contentDescription = stringResource(R.string.floating_task_card_preview_desc),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // 展开态控制层：左上角虚拟屏返回键、右上角功能按钮、右下角 − / + / ↺ 显式缩放按钮
            if (expanded) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    PipOverlayButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "虚拟屏返回",
                        onClick = onVirtualDisplayBack,
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (snapshot.packageName.isNotBlank()) {
                        PipOverlayButton(
                            icon = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = stringResource(
                                if (isMuted) R.string.floating_task_card_unmute else R.string.floating_task_card_mute,
                            ),
                            onClick = onToggleMute,
                        )
                    }
                    PipOverlayButton(
                        icon = Icons.Rounded.OpenInFull,
                        contentDescription = stringResource(R.string.chat_pip_fullscreen),
                        onClick = onFullscreenTakeover,
                    )
                    PipOverlayButton(
                        icon = Icons.Rounded.CloseFullscreen,
                        contentDescription = stringResource(R.string.floating_task_card_collapse),
                        onClick = onCollapse,
                    )
                    PipOverlayButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.chat_pip_close),
                        onClick = onClose,
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PipSizeButton(
                        mark = "−",
                        contentDescription = "缩小画中画",
                        onClick = { expandedScale = ChatPipSizing.scale(expandedScale / 1.2f) },
                    )
                    PipSizeButton(
                        mark = "+",
                        contentDescription = "放大画中画",
                        onClick = { expandedScale = ChatPipSizing.scale(expandedScale * 1.2f) },
                    )
                    PipSizeButton(
                        mark = "↺",
                        contentDescription = "重置画中画大小",
                        onClick = { expandedScale = 1f },
                    )
                }
            }

            // 左下角 App 名称 / 接管中点击交还控制胶囊
            val takingOver = expanded && snapshot.userControlling
            val footerText = when {
                takingOver -> stringResource(R.string.chat_pip_release_control)
                snapshot.appName.isNotBlank() -> snapshot.appName
                else -> ""
            }
            if (footerText.isNotBlank()) {
                Text(
                    text = footerText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (takingOver) Color(0xFFD97706).copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.58f),
                        )
                        .then(
                            if (takingOver) Modifier.clickable(onClick = onReleaseControl) else Modifier,
                        )
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun PipOverlayButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun PipSizeButton(
    mark: String,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = mark,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
    }
}
