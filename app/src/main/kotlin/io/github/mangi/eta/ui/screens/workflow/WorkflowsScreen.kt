package io.github.mangi.eta.ui.screens.workflow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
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
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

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

    var showCreateDialog by remember { mutableStateOf(false) }
    var startingTemplate by remember { mutableStateOf<WorkflowTemplateEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_workflows),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.workflow_new))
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
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            when (phase) {
                                                WorkflowPhase.REVIEW -> Color(0xFFFF8F00).copy(alpha = 0.16f)
                                                WorkflowPhase.COMPLETED -> Color(0xFF2E7D32).copy(alpha = 0.16f)
                                                else -> MiuixTheme.colorScheme.primary.copy(alpha = 0.15f)
                                            },
                                        )
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = phase.zhLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = when (phase) {
                                            WorkflowPhase.REVIEW -> Color(0xFFE65100)
                                            WorkflowPhase.COMPLETED -> Color(0xFF2E7D32)
                                            else -> MiuixTheme.colorScheme.primary
                                        },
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
                                val badge = when {
                                    step.done -> "✓"
                                    step.needsReview -> "!"
                                    idx == run.currentStepIndex && phase != WorkflowPhase.COMPLETED -> "▶"
                                    else -> "${idx + 1}"
                                }
                                Text(
                                    text = "$badge  ${step.title}" +
                                        if (step.problem.isNotBlank()) "（${step.problem}）" else "",
                                    fontSize = 12.sp,
                                    color = if (step.needsReview) Color(0xFFE65100) else MiuixTheme.colorScheme.onSurface,
                                )
                            }
                            if (phase != WorkflowPhase.COMPLETED) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        text = if (phase == WorkflowPhase.REVIEW) "复核通过并继续" else "执行当前步",
                                        colors = ButtonDefaults.textButtonColorsPrimary(),
                                        onClick = {
                                            val defs = template?.let { WorkflowEngine.decodeSteps(it.stepsJson) }.orEmpty()
                                            val curDef = defs.getOrNull(run.currentStepIndex)
                                            val prevSummary = state.steps.getOrNull(run.currentStepIndex - 1)?.outputSummary
                                            if (curDef != null) {
                                                val prompt = WorkflowEngine.buildStepPrompt(
                                                    templateTitle = run.templateTitle,
                                                    stepIndex = run.currentStepIndex,
                                                    totalSteps = defs.size,
                                                    step = curDef,
                                                    userInput = run.input,
                                                    previousSummary = prevSummary,
                                                )
                                                scope.launch {
                                                    WorkflowRepository.advanceStepDone(context, run.id, "已派发至主对话执行")
                                                }
                                                onDispatchStepPrompt(prompt)
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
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
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = MiuixTheme.colorScheme.primary)
                            }
                            IconButton(onClick = {
                                scope.launch { WorkflowRepository.deleteTemplate(context, tpl.id) }
                            }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var title by remember { mutableStateOf("") }
        var step1Title by remember { mutableStateOf("信息收集") }
        var step1Inst by remember { mutableStateOf("") }
        var step2Title by remember { mutableStateOf("整理输出") }
        var step2Inst by remember { mutableStateOf("") }
        val steps = listOf(
            WorkflowStepDef(title = step1Title, instruction = step1Inst, pauseAfter = true),
            WorkflowStepDef(title = step2Title, instruction = step2Inst, pauseAfter = false),
        )
        val valid = WorkflowEngine.validateTemplate(title, steps) == null
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.workflow_new),
            onDismissRequest = { showCreateDialog = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(value = title, onValueChange = { title = it }, label = "流程名称", singleLine = true, modifier = Modifier.fillMaxWidth())
                TextField(value = step1Title, onValueChange = { step1Title = it }, label = "第 1 步标题", singleLine = true, modifier = Modifier.fillMaxWidth())
                TextField(value = step1Inst, onValueChange = { step1Inst = it }, label = "第 1 步指令", maxLines = 2, modifier = Modifier.fillMaxWidth())
                TextField(value = step2Title, onValueChange = { step2Title = it }, label = "第 2 步标题", singleLine = true, modifier = Modifier.fillMaxWidth())
                TextField(value = step2Inst, onValueChange = { step2Inst = it }, label = "第 2 步指令", maxLines = 2, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(text = stringResource(R.string.action_cancel), onClick = { showCreateDialog = false }, modifier = Modifier.weight(1f))
                    TextButton(
                        text = stringResource(R.string.action_save),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        enabled = valid,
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
}
