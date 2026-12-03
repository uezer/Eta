package io.github.mangi.eta.ui.screens.voice

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.voice.ondevice.VoicePackCatalog
import io.github.mangi.eta.voice.ondevice.VoicePackDownloadProgress
import io.github.mangi.eta.voice.ondevice.VoicePackEntry
import io.github.mangi.eta.voice.ondevice.VoicePackInstaller
import io.github.mangi.eta.voice.ondevice.VoicePackPreflight
import io.github.mangi.eta.voice.ondevice.VoicePackStage
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

private enum class VoicePackFilter(val label: String) { ALL("全部"), INSTALLED("已安装"), ZH("中文"), EN("英文") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoicePacksScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val installer = remember(context) { VoicePackInstaller.get(context) }
    val store = installer.store
    val installed by store.installed.collectAsState()
    val activePackId by store.activePackId.collectAsState()
    val mirrorEnabled by store.mirrorEnabled.collectAsState()
    val progressMap by installer.progress.collectAsState()
    val colors = MiuixTheme.colorScheme

    var filter by rememberSaveable { mutableStateOf(VoicePackFilter.ALL) }
    var pendingMetered by remember { mutableStateOf<Pair<VoicePackEntry, Long>?>(null) }
    var deletingPack by remember { mutableStateOf<VoicePackEntry?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var ttsReady by remember { mutableStateOf(false) }

    val tts = remember(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) { engine?.language = Locale.SIMPLIFIED_CHINESE; ttsReady = true }
        }
        engine
    }
    DisposableEffect(tts) { onDispose { runCatching { tts.stop(); tts.shutdown() } } }

    fun previewVoice(pack: VoicePackEntry) {
        if (!ttsReady) { notice = "系统试听引擎正在初始化，请稍后再试"; return }
        val isEn = pack.languages.any { it.startsWith("en", ignoreCase = true) }
        tts.language = if (isEn) Locale.US else Locale.SIMPLIFIED_CHINESE
        val sample = if (isEn) "Hello, this is Eta offline voice preview for ${pack.displayName}."
        else "你好，这是 Eta 离线语音包「${pack.displayName}」的试听效果。"
        tts.speak(sample, TextToSpeech.QUEUE_FLUSH, null, "preview-${pack.id}")
        notice = "正在试听：${pack.displayName}"
    }

    fun requestDownload(pack: VoicePackEntry) {
        notice = null
        when (val check = installer.preflight(pack)) {
            VoicePackPreflight.Ready -> installer.startDownload(pack)
            is VoicePackPreflight.ConfirmMetered -> pendingMetered = pack to check.bytes
            is VoicePackPreflight.NoSpace -> notice = "存储空间不足：需要约 ${formatMb(check.needed)}，当前剩余 ${formatMb(check.free)}。"
        }
    }

    val packs = remember(filter, installed) {
        VoicePackCatalog.packs.filter { pack ->
            when (filter) {
                VoicePackFilter.ALL -> true
                VoicePackFilter.INSTALLED -> pack.id in installed
                VoicePackFilter.ZH -> pack.languages.any { it.contains("zh", ignoreCase = true) }
                VoicePackFilter.EN -> pack.languages.any { it.contains("en", ignoreCase = true) }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_voice_packs),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (BuildConfig.DEBUG) {
                        IconButton(onClick = {
                            val first = VoicePackCatalog.packs.firstOrNull() ?: return@IconButton
                            store.installDebugLocalPack(first)
                            notice = "已安装 Debug 本地校验包：${first.displayName}"
                        }) { Icon(Icons.Rounded.AutoAwesome, contentDescription = "安装 Debug 校验包") }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("lead") { Text("下载到本机后即可离线识别与朗读，不经过云端语音服务。", fontSize = 13.sp, color = colors.onSurfaceVariantSummary) }
            item("mirror") {
                Card(Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = "使用镜像下载",
                        summary = "直连 GitHub 较慢时自动优先走国内加速镜像，失败后回退主源",
                        checked = mirrorEnabled,
                        onCheckedChange = { store.setMirrorEnabled(it) },
                    )
                }
            }
            if (!notice.isNullOrBlank()) {
                item("notice") { Text(notice.orEmpty(), fontSize = 12.sp, color = colors.primary) }
            }
            item("filters") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VoicePackFilter.entries.forEach { f ->
                        val active = f == filter
                        Box(
                            Modifier.clip(CircleShape).background(if (active) colors.primary else colors.surfaceContainer)
                                .clickable(role = Role.Tab) { filter = f }.padding(horizontal = 14.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = if (f == VoicePackFilter.INSTALLED) "${f.label} (${installed.size})" else f.label,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) colors.onPrimary else colors.onSurface,
                            )
                        }
                    }
                }
            }
            items(packs, key = { it.id }) { pack ->
                VoicePackCardItem(
                    pack = pack, isInstalled = pack.id in installed, isActive = activePackId == pack.id,
                    mirrorEnabled = mirrorEnabled, progress = progressMap[pack.id],
                    onDownload = { requestDownload(pack) }, onCancel = { installer.cancel(pack.id) },
                    onDelete = { deletingPack = pack }, onActivate = { store.setActive(pack.id) },
                    onPreview = { previewVoice(pack) },
                    onCopyUrl = {
                        val url = if (mirrorEnabled) pack.mirrorUrl else pack.downloadUrl
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("VoicePack URL", url))
                        notice = "已复制下载地址：${pack.displayName}"
                    },
                )
            }
        }
    }

    pendingMetered?.let { (pack, bytes) ->
        GlassDialog(show = true, backdrop = currentGlassOverlayBackdrop(), title = "正在使用移动网络", onDismissRequest = { pendingMetered = null }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("下载「${pack.displayName}」约需消耗 ${formatMb(bytes)} 流量，是否继续？", fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(text = "取消", onClick = { pendingMetered = null }, modifier = Modifier.weight(1f))
                    Button(onClick = { pendingMetered = null; installer.startDownload(pack) }, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.weight(1f)) { Text("继续下载") }
                }
            }
        }
    }
    deletingPack?.let { pack ->
        GlassDialog(show = true, backdrop = currentGlassOverlayBackdrop(), title = "删除离线语音包", onDismissRequest = { deletingPack = null }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("确定删除「${pack.displayName}」以释放存储空间？后续可随时重新下载。", fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(text = "取消", onClick = { deletingPack = null }, modifier = Modifier.weight(1f))
                    Button(onClick = { deletingPack = null; store.delete(pack.id); notice = "已删除：${pack.displayName}" }, modifier = Modifier.weight(1f)) { Text("删除") }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoicePackCardItem(
    pack: VoicePackEntry, isInstalled: Boolean, isActive: Boolean, mirrorEnabled: Boolean,
    progress: VoicePackDownloadProgress?, onDownload: () -> Unit, onCancel: () -> Unit,
    onDelete: () -> Unit, onActivate: () -> Unit, onPreview: () -> Unit, onCopyUrl: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val downloading = progress?.stage == VoicePackStage.DOWNLOADING || progress?.stage == VoicePackStage.VERIFYING
    val failed = progress?.stage == VoicePackStage.FAILED
    val statusLabel = when {
        progress?.stage == VoicePackStage.DOWNLOADING -> "正在下载 ${progress.fraction?.let { "${(it * 100).toInt()}%" } ?: "…"}（${formatMb(progress.downloadedBytes)} / ${formatMb(progress.totalBytes)}）"
        progress?.stage == VoicePackStage.VERIFYING -> "正在校验完整性（SHA-256）…"
        isInstalled && isActive -> "已安装 · 当前启用"
        isInstalled -> "已安装"
        else -> "未下载"
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(pack.displayName, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface, modifier = Modifier.weight(1f, fill = false))
                if (pack.recommended) {
                    Text("推荐", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = colors.primary,
                        modifier = Modifier.clip(CircleShape).background(colors.primary.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp))
                }
            }
            Text("${pack.kind.label} · ${pack.languages.joinToString("/")} · ${formatMb(pack.totalBytes)} · ${pack.license}", fontSize = 12.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.padding(top = 3.dp))
            Text(statusLabel, fontSize = 12.sp, color = if (isInstalled) Color(0xFF1B8A5A) else colors.onSurfaceVariantSummary, modifier = Modifier.padding(top = 8.dp))
            if (downloading && progress != null) {
                val frac = progress.fraction ?: 0.15f
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(colors.surfaceContainerHigh)) {
                    Box(Modifier.fillMaxWidth(frac.coerceIn(0.05f, 1f)).height(6.dp).clip(CircleShape).background(colors.primary))
                }
            }
            if (failed) {
                val hint = if (mirrorEnabled) "下载失败（${progress?.error ?: "网络异常"}），可重试或复制地址手动下载" else "下载失败，建议打开上方「使用镜像下载」后重试"
                Text(hint, fontSize = 12.sp, color = Color(0xFFD93829), modifier = Modifier.padding(top = 6.dp))
            }
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    downloading -> Button(onClick = onCancel) { Text("取消") }
                    isInstalled -> {
                        if (!isActive) Button(onClick = onActivate, colors = ButtonDefaults.buttonColorsPrimary()) { Text("设为默认") }
                        Button(onClick = onPreview) { Text("试听") }
                        Button(onClick = onDelete) { Text("删除") }
                        TextButton(text = "重新下载", onClick = onDownload)
                    }
                    else -> {
                        Button(onClick = onDownload, colors = ButtonDefaults.buttonColorsPrimary()) { Text("下载") }
                        Button(onClick = onPreview) { Text("试听") }
                        TextButton(text = "复制地址", onClick = onCopyUrl)
                    }
                }
            }
        }
    }
}

private fun formatMb(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 100) "${mb.toInt()} MB" else String.format(Locale.US, "%.1f MB", mb)
}
