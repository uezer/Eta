/*
 * Clean-slate Phase 5 (A12) DeskNeedCard, aligned 1:1 with Mika DeskNeedCard.kt,
 * ChatCards.kt (NeedCard / NeedStatusCard), DeskTray.kt (StatusDot), and Controls.kt (MikaButton).
 * Wired to AgentRuntimeClient (steerRun / resumeRun / cancelRun) and EtaPersonalRuntime.
 */
package io.github.mangi.eta.ui.components.chat

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeClient
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.personal.EtaPersonalRuntime
import io.github.mangi.eta.personal.PersonalTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

enum class DeskNeedKind(val badgeLabel: String) {
    CHOOSE("要你选"),
    ANSWER("要你回答"),
    CONFIRM("要你确认"),
    TAKEOVER("要你接管"),
}

enum class DeskNeedSource {
    RUNTIME_IPC,
    PERSONAL_AGENT,
    DEBUG_DEMO,
}

data class DeskNeedItem(
    val taskId: String,
    val title: String,
    val kind: DeskNeedKind,
    val prompt: String,
    val options: List<String> = emptyList(),
    val targetPackage: String = "",
    val footerHint: String = "",
    val source: DeskNeedSource = DeskNeedSource.RUNTIME_IPC,
)

internal object DeskNeedExtractor {
    private val CONFIRM_KEYWORDS = listOf("确认", "敏感", "授权", "支付", "付款", "删除", "发送", "提交订单")
    private val BRACKET_OPTIONS_REGEX = Regex("""\[([^\]|]+(?:\|[^\]|]+)+)]""")
    private val NUMBERED_OPTION_REGEX = Regex("""(?:^|\n)\s*[1-9][.、)]\s*([^\n]{1,60})""")

    fun fromSnapshots(
        snapshots: List<AgentRuntimeWire.ActiveRunSnapshot>,
        appLabelResolver: (String) -> String = { pkg -> pkg.substringAfterLast('.').ifBlank { "后台任务" } },
    ): List<DeskNeedItem> = snapshots.mapNotNull { snap ->
        val rawStatus = snap.statusText.trim()
        val parsedOptions = extractOptions(rawStatus)
        val kind = when (snap.phase) {
            AgentRuntimeWire.RunPhase.WaitingForGui -> DeskNeedKind.TAKEOVER
            AgentRuntimeWire.RunPhase.Paused -> when {
                parsedOptions.size >= 2 -> DeskNeedKind.CHOOSE
                CONFIRM_KEYWORDS.any { rawStatus.contains(it) } -> DeskNeedKind.CONFIRM
                else -> DeskNeedKind.ANSWER
            }
            else -> return@mapNotNull null
        }
        val targetPkg = snap.waitingForPackage.ifBlank { snap.targetAppPackage }.trim()
        val title = if (targetPkg.isNotBlank()) appLabelResolver(targetPkg).ifBlank { "后台任务" } else "后台任务"
        val options = when (kind) {
            DeskNeedKind.CHOOSE -> parsedOptions
            DeskNeedKind.CONFIRM -> listOf("允许这一次")
            else -> emptyList()
        }
        DeskNeedItem(
            taskId = snap.runId,
            title = title,
            kind = kind,
            prompt = cleanPromptText(rawStatus, kind),
            options = options,
            targetPackage = targetPkg,
            footerHint = defaultFooter(kind),
            source = DeskNeedSource.RUNTIME_IPC,
        )
    }

