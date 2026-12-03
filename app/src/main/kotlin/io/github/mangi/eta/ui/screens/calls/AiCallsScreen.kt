package io.github.mangi.eta.ui.screens.calls

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import io.github.mangi.eta.calls.AiCallStore
import io.github.mangi.eta.calls.AiCallSummaryGenerator
import io.github.mangi.eta.calls.CallHistoryEntry
import io.github.mangi.eta.calls.CallScreeningMode
import io.github.mangi.eta.calls.LiveCallBridge
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.DateFormat
import java.util.Date

private enum class CallWorkspaceTab(val label: String) { RECEIVE("接听"), TASK("外呼任务"), HISTORY("通话记录") }

@Composable
fun AiCallsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { AiCallStore.get(context) }
    val state by store.state.collectAsState()
    val liveCall by LiveCallBridge.snapshot.collectAsState()
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme

    var instructionsOpen by rememberSaveable { mutableStateOf(false) }
    var activeTab by rememberSaveable { mutableStateOf(CallWorkspaceTab.RECEIVE) }
    var outboundNumber by rememberSaveable { mutableStateOf("") }
    var outboundGoal by rememberSaveable { mutableStateOf("") }
    var summarizingId by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }

    if (instructionsOpen) {
        BackHandler { instructionsOpen = false }
        CallInstructionsSubScreen(store = store, onBack = { instructionsOpen = false })
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_ai_calls),
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back)) } },
                actions = {
                    if (BuildConfig.DEBUG) {
                        IconButton(onClick = { store.seedDemoCall(); activeTab = CallWorkspaceTab.HISTORY; feedback = "已生成 1 条演示通话与跟进草稿" }) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = "生成演示通话")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (liveCall.active) {
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${liveCall.number} · ${liveCall.stateLabel}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1B8A5A))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (liveCall.isRinging) Button(onClick = { LiveCallBridge.answer() }, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.weight(1f)) { Text("立即接听") }
                            Button(onClick = { LiveCallBridge.toggleMute() }, modifier = Modifier.weight(1f)) { Text(if (liveCall.muted) "取消静音" else "静音") }
                            Button(onClick = { LiveCallBridge.toggleSpeaker() }, modifier = Modifier.weight(1f)) { Text(if (liveCall.speakerOn) "免提开" else "听筒") }
                            Button(onClick = { LiveCallBridge.hangup() }, modifier = Modifier.weight(1f)) { Text("挂断") }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(CircleShape).background(colors.surfaceContainer).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                CallWorkspaceTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Box(
                        Modifier.weight(1f).clip(CircleShape).background(if (selected) colors.surface else Color.Transparent)
                            .clickable(role = Role.Tab) { activeTab = tab }.padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (tab == CallWorkspaceTab.HISTORY && state.history.isNotEmpty()) "${tab.label} (${state.history.size})" else tab.label,
                            fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) colors.onSurface else colors.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            if (!feedback.isNullOrBlank()) Text(feedback.orEmpty(), fontSize = 12.sp, color = colors.primary, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (activeTab) {
                    CallWorkspaceTab.RECEIVE -> {
                        item("receive_main") {
                            Card(Modifier.fillMaxWidth()) {
                                Column {
                                    SwitchPreference(title = "启用 AI 代接电话", summary = "来电响铃 ${state.config.autoAnswerDelaySec} 秒未接时由 Eta 代为沟通并记录要点", checked = state.config.enabled, onCheckedChange = { on -> store.updateConfig { it.copy(enabled = on) } })
                                    ArrowPreference(title = "来电范围与白名单指令", summary = "${state.config.screeningMode.label} · 白名单 ${state.config.allowlist.size} 个号码", onClick = { instructionsOpen = true })
                                }
                            }
                        }
                        item("delay_card") {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("响铃自动接听倒计时", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf(3, 6, 10, 15).forEach { sec ->
                                            val chosen = state.config.autoAnswerDelaySec == sec
                                            Box(Modifier.clip(CircleShape).background(if (chosen) colors.primary else colors.surfaceContainerHigh).clickable { store.updateConfig { it.copy(autoAnswerDelaySec = sec) } }.padding(horizontal = 14.dp, vertical = 7.dp)) {
                                                Text("${sec}s", fontSize = 12.sp, color = if (chosen) colors.onPrimary else colors.onSurface)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    CallWorkspaceTab.TASK -> {
                        item("outbound") {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("发起 AI 外呼任务", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    TextField(value = outboundNumber, onValueChange = { outboundNumber = it }, label = "对方电话号码", modifier = Modifier.fillMaxWidth())
                                    TextField(value = outboundGoal, onValueChange = { outboundGoal = it }, label = "通话目的（例如：确认今晚 7 点 4 人包厢预订）", modifier = Modifier.fillMaxWidth())
                                    Button(onClick = { val ok = LiveCallBridge.dialOutbound(context, outboundNumber); feedback = if (ok) "已调起系统拨号界面：$outboundNumber" else "请输入有效电话号码" }, enabled = outboundNumber.isNotBlank(), colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.fillMaxWidth()) { Text("拨打电话") }
                                }
                            }
                        }
                    }
                    CallWorkspaceTab.HISTORY -> {
                        if (state.history.isEmpty()) {
                            item("empty_history") { Card(Modifier.fillMaxWidth()) { Text("暂无通话记录。接听或拨打完成后，通话要点与跟进短信草稿会显示在这里。", fontSize = 13.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.padding(16.dp)) } }
                        } else {
                            items(state.history, key = { it.id }) { entry ->
                                CallHistoryCard(
                                    entry = entry, summarizing = summarizingId == entry.id,
                                    onSummarize = { summarizingId = entry.id; scope.launch { val (sum, draft) = AiCallSummaryGenerator.generate(entry); store.updateCallSummary(entry.id, sum, draft); summarizingId = null } },
                                    onUpdateDraft = { store.updateCallSummary(entry.id, entry.summary, it) },
                                    onSendSms = { draftText -> runCatching { context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(entry.number)}")).apply { putExtra("sms_body", draftText); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }) } },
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
private fun CallInstructionsSubScreen(store: AiCallStore, onBack: () -> Unit) {
    val state by store.state.collectAsState()
    val colors = MiuixTheme.colorScheme
    var newNumber by rememberSaveable { mutableStateOf("") }
    var scriptDraft by rememberSaveable(state.config.greetingScript) { mutableStateOf(state.config.greetingScript) }
    Scaffold(topBar = { TopAppBar(title = "来电范围与白名单指令", navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回") } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("mode") {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("接听范围", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        CallScreeningMode.entries.forEach { mode ->
                            val selected = state.config.screeningMode == mode
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (selected) colors.primary.copy(alpha = 0.12f) else Color.Transparent).clickable { store.updateConfig { it.copy(screeningMode = mode) } }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) { Text(mode.label, fontSize = 14.sp, fontWeight = FontWeight.Medium); Text(mode.desc, fontSize = 12.sp, color = colors.onSurfaceVariantSummary) }
                                if (selected) Text("已选", fontSize = 12.sp, color = colors.primary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            item("allowlist") {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("白名单号码", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextField(value = newNumber, onValueChange = { newNumber = it }, label = "添加号码…", modifier = Modifier.weight(1f))
                            Button(onClick = { val clean = newNumber.trim(); if (clean.isNotEmpty()) { store.updateConfig { it.copy(allowlist = (it.allowlist + clean).distinct()) }; newNumber = "" } }) { Text("添加") }
                        }
                        state.config.allowlist.forEach { num ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(num, fontSize = 13.sp)
                                TextButton(text = "移除", onClick = { store.updateConfig { it.copy(allowlist = it.allowlist - num) } })
                            }
                        }
                    }
                }
            }
            item("script") {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("AI 接听开场白与指令", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        TextField(value = scriptDraft, onValueChange = { scriptDraft = it }, label = "告诉 Eta 接听电话后怎么说…", modifier = Modifier.fillMaxWidth())
                        Button(onClick = { store.updateConfig { it.copy(greetingScript = scriptDraft.trim()) } }, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.fillMaxWidth()) { Text("保存指令") }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallHistoryCard(entry: CallHistoryEntry, summarizing: Boolean, onSummarize: () -> Unit, onUpdateDraft: (String) -> Unit, onSendSms: (String) -> Unit) {
    val colors = MiuixTheme.colorScheme
    var draftText by remember(entry.id, entry.followUpDraft) { mutableStateOf(entry.followUpDraft) }
    val timeText = remember(entry.startedAtMs) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.startedAtMs)) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${entry.number} · ${if (entry.direction == "outgoing") "外呼" else "来电"}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("$timeText · ${entry.durationSec}s", fontSize = 11.sp, color = colors.onSurfaceVariantSummary)
            }
            Text(if (entry.summary.isNotBlank()) "要点：${entry.summary}" else entry.transcript.take(140), fontSize = 13.sp, color = colors.onSurface)
            TextField(value = draftText, onValueChange = { val clipped = it.take(AiCallStore.MAX_FOLLOWUP_CHARS); draftText = clipped; onUpdateDraft(clipped) }, label = "跟进短信草稿（${draftText.length}/${AiCallStore.MAX_FOLLOWUP_CHARS}）", modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onSummarize, enabled = !summarizing, modifier = Modifier.weight(1f)) { Text(if (summarizing) "AI 总结中…" else "AI 总结与生成草稿") }
                Button(onClick = { onSendSms(draftText) }, enabled = draftText.isNotBlank(), colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.weight(1f)) { Text("发短信跟进") }
            }
        }
    }
}
