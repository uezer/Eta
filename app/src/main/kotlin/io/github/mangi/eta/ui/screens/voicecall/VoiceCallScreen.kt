package io.github.mangi.eta.ui.screens.voicecall

import android.Manifest
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.sin

private const val BAR_COUNT = 28
private const val PARTIAL_ALPHA = 0.6f

@Composable
fun VoiceCallScreen(onMinimizeBack: () -> Unit) {
    val context = LocalContext.current
    val state by VoiceCallSessionHolder.state.collectAsState()
    val colors = MiuixTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) VoiceCallSessionHolder.onMicPermissionGranted(context)
    }
    LaunchedEffect(Unit) {
        if (!state.active) VoiceCallSessionHolder.startCall(context)
        if (!VoiceCallSessionHolder.state.value.hasMicPermission) micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    val clock by produceState("0:00", state.startedAtMs, state.active) {
        val started = state.startedAtMs ?: return@produceState
        while (state.active) { value = VoiceCallSessionHolder.formatDuration(System.currentTimeMillis() - started); delay(250L) }
    }

    val effectiveLevel = if (!state.active || state.muted) 0f else state.audioLevel
    val effectiveShape = when {
        !state.active -> VoiceCallShape.Globe
        state.shape != VoiceCallShape.Globe -> state.shape
        effectiveLevel > VOICE_WAVE_LEVEL -> VoiceCallShape.Wave
        else -> VoiceCallShape.Globe
    }
    val ballNear = if (isDark) lerp(colors.primary, Color.White, 0.45f) else colors.primary
    val ballFar = lerp(colors.background, colors.primary, if (isDark) 0.35f else 0.22f)
    val statusColor = if (!state.active || state.muted) colors.onSurfaceVariantSummary else Color(0xFF1B8A5A)

    Column(Modifier.fillMaxSize().background(colors.background)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onMinimizeBack), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.KeyboardArrowDown, "收起", Modifier.size(24.dp), tint = colors.onSurfaceVariantSummary)
            }
            Box(Modifier.padding(start = 4.dp).size(40.dp).background(colors.surfaceContainer, CircleShape), contentAlignment = Alignment.Center) {
                VoiceCallBall(effectiveShape, effectiveLevel, Modifier.size(34.dp), dotCount = 110, dotRadius = 0.055f, near = ballNear, far = ballFar)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("和 Eta 通话中", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(7.dp).background(statusColor, CircleShape))
                    Text(
                        text = if (!state.active) "通话已结束 · $clock" else if (state.muted) "已静音" else state.statusText,
                        fontSize = 12.sp, color = colors.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (BuildConfig.DEBUG) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    VoiceCallShape.entries.forEach { shape ->
                        val selected = effectiveShape == shape
                        Box(
                            Modifier.clip(RoundedCornerShape(8.dp))
                                .background(if (selected) colors.primary.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { VoiceCallSessionHolder.setShape(shape) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        ) { Text(shape.zhLabel, fontSize = 10.sp, color = if (selected) colors.primary else colors.onSurfaceVariantSummary) }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            CallFeed(state.captions, state.partialTranscript, state.startedAtMs, state.active, clock, state.hasMicPermission) {
                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            if (state.captions.isEmpty() && state.partialTranscript.isBlank() && state.active) {
                VoiceCallBall(effectiveShape, effectiveLevel, Modifier.align(Alignment.Center).size(200.dp), near = ballNear, far = ballFar)
            }
        }

        if (!state.active) {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.clip(CircleShape).background(colors.primary).clickable(onClick = onMinimizeBack).padding(horizontal = 28.dp, vertical = 12.dp)) {
                    Text("回到聊天", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.onPrimary)
                }
                TextButton(text = "重新呼叫", onClick = { VoiceCallSessionHolder.startCall(context) })
            }
        } else {
            CallDock(
                active = state.active, muted = state.muted, speakerOn = state.speakerOn,
                level = effectiveLevel, aiSpeaking = state.speaking, clock = clock,
                onMute = { VoiceCallSessionHolder.toggleMute() },
                onSpeaker = { VoiceCallSessionHolder.toggleSpeaker() },
                onSend = { VoiceCallSessionHolder.submitUserUtterance(it) },
                onHangup = { VoiceCallSessionHolder.endCall() },
            )
        }
    }
}

@Composable
private fun CallFeed(captions: List<String>, partialTranscript: String, startedAtMs: Long?, active: Boolean, clock: String, hasMicPermission: Boolean, onRequestMic: () -> Unit) {
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    LaunchedEffect(captions.size, partialTranscript, active) {
        val count = listState.layoutInfo.totalItemsCount
        if (count > 0) listState.animateScrollToItem(count - 1)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val bubbleMax = maxWidth * 0.8f
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (startedAtMs != null) item("connected") { SystemPill("已接通 · ${DateFormat.getTimeFormat(context).format(startedAtMs)}") }
            if (!hasMicPermission && active) {
                item("mic-tip") {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("尚未授予麦克风权限 · 点此开启语音", fontSize = 12.sp, color = colors.primary,
                            modifier = Modifier.clip(CircleShape).background(colors.primary.copy(alpha = 0.1f)).clickable(onClick = onRequestMic).padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
            }
            itemsIndexed(captions, key = { idx, line -> "$idx-${line.hashCode()}" }) { _, line ->
                val isUser = line.startsWith("你：") || line.startsWith("我：")
                SaidBubble(line.removePrefix("你：").removePrefix("我：").removePrefix("Eta：").trim(), isUser, false, bubbleMax)
            }
            if (partialTranscript.isNotBlank()) item("partial") { SaidBubble(partialTranscript, true, true, bubbleMax) }
            if (!active) item("ended") { SystemPill("通话已结束 · $clock") }
        }
    }
}

@Composable
private fun SystemPill(text: String) {
    val colors = MiuixTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 12.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.background(colors.surfaceContainer, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

@Composable
private fun SaidBubble(text: String, isUser: Boolean, partial: Boolean, max: Dp) {
    val colors = MiuixTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart) {
        val shape = if (isUser) RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
        else RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
        val base = Modifier.widthIn(max = max).alpha(if (partial) PARTIAL_ALPHA else 1f).animateContentSize()
        if (isUser) {
            Text(if (partial) "$text…" else text, fontSize = 14.sp, color = colors.onSurface,
                modifier = base.background(colors.primary.copy(alpha = 0.14f), shape).padding(horizontal = 14.dp, vertical = 10.dp))
        } else {
            Text(text, fontSize = 14.sp, color = colors.onSurface,
                modifier = base.background(colors.surfaceContainer, shape).border(1.dp, colors.outline, shape).padding(horizontal = 14.dp, vertical = 10.dp))
        }
    }
}

@Composable
private fun CallDock(active: Boolean, muted: Boolean, speakerOn: Boolean, level: Float, aiSpeaking: Boolean, clock: String, onMute: () -> Unit, onSpeaker: () -> Unit, onSend: (String) -> Unit, onHangup: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    var typing by remember { mutableStateOf(false) }
    val dockShape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 12.dp, vertical = 8.dp)
            .background(colors.surfaceContainer, dockShape).border(1.dp, colors.outline, dockShape).padding(12.dp),
    ) {
        LevelBars(level, when { aiSpeaking -> colors.onSurfaceVariantSummary; muted -> colors.outline; else -> colors.primary }, Modifier.fillMaxWidth().height(30.dp))
        if (typing && active) TypeLine(onSend, Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundToggle(if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, if (muted) "取消静音" else "静音", muted, active, onMute)
            Spacer(Modifier.size(8.dp))
            RoundToggle(Icons.Rounded.Keyboard, "打字输入", typing && active, active) { typing = !typing }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.height(48.dp).clip(CircleShape).background(Color(0xFFD93829)).clickable(role = Role.Button, onClick = onHangup).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.CallEnd, "挂断", Modifier.size(22.dp), tint = Color.White)
                Text(clock, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.padding(start = 6.dp))
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(56.dp))
            RoundToggle(Icons.AutoMirrored.Rounded.VolumeUp, if (speakerOn) "免提开" else "听筒", speakerOn, true, onSpeaker)
        }
    }
}

