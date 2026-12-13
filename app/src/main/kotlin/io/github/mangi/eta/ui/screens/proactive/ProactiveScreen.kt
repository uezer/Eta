/*
 * Phase 9 (H8) ProactiveScreen，逐行对齐 Mika ProactiveScreen.kt & ProactiveLearnScreen.kt：
 * - 顶部运行状态卡（总开关 + 真实 AgentNotificationHistoryService 权限/连接态 + 一键前往系统授权 + 紧急提醒入口）
 * - 独立「Eta 知道了什么」子页（ProactiveLearnScreen：索引 / 每日摘要 / 话题 / 联系人 / 遗忘清除）
 * - 设置区（KeyguardManager 锁屏隐私门控说明 + 当日消息 AI 摘要开关与快捷提炼）
 * - 应用读取与屏蔽管理（已屏蔽列表 + 可搜索的已安装应用选择器 + 包名快捷屏蔽）
 * - 通知分流记录流（全部 / 紧急 / 稍后处理 / 忽略筛选徽章、展开详情与一键屏蔽操作）
 * - 默认折起的可折叠诊断信息区 + Mika 风格页尾隐私透明说明
 */
package io.github.mangi.eta.ui.screens.proactive

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.AgentNotificationHistoryService
import io.github.mangi.eta.proactive.NoticeTier
import io.github.mangi.eta.proactive.ProactiveLlmDistiller
import io.github.mangi.eta.proactive.ProactiveStoreRegistry
import io.github.mangi.eta.proactive.TriagedNotice
import io.github.mangi.eta.ui.components.ChoiceChip
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.components.StatusIdle
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.components.StatusWarning
import io.github.mangi.eta.ui.components.TopBarActionButton
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.CollapseList
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Date

private enum class NoticeFilterTab(val label: String) {
    ALL("全部"),
    URGENT("紧急提醒"),
    ACTIONABLE("稍后处理"),
    SILENT("静默忽略"),
}

private data class InstalledAppEntry(
    val packageName: String,
    val label: String,
)

private fun openNotificationListenerSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun isDeviceKeyguardLocked(context: Context): Boolean {
    val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    return km?.isKeyguardLocked == true
}

private fun loadLaunchableApps(context: Context): List<InstalledAppEntry> {
    val pm = context.packageManager
    val selfPkg = context.packageName
    val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = runCatching { pm.queryIntentActivities(query, 0) }.getOrDefault(emptyList())
    val byPkg = LinkedHashMap<String, InstalledAppEntry>()
    for (info in resolved) {
        val pkg = info.activityInfo?.packageName ?: continue
        if (pkg == selfPkg || pkg in byPkg) continue
        val label = runCatching { info.loadLabel(pm).toString().trim() }.getOrNull().orEmpty()
        byPkg[pkg] = InstalledAppEntry(pkg, label.ifBlank { pkg })
    }
    return byPkg.values.sortedBy { it.label.lowercase() }
}

