package io.github.mangi.eta.ui.screens.calls

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.calls.AiCallStore
import io.github.mangi.eta.calls.CallHistoryEntry
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.DateFormat
import java.util.Date

private enum class CallHistoryFilter(val label: String) {
    ALL("全部"),
    INCOMING("来电"),
    OUTGOING("外呼"),
    NEEDS_SUMMARY("待总结"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CallHistoryTabContent(
    history: List<CallHistoryEntry>,
    summarizingId: String?,
    onSummarize: (CallHistoryEntry) -> Unit,
    onUpdateDraft: (CallHistoryEntry, String) -> Unit,
    onSendSms: (CallHistoryEntry, String) -> Unit,
    onReuseNumber: (String, String) -> Unit,
    onDeleteRecord: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    var filter by rememberSaveable { mutableStateOf(CallHistoryFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<CallHistoryEntry?>(null) }
    var pendingClear by remember { mutableStateOf(false) }

    val filtered = remember(history, filter, query) {
        val text = query.trim()
        val digits = text.filter(Char::isDigit).takeIf {
            it.isNotEmpty() && text.all { ch -> ch.isDigit() || ch in "+ ().-" }
        }
        history.filter { entry ->
            val matchesFilter = when (filter) {
                CallHistoryFilter.ALL -> true
                CallHistoryFilter.INCOMING -> entry.direction != "outgoing"
                CallHistoryFilter.OUTGOING -> entry.direction == "outgoing"
                CallHistoryFilter.NEEDS_SUMMARY -> entry.summary.isBlank()
            }
            if (!matchesFilter) return@filter false
            if (text.isEmpty()) return@filter true
            val directionLabel = if (entry.direction == "outgoing") "外呼" else "来电"
            entry.number.contains(text, ignoreCase = true) ||
                (digits != null && entry.number.filter(Char::isDigit).contains(digits)) ||
                directionLabel.contains(text, ignoreCase = true) ||
                entry.summary.contains(text, ignoreCase = true) ||
                entry.transcript.contains(text, ignoreCase = true) ||
                entry.followUpDraft.contains(text, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("call-page-history"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (history.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CallIconTile(icon = Icons.Rounded.Call, tone = CallTileTone.Neutral)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "暂无通话记录",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "接听或拨打完成后，通话要点、逐字稿与跟进短信草稿会显示在这里。",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = colors.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            return@Column
        }

        // 搜索框 + 筛选胶囊
        TextField(
            value = query,
            onValueChange = {
                query = it
                showAll = false
            },
            label = "搜索号码、要点、逐字稿或短信草稿",
            singleLine = true,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 10.dp).size(18.dp),
                )
            },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(
                        onClick = {
                            query = ""
                            showAll = false
                            expandedId = null
                        },
                        modifier = Modifier.testTag("call-history-clear-search"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "清空搜索",
                            tint = colors.onSurfaceVariantSummary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            } else null,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("call-history-search"),
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CallHistoryFilter.entries.forEach { choice ->
                CallSelectChip(
                    label = choice.label,
                    selected = filter == choice,
                    onClick = {
                        filter = choice
                        showAll = false
                    },
                    modifier = Modifier.testTag("call-history-filter-${choice.name.lowercase()}"),
                )
            }
        }

        if (filtered.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "没有匹配的通话记录",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                    )
                    Button(
                        onClick = {
                            query = ""
                            filter = CallHistoryFilter.ALL
                            showAll = false
                            expandedId = null
                        },
                        modifier = Modifier.testTag("call-history-reset-filters"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text("重置筛选条件", fontSize = 13.sp)
                    }
                }
            }
        } else {
            val visible = if (showAll) filtered else filtered.take(3)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    visible.forEachIndexed { index, entry ->
                        if (index > 0) {
                            HorizontalDivider(color = colors.dividerLine.copy(alpha = 0.65f))
                        }
                        CallHistoryExpandableRow(
                            entry = entry,
                            expanded = expandedId == entry.id,
                            summarizing = summarizingId == entry.id,
                            onToggleExpand = {
                                expandedId = if (expandedId == entry.id) null else entry.id
                            },
                            onSummarize = { onSummarize(entry) },
                            onUpdateDraft = { updated -> onUpdateDraft(entry, updated) },
                            onSendSms = { draft -> onSendSms(entry, draft) },
                            onReuseNumber = { onReuseNumber(entry.number, entry.summary) },
                            onRequestDelete = { pendingDelete = entry },
                        )
                    }
                    if (filtered.size > 3) {
                        HorizontalDivider(color = colors.dividerLine.copy(alpha = 0.65f))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { showAll = !showAll }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (showAll) "收起部分记录" else "展开全部 ${filtered.size} 条记录",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.primary,
                            )
                        }
                    }
                }
            }
        }

        // 清空全部记录放在列表最底部（危险操作隔离，与 Mika 一致）
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { pendingClear = true }
                    .padding(horizontal = 14.dp, vertical = 13.dp)
                    .testTag("call-history-clear"),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CallIconTile(icon = Icons.Rounded.DeleteOutline, tone = CallTileTone.Danger)
                Text(
                    text = "清空全部通话记录",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.error,
                )
            }
        }
    }

    // 删除单条记录确认弹窗
    val deletingEntry = pendingDelete
    GlassDialog(
        show = deletingEntry != null,
        title = "删除通话记录",
        summary = deletingEntry?.let { "确定删除 ${it.number} 的通话记录、AI 总结与短信草稿吗？删除后无法恢复。" },
        backdrop = currentGlassOverlayBackdrop(),
        onDismissRequest = { pendingDelete = null },
    ) {
        DialogActions(
            confirmText = "删除",
            destructive = true,
            onCancel = { pendingDelete = null },
            onConfirm = {
                val id = deletingEntry?.id
                pendingDelete = null
                if (id != null) {
                    if (expandedId == id) expandedId = null
                    onDeleteRecord(id)
                }
            },
        )
    }

    // 清空全部记录确认弹窗
    GlassDialog(
        show = pendingClear,
        title = "清空全部通话记录",
        summary = "将永久删除全部 ${history.size} 条本地通话记录、逐字稿与跟进短信草稿，无法恢复。",
        backdrop = currentGlassOverlayBackdrop(),
        onDismissRequest = { pendingClear = false },
    ) {
        DialogActions(
            confirmText = "全部清空",
            destructive = true,
            onCancel = { pendingClear = false },
            onConfirm = {
                pendingClear = false
                expandedId = null
                onClearHistory()
            },
        )
    }
}

