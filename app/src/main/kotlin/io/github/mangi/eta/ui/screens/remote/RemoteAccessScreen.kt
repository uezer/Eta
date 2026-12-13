/*
 * Phase 7 (E1 + E2 + E5) RemoteAccessScreen, aligned 1:1 with Mika McpScreen & DeviceAccessSection:
 * - Live Status Banner (running green dot, port / IP / request count, error alert)
 * - Remote Task Log entry & subscreen
 * - Service switches & custom port editor dialog (1024-65535)
 * - 3-Tab Connection Guide (USB 连接 / Wi-Fi 局域网 / 桌面端 MCP) with step cards, adb forward & masked mcp.json preview
 * - Masked Bearer Token card with visibility toggle, one-tap copy & regenerate confirmation dialog
 * - E2 Hardware Wake & Salted-PIN Unlock Guard section
 */
package io.github.mangi.eta.ui.screens.remote

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.remote.EtaRemoteServiceRegistry
import io.github.mangi.eta.remote.RemoteServerState
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.components.StatusIdle
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Error2
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Key
import top.yukonga.miuix.kmp.icon.symbol.MoreConnections
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Waiting
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val DEFAULT_REMOTE_PORT = 18765
private val VALID_PORT_RANGE = 1024..65535

private enum class RemoteGuideTab(val label: String) {
    USB("USB 连接"),
    WIFI("Wi-Fi 局域网"),
    MCP("桌面端 MCP"),
}

