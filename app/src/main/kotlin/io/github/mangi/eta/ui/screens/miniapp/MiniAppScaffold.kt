/*
 * Phase 8 (H2) Mini Apps full-screen WebView runner scaffold, overflow menu,
 * reusable bottom sheet, confirm dialog, AI iterative editor, and HTML source editor.
 * Aligned 1:1 with Mika MiniAppScaffold.kt using Miuix KMP (zero Material3).
 */
package io.github.mangi.eta.ui.screens.miniapp

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.mangi.eta.miniapp.AndroidMiniAppSqlDb
import io.github.mangi.eta.miniapp.MiniAppLlmGenerator
import io.github.mangi.eta.miniapp.MiniAppRecord
import io.github.mangi.eta.miniapp.MiniAppStore
import kotlinx.coroutines.launch
import org.json.JSONArray
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AiWriting
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.MemoryFunction
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.MoreConnections
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Waiting
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class MiniAppRunnerSheet { NONE, FEEDS, VERSIONS, LOGS, AI_EDIT, SOURCE }

/** 小应用顶栏更多菜单的一项（对标 Mika MiniAppMenuItem）。 */
internal data class MiniAppMenuItem(
    val label: String,
    val icon: VariableSymbol,
    val trailing: String? = null,
    val destructive: Boolean = false,
    val dividerBefore: Boolean = false,
    val onClick: () -> Unit,
)

