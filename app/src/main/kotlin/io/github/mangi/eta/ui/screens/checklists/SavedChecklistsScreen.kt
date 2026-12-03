package io.github.mangi.eta.ui.screens.checklists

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_saved_checklists),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = {
                        editing = null
                        showEditor = true
                    }) {
                        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.checklist_new))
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
                                IconButton(onClick = { mergeTarget = item }) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MiuixTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { historyTarget = item }) {
                                    Icon(Icons.Rounded.History, contentDescription = null, tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                IconButton(onClick = {
                                    scope.launch { SavedChecklistRepository.delete(context, item.id) }
                                }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                            }
                            Text(
                                text = item.body,
                                fontSize = 13.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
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
                    .height(260.dp),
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
                            Text(
                                text = "v${rev.version} · ${rev.title}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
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
                        }
                    }
                }
            }
        }
    }

    val toMerge = mergeTarget
    if (toMerge != null) {
        var addition by remember(toMerge.id) { mutableStateOf("") }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.checklist_merge_title, toMerge.title),
            onDismissRequest = { mergeTarget = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
            }
        }
    }
}