@Composable
fun RemoteAccessScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val server = remember(context) { EtaRemoteServiceRegistry.get(context) }
    val state by server.state.collectAsState()
    val guardUi = rememberDeviceGuardUiState(server.unlockGuard)

    var showTaskLog by rememberSaveable { mutableStateOf(false) }
    if (showTaskLog) {
        RemoteTaskLogSubscreen(
            serverState = state,
            onBack = { showTaskLog = false },
        )
        return
    }

    var activeTab by rememberSaveable { mutableStateOf(RemoteGuideTab.USB) }
    var desiredLanEnabled by rememberSaveable { mutableStateOf(state.lanEnabled) }
    var desiredPort by rememberSaveable { mutableIntStateOf(state.port) }
    var showTokenPlain by remember { mutableStateOf(false) }
    var showMcpPreview by rememberSaveable { mutableStateOf(true) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var confirmRegenerate by remember { mutableStateOf(false) }
    var editingPort by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.running, state.lanEnabled, state.port) {
        if (state.running) {
            desiredLanEnabled = state.lanEnabled
            desiredPort = state.port
        }
    }

    LaunchedEffect(feedback) {
        if (feedback != null) {
            delay(3_200L)
            feedback = null
        }
    }

    val effectiveLan = if (state.running) state.lanEnabled else desiredLanEnabled
    val effectivePort = if (state.running) state.port else desiredPort

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        feedback = "已复制：$label"
        Toast.makeText(context, "已复制 $label", Toast.LENGTH_SHORT).show()
    }

    fun applyPort(newPort: Int) {
        desiredPort = newPort
        if (state.running) {
            server.start(port = newPort, lanEnabled = effectiveLan)
        }
        feedback = "监听端口已切换为 $newPort"
    }

    val portFieldState = remember { TextFieldState() }

    ScaffoldPage(
        title = stringResource(R.string.route_remote_access),
        onBack = onBack,
        overlay = {
            // 1. 重新生成访问令牌确认弹窗（对齐 Mika McpScreen confirmRegenerate）
            GlassDialog(
                show = confirmRegenerate,
                backdrop = currentGlassOverlayBackdrop(),
                title = "换一个访问令牌？",
                summary = "用旧令牌的电脑和 MCP 客户端会立刻断开连接，需要换上新令牌才能继续使用。",
                onDismissRequest = { confirmRegenerate = false },
            ) {
                DialogActions(
                    confirmText = "重新生成",
                    destructive = true,
                    onCancel = { confirmRegenerate = false },
                    onConfirm = {
                        confirmRegenerate = false
                        server.rotateToken()
                        feedback = "已生成新的访问令牌，旧令牌立即失效"
                        Toast.makeText(context, "已重新生成访问令牌", Toast.LENGTH_SHORT).show()
                    },
                )
            }

            // 2. 监听端口编辑弹窗（对齐 Mika PortDialog）
            val parsedPort = portFieldState.text.toString().trim().toIntOrNull()?.takeIf { it in VALID_PORT_RANGE }
            val portInputNotEmpty = portFieldState.text.isNotEmpty()
            GlassDialog(
                show = editingPort,
                backdrop = currentGlassOverlayBackdrop(),
                title = "监听端口",
                summary = "默认端口被占用时可更换。改完立即生效，电脑端需按新端口重新连接。",
                onDismissRequest = { editingPort = false },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            text = "默认（$DEFAULT_REMOTE_PORT）",
                            colors = if (effectivePort == DEFAULT_REMOTE_PORT && !portInputNotEmpty) {
                                ButtonDefaults.textButtonColorsPrimary()
                            } else {
                                ButtonDefaults.textButtonColors()
                            },
                            minHeight = 34.dp,
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            onClick = {
                                applyPort(DEFAULT_REMOTE_PORT)
                                editingPort = false
                            },
                        )
                    }
                    GlassTextField(
                        state = portFieldState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = "自定义端口（1024–65535）",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (portInputNotEmpty && parsedPort == null) {
                        Text(
                            text = "请输入 1024 到 65535 之间的整数。",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.error,
                        )
                    }
                    DialogActions(
                        modifier = Modifier.padding(top = 6.dp),
                        confirmText = "应用",
                        confirmEnabled = parsedPort != null,
                        onCancel = { editingPort = false },
                        onConfirm = {
                            parsedPort?.let {
                                applyPort(it)
                                editingPort = false
                            }
                        },
                    )
                }
            }

            // 3. E2 PIN 编辑、测试校验、移除确认弹窗
            RemoteDeviceGuardDialogs(
                guard = server.unlockGuard,
                ui = guardUi,
                onFeedback = { feedback = it },
            )
        },
    ) {
        // ── 1. 顶部连接状态横幅（服务运行态绿点、端口 / IP / 请求数） ─────────
        item(key = "connection_status_banner") {
            RemoteConnectionStatusBanner(
                state = state,
                effectivePort = effectivePort,
                effectiveLan = effectiveLan,
            )
        }

        // ── 2. 临时反馈提示条 ──────────────────────────────────────────────
        if (!feedback.isNullOrBlank()) {
            item(key = "feedback_banner") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.10f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary),
                    )
                    Text(
                        text = feedback.orEmpty(),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        // ── 3. 最近远程任务日志入口（对齐 Mika McpScreen -> McpTaskLogScreen） ──
        item(key = "remote_task_log_entry") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                ArrowPreference(
                    title = "远程任务记录",
                    summary = if (state.requestCount > 0) {
                        "已处理 ${state.requestCount} 次电脑请求 · 查看当前活跃任务与状态"
                    } else {
                        "电脑在这台手机上发起或干预的任务记录"
                    },
                    startAction = {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MiuixTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Waiting),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                    onClick = { showTaskLog = true },
                )
            }
        }

        // ── 4. 电脑端接入开关卡片 ──────────────────────────────────────────
        item(key = "service_switches") {
            SmallTitle("服务与监听")
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 8.dp),
            ) {
                SwitchPreference(
                    title = "开启电脑端接入服务",
                    summary = if (state.running) {
                        "监听中 · 端口 $effectivePort（支持 CLI / REST API v1 / MCP）"
                    } else {
                        "已停止 · 开启后可通过 USB 或局域网连接 Eta"
                    },
                    checked = state.running,
                    onCheckedChange = { on ->
                        if (on) {
                            server.start(port = desiredPort, lanEnabled = desiredLanEnabled)
                        } else {
                            server.stop()
                        }
                    },
                )
                SwitchPreference(
                    title = "允许局域网 Wi-Fi 访问",
                    summary = if (effectiveLan) {
                        "监听 0.0.0.0 · 局域网 IP ${state.lanIp}（每次请求都需要令牌）"
                    } else {
                        "仅限本机 127.0.0.1（推荐配合 adb forward 经 USB 连接）"
                    },
                    checked = effectiveLan,
                    onCheckedChange = { lan ->
                        desiredLanEnabled = lan
                        if (state.running) {
                            server.start(port = effectivePort, lanEnabled = lan)
                        }
                    },
                )
            }
            FooterHint("USB 端口转发仅在本机回环地址监听，最稳定；开启 Wi-Fi 局域网访问后，同一网络下的电脑需携带 Bearer 令牌才能访问。")
        }

        // ── 5. 3-Tab 连接方式切换（USB 连接 / Wi-Fi 局域网 / 桌面端 MCP） ──────
        item(key = "transport_tabs") {
            SmallTitle("连接方式")
            RemoteSegmentedTabs(
                activeTab = activeTab,
                onSelect = { activeTab = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 10.dp),
            )
        }

        // ── 6. 对应 Tab 的分步指引与一键复制代码卡片 ──────────────────────────
        item(key = "guide_steps") {
            when (activeTab) {
                RemoteGuideTab.USB -> UsbGuideSection(
                    port = effectivePort,
                    token = state.token,
                    running = state.running,
                    onStartServer = { server.start(port = desiredPort, lanEnabled = desiredLanEnabled) },
                    onCopy = ::copyToClipboard,
                )

                RemoteGuideTab.WIFI -> WifiGuideSection(
                    port = effectivePort,
                    lanIp = state.lanIp,
                    token = state.token,
                    running = state.running,
                    lanEnabled = effectiveLan,
                    onEnableWifi = {
                        desiredLanEnabled = true
                        server.start(port = desiredPort, lanEnabled = true)
                    },
                    onCopy = ::copyToClipboard,
                )

                RemoteGuideTab.MCP -> McpGuideSection(
                    port = effectivePort,
                    lanIp = state.lanIp,
                    lanEnabled = effectiveLan,
                    token = state.token,
                    running = state.running,
                    showPreview = showMcpPreview,
                    onTogglePreview = { showMcpPreview = !showMcpPreview },
                    onCopy = ::copyToClipboard,
                )
            }
        }

        // ── 7. 访问令牌卡片（脱敏显示 + 显示切换 + 一键复制 + 重生成确认弹窗） ──
        item(key = "token_card") {
            SmallTitle("访问令牌（Bearer Token）")
            val token = state.token
            val displayToken = when {
                token.isBlank() -> "…"
                showTokenPlain -> token
                else -> maskToken(token)
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 8.dp),
            ) {
                BasicComponent(
                    title = displayToken,
                    summary = if (showTokenPlain) "当前显示完整明文，请勿截图或粘贴到公开对话" else "已脱敏展示 · 点击复制获取完整令牌",
                    startAction = {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Key),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                    endActions = {
                        IconButton(onClick = { showTokenPlain = !showTokenPlain }) {
                            Icon(
                                painter = rememberSymbolPainter(
                                    if (showTokenPlain) MiuixIcons.Symbol.Show else MiuixIcons.Symbol.Hide,
                                ),
                                contentDescription = if (showTokenPlain) "隐藏令牌" else "显示令牌",
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 14.dp, top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        text = "复制令牌",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        enabled = token.isNotBlank(),
                        minHeight = 36.dp,
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        onClick = { copyToClipboard("访问令牌", token) },
                    )
                    TextButton(
                        text = "重新生成",
                        minHeight = 36.dp,
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        onClick = { confirmRegenerate = true },
                    )
                }
            }
            FooterHint("所有受保护的 REST API 与 /mcp 请求均需在 Authorization 请求头携带 Bearer 令牌。")
        }

        // ── 8. 高级设置折叠区（监听端口配置，对齐 Mika advanced 折叠交互） ────
        item(key = "advanced_settings") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = if (showAdvanced) 8.dp else 12.dp)
                    .animateContentSize(),
            ) {
                ArrowPreference(
                    title = if (showAdvanced) "收起高级设置" else "高级设置",
                    summary = "监听端口 $effectivePort · 端口被占用时可切换",
                    startAction = {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MiuixTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Tune),
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                    onClick = { showAdvanced = !showAdvanced },
                )
                if (showAdvanced) {
                    ArrowPreference(
                        title = "监听端口",
                        summary = "$effectivePort（默认 $DEFAULT_REMOTE_PORT）",
                        startAction = {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MiuixTheme.colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.MoreConnections),
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        onClick = {
                            portFieldState.setTextAndPlaceCursorAtEnd(
                                if (effectivePort != DEFAULT_REMOTE_PORT) effectivePort.toString() else "",
                            )
                            editingPort = true
                        },
                    )
                }
            }
            if (showAdvanced) {
                FooterHint("当前端口 $effectivePort。更改端口后会按新端口重新绑定监听，电脑端需同步更新转发命令或配置。")
            }
        }

        // ── 9. E2 设备硬件唤醒与加盐 PIN 解锁守卫设置区 ────────────────────────
        item(key = "device_guard_section") {
            RemoteDeviceGuardSection(
                guard = server.unlockGuard,
                ui = guardUi,
                onFeedback = { feedback = it },
            )
        }
    }
}

