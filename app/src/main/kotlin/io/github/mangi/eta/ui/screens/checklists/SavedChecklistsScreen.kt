package io.github.mangi.eta.ui.screens.checklists

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import io.github.mangi.eta.agent.checklist.ChecklistEngine
import io.github.mangi.eta.data.db.SavedChecklistEntity
import io.github.mangi.eta.data.repository.SavedChecklistRepository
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
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Waiting
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
internal fun SavedChecklistsScreen(
    onBack: () -> Unit,
    onMergeWithAssistant: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior()
    val items by remember(context) { SavedChecklistRepository.observeAll(context) }
        .collectAsState(initial = emptyList())

    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SavedChecklistEntity?>(null) }
    var historyTarget by remember { mutableStateOf<SavedChecklistEntity?>(null) }
    var mergeTarget by remember { mutableStateOf<SavedChecklistEntity?>(null) }
    var deletingTarget by remember { mutableStateOf<SavedChecklistEntity?>(null) }

    fun copyChecklistBody(item: SavedChecklistEntity) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(item.title, item.body))
        Toast.makeText(context, "已复制清单正文到剪贴板", Toast.LENGTH_SHORT).show()
    }

    fun readClipboardText(): String {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        return cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_saved_checklists),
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
                        editing = null
                        showEditor = true
                    }) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                            contentDescription = stringResource(R.string.checklist_new),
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
            if (items.isEmpty()) {
                item(key = "empty") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.checklists_empty_title),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.checklists_empty_desc),
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            TextButton(
                                text = stringResource(R.string.checklists_seed_demo),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { scope.launch { SavedChecklistRepository.seedDemoChecklist(context) } },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            } else {
                item(key = "section") {
                    SmallTitle(stringResource(R.string.checklists_section, items.size))
                }
                items(items, key = { it.id }) { item ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                editing = item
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
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "v${item.version}",
                                        fontSize = 11.sp,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                }
                                IconButton(onClick = { copyChecklistBody(item) }) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Copy),
                                        contentDescription = "复制正文",
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                IconButton(onClick = { historyTarget = item }) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Waiting),
                                        contentDescription = "历史版本",
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                IconButton(onClick = { deletingTarget = item }) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                        contentDescription = "删除清单",
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                            Text(
                                text = item.body,
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TextButton(
                                    text = "直接复用",
                                    onClick = {
                                        val reusePrompt = buildString {
                                            appendLine("请直接按以下清单协助我核对或执行：")
                                            appendLine()
                                            appendLine("【${item.title}】（v${item.version}）")
                                            append(item.body.trim())
                                        }
                                        onMergeWithAssistant(reusePrompt)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = "AI 合并更新",
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    onClick = { mergeTarget = item },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        val current = editing
        var title by remember(current?.id) { mutableStateOf(current?.title.orEmpty()) }
        var body by remember(current?.id) { mutableStateOf(current?.body.orEmpty()) }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(if (current == null) R.string.checklist_new else R.string.checklist_edit),
            onDismissRequest = { showEditor = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = title,
                    onValueChange = { title = it },
                    label = stringResource(R.string.checklist_title_label),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = body,
                    onValueChange = { body = it },
                    label = stringResource(R.string.checklist_body_label),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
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
                        enabled = title.isNotBlank() && body.isNotBlank(),
                        onClick = {
                            scope.launch {
                                SavedChecklistRepository.saveRevision(context, title, body, id = current?.id)
                                showEditor = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    val historyItem = historyTarget
    if (historyItem != null) {
        val revisions = remember(historyItem.revisionsJson) {
            ChecklistEngine.decodeRevisions(historyItem.revisionsJson)
        }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.checklist_history_title, historyItem.title),
            onDismissRequest = { historyTarget = null },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp),
            ) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(revisions.indices.toList()) { idx ->
                        val rev = revisions[idx]
                        val prev = revisions.getOrNull(idx + 1)
                        val changes = prev?.let { ChecklistEngine.diff(it.body, rev.body) }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "v${rev.version} · ${rev.title}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (idx == 0) {
                                    Text(
                                        text = "当前版本",
                                        fontSize = 11.sp,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                }
                            }
                            if (changes != null) {
                                changes.added.forEach { line ->
                                    Text(text = "+ $line", fontSize = 12.sp, color = Color(0xFF2E7D32))
                                }
                                changes.removed.forEach { line ->
                                    Text(text = "- $line", fontSize = 12.sp, color = MiuixTheme.colorScheme.error)
                                }
                                if (changes.reordered) {
                                    Text(
                                        text = "仅调整条目顺序",
                                        fontSize = 12.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            } else {
                                Text(
                                    text = rev.body,
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (idx > 0) {
                                TextButton(
                                    text = "回滚到此版本",
                                    onClick = {
                                        scope.launch {
                                            SavedChecklistRepository.saveRevision(
                                                context = context,
                                                title = rev.title,
                                                body = rev.body,
                                                id = historyItem.id,
                                            )
                                            historyTarget = null
                                            Toast.makeText(context, "已回滚并保存为新版本", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val toMerge = mergeTarget
    if (toMerge != null) {
        var mode by remember(toMerge.id) { mutableIntStateOf(0) } // 0 = 发给 AI 合并, 1 = 粘贴/写回新版本
        var addition by remember(toMerge.id) { mutableStateOf("") }
        var mergedBody by remember(toMerge.id) { mutableStateOf(toMerge.body) }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.checklist_merge_title, toMerge.title),
            onDismissRequest = { mergeTarget = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChecklistModeChip(
                        label = "发给 AI 合并",
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        modifier = Modifier.weight(1f),
                    )
                    ChecklistModeChip(
                        label = "粘贴写回新版本",
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (mode == 0) {
                    TextField(
                        value = addition,
                        onValueChange = { addition = it },
                        label = stringResource(R.string.checklist_merge_placeholder),
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = { mergeTarget = null },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.checklist_merge_send),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            enabled = addition.isNotBlank(),
                            onClick = {
                                val prompt = ChecklistEngine.buildMergeUpdatePrompt(toMerge.title, toMerge.body, addition)
                                mergeTarget = null
                                onMergeWithAssistant(prompt)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    TextButton(
                        text = "从剪贴板粘贴 AI 合并结果",
                        onClick = {
                            val clip = readClipboardText().trim()
                            if (clip.isNotEmpty()) {
                                mergedBody = clip
                            } else {
                                Toast.makeText(context, "剪贴板为空", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        value = mergedBody,
                        onValueChange = { mergedBody = it },
                        label = "合并后的新清单正文",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = { mergeTarget = null },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = "写回为 v${toMerge.version + 1}",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            enabled = mergedBody.isNotBlank(),
                            onClick = {
                                scope.launch {
                                    SavedChecklistRepository.saveRevision(
                                        context = context,
                                        title = toMerge.title,
                                        body = mergedBody,
                                        id = toMerge.id,
                                    )
                                    mergeTarget = null
                                    Toast.makeText(context, "已写回为 v${toMerge.version + 1}", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    val toDelete = deletingTarget
    if (toDelete != null) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = "删除清单",
            onDismissRequest = { deletingTarget = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "确定要删除清单「${toDelete.title}」及其全部 ${toDelete.version} 个历史版本吗？",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { deletingTarget = null },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "确认删除",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            scope.launch {
                                SavedChecklistRepository.delete(context, toDelete.id)
                                deletingTarget = null
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChecklistModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
        )
    }
}
