/*
 * Clean-slate Phase 5 (A12) DeskNeedCard, built 1:1 after Mika DeskNeedCard.kt & ChatCards.kt:NeedCard.
 */
package io.github.mangi.eta.ui.components.chat

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

enum class DeskNeedKind(val badgeLabel: String) {
    CHOOSE("要你选"),
    ANSWER("要你回答"),
    CONFIRM("要你确认"),
    TAKEOVER("要你接管"),
}

enum class DeskNeedSource { RUNTIME_IPC, PERSONAL_AGENT, DEBUG_DEMO }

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
            DeskNeedKind.CONFIRM -> listOf("同意这次操作")
            else -> emptyList()
        }
        DeskNeedItem(snap.runId, title, kind, cleanPromptText(rawStatus, kind), options, targetPkg, defaultFooter(kind), DeskNeedSource.RUNTIME_IPC)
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
                    DeskNeedKind.CONFIRM -> listOf("同意这次操作")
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
            .map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.distinct().toList()
        return if (numbered.size >= 2) numbered.take(6) else emptyList()
    }

    private fun cleanPromptText(raw: String, kind: DeskNeedKind): String {
        val stripped = BRACKET_OPTIONS_REGEX.replace(raw, "").trim()
        if (stripped.isNotBlank()) return stripped
        return when (kind) {
            DeskNeedKind.TAKEOVER -> "当前界面需要你手动操作后继续。"
            DeskNeedKind.CONFIRM -> "此操作涉及敏感步骤，请确认是否继续执行。"
            DeskNeedKind.ANSWER -> "任务暂停等待你的补充说明。"
            DeskNeedKind.CHOOSE -> "请选择一项以继续执行。"
        }
    }

    private fun defaultFooter(kind: DeskNeedKind): String = when (kind) {
        DeskNeedKind.CHOOSE -> "点选一项直接回给这项任务，都不是可停止这件事"
        DeskNeedKind.ANSWER -> "在卡片内输入回复即可继续，不打断当前对话"
        DeskNeedKind.CONFIRM -> "确认只作用于这一次敏感动作"
        DeskNeedKind.TAKEOVER -> "完成手动操作后点「已接管继续」，或停止这件事"
    }
}

object DeskNeedDemoRegistry {
    private val _demoItems = MutableStateFlow<List<DeskNeedItem>>(emptyList())
    val demoItems: StateFlow<List<DeskNeedItem>> = _demoItems.asStateFlow()

    fun showDemoCards() {
        if (!BuildConfig.DEBUG) return
        _demoItems.value = listOf(
            DeskNeedItem("demo-need-choose", "修改外卖备注", DeskNeedKind.CHOOSE, "检测到两笔进行中的外卖订单，要修改哪一笔的备注？", listOf("瑞幸咖啡（生椰拿铁）", "霸王茶姬（伯牙绝弦）"), footerHint = "点选一项直接回给这项任务，都不是可停止这件事", source = DeskNeedSource.DEBUG_DEMO),
            DeskNeedItem("demo-need-confirm", "提交报销审批", DeskNeedKind.CONFIRM, "即将向财务系统提交 680 元差旅报销单，是否确认发送？", listOf("同意这次操作"), footerHint = "确认只作用于这一次敏感动作", source = DeskNeedSource.DEBUG_DEMO),
        )
    }