@Composable
private fun RoundToggle(icon: ImageVector, label: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Box(
        Modifier.size(48.dp).alpha(if (enabled) 1f else 0.4f).clip(CircleShape)
            .background(if (on) colors.onSurface else colors.surfaceContainerHigh)
            .clickable(enabled = enabled, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(22.dp), tint = if (on) colors.background else colors.onSurface) }
}

@Composable
private fun TypeLine(onSend: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = MiuixTheme.colorScheme
    var text by remember { mutableStateOf("") }
    Row(
        modifier.fillMaxWidth().background(colors.surfaceContainerHigh, RoundedCornerShape(22.dp)).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) Text("打字说一句…", fontSize = 14.sp, color = colors.onSurfaceVariantSummary, maxLines = 1)
            BasicTextField(text, { text = it }, Modifier.fillMaxWidth(), textStyle = TextStyle(fontSize = 14.sp, color = colors.onSurface), cursorBrush = SolidColor(colors.primary), maxLines = 3)
        }
        val canSend = text.isNotBlank()
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(if (canSend) colors.primary else Color.Transparent)
                .clickable(enabled = canSend) { val trimmed = text.trim(); if (trimmed.isNotEmpty()) { onSend(trimmed); text = "" } },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.ArrowUpward, "发送", Modifier.size(18.dp), tint = if (canSend) colors.onPrimary else colors.onSurfaceVariantSummary) }
    }
}

@Composable
private fun LevelBars(level: Float, color: Color, modifier: Modifier = Modifier) {
    var timeNanos by remember { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) withFrameNanos { timeNanos = it } }
    }
    val smooth = remember { floatArrayOf(0f) }
    Canvas(modifier) {
        smooth[0] += (level - smooth[0]) * 0.3f
        val t = timeNanos / 1e9f; val bars = BAR_COUNT; val barW = 3.dp.toPx(); val gap = 3.dp.toPx()
        val total = bars * barW + (bars - 1) * gap; val startX = (size.width - total) / 2f; val minH = 4.dp.toPx()
        for (i in 0 until bars) {
            val centerFall = 1f - abs(i - (bars - 1) / 2f) / (bars / 1.6f)
            val wobble = 0.45f + 0.55f * abs(sin(i * 1.7f + t * 9f))
            val h = (minH + smooth[0] * 2.2f * centerFall * wobble * size.height).coerceIn(minH, size.height)
            drawRoundRect(color, Offset(startX + i * (barW + gap), (size.height - h) / 2f), Size(barW, h), CornerRadius(barW / 2f))
        }
    }
}