@Composable
fun ProactiveScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { ProactiveStoreRegistry.get(context) }
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme
    val timeFormat = remember(context) { DateFormat.getTimeFormat(context) }

    var knownOpen by rememberSaveable { mutableStateOf(false) }
    var knownInitialPage by remember { mutableStateOf<EtaKnowPage?>(null) }
    var diagOpen by rememberSaveable { mutableStateOf(false) }
    var addingBlockedApps by rememberSaveable { mutableStateOf(false) }
    var appSearch by rememberSaveable { mutableStateOf("") }
    var filterTab by rememberSaveable { mutableStateOf(NoticeFilterTab.ALL) }
    var expandedNoticeId by rememberSaveable { mutableStateOf<String?>(null) }
    var distilling by remember { mutableStateOf(false) }

    var confirmEnable by remember { mutableStateOf(false) }
    var confirmDigestOn by remember { mutableStateOf(false) }

    var authorized by remember { mutableStateOf(AgentNotificationHistoryService.isEnabled(context)) }
    var serviceConnected by remember { mutableStateOf(AgentNotificationHistoryService.currentNotifications() != null) }
    var deviceLocked by remember { mutableStateOf(isDeviceKeyguardLocked(context)) }

    var installedApps by remember { mutableStateOf<List<InstalledAppEntry>>(emptyList()) }
    LaunchedEffect(Unit) {
        installedApps = withContext(Dispatchers.IO) { loadLaunchableApps(context) }
    }
    val appLabels = remember(installedApps) {
        installedApps.associate { it.packageName to it.label }
    }
    fun labelOf(pkg: String): String = appLabels[pkg] ?: pkg

    fun refreshRuntimeStatus() {
        authorized = AgentNotificationHistoryService.isEnabled(context)
        serviceConnected = AgentNotificationHistoryService.currentNotifications() != null
        deviceLocked = isDeviceKeyguardLocked(context)
    }

    // 从系统「通知使用权」设置返回本页时自动刷新授权与连接状态（对齐 Mika LifecycleResumeEffect）
    LifecycleResumeEffect(Unit) {
        refreshRuntimeStatus()
        onPauseOrDispose {}
    }

    if (knownOpen) {
        ProactiveLearnScreen(
            store = store,
            appLabels = appLabels,
            initialPage = knownInitialPage,
            onBack = {
                knownOpen = false
                knownInitialPage = null
            },
        )
        return
    }

    val urgentCount = remember(state.notices) { state.notices.count { it.tier == NoticeTier.URGENT } }
    val actionableCount = remember(state.notices) { state.notices.count { it.tier == NoticeTier.ACTIONABLE } }
    val silentCount = remember(state.notices) { state.notices.count { it.tier == NoticeTier.SILENT } }
    val filteredNotices = remember(state.notices, filterTab) {
        when (filterTab) {
            NoticeFilterTab.ALL -> state.notices
            NoticeFilterTab.URGENT -> state.notices.filter { it.tier == NoticeTier.URGENT }
            NoticeFilterTab.ACTIONABLE -> state.notices.filter { it.tier == NoticeTier.ACTIONABLE }
            NoticeFilterTab.SILENT -> state.notices.filter { it.tier == NoticeTier.SILENT }
        }
    }

    val toggleMaster: (Boolean) -> Unit = { on ->
        refreshRuntimeStatus()
        if (!on) {
            store.setEnabled(false)
        } else {
            confirmEnable = true
        }
    }

    ScaffoldPage(
        title = stringResource(R.string.route_proactive),
        onBack = onBack,
        actions = {
            if (BuildConfig.DEBUG) {
                TopBarActionButton(
                    icon = MiuixIcons.Symbol.Ai,
                    contentDescription = "注入演示通知",
                    onClick = { store.seedDemoNotices() },
                )
            }
        },
    ) {
        // ---- 1. 顶部运行状态卡（总开关 + 实时监听权限/连接态 + 一键授权）----
        item(key = "status_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(top = 8.dp, bottom = 12.dp),
            ) {
                SwitchPreference(
                    title = "启用主动感知",
                    summary = if (state.enabled) {
                        "已开启 · 自动按紧急程度分流系统通知"
                    } else {
                        "已关闭 · 开启后按紧急程度分级归档系统通知"
                    },
                    checked = state.enabled,
                    onCheckedChange = toggleMaster,
                )

                if (state.enabled) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    when {
                        !authorized -> {
                            BasicComponent(
                                title = "监听：未授权",
                                summary = "请前往系统「通知使用权」勾选 Eta 以开始感知通知",
                                startAction = { StatusDot(StatusError) },
                                endActions = {
                                    TextButton(
                                        text = "去授权",
                                        minWidth = 0.dp,
                                        minHeight = 32.dp,
                                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        onClick = { openNotificationListenerSettings(context) },
                                    )
                                },
                                onClick = { openNotificationListenerSettings(context) },
                            )
                        }
                        !serviceConnected -> {
                            BasicComponent(
                                title = "监听：已解绑",
                                summary = "已授权但通知服务尚未连接，可前往系统设置重新切换开关",
                                startAction = { StatusDot(StatusWarning) },
                                endActions = {
                                    TextButton(
                                        text = "去检查",
                                        minWidth = 0.dp,
                                        minHeight = 32.dp,
                                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        onClick = { openNotificationListenerSettings(context) },
                                    )
                                },
                                onClick = { openNotificationListenerSettings(context) },
                            )
                        }
                        else -> {
                            BasicComponent(
                                title = "正在工作 · 已接收 ${state.receivedCount} 条通知",
                                summary = "紧急 $urgentCount · 稍后处理 $actionableCount · 忽略 $silentCount · 锁屏跳过 ${state.skippedLockedCount}",
                                startAction = { StatusDot(StatusSuccess) },
                            )
                        }
                    }
                }
            }
        }

        // 值得提醒入口（对齐 Mika NoticeHintEntry：有紧急通知时置顶高亮）
        if (state.enabled && urgentCount > 0) {
            val latestUrgent = state.notices.firstOrNull { it.tier == NoticeTier.URGENT }
            item(key = "urgent_hint_entry") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = "值得提醒 ($urgentCount)",
                        summary = latestUrgent?.let { "${labelOf(it.packageName)}：${it.title} ${it.body}".trim() }
                            ?: "点击筛选查看紧急通知",
                        startAction = { StatusDot(StatusError) },
                        onClick = { filterTab = NoticeFilterTab.URGENT },
                    )
                }
            }
        }

        // ---- 2. 独立「Eta 知道了什么」二级页入口（对齐 Mika）----
        item(key = "learned_entry") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                val digestFlag = if (state.dailyDigest.isNotBlank()) "已有今日摘要" else "暂无今日摘要"
                ArrowPreference(
                    title = "Eta 知道了什么",
                    summary = "话题 ${state.learnedTopics.size} · 联系人 ${state.observedContacts.size} · $digestFlag",
                    onClick = {
                        knownInitialPage = null
                        knownOpen = true
                    },
                )
            }
        }

        // ---- 3. 设置区（锁屏隐私门控 + 当日消息 AI 摘要）----
        item(key = "settings_section") {
            SmallTitle("设置")
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                SwitchPreference(
                    title = "锁屏时暂停读取通知",
                    summary = "通过系统锁屏状态（Keyguard）自动门控：锁屏期间收到通知直接跳过，不记录也不发给模型（已跳过 ${state.skippedLockedCount} 条）",
                    checked = state.pauseWhileLocked,
                    onCheckedChange = { store.setPauseWhileLocked(it) },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = "当日消息 AI 摘要",
                    summary = if (state.digestEnabled) {
                        if (state.dailyDigest.isNotBlank()) "已开启 · 已生成今日要点摘要" else "已开启 · 可由主模型提炼今日 3–5 条要点"
                    } else {
                        "已关闭 · 仅本地分级归档，不调用模型提炼每日摘要"
                    },
                    checked = state.digestEnabled,
                    onCheckedChange = { on ->
                        if (on) confirmDigestOn = true else store.setDigestEnabled(false)
                    },
                )
            }
        }

        // 当日消息 AI 摘要快捷卡片
        if (state.digestEnabled) {
            item(key = "digest_quick_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "今日摘要",
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    text = "详情",
                                    minWidth = 0.dp,
                                    minHeight = 32.dp,
                                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    onClick = {
                                        knownInitialPage = EtaKnowPage.DailyDigest
                                        knownOpen = true
                                    },
                                )
                                Button(
                                    onClick = {
                                        if (distilling) return@Button
                                        distilling = true
                                        scope.launch {
                                            val digest = ProactiveLlmDistiller.distillDailyDigest(state.notices)
                                            store.updateDigest(digest)
                                            distilling = false
                                        }
                                    },
                                    enabled = !distilling && state.notices.isNotEmpty(),
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    if (distilling) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            InfiniteProgressIndicator(size = 14.dp)
                                            Text("提炼中…", style = MiuixTheme.textStyles.footnote1)
                                        }
                                    } else {
                                        Text("立即提炼", style = MiuixTheme.textStyles.footnote1)
                                    }
                                }
                            }
                        }
                        Text(
                            text = state.dailyDigest.ifBlank {
                                if (state.notices.isEmpty()) {
                                    "今日暂无可归纳的通知记录。"
                                } else {
                                    "点击「立即提炼」用当前主模型归纳今日通知要点。"
                                }
                            },
                            style = MiuixTheme.textStyles.body2,
                            color = if (state.dailyDigest.isBlank()) colors.onSurfaceVariantSummary else colors.onSurface,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // ---- 4. 应用读取与屏蔽管理（放在主页面，对齐 Mika「读取这些 App」）----
        item(key = "app_filter_section") {
            SmallTitle("应用读取与屏蔽（已屏蔽 ${state.blockedPackages.size} 个）")
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 8.dp),
            ) {
                val sortedBlocked = remember(state.blockedPackages, appLabels) {
                    state.blockedPackages.sortedBy { labelOf(it).lowercase() }
                }
                sortedBlocked.forEachIndexed { index, pkg ->
                    if (index > 0) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                    val displayName = labelOf(pkg)
                    BasicComponent(
                        title = displayName,
                        summary = pkg.takeIf { it != displayName } ?: "已屏蔽 · 不读取其通知",
                        endActions = {
                            TextButton(
                                text = "取消屏蔽",
                                minWidth = 0.dp,
                                minHeight = 32.dp,
                                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                onClick = { store.unblockPackage(pkg) },
                            )
                        },
                    )
                }
                if (sortedBlocked.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
                BasicComponent(
                    title = if (addingBlockedApps) "收起应用列表" else "选择要屏蔽的应用",
                    summary = if (addingBlockedApps) "按应用名或包名搜索并一键屏蔽" else "默认读取除 Eta 外的所有非常驻通知",
                    endActions = {
                        Icon(
                            painter = rememberSymbolPainter(
                                if (addingBlockedApps) MiuixIcons.Symbol.CollapseList else MiuixIcons.Symbol.ExpandList,
                            ),
                            contentDescription = null,
                            tint = colors.onSurfaceVariantSummary,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = { addingBlockedApps = !addingBlockedApps },
                )

                if (addingBlockedApps) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val trimmed = appSearch.trim()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextField(
                                value = appSearch,
                                onValueChange = { appSearch = it },
                                label = "搜索应用名或输入包名",
                                modifier = Modifier.weight(1f),
                            )
                            if (trimmed.contains('.') && trimmed !in state.blockedPackages && trimmed != context.packageName) {
                                Button(
                                    onClick = {
                                        store.blockPackage(trimmed)
                                        appSearch = ""
                                    },
                                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    Text("屏蔽", style = MiuixTheme.textStyles.button)
                                }
                            }
                        }

                        val candidates = remember(installedApps, state.blockedPackages, trimmed) {
                            installedApps
                                .filter { it.packageName !in state.blockedPackages }
                                .filter {
                                    trimmed.isEmpty() ||
                                        it.label.contains(trimmed, ignoreCase = true) ||
                                        it.packageName.contains(trimmed, ignoreCase = true)
                                }
                                .take(30)
                        }

                        if (candidates.isEmpty()) {
                            Text(
                                text = if (trimmed.isEmpty()) "没有可添加的应用" else "未找到匹配「$trimmed」的应用；若输入完整包名可直接点击右侧「屏蔽」。",
                                style = MiuixTheme.textStyles.body2,
                                color = colors.onSurfaceVariantSummary,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        } else {
                            candidates.forEachIndexed { idx, appEntry ->
                                if (idx > 0) HorizontalDivider()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { store.blockPackage(appEntry.packageName) }
                                        .padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = appEntry.label,
                                            style = MiuixTheme.textStyles.body1,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = appEntry.packageName,
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = colors.onSurfaceVariantSummary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    TextButton(
                                        text = "屏蔽",
                                        minWidth = 0.dp,
                                        minHeight = 30.dp,
                                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        onClick = { store.blockPackage(appEntry.packageName) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            FooterHint("默认读取除 Eta 自身外的非常驻通知；加入屏蔽列表的应用通知会被直接跳过，不记录、不分流，也不会发给模型。")
        }

        // ---- 5. 通知分流记录流（紧急 / 稍后处理 / 忽略筛选徽章与快捷操作）----
        item(key = "stream_header") {
            SmallTitle("通知分流记录（${state.notices.size}）")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ChoiceChip(
                    text = "全部 (${state.notices.size})",
                    selected = filterTab == NoticeFilterTab.ALL,
                    onClick = { filterTab = NoticeFilterTab.ALL },
                )
                ChoiceChip(
                    text = "紧急 ($urgentCount)",
                    selected = filterTab == NoticeFilterTab.URGENT,
                    onClick = { filterTab = NoticeFilterTab.URGENT },
                )
                ChoiceChip(
                    text = "稍后处理 ($actionableCount)",
                    selected = filterTab == NoticeFilterTab.ACTIONABLE,
                    onClick = { filterTab = NoticeFilterTab.ACTIONABLE },
                )
                ChoiceChip(
                    text = "忽略 ($silentCount)",
                    selected = filterTab == NoticeFilterTab.SILENT,
                    onClick = { filterTab = NoticeFilterTab.SILENT },
                )
            }
        }

        if (filteredNotices.isEmpty()) {
            item(key = "stream_empty") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ListEmptyState(
                        title = if (state.notices.isEmpty()) "还没有收到分流通知" else "当前分类下暂无通知",
                        summary = if (state.notices.isEmpty()) {
                            if (state.enabled) "等待新通知到达后，这里会实时展示分流级别与判定理由。"
                            else "开启上方「启用主动感知」并授予通知使用权后生效。"
                        } else {
                            "切换上方筛选标签可查看其他级别的通知记录。"
                        },
                        icon = MiuixIcons.Symbol.Notifications,
                    )
                }
            }
        } else {
            items(filteredNotices.take(20), key = { it.id }) { notice ->
                val isExpanded = expandedNoticeId == notice.id
                val isBlocked = notice.packageName in state.blockedPackages
                NoticeStreamCard(
                    notice = notice,
                    appLabel = labelOf(notice.packageName),
                    timeText = timeFormat.format(Date(notice.atMs)),
                    expanded = isExpanded,
                    isBlocked = isBlocked,
                    onToggleExpand = {
                        expandedNoticeId = if (isExpanded) null else notice.id
                    },
                    onBlockApp = { store.blockPackage(notice.packageName) },
                )
            }
        }

        // ---- 6. 可折叠诊断信息区（默认折起，对齐 Mika Diagnostics）----
        item(key = "diagnostics") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(top = 4.dp, bottom = 12.dp),
            ) {
                BasicComponent(
                    title = "诊断",
                    summary = if (diagOpen) "点击收起运行态与计数详情" else "监听状态、锁屏门控与分流计数",
                    endActions = {
                        Icon(
                            painter = rememberSymbolPainter(
                                if (diagOpen) MiuixIcons.Symbol.CollapseList else MiuixIcons.Symbol.ExpandList,
                            ),
                            contentDescription = null,
                            tint = colors.onSurfaceVariantSummary,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        diagOpen = !diagOpen
                        if (diagOpen) refreshRuntimeStatus()
                    },
                )
                if (diagOpen) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    val listenerLabel = when {
                        serviceConnected -> "已连接"
                        !authorized -> "未授权"
                        else -> "已解绑"
                    }
                    BasicComponent(
                        title = "监听：$listenerLabel",
                        summary = "通知使用权：${if (authorized) "已授权" else "未授权"} · 服务绑定：${if (serviceConnected) "活跃" else "未连接"}",
                        endActions = {
                            TextButton(
                                text = "刷新",
                                minWidth = 0.dp,
                                minHeight = 30.dp,
                                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                onClick = { refreshRuntimeStatus() },
                            )
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent(
                        title = "锁屏隐私门控",
                        summary = "当前设备：${if (deviceLocked) "锁屏中" else "已解锁"} · 锁屏暂停开关：${if (state.pauseWhileLocked) "已开启" else "已关闭"}",
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent(
                        title = "分流与留存计数",
                        summary = "累计接收 ${state.receivedCount} · 锁屏跳过 ${state.skippedLockedCount} · 队列留存 ${state.notices.size}（紧急 $urgentCount / 稍后处理 $actionableCount / 忽略 $silentCount）",
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent(
                        title = "归纳与屏蔽计数",
                        summary = "话题 ${state.learnedTopics.size} · 联系人 ${state.observedContacts.size} · 屏蔽应用 ${state.blockedPackages.size}",
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ArrowPreference(
                        title = "打开系统通知使用权设置",
                        summary = "如监听长期显示「已解绑」，可在系统页重新开关 Eta",
                        onClick = { openNotificationListenerSettings(context) },
                    )
                }
            }
        }

        // ---- 7. 页尾透明隐私说明（对齐 Mika FooterNote）----
        item(key = "privacy_footers") {
            FooterHint("发给模型的：仅在你手动点击「提炼每日摘要」时，将最近最多 25 条已分流通知的标题与正文发送给当前主模型，用于生成 3–5 条中文要点。")
            FooterHint("存在这台手机上的：通知分流记录、提取出的简短话题、常联系来源名称与当日摘要均保存在本机应用私有目录中；通知内容一律按纯文字显示，不识别链接。")
            FooterHint("关掉开关：不再读取新通知，也不再入库。已经归纳出的话题、联系人和摘要仍会留着，如需删除请到「Eta 知道了什么」中遗忘。系统里的通知使用权需在系统设置中手动收回。")
        }
    }

    val backdrop = currentGlassOverlayBackdrop()

    GlassDialog(
        show = confirmEnable,
        backdrop = backdrop,
        title = "开启主动感知？",
        summary = "开启后，Eta 会在本地读取未屏蔽应用的非常驻通知，按紧急程度自动分流，并提取简短话题与常联系来源。\n\n锁屏隐私门控默认开启（锁屏期间自动跳过通知）。仅当你主动提炼每日摘要时才会调用当前主模型。关掉总开关即刻停止读取。",
        onDismissRequest = { confirmEnable = false },
    ) {
        DialogActions(
            confirmText = "开启",
            onCancel = { confirmEnable = false },
            onConfirm = {
                store.setEnabled(true)
                refreshRuntimeStatus()
                confirmEnable = false
            },
        )
    }

    GlassDialog(
        show = confirmDigestOn,
        backdrop = backdrop,
        title = "开启当日消息 AI 摘要？",
        summary = "开启后，你可以在本页或「Eta 知道了什么」中点击提炼，将今日已记录的通知交由当前主模型归纳为 3–5 条要点。",
        onDismissRequest = { confirmDigestOn = false },
    ) {
        DialogActions(
            confirmText = "开启",
            onCancel = { confirmDigestOn = false },
            onConfirm = {
                store.setDigestEnabled(true)
                confirmDigestOn = false
            },
        )
    }
}

@Composable
private fun StatusDot(color: Color) {
    Box(
        modifier = Modifier
            .padding(end = 10.dp)
            .size(10.dp)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
internal fun NoticeTierBadge(tier: NoticeTier) {
    val (label, tint) = when (tier) {
        NoticeTier.URGENT -> "紧急提醒" to StatusError
        NoticeTier.ACTIONABLE -> "稍后处理" to StatusWarning
        NoticeTier.SILENT -> "静默忽略" to StatusIdle
    }
    Text(
        text = label,
        style = MiuixTheme.textStyles.footnote1,
        fontWeight = FontWeight.Medium,
        color = tint,
        maxLines = 1,
        modifier = Modifier
            .squircleSurface(color = tint.copy(alpha = 0.14f), cornerRadius = 10.dp)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun NoticeStreamCard(
    notice: TriagedNotice,
    appLabel: String,
    timeText: String,
    expanded: Boolean,
    isBlocked: Boolean,
    onToggleExpand: () -> Unit,
    onBlockApp: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 10.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$appLabel · $timeText",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                NoticeTierBadge(tier = notice.tier)
            }

            Text(
                text = notice.title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (notice.body.isNotBlank()) {
                Text(
                    text = notice.body,
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onSurface,
                    maxLines = if (expanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = notice.reason,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = if (expanded) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                TextButton(
                    text = if (isBlocked) "已屏蔽" else "屏蔽此应用",
                    enabled = !isBlocked,
                    minWidth = 0.dp,
                    minHeight = 28.dp,
                    insideMargin = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    onClick = onBlockApp,
                )
            }

            if (expanded && notice.packageName != appLabel) {
                Text(
                    text = "包名：${notice.packageName}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = colors.onSurfaceVariantSummary,
                )
            }
        }
    }
}
