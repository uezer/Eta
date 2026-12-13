/*
 * Phase 6 (C2) Offline Voice Packs screen, aligned 1:1 with Mika VoicePacksSection.kt
 * and Eta Miuix KMP design language:
 * - ScaffoldPage chrome with foreground LifecycleResumeEffect refresh
 * - Grouped cards: Download & Network Preflight settings / Offline STT packs / Offline TTS packs
 * - Category filter pills with empty-state fallback & recommended-first ordering
 * - Per-pack row: title + recommended pill + status badge, localized language/size/license meta,
 *   real-time progress bar (determinate + indeterminate verifying animation) with % / speed / inline cancel,
 *   mirror-aware error hint & one-tap enable-mirror-and-retry, TTS preview with live wave indicator,
 *   one-tap set-as-default activation, and GlassDialog confirmations for metered network & delete
 */
package io.github.mangi.eta.ui.screens.voice

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.format.Formatter
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.components.StatusWarning
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.voice.ondevice.VoicePackCatalog
import io.github.mangi.eta.voice.ondevice.VoicePackDownloadProgress
import io.github.mangi.eta.voice.ondevice.VoicePackEntry
import io.github.mangi.eta.voice.ondevice.VoicePackInstaller
import io.github.mangi.eta.voice.ondevice.VoicePackKind
import io.github.mangi.eta.voice.ondevice.VoicePackPreflight
import io.github.mangi.eta.voice.ondevice.VoicePackStage
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Error2
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Wlan
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

private enum class VoicePackFilter(val label: String) {
    ALL("全部"),
    INSTALLED("已安装"),
    ZH("中文"),
    EN("英文"),
}

private data class VoicePackNotice(
    val message: String,
    val isError: Boolean = false,
)