    fun fromPersonalTasks(tasks: List<PersonalTask>): List<DeskNeedItem> = tasks
        .filter { it.status == "needs_you" }
        .map { task ->
            val raw = task.detail.trim()
            val parsedOptions = extractOptions(raw)
            val kind = when {
                parsedOptions.size >= 2 -> DeskNeedKind.CHOOSE
                raw.contains("接管") || raw.contains("验证码") || raw.contains("登录") -> DeskNeedKind.TAKEOVER
                CONFIRM_KEYWORDS.any { raw.contains(it) } -> DeskNeedKind.CONFIRM
                else -> DeskNeedKind.ANSWER
            }
            DeskNeedItem(
                taskId = task.id,
                title = task.title.ifBlank { "后台任务" },
                kind = kind,
                prompt = cleanPromptText(raw, kind),
                options = when (kind) {
                    DeskNeedKind.CHOOSE -> parsedOptions
                    DeskNeedKind.CONFIRM -> listOf("允许这一次")
                    else -> emptyList()
                },
                footerHint = defaultFooter(kind),
                source = DeskNeedSource.PERSONAL_AGENT,
            )
        }

    fun mergeNeeds(
        runtimeNeeds: List<DeskNeedItem>,
        personalNeeds: List<DeskNeedItem>,
        demoNeeds: List<DeskNeedItem> = emptyList(),
    ): List<DeskNeedItem> {
        val seen = LinkedHashSet<String>()
        val merged = mutableListOf<DeskNeedItem>()
        for (item in runtimeNeeds + personalNeeds + demoNeeds) {
            if (seen.add(item.taskId)) merged += item
        }
        return merged
    }

    internal fun extractOptions(statusText: String): List<String> {
        if (statusText.isBlank()) return emptyList()
        BRACKET_OPTIONS_REGEX.find(statusText)?.let { match ->
            val opts = match.groupValues[1].split('|').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            if (opts.size >= 2) return opts.take(6)
        }
        val numbered = NUMBERED_OPTION_REGEX.findAll(statusText)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        return if (numbered.size >= 2) numbered.take(6) else emptyList()
    }

    private fun cleanPromptText(raw: String, kind: DeskNeedKind): String {
        val stripped = BRACKET_OPTIONS_REGEX.replace(raw, "").trim()
        if (stripped.isNotBlank()) return stripped
        return when (kind) {
            DeskNeedKind.TAKEOVER -> "当前界面需要你手动操作，处理完后我接着往下办。"
            DeskNeedKind.CONFIRM -> "此操作涉及敏感步骤，请确认是否允许这一次执行。"
            DeskNeedKind.ANSWER -> "任务已暂停，正在等待你的补充说明。"
            DeskNeedKind.CHOOSE -> "请选择一项以继续执行。"
        }
    }

    private fun defaultFooter(kind: DeskNeedKind): String = when (kind) {
        DeskNeedKind.CHOOSE -> "点选一项直接回给这项任务，都不是可输入其他回复。"
        DeskNeedKind.ANSWER -> "在卡片内输入回复即可继续，不打断当前对话。"
        DeskNeedKind.CONFIRM -> "本次允许仅作用于这一次操作。"
        DeskNeedKind.TAKEOVER -> "你在画面里点完，我接着往下办。"
    }
}

object DeskNeedDemoRegistry {
    private val _demoItems = MutableStateFlow<List<DeskNeedItem>>(emptyList())
    val demoItems: StateFlow<List<DeskNeedItem>> = _demoItems.asStateFlow()

    fun showDemoCards() {
        if (!BuildConfig.DEBUG) return
        _demoItems.value = listOf(
            DeskNeedItem(
                taskId = "demo-need-choose",
                title = "修改外卖备注",
                kind = DeskNeedKind.CHOOSE,
                prompt = "检测到两笔进行中的外卖订单，要修改哪一笔的备注？",
                options = listOf("瑞幸咖啡（生椰拿铁）", "霸王茶姬（伯牙绝弦）"),
                footerHint = "点选一项直接回给这项任务，都不是可输入其他回复。",
                source = DeskNeedSource.DEBUG_DEMO,
            ),
            DeskNeedItem(
                taskId = "demo-need-confirm",
                title = "提交报销审批",
                kind = DeskNeedKind.CONFIRM,
                prompt = "即将向财务系统提交 680 元差旅报销单，是否确认发送？",
                options = listOf("允许这一次"),
                footerHint = "本次允许仅作用于这一次操作。",
                source = DeskNeedSource.DEBUG_DEMO,
            ),
        )
    }

