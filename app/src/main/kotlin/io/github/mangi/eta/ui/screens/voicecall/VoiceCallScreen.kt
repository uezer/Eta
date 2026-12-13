/*
 * Clean-slate Phase 6 (C5) VoiceCallScreen, built 1:1 after Mika VoiceCallPage.kt:
 * - TopBar: collapse chevron + 40dp mini VoiceCallBall + "和 Eta 通话中" + live status dot + 1dp hairline
 * - Center: 200dp VoiceCallBall when empty with smooth upward glide transition + live said bubbles (partial alpha 0.6)
 * - Bottom CallDock: 28-bar LevelBars + animated TypeLine + Mute / Keyboard / Red Hangup-with-clock / Speaker
 */
package io.github.mangi.eta.ui.screens.voicecall

import android.Manifest
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.voicecall.VoiceCallSessionHolder
import io.github.mangi.eta.voicecall.VoiceCallShape
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.icon.symbol.Keyboard
import top.yukonga.miuix.kmp.icon.symbol.Mic
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.sin

private const val BAR_COUNT = 28
private const val PARTIAL_ALPHA = 0.6f

// Mika 1:1 shape tokens
private val SheetShape = RoundedCornerShape(24.dp)
private val ComposerShape = RoundedCornerShape(24.dp)
private val ChipShape = RoundedCornerShape(12.dp)
private val ActionPillShape = RoundedCornerShape(14.dp)
private val UserBubbleShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 6.dp, bottomStart = 16.dp)
private val AnswerBubbleShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 6.dp)