private val AiEditSuggestions = listOf(
    "优化配色与移动端排版",
    "增加清空/重置按钮",
    "顶部增加统计摘要卡片",
    "自动适配深色模式",
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun MiniAppRunnerScaffold(
    app: MiniAppRecord,
    store: MiniAppStore,
    initialSheet: MiniAppRunnerSheet = MiniAppRunnerSheet.NONE,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val sqlDb = remember(app.id) { AndroidMiniAppSqlDb(store.sqlDbFile(app.id)) }
    DisposableEffect(sqlDb) { onDispose { sqlDb.close() } }

    var sheet by remember(app.id, initialSheet) { mutableStateOf(initialSheet) }
    var confirmDelete by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val jsBridge = remember(app.id, sqlDb) {
        object {
            @JavascriptInterface
            fun getKv(key: String): String =
                store.state.value.apps.find { it.id == app.id }?.kv?.get(key).orEmpty()

            @JavascriptInterface
            fun setKv(key: String, value: String) = store.setKv(app.id, key, value)

            @JavascriptInterface
            fun deleteKv(key: String) = store.deleteKv(app.id, key)

            @JavascriptInterface
            fun sqlExec(sql: String): String = sqlDb.exec(sql)

            @JavascriptInterface
            fun sqlQuery(sql: String): String = sqlDb.queryJson(sql)

            @JavascriptInterface
            fun appendLog(line: String) = store.appendLog(app.id, line)

            @JavascriptInterface
            fun getLogsJson(): String =
                JSONArray(store.state.value.apps.find { it.id == app.id }?.logs.orEmpty()).toString()
        }
    }

    val menuItems = listOf(
        MiniAppMenuItem(
            label = "数据来源",
            icon = MiuixIcons.Symbol.MoreConnections,
            trailing = if (app.feeds.isNotEmpty()) "${app.feeds.size}" else null,
            onClick = { sheet = MiniAppRunnerSheet.FEEDS },
        ),
        MiniAppMenuItem(
            label = "版本历史",
            icon = MiuixIcons.Symbol.Waiting,
            trailing = "v${app.activeVersion}",
            onClick = { sheet = MiniAppRunnerSheet.VERSIONS },
        ),
        MiniAppMenuItem(
            label = "日志与数据",
            icon = MiuixIcons.Symbol.MemoryFunction,
            trailing = if (app.logs.isNotEmpty()) "${app.logs.size}" else null,
            onClick = { sheet = MiniAppRunnerSheet.LOGS },
        ),
        MiniAppMenuItem(
            label = "AI 迭代修改",
            icon = MiuixIcons.Symbol.AiWriting,
            onClick = { sheet = MiniAppRunnerSheet.AI_EDIT },
        ),
        MiniAppMenuItem(
            label = "HTML 源码",
            icon = MiuixIcons.Symbol.Document,
            onClick = { sheet = MiniAppRunnerSheet.SOURCE },
        ),
        MiniAppMenuItem(
            label = "刷新页面",
            icon = MiuixIcons.Symbol.Refresh,
            onClick = {
                webViewRef?.reload()
                Toast.makeText(context, "已刷新", Toast.LENGTH_SHORT).show()
            },
        ),
        MiniAppMenuItem(
            label = "删除小应用",
            icon = MiuixIcons.Symbol.Delete,
            destructive = true,
            dividerBefore = true,
            onClick = { confirmDelete = true },
        ),
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = "${app.name} · v${app.activeVersion}",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                            contentDescription = "返回",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { sheet = MiniAppRunnerSheet.AI_EDIT }) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.AiWriting),
                            contentDescription = "AI 迭代修改",
                        )
                    }
                    IconButton(onClick = { sheet = MiniAppRunnerSheet.FEEDS }) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.MoreConnections),
                            contentDescription = "数据来源",
                        )
                    }
                    MiniAppOverflowMenu(items = menuItems)
                },
            )
        },
    ) { padding ->
        val html = app.currentHtml()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        addJavascriptInterface(jsBridge, "EtaMiniApp")
                        loadDataWithBaseURL("https://eta.miniapp/${app.id}/", html, "text/html", "UTF-8", null)
                        tag = html.hashCode()
                        webViewRef = this
                    }
                },
                update = { wv ->
                    val hash = html.hashCode()
                    if (wv.tag != hash) {
                        wv.tag = hash
                        wv.loadDataWithBaseURL("https://eta.miniapp/${app.id}/", html, "text/html", "UTF-8", null)
                    }
                },
            )
        }
    }

    when (sheet) {
        MiniAppRunnerSheet.FEEDS -> MiniAppFeedsSheet(
            app = app,
            store = store,
            onDismiss = { sheet = MiniAppRunnerSheet.NONE },
        )

        MiniAppRunnerSheet.VERSIONS -> MiniAppVersionsSheet(
            app = app,
            store = store,
            onDismiss = { sheet = MiniAppRunnerSheet.NONE },
        )

        MiniAppRunnerSheet.LOGS -> MiniAppLogSheet(
            app = app,
            store = store,
            sqlDb = sqlDb,
            onReloadWebView = { webViewRef?.reload() },
            onDismiss = { sheet = MiniAppRunnerSheet.NONE },
        )

        MiniAppRunnerSheet.AI_EDIT -> MiniAppAiEditSheet(
            app = app,
            store = store,
            onDismiss = { sheet = MiniAppRunnerSheet.NONE },
        )

        MiniAppRunnerSheet.SOURCE -> MiniAppSourceSheet(
            app = app,
            store = store,
            onDismiss = { sheet = MiniAppRunnerSheet.NONE },
        )

        MiniAppRunnerSheet.NONE -> Unit
    }

    if (confirmDelete) {
        MiniAppConfirmDialog(
            title = "删除「${app.name}」？",
            message = "删除后将移除该小应用的所有版本与 KV 记录，此操作不可撤销。",
            confirmLabel = "删除",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                sheet = MiniAppRunnerSheet.NONE
                store.deleteApp(app.id)
                Toast.makeText(context, "已删除「${app.name}」", Toast.LENGTH_SHORT).show()
                onBack()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun MiniAppOverflowMenu(items: List<MiniAppMenuItem>) {
    val colors = MiuixTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                contentDescription = "更多",
            )
        }

        if (expanded) {
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(x = -12, y = 124),
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true),
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 188.dp, max = 236.dp)
                        .shadow(10.dp, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .border(0.5.dp, colors.dividerLine, RoundedCornerShape(16.dp))
                        .padding(vertical = 6.dp),
                ) {
                    items.forEach { item ->
                        if (item.dividerBefore) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                color = colors.dividerLine,
                            )
                        }
                        val tint = if (item.destructive) colors.error else colors.onSurface
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) {
                                    expanded = false
                                    item.onClick()
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(item.icon),
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(19.dp),
                            )
                            Text(
                                text = item.label,
                                fontSize = 14.5.sp,
                                color = tint,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!item.trailing.isNullOrBlank()) {
                                Text(
                                    text = item.trailing,
                                    fontSize = 12.sp,
                                    color = colors.onSurfaceVariantSummary,
                                    maxLines = 1,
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
private fun MiniAppAiEditSheet(
    app: MiniAppRecord,
    store: MiniAppStore,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme

    var instruction by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }

    MiniAppBottomSheet(
        title = "AI 迭代修改",
        subtitle = "基于第 ${app.activeVersion} 版生成新版本，随时可在版本历史中回滚",
        onDismiss = { if (!working) onDismiss() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AiEditSuggestions.forEach { preset ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surfaceContainerHigh)
                            .clickable(enabled = !working, role = Role.Button) {
                                instruction = if (instruction.isBlank()) preset else "$instruction；$preset"
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = preset,
                            fontSize = 12.sp,
                            color = colors.onSurface,
                        )
                    }
                }
            }

            TextField(
                value = instruction,
                onValueChange = { if (!working) instruction = it },
                label = "告诉 Eta 想怎么改（如：增加筛选、调整布局）…",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp, max = 180.dp),
            )

            if (working) {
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
                        text = "Eta 正在结合现有代码生成新版本…",
                        fontSize = 12.5.sp,
                        color = colors.onSurface,
                    )
                }
            }

            Button(
                onClick = {
                    val clean = instruction.trim()
                    if (clean.isEmpty() || working) return@Button
                    working = true
                    scope.launch {
                        val combinedPrompt = buildString {
                            append("请基于以下现有小应用 HTML 进行修改，保持原有 KV/SQLite 数据键兼容，仅输出修改后的完整单文件 HTML。\n")
                            append("修改要求：").append(clean).append("\n")
                            append("现有代码：\n").append(app.currentHtml().take(6000))
                        }
                        val nextHtml = MiniAppLlmGenerator.generateHtml(app.name, combinedPrompt)
                        store.publishVersion(app.id, nextHtml, "AI 修改：${clean.take(28)}")
                        working = false
                        Toast.makeText(context, "已发布新版本", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                },
                enabled = instruction.isNotBlank() && !working,
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (working) "正在迭代生成…" else "生成新版本并应用")
            }
        }
    }
}