    fun dismiss(taskId: String) {
        _demoItems.value = _demoItems.value.filterNot { it.taskId == taskId }
    }

    fun clear() {
        _demoItems.value = emptyList()
    }
}

private val DeskCardShape = RoundedCornerShape(16.dp)
private val DeskControlShape = RoundedCornerShape(12.dp)
private val DeskBannerShape = RoundedCornerShape(10.dp)

@Immutable
private data class DeskNeedPalette(
    val isDark: Boolean,
    val surface: Color,
    val fill: Color,
    val edge: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val warnSolid: Color,
    val warnText: Color,
    val warnSoft: Color,
    val bad: Color,
    val badSoft: Color,
)

@Composable
private fun rememberDeskNeedPalette(): DeskNeedPalette {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    return DeskNeedPalette(
        isDark = isDark,
        surface = colors.surface,
        fill = if (isDark) Color(0x12FFFFFF) else Color(0x0A000000),
        edge = if (isDark) Color(0x14FFFFFF) else Color(0x0D000000),
        ink = colors.onSurface,
        ink2 = colors.onSurfaceVariantSummary,
        ink3 = colors.onSurfaceVariantSummary.copy(alpha = if (isDark) 0.72f else 0.76f),
        accent = colors.primary,
        accentSoft = colors.primary.copy(alpha = if (isDark) 0.22f else 0.10f),
        onAccent = colors.onPrimary,
        warnSolid = Color(0xFFFF9F0A),
        warnText = if (isDark) Color(0xFFFFB340) else Color(0xFFB86E00),
        warnSoft = Color(0xFFFF9F0A).copy(alpha = if (isDark) 0.18f else 0.11f),
        bad = if (isDark) Color(0xFFFF6961) else Color(0xFFE5483D),
        badSoft = if (isDark) Color(0x24FF6961) else Color(0x1AE5483D),
    )
}

