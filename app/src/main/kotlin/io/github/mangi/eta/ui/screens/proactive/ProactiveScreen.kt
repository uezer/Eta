package io.github.mangi.eta.ui.screens.proactive

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import io.github.mangi.eta.proactive.NoticeTier
import io.github.mangi.eta.proactive.ProactiveLlmDistiller
import io.github.mangi.eta.proactive.ProactiveStoreRegistry
import io.github.mangi.eta.proactive.ProactiveTriageStore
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

private fun isNotificationListenerGranted(context: Context): Boolean {
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
    return flat.split(':').any { ComponentName.unflattenFromString(it)?.packageName == context.packageName }
}

@Composable
fun ProactiveScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { ProactiveStoreRegistry.get(context) }
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme
    var knownOpen by rememberSaveable { mutableStateOf(false) }
    var diagOpen by rememberSaveable { mutableStateOf(false) }
    var distilling by remember { mutableStateOf(false) }
    var authorized by remember { mutableStateOf(isNotificationListenerGranted(context)) }

    if (knownOpen) {
        BackHandler { knownOpen = false }
        ProactiveLearnSubScreen(store) { knownOpen = false }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_proactive),
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back)) } },
                actions = { if (BuildConfig.DEBUG) IconButton(onClick = { store.seedDemoNotices() }) { Icon(Icons.Rounded.AutoAwesome, contentDescription = "注入演示通知") } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("status_card") {
                Card(Modifier.fillMaxWidth()) {
                    Column {
                        SwitchPreference(
                            title = "启用主动感知",
                            summary = when { !state.enabled -> "已关闭 · 开启后按紧急程度分级归档系统通知"; !authorized -> "未授予通知读取权限 · 请点击下方授权"; else -> "正在工作 · 已接收 ${state.receivedCount} 条通知" },
                            checked = state.enabled,
                            onCheckedChange = { authorized = isNotificationListenerGranted(context); store.setEnabled(it) },
                        )
                        if (state.enabled && !authorized) {
                            ArrowPreference(title = "前往系统授予通知读取权限", summary = "打开系统「通知使用权」并勾选 Eta", onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } })
                        }
                    }
                }
            }
            item("learned_entry") {
                Card(Modifier.fillMaxWidth()) {
                    ArrowPreference(title = "Eta 知道了什么", summary = "${state.learnedTopics.size} 个话题 · ${state.observedContacts.size} 位联系人 · ${state.blockedPackages.size} 个屏蔽应用", onClick = { knownOpen = true })
                }
            }
            item("settings_card") {
                Card(Modifier.fillMaxWidth()) {
                    Column {
                        SwitchPreference(title = "锁屏时暂停读取通知", summary = "设备处于锁屏状态时自动跳过通知，保护隐私", checked = state.pauseWhileLocked, onCheckedChange = { store.setPauseWhileLocked(it) })
                        SwitchPreference(title = "当日消息 AI 摘要", summary = "汇总当天重要通知并提炼待办要点", checked = state.digestEnabled, onCheckedChange = { store.setDigestEnabled(it) })
                    }
                }
            }
            if (state.digestEnabled) {
                item("digest_card") {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("今日摘要", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Button(onClick = { if (!distilling) { distilling = true; scope.launch { store.updateDigest(ProactiveLlmDistiller.distillDailyDigest(state.notices)); distilling = false } } }, enabled = !distilling, colors = ButtonDefaults.buttonColorsPrimary()) {
                                    Text(if (distilling) "提炼中…" else "立即提炼")
                                }
                            }
                            Text(state.dailyDigest.ifBlank { "点击「立即提炼」用主模型归纳今日通知要点。" }, fontSize = 13.sp, color = colors.onSurfaceVariantSummary)
                        }
                    }
                }
            }
            if (state.notices.isNotEmpty()) {
                item("stream_title") { Text("最近分级通知", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariantSummary) }
                items(state.notices.take(15), key = { it.id }) { notice ->
                    val tierColor = when (notice.tier) { NoticeTier.URGENT -> Color(0xFFD93829); NoticeTier.ACTIONABLE -> Color(0xFFE68A00); NoticeTier.SILENT -> colors.onSurfaceVariantSummary }
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(notice.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(notice.tier.label, fontSize = 11.sp, color = tierColor, modifier = Modifier.clip(CircleShape).background(tierColor.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp))
                            }
                            if (notice.body.isNotBlank()) Text(notice.body, fontSize = 13.sp, color = colors.onSurface)
                            Text("${notice.packageName} · ${notice.reason}", fontSize = 11.sp, color = colors.onSurfaceVariantSummary)
                        }
                    }
                }
            }
            item("diagnostics") {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth().clickable { diagOpen = !diagOpen }, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("诊断信息", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (diagOpen) "收起" else "展开", fontSize = 12.sp, color = colors.primary)
                        }
                        if (diagOpen) {
                            Text("通知监听权限：${if (authorized) "已授权" else "未授权"}", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                            Text("累计接收：${state.receivedCount} 条 · 锁屏跳过：${state.skippedLockedCount} 条", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProactiveLearnSubScreen(store: ProactiveTriageStore, onBack: () -> Unit) {
    val state by store.state.collectAsState()
    val colors = MiuixTheme.colorScheme
    var blockInput by rememberSaveable { mutableStateOf("") }
    Scaffold(topBar = { TopAppBar(title = "Eta 知道了什么", navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回") } }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("topics") {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("已归纳话题 (${state.learnedTopics.size})", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        if (state.learnedTopics.isEmpty()) Text("暂无已归纳话题", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                        else state.learnedTopics.forEach { t -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text(t, fontSize = 13.sp); TextButton(text = "删除", onClick = { store.removeTopic(t) }) } }
                    }
                }
            }
            item("contacts") {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("常联系来源 (${state.observedContacts.size})", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        if (state.observedContacts.isEmpty()) Text("暂无记录", fontSize = 12.sp, color = colors.onSurfaceVariantSummary)
                        else state.observedContacts.forEach { c -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text(c, fontSize = 13.sp); TextButton(text = "删除", onClick = { store.removeContact(c) }) } }
                    }
                }
            }
            item("blocked") {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("屏蔽不读的应用 (${state.blockedPackages.size})", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextField(value = blockInput, onValueChange = { blockInput = it }, label = "输入包名（如 com.example.app）", modifier = Modifier.weight(1f))
                            Button(onClick = { store.blockPackage(blockInput); blockInput = "" }) { Text("屏蔽") }
                        }
                        state.blockedPackages.forEach { pkg -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text(pkg, fontSize = 12.sp); TextButton(text = "取消屏蔽", onClick = { store.unblockPackage(pkg) }) } }
                    }
                }
            }
        }
    }
}
