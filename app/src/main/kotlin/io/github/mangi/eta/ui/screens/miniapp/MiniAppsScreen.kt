package io.github.mangi.eta.ui.screens.miniapp

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import io.github.mangi.eta.miniapp.AndroidMiniAppSqlDb
import io.github.mangi.eta.miniapp.MiniAppLlmGenerator
import io.github.mangi.eta.miniapp.MiniAppRecord
import io.github.mangi.eta.miniapp.MiniAppStore
import io.github.mangi.eta.miniapp.MiniAppStoreRegistry
import io.github.mangi.eta.miniapp.MiniAppWebpageFetcher
import kotlinx.coroutines.launch
import org.json.JSONArray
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
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class MiniAppSheet { NONE, CREATE, FEEDS, VERSIONS, DATA, SOURCE }

@Composable
fun MiniAppsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { MiniAppStoreRegistry.get(context) }
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme
    var openAppId by rememberSaveable { mutableStateOf<String?>(null) }
    var activeSheet by rememberSaveable { mutableStateOf(MiniAppSheet.NONE) }
    var createName by rememberSaveable { mutableStateOf("") }
    var createPrompt by rememberSaveable { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }

    val openApp = openAppId?.let { id -> state.apps.find { it.id == id } }
    if (openApp != null) {
        BackHandler { openAppId = null }
        MiniAppRunnerScaffold(openApp, store) { openAppId = null }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_mini_apps),
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back)) } },
                actions = { if (BuildConfig.DEBUG) IconButton(onClick = { store.seedDemoApp() }) { Icon(Icons.Rounded.AutoAwesome, contentDescription = "添加演示小应用") } },
            )
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(4) }) {
                Card(Modifier.fillMaxWidth()) { ArrowPreference(title = "用 AI 创建小应用", summary = "一句话生成可运行单页工具，自带独立 SQLite、KV 与数据源", onClick = { activeSheet = MiniAppSheet.CREATE }) }
            }
            if (state.apps.isEmpty()) {
                item(span = { GridItemSpan(4) }) { Text("还没有小应用。点击上方「用 AI 创建小应用」开始制作。", fontSize = 13.sp, color = colors.onSurfaceVariantSummary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp)) }
            } else {
                items(state.apps, key = { it.id }) { app ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable { openAppId = app.id }.padding(vertical = 6.dp, horizontal = 4.dp)) {
                        Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(Color(app.colorHex)), contentAlignment = Alignment.Center) {
                            Text(app.iconText, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(app.name, fontSize = 12.sp, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }

    if (activeSheet == MiniAppSheet.CREATE) {
        MikaBottomSheet(onDismiss = { activeSheet = MiniAppSheet.NONE }) {
            Text("用 AI 创建小应用", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            TextField(value = createName, onValueChange = { createName = it }, label = "应用名称（如：喝水打卡）", modifier = Modifier.fillMaxWidth())
            TextField(value = createPrompt, onValueChange = { createPrompt = it }, label = "描述你想要的功能和界面…", modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    if (createName.isBlank() || creating) return@Button
                    creating = true
                    scope.launch {
                        val html = MiniAppLlmGenerator.generateHtml(createName.trim(), createPrompt.trim())
                        val created = store.createApp(createName.trim(), createPrompt.trim(), html)
                        creating = false; createName = ""; createPrompt = ""; activeSheet = MiniAppSheet.NONE; openAppId = created.id
                    }
                },
                enabled = createName.isNotBlank() && !creating, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.fillMaxWidth(),
            ) { Text(if (creating) "AI 正在生成…" else "生成并打开") }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MiniAppRunnerScaffold(app: MiniAppRecord, store: MiniAppStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme
    val sqlDb = remember(app.id) { AndroidMiniAppSqlDb(store.sqlDbFile(app.id)) }
    DisposableEffect(sqlDb) { onDispose { sqlDb.close() } }
    var sheet by remember { mutableStateOf(MiniAppSheet.NONE) }
    var feedTarget by remember { mutableStateOf("") }
    var feedKind by remember { mutableStateOf("webpage") }
    var sourceDraft by remember(app.id, app.activeVersion) { mutableStateOf(app.currentHtml()) }
    var sqlInput by remember { mutableStateOf("SELECT sqlite_version();") }
    var sqlOutput by remember { mutableStateOf("") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val jsBridge = remember(app.id, sqlDb) {
        object {
            @JavascriptInterface fun getKv(key: String): String = store.state.value.apps.find { it.id == app.id }?.kv?.get(key).orEmpty()
            @JavascriptInterface fun setKv(key: String, value: String) = store.setKv(app.id, key, value)
            @JavascriptInterface fun deleteKv(key: String) = store.deleteKv(app.id, key)
            @JavascriptInterface fun sqlExec(sql: String): String = sqlDb.exec(sql)
            @JavascriptInterface fun sqlQuery(sql: String): String = sqlDb.queryJson(sql)
            @JavascriptInterface fun appendLog(line: String) = store.appendLog(app.id, line)
            @JavascriptInterface fun getLogsJson(): String = JSONArray(store.state.value.apps.find { it.id == app.id }?.logs.orEmpty()).toString()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = "${app.name} · v${app.activeVersion}",
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回") } },
                actions = {
                    IconButton(onClick = { sheet = MiniAppSheet.FEEDS }) { Icon(Icons.Rounded.RssFeed, contentDescription = "数据源") }
                    IconButton(onClick = { sheet = MiniAppSheet.VERSIONS }) { Icon(Icons.Rounded.History, contentDescription = "版本与回滚") }
                    IconButton(onClick = { sheet = MiniAppSheet.DATA }) { Icon(Icons.Rounded.Storage, contentDescription = "数据与日志") }
                    IconButton(onClick = { sheet = MiniAppSheet.SOURCE }) { Icon(Icons.Rounded.Code, contentDescription = "源码") }
                },
            )
        },
    ) { padding ->
        val html = app.currentHtml()
        AndroidView(
            modifier = Modifier.fillMaxSize().padding(padding),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true; settings.domStorageEnabled = true
                    addJavascriptInterface(jsBridge, "EtaMiniApp")
                    loadDataWithBaseURL("https://eta.miniapp/${app.id}/", html, "text/html", "UTF-8", null)
                    tag = html.hashCode(); webViewRef = this
                }
            },
            update = { wv -> val h = html.hashCode(); if (wv.tag != h) { wv.tag = h; wv.loadDataWithBaseURL("https://eta.miniapp/${app.id}/", html, "text/html", "UTF-8", null) } },
        )
    }

    when (sheet) {
        MiniAppSheet.FEEDS -> MikaBottomSheet(onDismiss = { sheet = MiniAppSheet.NONE }) {
            Text("数据源 Feeds", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(text = if (feedKind == "webpage") "[网页抓取]" else "网页抓取", onClick = { feedKind = "webpage" })
                TextButton(text = if (feedKind == "notification") "[通知路由]" else "通知路由", onClick = { feedKind = "notification" })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextField(value = feedTarget, onValueChange = { feedTarget = it }, label = if (feedKind == "webpage") "输入网页 URL…" else "包名关键词或 *", modifier = Modifier.weight(1f))
                Button(onClick = { store.addFeed(app.id, feedKind, feedTarget); feedTarget = "" }) { Text("添加") }
            }
            app.feeds.forEach { feed ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${feed.kind}: ${feed.target}", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        if (feed.lastPayload.isNotBlank()) Text(feed.lastPayload.take(80), fontSize = 11.sp, color = colors.onSurfaceVariantSummary, maxLines = 2)
                    }
                    if (feed.kind == "webpage") TextButton(text = "立即拉取", onClick = { scope.launch { val t = MiniAppWebpageFetcher.fetch(feed.target).getOrElse { "失败：${it.message}" }; store.recordFeedPayload(app.id, feed.id, t) } })
                }
            }
        }
        MiniAppSheet.VERSIONS -> MikaBottomSheet(onDismiss = { sheet = MiniAppSheet.NONE }) {
            Text("版本历史与回滚", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            app.versions.asReversed().forEach { v ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("v${v.version} · ${v.note}" + if (v.version == app.activeVersion) "（当前）" else "", fontSize = 13.sp)
                    if (v.version != app.activeVersion) TextButton(text = "回滚", onClick = { store.rollbackVersion(app.id, v.version) })
                }
            }
            TextButton(text = "删除这个小应用", onClick = { sheet = MiniAppSheet.NONE; store.deleteApp(app.id); onBack() })
        }
        MiniAppSheet.DATA -> MikaBottomSheet(onDismiss = { sheet = MiniAppSheet.NONE }) {
            Text("独立 SQLite / KV / 日志", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextField(value = sqlInput, onValueChange = { sqlInput = it }, label = "SQL 查询", modifier = Modifier.weight(1f))
                Button(onClick = { sqlOutput = sqlDb.queryJson(sqlInput) }) { Text("执行") }
            }
            if (sqlOutput.isNotBlank()) Text(sqlOutput.take(300), fontSize = 11.sp, color = colors.onSurfaceVariantSummary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("KV 条目 (${app.kv.size})", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                if (app.kvUndoStack.isNotEmpty()) TextButton(text = "撤销上次 KV 变更", onClick = { store.undoLastKv(app.id); webViewRef?.reload() })
            }
            app.kv.entries.take(8).forEach { (k, v) -> Text("$k = $v", fontSize = 12.sp, color = colors.onSurfaceVariantSummary) }
            Text("运行日志 (${app.logs.size})", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            app.logs.takeLast(8).forEach { Text("• $it", fontSize = 11.sp, color = colors.onSurfaceVariantSummary) }
        }
        MiniAppSheet.SOURCE -> MikaBottomSheet(onDismiss = { sheet = MiniAppSheet.NONE }) {
            Text("HTML 源码热编辑", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            TextField(value = sourceDraft, onValueChange = { sourceDraft = it }, label = "单文件 HTML + JS", modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 300.dp))
            Button(onClick = { store.publishVersion(app.id, sourceDraft, "手动编辑发布"); sheet = MiniAppSheet.NONE }, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.fillMaxWidth()) { Text("发布新版本并刷新") }
        }
        else -> Unit
    }
}

@Composable
private fun MikaBottomSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().clickable(onClick = onDismiss), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 560.dp).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(colors.surface).clickable(enabled = false, onClick = {}).verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { content() }
        }
    }
}
