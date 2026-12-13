/*
 * Phase 9 (H8) 「Eta 知道了什么」独立子页，对齐 Mika ProactiveLearnScreen.kt：
 * - 索引页 → 每日摘要 / 已归纳话题 / 常联系来源 / 遗忘与清除 栈式导航（BackHandler 逐级返回）
 * - 真实绑定 ProactiveTriageStore & ProactiveLlmDistiller
 * - 严格使用 Miuix KMP + Compose Foundation/UI，不引入 Material3
 */
package io.github.mangi.eta.ui.screens.proactive

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.proactive.NoticeTier
import io.github.mangi.eta.proactive.ProactiveLlmDistiller
import io.github.mangi.eta.proactive.ProactiveState
import io.github.mangi.eta.proactive.ProactiveTriageStore
import io.github.mangi.eta.proactive.TriagedNotice
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Bookmark
import top.yukonga.miuix.kmp.icon.symbol.Contacts
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Date

internal enum class EtaKnowPage {
    DailyDigest,
    Topics,
    Contacts,
    Clear,
}

@Composable
internal fun ProactiveLearnScreen(
    store: ProactiveTriageStore,
    appLabels: Map<String, String>,
    initialPage: EtaKnowPage? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    val timeFormat = remember(context) { DateFormat.getTimeFormat(context) }

    var stack by remember(initialPage) {
        mutableStateOf(if (initialPage != null) listOf(initialPage) else emptyList())
    }
    var distilling by remember { mutableStateOf(false) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var confirmClearTopics by remember { mutableStateOf(false) }
    var confirmClearContacts by remember { mutableStateOf(false) }

    val navigateUp: () -> Unit = {
        if (stack.isEmpty()) onBack() else stack = stack.dropLast(1)
    }
    val openPage: (EtaKnowPage) -> Unit = { page ->
        stack = stack + page
    }
    val labelOf: (String) -> String = { pkg -> appLabels[pkg] ?: pkg }

    BackHandler(onBack = navigateUp)

    when (stack.lastOrNull()) {
        null -> LearnIndexPage(
            state = state,
            onOpen = openPage,
            onBack = navigateUp,
        )
        EtaKnowPage.DailyDigest -> LearnDailyDigestPage(
            state = state,
            distilling = distilling,
            labelOf = labelOf,
            timeFormat = timeFormat,
            onDistill = {
                if (distilling) return@LearnDailyDigestPage
                distilling = true
                scope.launch {
                    val digest = ProactiveLlmDistiller.distillDailyDigest(state.notices)
                    store.updateDigest(digest)
                    distilling = false
                }
            },
            onClearDigest = { store.updateDigest("") },
            onBack = navigateUp,
        )
        EtaKnowPage.Topics -> LearnTopicsPage(
            state = state,
            labelOf = labelOf,
            onForgetTopic = { store.removeTopic(it) },
            onBack = navigateUp,
        )
        EtaKnowPage.Contacts -> LearnContactsPage(
            state = state,
            labelOf = labelOf,
            timeFormat = timeFormat,
            onForgetContact = { store.removeContact(it) },
            onBack = navigateUp,
        )
        EtaKnowPage.Clear -> LearnClearPage(
            state = state,
            onClearTopics = { confirmClearTopics = true },
            onClearContacts = { confirmClearContacts = true },
            onClearDigest = { store.updateDigest("") },
            onClearAll = { confirmClearAll = true },
            onBack = navigateUp,
        )
    }

    val backdrop = currentGlassOverlayBackdrop()

    GlassDialog(
        show = confirmClearAll,
        backdrop = backdrop,
        title = "全部遗忘？",
        summary = "将清除所有已归纳话题（${state.learnedTopics.size} 个）、常联系来源（${state.observedContacts.size} 位）以及今日摘要。已接收的原始通知记录与屏蔽列表不受影响。",
        onDismissRequest = { confirmClearAll = false },
    ) {
        DialogActions(
            confirmText = "全部遗忘",
            destructive = true,
            onCancel = { confirmClearAll = false },
            onConfirm = {
                state.learnedTopics.toList().forEach(store::removeTopic)
                state.observedContacts.toList().forEach(store::removeContact)
                store.updateDigest("")
                confirmClearAll = false
            },
        )
    }

    GlassDialog(
        show = confirmClearTopics,
        backdrop = backdrop,
        title = "清空已归纳话题？",
        summary = "将遗忘当前全部 ${state.learnedTopics.size} 个话题，后续收到新通知时仍会重新归纳。",
        onDismissRequest = { confirmClearTopics = false },
    ) {
        DialogActions(
            confirmText = "清空",
            destructive = true,
            onCancel = { confirmClearTopics = false },
            onConfirm = {
                state.learnedTopics.toList().forEach(store::removeTopic)
                confirmClearTopics = false
            },
        )
    }

    GlassDialog(
        show = confirmClearContacts,
        backdrop = backdrop,
        title = "清空常联系来源？",
        summary = "将遗忘当前全部 ${state.observedContacts.size} 位联系人记录。",
        onDismissRequest = { confirmClearContacts = false },
    ) {
        DialogActions(
            confirmText = "清空",
            destructive = true,
            onCancel = { confirmClearContacts = false },
            onConfirm = {
                state.observedContacts.toList().forEach(store::removeContact)
                confirmClearContacts = false
            },
        )
    }
}

@Composable
private fun LearnIndexPage(
    state: ProactiveState,
    onOpen: (EtaKnowPage) -> Unit,
    onBack: () -> Unit,
) {
    ScaffoldPage(
        title = "Eta 知道了什么",
        onBack = onBack,
    ) {
        item(key = "digest_section") {
            SmallTitle("每日摘要")
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                val digestPreview = when {
                    state.dailyDigest.isNotBlank() -> state.dailyDigest.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                    state.notices.isNotEmpty() -> "今日已收到 ${state.notices.size} 条通知，点击提炼摘要"
                    else -> "暂无摘要"
                }
                ArrowPreference(
                    title = "今天",
                    summary = digestPreview,
                    onClick = { onOpen(EtaKnowPage.DailyDigest) },
                )
            }
        }

        item(key = "topics_contacts_section") {
            SmallTitle("话题与联系人")
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                ArrowPreference(
                    title = "已归纳话题",
                    summary = "共 ${state.learnedTopics.size} 个",
                    onClick = { onOpen(EtaKnowPage.Topics) },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "常联系来源",
                    summary = "共 ${state.observedContacts.size} 位",
                    onClick = { onOpen(EtaKnowPage.Contacts) },
                )
            }
        }

        item(key = "clear_section") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                ArrowPreference(
                    title = "遗忘与清除",
                    summary = "按分类清空或一键遗忘所有归纳内容",
                    onClick = { onOpen(EtaKnowPage.Clear) },
                )
            }
        }

        item(key = "index_footer") {
            FooterHint(
                "所有话题、联系人与摘要均保存在本机。关闭主动感知总开关后，已归纳出的内容仍会保留，你可以随时在这里查看或遗忘删除。",
            )
        }
    }
}

