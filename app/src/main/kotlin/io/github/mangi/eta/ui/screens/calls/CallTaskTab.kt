package io.github.mangi.eta.ui.screens.calls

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.calls.AiCallConfig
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
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Key
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.NewMessage
import top.yukonga.miuix.kmp.icon.symbol.Phone
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val MAX_GOAL_CHARS = 240
private const val MAX_QUESTIONS = 6
private const val MAX_QUESTION_CHARS = 120
private const val MAX_CONTEXT_CHARS = 400
private const val MAX_CONSTRAINTS_CHARS = 400

@Stable
internal class CallTaskDraft {
    var numberInput by mutableStateOf(TextFieldValue())
    var number: String
        get() = numberInput.text
        set(value) {
            if (value != numberInput.text) {
                numberInput = TextFieldValue(value, TextRange(value.length))
            }
        }
    var goal by mutableStateOf("")
    var questions by mutableStateOf("")
    var context by mutableStateOf("")
    var constraints by mutableStateOf("")

    val hasContent: Boolean
        get() = number.isNotEmpty() || goal.isNotEmpty() || questions.isNotEmpty() ||
            context.isNotEmpty() || constraints.isNotEmpty()

    fun fillNumber(number: String, goalHint: String = "") {
        this.number = number
        if (goalHint.isNotBlank()) {
            this.goal = goalHint.take(MAX_GOAL_CHARS)
        }
    }

    fun pressDialKey(key: Char) {
        numberInput = replaceNumberSelection(numberInput, key.toString())
    }

    fun pressDialBackspace() {
        numberInput = deleteNumberSelection(numberInput)
    }

    fun clearText(): ClearedCallTaskText? {
        if (!hasContent) return null
        val snapshot = ClearedCallTaskText(number, goal, questions, context, constraints)
        number = ""
        goal = ""
        questions = ""
        context = ""
        constraints = ""
        return snapshot
    }

    fun undoClear(cleared: ClearedCallTaskText): Boolean {
        if (hasContent) return false
        number = cleared.number
        goal = cleared.goal
        questions = cleared.questions
        context = cleared.context
        constraints = cleared.constraints
        return true
    }

    companion object {
        val Saver = listSaver<CallTaskDraft, String>(
            save = { listOf(it.number, it.goal, it.questions, it.context, it.constraints) },
            restore = { fields ->
                fields.takeIf { it.size == 5 }?.let {
                    CallTaskDraft().apply {
                        number = it[0]
                        goal = it[1]
                        questions = it[2]
                        context = it[3]
                        constraints = it[4]
                    }
                }
            },
        )
    }
}

internal class ClearedCallTaskText(
    val number: String,
    val goal: String,
    val questions: String,
    val context: String,
    val constraints: String,
)

internal data class CallTaskSubmission(
    val number: String,
    val goal: String,
    val questions: List<String>,
    val context: String,
    val constraints: String,
)