@Composable
fun DeskNeedCard(
    item: DeskNeedItem,
    onAnswer: (String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    isSubmitting: Boolean = false,
    errorMessage: String? = null,
    onOpenTargetApp: ((String) -> Unit)? = null,
) {
    val palette = rememberDeskNeedPalette()
    var answerInput by remember(item.taskId) { mutableStateOf("") }
    var selectedOption by remember(item.taskId) { mutableStateOf<String?>(null) }
    var customInputExpanded by remember(item.taskId) { mutableStateOf(false) }
    var handedOver by remember(item.taskId) { mutableStateOf(false) }

    val cardShadow = if (!palette.isDark) {
        Modifier.shadow(
            elevation = 6.dp,
            shape = DeskCardShape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.45f),
            spotColor = Color.Black.copy(alpha = 0.16f),
        )
    } else {
        Modifier
    }

    val headerTitle = if (isSubmitting) {
        "处理中 · ${item.title}"
    } else {
        "${item.kind.badgeLabel} · ${item.title}"
    }

    val displayPrompt = if (item.kind == DeskNeedKind.TAKEOVER && handedOver) {
        "已切到目标应用。处理完点「处理好了」；如果你已经自己把事办完了，点「我自己做完了」。"
    } else {
        item.prompt
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp)
            .then(cardShadow)
            .background(palette.surface, DeskCardShape)
            .border(0.5.dp, palette.edge, DeskCardShape)
            .clip(DeskCardShape),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            // 顶部状态指示点（8dp 呼吸橙点 / 提交态蓝圈脉冲）+ Mika 风格标题
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DeskNeedStatusDot(isSubmitting = isSubmitting, palette = palette)
                Text(
                    text = headerTitle,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // 正文说明（Mika CardBody: 15sp / 22sp）
            Text(
                text = displayPrompt,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = palette.ink2,
                modifier = Modifier.padding(top = 6.dp),
            )

            // 任务暂停/恢复上下文提示条
            if (isSubmitting) {
                DeskContextBanner(
                    text = "正在传回指令，任务即将恢复…",
                    backgroundColor = palette.accentSoft,
                    textColor = palette.accent,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else if (item.kind == DeskNeedKind.TAKEOVER && handedOver) {
                DeskContextBanner(
                    text = "任务已暂停等待接管，完成后返回此处继续。",
                    backgroundColor = palette.warnSoft,
                    textColor = palette.warnText,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            // 错误提示条
            if (!errorMessage.isNullOrBlank()) {
                DeskContextBanner(
                    text = errorMessage,
                    backgroundColor = palette.badSoft,
                    textColor = palette.bad,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            when (item.kind) {
                DeskNeedKind.CHOOSE -> {
                    if (item.options.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item.options.forEach { option ->
                                DeskOptionRow(
                                    label = option,
                                    selected = selectedOption == option,
                                    enabled = !isSubmitting,
                                    palette = palette,
                                    onClick = {
                                        selectedOption = option
                                        onAnswer(option)
                                    },
                                )
                            }
                        }
                    }

                    // 自由输入扩展框（“都不是？”兜底输入）
                    AnimatedVisibility(
                        visible = customInputExpanded || item.options.isEmpty(),
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                        ) {
                            DeskFreeInputBox(
                                value = answerInput,
                                onValueChange = { answerInput = it },
                                placeholder = "输入其他回复给这项任务…",
                                enabled = !isSubmitting,
                                palette = palette,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .padding(top = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DeskActionButton(
                                    text = if (item.options.isNotEmpty()) "收起" else "停止这件事",
                                    primary = false,
                                    enabled = !isSubmitting,
                                    palette = palette,
                                    onClick = {
                                        if (item.options.isNotEmpty()) customInputExpanded = false
                                        else onCancel()
                                    },
                                )
                                DeskActionButton(
                                    text = "发送回复",
                                    primary = true,
                                    enabled = !isSubmitting && answerInput.isNotBlank(),
                                    palette = palette,
                                    onClick = {
                                        val reply = answerInput.trim()
                                        if (reply.isNotEmpty()) {
                                            answerInput = ""
                                            onAnswer(reply)
                                        }
                                    },
                                )
                            }
                        }
                    }

                    // 页脚提示 + 轻量文字操作（切换自由输入 / 停止这件事）
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (item.footerHint.isNotBlank()) {
                            Text(
                                text = item.footerHint,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = palette.ink3,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (item.options.isNotEmpty() && !customInputExpanded) {
                                DeskTextLink(
                                    text = "都不是？输入其他回复",
                                    color = palette.accent,
                                    enabled = !isSubmitting,
                                    onClick = { customInputExpanded = true },
                                )
                            }
                            if (item.options.isNotEmpty()) {
                                DeskTextLink(
                                    text = "停止这件事",
                                    color = palette.ink3,
                                    enabled = !isSubmitting,
                                    onClick = onCancel,
                                )
                            }
                        }
                    }
                }

                DeskNeedKind.ANSWER -> {
                    DeskFreeInputBox(
                        value = answerInput,
                        onValueChange = { answerInput = it },
                        placeholder = "输入回复给这项任务…",
                        enabled = !isSubmitting,
                        palette = palette,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DeskActionButton(
                            text = "停止这件事",
                            primary = false,
                            enabled = !isSubmitting,
                            palette = palette,
                            onClick = onCancel,
                        )
                        DeskActionButton(
                            text = "发送回复",
                            primary = true,
                            enabled = !isSubmitting && answerInput.isNotBlank(),
                            palette = palette,
                            onClick = {
                                val reply = answerInput.trim()
                                if (reply.isNotEmpty()) {
                                    answerInput = ""
                                    onAnswer(reply)
                                }
                            },
                        )
                    }
                    if (item.footerHint.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = item.footerHint,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = palette.ink3,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                DeskNeedKind.CONFIRM -> {
                    val confirmLabel = item.options.firstOrNull().orEmpty().ifBlank { "允许这一次" }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .padding(top = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DeskActionButton(
                            text = "拒绝",
                            primary = false,
                            enabled = !isSubmitting,
                            palette = palette,
                            onClick = onCancel,
                        )
                        DeskActionButton(
                            text = confirmLabel,
                            primary = true,
                            enabled = !isSubmitting,
                            palette = palette,
                            onClick = { onAnswer(confirmLabel) },
                        )
                    }
                    if (item.footerHint.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = item.footerHint,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = palette.ink3,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                DeskNeedKind.TAKEOVER -> {
                    val canOpenApp = item.targetPackage.isNotBlank() && onOpenTargetApp != null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .padding(top = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when {
                            handedOver -> {
                                DeskActionButton(
                                    text = "我自己做完了",
                                    primary = false,
                                    enabled = !isSubmitting,
                                    palette = palette,
                                    onClick = { onAnswer("用户已自行完成该任务，无需继续") },
                                )
                                DeskActionButton(
                                    text = "处理好了",
                                    primary = true,
                                    enabled = !isSubmitting,
                                    palette = palette,
                                    onClick = { onAnswer("用户已完成手动接管，请继续执行") },
                                )
                            }
                            canOpenApp -> {
                                DeskActionButton(
                                    text = "处理好了",
                                    primary = false,
                                    enabled = !isSubmitting,
                                    palette = palette,
                                    onClick = { onAnswer("用户已完成手动接管，请继续执行") },
                                )
                                DeskActionButton(
                                    text = "我来处理",
                                    primary = true,
                                    enabled = !isSubmitting,
                                    palette = palette,
                                    onClick = {
                                        handedOver = true
                                        onOpenTargetApp?.invoke(item.targetPackage)
                                    },
                                )
                            }
                            else -> {
                                DeskActionButton(
                                    text = "跳过",
                                    primary = false,
                                    enabled = !isSubmitting,
                                    palette = palette,
                                    onClick = onCancel,
                                )
                                DeskActionButton(
                                    text = "处理好了",
                                    primary = true,
                                    enabled = !isSubmitting,
                                    palette = palette,
                                    onClick = { onAnswer("用户已完成手动接管，请继续执行") },
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (item.footerHint.isNotBlank()) {
                            Text(
                                text = item.footerHint,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = palette.ink3,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (handedOver && canOpenApp) {
                                DeskTextLink(
                                    text = "再次去应用",
                                    color = palette.accent,
                                    enabled = !isSubmitting,
                                    onClick = { onOpenTargetApp?.invoke(item.targetPackage) },
                                )
                            }
                            DeskTextLink(
                                text = "停止这件事",
                                color = palette.ink3,
                                enabled = !isSubmitting,
                                onClick = onCancel,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 8dp 状态指示点：待处理时橙点呼吸光晕，提交回传时蓝点外扩脉冲（对齐 Mika DeskTray.StatusDot）。 */
@Composable
private fun DeskNeedStatusDot(
    isSubmitting: Boolean,
    palette: DeskNeedPalette,
) {
    val dotColor = if (isSubmitting) palette.accent else palette.warnSolid
    val transition = rememberInfiniteTransition(label = "desk-need-dot")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = if (isSubmitting) {
            infiniteRepeatable(tween(1600, easing = LinearEasing))
        } else {
            infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse)
        },
        label = "desk-need-dot-phase",
    )
    Box(
        modifier = Modifier
            .size(8.dp)
            .drawBehind {
                val r = size.minDimension / 2f
                if (isSubmitting) {
                    drawCircle(
                        color = dotColor.copy(alpha = 0.70f * (1f - phase)),
                        radius = (r + 4.dp.toPx()) * (0.5f + 0.9f * phase),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                } else {
                    drawCircle(
                        color = dotColor.copy(alpha = 0.28f - 0.20f * phase),
                        radius = (r + 4.dp.toPx()) * (1f + 0.3f * phase),
                    )
                }
            }
            .background(dotColor, CircleShape),
    )
}

@Composable
private fun DeskContextBanner(
    text: String,
    backgroundColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(backgroundColor, DeskBannerShape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Medium,
            color = textColor,
        )
    }
}

/** 全宽选项行（对齐 Mika Tonal Medium 按钮 + 选中态高亮与按压缩放反馈）。 */
@Composable
private fun DeskOptionRow(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    palette: DeskNeedPalette,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (selected) palette.accentSoft else palette.fill,
        animationSpec = tween(160),
        label = "option-bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) palette.accent else palette.edge,
        animationSpec = tween(160),
        label = "option-border",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) palette.accent else palette.ink,
        animationSpec = tween(160),
        label = "option-fg",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .deskPressScale(enabled = enabled, interactionSource = interactionSource, targetScale = 0.98f)
            .background(bgColor, DeskControlShape)
            .border(if (selected) 1.dp else 0.5.dp, borderColor, DeskControlShape)
            .clip(DeskControlShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .alpha(if (enabled || selected) 1f else 0.45f)
            .heightIn(min = 42.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            textAlign = if (selected) TextAlign.Start else TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** 自由输入扩展框：圆角浅填充底 + 聚焦态主色描边。 */
@Composable
private fun DeskFreeInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    palette: DeskNeedPalette,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val borderColor by animateColorAsState(
        targetValue = if (focused) palette.accent else palette.edge,
        animationSpec = tween(150),
        label = "input-border",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.fill, DeskControlShape)
            .border(if (focused) 1.dp else 0.5.dp, borderColor, DeskControlShape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            interactionSource = interactionSource,
            textStyle = TextStyle(
                fontSize = 14.5.sp,
                lineHeight = 20.sp,
                color = palette.ink,
            ),
            cursorBrush = SolidColor(palette.accent),
            minLines = 1,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { innerTextField ->
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 14.5.sp,
                        lineHeight = 20.sp,
                        color = palette.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                innerTextField()
            },
        )
    }
}

/** 卡片底部双按钮（严格对齐 Mika CardButton：左次 Tonal、右主 Primary，1:1 等宽等高 42dp）。 */
@Composable
private fun RowScope.DeskActionButton(
    text: String,
    primary: Boolean,
    enabled: Boolean,
    palette: DeskNeedPalette,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (primary) palette.accent else palette.fill,
        animationSpec = tween(160),
        label = "btn-bg",
    )
    val fgColor by animateColorAsState(
        targetValue = if (primary) palette.onAccent else palette.ink,
        animationSpec = tween(160),
        label = "btn-fg",
    )
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .deskPressScale(enabled = enabled, interactionSource = interactionSource, targetScale = 0.97f)
            .background(bgColor, DeskControlShape)
            .clip(DeskControlShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = 42.dp)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = fgColor,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 轻量页脚文字链接（对齐 Mika ChatCards.kt:TextLink）。 */
@Composable
private fun DeskTextLink(
    text: String,
    color: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
        color = color,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** 微触感按压缩放动效（对齐 Mika Controls.kt:pressScale）。 */
private fun Modifier.deskPressScale(
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource,
    targetScale: Float = 0.97f,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) targetScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 650f,
        ),
        label = "desk-press-scale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun DeskNeedCardHost(
    modifier: Modifier = Modifier,
    onFallbackMessage: ((taskId: String, reply: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember(context) { AgentRuntimeClient(context.applicationContext, AndroidAgentLogger) }
    val personalRuntime = remember(context) { EtaPersonalRuntime.get(context.applicationContext) }
    val personalState by personalRuntime.state.collectAsState()
    var runtimeNeeds by remember { mutableStateOf<List<DeskNeedItem>>(emptyList()) }
    val demoNeeds by DeskNeedDemoRegistry.demoItems.collectAsState()
    val submittingIds = remember { mutableStateMapOf<String, Boolean>() }
    val errorByTask = remember { mutableStateMapOf<String, String>() }

    val appLabelResolver = remember(context) {
        { pkg: String ->
            runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrElse { pkg.substringAfterLast('.').ifBlank { "后台任务" } }
        }
    }

    suspend fun refreshRuntimeNeeds() {
        val result = withContext(Dispatchers.IO) { client.queryActiveRuns() }
        runtimeNeeds = when (result) {
            is AgentRuntimeClient.ActiveRunsQuery.Known ->
                DeskNeedExtractor.fromSnapshots(result.runs, appLabelResolver)
            AgentRuntimeClient.ActiveRunsQuery.Unavailable -> emptyList()
        }
    }

    LaunchedEffect(client) {
        while (isActive) {
            refreshRuntimeNeeds()
            delay(1_200L)
        }
    }

    val personalNeeds = remember(personalState.tasks) {
        DeskNeedExtractor.fromPersonalTasks(personalState.tasks)
    }
    val allNeeds = remember(runtimeNeeds, personalNeeds, demoNeeds) {
        DeskNeedExtractor.mergeNeeds(runtimeNeeds, personalNeeds, demoNeeds)
    }
    if (allNeeds.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 86.dp),
    ) {
        allNeeds.forEach { item ->
            DeskNeedCard(
                item = item,
                isSubmitting = submittingIds[item.taskId] == true,
                errorMessage = errorByTask[item.taskId],
                onOpenTargetApp = { pkg ->
                    val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
                    if (launchIntent != null) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(launchIntent) }
                            .onFailure { errorByTask[item.taskId] = "无法打开目标应用（$pkg）" }
                    } else {
                        errorByTask[item.taskId] = "未找到可启动的目标应用（$pkg）"
                    }
                },
                onAnswer = { reply ->
                    when (item.source) {
                        DeskNeedSource.DEBUG_DEMO -> DeskNeedDemoRegistry.dismiss(item.taskId)
                        DeskNeedSource.PERSONAL_AGENT -> {
                            submittingIds[item.taskId] = true
                            errorByTask.remove(item.taskId)
                            scope.launch {
                                try {
                                    personalRuntime.reviseTask(item.taskId, reply)
                                } catch (e: Throwable) {
                                    errorByTask[item.taskId] = "提交失败：${e.message ?: "未知错误"}"
                                } finally {
                                    submittingIds.remove(item.taskId)
                                }
                            }
                        }
                        DeskNeedSource.RUNTIME_IPC -> {
                            submittingIds[item.taskId] = true
                            errorByTask.remove(item.taskId)
                            scope.launch {
                                val outcome = withContext(Dispatchers.IO) {
                                    val steer = client.steerRun(item.taskId, reply)
                                    if (steer is AgentRuntimeClient.SteerOutcome.Accepted) {
                                        client.resumeRun()
                                    }
                                    steer
                                }
                                submittingIds.remove(item.taskId)
                                when (outcome) {
                                    is AgentRuntimeClient.SteerOutcome.Accepted -> refreshRuntimeNeeds()
                                    AgentRuntimeClient.SteerOutcome.Rejected -> {
                                        errorByTask[item.taskId] = "该任务已结束或不再等待回复"
                                        refreshRuntimeNeeds()
                                    }
                                    AgentRuntimeClient.SteerOutcome.Unavailable -> {
                                        if (onFallbackMessage != null) onFallbackMessage(item.taskId, reply)
                                        else errorByTask[item.taskId] = "后台运行时暂不可用，请稍后重试"
                                    }
                                }
                            }
                        }
                    }
                },
                onCancel = {
                    when (item.source) {
                        DeskNeedSource.DEBUG_DEMO -> DeskNeedDemoRegistry.dismiss(item.taskId)
                        DeskNeedSource.PERSONAL_AGENT -> {
                            submittingIds[item.taskId] = true
                            scope.launch {
                                runCatching { personalRuntime.stopTask(item.taskId) }
                                submittingIds.remove(item.taskId)
                            }
                        }
                        DeskNeedSource.RUNTIME_IPC -> {
                            submittingIds[item.taskId] = true
                            scope.launch {
                                withContext(Dispatchers.IO) { client.cancelRun(item.taskId) }
                                submittingIds.remove(item.taskId)
                                refreshRuntimeNeeds()
                            }
                        }
                    }
                },
            )
        }
    }
}
