package io.github.mangi.eta.ui.screens.teach

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.teach.TeachPhase
import io.github.mangi.eta.agent.teach.TeachSession
import io.github.mangi.eta.agent.teach.TeachSessionManager
import io.github.mangi.eta.agent.teach.TeachStep
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.BookCourseSchedule
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Error2
import top.yukonga.miuix.kmp.icon.symbol.Maintenance
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Security2
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

/**
 * 教学式学习（B2）页面，UI 结构与 4 阶段流向对齐 Mika `TeachScreen.kt`（Intro / Recording / Reviewing / Saved），
 * 视觉层采用 Eta 原生 Miuix KMP 组件。
 */
@Composable
internal fun TeachScreen(
    onBack: () -> Unit,
    onOpenKnowledgeCatalog: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val ui by TeachSessionManager.state.collectAsState()
    val scrollBehavior = MiuixScrollBehavior()
    val session = ui.session

    var a11yConnected by remember { mutableStateOf(TeachSessionManager.isAccessibilityConnected()) }
    var showDebugDialog by remember { mutableStateOf(false) }

    LaunchedEffect(context) {
        TeachSessionManager.restore(context)
        a11yConnected = TeachSessionManager.isAccessibilityConnected()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                a11yConnected = TeachSessionManager.isAccessibilityConnected()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openAccessibilitySettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_teach),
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
                    if (BuildConfig.DEBUG) {
                        IconButton(onClick = { showDebugDialog = true }) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Maintenance),
                                contentDescription = stringResource(R.string.teach_debug_preview_title),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
        ) {
            ui.noticeMessage?.let { notice ->
                Text(
                    text = notice,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            when (session?.phase) {
                null, TeachPhase.IDLE -> TeachIntroContent(
                    scrollBehavior = scrollBehavior,
                    a11yConnected = a11yConnected,
                    onOpenAccessibilitySettings = ::openAccessibilitySettings,
                    onStart = { goal ->
                        a11yConnected = TeachSessionManager.isAccessibilityConnected()
                        if (TeachSessionManager.start(goal, context) == null) {
                            (context as? Activity)?.moveTaskToBack(true)
                        }
                    },
                )
                TeachPhase.RECORDING, TeachPhase.PAUSED -> TeachRecordingContent(
                    session = session,
                    a11yConnected = a11yConnected,
                    onOpenAccessibilitySettings = ::openAccessibilitySettings,
                    onResumeSuccess = { (context as? Activity)?.moveTaskToBack(true) },
                    scrollBehavior = scrollBehavior,
                )
                TeachPhase.REVIEWING -> TeachReviewContent(
                    session = session,
                    scrollBehavior = scrollBehavior,
                    onAccept = { title, body ->
                        TeachSessionManager.acceptDraft(context, title, body)
                    },
                )
                TeachPhase.SAVED -> TeachSavedContent(
                    savedName = session.savedDisplayName ?: session.goal,
                    onOpenKnowledgeCatalog = onOpenKnowledgeCatalog,
                    onTeachAgain = { TeachSessionManager.discard() },
                )
            }
        }
    }

    if (BuildConfig.DEBUG && showDebugDialog) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.teach_debug_preview_title),
            onDismissRequest = { showDebugDialog = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    text = "预览：录制中",
                    onClick = {
                        TeachSessionManager.loadDebugDemo(TeachPhase.RECORDING)
                        showDebugDialog = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = "预览：审阅草稿",
                    onClick = {
                        TeachSessionManager.loadDebugDemo(TeachPhase.REVIEWING)
                        showDebugDialog = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = "预览：已学会",
                    onClick = {
                        TeachSessionManager.loadDebugDemo(TeachPhase.SAVED)
                        showDebugDialog = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = "重置回初始页",
                    onClick = {
                        TeachSessionManager.discard()
                        showDebugDialog = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun AccessibilityReadinessCard(
    onOpenAccessibilitySettings: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFFFF8F00).copy(alpha = 0.08f))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Error2),
                    contentDescription = null,
                    tint = Color(0xFFE65100),
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "尚未开启无障碍服务",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFE65100),
                )
            }
            Text(
                text = "示范录制需要 Eta 无障碍服务观察你在目标应用里的操作步骤。开启后返回本页将自动刷新状态。",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            TextButton(
                text = "前往开启无障碍服务",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = onOpenAccessibilitySettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun TeachIntroContent(
    scrollBehavior: top.yukonga.miuix.kmp.basic.ScrollBehavior,
    a11yConnected: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onStart: (String) -> Unit,
) {
    var goal by remember { mutableStateOf("") }
    var emptyError by remember { mutableStateOf(false) }
    var privacyExpanded by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .overScrollVertical(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!a11yConnected) {
            item(key = "a11y_banner") {
                AccessibilityReadinessCard(onOpenAccessibilitySettings = onOpenAccessibilitySettings)
            }
        }

        item(key = "hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.BookCourseSchedule),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = stringResource(R.string.teach_intro_title),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.teach_intro_subtitle),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            }
        }

        item(key = "steps_card") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TeachGuideRow(1, stringResource(R.string.teach_guide_step1_title), stringResource(R.string.teach_guide_step1_desc))
                    TeachGuideRow(2, stringResource(R.string.teach_guide_step2_title), stringResource(R.string.teach_guide_step2_desc))
                    TeachGuideRow(3, stringResource(R.string.teach_guide_step3_title), stringResource(R.string.teach_guide_step3_desc))
                }
            }
        }

        item(key = "goal_input") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (emptyError) {
                                    Modifier.border(
                                        width = 1.5.dp,
                                        color = MiuixTheme.colorScheme.error,
                                        shape = RoundedCornerShape(12.dp),
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        TextField(
                            value = goal,
                            onValueChange = {
                                goal = it
                                if (emptyError && it.isNotBlank()) emptyError = false
                                TeachSessionManager.clearNotice()
                            },
                            label = stringResource(R.string.teach_goal_placeholder),
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 3,
                        )
                    }
                    if (emptyError) {
                        Text(
                            text = "请先填写你想示范给 Eta 的目标后再开始。",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.error,
                        )
                    }
                    TextButton(
                        text = stringResource(R.string.teach_start_button),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            if (goal.isBlank()) {
                                emptyError = true
                            } else if (!a11yConnected) {
                                onOpenAccessibilitySettings()
                            } else {
                                emptyError = false
                                onStart(goal)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        item(key = "privacy_disclosure") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { privacyExpanded = !privacyExpanded }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Security2),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(16.dp),
                )
                Text(
                    text = if (privacyExpanded) {
                        "仅在你点击「开始示范」后的录制期间记录主屏控件名称与页面路径，密码框、验证码及包含敏感词的内容会自动脱敏且不落盘；副屏与 Eta 自身界面操作会被自动忽略，整理结果仅保存在本机知识库，可随时审阅或删除。（点击收起）"
                    } else {
                        "隐私说明：仅录制主屏操作，密码与验证码自动脱敏不落盘（点击查看详情）"
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun TeachGuideRow(num: Int, title: String, desc: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = num.toString(),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface)
            Text(text = desc, fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}

@Composable
private fun TeachRecordingContent(
    session: TeachSession,
    a11yConnected: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onResumeSuccess: () -> Unit,
    scrollBehavior: top.yukonga.miuix.kmp.basic.ScrollBehavior,
) {
    var annotatingStep by remember { mutableStateOf<TeachStep?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .overScrollVertical(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!a11yConnected) {
            item(key = "recording_a11y_banner") {
                AccessibilityReadinessCard(onOpenAccessibilitySettings = onOpenAccessibilitySettings)
            }
        }

        item(key = "status") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (session.phase == TeachPhase.RECORDING) {
                            stringResource(R.string.teach_recording_status, session.steps.size)
                        } else {
                            stringResource(R.string.teach_paused_status, session.steps.size)
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                    Text(
                        text = session.goal,
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            text = if (session.phase == TeachPhase.RECORDING) "暂停" else "继续",
                            onClick = {
                                if (session.phase == TeachPhase.RECORDING) {
                                    TeachSessionManager.pause()
                                } else if (TeachSessionManager.resume() == null) {
                                    onResumeSuccess()
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.teach_finish_button),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = { TeachSessionManager.finishAndDraft() },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    TextButton(
                        text = stringResource(R.string.teach_discard_button),
                        onClick = { TeachSessionManager.discard() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        itemsIndexed(session.steps, key = { _, step -> step.id }) { idx, step ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${idx + 1}.",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        val label = when {
                            step.sensitiveOmitted -> "[敏感内容已脱敏]"
                            !step.nodeName.isNullOrBlank() -> step.nodeName
                            !step.viewId.isNullOrBlank() -> step.viewId
                            else -> step.packageName.orEmpty()
                        }
                        Text(
                            text = "${step.kind.zhLabel} · $label",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        step.packageName?.let { pkg ->
                            Text(
                                text = pkg,
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        step.note?.takeIf { it.isNotBlank() }?.let { note ->
                            Text(
                                text = "备注：$note",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                    }
                    IconButton(onClick = { annotatingStep = step }) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Edit),
                            contentDescription = "编辑步骤备注",
                            tint = MiuixTheme.colorScheme.primary,
                        )
                    }
                    IconButton(onClick = { TeachSessionManager.removeStep(step.id) }) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                            contentDescription = "移除步骤",
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }

    val targetStep = annotatingStep
    if (targetStep != null) {
        var noteDraft by remember(targetStep.id) { mutableStateOf(targetStep.note.orEmpty()) }
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = "步骤备注 · ${targetStep.kind.zhLabel}",
            onDismissRequest = { annotatingStep = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    label = "补充这一步的注意事项（留空则清除备注）",
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { annotatingStep = null },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.action_save),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            if (TeachSessionManager.annotateStep(targetStep.id, noteDraft)) {
                                annotatingStep = null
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
private fun TeachReviewContent(
    session: TeachSession,
    scrollBehavior: top.yukonga.miuix.kmp.basic.ScrollBehavior,
    onAccept: (String, String) -> Unit,
) {
    val draft = session.draft ?: return
    var title by remember(draft.slug) { mutableStateOf(draft.displayTitle) }
    var body by remember(draft.slug) { mutableStateOf(draft.markdownBody) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .overScrollVertical(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "review_card") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.teach_review_title),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    draft.targetPackage?.let { pkg ->
                        Text(
                            text = "关联应用包名：$pkg",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    TextField(
                        value = title,
                        onValueChange = { title = it },
                        label = stringResource(R.string.teach_draft_title_label),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextField(
                        value = body,
                        onValueChange = { body = it },
                        label = stringResource(R.string.teach_draft_body_label),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(
                            text = stringResource(R.string.teach_discard_button),
                            onClick = { TeachSessionManager.discard() },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.teach_accept_button),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = { onAccept(title, body) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TeachSavedContent(
    savedName: String,
    onOpenKnowledgeCatalog: () -> Unit,
    onTeachAgain: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
            contentDescription = null,
            tint = MiuixTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.teach_saved_title),
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.teach_saved_subtitle, savedName),
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TextButton(
                text = stringResource(R.string.teach_again_button),
                onClick = onTeachAgain,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = stringResource(R.string.teach_view_knowledge_button),
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = onOpenKnowledgeCatalog,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
