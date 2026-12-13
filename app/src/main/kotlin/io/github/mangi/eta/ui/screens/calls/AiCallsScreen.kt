/*
 * Phase 6 (C3 + C4) AiCallsScreen — 1:1 aligned with Mika CallSettingsScreen:
 * - Pinned live InCallService bar when a call is active/ringing
 * - 3-Tab Workspace (接听 / 外呼任务 / 通话记录) with state preservation
 * - Readiness checklist banner & dedicated CallChecklistSubScreen (dialer / mic / notif / battery)
 * - Dedicated CallInstructionsSubScreen (来电范围与白名单指令)
 * - Outbound call task brief + collapsible 4x3 dial pad + pre-dial confirmation dialog
 * - Expandable call history + AI summary + collapsible transcript + 200-char editable SMS draft (smsto:)
 */
package io.github.mangi.eta.ui.screens.calls

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import io.github.mangi.eta.calls.AiCallConfig
import io.github.mangi.eta.calls.AiCallStore
import io.github.mangi.eta.calls.AiCallSummaryGenerator
import io.github.mangi.eta.calls.LiveCallBridge
import io.github.mangi.eta.calls.LiveCallSnapshot
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Phone
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.icon.symbol.Waiting
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class CallWorkspaceTab(val label: String) {
    RECEIVE("接听"),
    TASK("外呼任务"),
    HISTORY("通话记录"),
}

private val PRESET_DELAY_SECONDS = listOf(3, 6, 10, 15)