@Composable
private fun RemoteConnectionStatusBanner(
    state: RemoteServerState,
    effectivePort: Int,
    effectiveLan: Boolean,
) {
    val colors = MiuixTheme.colorScheme
    val hasError = !state.lastError.isNullOrBlank()
    val hasRequests = state.running && state.requestCount > 0

    val statusColor = when {
        hasError -> StatusError
        state.running -> StatusSuccess
        else -> StatusIdle
    }
    val statusTitle = when {
        hasError -> "服务启动失败"
        hasRequests -> "已收到电脑请求"
        state.running -> "服务运行中 · 等待电脑连接"
        else -> "电脑访问未开启"
    }
    val statusSubtitle = when {
        hasError -> state.lastError.orEmpty()
        hasRequests -> "已正常响应 ${state.requestCount} 次请求 · 保持本页或后台运行即可继续控制"
        state.running -> "请在电脑端完成下方连接步骤，连接成功后请求计数会自动更新"
        else -> "开启下方接入服务后，可通过 USB、Wi-Fi 局域网或 MCP 客户端连接 Eta"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = 8.dp, bottom = 12.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(
                            when {
                                hasError -> MiuixIcons.Symbol.Error2
                                hasRequests -> MiuixIcons.Symbol.Ok
                                else -> MiuixIcons.Symbol.Computer
                            },
                        ),
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                        Text(
                            text = statusTitle,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                    }
                    Text(
                        text = statusSubtitle,
                        fontSize = 12.sp,
                        color = if (hasError) StatusError else colors.onSurfaceVariantSummary,
                    )
                }
            }

            // 端口 / 监听地址 / 请求数 指标条
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceContainerHigh)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                StatusMetricItem(
                    label = "监听端口",
                    value = effectivePort.toString(),
                    modifier = Modifier.weight(1f),
                )
                StatusMetricItem(
                    label = if (effectiveLan) "局域网 IP" else "监听地址",
                    value = if (effectiveLan) state.lanIp else "127.0.0.1",
                    modifier = Modifier.weight(1.4f),
                )
                StatusMetricItem(
                    label = "已处理请求",
                    value = "${state.requestCount}",
                    highlight = hasRequests,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StatusMetricItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = colors.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            color = if (highlight) StatusSuccess else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RemoteSegmentedTabs(
    activeTab: RemoteGuideTab,
    onSelect: (RemoteGuideTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceContainer)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        RemoteGuideTab.entries.forEach { tab ->
            val selected = tab == activeTab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) colors.surface else Color.Transparent)
                    .then(
                        if (selected) {
                            Modifier.border(
                                width = 0.5.dp,
                                color = colors.outline.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(10.dp),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clickable(role = Role.Tab) { onSelect(tab) }
                    .padding(vertical = 9.dp, horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tab.label,
                    fontSize = 12.sp,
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
private fun UsbGuideSection(
    port: Int,
    token: String,
    running: Boolean,
    onStartServer: () -> Unit,
    onCopy: (label: String, text: String) -> Unit,
) {
    val forwardCmd = "adb forward tcp:$port tcp:$port"
    val previewCliCmd = "python tools/eta_cli.py --url http://127.0.0.1:$port --token <token> doctor"
    val fullCliCmd = "python tools/eta_cli.py --url http://127.0.0.1:$port --token $token doctor"

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!running) {
            GuideActionCard(
                title = "先开启电脑端接入服务",
                subtitle = "服务开启后本机会监听 127.0.0.1:$port，配合 USB 调试即可稳定直连。",
                buttonText = "立即开启服务",
                onAction = onStartServer,
            )
        }

        GuideStepCodeCard(
            stepBadge = "步骤 1",
            title = "经 USB 转发端口",
            subtitle = "手机连接电脑并授权 USB 调试后，在电脑终端运行下方命令。",
            displayCode = forwardCmd,
            primaryButtonText = "复制 adb forward",
            onPrimaryClick = { onCopy("adb forward 命令", forwardCmd) },
        )

        GuideStepCodeCard(
            stepBadge = "步骤 2",
            title = "验证连接与控制手机",
            subtitle = "预览中已隐藏令牌；点击复制将带入当前完整 Bearer 令牌。",
            displayCode = previewCliCmd,
            primaryButtonText = "复制完整 CLI 命令",
            onPrimaryClick = { onCopy("USB CLI 连接命令", fullCliCmd) },
            secondaryButtonText = "仅复制地址",
            onSecondaryClick = { onCopy("本机监听地址", "http://127.0.0.1:$port") },
        )
    }
    Spacer(Modifier.height(4.dp))
    FooterHint("USB 模式仅监听本机回环地址，无需同网段 Wi-Fi，延迟最低且最推荐。")
}

@Composable
private fun WifiGuideSection(
    port: Int,
    lanIp: String,
    token: String,
    running: Boolean,
    lanEnabled: Boolean,
    onEnableWifi: () -> Unit,
    onCopy: (label: String, text: String) -> Unit,
) {
    val wifiUrl = "http://$lanIp:$port"
    val healthUrl = "$wifiUrl/v1/health"
    val previewCliCmd = "python tools/eta_cli.py --url $wifiUrl --token <token> doctor"
    val fullCliCmd = "python tools/eta_cli.py --url $wifiUrl --token $token doctor"

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!running || !lanEnabled) {
            GuideActionCard(
                title = "允许通过 Wi-Fi 局域网连接",
                subtitle = "开启后会监听 0.0.0.0:$port，同一 Wi-Fi 或私有 VPN 下的电脑均可访问，每次请求都需要 Bearer 令牌。",
                buttonText = "开启 Wi-Fi 局域网访问",
                onAction = onEnableWifi,
            )
        } else {
            GuideStepCodeCard(
                stepBadge = "步骤 1",
                title = "局域网服务地址",
                subtitle = "确保电脑与手机位于同一 Wi-Fi 或私有组网中，可直接访问下方地址。",
                displayCode = wifiUrl,
                primaryButtonText = "复制服务地址",
                onPrimaryClick = { onCopy("Wi-Fi 服务地址", wifiUrl) },
                secondaryButtonText = "复制健康检查 URL",
                onSecondaryClick = { onCopy("健康检查 URL", healthUrl) },
            )

            GuideStepCodeCard(
                stepBadge = "步骤 2",
                title = "在电脑终端运行连接自检",
                subtitle = "预览中已隐藏令牌；复制命令会自动填入当前访问令牌。",
                displayCode = previewCliCmd,
                primaryButtonText = "复制完整 CLI 命令",
                onPrimaryClick = { onCopy("Wi-Fi CLI 命令", fullCliCmd) },
                secondaryButtonText = "复制令牌",
                onSecondaryClick = { onCopy("访问令牌", token) },
            )
        }
    }
    Spacer(Modifier.height(4.dp))
    FooterHint(
        if (lanIp == "127.0.0.1") {
            "当前未检测到局域网 IPv4 地址，请先连接 Wi-Fi 或开启热点后重新打开服务。"
        } else {
            "当前检测到局域网 IP：$lanIp。若路由器开启 AP 隔离，请改用 USB 连接。"
        },
    )
}

@Composable
private fun McpGuideSection(
    port: Int,
    lanIp: String,
    lanEnabled: Boolean,
    token: String,
    running: Boolean,
    showPreview: Boolean,
    onTogglePreview: () -> Unit,
    onCopy: (label: String, text: String) -> Unit,
) {
    val host = if (lanEnabled && lanIp != "127.0.0.1") lanIp else "127.0.0.1"
    val endpointUrl = "http://$host:$port/mcp"
    val maskedMcpJson = buildMcpConfigJson(endpointUrl, "<token>")
    val realMcpJson = buildMcpConfigJson(endpointUrl, token)
    val setupInstructions =
        "在电脑的 MCP 客户端添加 Streamable HTTP / JSON-RPC 2.0 服务器，地址 $endpointUrl，Authorization 请求头填写 Bearer 加上 Eta 提供的访问令牌。连接后即可使用 run_task 托管执行任务，并直接调用 Eta 已启用的全部手机操控、截屏、应用、浏览器、终端与记忆工具。"

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GuideStepCodeCard(
            stepBadge = "端点",
            title = "MCP JSON-RPC 2.0 端点",
            subtitle = if (lanEnabled) {
                "当前已开启局域网访问；也可改用 127.0.0.1 配合 adb forward。"
            } else {
                "当前为本机回环模式，请先在电脑运行 adb forward tcp:$port tcp:$port。"
            },
            displayCode = endpointUrl,
            primaryButtonText = "复制端点 URL",
            onPrimaryClick = { onCopy("MCP 端点 URL", endpointUrl) },
            secondaryButtonText = "复制设置说明",
            onSecondaryClick = { onCopy("MCP 设置说明", setupInstructions) },
        )

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .animateContentSize(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StepPill("mcp.json")
                    Text(
                        text = "添加到桌面端 MCP 客户端",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = "复制完整配置到 Claude Desktop / Cursor / Windsurf 等客户端。下方预览不会显示真实令牌。",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        text = "复制完整配置",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        enabled = token.isNotBlank(),
                        minHeight = 36.dp,
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        onClick = { onCopy("mcp.json 配置", realMcpJson) },
                    )
                    TextButton(
                        text = if (showPreview) "收起配置" else "查看配置",
                        minHeight = 36.dp,
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        onClick = onTogglePreview,
                    )
                }

                if (showPreview) {
                    CodeBlockSurface(
                        code = maskedMcpJson,
                        hint = "预览已脱敏（点击此处复制完整含令牌配置）",
                        onClick = { onCopy("mcp.json 配置", realMcpJson) },
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(4.dp))
    FooterHint(
        if (running) {
            "内置工具：list_tasks、steer_task、cancel_task、wake_device。客户端刷新工具后顶部请求数会同步增加。"
        } else {
            "提示：请先开启上方「电脑端接入服务」，客户端才能连上 MCP 端点。"
        },
    )
}

@Composable
private fun GuideActionCard(
    title: String,
    subtitle: String,
    buttonText: String,
    onAction: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            TextButton(
                text = buttonText,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                minHeight = 36.dp,
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                onClick = onAction,
            )
        }
    }
}

