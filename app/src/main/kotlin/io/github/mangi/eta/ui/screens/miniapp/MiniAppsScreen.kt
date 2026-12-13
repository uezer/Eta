/*
 * Phase 8 (H2) MiniAppsScreen, aligned 1:1 with Mika MiniAppsScreen.kt & MiniAppScaffold.kt:
 * - Top action GroupCard ("用 AI 创建小应用") + 4-column rounded icon grid with badges & long-press menu
 * - Rich empty state & Create Mini App sheet with template chips, icon color picker, and LLM progress indicator
 * - Full-screen WebView MiniAppRunnerScaffold with SQLite/KV/Feeds/Versions/Logs/AI Edit bindings
 */
package io.github.mangi.eta.ui.screens.miniapp

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import io.github.mangi.eta.miniapp.MiniAppLlmGenerator
import io.github.mangi.eta.miniapp.MiniAppRecord
import io.github.mangi.eta.miniapp.MiniAppStore
import io.github.mangi.eta.miniapp.MiniAppStoreRegistry
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.AiWriting
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Forward
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.MoreConnections
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Waiting
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val GRID_COLUMNS = 4

@Composable
fun MiniAppsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { MiniAppStoreRegistry.get(context) }
    val state by store.state.collectAsState()
    val colors = MiuixTheme.colorScheme
    val haptics = LocalHapticFeedback.current

    var openAppId by rememberSaveable { mutableStateOf<String?>(null) }
    var openInitialSheet by remember { mutableStateOf(MiniAppRunnerSheet.NONE) }

    var showCreateSheet by rememberSaveable { mutableStateOf(false) }
    var createName by rememberSaveable { mutableStateOf("") }
    var createPrompt by rememberSaveable { mutableStateOf("") }
    var createColorHex by rememberSaveable { mutableLongStateOf(MiniAppColorPalette.first()) }

    var menuAppId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteApp by remember { mutableStateOf<MiniAppRecord?>(null) }

    val openApp = openAppId?.let { id -> state.apps.find { it.id == id } }
    if (openApp != null) {
        BackHandler {
            openAppId = null
            openInitialSheet = MiniAppRunnerSheet.NONE
        }
        MiniAppRunnerScaffold(
            app = openApp,
            store = store,
            initialSheet = openInitialSheet,
            onBack = {
                openAppId = null
                openInitialSheet = MiniAppRunnerSheet.NONE
            },
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_mini_apps),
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
                        IconButton(onClick = { store.seedDemoApp() }) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Ai),
                                contentDescription = "添加演示小应用",
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(GRID_COLUMNS),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 顶部主动作卡片（对标 Mika GroupCard + ListRow）
            item(span = { GridItemSpan(GRID_COLUMNS) }) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { showCreateSheet = true }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(colors.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "用 AI 创建小应用",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "一句话生成单页工具，自带独立 SQLite、KV 与数据源",
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp,
                                color = colors.onSurfaceVariantSummary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                            contentDescription = null,
                            tint = colors.onSurfaceVariantSummary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (state.apps.isEmpty()) {
                item(span = { GridItemSpan(GRID_COLUMNS) }) {
                    MiniAppsEmptyState(
                        onPickTemplate = { template ->
                            createName = template.name
                            createPrompt = template.prompt
                            createColorHex = template.colorHex
                            showCreateSheet = true
                        },
                    )
                }
            } else {
                item(span = { GridItemSpan(GRID_COLUMNS) }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "全部小应用 (${state.apps.size})",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurfaceVariantSummary,
                        )
                        Text(
                            text = "长按图标可管理",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary,
                        )
                    }
                }

                items(state.apps, key = { it.id }) { app ->
                    MiniAppGridTile(
                        app = app,
                        onClick = {
                            openInitialSheet = MiniAppRunnerSheet.NONE
                            openAppId = app.id
                        },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuAppId = app.id
                        },
                    )
                }
            }
        }
    }

    if (showCreateSheet) {
        MiniAppCreateSheet(
            name = createName,
            prompt = createPrompt,
            colorHex = createColorHex,
            store = store,
            onNameChange = { createName = it },
            onPromptChange = { createPrompt = it },
            onColorChange = { createColorHex = it },
            onCreated = { created ->
                createName = ""
                createPrompt = ""
                createColorHex = MiniAppColorPalette.first()
                showCreateSheet = false
                openInitialSheet = MiniAppRunnerSheet.NONE
                openAppId = created.id
            },
            onDismiss = { showCreateSheet = false },
        )
    }

    val menuApp = menuAppId?.let { id -> state.apps.find { it.id == id } }
    if (menuApp != null) {
        MiniAppTileActionSheet(
            app = menuApp,
            onOpen = {
                menuAppId = null
                openInitialSheet = MiniAppRunnerSheet.NONE
                openAppId = menuApp.id
            },
            onAiEdit = {
                menuAppId = null
                openInitialSheet = MiniAppRunnerSheet.AI_EDIT
                openAppId = menuApp.id
            },
            onFeeds = {
                menuAppId = null
                openInitialSheet = MiniAppRunnerSheet.FEEDS
                openAppId = menuApp.id
            },
            onVersions = {
                menuAppId = null
                openInitialSheet = MiniAppRunnerSheet.VERSIONS
                openAppId = menuApp.id
            },
            onDelete = {
                menuAppId = null
                pendingDeleteApp = menuApp
            },
            onDismiss = { menuAppId = null },
        )
    }

    pendingDeleteApp?.let { target ->
        MiniAppConfirmDialog(
            title = "删除「${target.name}」？",
            message = "删除后将移除该小应用的所有版本与 KV 记录，此操作不可撤销。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                store.deleteApp(target.id)
                pendingDeleteApp = null
                Toast.makeText(context, "已删除「${target.name}」", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { pendingDeleteApp = null },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MiniAppGridTile(
    app: MiniAppRecord,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                role = Role.Button,
                onClickLabel = app.name,
                onClick = onClick,
                onLongClickLabel = "管理 ${app.name}",
                onLongClick = onLongClick,
            )
            .padding(vertical = 8.dp, horizontal = 2.dp),
    ) {
        MiniAppIcon(
            letter = app.iconText,
            colorHex = app.colorHex,
            size = MiniAppIconSize,
            badgeText = if (app.activeVersion > 1) "v${app.activeVersion}" else null,
            showFeedDot = app.feeds.isNotEmpty(),
        )
        Text(
            text = app.name,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun MiniAppsEmptyState(
    onPickTemplate: (MiniAppTemplate) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(colors.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.GridView),
                contentDescription = null,
                tint = colors.onSurfaceVariantSummary,
                modifier = Modifier.size(26.dp),
            )
        }
        Text(
            text = "还没有小应用",
            fontSize = 15.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
        )
        Text(
            text = "点击上方「用 AI 创建小应用」，或直接从下方模板快速开始。",
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            color = colors.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MiniAppTemplates.forEach { tpl ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceContainerHigh)
                        .clickable(role = Role.Button) { onPickTemplate(tpl) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(tpl.colorHex)),
                    )
                    Text(
                        text = tpl.name,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniAppCreateSheet(
    name: String,
    prompt: String,
    colorHex: Long,
    store: MiniAppStore,
    onNameChange: (String) -> Unit,
    onPromptChange: (String) -> Unit,
    onColorChange: (Long) -> Unit,
    onCreated: (MiniAppRecord) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme
    var creating by remember { mutableStateOf(false) }

    MiniAppBottomSheet(
        title = "用 AI 创建小应用",
        subtitle = "选择模板或自由描述，由 Eta 自动生成单页应用",
        onDismiss = { if (!creating) onDismiss() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 实时图标预览
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceContainerHigh)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MiniAppIcon(
                    letter = name.trim().take(1).ifEmpty { "应" },
                    colorHex = colorHex,
                    size = 42.dp,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = name.trim().ifEmpty { "新小应用" },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = prompt.trim().ifEmpty { "自带独立 SQLite、KV 存储与数据源能力" },
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 模板快捷芯片
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "模板快捷填入",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurfaceVariantSummary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MiniAppTemplates.forEach { tpl ->
                        val selected = name.trim() == tpl.name
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) colors.primaryContainer else colors.surfaceContainerHigh)
                                .clickable(enabled = !creating, role = Role.Button) {
                                    onNameChange(tpl.name)
                                    onPromptChange(tpl.prompt)
                                    onColorChange(tpl.colorHex)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(tpl.colorHex)),
                            )
                            Text(
                                text = tpl.name,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                color = if (selected) colors.primary else colors.onSurface,
                            )
                        }
                    }
                }
            }

            // 图标配色选择
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniAppColorPalette.forEach { hex ->
                    val active = hex == colorHex
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                width = if (active) 2.dp else 0.dp,
                                color = if (active) colors.onSurface else Color.Transparent,
                                shape = CircleShape,
                            )
                            .clickable(enabled = !creating, role = Role.RadioButton) {
                                onColorChange(hex)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (active) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            TextField(
                value = name,
                onValueChange = { if (!creating) onNameChange(it) },
                label = "应用名称（如：喝水打卡、汇率换算）",
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = prompt,
                onValueChange = { if (!creating) onPromptChange(it) },
                label = "描述你想要的功能、界面风格与交互…",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 88.dp, max = 160.dp),
            )

            // LLM 生成进度态
            if (creating) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.primaryContainer.copy(alpha = 0.55f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    InfiniteProgressIndicator(size = 18.dp)
                    Text(
                        text = "Eta 正在生成 HTML 界面、样式与交互逻辑…",
                        fontSize = 12.5.sp,
                        color = colors.onSurface,
                    )
                }
            }

            Button(
                onClick = {
                    val cleanName = name.trim()
                    val cleanPrompt = prompt.trim()
                    if (cleanName.isEmpty() || creating) return@Button
                    creating = true
                    scope.launch {
                        val html = MiniAppLlmGenerator.generateHtml(cleanName, cleanPrompt)
                        val created = store.createApp(cleanName, cleanPrompt, html, colorHex)
                        creating = false
                        onCreated(created)
                    }
                },
                enabled = name.isNotBlank() && !creating,
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (creating) "AI 正在生成…" else "生成并打开")
            }
        }
    }
}