private enum class PackActionStyle {
    PRIMARY,
    TONAL,
    DESTRUCTIVE,
    GHOST,
}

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
    var retainedMetered by remember { mutableStateOf<Pair<VoicePackEntry, Long>?>(null) }
    pendingMetered?.let { retainedMetered = it }

    var deletingPack by remember { mutableStateOf<VoicePackEntry?>(null) }
    var retainedDeleting by remember { mutableStateOf<VoicePackEntry?>(null) }
    deletingPack?.let { retainedDeleting = it }

    var notice by remember { mutableStateOf<VoicePackNotice?>(null) }
    var playingPackId by remember { mutableStateOf<String?>(null) }
    var ttsReady by remember { mutableStateOf(false) }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val tts = remember(context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale.SIMPLIFIED_CHINESE
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        val id = utteranceId?.removePrefix("preview-")
                        mainHandler.post { playingPackId = id }
                    }

                    override fun onDone(utteranceId: String?) {
                        val id = utteranceId?.removePrefix("preview-")
                        mainHandler.post {
                            if (playingPackId == id) playingPackId = null
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        val id = utteranceId?.removePrefix("preview-")
                        mainHandler.post {
                            if (playingPackId == id) playingPackId = null
                            notice = VoicePackNotice("系统试听播放失败，请检查设备 TTS 引擎", isError = true)
                        }
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        val id = utteranceId?.removePrefix("preview-")
                        mainHandler.post {
                            if (playingPackId == id) playingPackId = null
                        }
                    }
                })
                mainHandler.post { ttsReady = true }
            }
        }
        engine
    }

    DisposableEffect(tts) {
        onDispose {
            runCatching {
                tts.stop()
                tts.shutdown()
            }
        }
    }

    // 回到前台时重扫本机语音包文件，与 Mika VoicePacksSection 保持一致
    LifecycleResumeEffect(store) {
        store.refresh()
        onPauseOrDispose {}
    }

    fun togglePreview(pack: VoicePackEntry) {
        if (playingPackId == pack.id) {
            runCatching { tts.stop() }
            playingPackId = null
            return
        }
        if (!ttsReady) {
            notice = VoicePackNotice("系统试听引擎正在初始化，请稍后再试", isError = true)
            return
        }
        val isEn = pack.languages.any { it.startsWith("en", ignoreCase = true) }
        tts.language = if (isEn) Locale.US else Locale.SIMPLIFIED_CHINESE
        val sample = if (isEn) {
            "Hello, this is Eta offline voice preview for ${pack.displayName}."
        } else {
            "你好，这是 Eta 离线语音包「${pack.displayName}」的试听效果。"
        }
        playingPackId = pack.id
        tts.speak(sample, TextToSpeech.QUEUE_FLUSH, null, "preview-${pack.id}")
        notice = VoicePackNotice("正在试听：${pack.displayName}", isError = false)
    }

    fun requestDownload(pack: VoicePackEntry) {
        notice = null
        when (val check = installer.preflight(pack)) {
            VoicePackPreflight.Ready -> installer.startDownload(pack)
            is VoicePackPreflight.ConfirmMetered -> pendingMetered = pack to check.bytes
            is VoicePackPreflight.NoSpace -> {
                notice = VoicePackNotice(
                    message = "存储空间不足：需要约 ${formatFileSize(context, check.needed)}，当前可用 ${formatFileSize(context, check.free)}。",
                    isError = true,
                )
            }
        }
    }

    fun copyDownloadUrl(pack: VoicePackEntry) {
        val url = if (mirrorEnabled) pack.mirrorUrl else pack.downloadUrl
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("VoicePack URL", url))
        notice = VoicePackNotice("已复制下载地址：${pack.displayName}", isError = false)
    }

    val filteredPacks = remember(filter, installed) {
        VoicePackCatalog.packs
            .filter { pack ->
                when (filter) {
                    VoicePackFilter.ALL -> true
                    VoicePackFilter.INSTALLED -> pack.id in installed
                    VoicePackFilter.ZH -> pack.languages.any { it.contains("zh", ignoreCase = true) }
                    VoicePackFilter.EN -> pack.languages.any { it.contains("en", ignoreCase = true) }
                }
            }
            .sortedBy { if (it.recommended) 0 else 1 }
    }

    val sttPacks = remember(filteredPacks) { filteredPacks.filter { it.kind == VoicePackKind.ASR } }
    val ttsPacks = remember(filteredPacks) { filteredPacks.filter { it.kind == VoicePackKind.TTS } }

    ScaffoldPage(
        title = stringResource(R.string.route_voice_packs),
        onBack = onBack,
        actions = {
            if (BuildConfig.DEBUG) {
                IconButton(
                    onClick = {
                        val first = VoicePackCatalog.packs.firstOrNull() ?: return@IconButton
                        store.installDebugLocalPack(first)
                        notice = VoicePackNotice("已安装 Debug 本地校验包：${first.displayName}", isError = false)
                    },
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Ai),
                        contentDescription = "安装 Debug 校验包",
                    )
                }
            }
        },
    ) {
        item(key = "lead") {
            SpeechNote(
                text = "下载到本机后即可离线识别与朗读，无需经过云端语音服务。",
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        item(key = "network-settings") {
            SpeechGroupCard(title = "镜像源与流量预检") {
                SwitchPreference(
                    title = "使用镜像下载",
                    summary = "直连 GitHub 较慢时自动优先走国内加速镜像，失败后回退主源",
                    checked = mirrorEnabled,
                    onCheckedChange = { store.setMirrorEnabled(it) },
                    modifier = Modifier.testTag("voice-pack-mirror-switch"),
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Wlan),
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "移动网络与存储预检",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "下载前自动校验可用空间（需预留 15% 缓冲），使用移动数据将先弹窗确认",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }

        notice?.let { currentNotice ->
            item(key = "notice") {
                NoticeBanner(
                    notice = currentNotice,
                    onDismiss = { notice = null },
                )
            }
        }

        item(key = "filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VoicePackFilter.entries.forEach { itemFilter ->
                    val selected = itemFilter == filter
                    val label = if (itemFilter == VoicePackFilter.INSTALLED) {
                        "${itemFilter.label} (${installed.size})"
                    } else {
                        itemFilter.label
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) colors.primary else colors.surfaceContainer)
                            .border(
                                width = 1.dp,
                                color = if (selected) Color.Transparent else colors.outline.copy(alpha = 0.22f),
                                shape = CircleShape,
                            )
                            .clickable(role = Role.Tab) { filter = itemFilter }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) colors.onPrimary else colors.onSurface,
                        )
                    }
                }
            }
        }

        if (sttPacks.isEmpty() && ttsPacks.isEmpty()) {
            item(key = "empty") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (filter == VoicePackFilter.INSTALLED) "尚未安装任何离线语音包" else "当前筛选条件下暂无语音包",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "切换筛选条件即可查看可下载的离线识别与朗读模型。",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary,
                        )
                        if (filter != VoicePackFilter.ALL) {
                            PackActionButton(
                                label = "查看全部",
                                style = PackActionStyle.TONAL,
                                onClick = { filter = VoicePackFilter.ALL },
                            )
                        }
                    }
                }
            }
        }

        if (sttPacks.isNotEmpty()) {
            item(key = "group-stt") {
                SpeechGroupCard(title = "离线语音识别（STT）· ${sttPacks.size}") {
                    sttPacks.forEachIndexed { index, pack ->
                        if (index > 0) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                        VoicePackRow(
                            pack = pack,
                            isInstalled = pack.id in installed,
                            isActive = activePackId == pack.id,
                            isPlaying = playingPackId == pack.id,
                            mirrorEnabled = mirrorEnabled,
                            progress = progressMap[pack.id],
                            onDownload = { requestDownload(pack) },
                            onEnableMirrorAndRetry = {
                                store.setMirrorEnabled(true)
                                requestDownload(pack)
                            },
                            onCancel = { installer.cancel(pack.id) },
                            onDelete = { deletingPack = pack },
                            onActivate = {
                                store.setActive(pack.id)
                                notice = VoicePackNotice("已设为默认离线语音包：${pack.displayName}", isError = false)
                            },
                            onPreview = { togglePreview(pack) },
                            onCopyUrl = { copyDownloadUrl(pack) },
                        )
                    }
                }
            }
        }

        if (ttsPacks.isNotEmpty()) {
            item(key = "group-tts") {
                SpeechGroupCard(title = "离线语音合成（TTS）· ${ttsPacks.size}") {
                    ttsPacks.forEachIndexed { index, pack ->
                        if (index > 0) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                        VoicePackRow(
                            pack = pack,
                            isInstalled = pack.id in installed,
                            isActive = activePackId == pack.id,
                            isPlaying = playingPackId == pack.id,
                            mirrorEnabled = mirrorEnabled,
                            progress = progressMap[pack.id],
                            onDownload = { requestDownload(pack) },
                            onEnableMirrorAndRetry = {
                                store.setMirrorEnabled(true)
                                requestDownload(pack)
                            },
                            onCancel = { installer.cancel(pack.id) },
                            onDelete = { deletingPack = pack },
                            onActivate = {
                                store.setActive(pack.id)
                                notice = VoicePackNotice("已设为默认离线语音包：${pack.displayName}", isError = false)
                            },
                            onPreview = { togglePreview(pack) },
                            onCopyUrl = { copyDownloadUrl(pack) },
                        )
                    }
                }
            }
        }
    }

    // 移动网络流量确认弹窗
    val meteredTarget = retainedMetered
    GlassDialog(
        show = pendingMetered != null,
        backdrop = currentGlassOverlayBackdrop(),
        title = "正在使用移动网络",
        summary = meteredTarget?.let { (pack, bytes) ->
            "下载「${pack.displayName}」约需消耗 ${formatFileSize(context, bytes)} 流量，是否继续？"
        },
        onDismissRequest = { pendingMetered = null },
        onDismissFinished = { if (pendingMetered == null) retainedMetered = null },
    ) {
        DialogActions(
            confirmText = "继续下载",
            onCancel = { pendingMetered = null },
            onConfirm = {
                val target = pendingMetered?.first ?: return@DialogActions
                pendingMetered = null
                installer.startDownload(target)
            },
            destructive = false,
        )
    }

    // 删除确认弹窗
    val deleteTarget = retainedDeleting
    GlassDialog(
        show = deletingPack != null,
        backdrop = currentGlassOverlayBackdrop(),
        title = "删除离线语音包",
        summary = deleteTarget?.let { pack ->
            "确定删除「${pack.displayName}」以释放存储空间？删除后可随时重新下载。"
        },
        onDismissRequest = { deletingPack = null },
        onDismissFinished = { if (deletingPack == null) retainedDeleting = null },
    ) {
        DialogActions(
            confirmText = "删除",
            onCancel = { deletingPack = null },
            onConfirm = {
                val target = deletingPack ?: return@DialogActions
                deletingPack = null
                if (playingPackId == target.id) {
                    runCatching { tts.stop() }
                    playingPackId = null
                }
                store.delete(target.id)
                notice = VoicePackNotice("已删除：${target.displayName}", isError = false)
            },
            destructive = true,
        )
    }
}

