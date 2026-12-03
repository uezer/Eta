package io.github.mangi.eta.ui.screens.voicecall

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.voicecall.VoiceCallSessionHolder
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text

@Composable
fun VoiceCallMiniBar(onReturnToCall: () -> Unit, modifier: Modifier = Modifier) {
    val state by VoiceCallSessionHolder.state.collectAsState()
    if (!state.active) return
    val clock by produceState("", state.startedAtMs) {
        val started = state.startedAtMs ?: return@produceState
        while (true) { value = VoiceCallSessionHolder.formatDuration(System.currentTimeMillis() - started); delay(500L) }
    }
    Row(
        modifier = modifier.fillMaxWidth().background(Color(0xFF1B8A5A)).clickable(role = Role.Button, onClick = onReturnToCall)
            .statusBarsPadding().height(36.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.Call, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(8.dp))
        Text("通话中 · 回到通话", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1)
        if (clock.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(clock, fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f), maxLines = 1)
        }
    }
}
