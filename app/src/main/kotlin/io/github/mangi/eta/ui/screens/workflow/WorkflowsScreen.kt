package io.github.mangi.eta.ui.screens.workflow

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.workflow.WorkflowEngine
import io.github.mangi.eta.agent.workflow.WorkflowPhase
import io.github.mangi.eta.agent.workflow.WorkflowStepDef
import io.github.mangi.eta.data.db.WorkflowRunEntity
import io.github.mangi.eta.data.db.WorkflowTemplateEntity
import io.github.mangi.eta.data.repository.WorkflowRepository
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

private const val WORKFLOW_RUNNING_PREF = "eta_workflow_running_steps"

private fun loadRunningSteps(context: Context): Map<String, Int> {
    val prefs = context.applicationContext.getSharedPreferences(WORKFLOW_RUNNING_PREF, Context.MODE_PRIVATE)
    return prefs.all.mapNotNull { (k, v) ->
        (v as? Int)?.let { k to it }
    }.toMap()
}

private fun saveRunningStep(context: Context, runId: String, stepIndex: Int?) {
    val editor = context.applicationContext.getSharedPreferences(WORKFLOW_RUNNING_PREF, Context.MODE_PRIVATE).edit()
    if (stepIndex == null) editor.remove(runId) else editor.putInt(runId, stepIndex)
    editor.apply()
}