@Composable
private fun CallHistoryExpandableRow(
    entry: CallHistoryEntry,
    expanded: Boolean,
    summarizing: Boolean,
    onToggleExpand: () -> Unit,
    onSummarize: () -> Unit,
    onUpdateDraft: (String) -> Unit,
    onSendSms: (String) -> Unit,
    onReuseNumber: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val incoming = entry.direction != "outgoing"
    val tone = if (incoming) CallTileTone.Ok else CallTileTone.Primary
    val directionText = if (incoming) "来电" else "外呼"
    val shortTime = remember(entry.startedAtMs) { formatCallShortTime(entry.startedAtMs) }
    val fullTime = remember(entry.startedAtMs) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.startedAtMs))
    }
    var showTranscript by rememberSaveable(entry.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("call-history-item-${entry.id}"),
    ) {
        // 折叠态行头
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onToggleExpand)
                .heightIn(min = 64.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CallIconTile(
                icon = if (incoming) Icons.Rounded.Call else Icons.Rounded.Phone,
                tone = tone,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = entry.summary.ifBlank { "\u2066${entry.number}\u2069" },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CallStatusPill(
                        text = directionText,
                        tone = tone,
                        showDot = true,
                    )
                    if (entry.summary.isNotBlank()) {
                        Text(
                            text = "\u2066${entry.number}\u2069",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Text(
                            text = formatCallDuration(entry.durationSec),
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary,
                            maxLines = 1,
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (entry.summary.isBlank()) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(colors.primary, CircleShape),
                    )
                }
                Text(
                    text = shortTime,
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                )
                CallExpandPill(expanded = expanded)
            }
        }

        // 展开态详情
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HorizontalDivider(color = colors.dividerLine.copy(alpha = 0.5f))

                // 1. 通话元信息卡片
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceContainerHigh.copy(alpha = 0.72f))
                        .border(BorderStroke(1.dp, colors.dividerLine.copy(alpha = 0.6f)), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SelectionContainer(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = if (incoming) Icons.Rounded.Call else Icons.Rounded.Phone,
                                    contentDescription = null,
                                    tint = callToneColor(tone),
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "\u2066${entry.number}\u2069",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface,
                                )
                            }
                        }
                        CallStatusPill(
                            text = "$directionText · ${formatCallDuration(entry.durationSec)}",
                            tone = CallTileTone.Neutral,
                        )
                    }
                    Text(
                        text = "通话时间：$fullTime",
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariantSummary,
                    )
                }

                // 2. AI 总结要点卡片
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceContainerHigh.copy(alpha = 0.72f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "AI 通话要点",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                            )
                        }
                        TextButton(
                            text = when {
                                summarizing -> "总结中…"
                                entry.summary.isBlank() -> "生成总结"
                                else -> "重新总结"
                            },
                            onClick = onSummarize,
                            enabled = !summarizing,
                            modifier = Modifier.testTag("call-summary-retry"),
                        )
                    }
                    if (entry.summary.isNotBlank()) {
                        SelectionContainer {
                            Text(
                                text = entry.summary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = colors.onSurface,
                            )
                        }
                    } else {
                        Text(
                            text = if (summarizing) "正在调用模型提炼通话要点并生成跟进短信草稿…" else "尚未生成 AI 总结，点击右上角「生成总结」即可提炼要点与短信草稿。",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = colors.onSurfaceVariantSummary,
                        )
                    }
                }

                // 3. 可折叠「原始通话逐字稿」手风琴卡片
                val transcriptLines = remember(entry.transcript) {
                    entry.transcript.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
                }
                CallAccordionCard(
                    icon = Icons.Rounded.ChatBubble,
                    title = "原始通话逐字稿",
                    expanded = showTranscript,
                    trailingText = if (transcriptLines.isEmpty()) "无内容" else "${transcriptLines.size} 句",
                    testTag = "call-record-transcript-toggle",
                    onToggle = { showTranscript = !showTranscript },
                ) {
                    if (transcriptLines.isEmpty()) {
                        Text(
                            text = "本次通话未记录到文字逐字稿。",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary,
                            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                        )
                    } else {
                        SelectionContainer {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                transcriptLines.forEach { rawLine ->
                                    val sepIdx = rawLine.indexOfAny(charArrayOf('：', ':'))
                                    if (sepIdx in 1..12) {
                                        val speaker = rawLine.substring(0, sepIdx).trim()
                                        val body = rawLine.substring(sepIdx + 1).trim()
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = speaker,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (speaker.contains("Eta", ignoreCase = true)) colors.primary else colors.onSurfaceVariantSummary,
                                            )
                                            Text(
                                                text = body,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp,
                                                color = colors.onSurface,
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = rawLine,
                                            fontSize = 13.sp,
                                            lineHeight = 18.sp,
                                            color = colors.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. 200 字内实时字数统计的可编辑跟进短信草稿 + 一键复制 + smsto: 一键发送
                CallFollowUpDraftCard(
                    entryId = entry.id,
                    initialDraft = entry.followUpDraft,
                    onUpdateDraft = onUpdateDraft,
                    onCopyDraft = { draft ->
                        context.getSystemService(ClipboardManager::class.java)?.let { clipboard ->
                            clipboard.setPrimaryClip(ClipData.newPlainText("跟进短信草稿", draft))
                            Toast.makeText(context, "已复制跟进短信草稿", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onSendSms = onSendSms,
                )

                // 5. 底部记录操作：复用号码外呼 / 删除记录
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = onReuseNumber,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("call-record-reuse"),
                    ) {
                        Text("复用号码外呼", fontSize = 12.sp)
                    }
                    TextButton(
                        text = "删除记录",
                        onClick = onRequestDelete,
                        colors = ButtonDefaults.textButtonColors(textColor = colors.error),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("call-history-delete"),
                    )
                }
            }
        }
    }
}

@Composable
private fun CallFollowUpDraftCard(
    entryId: String,
    initialDraft: String,
    onUpdateDraft: (String) -> Unit,
    onCopyDraft: (String) -> Unit,
    onSendSms: (String) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    var draftText by remember(entryId, initialDraft) { mutableStateOf(initialDraft) }
    val count = draftText.length
    val maxChars = AiCallStore.MAX_FOLLOWUP_CHARS
    val nearLimit = count >= maxChars - 20

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceContainerHigh.copy(alpha = 0.72f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Notes,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = "跟进短信草稿",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
            }
            Text(
                text = "$count / $maxChars",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = if (nearLimit) CallWarnColor else colors.onSurfaceVariantSummary,
                modifier = Modifier.testTag("call-draft-counter"),
            )
        }

        TextField(
            value = draftText,
            onValueChange = { raw ->
                val clipped = raw.take(maxChars)
                draftText = clipped
                onUpdateDraft(clipped)
            },
            label = "可自由修改，确认后一键带入系统短信发送…",
            minLines = 2,
            maxLines = 6,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("call-draft-input"),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { onCopyDraft(draftText) },
                enabled = draftText.isNotBlank(),
                modifier = Modifier
                    .weight(1f)
                    .testTag("call-draft-copy"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Text("复制草稿", fontSize = 12.sp)
            }
            Button(
                onClick = { onSendSms(draftText) },
                enabled = draftText.isNotBlank(),
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier
                    .weight(1.25f)
                    .testTag("call-draft-send-sms"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sms,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Text("发短信跟进", fontSize = 12.sp)
            }
        }
    }
}