@Composable
private fun MiniAppSourceSheet(
    app: MiniAppRecord,
    store: MiniAppStore,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var sourceDraft by remember(app.id, app.activeVersion) { mutableStateOf(app.currentHtml()) }

    MiniAppBottomSheet(
        title = "HTML 源码编辑",
        subtitle = "第 ${app.activeVersion} 版 · ${sourceDraft.length} 字符",
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextField(
                value = sourceDraft,
                onValueChange = { sourceDraft = it },
                label = "单文件 HTML + CSS + JS",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 340.dp),
            )
            Button(
                onClick = {
                    store.publishVersion(app.id, sourceDraft, "手动编辑发布")
                    Toast.makeText(context, "已发布新版本并刷新", Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
                enabled = sourceDraft.isNotBlank(),
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("发布新版本并刷新")
            }
        }
    }
}

/**
 * 统一底部面板（对标 Mika MiniAppSheet）：
 * 顶部拖拽指示条 + 固定标题栏 + 下方可滚动内容区 + 底部导航栏与输入法安全区。
 */
@Composable
internal fun MiniAppBottomSheet(
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val scrimInteraction = remember { MutableInteractionSource() }
    val sheetInteraction = remember { MutableInteractionSource() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f))
                .clickable(
                    interactionSource = scrimInteraction,
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 620.dp)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(colors.surface)
                    .clickable(
                        interactionSource = sheetInteraction,
                        indication = null,
                        onClick = {},
                    )
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = 8.dp),
            ) {
                // 拖拽指示条
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(colors.dividerLine),
                    )
                }

                // 固定标题栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = title,
                            fontSize = 17.sp,
                            lineHeight = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = colors.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                            contentDescription = "关闭",
                            tint = colors.onSurfaceVariantSummary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                HorizontalDivider(color = colors.dividerLine)

                // 可滚动内容区
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    content = content,
                )
            }
        }
    }
}

/** 统一二次确认弹窗（删除等破坏性操作使用）。 */
@Composable
internal fun MiniAppConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
                Text(
                    text = message,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                    color = colors.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    if (destructive) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.error)
                                .clickable(role = Role.Button, onClick = onConfirm)
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = confirmLabel,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onError,
                            )
                        }
                    } else {
                        TextButton(
                            text = confirmLabel,
                            onClick = onConfirm,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/** 面板内空态说明（对标 Mika EmptyNote）。 */
@Composable
internal fun MiniAppEmptyNote(text: String) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = text,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = colors.onSurfaceVariantSummary,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
    )
}

/** 面板底部补充说明（对标 Mika FooterNote）。 */
@Composable
internal fun MiniAppFooterNote(text: String) {
    val colors = MiuixTheme.colorScheme
    Text(
        text = text,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = colors.onSurfaceVariantSummary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}