@Composable
internal fun WorkflowsScreen(
    onBack: () -> Unit,
    onDispatchStepPrompt: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior()
    val templates by remember(context) { WorkflowRepository.observeTemplates(context) }
        .collectAsState(initial = emptyList())
    val runs by remember(context) { WorkflowRepository.observeRuns(context) }
        .collectAsState(initial = emptyList())

    var runningSteps by remember(context) { mutableStateOf(loadRunningSteps(context)) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var startingTemplate by remember { mutableStateOf<WorkflowTemplateEntity?>(null) }
    var deletingTemplate by remember { mutableStateOf<WorkflowTemplateEntity?>(null) }
    var completingRun by remember { mutableStateOf<WorkflowRunEntity?>(null) }
    var reviewingRun by remember { mutableStateOf<WorkflowRunEntity?>(null) }

    fun markStepDispatched(runId: String, stepIndex: Int) {
        saveRunningStep(context, runId, stepIndex)
        runningSteps = runningSteps + (runId to stepIndex)
    }

    fun clearStepDispatched(runId: String) {
        saveRunningStep(context, runId, null)
        runningSteps = runningSteps - runId
    }

    fun dispatchCurrentStep(run: WorkflowRunEntity, template: WorkflowTemplateEntity?) {
        val state = WorkflowEngine.decodeState(run.stateJson)
        val defs = template?.let { WorkflowEngine.decodeSteps(it.stepsJson) }.orEmpty()
        val curDef = defs.getOrNull(run.currentStepIndex) ?: return
        val prevSummary = state.steps.getOrNull(run.currentStepIndex - 1)?.outputSummary
        val prompt = WorkflowEngine.buildStepPrompt(
            templateTitle = run.templateTitle,
            stepIndex = run.currentStepIndex,
            totalSteps = defs.size,
            step = curDef,
            userInput = run.input,
            previousSummary = prevSummary,
        )
        markStepDispatched(run.id, run.currentStepIndex)
        onDispatchStepPrompt(prompt)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_workflows),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showCreateDialog = true }) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                            contentDescription = stringResource(R.string.workflow_new),
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .overScrollVertical(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (templates.isEmpty() && runs.isEmpty()) {
                item(key = "empty") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.workflows_empty_title),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.workflows_empty_desc),
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            TextButton(
                                text = stringResource(R.string.workflows_seed_demo),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { scope.launch { WorkflowRepository.seedDemoWorkflow(context) } },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            if (runs.isNotEmpty()) {
                item(key = "runs_header") {
                    SmallTitle(stringResource(R.string.workflows_runs_section, runs.size))
                }
                items(runs, key = { it.id }) { run ->
                    val state = remember(run.stateJson) { WorkflowEngine.decodeState(run.stateJson) }
                    val phase = remember(run.phase) {
                        WorkflowPhase.entries.firstOrNull { it.name == run.phase } ?: WorkflowPhase.ACTIVE
                    }
                    val template = remember(templates, run.templateId) {
                        templates.firstOrNull { it.id == run.templateId }
                    }
                    val isStepRunning = phase != WorkflowPhase.COMPLETED &&
                        runningSteps[run.id] == run.currentStepIndex

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = run.templateTitle,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val badgeLabel = if (isStepRunning) "执行中 (RUNNING)" else phase.zhLabel
                                val badgeBg = when {
                                    isStepRunning -> MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    phase == WorkflowPhase.REVIEW -> Color(0xFFFF8F00).copy(alpha = 0.16f)
                                    phase == WorkflowPhase.COMPLETED -> Color(0xFF2E7D32).copy(alpha = 0.16f)
                                    else -> MiuixTheme.colorScheme.primary.copy(alpha = 0.15f)
                                }
                                val badgeFg = when {
                                    isStepRunning -> MiuixTheme.colorScheme.primary
                                    phase == WorkflowPhase.REVIEW -> Color(0xFFE65100)
                                    phase == WorkflowPhase.COMPLETED -> Color(0xFF2E7D32)
                                    else -> MiuixTheme.colorScheme.primary
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(badgeBg)
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = badgeLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = badgeFg,
                                    )
                                }
                            }
                            if (run.input.isNotBlank()) {
                                Text(
                                    text = "输入：${run.input}",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            state.steps.forEachIndexed { idx, step ->
                                val isCurrent = idx == run.currentStepIndex && phase != WorkflowPhase.COMPLETED
                                val badge = when {
                                    step.done -> "✓"
                                    step.needsReview -> "!"
                                    isCurrent && isStepRunning -> "●"
                                    isCurrent -> "▶"
                                    else -> "${idx + 1}"
                                }
                                val suffix = when {
                                    step.problem.isNotBlank() -> "（${step.problem}）"
                                    isCurrent && isStepRunning -> "（已派发至主对话执行中）"
                                    step.done && step.outputSummary.isNotBlank() -> " · ${step.outputSummary}"
                                    else -> ""
                                }
                                Text(
                                    text = "$badge  ${step.title}$suffix",
                                    fontSize = 12.sp,
                                    color = when {
                                        step.needsReview -> Color(0xFFE65100)
                                        isCurrent && isStepRunning -> MiuixTheme.colorScheme.primary
                                        else -> MiuixTheme.colorScheme.onSurface
                                    },
                                )
                            }
                            if (phase != WorkflowPhase.COMPLETED) {
                                if (!isStepRunning) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(
                                            text = if (phase == WorkflowPhase.REVIEW) "复核后重试本步" else "派发当前步",
                                            colors = ButtonDefaults.textButtonColorsPrimary(),
                                            enabled = template != null,
                                            onClick = { dispatchCurrentStep(run, template) },
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            text = "标记完成并推进",
                                            onClick = { completingRun = run },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(
                                            text = "标记完成并推进",
                                            colors = ButtonDefaults.textButtonColorsPrimary(),
                                            onClick = { completingRun = run },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(
                                                text = "触发人工复核",
                                                onClick = { reviewingRun = run },
                                                modifier = Modifier.weight(1f),
                                            )
                                            TextButton(
                                                text = "重试本步",
                                                enabled = template != null,
                                                onClick = { dispatchCurrentStep(run, template) },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (templates.isNotEmpty()) {
                item(key = "templates_header") {
                    SmallTitle(stringResource(R.string.workflows_templates_section, templates.size))
                }
                items(templates, key = { it.id }) { tpl ->
                    val steps = remember(tpl.stepsJson) { WorkflowEngine.decodeSteps(tpl.stepsJson) }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tpl.title,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${steps.size} 步：${steps.joinToString(" → ") { it.title }}",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { startingTemplate = tpl }) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            }
                            IconButton(onClick = { deletingTemplate = tpl }) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var title by remember { mutableStateOf("") }
        var steps by remember {
            mutableStateOf(
                listOf(
                    WorkflowStepDef(title = "信息收集", instruction = "", pauseAfter = true),
                    WorkflowStepDef(title = "整理输出", instruction = "", pauseAfter = false),
                ),
            )
        }
        val validationError = WorkflowEngine.validateTemplate(title, steps)
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.workflow_new),
            onDismissRequest = { showCreateDialog = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = title,
                    onValueChange = { title = it },
                    label = "流程名称",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    steps.forEachIndexed { idx, step ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "第 ${idx + 1} 步",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                                if (steps.size > WorkflowEngine.MIN_STEPS) {
                                    IconButton(
                                        onClick = {
                                            steps = steps.filterIndexed { i, _ -> i != idx }
                                        },
                                    ) {
                                        Icon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                            contentDescription = "删除步骤",
                                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                }
                            }
                            TextField(
                                value = step.title,
                                onValueChange = { value ->
                                    steps = steps.mapIndexed { i, s -> if (i == idx) s.copy(title = value) else s }
                                },
                                label = "步骤标题",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            TextField(
                                value = step.instruction,
                                onValueChange = { value ->
                                    steps = steps.mapIndexed { i, s -> if (i == idx) s.copy(instruction = value) else s }
                                },
                                label = "步骤执行指令",
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "本步完成后暂停等待确认",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Switch(
                                    checked = step.pauseAfter,
                                    onCheckedChange = { checked ->
                                        steps = steps.mapIndexed { i, s -> if (i == idx) s.copy(pauseAfter = checked) else s }
                                    },
                                )
                            }
                        }
                    }
                    if (steps.size < WorkflowEngine.MAX_STEPS) {
                        TextButton(
                            text = "+ 添加步骤（${steps.size}/${WorkflowEngine.MAX_STEPS}）",
                            onClick = {
                                steps = steps + WorkflowStepDef(
                                    title = "第 ${steps.size + 1} 步",
                                    instruction = "",
                                    pauseAfter = false,
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (validationError != null) {
                    Text(
                        text = validationError,
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(text = stringResource(R.string.action_cancel), onClick = { showCreateDialog = false }, modifier = Modifier.weight(1f))
                    TextButton(
                        text = stringResource(R.string.action_save),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        enabled = validationError == null,
                        onClick = {
                            scope.launch {
                                WorkflowRepository.saveTemplate(context, title, steps)
                                showCreateDialog = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    val toStart = startingTemplate
    if (toStart != null) {
        var input by remember(toStart.id) { mutableStateOf("") }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = toStart.title,
            onDismissRequest = { startingTemplate = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = input,
                    onValueChange = { input = it },
                    label = "本次任务输入（可选）",
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(text = stringResource(R.string.action_cancel), onClick = { startingTemplate = null }, modifier = Modifier.weight(1f))
                    TextButton(
                        text = "启动流程",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            scope.launch {
                                WorkflowRepository.startRun(context, toStart, input)
                                startingTemplate = null
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    val toComplete = completingRun
    if (toComplete != null) {
        var summary by remember(toComplete.id, toComplete.currentStepIndex) { mutableStateOf("") }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = "标记第 ${toComplete.currentStepIndex + 1} 步完成",
            onDismissRequest = { completingRun = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = "本步结果摘要（可选，将传递给下一步）",
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { completingRun = null },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "完成并推进",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            scope.launch {
                                WorkflowRepository.advanceStepDone(
                                    context,
                                    toComplete.id,
                                    summary.trim().ifBlank { "已在主对话完成本步" },
                                )
                                clearStepDispatched(toComplete.id)
                                completingRun = null
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    val toReview = reviewingRun
    if (toReview != null) {
        var problem by remember(toReview.id, toReview.currentStepIndex) { mutableStateOf("") }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = "触发第 ${toReview.currentStepIndex + 1} 步人工复核",
            onDismissRequest = { reviewingRun = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = problem,
                    onValueChange = { problem = it },
                    label = "请说明需要人工确认的问题",
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { reviewingRun = null },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "标记待复核",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            scope.launch {
                                WorkflowRepository.flagReview(
                                    context,
                                    toReview.id,
                                    problem.trim().ifBlank { "需要人工确认执行结果" },
                                )
                                clearStepDispatched(toReview.id)
                                reviewingRun = null
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    val toDelete = deletingTemplate
    if (toDelete != null) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = "删除工作流模板",
            onDismissRequest = { deletingTemplate = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "确定要删除工作流模板「${toDelete.title}」吗？此操作无法撤销。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { deletingTemplate = null },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "确认删除",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            scope.launch {
                                WorkflowRepository.deleteTemplate(context, toDelete.id)
                                deletingTemplate = null
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
