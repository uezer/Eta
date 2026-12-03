package io.github.mangi.eta.ui.screens.remote

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.remote.EtaRemoteServiceRegistry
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
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class RemoteGuideTab(val label: String) { USB("USB 连接"), WIFI("Wi-Fi 局域网"), MCP("桌面端 / MCP") }

@Composable
fun RemoteAccessScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val server = remember(context) { EtaRemoteServiceRegistry.get(context) }
    val state by server.state.collectAsState()
    val colors = MiuixTheme.colorScheme
    var activeTab by rememberSaveable { mutableStateOf(RemoteGuideTab.USB) }
    var pinInput by rememberSaveable { mutableStateOf("") }
    var hasPin by remember { mutableStateOf(server.unlockGuard.hasPin()) }
    var feedback by remember { mutableStateOf<String?>(null) }

    fun copyText(label: String, text: String) {
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText(label, text))
        feedback = "已复制：$label"
    }

    Scaffold(topBar = { TopAppBar(title = stringResource(R.string.route_remote_access), navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back)) } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("status") {
                Card(Modifier.fillMaxWidth()) {
                    Column {
                        SwitchPreference(title = "开启电脑端接入服务", summary = if (state.running) "运行中 · 端口 ${state.port} · 已处理 ${state.requestCount} 次请求" else "已停止 · 开启后支持 USB/Wi-Fi CLI、浏览器任务台与 MCP", checked = state.running, onCheckedChange = { on -> if (on) server.start(state.port, state.lanEnabled) else server.stop() })
                        SwitchPreference(title = "允许局域网 Wi-Fi 访问", summary = if (state.lanEnabled) "监听 0.0.0.0（本机 IP：${state.lanIp}）" else "仅限本机 127.0.0.1（推荐配合 adb forward）", checked = state.lanEnabled, onCheckedChange = { lan -> if (state.running) server.start(state.port, lan) })
                    }
                }
            }
            if (!feedback.isNullOrBlank()) item("feedback") { Text(feedback.orEmpty(), fontSize = 12.sp, color = colors.primary) }
            item("tabs") {
                Row(Modifier.fillMaxWidth().clip(CircleShape).background(colors.surfaceContainer).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    RemoteGuideTab.entries.forEach { tab ->
                        val selected = tab == activeTab
                        Box(Modifier.weight(1f).clip(CircleShape).background(if (selected) colors.surface else Color.Transparent).clickable(role = Role.Tab) { activeTab = tab }.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                            Text(tab.label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, color = if (selected) colors.onSurface else colors.onSurfaceVariantSummary)
                        }
                    }
                }
            }
            item("guide") {
                val usbCmd = "adb forward tcp:${state.port} tcp:${state.port} && python tools/eta_cli.py --url http://127.0.0.1:${state.port} --token ${state.token} doctor"
                val wifiUrl = "http://${state.lanIp}:${state.port}"
                val mcpJson = """{"url":"http://127.0.0.1:${state.port}/mcp","headers":{"Authorization":"Bearer ${state.token}"}}"""
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        when (activeTab) {
                            RemoteGuideTab.USB -> { Text("通过 USB 端口转发连接（最稳定）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold); CodeCopyBox(usbCmd) { copyText("USB 连接命令", usbCmd) } }
                            RemoteGuideTab.WIFI -> { Text("同一局域网 Wi-Fi 直连地址", fontSize = 14.sp, fontWeight = FontWeight.SemiBold); CodeCopyBox(wifiUrl) { copyText("Wi-Fi 地址", wifiUrl) } }
                            RemoteGuideTab.MCP -> { Text("MCP JSON-RPC 2.0 客户端配置", fontSize = 14.sp, fontWeight = FontWeight.SemiBold); CodeCopyBox(mcpJson) { copyText("MCP 配置", mcpJson) } }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { copyText("访问令牌", state.token) }, modifier = Modifier.weight(1f)) { Text("复制 Token") }
                            TextButton(text = "重置 Token", onClick = { server.rotateToken(); feedback = "已生成新访问令牌，旧令牌立即失效" }, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            item("pin") {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("远程解锁安全 PIN（E2）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (hasPin) "已配置加盐 SHA-256 PIN（连续输错 3 次自动锁定 60 秒）" else "未配置 PIN，远程 /v1/device/unlock 默认拒绝", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextField(value = pinInput, onValueChange = { pinInput = it.filter(Char::isDigit).take(12) }, label = "设置 4-12 位数字 PIN", modifier = Modifier.weight(1f))
                            Button(onClick = { runCatching { server.unlockGuard.setPin(pinInput); hasPin = true; pinInput = ""; feedback = "远程解锁 PIN 已保存" }.onFailure { feedback = it.message ?: "PIN 格式无效" } }, enabled = pinInput.length >= 4, colors = ButtonDefaults.buttonColorsPrimary()) { Text("保存") }
                        }
                        if (hasPin) TextButton(text = "清除 PIN", onClick = { server.unlockGuard.clearPin(); hasPin = false; feedback = "已清除远程解锁 PIN" })
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeCopyBox(code: String, onCopy: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.surfaceContainerHigh).clickable(onClick = onCopy).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(code, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = colors.onSurface)
        Text("点击上方区域一键复制", fontSize = 11.sp, color = colors.primary)
    }
}