@Composable
private fun GuideStepCodeCard(
    stepBadge: String,
    title: String,
    subtitle: String,
    displayCode: String,
    primaryButtonText: String,
    onPrimaryClick: () -> Unit,
    secondaryButtonText: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StepPill(stepBadge)
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            CodeBlockSurface(
                code = displayCode,
                hint = "点击代码框一键复制",
                onClick = onPrimaryClick,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    text = primaryButtonText,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    minHeight = 36.dp,
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    onClick = onPrimaryClick,
                )
                if (secondaryButtonText != null && onSecondaryClick != null) {
                    TextButton(
                        text = secondaryButtonText,
                        minHeight = 36.dp,
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        onClick = onSecondaryClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepPill(text: String) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(colors.primary.copy(alpha = 0.12f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary,
        )
    }
}

@Composable
private fun CodeBlockSurface(
    code: String,
    hint: String,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = code,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            fontFamily = FontFamily.Monospace,
            color = colors.onSurface,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Copy),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = hint,
                fontSize = 11.sp,
                color = colors.primary,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

private fun maskToken(token: String): String {
    if (token.length <= 12) return token.take(4) + "…"
    return token.take(6) + "…" + token.takeLast(4)
}

private fun buildMcpConfigJson(url: String, token: String): String =
    """
    {
      "mcpServers": {
        "eta": {
          "url": "$url",
          "headers": {
            "Authorization": "Bearer $token"
          }
        }
      }
    }
    """.trimIndent()