@Composable
private fun NoticeBanner(
    notice: VoicePackNotice,
    onDismiss: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val toneColor = if (notice.isError) StatusError else colors.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(toneColor.copy(alpha = 0.10f))
            .border(1.dp, toneColor.copy(alpha = 0.24f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("voice-pack-notice"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = rememberSymbolPainter(
                if (notice.isError) MiuixIcons.Symbol.Error2 else MiuixIcons.Symbol.Info,
            ),
            contentDescription = null,
            tint = toneColor,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = notice.message,
            fontSize = 12.sp,
            color = toneColor,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                contentDescription = "关闭提示",
                tint = toneColor.copy(alpha = 0.8f),
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoicePackRow(
    pack: VoicePackEntry,
    isInstalled: Boolean,
    isActive: Boolean,
    isPlaying: Boolean,
    mirrorEnabled: Boolean,
    progress: VoicePackDownloadProgress?,
    onDownload: () -> Unit,
    onEnableMirrorAndRetry: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onActivate: () -> Unit,
    onPreview: () -> Unit,
    onCopyUrl: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val isDownloading = progress?.stage == VoicePackStage.DOWNLOADING
    val isVerifying = progress?.stage == VoicePackStage.VERIFYING
    val isBusy = isDownloading || isVerifying
    val isFailed = progress?.stage == VoicePackStage.FAILED && !isInstalled

    // 实时下载速度估算（平滑移动平均，单位 B/s）
    var lastSampleBytes by remember(pack.id) { mutableLongStateOf(0L) }
    var lastSampleTimeMs by remember(pack.id) { mutableLongStateOf(0L) }
    var speedBytesPerSec by remember(pack.id) { mutableDoubleStateOf(0.0) }

    LaunchedEffect(progress?.stage, progress?.downloadedBytes) {
        if (!isDownloading || progress == null) {
            lastSampleBytes = 0L
            lastSampleTimeMs = 0L
            speedBytesPerSec = 0.0
            return@LaunchedEffect
        }
        val now = SystemClock.elapsedRealtime()
        val currentBytes = progress.downloadedBytes
        if (lastSampleTimeMs > 0L && currentBytes >= lastSampleBytes) {
            val dtMs = now - lastSampleTimeMs
            if (dtMs >= 250L) {
                val instantSpeed = (currentBytes - lastSampleBytes) * 1000.0 / dtMs.toDouble()
                speedBytesPerSec = if (speedBytesPerSec <= 0.0) {
                    instantSpeed
                } else {
                    speedBytesPerSec * 0.65 + instantSpeed * 0.35
                }
                lastSampleBytes = currentBytes
                lastSampleTimeMs = now
            }
        } else {
            lastSampleBytes = currentBytes
            lastSampleTimeMs = now
        }
    }

    val progressSummary = when {
        isDownloading && progress != null -> {
            val pct = progress.fraction?.let { "${(it * 100).toInt()}%" } ?: "…"
            val transferred = "${formatFileSize(context, progress.downloadedBytes)} / ${formatFileSize(context, progress.totalBytes)}"
            val speedPart = if (speedBytesPerSec >= 1024.0) " · ${formatSpeed(speedBytesPerSec)}" else ""
            "正在下载 $pct · $transferred$speedPart"
        }
        isVerifying -> "正在校验文件完整性（SHA-256）…"
        else -> ""
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("voice-pack-${pack.id}"),
    ) {
        // 标题 + 推荐徽章 + 状态徽章
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = pack.displayName,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (pack.recommended) {
                    StatusBadge(
                        text = "推荐",
                        textColor = colors.primary,
                        backgroundColor = colors.primary.copy(alpha = 0.14f),
                        modifier = Modifier.testTag("voice-pack-recommended-${pack.id}"),
                    )
                }
            }

            VoicePackStatusBadge(
                packId = pack.id,
                isInstalled = isInstalled,
                isActive = isActive,
                isDownloading = isDownloading,
                isVerifying = isVerifying,
                isFailed = isFailed,
                fraction = progress?.fraction,
            )
        }

        // 语言 / 体积 / 协议 元信息行
        Text(
            text = "${formatLanguages(pack.languages)} · ${formatFileSize(context, pack.totalBytes)} · ${pack.license}",
            fontSize = 12.sp,
            color = colors.onSurfaceVariantSummary,
            modifier = Modifier.padding(top = 4.dp),
        )

        // 下载中 / 校验中 实时进度区域（含百分比、速度与行内取消按钮）
        if (isBusy && progress != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = progressSummary,
                        fontSize = 12.sp,
                        color = if (isVerifying) StatusWarning else colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("voice-pack-status-${pack.id}"),
                    )
                    PackActionButton(
                        label = "取消",
                        icon = MiuixIcons.Symbol.Close1,
                        style = PackActionStyle.TONAL,
                        onClick = onCancel,
                        modifier = Modifier.testTag("voice-pack-cancel-${pack.id}"),
                    )
                }

                VoicePackProgressBar(
                    fraction = if (isVerifying) null else progress.fraction,
                    barColor = if (isVerifying) StatusWarning else colors.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("voice-pack-progress-${pack.id}")
                        .semantics {
                            contentDescription = pack.displayName
                            stateDescription = progressSummary
                        },
                )
            }
        }

        // 下载失败提示（镜像感知，与 Mika 逻辑一致）
        if (isFailed) {
            val errorHint = if (mirrorEnabled) {
                "下载失败（${progress?.error ?: "网络异常"}），可重试或复制地址手动下载"
            } else {
                "下载失败，建议开启上方「使用镜像下载」后重试"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .testTag("voice-pack-failed-${pack.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Error2),
                    contentDescription = null,
                    tint = StatusError,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = errorHint,
                    fontSize = 12.sp,
                    color = StatusError,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 操作按钮组（下载中由上方进度区提供行内取消，避免按钮拥挤）
        if (!isBusy) {
            FlowRow(
                modifier = Modifier.padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    isInstalled -> {
                        if (!isActive) {
                            PackActionButton(
                                label = "设为默认",
                                icon = MiuixIcons.Symbol.Ok,
                                style = PackActionStyle.PRIMARY,
                                onClick = onActivate,
                                modifier = Modifier.testTag("voice-pack-activate-${pack.id}"),
                            )
                        }
                        PreviewActionButton(
                            isPlaying = isPlaying,
                            onClick = onPreview,
                            modifier = Modifier.testTag("voice-pack-preview-${pack.id}"),
                        )
                        PackActionButton(
                            label = "删除",
                            icon = MiuixIcons.Symbol.Delete,
                            style = PackActionStyle.DESTRUCTIVE,
                            onClick = onDelete,
                            modifier = Modifier.testTag("voice-pack-delete-${pack.id}"),
                        )
                        PackActionButton(
                            label = "重新下载",
                            icon = MiuixIcons.Symbol.Refresh,
                            style = PackActionStyle.GHOST,
                            onClick = onDownload,
                            modifier = Modifier.testTag("voice-pack-redownload-${pack.id}"),
                        )
                    }
                    else -> {
                        PackActionButton(
                            label = if (isFailed) "重试" else "下载",
                            icon = if (isFailed) MiuixIcons.Symbol.Refresh else MiuixIcons.Symbol.Download,
                            style = PackActionStyle.PRIMARY,
                            onClick = onDownload,
                            modifier = Modifier.testTag("voice-pack-download-${pack.id}"),
                        )
                        if (isFailed && !mirrorEnabled) {
                            PackActionButton(
                                label = "开启镜像并重试",
                                icon = MiuixIcons.Symbol.Refresh,
                                style = PackActionStyle.TONAL,
                                onClick = onEnableMirrorAndRetry,
                            )
                        }
                        PreviewActionButton(
                            isPlaying = isPlaying,
                            onClick = onPreview,
                            modifier = Modifier.testTag("voice-pack-preview-${pack.id}"),
                        )
                        PackActionButton(
                            label = "复制地址",
                            icon = MiuixIcons.Symbol.Copy,
                            style = PackActionStyle.GHOST,
                            onClick = onCopyUrl,
                            modifier = Modifier.testTag("voice-pack-copy-${pack.id}"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoicePackStatusBadge(
    packId: String,
    isInstalled: Boolean,
    isActive: Boolean,
    isDownloading: Boolean,
    isVerifying: Boolean,
    isFailed: Boolean,
    fraction: Float?,
) {
    val colors = MiuixTheme.colorScheme
    when {
        isVerifying -> StatusBadge(
            text = "校验中",
            textColor = StatusWarning,
            backgroundColor = StatusWarning.copy(alpha = 0.14f),
        )
        isDownloading -> StatusBadge(
            text = fraction?.let { "${(it * 100).toInt()}%" } ?: "下载中",
            textColor = colors.primary,
            backgroundColor = colors.primary.copy(alpha = 0.14f),
        )
        isFailed -> StatusBadge(
            text = "下载失败",
            textColor = StatusError,
            backgroundColor = StatusError.copy(alpha = 0.12f),
        )
        isInstalled && isActive -> StatusBadge(
            text = "当前默认",
            icon = MiuixIcons.Symbol.Ok,
            textColor = colors.primary,
            backgroundColor = colors.primary.copy(alpha = 0.14f),
            modifier = Modifier.testTag("voice-pack-status-$packId"),
        )
        isInstalled -> StatusBadge(
            text = "已安装",
            textColor = StatusSuccess,
            backgroundColor = StatusSuccess.copy(alpha = 0.14f),
            modifier = Modifier.testTag("voice-pack-status-$packId"),
        )
        else -> StatusBadge(
            text = "未下载",
            textColor = colors.onSurfaceVariantSummary,
            backgroundColor = colors.surfaceContainerHigh,
            modifier = Modifier.testTag("voice-pack-status-$packId"),
        )
    }
}

@Composable
private fun StatusBadge(
    text: String,
    textColor: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    icon: VariableSymbol? = null,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(backgroundColor)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                painter = rememberSymbolPainter(icon),
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun VoicePackProgressBar(
    fraction: Float?,
    barColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    BoxWithConstraints(
        modifier = modifier
            .height(6.dp)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh),
    ) {
        if (fraction != null) {
            val animatedFraction by animateFloatAsState(
                targetValue = fraction.coerceIn(0.03f, 1f),
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "voice-pack-progress",
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedFraction)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(barColor),
            )
        } else {
            val infinite = rememberInfiniteTransition(label = "voice-pack-indeterminate")
            val progress by infinite.animateFloat(
                initialValue = -0.35f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1100, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "voice-pack-indeterminate-offset",
            )
            val barWidth = maxWidth * 0.35f
            val offsetX = maxWidth * progress
            Box(
                modifier = Modifier
                    .offset(x = offsetX)
                    .width(barWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(barColor),
            )
        }
    }
}

@Composable
private fun PreviewActionButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val backgroundColor = if (isPlaying) colors.primary.copy(alpha = 0.14f) else colors.surfaceContainerHigh
    val contentColor = if (isPlaying) colors.primary else colors.onSurface

    Row(
        modifier = modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(backgroundColor)
            .border(
                width = if (isPlaying) 1.dp else 0.dp,
                color = if (isPlaying) colors.primary.copy(alpha = 0.35f) else Color.Transparent,
                shape = CircleShape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (isPlaying) {
            PreviewWaveIndicator(color = contentColor)
        } else {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = if (isPlaying) "停止试听" else "试听",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
        )
        if (isPlaying) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Prohibit),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
private fun PreviewWaveIndicator(color: Color) {
    val infinite = rememberInfiniteTransition(label = "preview-wave")
    val bar1 by infinite.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "wave-1",
    )
    val bar2 by infinite.animateFloat(
        initialValue = 0.9f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(340, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "wave-2",
    )
    val bar3 by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(480, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "wave-3",
    )
    Row(
        modifier = Modifier.height(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf(bar1, bar2, bar3).forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height((12f * fraction).dp)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

@Composable
private fun PackActionButton(
    label: String,
    style: PackActionStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: VariableSymbol? = null,
) {
    val colors = MiuixTheme.colorScheme
    val backgroundColor = when (style) {
        PackActionStyle.PRIMARY -> colors.primary
        PackActionStyle.TONAL -> colors.surfaceContainerHigh
        PackActionStyle.DESTRUCTIVE -> StatusError.copy(alpha = 0.11f)
        PackActionStyle.GHOST -> Color.Transparent
    }
    val contentColor = when (style) {
        PackActionStyle.PRIMARY -> colors.onPrimary
        PackActionStyle.TONAL -> colors.onSurface
        PackActionStyle.DESTRUCTIVE -> StatusError
        PackActionStyle.GHOST -> colors.onSurfaceVariantSummary
    }

    Row(
        modifier = modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(backgroundColor)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = if (style == PackActionStyle.GHOST) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                painter = rememberSymbolPainter(icon),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (style == PackActionStyle.PRIMARY) FontWeight.SemiBold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun formatLanguages(languages: List<String>): String {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    return languages.joinToString(" / ") { code ->
        when {
            code.startsWith("zh", ignoreCase = true) -> "中文"
            code.startsWith("en", ignoreCase = true) -> "英语"
            else -> Locale.forLanguageTag(code).getDisplayLanguage(locale).ifBlank { code }
        }
    }
}

private fun formatFileSize(context: Context, bytes: Long): String =
    Formatter.formatShortFileSize(context, bytes.coerceAtLeast(0L))

private fun formatSpeed(bytesPerSec: Double): String {
    val kb = bytesPerSec / 1024.0
    return if (kb >= 1024.0) {
        String.format(Locale.US, "%.1f MB/s", kb / 1024.0)
    } else {
        String.format(Locale.US, "%.0f KB/s", kb)
    }
}