    fun dismiss(taskId: String) { _demoItems.value = _demoItems.value.filterNot { it.taskId == taskId } }
    fun clear() { _demoItems.value = emptyList() }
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
    val colors = MiuixTheme.colorScheme
    var answerInput by remember(item.taskId) { mutableStateOf("") }
    val cardShape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(cardShape)
            .background(colors.surface, cardShape)
            .border(1.dp, colors.outline, cardShape),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF8F00)))
                Text(
                    text = if (isSubmitting) "「${item.title}」处理中…" else "「${item.title}」${item.kind.badgeLabel}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
            }
            Text(item.prompt, fontSize = 13.sp, color = colors.onSurfaceVariantSummary, modifier = Modifier.padding(top = 6.dp))
            if (!errorMessage.isNullOrBlank()) {
                Text(errorMessage, fontSize = 12.sp, color = Color(0xFFD93829), modifier = Modifier.padding(top = 6.dp))
            }
            if (item.kind == DeskNeedKind.CHOOSE && item.options.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.options.forEach { option ->
                        Button(onClick = { onAnswer(option) }, enabled = !isSubmitting, modifier = Modifier.fillMaxWidth()) { Text(option) }
                    }
                }
            }
            if (item.kind == DeskNeedKind.ANSWER) {
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextField(value = answerInput, onValueChange = { answerInput = it }, label = "输入回复给这项任务…", enabled = !isSubmitting, modifier = Modifier.weight(1f))
                    Button(
                        onClick = {
                            val reply = answerInput.trim()
                            if (reply.isNotEmpty()) { answerInput = ""; onAnswer(reply) }
                        },
                        enabled = !isSubmitting && answerInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) { Text("发送") }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onCancel, enabled = !isSubmitting, modifier = Modifier.weight(1f)) { Text("停止这件事") }
                if (item.kind == DeskNeedKind.TAKEOVER && item.targetPackage.isNotBlank() && onOpenTargetApp != null) {
                    Button(onClick = { onOpenTargetApp(item.targetPackage) }, enabled = !isSubmitting, modifier = Modifier.weight(1f)) { Text("去应用") }
                }
                if (item.kind == DeskNeedKind.TAKEOVER) {
                    Button(onClick = { onAnswer("用户已完成手动接管，请继续执行") }, enabled = !isSubmitting, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.weight(1f)) { Text("已接管继续") }
                }
                if (item.kind == DeskNeedKind.CONFIRM) {
                    val confirmLabel = item.options.firstOrNull().orEmpty().ifBlank { "同意这次操作" }
                    Button(onClick = { onAnswer(confirmLabel) }, enabled = !isSubmitting, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.weight(1f)) { Text(confirmLabel) }
                }
            }
            if (item.footerHint.isNotBlank()) {
                Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) {
                    Text(item.footerHint, fontSize = 11.sp, color = colors.onSurfaceVariantSummary, textAlign = TextAlign.Center)
                }
            }
        }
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
            is AgentRuntimeClient.ActiveRunsQuery.Known -> DeskNeedExtractor.fromSnapshots(result.runs, appLabelResolver)
            AgentRuntimeClient.ActiveRunsQuery.Unavailable -> emptyList()
        }
    }

    LaunchedEffect(client) {
        while (isActive) {
            refreshRuntimeNeeds()
            delay(1_200L)
        }
    }

    val personalNeeds = remember(personalState.tasks) { DeskNeedExtractor.fromPersonalTasks(personalState.tasks) }
    val allNeeds = remember(runtimeNeeds, personalNeeds, demoNeeds) { DeskNeedExtractor.mergeNeeds(runtimeNeeds, personalNeeds, demoNeeds) }
    if (allNeeds.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth().padding(bottom = 86.dp)) {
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
                                try { personalRuntime.reviseTask(item.taskId, reply) }
                                catch (e: Throwable) { errorByTask[item.taskId] = "提交失败：${e.message ?: "未知错误"}" }
                                finally { submittingIds.remove(item.taskId) }
                            }
                        }
                        DeskNeedSource.RUNTIME_IPC -> {
                            submittingIds[item.taskId] = true
                            errorByTask.remove(item.taskId)
                            scope.launch {
                                val outcome = withContext(Dispatchers.IO) {
                                    val steer = client.steerRun(item.taskId, reply)
                                    if (steer is AgentRuntimeClient.SteerOutcome.Accepted) client.resumeRun()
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
                            scope.launch { runCatching { personalRuntime.stopTask(item.taskId) }; submittingIds.remove(item.taskId) }
                        }
                        DeskNeedSource.RUNTIME_IPC -> {
                            submittingIds[item.taskId] = true
                            scope.launch { withContext(Dispatchers.IO) { client.cancelRun(item.taskId) }; submittingIds.remove(item.taskId); refreshRuntimeNeeds() }
                        }
                    }
                },
            )
        }
    }
}