@Composable
internal fun CallTaskTabContent(
    draft: CallTaskDraft,
    config: AiCallConfig,
    missingSteps: List<CallSetupStep>,
    onOpenChecklist: () -> Unit,
    onConfirmDial: (CallTaskSubmission) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    var dialPadOpen by rememberSaveable { mutableStateOf(false) }
    var extrasOpen by rememberSaveable { mutableStateOf(false) }
    var pendingQuestion by rememberSaveable { mutableStateOf("") }
    var cleared by remember(draft) { mutableStateOf<ClearedCallTaskText?>(null) }
    var reviewSubmission by remember { mutableStateOf<CallTaskSubmission?>(null) }

    LaunchedEffect(draft, draft.hasContent) {
        if (draft.hasContent) cleared = null
    }

    val normalizedNumber = normalizeDialNumber(draft.number)
    val numberError = draft.number.isNotBlank() && normalizedNumber == null
    val goalLength = draft.goal.trim().length
    val goalOverLimit = goalLength > MAX_GOAL_CHARS

    val savedQuestions = remember(draft.questions) {
        draft.questions.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
    }
    val effectiveQuestions = remember(savedQuestions, pendingQuestion) {
        val p = pendingQuestion.trim()
        if (p.isEmpty()) savedQuestions else savedQuestions + p
    }
    val questionsError = effectiveQuestions.size > MAX_QUESTIONS ||
        effectiveQuestions.any { it.length > MAX_QUESTION_CHARS }
    val contextLength = draft.context.trim().length
    val constraintsLength = draft.constraints.trim().length
    val contextOverLimit = contextLength > MAX_CONTEXT_CHARS
    val constraintsOverLimit = constraintsLength > MAX_CONSTRAINTS_CHARS

    val canReview = normalizedNumber != null &&
        !goalOverLimit &&
        !questionsError &&
        !contextOverLimit &&
        !constraintsOverLimit

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("call-page-task"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (missingSteps.isNotEmpty()) {
            CallReadyCard(
                missing = missingSteps,
                config = config,
                onOpenChecklist = onOpenChecklist,
            )
        }

        // 主表单卡片：对方号码（含内置拨号键盘开关） + 通话目的
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("call-task-fields"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                CallFieldRowFrame(
                    icon = MiuixIcons.Symbol.Phone,
                    empty = draft.numberInput.text.isEmpty(),
                    placeholder = "输入对方电话号码",
                    single = true,
                    error = if (numberError) "请输入 3–20 位有效电话号码（可含 +、空格或 -）" else null,
                    trailing = {
                        IconButton(
                            onClick = { dialPadOpen = !dialPadOpen },
                            modifier = Modifier.testTag("call-dial-keypad-toggle"),
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.GridView),
                                contentDescription = if (dialPadOpen) "收起拨号盘" else "展开拨号盘",
                                tint = if (dialPadOpen) colors.primary else colors.onSurfaceVariantSummary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                ) {
                    BasicTextField(
                        value = draft.numberInput,
                        onValueChange = { draft.numberInput = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call-number"),
                        singleLine = true,
                        textStyle = MiuixTheme.textStyles.body1.copy(
                            color = colors.onSurface,
                            textDirection = TextDirection.Ltr,
                        ),
                        cursorBrush = SolidColor(colors.primary),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    )
                }

                if (dialPadOpen) {
                    HorizontalDivider(color = colors.dividerLine.copy(alpha = 0.6f))
                    CallDialPad(
                        enabled = true,
                        canDelete = draft.numberInput.selection.max > 0,
                        onKey = draft::pressDialKey,
                        onBackspace = draft::pressDialBackspace,
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(start = 64.dp),
                    color = colors.dividerLine.copy(alpha = 0.6f),
                )

                CallFieldRowFrame(
                    icon = MiuixIcons.Symbol.Document,
                    empty = draft.goal.isEmpty(),
                    placeholder = "通话目的（例如：确认今晚 7 点 4 人包厢预订）",
                    single = false,
                    error = if (goalOverLimit) "已输入 $goalLength/$MAX_GOAL_CHARS 字，请精简通话目的" else null,
                ) {
                    BasicTextField(
                        value = draft.goal,
                        onValueChange = { draft.goal = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call-task-goal"),
                        singleLine = false,
                        minLines = if (draft.goal.isEmpty()) 2 else 1,
                        maxLines = 6,
                        textStyle = MiuixTheme.textStyles.body1.copy(
                            color = colors.onSurface,
                            textDirection = TextDirection.Content,
                        ),
                        cursorBrush = SolidColor(colors.primary),
                    )
                }
            }
        }

        // 清空草稿 / 撤销清空（与 Mika 一致，仅内存态撤销）
        val hasAnyContent = draft.hasContent || pendingQuestion.isNotBlank()
        val pendingUndo = cleared?.takeIf { !hasAnyContent }
        if (hasAnyContent || pendingUndo != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (pendingUndo != null) {
                    TextButton(
                        text = "撤销清空",
                        onClick = {
                            draft.undoClear(pendingUndo)
                            cleared = null
                        },
                        modifier = Modifier.testTag("call-task-undo-clear"),
                    )
                } else {
                    TextButton(
                        text = "清空草稿",
                        onClick = {
                            cleared = draft.clearText()
                            pendingQuestion = ""
                        },
                        modifier = Modifier.testTag("call-task-clear"),
                    )
                }
            }
        }

        // 可折叠的 3 项扩展外呼要求（要问的问题 / 背景信息 / 限制条件）
        val filledExtras = listOf(
            effectiveQuestions.isNotEmpty(),
            draft.context.isNotBlank(),
            draft.constraints.isNotBlank(),
        ).count { it }
        val showExtras = extrasOpen || filledExtras > 0

        CallAccordionCard(
            icon = MiuixIcons.Symbol.ListView,
            title = "更多外呼要求（问题、背景与限制）",
            expanded = showExtras,
            trailingText = if (filledExtras > 0) "$filledExtras/3" else null,
            testTag = "call-task-more",
            onToggle = {
                if (filledExtras == 0) extrasOpen = !extrasOpen
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                CallQuestionsFieldRow(
                    questions = savedQuestions,
                    pending = pendingQuestion,
                    onPendingChange = { pendingQuestion = it },
                    onQuestionsChange = { draft.questions = it.joinToString("\n") },
                    error = if (questionsError) "最多添加 $MAX_QUESTIONS 个问题，每条不超过 $MAX_QUESTION_CHARS 字" else null,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 64.dp),
                    color = colors.dividerLine.copy(alpha = 0.5f),
                )
                CallFieldRowFrame(
                    icon = MiuixIcons.Symbol.NewMessage,
                    empty = draft.context.isEmpty(),
                    placeholder = "背景信息（如预约人姓名、订单号）",
                    single = false,
                    error = if (contextOverLimit) "已输入 $contextLength/$MAX_CONTEXT_CHARS 字" else null,
                ) {
                    BasicTextField(
                        value = draft.context,
                        onValueChange = { draft.context = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call-task-context"),
                        minLines = 1,
                        maxLines = 4,
                        textStyle = MiuixTheme.textStyles.body1.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                    )
                }
                HorizontalDivider(
                    modifier = Modifier.padding(start = 64.dp),
                    color = colors.dividerLine.copy(alpha = 0.5f),
                )
                CallFieldRowFrame(
                    icon = MiuixIcons.Symbol.Key,
                    empty = draft.constraints.isEmpty(),
                    placeholder = "限制条件（如不要答应付费、不要透露证件号）",
                    single = false,
                    error = if (constraintsOverLimit) "已输入 $constraintsLength/$MAX_CONSTRAINTS_CHARS 字" else null,
                ) {
                    BasicTextField(
                        value = draft.constraints,
                        onValueChange = { draft.constraints = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call-task-constraints"),
                        minLines = 1,
                        maxLines = 4,
                        textStyle = MiuixTheme.textStyles.body1.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                    )
                }
            }
        }

        // 主操作按钮：核对后发起外呼
        Button(
            onClick = {
                if (normalizedNumber != null) {
                    reviewSubmission = CallTaskSubmission(
                        number = normalizedNumber,
                        goal = draft.goal.trim(),
                        questions = effectiveQuestions,
                        context = draft.context.trim(),
                        constraints = draft.constraints.trim(),
                    )
                }
            },
            enabled = canReview,
            colors = ButtonDefaults.buttonColorsPrimary(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("call-task-review"),
        ) {
            Text(if (draft.goal.isNotBlank()) "核对任务并发起拨号" else "核对号码并发起拨号")
        }

        CallFooterNote(
            text = "外呼草稿仅用于本次拨号，不会自动发起后台呼叫；点击上方按钮核对无误后将调起系统拨号。",
        )
    }

    // 拨号前确认弹窗（Miuix GlassDialog）
    val currentReview = reviewSubmission
    GlassDialog(
        show = currentReview != null,
        title = "确认外呼信息",
        backdrop = currentGlassOverlayBackdrop(),
        onDismissRequest = { reviewSubmission = null },
    ) {
        if (currentReview != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("call-task-review-dialog"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TaskReviewField("对方号码", "\u2066${currentReview.number}\u2069")
                    if (currentReview.goal.isNotBlank()) {
                        TaskReviewField("通话目的", currentReview.goal)
                    }
                    if (currentReview.questions.isNotEmpty()) {
                        TaskReviewField(
                            "要问的问题",
                            currentReview.questions.mapIndexed { idx, q -> "${idx + 1}. $q" }.joinToString("\n"),
                        )
                    }
                    if (currentReview.context.isNotBlank()) {
                        TaskReviewField("背景信息", currentReview.context)
                    }
                    if (currentReview.constraints.isNotBlank()) {
                        TaskReviewField("限制条件", currentReview.constraints)
                    }
                    Text(
                        text = "确认后将调起系统拨号界面，由你控制呼叫并随时接管。",
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariantSummary,
                    )
                }
                DialogActions(
                    confirmText = "确认拨号",
                    cancelText = "返回修改",
                    onCancel = { reviewSubmission = null },
                    onConfirm = {
                        val submission = currentReview
                        reviewSubmission = null
                        onConfirmDial(submission)
                    },
                )
            }
        }
    }
}

@Composable
private fun TaskReviewField(label: String, value: String) {
    val colors = MiuixTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurfaceVariantSummary,
        )
        Text(
            text = value,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = colors.onSurface,
        )
    }
}

@Composable
private fun CallFieldRowFrame(
    icon: VariableSymbol,
    empty: Boolean,
    placeholder: String,
    single: Boolean,
    error: String?,
    trailing: (@Composable () -> Unit)? = null,
    field: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val compact = single && error == null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .padding(
                start = 14.dp,
                end = if (trailing != null) 4.dp else 14.dp,
                top = if (compact) 6.dp else 12.dp,
                bottom = if (compact) 6.dp else 12.dp,
            ),
        verticalAlignment = if (compact) Alignment.CenterVertically else Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CallIconTile(icon = icon, tone = CallTileTone.Neutral)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = if (compact) 0.dp else 6.dp),
        ) {
            Box {
                if (empty) {
                    Text(
                        text = placeholder,
                        fontSize = 14.sp,
                        color = colors.onSurfaceVariantSummary.copy(alpha = 0.72f),
                    )
                }
                field()
            }
            if (error != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = error,
                    fontSize = 11.sp,
                    color = colors.error,
                )
            }
        }
        trailing?.invoke()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CallQuestionsFieldRow(
    questions: List<String>,
    pending: String,
    onPendingChange: (String) -> Unit,
    onQuestionsChange: (List<String>) -> Unit,
    error: String?,
) {
    val colors = MiuixTheme.colorScheme
    fun commitPending() {
        val trimmed = pending.trim()
        if (trimmed.isEmpty()) {
            if (pending.isNotEmpty()) onPendingChange("")
            return
        }
        if (questions.size >= MAX_QUESTIONS) return
        if (trimmed !in questions) onQuestionsChange(questions + trimmed)
        onPendingChange("")
    }

    val canAdd = pending.isNotBlank() && questions.size < MAX_QUESTIONS
    CallFieldRowFrame(
        icon = MiuixIcons.Symbol.Document,
        empty = pending.isEmpty(),
        placeholder = "添加要问的问题（回车或点 + 添加）",
        single = questions.isEmpty(),
        error = error,
        trailing = if (canAdd) {
            {
                IconButton(
                    onClick = ::commitPending,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("call-task-question-add"),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                        contentDescription = "添加问题",
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else null,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            BasicTextField(
                value = pending,
                onValueChange = { raw ->
                    if (!raw.contains('\n')) {
                        onPendingChange(raw)
                    } else {
                        val parts = raw.split('\n')
                        val updated = questions.toMutableList()
                        for (line in parts.dropLast(1)) {
                            val trimmed = line.trim()
                            if (trimmed.isNotEmpty() && updated.size < MAX_QUESTIONS && trimmed !in updated) {
                                updated += trimmed
                            }
                        }
                        if (updated != questions) onQuestionsChange(updated)
                        onPendingChange(parts.last())
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("call-task-questions"),
                singleLine = true,
                textStyle = MiuixTheme.textStyles.body1.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { commitPending() }),
            )
            if (questions.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    questions.forEachIndexed { index, item ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface)
                                .border(BorderStroke(1.dp, colors.dividerLine), RoundedCornerShape(10.dp))
                                .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = item,
                                fontSize = 12.sp,
                                color = colors.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clickable(enabled = pending.isBlank()) {
                                        onPendingChange(item)
                                        onQuestionsChange(questions.filterIndexed { i, _ -> i != index })
                                    },
                            )
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                                contentDescription = "删除问题 $item",
                                tint = colors.onSurfaceVariantSummary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) {
                                        onQuestionsChange(questions.filterIndexed { i, _ -> i != index })
                                    }
                                    .padding(2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
