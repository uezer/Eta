package io.github.mangi.eta.ui.screens.conversations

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.conversation.ConversationOrgSummary
import io.github.mangi.eta.agent.conversation.ConversationOrganizationEngine
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.repository.ConversationOrganizationRepository
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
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
import top.yukonga.miuix.kmp.icon.symbol.Compress
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConversationProjectsScreen(
    onBack: () -> Unit,
    onOpenConversation: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior()
    val orgRows by remember(context) { ConversationOrganizationRepository.observeAll(context) }
        .collectAsState(initial = emptyList())

    var conversations by remember { mutableStateOf<List<ConversationOrgSummary>>(emptyList()) }
    var autoArchiveDays by remember { mutableIntStateOf(ConversationOrganizationRepository.getAutoArchiveDays(context)) }
    var selectedFilter by remember { mutableStateOf("__ALL__") }
    var lastArchiveCount by remember { mutableStateOf<Int?>(null) }
    var projectTarget by remember { mutableStateOf<ConversationOrgSummary?>(null) }
    var showCreateProjectDialog by remember { mutableStateOf(false) }
    var customProjects by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(orgRows) {
        val orgById = orgRows.associateBy { it.conversationId }
        val loaded = withContext(Dispatchers.IO) {
            EtaDatabase.get(context).conversationDao().conversations().map { meta ->
                val org = orgById[meta.id]
                ConversationOrgSummary(
                    id = meta.id,
                    title = meta.title.ifBlank { "未命名对话" },
                    updatedAtMs = meta.updatedAt,
                    isPinned = meta.isPinned,
                    projectName = org?.projectName,
                    archivedAtMs = org?.archivedAt,
                    restoredAtMs = org?.restoredAt,
                )
            }
        }
        conversations = loaded
    }

    val projects = remember(conversations, customProjects) {
        (ConversationOrganizationEngine.projectNames(conversations) + customProjects).distinct().sorted()
    }
    val activeConversations = remember(conversations) { conversations.filter { it.archivedAtMs == null } }
    val archivedCount = remember(conversations) { conversations.count { it.archivedAtMs != null } }
    val visibleList = remember(conversations, selectedFilter) {
        when (selectedFilter) {
            "__ALL__" -> conversations.filter { it.archivedAtMs == null }
            "__ARCHIVED__" -> conversations.filter { it.archivedAtMs != null }
            else -> conversations.filter { it.archivedAtMs == null && it.projectName == selectedFilter }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_conversation_projects),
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
                    IconButton(onClick = { showCreateProjectDialog = true }) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                            contentDescription = "新建项目分组",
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
            item(key = "auto_archive_card") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.auto_archive_title),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.auto_archive_desc),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ConversationOrganizationEngine.AUTO_ARCHIVE_DAYS.forEach { days ->
                                val selected = autoArchiveDays == days
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            if (selected) MiuixTheme.colorScheme.primary
                                            else MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        )
                                        .clickable {
                                            autoArchiveDays = days
                                            ConversationOrganizationRepository.setAutoArchiveDays(context, days)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = if (days == 0) "关闭" else "${days} 天",
                                        fontSize = 12.sp,
                                        color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = lastArchiveCount?.let { "本次自动归档 $it 条对话" } ?: "已归档 $archivedCount 条对话",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            TextButton(
                                text = "立即归档检查",
                                enabled = autoArchiveDays > 0,
                                onClick = {
                                    scope.launch {
                                        lastArchiveCount = ConversationOrganizationRepository.runAutoArchive(context)
                                    }
                                },
                            )
                        }
                    }
                }
            }

            item(key = "project_chips") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProjectChip("全部活跃", selectedFilter == "__ALL__") { selectedFilter = "__ALL__" }
                    projects.forEach { proj ->
                        ProjectChip(proj, selectedFilter == proj) { selectedFilter = proj }
                    }
                    ProjectChip("已归档 ($archivedCount)", selectedFilter == "__ARCHIVED__") { selectedFilter = "__ARCHIVED__" }
                }
            }

            item(key = "section") {
                SmallTitle("对话列表 (${visibleList.size})")
            }

            if (visibleList.isEmpty()) {
                item(key = "empty_visible") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val emptyTitle = when (selectedFilter) {
                                "__ALL__" -> "暂无活跃对话"
                                "__ARCHIVED__" -> "暂无已归档对话"
                                else -> "项目「$selectedFilter」下暂无对话"
                            }
                            val emptyDesc = when (selectedFilter) {
                                "__ALL__" -> "在主界面发起对话后，可在此按项目分组管理或设置自动归档。"
                                "__ARCHIVED__" -> "归档的旧对话会显示在这里，你可以随时一键恢复到活跃列表。"
                                else -> "你可以点击任意对话右侧的文件夹图标将其移入该项目，或切换查看全部活跃对话。"
                            }
                            Text(
                                text = emptyTitle,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = emptyDesc,
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            if (selectedFilter != "__ALL__") {
                                TextButton(
                                    text = "查看全部活跃对话",
                                    onClick = { selectedFilter = "__ALL__" },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            } else {
                items(visibleList, key = { it.id }) { item ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenConversation(item.id) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val sub = buildList {
                                    item.projectName?.let { add("项目：$it") }
                                    if (item.isPinned) add("已置顶")
                                    if (item.archivedAtMs != null) add("已归档")
                                }.joinToString(" · ")
                                if (sub.isNotEmpty()) {
                                    Text(
                                        text = sub,
                                        fontSize = 11.sp,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                }
                            }
                            IconButton(onClick = { projectTarget = item }) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Folder),
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    if (item.archivedAtMs == null) {
                                        ConversationOrganizationRepository.archive(context, item.id)
                                    } else {
                                        ConversationOrganizationRepository.restore(context, item.id)
                                    }
                                }
                            }) {
                                Icon(
                                    painter = rememberSymbolPainter(
                                        if (item.archivedAtMs == null) MiuixIcons.Symbol.Compress else MiuixIcons.Symbol.Import,
                                    ),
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

    if (showCreateProjectDialog) {
        var newProjectName by remember { mutableStateOf("") }
        var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = "新建项目分组",
            onDismissRequest = { showCreateProjectDialog = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = newProjectName,
                    onValueChange = { newProjectName = it },
                    label = "输入新项目名称",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (activeConversations.isNotEmpty()) {
                    Text(
                        text = "可选：立即归入该项目的对话",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        activeConversations.forEach { conv ->
                            val checked = conv.id in selectedIds
                            val toggle = {
                                selectedIds = if (checked) selectedIds - conv.id else selectedIds + conv.id
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = toggle)
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Checkbox(
                                    state = ToggleableState(checked),
                                    onClick = toggle,
                                )
                                Text(
                                    text = conv.title,
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { showCreateProjectDialog = false },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "创建分组",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        enabled = newProjectName.isNotBlank(),
                        onClick = {
                            val clean = newProjectName.trim()
                            scope.launch {
                                selectedIds.forEach { cid ->
                                    ConversationOrganizationRepository.assignProject(context, cid, clean)
                                }
                                if (clean !in customProjects) {
                                    customProjects = customProjects + clean
                                }
                                selectedFilter = clean
                                showCreateProjectDialog = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    val target = projectTarget
    if (target != null) {
        var projectDraft by remember(target.id) { mutableStateOf(target.projectName.orEmpty()) }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = "设置项目分组 · ${target.title}",
            onDismissRequest = { projectTarget = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = projectDraft,
                    onValueChange = { projectDraft = it },
                    label = "项目名称（留空则移出项目）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (projects.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        projects.forEach { existing ->
                            ProjectChip(existing, projectDraft.trim() == existing) {
                                projectDraft = existing
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { projectTarget = null },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.action_save),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            scope.launch {
                                ConversationOrganizationRepository.assignProject(context, target.id, projectDraft)
                                projectTarget = null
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
private fun ProjectChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
        )
    }
}