@Composable
private fun LearnDailyDigestPage(
    state: ProactiveState,
    distilling: Boolean,
    labelOf: (String) -> String,
    timeFormat: java.text.DateFormat,
    onDistill: () -> Unit,
    onClearDigest: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val urgentCount = remember(state.notices) { state.notices.count { it.tier == NoticeTier.URGENT } }
    val actionableCount = remember(state.notices) { state.notices.count { it.tier == NoticeTier.ACTIONABLE } }

    ScaffoldPage(
        title = "今天",
        onBack = onBack,
    ) {
        item(key = "digest_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(top = 8.dp, bottom = 12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "今日消息摘要",
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "基于 ${state.notices.size} 条通知（紧急 $urgentCount · 稍后处理 $actionableCount）",
                                style = MiuixTheme.textStyles.footnote1,
                                color = colors.onSurfaceVariantSummary,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onDistill,
                            enabled = !distilling && state.notices.isNotEmpty(),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            if (distilling) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    InfiniteProgressIndicator(size = 14.dp)
                                    Text("提炼中…", style = MiuixTheme.textStyles.button)
                                }
                            } else {
                                Text(
                                    text = if (state.dailyDigest.isBlank()) "立即提炼" else "重新提炼",
                                    style = MiuixTheme.textStyles.button,
                                )
                            }
                        }
                    }

                    HorizontalDivider()

                    if (state.dailyDigest.isBlank()) {
                        Text(
                            text = if (state.notices.isEmpty()) {
                                "今天还没有可归纳的通知记录。"
                            } else {
                                "尚未生成今日摘要。点击「立即提炼」，由当前主模型从今日重要通知中归纳 3–5 条要点。"
                            },
                            style = MiuixTheme.textStyles.body2,
                            color = colors.onSurfaceVariantSummary,
                        )
                    } else {
                        Text(
                            text = state.dailyDigest,
                            style = MiuixTheme.textStyles.body2,
                            color = colors.onSurface,
                        )
                    }
                }
                if (state.dailyDigest.isNotBlank()) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent(
                        title = "清空今日摘要",
                        titleColor = BasicComponentDefaults.titleColor(color = colors.error),
                        onClick = onClearDigest,
                    )
                }
            }
        }

        item(key = "basis_title") {
            SmallTitle("依据的通知记录（${state.notices.size}）")
        }

        item(key = "basis_list") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                if (state.notices.isEmpty()) {
                    ListEmptyState(
                        title = "暂无通知依据",
                        summary = "开启主动感知并收到通知后，这里会列出参与归纳的原始记录。",
                    )
                } else {
                    state.notices.take(25).forEachIndexed { index, notice ->
                        if (index > 0) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                        DigestBasisRow(
                            notice = notice,
                            appLabel = labelOf(notice.packageName),
                            timeText = timeFormat.format(Date(notice.atMs)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DigestBasisRow(
    notice: TriagedNotice,
    appLabel: String,
    timeText: String,
) {
    val colors = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$appLabel · $timeText",
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            NoticeTierBadge(tier = notice.tier)
        }
        if (notice.title.isNotBlank()) {
            Text(
                text = notice.title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (notice.body.isNotBlank()) {
            Text(
                text = notice.body,
                style = MiuixTheme.textStyles.body2,
                color = colors.onSurfaceVariantSummary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LearnTopicsPage(
    state: ProactiveState,
    labelOf: (String) -> String,
    onForgetTopic: (String) -> Unit,
    onBack: () -> Unit,
) {
    ScaffoldPage(
        title = "已归纳话题",
        onBack = onBack,
    ) {
        item(key = "topics_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(top = 8.dp, bottom = 12.dp),
            ) {
                if (state.learnedTopics.isEmpty()) {
                    ListEmptyState(
                        title = "暂无已归纳话题",
                        summary = "Eta 会从快递、会议、外卖、账单等通知中自动提取你关注的主题。",
                        icon = MiuixIcons.Symbol.Bookmark,
                    )
                } else {
                    state.learnedTopics.forEachIndexed { index, topic ->
                        if (index > 0) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                        val relatedNotices = remember(state.notices, topic) {
                            state.notices.filter { noticeMatchesTopic(it, topic) }
                        }
                        val sourceApps = relatedNotices.map { labelOf(it.packageName) }.distinct().take(3)
                        val detail = when {
                            relatedNotices.isNotEmpty() ->
                                "关联 ${relatedNotices.size} 条通知" +
                                    if (sourceApps.isNotEmpty()) " · ${sourceApps.joinToString("、")}" else ""
                            else -> "来自历史通知归纳"
                        }
                        BasicComponent(
                            title = topic,
                            summary = detail,
                            endActions = {
                                TextButton(
                                    text = "遗忘",
                                    minWidth = 0.dp,
                                    minHeight = 32.dp,
                                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    onClick = { onForgetTopic(topic) },
                                )
                            },
                        )
                    }
                }
            }
        }
        item(key = "topics_footer") {
            FooterHint("话题名称按纯文字显示。点击「遗忘」会立即从本地移除该话题。")
        }
    }
}

@Composable
private fun LearnContactsPage(
    state: ProactiveState,
    labelOf: (String) -> String,
    timeFormat: java.text.DateFormat,
    onForgetContact: (String) -> Unit,
    onBack: () -> Unit,
) {
    ScaffoldPage(
        title = "常联系来源",
        onBack = onBack,
    ) {
        item(key = "contacts_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(top = 8.dp, bottom = 12.dp),
            ) {
                if (state.observedContacts.isEmpty()) {
                    ListEmptyState(
                        title = "暂无常联系来源",
                        summary = "收到联系人或服务通知后，Eta 会在这里记录你常互动的来源。",
                        icon = MiuixIcons.Symbol.Contacts,
                    )
                } else {
                    state.observedContacts.forEachIndexed { index, contact ->
                        if (index > 0) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                        val matched = remember(state.notices, contact) {
                            state.notices.filter { it.title.trim() == contact }
                        }
                        val latest = matched.firstOrNull()
                        val detail = if (latest != null) {
                            "${labelOf(latest.packageName)} · 近期 ${matched.size} 条 · 最近 ${timeFormat.format(Date(latest.atMs))}"
                        } else {
                            "来自历史通知记录"
                        }
                        BasicComponent(
                            title = contact,
                            summary = detail,
                            endActions = {
                                TextButton(
                                    text = "遗忘",
                                    minWidth = 0.dp,
                                    minHeight = 32.dp,
                                    insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    onClick = { onForgetContact(contact) },
                                )
                            },
                        )
                    }
                }
            }
        }
        item(key = "contacts_footer") {
            FooterHint("仅从已读取的通知标题中提取常联系来源，不会读取系统通讯录。点击「遗忘」可随时移除。")
        }
    }
}

@Composable
private fun LearnClearPage(
    state: ProactiveState,
    onClearTopics: () -> Unit,
    onClearContacts: () -> Unit,
    onClearDigest: () -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val hasAnything = state.learnedTopics.isNotEmpty() ||
        state.observedContacts.isNotEmpty() ||
        state.dailyDigest.isNotBlank()

    ScaffoldPage(
        title = "遗忘与清除",
        onBack = onBack,
    ) {
        item(key = "clear_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(top = 8.dp, bottom = 12.dp),
            ) {
                BasicComponent(
                    title = "全部遗忘",
                    summary = "一次性清空话题、联系人与今日摘要",
                    titleColor = BasicComponentDefaults.titleColor(
                        color = if (hasAnything) colors.error else colors.disabledOnSecondaryVariant,
                    ),
                    enabled = hasAnything,
                    onClick = onClearAll,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                BasicComponent(
                    title = "清空已归纳话题",
                    summary = if (state.learnedTopics.isEmpty()) "当前为空" else "共 ${state.learnedTopics.size} 个",
                    enabled = state.learnedTopics.isNotEmpty(),
                    onClick = onClearTopics,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                BasicComponent(
                    title = "清空常联系来源",
                    summary = if (state.observedContacts.isEmpty()) "当前为空" else "共 ${state.observedContacts.size} 位",
                    enabled = state.observedContacts.isNotEmpty(),
                    onClick = onClearContacts,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                BasicComponent(
                    title = "清空今日摘要",
                    summary = if (state.dailyDigest.isBlank()) "当前为空" else "删除当前已提炼的摘要正文",
                    enabled = state.dailyDigest.isNotBlank(),
                    onClick = onClearDigest,
                )
            }
        }
        item(key = "clear_footer") {
            FooterHint("清除操作仅影响 Eta 本地已归纳的内容，不会撤回已发送的对话，也不会更改你在系统中的通知使用权设置。")
        }
    }
}

private fun noticeMatchesTopic(notice: TriagedNotice, topic: String): Boolean {
    val text = "${notice.title} ${notice.body}"
    return when (topic) {
        "快递物流" -> text.contains("快递") || text.contains("丰巢") || text.contains("顺丰")
        "工作会议" -> text.contains("会议") || text.contains("评审")
        "餐饮外卖" -> text.contains("外卖") || text.contains("咖啡")
        "财务账单" -> text.contains("账单") || text.contains("消费")
        else -> text.contains(topic)
    }
}