@Composable
fun VoiceCallScreen(onMinimizeBack: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val state by VoiceCallSessionHolder.state.collectAsState()
    val colors = MiuixTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val reduceMotion = rememberSystemReduceMotion()

    val okColor = if (isDark) Color(0xFF3CCF7A) else Color(0xFF1F9D55)
    val badColor = if (isDark) Color(0xFFFF6961) else Color(0xFFE5483D)

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) VoiceCallSessionHolder.onMicPermissionGranted(context)
    }

    LaunchedEffect(Unit) {
        if (!state.active) {
            VoiceCallSessionHolder.startCall(context)
        }
        if (!VoiceCallSessionHolder.state.value.hasMicPermission) {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val clock = rememberCallClock(startedAtMs = state.startedAtMs, active = state.active)

    // Prioritize AI speaking level over user mic mute (1:1 with Mika VoiceCallPage)
    val effectiveLevel = when {
        !state.active -> 0f
        state.speaking -> state.audioLevel
        state.muted -> 0f
        else -> state.audioLevel
    }
    val effectiveShape = when {
        !state.active -> VoiceCallShape.Globe
        state.shape == VoiceCallShape.Web -> VoiceCallShape.Web
        state.thinking || state.shape == VoiceCallShape.Orbits -> VoiceCallShape.Orbits
        state.shape == VoiceCallShape.Wave || effectiveLevel > VOICE_WAVE_LEVEL -> VoiceCallShape.Wave
        else -> VoiceCallShape.Globe
    }
    val (ballNear, ballFar) = voiceCallBallColors(
        primary = colors.primary,
        background = colors.background,
        isDark = isDark,
    )
    val statusColor = when {
        !state.active -> colors.onSurfaceVariantSummary
        state.shape == VoiceCallShape.Web -> colors.onSurfaceVariantSummary
        state.muted -> colors.onSurfaceVariantSummary
        else -> okColor
    }
    val statusText = when {
        !state.active -> "通话已结束 · $clock"
        state.muted -> "已静音"
        else -> state.statusText
    }
    val showCenterBall = state.captions.isEmpty() && state.partialTranscript.isBlank() && state.active

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        // TopBar: collapse chevron + 40dp mini VoiceCallBall + title/status + 1dp hairline
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val collapseInteraction = remember { MutableInteractionSource() }
            val collapsePressed by collapseInteraction.collectIsPressedAsState()
            val collapseScale by animateFloatAsState(
                targetValue = if (collapsePressed) 0.9f else 1f,
                animationSpec = tween(120),
                label = "collapse-scale",
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .graphicsLayer {
                        scaleX = collapseScale
                        scaleY = collapseScale
                    }
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = collapseInteraction,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "收起",
                        onClick = onMinimizeBack,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.ExpandList),
                    contentDescription = "收起",
                    modifier = Modifier.size(22.dp),
                    tint = colors.onSurfaceVariantSummary,
                )
            }
            Box(
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(40.dp)
                    .background(colors.surfaceContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                VoiceCallBall(
                    shape = effectiveShape,
                    level = effectiveLevel,
                    modifier = Modifier.size(34.dp),
                    dotCount = 110,
                    dotRadius = 0.055f,
                    near = ballNear,
                    far = ballFar,
                    reduceMotion = reduceMotion,
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
            ) {
                Text(
                    text = "和 Eta 通话中",
                    fontSize = 15.5.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusDot(
                        color = statusColor,
                        pulse = state.active && !state.muted && state.shape != VoiceCallShape.Web && !reduceMotion,
                    )
                    Text(
                        text = statusText,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (BuildConfig.DEBUG) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    VoiceCallShape.entries.forEach { shape ->
                        val selected = effectiveShape == shape
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) colors.primary.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable(role = Role.Button) { VoiceCallSessionHolder.setShape(shape) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = shape.zhLabel,
                                fontSize = 10.sp,
                                color = if (selected) colors.primary else colors.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.dividerLine),
        )

        // Center feed + empty-state 200dp ball with smooth upward glide transition
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            CallFeed(
                captions = state.captions,
                partialTranscript = state.partialTranscript,
                startedAtMs = state.startedAtMs,
                active = state.active,
                clock = clock,
                hasMicPermission = state.hasMicPermission,
                onRequestMic = { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            )
            androidx.compose.animation.AnimatedVisibility(
                visible = showCenterBall,
                modifier = Modifier.align(Alignment.Center),
                enter = fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                    scaleIn(initialScale = 0.82f, animationSpec = tween(260, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(260, easing = FastOutSlowInEasing)) { -it / 3 },
                exit = fadeOut(tween(260, easing = FastOutSlowInEasing)) +
                    scaleOut(targetScale = 0.52f, animationSpec = tween(260, easing = FastOutSlowInEasing)) +
                    slideOutVertically(tween(260, easing = FastOutSlowInEasing)) { -it / 2 },
            ) {
                VoiceCallBall(
                    shape = effectiveShape,
                    level = effectiveLevel,
                    modifier = Modifier
                        .size(200.dp)
                        .clip(CircleShape)
                        .clickable(
                            enabled = state.speaking,
                            role = Role.Button,
                            onClickLabel = "打断发言",
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            VoiceCallSessionHolder.interruptSpeaking()
                        },
                    near = ballNear,
                    far = ballFar,
                    reduceMotion = reduceMotion,
                )
            }
        }

        if (!state.active) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(ActionPillShape)
                        .background(colors.primary)
                        .clickable(role = Role.Button, onClickLabel = "回到聊天", onClick = onMinimizeBack)
                        .padding(horizontal = 28.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = "回到聊天",
                        fontSize = 15.5.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onPrimary,
                    )
                }
                TextButton(
                    text = "重新呼叫",
                    onClick = { VoiceCallSessionHolder.startCall(context) },
                )
            }
        } else {
            CallDock(
                active = state.active,
                muted = state.muted,
                speakerOn = state.speakerOn,
                level = effectiveLevel,
                aiSpeaking = state.speaking,
                clock = clock,
                badColor = badColor,
                reduceMotion = reduceMotion,
                onMute = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    VoiceCallSessionHolder.toggleMute()
                },
                onSpeaker = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    VoiceCallSessionHolder.toggleSpeaker()
                },
                onSend = { text -> VoiceCallSessionHolder.submitUserUtterance(text) },
                onHangup = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    VoiceCallSessionHolder.endCall()
                },
            )
        }
    }
}

/**
 * Preserves final duration after call ends (1:1 with Mika rememberCallClock),
 * resetting to "0:00" only when a new call session starts.
 */
@Composable
private fun rememberCallClock(startedAtMs: Long?, active: Boolean): String {
    val last = remember(startedAtMs) { mutableStateOf("0:00") }
    val clock by produceState(last.value, startedAtMs, active) {
        if (!active || startedAtMs == null) return@produceState
        while (true) {
            val formatted = VoiceCallSessionHolder.formatDuration(System.currentTimeMillis() - startedAtMs)
            value = formatted
            last.value = formatted
            delay(250L)
        }
    }
    return clock
}

