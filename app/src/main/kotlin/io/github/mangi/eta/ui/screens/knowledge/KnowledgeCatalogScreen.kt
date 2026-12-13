package io.github.mangi.eta.ui.screens.knowledge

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import io.github.mangi.eta.agent.knowledge.AppKnowledgeStore
import io.github.mangi.eta.agent.knowledge.KnowledgeEntry
import io.github.mangi.eta.agent.knowledge.KnowledgeKind
import io.github.mangi.eta.agent.knowledge.KnowledgeSource
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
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
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.QuickNotes
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

private enum class KnowledgeFilter(val kind: KnowledgeKind?) {
    ALL(null),
    APPS(KnowledgeKind.APP),
    SITES(KnowledgeKind.SITE),
}

@Composable
internal fun KnowledgeCatalogScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember(context) { AppKnowledgeStore.getInstance(context) }
    val scrollBehavior = MiuixScrollBehavior()

    var filter by remember { mutableStateOf(KnowledgeFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var previewPrompt by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }
    var selectedEntry by remember { mutableStateOf<KnowledgeEntry?>(null) }
    var deletingEntry by remember { mutableStateOf<KnowledgeEntry?>(null) }
    var noteDraft by remember { mutableStateOf("") }

    val allEntries = remember(store, refreshTick) { store.allEntries() }
    val appCount = remember(allEntries) { allEntries.count { it.kind == KnowledgeKind.APP } }
    val siteCount = remember(allEntries) { allEntries.count { it.kind == KnowledgeKind.SITE } }
    val filteredEntries = remember(store, filter, searchQuery, refreshTick) {
        store.search(searchQuery, filter.kind)
    }
    val matchedPreview = remember(store, previewPrompt, refreshTick) {
        if (previewPrompt.isBlank()) emptyList() else store.matchTask(previewPrompt, limit = 2)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_knowledge_catalog),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                            contentDescription = stringResource(R.string.action_back),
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
            item(key = "overview") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.knowledge_summary_line, appCount, siteCount),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.knowledge_on_demand_hint),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KnowledgeFilterChip(
                                label = stringResource(R.string.knowledge_filter_all, allEntries.size),
                                selected = filter == KnowledgeFilter.ALL,
                                onClick = { filter = KnowledgeFilter.ALL },
                            )
                            KnowledgeFilterChip(
                                label = stringResource(R.string.knowledge_filter_apps, appCount),
                                selected = filter == KnowledgeFilter.APPS,
                                onClick = { filter = KnowledgeFilter.APPS },
                            )
                            KnowledgeFilterChip(
                                label = stringResource(R.string.knowledge_filter_sites, siteCount),
                                selected = filter == KnowledgeFilter.SITES,
                                onClick = { filter = KnowledgeFilter.SITES },
                            )
                        }
                    }
                }
            }

            item(key = "match_preview") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.knowledge_match_preview_title),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        TextField(
                            value = previewPrompt,
                            onValueChange = { previewPrompt = it },
                            label = stringResource(R.string.knowledge_match_preview_placeholder),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (previewPrompt.isNotBlank()) {
                            if (matchedPreview.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.knowledge_match_preview_empty),
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            } else {
                                Text(
                                    text = stringResource(
                                        R.string.knowledge_match_preview_hits,
                                        matchedPreview.joinToString("、") { "${it.display} (${it.name})" },
                                    ),
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "search_bar") {
                TextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = stringResource(R.string.knowledge_search_placeholder),
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                            contentDescription = null,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item(key = "list_title") {
                SmallTitle(stringResource(R.string.knowledge_entries_section, filteredEntries.size))
            }

            if (filteredEntries.isEmpty()) {
                item(key = "empty_search") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (searchQuery.isNotBlank()) "未找到与「${searchQuery.trim()}」匹配的知识条目" else "当前分类下暂无知识条目",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "可尝试更换应用名、包名、域名关键词，或清空筛选条件查看全部条目。",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            if (searchQuery.isNotBlank() || filter != KnowledgeFilter.ALL) {
                                TextButton(
                                    text = "清空筛选",
                                    onClick = {
                                        searchQuery = ""
                                        filter = KnowledgeFilter.ALL
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            } else {
                items(
                    items = filteredEntries,
                    key = { AppKnowledgeStore.keyOf(it.kind, it.name) },
                ) { entry ->
                    KnowledgeEntryCard(
                        entry = entry,
                        onClick = {
                            val resolved = store.resolveBody(entry)
                            selectedEntry = resolved
                            noteDraft = AppKnowledgeStore.readUserNote(context, entry.kind, entry.name)
                        },
                    )
                }
            }
        }
    }

    val current = selectedEntry
    if (current != null) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = "${current.display} (${current.name})",
            onDismissRequest = { selectedEntry = null },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val metaLine = buildList {
                    if (current.packages.isNotEmpty()) add("包名: ${current.packages.joinToString(", ")}")
                    if (current.domains.isNotEmpty()) add("域名: ${current.domains.joinToString(", ")}")
                    if (current.source == KnowledgeSource.LEARNED) add("教学/自学习")
                }.joinToString(" · ")
                if (metaLine.isNotEmpty()) {
                    Text(
                        text = metaLine,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                        .padding(10.dp),
                ) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item {
                            Text(
                                text = current.body.orEmpty().ifBlank { current.description },
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                TextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    label = stringResource(R.string.knowledge_user_note_label),
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 4,
                )
                if (current.source == KnowledgeSource.LEARNED) {
                    TextButton(
                        text = "删除此教学/自学习条目",
                        onClick = { deletingEntry = current },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { selectedEntry = null },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.action_save),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            AppKnowledgeStore.saveUserNote(context, current.kind, current.name, noteDraft)
                            refreshTick++
                            selectedEntry = null
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    val toDelete = deletingEntry
    if (toDelete != null) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = "删除自学习知识条目",
            onDismissRequest = { deletingEntry = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "确定要永久删除「${toDelete.display}」吗？删除后 Eta 将不再在同类任务中引用该条目。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { deletingEntry = null },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "确认删除",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            AppKnowledgeStore.deleteLearnedEntry(context, toDelete.kind, toDelete.name)
                            deletingEntry = null
                            selectedEntry = null
                            refreshTick++
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun KnowledgeFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun KnowledgeEntryCard(
    entry: KnowledgeEntry,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                painter = rememberSymbolPainter(
                    if (entry.kind == KnowledgeKind.APP) MiuixIcons.Symbol.GridView else MiuixIcons.Symbol.GlobalVpn,
                ),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = entry.display,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!entry.userNotes.isNullOrBlank()) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.QuickNotes),
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.primary,
                        )
                    }
                }
                Text(
                    text = entry.description.ifBlank { entry.name },
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val targetLine = when (entry.kind) {
                    KnowledgeKind.APP -> entry.packages.firstOrNull().orEmpty()
                    KnowledgeKind.SITE -> entry.domains.firstOrNull().orEmpty()
                }
                if (targetLine.isNotEmpty()) {
                    Spacer(Modifier.height(1.dp))
                    Text(
                        text = targetLine,
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
