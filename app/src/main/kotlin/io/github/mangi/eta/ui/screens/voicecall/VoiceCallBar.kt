/*
 * Clean-slate Phase 6 (C5) VoiceCallBar, 1:1 adapted from Mika VoiceCallBar.kt:
 * Global green minimized call strip with live pulsing dot, tabular timer,
 * tap-to-return-fullscreen, and trailing quick-hangup action.
 */
package io.github.mangi.eta.ui.screens.voicecall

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.voicecall.VoiceCallSessionHolder
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Phone
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun VoiceCallMiniBar(
    onReturnToCall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by VoiceCallSessionHolder.state.collectAsState()
    if (!state.active) return

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val barBg = if (isDark) Color(0xFF1B8A4B) else Color(0xFF1F9D55)
    val reduceMotion = rememberSystemReduceMotion()
    val haptic = LocalHapticFeedback.current

    val clock by produceState("", state.startedAtMs) {
        val started = state.startedAtMs ?: return@produceState
        while (true) {
            value = VoiceCallSessionHolder.formatDuration(System.currentTimeMillis() - started)
            delay(500L)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(barBg)
            .clickable(
                role = Role.Button,
                onClickLabel = "回到通话",
                onClick = onReturnToCall,
            )
            .statusBarsPadding()
            .height(36.dp)
            .padding(horizontal = 12.dp),
    ) {
        Row(
            modifier = Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            LivePulseDot(reduceMotion = reduceMotion)
            Spacer(Modifier.width(7.dp))
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Phone),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = "通话中 · 回到通话",
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                maxLines = 1,
            )
            if (clock.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = clock,
                    style = TextStyle(
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                        color = Color.White.copy(alpha = 0.85f),
                    ),
                    maxLines = 1,
                )
            }
        }

        // Trailing quick-hangup action
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(26.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.18f))
                .clickable(
                    role = Role.Button,
                    onClickLabel = "挂断",
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    VoiceCallSessionHolder.endCall()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                contentDescription = "挂断",
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun LivePulseDot(reduceMotion: Boolean) {
    val haloScale: Float
    val haloAlpha: Float
    if (reduceMotion) {
        haloScale = 1f
        haloAlpha = 0f
    } else {
        val transition = rememberInfiniteTransition(label = "voicecall-bar-pulse")
        val progress by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "voicecall-bar-pulse-progress",
        )
        haloScale = 1f + progress * 1.1f
        haloAlpha = (1f - progress) * 0.65f
    }

    Box(
        modifier = Modifier.size(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (haloAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .graphicsLayer {
                        scaleX = haloScale
                        scaleY = haloScale
                    }
                    .alpha(haloAlpha)
                    .background(Color.White, CircleShape),
            )
        }
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(Color.White, CircleShape),
        )
    }
}