@Composable
private fun StatusDot(color: Color, pulse: Boolean) {
    val dotAlpha = if (pulse) {
        val transition = rememberInfiniteTransition(label = "status-dot-pulse")
        val anim by transition.animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "status-dot-alpha",
        )
        anim
    } else {
        1f
    }
    Box(
        modifier = Modifier
            .size(7.dp)
            .alpha(dotAlpha)
            .background(color, CircleShape),
    )
}

@Composable
private fun CallFeed(
    captions: List<String>,
    partialTranscript: String,
    startedAtMs: Long?,
    active: Boolean,
    clock: String,
    hasMicPermission: Boolean,
    onRequestMic: () -> Unit,
) {
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val totalItems = (if (startedAtMs != null) 1 else 0) +
        (if (!hasMicPermission && active) 1 else 0) +
        captions.size +
        (if (partialTranscript.isNotBlank()) 1 else 0) +
        (if (!active) 1 else 0)

    LaunchedEffect(totalItems, partialTranscript) {
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val bubbleMax = maxWidth * 0.8f
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (startedAtMs != null) {
                item("connected") {
                    SystemPill("已接通 · ${DateFormat.getTimeFormat(context).format(startedAtMs)}")
                }
            }
            if (!hasMicPermission && active) {
                item("mic-tip") {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "尚未授予麦克风权限 · 点此开启语音",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = colors.primary,
                            modifier = Modifier
                                .clip(ChipShape)
                                .background(colors.primary.copy(alpha = 0.1f))
                                .clickable(role = Role.Button, onClick = onRequestMic)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            itemsIndexed(captions, key = { idx, line -> "$idx-${line.hashCode()}" }) { _, line ->
                val isUser = line.startsWith("你：") || line.startsWith("我：")
                val clean = line.removePrefix("你：").removePrefix("我：").removePrefix("Eta：").trim()
                SaidBubble(text = clean, isUser = isUser, partial = false, max = bubbleMax)
            }
            if (partialTranscript.isNotBlank()) {
                item("partial") {
                    SaidBubble(text = partialTranscript, isUser = true, partial = true, max = bubbleMax)
                }
            }
            if (!active) {
                item("ended") {
                    SystemPill("通话已结束 · $clock")
                }
            }
        }
    }
}

@Composable
private fun SystemPill(text: String) {
    val colors = MiuixTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = colors.onSurfaceVariantSummary,
            modifier = Modifier
                .background(colors.surfaceContainer, ChipShape)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun SaidBubble(text: String, isUser: Boolean, partial: Boolean, max: Dp) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        val base = Modifier
            .widthIn(max = max)
            .alpha(if (partial) PARTIAL_ALPHA else 1f)
            .animateContentSize()
        if (isUser) {
            Text(
                text = if (partial) "$text…" else text,
                fontSize = 15.5.sp,
                lineHeight = 22.sp,
                color = colors.onSurface,
                modifier = base
                    .background(colors.primary.copy(alpha = 0.14f), UserBubbleShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        } else {
            Text(
                text = text,
                fontSize = 15.5.sp,
                lineHeight = 22.sp,
                color = colors.onSurface,
                modifier = base
                    .background(colors.surface, AnswerBubbleShape)
                    .border(1.dp, colors.dividerLine, AnswerBubbleShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun CallDock(
    active: Boolean,
    muted: Boolean,
    speakerOn: Boolean,
    level: Float,
    aiSpeaking: Boolean,
    clock: String,
    badColor: Color,
    reduceMotion: Boolean,
    onMute: () -> Unit,
    onSpeaker: () -> Unit,
    onSend: (String) -> Unit,
    onHangup: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var typing by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .background(colors.surface, SheetShape)
            .border(1.dp, colors.dividerLine, SheetShape)
            .padding(12.dp)
            .animateContentSize(),
    ) {
        LevelBars(
            level = level,
            color = when {
                aiSpeaking -> colors.onSurfaceVariantSummary
                muted -> colors.onSurfaceVariantSummary.copy(alpha = 0.45f)
                else -> colors.primary
            },
            reduceMotion = reduceMotion,
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp),
        )
        AnimatedVisibility(
            visible = typing && active,
            enter = expandVertically(tween(200)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(140)),
        ) {
            TypeLine(
                onSend = onSend,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundToggle(
                icon = if (muted) MiuixIcons.Symbol.VolumeOff else MiuixIcons.Symbol.Mic,
                label = if (muted) "取消静音" else "静音",
                on = muted,
                enabled = active,
                onClick = onMute,
            )
            Spacer(Modifier.size(8.dp))
            RoundToggle(
                icon = MiuixIcons.Symbol.Keyboard,
                label = "打字输入",
                on = typing && active,
                enabled = active,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    typing = !typing
                },
            )
            Spacer(Modifier.weight(1f))
            val hangupInteraction = remember { MutableInteractionSource() }
            val hangupPressed by hangupInteraction.collectIsPressedAsState()
            val hangupScale by animateFloatAsState(
                targetValue = if (hangupPressed) 0.94f else 1f,
                animationSpec = tween(110),
                label = "hangup-scale",
            )
            Row(
                modifier = Modifier
                    .height(48.dp)
                    .graphicsLayer {
                        scaleX = hangupScale
                        scaleY = hangupScale
                    }
                    .clip(CircleShape)
                    .background(badColor)
                    .clickable(
                        interactionSource = hangupInteraction,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "挂断",
                        onClick = onHangup,
                    )
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                    contentDescription = "挂断",
                    modifier = Modifier.size(22.dp),
                    tint = Color.White,
                )
                Text(
                    text = clock,
                    style = TextStyle(
                        fontSize = 15.5.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                        color = Color.White,
                    ),
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            // Symmetry spacer matching left-side second 48dp toggle + 8dp gap
            Spacer(Modifier.size(56.dp))
            RoundToggle(
                icon = MiuixIcons.Symbol.VolumeUp,
                label = if (speakerOn) "免提开" else "听筒",
                on = speakerOn,
                enabled = true,
                onClick = onSpeaker,
            )
        }
    }
}

@Composable
private fun RoundToggle(
    icon: VariableSymbol,
    label: String,
    on: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = tween(110),
        label = "toggle-scale",
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(if (on) colors.onSurface else colors.surfaceContainer)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = label,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(icon),
            contentDescription = label,
            modifier = Modifier.size(22.dp),
            tint = if (on) colors.background else colors.onSurface,
        )
    }
}

@Composable
private fun TypeLine(onSend: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = MiuixTheme.colorScheme
    val focusRequester = remember { FocusRequester() }
    var text by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    fun submit() {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) {
            onSend(trimmed)
            text = ""
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceContainer, ComposerShape)
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) {
                Text(
                    text = "打字说一句…",
                    fontSize = 15.5.sp,
                    lineHeight = 22.sp,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                textStyle = TextStyle(
                    fontSize = 15.5.sp,
                    lineHeight = 22.sp,
                    color = colors.onSurface,
                ),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                maxLines = 3,
            )
        }
        val canSend = text.isNotBlank()
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (canSend) colors.primary else Color.Transparent)
                .clickable(
                    enabled = canSend,
                    role = Role.Button,
                    onClickLabel = "发送",
                    onClick = ::submit,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Send),
                contentDescription = "发送",
                modifier = Modifier.size(18.dp),
                tint = if (canSend) colors.onPrimary else colors.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun LevelBars(
    level: Float,
    color: Color,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    var startNanos by remember { mutableLongStateOf(0L) }
    var timeNanos by remember { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, reduceMotion) {
        if (reduceMotion) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                withFrameNanos { frameNanos ->
                    if (startNanos == 0L) startNanos = frameNanos
                    timeNanos = frameNanos
                }
            }
        }
    }
    val smooth = remember { floatArrayOf(0f) }
    Canvas(modifier) {
        smooth[0] += (level.coerceIn(0f, 1f) - smooth[0]) * 0.3f
        val t = if (reduceMotion || startNanos == 0L) 0f else ((timeNanos - startNanos) / 1e9).toFloat()
        val bars = BAR_COUNT
        val barW = 3.dp.toPx()
        val gap = 3.dp.toPx()
        val total = bars * barW + (bars - 1) * gap
        val startX = (size.width - total) / 2f
        val minH = 4.dp.toPx()
        for (i in 0 until bars) {
            val centerFall = 1f - abs(i - (bars - 1) / 2f) / (bars / 1.6f)
            val wobble = if (reduceMotion) 1f else 0.45f + 0.55f * abs(sin(i * 1.7f + t * 9f))
            val h = (minH + smooth[0] * 2.2f * centerFall * wobble * size.height).coerceIn(minH, size.height)
            drawRoundRect(
                color = color,
                topLeft = Offset(startX + i * (barW + gap), (size.height - h) / 2f),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f),
            )
        }
    }
}
