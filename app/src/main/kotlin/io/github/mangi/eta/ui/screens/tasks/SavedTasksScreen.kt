package io.github.mangi.eta.ui.screens.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.tasktemplate.TaskTemplateEngine
import io.github.mangi.eta.data.db.SavedTaskEntity
import io.github.mangi.eta.data.repository.SavedTaskRepository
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
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

private val PREVIEW_PLACEHOLDER_REGEX = Regex("\\{\\{\\s*([^{}]+?)\\s*\\}\\}")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SavedTasksScreen(
    onBack: () -> Unit,
    onRunPrompt: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior()
    val tasks by remember(context) { SavedTaskRepository.observeAll(context) }
        .collectAsState(initial = emptyList())

    var showEditor by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<SavedTaskEntity?>(null) }
    var fillingTask by remember { mutableStateOf<SavedTaskEntity?>(null) }
    var deletingTask by remember { mutableStateOf<SavedTaskEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_saved_tasks),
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
                    IconButton(onClick = {
                        editingTask = null
                        showEditor = true
                    }) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                            contentDescription = stringResource(R.string.saved_task_new),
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
            if (tasks.isEmpty()) {
                item(key = "empty") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.saved_tasks_empty_title),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.saved_tasks_empty_desc),
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            TextButton(
                                text = stringResource(R.string.saved_tasks_seed_starters),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { scope.launch { SavedTaskRepository.seedStarterTemplates(context) } },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            } else {
                item(key = "count") {
                    SmallTitle(stringResource(R.string.saved_tasks_section, tasks.size))
                }
                items(tasks, key = { it.id }) { task ->
                    val fields = remember(task.prompt) { TaskTemplateEngine.fields(task.prompt) }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                editingTask = task
                                showEditor = true
                            },
                    ) {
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
                                    text = task.title,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    IconButton(onClick = {
                                        if (fields.isEmpty()) {
                                            scope.launch { SavedTaskRepository.markUsed(context, task.id) }
                                            onRunPrompt(task.prompt)
                                        } else {
                                            fillingTask = task
                                        }
                                    }) {
                                        Icon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                                            contentDescription = null,
                                            tint = MiuixTheme.colorScheme.primary,
                                        )
                                    }
                                    IconButton(onClick = { deletingTask = task }) {
                                        Icon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                            contentDescription = null,
                                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = task.prompt,
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (fields.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    fields.forEach { field ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                                .padding(horizontal = 8.dp, vertical = 3.dp),
                                        ) {
                                            Text(
                                                text = "{{$field}}",
                                                fontSize = 11.sp,
                                                color = MiuixTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        val current = editingTask
        var title by remember(current?.id) { mutableStateOf(current?.title.orEmpty()) }
        var prompt by remember(current?.id) { mutableStateOf(current?.prompt.orEmpty()) }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(if (current == null) R.string.saved_task_new else R.string.saved_task_edit),
            onDismissRequest = { showEditor = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = title,
                    onValueChange = { title = it },
                    label = stringResource(R.string.saved_task_title_label),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = stringResource(R.string.saved_task_prompt_label),
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { showEditor = false },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.action_save),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        enabled = prompt.isNotBlank(),
                        onClick = {
                            scope.launch {
                                SavedTaskRepository.save(context, title, prompt, id = current?.id)
                                showEditor = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    val toFill = fillingTask
    if (toFill != null) {
        val fields = remember(toFill.prompt) { TaskTemplateEngine.fields(toFill.prompt).take(TaskTemplateEngine.MAX_FIELDS) }
        var values by remember(toFill.id) { mutableStateOf(List(fields.size) { "" }) }
        val complete = fields.isNotEmpty() && values.all { it.isNotBlank() }
        val previewText = remember(toFill.prompt, fields, values) {
            val map = fields.zip(values).toMap()
            PREVIEW_PLACEHOLDER_REGEX.replace(toFill.prompt) { match ->
                val key = match.groupValues[1].trim()
                map[key]?.trim()?.takeIf { it.isNotEmpty() } ?: match.value
            }
        }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = toFill.title,
            onDismissRequest = { fillingTask = null },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                fields.forEachIndexed { idx, field ->
                    TextField(
                        value = values[idx],
                        onValueChange = { text -> values = values.toMutableList().also { it[idx] = text } },
                        label = field,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "最终发送预览",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                    Text(
                        text = previewText,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { fillingTask = null },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.saved_task_fill_run),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        enabled = complete,
                        onClick = {
                            val rendered = TaskTemplateEngine.render(toFill.prompt, fields.zip(values).toMap())
                            if (rendered != null) {
                                scope.launch { SavedTaskRepository.markUsed(context, toFill.id) }
                                fillingTask = null
                                onRunPrompt(rendered)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    val toDelete = deletingTask
    if (toDelete != null) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = "删除常用任务",
            onDismissRequest = { deletingTask = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "确定要删除任务模板「${toDelete.title}」吗？此操作无法撤销。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { deletingTask = null },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "确认删除",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            scope.launch {
                                SavedTaskRepository.delete(context, toDelete.id)
                                deletingTask = null
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