@Composable
fun AiCallsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { AiCallStore.get(context) }
    val state by store.state.collectAsState()
    val liveCall by LiveCallBridge.snapshot.collectAsState()
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme

    var instructionsOpen by rememberSaveable { mutableStateOf(false) }
    var checklistOpen by rememberSaveable { mutableStateOf(false) }
    var activeTab by rememberSaveable { mutableStateOf(CallWorkspaceTab.RECEIVE) }
    var summarizingId by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var customDelayOpen by rememberSaveable { mutableStateOf(false) }

    val taskDraft = rememberSaveable(saver = CallTaskDraft.Saver) { CallTaskDraft() }
    val tabStates = rememberSaveableStateHolder()
    val device = rememberCallDeviceActions(onFeedback = { feedback = it })
    val missingSteps = remember(device.readiness, state.config) {
        device.readiness.missingSteps(state.config)
    }

    if (checklistOpen) {
        BackHandler { checklistOpen = false }
        CallChecklistSubScreen(
            config = state.config,
            device = device,
            onBack = { checklistOpen = false },
        )
        return
    }

    if (instructionsOpen) {
        BackHandler { instructionsOpen = false }
        CallInstructionsSubScreen(
            store = store,
            onBack = { instructionsOpen = false },
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_ai_calls),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    if (BuildConfig.DEBUG) {
                        IconButton(
                            onClick = {
                                store.seedDemoCall()
                                activeTab = CallWorkspaceTab.HISTORY
                                feedback = "已生成 1 条演示通话与跟进草稿"
                            },
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Ai),
                                contentDescription = "生成演示通话",
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .testTag("call-settings"),
        ) {
            // 顶部常驻实时通话条（来电/通话中置顶显示）
            if (liveCall.active) {
                LiveCallBannerCard(
                    liveCall = liveCall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            // 3-Tab 顶部分段栏（接听 / 外呼任务 / 通话记录）
            CallWorkspaceSegmentedBar(
                activeTab = activeTab,
                historyCount = state.history.size,
                onSelect = { activeTab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            if (!feedback.isNullOrBlank()) {
                CallFooterNote(
                    text = feedback.orEmpty(),
                    color = colors.primary,
                    polite = true,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }

            tabStates.SaveableStateProvider(activeTab.name) {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (activeTab) {
                        CallWorkspaceTab.RECEIVE -> {
                            item("receive_ready") {
                                CallReadyCard(
                                    missing = missingSteps,
                                    config = state.config,
                                    onOpenChecklist = { checklistOpen = true },
                                )
                            }
                            item("receive_switch") {
                                ReceiveAutoAnswerCard(
                                    config = state.config,
                                    missingCount = missingSteps.size,
                                    onToggleEnabled = { enabled ->
                                        store.updateConfig { it.copy(enabled = enabled) }
                                        if (enabled && missingSteps.isNotEmpty()) {
                                            if (device.readiness.hasMissingRuntimePermissions) {
                                                device.requestAllRuntimePermissions()
                                                feedback = "已开启 AI 代接，请先完成弹出的通话权限授权"
                                            } else {
                                                checklistOpen = true
                                                feedback = "已开启 AI 代接，请继续完成默认电话与后台策略设置"
                                            }
                                        } else {
                                            feedback = if (enabled) {
                                                "已开启 AI 代接电话（响铃 ${state.config.autoAnswerDelaySec} 秒后自动接听）"
                                            } else {
                                                "已关闭 AI 自动代接"
                                            }
                                        }
                                    },
                                )
                            }
                            item("receive_rules_label") {
                                CallSectionLabel("接听规则与倒计时")
                            }
                            item("receive_rules") {
                                ReceiveRulesCard(
                                    config = state.config,
                                    onOpenInstructions = { instructionsOpen = true },
                                    onSelectDelay = { sec ->
                                        store.updateConfig { it.copy(autoAnswerDelaySec = sec) }
                                        feedback = "已将自动接听倒计时调整为 ${sec} 秒"
                                    },
                                    onOpenCustomDelay = { customDelayOpen = true },
                                )
                            }
                            item("receive_style_label") {
                                CallSectionLabel("对话方式")
                            }
                            item("receive_style") {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    ArrowPreference(
                                        title = "开场白与场景指令",
                                        summary = state.config.greetingScript.ifBlank { "未设置，点击编辑 Eta 接通后的开场白" },
                                        onClick = { instructionsOpen = true },
                                    )
                                }
                            }
                            item("receive_privacy") {
                                CallFooterNote(
                                    text = "通话记录与短信草稿默认仅保存在本机，AI 总结仅在你手动触发时提交至当前配置的模型服务。",
                                )
                            }
                        }

                        CallWorkspaceTab.TASK -> {
                            item("task_workspace") {
                                CallTaskTabContent(
                                    draft = taskDraft,
                                    config = state.config,
                                    missingSteps = missingSteps,
                                    onOpenChecklist = { checklistOpen = true },
                                    onConfirmDial = { submission ->
                                        if (!LiveCallBridge.hasCallPhonePermission(context)) {
                                            device.requestPhonePermissions()
                                            feedback = "请先授予拨打电话权限，授权后再次点击发起外呼"
                                        } else {
                                            val ok = LiveCallBridge.dialOutbound(context, submission.number)
                                            feedback = if (ok) {
                                                "正在发起外呼：${submission.number}"
                                            } else {
                                                "请输入有效电话号码"
                                            }
                                        }
                                    },
                                )
                            }
                        }

                        CallWorkspaceTab.HISTORY -> {
                            item("history_workspace") {
                                CallHistoryTabContent(
                                    history = state.history,
                                    summarizingId = summarizingId,
                                    onSummarize = { entry ->
                                        summarizingId = entry.id
                                        scope.launch {
                                            val (sum, draft) = AiCallSummaryGenerator.generate(entry)
                                            store.updateCallSummary(entry.id, sum, draft)
                                            summarizingId = null
                                            feedback = "已更新 ${entry.number} 的 AI 通话总结与短信草稿"
                                        }
                                    },
                                    onUpdateDraft = { entry, updated ->
                                        store.updateCallSummary(entry.id, entry.summary, updated)
                                    },
                                    onSendSms = { entry, draftText ->
                                        val intent = Intent(
                                            Intent.ACTION_SENDTO,
                                            Uri.parse("smsto:${Uri.encode(entry.number)}"),
                                        ).apply {
                                            putExtra("sms_body", draftText)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        val launched = runCatching { context.startActivity(intent); true }.getOrDefault(false)
                                        if (!launched) {
                                            feedback = "未找到可用的短信应用"
                                        }
                                    },
                                    onReuseNumber = { number, summary ->
                                        taskDraft.fillNumber(number, summary)
                                        activeTab = CallWorkspaceTab.TASK
                                        feedback = "已将 $number 填入外呼任务"
                                    },
                                    onDeleteRecord = { id ->
                                        store.update { current ->
                                            current.copy(history = current.history.filterNot { it.id == id })
                                        }
                                        feedback = "已删除通话记录"
                                    },
                                    onClearHistory = {
                                        store.update { it.copy(history = emptyList()) }
                                        feedback = "已清空全部通话记录"
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 自定义响铃自动接听倒计时弹窗（1~30 秒）
    CustomDelayDialog(
        show = customDelayOpen,
        initialSec = state.config.autoAnswerDelaySec,
        onDismiss = { customDelayOpen = false },
        onSave = { sec ->
            customDelayOpen = false
            store.updateConfig { it.copy(autoAnswerDelaySec = sec) }
            feedback = "已将自动接听倒计时设为 ${sec} 秒"
        },
    )
}

@Composable
private fun LiveCallBannerCard(
    liveCall: LiveCallSnapshot,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val tone = if (liveCall.isRinging) CallTileTone.Warn else CallTileTone.Ok
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("call-current"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(callToneContainer(tone).copy(alpha = 0.55f))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CallIconTile(icon = MiuixIcons.Symbol.Phone, tone = tone)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = liveCall.stateLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = callToneColor(tone),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "\u2066${liveCall.number.ifBlank { "未知号码" }}\u2069",
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                liveCall.countdownSec?.let { sec ->
                    CallStatusPill(
                        text = "${sec}s 后代接",
                        tone = CallTileTone.Warn,
                        showDot = true,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (liveCall.isRinging) {
                    Button(
                        onClick = { LiveCallBridge.answer() },
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.weight(1.1f),
                    ) {
                        Text("立即接听", fontSize = 12.sp)
                    }
                }
                Button(
                    onClick = { LiveCallBridge.toggleMute() },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.VolumeOff),
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(if (liveCall.muted) "取消静音" else "静音", fontSize = 12.sp)
                }
                Button(
                    onClick = { LiveCallBridge.toggleSpeaker() },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.VolumeUp),
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(if (liveCall.speakerOn) "免提开" else "听筒", fontSize = 12.sp)
                }
                Button(
                    onClick = { LiveCallBridge.hangup() },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                        contentDescription = null,
                        tint = colors.error,
                        modifier = Modifier.size(15.dp),
                    )
                    Text("挂断", fontSize = 12.sp, color = colors.error)
                }
            }
        }
    }
}

@Composable
private fun CallWorkspaceSegmentedBar(
    activeTab: CallWorkspaceTab,
    historyCount: Int,
    onSelect: (CallWorkspaceTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(colors.surfaceContainer)
            .border(BorderStroke(1.dp, colors.dividerLine.copy(alpha = 0.55f)), CircleShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        CallWorkspaceTab.entries.forEach { tab ->
            val selected = tab == activeTab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (selected) colors.surface else Color.Transparent)
                    .then(
                        if (selected) {
                            Modifier.border(
                                BorderStroke(0.5.dp, colors.dividerLine.copy(alpha = 0.65f)),
                                CircleShape,
                            )
                        } else Modifier,
                    )
                    .clickable(role = Role.Tab) { onSelect(tab) }
                    .padding(vertical = 9.dp)
                    .testTag("call-tab-${tab.name.lowercase()}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (tab == CallWorkspaceTab.HISTORY && historyCount > 0) {
                        "${tab.label} ($historyCount)"
                    } else tab.label,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) colors.onSurface else colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ReceiveAutoAnswerCard(
    config: AiCallConfig,
    missingCount: Int,
    onToggleEnabled: (Boolean) -> Unit,
) {
    val statusSummary = when {
        !config.enabled -> "已关闭 · 仅手动接听或主动发起外呼"
        missingCount > 0 -> "已开启，但还差 $missingCount 项就绪准备未完成"
        else -> "待命中 · 响铃 ${config.autoAnswerDelaySec} 秒未接时由 Eta 自动接听"
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CallIconTile(
                icon = MiuixIcons.Symbol.Notifications,
                tone = when {
                    !config.enabled -> CallTileTone.Neutral
                    missingCount > 0 -> CallTileTone.Warn
                    else -> CallTileTone.Ok
                },
            )
            Box(modifier = Modifier.weight(1f)) {
                SwitchPreference(
                    title = "启用 AI 自动代接",
                    summary = statusSummary,
                    checked = config.enabled,
                    onCheckedChange = onToggleEnabled,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReceiveRulesCard(
    config: AiCallConfig,
    onOpenInstructions: () -> Unit,
    onSelectDelay: (Int) -> Unit,
    onOpenCustomDelay: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val isCustomDelay = config.autoAnswerDelaySec !in PRESET_DELAY_SECONDS

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ArrowPreference(
                title = "来电范围与白名单指令",
                summary = "${config.screeningMode.label} · 白名单 ${config.allowlist.size} 个号码",
                onClick = onOpenInstructions,
            )
            HorizontalDivider(color = colors.dividerLine.copy(alpha = 0.55f))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Waiting),
                            contentDescription = null,
                            tint = colors.onSurfaceVariantSummary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "响铃自动接听倒计时",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                        )
                    }
                    Text(
                        text = "${config.autoAnswerDelaySec} 秒",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PRESET_DELAY_SECONDS.forEach { sec ->
                        CallSelectChip(
                            label = "${sec}s",
                            selected = config.autoAnswerDelaySec == sec,
                            onClick = { onSelectDelay(sec) },
                            modifier = Modifier.testTag("call-delay-$sec"),
                        )
                    }
                    CallSelectChip(
                        label = if (isCustomDelay) "自定义 (${config.autoAnswerDelaySec}s)" else "自定义…",
                        selected = isCustomDelay,
                        onClick = onOpenCustomDelay,
                        modifier = Modifier.testTag("call-delay-custom"),
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomDelayDialog(
    show: Boolean,
    initialSec: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    var text by remember(show, initialSec) { mutableStateOf(initialSec.toString()) }
    val parsed = text.trim().toIntOrNull()?.takeIf { it in 1..30 }

    GlassDialog(
        show = show,
        title = "自定义响铃倒计时",
        summary = "输入 1 到 30 之间的秒数，来电响铃超过该时长未接将由 Eta 代接。",
        backdrop = currentGlassOverlayBackdrop(),
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextField(
                value = text,
                onValueChange = { text = it.filter(Char::isDigit).take(2) },
                label = "秒数（1–30）",
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("call-delay-custom-input"),
            )
            if (text.isNotEmpty() && parsed == null) {
                Text(
                    text = "请输入 1 到 30 之间的整数秒数",
                    fontSize = 12.sp,
                    color = colors.error,
                )
            }
            DialogActions(
                confirmText = "保存",
                confirmEnabled = parsed != null,
                onCancel = onDismiss,
                onConfirm = { parsed?.let(onSave) },
            )
        }
    }
}
