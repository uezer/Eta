package io.github.mangi.eta.ui.screens.teach

import android.app.Activity
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.School
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.teach.TeachPhase
import io.github.mangi.eta.agent.teach.TeachSession
import io.github.mangi.eta.agent.teach.TeachSessionManager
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
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
internal fun TeachScreen(
    onBack: () -> Unit,
    onOpenKnowledgeCatalog: () -> Unit,
) {
    val context = LocalContext.current
    val ui by TeachSessionManager.state.collectAsState()
    val scrollBehavior = MiuixScrollBehavior()
    val session = ui.session

    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(R.string.route_teach),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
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
                    onStart = { goal ->
                        if (TeachSessionManager.start(goal) == null) {
                            (context as? Activity)?.moveTaskToBack(true)
                        }
                    },
                )
                TeachPhase.RECORDING, TeachPhase.PAUSED -> TeachRecordingContent(
                    session = session,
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
}

@Composable
private fun TeachIntroContent(
    scrollBehavior: top.yukonga.miuix.kmp.basic.ScrollBehavior,
    onStart: (String) -> Unit,
) {
    var goal by remember { mutableStateOf("") }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .overScrollVertical(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.School,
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
                    TextField(
                        value = goal,
                        onValueChange = { goal = it },
                        label = stringResource(R.string.teach_goal_placeholder),
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3,
                    )
                    TextButton(
                        text = stringResource(R.string.teach_start_button),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = { onStart(goal) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        if (BuildConfig.DEBUG) {
            item(key = "debug_preview") {
                SmallTitle(stringResource(R.string.teach_debug_preview_title))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = "录制中",
                            onClick = { TeachSessionManager.loadDebugDemo(TeachPhase.RECORDING) },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = "审阅草稿",
                            onClick = { TeachSessionManager.loadDebugDemo(TeachPhase.REVIEWING) },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = "已学会",
                            onClick = { TeachSessionManager.loadDebugDemo(TeachPhase.SAVED) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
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
    scrollBehavior: top.yukonga.miuix.kmp.basic.ScrollBehavior,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .overScrollVertical(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
                                if (session.phase == TeachPhase.RECORDING) TeachSessionManager.pause()
                                else TeachSessionManager.resume()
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
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "${idx + 1}.",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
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
                    }
                    IconButton(onClick = { TeachSessionManager.removeStep(step.id) }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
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
            imageVector = Icons.Rounded.CheckCircle,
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