@Composable
private fun MiniAppTileActionSheet(
    app: MiniAppRecord,
    onOpen: () -> Unit,
    onAiEdit: () -> Unit,
    onFeeds: () -> Unit,
    onVersions: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    MiniAppBottomSheet(
        title = app.name,
        subtitle = "第 ${app.activeVersion} 版 · ${app.feeds.size} 个数据源 · ${app.kv.size} 条 KV",
        onDismiss = onDismiss,
    ) {
        // 顶部摘要卡片（对标 Mika MiniAppCardView）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceContainerHigh)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MiniAppIcon(
                letter = app.iconText,
                colorHex = app.colorHex,
                size = MiniAppCardIconSize,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = app.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = app.description.ifBlank { "Eta 小应用" },
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        TileActionRow(
            icon = MiuixIcons.Symbol.Forward,
            label = "打开小应用",
            onClick = onOpen,
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.dividerLine)
        TileActionRow(
            icon = MiuixIcons.Symbol.AiWriting,
            label = "AI 迭代修改",
            onClick = onAiEdit,
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.dividerLine)
        TileActionRow(
            icon = MiuixIcons.Symbol.MoreConnections,
            label = "管理数据来源",
            trailing = if (app.feeds.isNotEmpty()) "${app.feeds.size}" else null,
            onClick = onFeeds,
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.dividerLine)
        TileActionRow(
            icon = MiuixIcons.Symbol.Waiting,
            label = "版本历史与回滚",
            trailing = "v${app.activeVersion}",
            onClick = onVersions,
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = colors.dividerLine)
        TileActionRow(
            icon = MiuixIcons.Symbol.Delete,
            label = "删除小应用",
            destructive = true,
            onClick = onDelete,
        )
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun TileActionRow(
    icon: VariableSymbol,
    label: String,
    trailing: String? = null,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val tint = if (destructive) colors.error else colors.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = rememberSymbolPainter(icon),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            fontSize = 15.sp,
            color = tint,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                fontSize = 13.sp,
                color = colors.onSurfaceVariantSummary,
            )
        }
    }
}
