package io.github.mangi.eta.ui.screens.scheduled

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.scheduler.ScheduledTaskScheduleCalculator
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.model.ScheduledTask
import io.github.mangi.eta.data.model.ScheduledTaskCapabilities
import io.github.mangi.eta.data.model.ScheduledTaskConditionNotify
import io.github.mangi.eta.data.model.ScheduledTaskDeliveryMode
import io.github.mangi.eta.data.model.ScheduledTaskMisfirePolicy
import io.github.mangi.eta.data.model.ScheduledTaskPresets
import io.github.mangi.eta.data.model.ScheduledTaskQuietHours
import io.github.mangi.eta.data.model.ScheduledTaskSchedule
import io.github.mangi.eta.data.model.ScheduledTaskSessionMode
import io.github.mangi.eta.data.model.ScheduledTaskTriggerKind
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.data.repository.ScheduledTaskRepository
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.OptionalModelPickerContent
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.TopBarActionButton
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.model.AgentModelPickerProjector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Waiting
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScheduledTaskEditorScreen(
    taskId: String? = null,
    presetId: String? = null,
    copyFromTaskId: String? = null,
    debugDemoMultiTime: Boolean = false,
    debugDemoCondition: Boolean = false,
    onSaved: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val isEditing = !taskId.isNullOrBlank()
    val isCopying = !isEditing && !copyFromTaskId.isNullOrBlank()
    val preset = remember(presetId) { ScheduledTaskPresets.find(presetId) }

    val providers by ProviderRepository.providersFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val primaryProviderId by RuntimeConfigRepository.selectedProviderIdFlow().collectAsStateWithLifecycle(initialValue = null)
    val primaryModelId by RuntimeConfigRepository.selectedModelIdFlow().collectAsStateWithLifecycle(initialValue = null)

    var loadedExisting by remember(taskId) { mutableStateOf<ScheduledTask?>(null) }
    var initialized by remember(taskId, presetId, copyFromTaskId, debugDemoMultiTime, debugDemoCondition) { mutableStateOf(false) }

    val presetDefaultName = when {
        debugDemoCondition -> stringResource(R.string.scheduled_demo_condition_name)
        debugDemoMultiTime -> stringResource(R.string.scheduled_demo_multi_time_name)
        else -> preset?.let { stringResource(it.defaultNameRes) }.orEmpty()
    }
    val presetPrompt = when {
        debugDemoCondition -> stringResource(R.string.scheduled_demo_condition_prompt)
        debugDemoMultiTime -> stringResource(R.string.scheduled_demo_multi_time_prompt)
        else -> preset?.let { stringResource(it.promptRes) }.orEmpty()
    }
    val nameState = remember(taskId, presetId, copyFromTaskId, debugDemoMultiTime, debugDemoCondition) { TextFieldState(presetDefaultName) }
    val promptState = remember(taskId, presetId, copyFromTaskId, debugDemoMultiTime, debugDemoCondition) { TextFieldState(presetPrompt) }
    var triggerKind by remember {
        mutableStateOf(
            if (debugDemoCondition) ScheduledTaskTriggerKind.CONDITION
            else preset?.schedule?.kind ?: ScheduledTaskTriggerKind.DAILY,
        )
    }
    var hour by remember { mutableIntStateOf(preset?.schedule?.hour ?: 9) }
    var minute by remember { mutableIntStateOf(preset?.schedule?.minute ?: 0) }
    var dailyTimes by remember {
        mutableStateOf(
            if (debugDemoMultiTime) {
                listOf("08:30", "12:30", "21:00")
            } else {
                ScheduledTaskScheduleCalculator.normalizedDailyTimeStrings(
                    ScheduledTaskScheduleCalculator.resolvedTimeSlots(
                        preset?.schedule ?: ScheduledTaskSchedule(),
                    ),
                )
            },
        )
    }
    var enabledOnSave by remember { mutableStateOf(!isCopying) }
    var daysOfWeek by remember { mutableStateOf(preset?.schedule?.daysOfWeek ?: setOf(1, 2, 3, 4, 5)) }
    var intervalMinutes by remember {
        mutableIntStateOf(if (debugDemoCondition) 60 else preset?.schedule?.intervalMinutes ?: 120)
    }
    var smartConditionEnabled by remember {
        mutableStateOf(debugDemoCondition || !(preset?.schedule?.conditionGoal.isNullOrBlank()))
    }
    val conditionGoalState = remember(taskId, presetId, copyFromTaskId, debugDemoCondition) {
        TextFieldState(
            if (debugDemoCondition) {
                resources.getString(R.string.scheduled_demo_condition_goal)
            } else {
                preset?.schedule?.conditionGoal.orEmpty()
            },
        )
    }
    var conditionNotify by remember {
        mutableStateOf(preset?.schedule?.conditionNotify ?: ScheduledTaskConditionNotify.BECOMES_MET)
    }
    var conditionCooldownMinutes by remember {
        mutableIntStateOf(if (debugDemoCondition) 1440 else preset?.schedule?.conditionCooldownMinutes ?: 0)
    }
    var onceDelayMinutes by remember { mutableIntStateOf(60) }
    var onceTriggerAtMs by remember { mutableLongStateOf(System.currentTimeMillis() + 60 * 60_000L) }
    val cronExpressionState = remember { TextFieldState("0 9 * * 1-5") }
    var deliveryMode by remember { mutableStateOf(preset?.deliveryMode ?: ScheduledTaskDeliveryMode.ALWAYS) }
    var showRunningNotification by remember { mutableStateOf(false) }
    var sessionMode by remember { mutableStateOf(preset?.sessionMode ?: ScheduledTaskSessionMode.ISOLATED) }
    var misfirePolicy by remember { mutableStateOf(ScheduledTaskMisfirePolicy.RUN_ONCE_WITHIN_WINDOW) }
    var quietHoursEnabled by remember { mutableStateOf(false) }
    var selectedModelId by remember { mutableStateOf<String?>(null) }
    var selectedReasoningEffort by remember { mutableStateOf<String?>(null) }
    var capabilities by remember { mutableStateOf(preset?.capabilities ?: ScheduledTaskCapabilities()) }
    var timeoutSeconds by remember { mutableIntStateOf(ScheduledTask.DEFAULT_TIMEOUT_SECONDS) }

    var showAdvanced by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }

    LaunchedEffect(taskId, copyFromTaskId) {
        val sourceId = taskId?.takeIf { it.isNotBlank() } ?: copyFromTaskId?.takeIf { it.isNotBlank() }
        if (sourceId != null) {
            val source = withContext(Dispatchers.IO) {
                ScheduledTaskRepository.getTask(sourceId, context)
            }
            if (source != null) {
                if (!taskId.isNullOrBlank()) {
                    loadedExisting = source
                    enabledOnSave = source.enabled
                    nameState.setTextAndPlaceCursorAtEnd(source.name)
                } else {
                    enabledOnSave = false
                    val copySuffix = resources.getString(R.string.scheduled_copy_name_suffix)
                    nameState.setTextAndPlaceCursorAtEnd(
                        if (source.name.isBlank()) "" else "${source.name}$copySuffix",
                    )
                }
                promptState.setTextAndPlaceCursorAtEnd(source.prompt)
                val effectiveSchedule = if (taskId.isNullOrBlank()) {
                    ScheduledTaskScheduleCalculator.copyScheduleForDuplicate(source.schedule, System.currentTimeMillis())
                } else {
                    source.schedule
                }
                triggerKind = effectiveSchedule.kind
                hour = effectiveSchedule.hour
                minute = effectiveSchedule.minute
                dailyTimes = ScheduledTaskScheduleCalculator.normalizedDailyTimeStrings(
                    ScheduledTaskScheduleCalculator.resolvedTimeSlots(effectiveSchedule),
                )
                daysOfWeek = effectiveSchedule.daysOfWeek
                intervalMinutes = effectiveSchedule.intervalMinutes
                effectiveSchedule.triggerAtEpochMs?.let { onceTriggerAtMs = it }
                cronExpressionState.setTextAndPlaceCursorAtEnd(effectiveSchedule.cronExpression.ifBlank { "0 9 * * 1-5" })
                smartConditionEnabled = effectiveSchedule.kind == ScheduledTaskTriggerKind.CONDITION ||
                    effectiveSchedule.conditionGoal.isNotBlank()
                conditionGoalState.setTextAndPlaceCursorAtEnd(effectiveSchedule.conditionGoal)
                conditionNotify = effectiveSchedule.conditionNotify
                conditionCooldownMinutes = effectiveSchedule.conditionCooldownMinutes
                deliveryMode = source.deliveryMode
                showRunningNotification = source.showRunningNotification
                sessionMode = source.sessionMode
                misfirePolicy = source.misfirePolicy
                quietHoursEnabled = source.quietHours.enabled
                selectedModelId = source.modelId
                selectedReasoningEffort = source.reasoningEffort
                capabilities = source.capabilities
                timeoutSeconds = source.timeoutSeconds
            }
        }
        initialized = true
    }

    val effectiveConditionGoal = if (triggerKind == ScheduledTaskTriggerKind.CONDITION || smartConditionEnabled) {
        conditionGoalState.text.toString().trim()
    } else {
        ""
    }
    val currentSchedule = remember(
        triggerKind, hour, minute, dailyTimes, daysOfWeek, intervalMinutes, onceTriggerAtMs, cronExpressionState.text,
        effectiveConditionGoal, conditionNotify, conditionCooldownMinutes,
    ) {
        val normalizedTimes = if (triggerKind in setOf(
                ScheduledTaskTriggerKind.DAILY,
                ScheduledTaskTriggerKind.WEEKDAYS,
                ScheduledTaskTriggerKind.WEEKLY,
            )
        ) {
            dailyTimes
        } else {
            emptyList()
        }
        val firstSlot = ScheduledTaskScheduleCalculator.parseDailyTimesStrict(normalizedTimes)?.firstOrNull()
        ScheduledTaskSchedule(
            kind = triggerKind,
            triggerAtEpochMs = if (triggerKind == ScheduledTaskTriggerKind.ONCE) onceTriggerAtMs else null,
            hour = firstSlot?.hour ?: hour,
            minute = firstSlot?.minute ?: minute,
            dailyTimes = if (normalizedTimes.size > 1) normalizedTimes else emptyList(),
            daysOfWeek = daysOfWeek,
            intervalMinutes = intervalMinutes,
            cronExpression = cronExpressionState.text.toString().trim(),
            conditionGoal = effectiveConditionGoal,
            conditionNotify = conditionNotify,
            conditionCooldownMinutes = conditionCooldownMinutes,
        )
    }

    val previewNowMs = remember(currentSchedule, quietHoursEnabled) { System.currentTimeMillis() }
    val previewQuietHours = remember(quietHoursEnabled) { ScheduledTaskQuietHours(enabled = quietHoursEnabled) }
    val scheduleError = ScheduledTaskScheduleCalculator.validateSchedule(currentSchedule, previewNowMs)
    val upcomingRuns = remember(currentSchedule, previewNowMs, previewQuietHours, scheduleError) {
        if (scheduleError != null) {
            emptyList()
        } else {
            ScheduledTaskScheduleCalculator.computeUpcomingRuns(
                schedule = currentSchedule,
                afterMs = previewNowMs,
                quietHours = previewQuietHours,
                count = 3,
            )
        }
    }
    val nextRunTimestamp = upcomingRuns.firstOrNull()
    val nextRunPreview = scheduleError
        ?: stringResource(
            R.string.scheduled_next_run_prefix,
            ScheduledTaskScheduleCalculator.formatNextRunLabel(nextRunTimestamp, previewNowMs),
        )

    val pickerState = remember(providers, primaryProviderId, primaryModelId) {
        AgentModelPickerProjector.project(providers, primaryProviderId, primaryModelId)
    }
    val resolvedCustom = remember(providers, selectedModelId) {
        selectedModelId?.takeIf { it.isNotBlank() }?.let { providers.enabledModel(it) }
    }
    val primaryModelName = pickerState.selectedModel?.displayName
    val followTitle = stringResource(R.string.scheduled_model_follow_default)
    val followSubtitle = if (primaryModelName != null) {
        stringResource(R.string.scheduled_model_current_default, primaryModelName)
    } else {
        stringResource(R.string.scheduled_model_use_global_default)
    }
    val modelSummary = when {
        resolvedCustom != null -> "${resolvedCustom.provider.name} / ${resolvedCustom.model.displayName}"
        !primaryModelName.isNullOrBlank() ->
            stringResource(R.string.scheduled_model_follow_default_named, primaryModelName)
        else -> followTitle
    }
    val effectiveCapabilities = remember(providers, resolvedCustom, primaryModelId) {
        val target = resolvedCustom ?: providers.enabledModel(primaryModelId)
        target?.let { (provider, model) -> RuntimeConfigRepository.reasoningCapabilities(provider, model) }
    }
    val effortOptions = remember(effectiveCapabilities) {
        listOf<ReasoningEffort?>(null) + effectiveCapabilities?.selectableEfforts.orEmpty()
    }
    val effortLabels = effortOptions.map { effort ->
        when (effort) {
            null -> stringResource(R.string.scheduled_effort_follow_default)
            ReasoningEffort.DEFAULT -> stringResource(R.string.scheduled_effort_model_default)
            else -> effort.displayName
        }
    }
    val selectedEffortIndex = remember(effortOptions, selectedReasoningEffort) {
        val current = selectedReasoningEffort?.let(ReasoningEffort::fromWireValue)
        effortOptions.indexOf(current).takeIf { it >= 0 } ?: 0
    }

    val canSave = initialized && !saving && nameState.text.isNotBlank() && promptState.text.isNotBlank() && scheduleError == null
    val onSaveClick: () -> Unit = {
        if (canSave) {
            saving = true
            scope.launch {
                val nowMs = System.currentTimeMillis()
                val existing = loadedExisting
                val finalSchedule = if (triggerKind == ScheduledTaskTriggerKind.ONCE && onceTriggerAtMs <= nowMs) {
                    currentSchedule.copy(triggerAtEpochMs = nowMs + onceDelayMinutes.coerceAtLeast(1) * 60_000L)
                } else {
                    currentSchedule
                }
                val taskToSave = (existing ?: ScheduledTask(
                    id = UUID.randomUUID().toString(),
                    name = nameState.text.toString().trim(),
                    prompt = promptState.text.toString().trim(),
                )).copy(
                    name = nameState.text.toString().trim(),
                    prompt = promptState.text.toString().trim(),
                    enabled = enabledOnSave,
                    schedule = finalSchedule,
                    misfirePolicy = misfirePolicy,
                    quietHours = ScheduledTaskQuietHours(enabled = quietHoursEnabled),
                    deliveryMode = deliveryMode,
                    showRunningNotification = showRunningNotification,
                    sessionMode = sessionMode,
                    modelId = selectedModelId,
                    reasoningEffort = selectedReasoningEffort,
                    capabilities = capabilities,
                    timeoutSeconds = timeoutSeconds,
                )
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        ScheduledTaskRepository.saveTask(
                            task = taskToSave,
                            nowMs = nowMs,
                            rescheduleAlarm = true,
                            context = context,
                        )
                    }
                }
                saving = false
                result.fold(
                    onSuccess = { saved -> onSaved(saved.id) },
                    onFailure = { failure ->
                        Toast.makeText(
                            context,
                            failure.message ?: resources.getString(R.string.scheduled_toast_save_failed),
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                )
            }
        }
    }

    val pageTitle = stringResource(
        when {
            isEditing -> R.string.route_scheduled_task_edit
            isCopying -> R.string.scheduled_copy_plan_title
            else -> R.string.route_scheduled_task_new
        },
    )

    val triggerTabs = listOf(
        ScheduledTaskTriggerKind.DAILY to stringResource(R.string.scheduled_trigger_daily),
        ScheduledTaskTriggerKind.WEEKDAYS to stringResource(R.string.scheduled_trigger_weekdays),
        ScheduledTaskTriggerKind.WEEKLY to stringResource(R.string.scheduled_trigger_weekly),
        ScheduledTaskTriggerKind.INTERVAL to stringResource(R.string.scheduled_trigger_interval),
        ScheduledTaskTriggerKind.ONCE to stringResource(R.string.scheduled_trigger_once),
        ScheduledTaskTriggerKind.CRON to stringResource(R.string.scheduled_trigger_cron),
        ScheduledTaskTriggerKind.CONDITION to stringResource(R.string.scheduled_trigger_condition),
    )
    val deliveryOptions = listOf(
        ScheduledTaskDeliveryMode.ALWAYS to stringResource(R.string.scheduled_delivery_option_always),
        ScheduledTaskDeliveryMode.ON_CHANGE to stringResource(R.string.scheduled_delivery_option_on_change),
        ScheduledTaskDeliveryMode.SILENT to stringResource(R.string.scheduled_delivery_option_silent),
    )
    val sessionOptions = listOf(
        ScheduledTaskSessionMode.ISOLATED to stringResource(R.string.scheduled_session_option_isolated),
        ScheduledTaskSessionMode.DEDICATED to stringResource(R.string.scheduled_session_option_dedicated),
    )
    val misfireOptions = listOf(
        ScheduledTaskMisfirePolicy.RUN_ONCE_WITHIN_WINDOW to stringResource(R.string.scheduled_misfire_option_catchup),
        ScheduledTaskMisfirePolicy.SKIP to stringResource(R.string.scheduled_misfire_option_skip),
    )
    val timeoutChoices = remember { listOf(120, 300, 600, 900) }
    val timeoutLabels = listOf(
        stringResource(R.string.scheduled_timeout_2m),
        stringResource(R.string.scheduled_timeout_5m_recommended),
        stringResource(R.string.scheduled_timeout_10m),
        stringResource(R.string.scheduled_timeout_15m),
    )
    val intervalChoices = remember { listOf(15, 30, 60, 120, 240, 360, 720) }
    val onceDelayChoices = remember { listOf(15, 30, 60, 120, 360, 1440) }
    val onceDelayOptions = onceDelayChoices.map { mins ->
        mins to when {
            mins >= 1440 -> pluralStringResource(R.plurals.scheduled_delay_days, mins / 1440, mins / 1440)
            mins >= 60 -> pluralStringResource(R.plurals.scheduled_delay_hours, mins / 60, mins / 60)
            else -> pluralStringResource(R.plurals.scheduled_delay_minutes, mins, mins)
        }
    }

    var showTimePicker by remember { mutableStateOf(false) }
    var editingTimeIndex by remember { mutableStateOf<Int?>(null) }
    var pickerDaysOfWeek by remember { mutableStateOf(daysOfWeek) }
    var pickerHour by remember { mutableIntStateOf(hour) }
    var pickerMinute by remember { mutableIntStateOf(minute) }
    ScaffoldPage(
        title = pageTitle,
        onBack = onBack,
        modifier = Modifier.imePadding(),
        actions = {
            TopBarActionButton(
                icon = MiuixIcons.Symbol.Ok,
                contentDescription = stringResource(R.string.action_save),
                enabled = canSave,
                onClick = onSaveClick,
            )
        },
        overlay = {
            GlassBottomSheet(
                show = showModelSheet,
                backdrop = currentGlassOverlayBackdrop(),
                progressiveBlur = false,
                title = stringResource(R.string.scheduled_field_model),
                onDismissRequest = { showModelSheet = false },
                insideMargin = DpSize(0.dp, 0.dp),
            ) { _ ->
                OptionalModelPickerContent(
                    pickerState = pickerState,
                    selectedSecondaryModelId = resolvedCustom?.model?.id,
                    followTitle = followTitle,
                    followSubtitle = followSubtitle,
                    onSelectModel = { id ->
                        showModelSheet = false
                        selectedModelId = id
                    },
                )
            }
            GlassDialog(
                show = showTimePicker,
                backdrop = currentGlassOverlayBackdrop(),
                title = stringResource(R.string.scheduled_editor_trigger_time),
                onDismissRequest = { showTimePicker = false },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NumberPicker(
                        value = pickerHour,
                        onValueChange = { pickerHour = it },
                        range = 0..23,
                        label = { it.toString().padStart(2, '0') },
                        wrapAround = true,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = ":",
                        style = MiuixTheme.textStyles.title1,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    NumberPicker(
                        value = pickerMinute,
                        onValueChange = { pickerMinute = it },
                        range = 0..59,
                        label = { it.toString().padStart(2, '0') },
                        wrapAround = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (triggerKind == ScheduledTaskTriggerKind.WEEKLY) {
                    WeekdaySelectorRow(
                        selectedDays = pickerDaysOfWeek,
                        onToggleDay = { day ->
                            pickerDaysOfWeek = if (day in pickerDaysOfWeek && pickerDaysOfWeek.size > 1) {
                                pickerDaysOfWeek - day
                            } else {
                                pickerDaysOfWeek + day
                            }
                        },
                        horizontalPadding = 0.dp,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                DialogActions(
                    confirmText = stringResource(R.string.action_confirm),
                    onCancel = { showTimePicker = false },
                    onConfirm = {
                        val picked = LocalTime.of(pickerHour.coerceIn(0, 23), pickerMinute.coerceIn(0, 59))
                        val currentSlots = ScheduledTaskScheduleCalculator.parseDailyTimesStrict(dailyTimes)
                            ?.toMutableList()
                            ?: mutableListOf(LocalTime.of(hour, minute))
                        val idx = editingTimeIndex
                        if (idx != null && idx in currentSlots.indices) {
                            currentSlots[idx] = picked
                        } else {
                            currentSlots.add(picked)
                        }
                        val normalized = ScheduledTaskScheduleCalculator.normalizedDailyTimeStrings(currentSlots)
                        dailyTimes = normalized
                        val first = ScheduledTaskScheduleCalculator.parseDailyTimesStrict(normalized)?.firstOrNull()
                        if (first != null) {
                            hour = first.hour
                            minute = first.minute
                        }
                        if (triggerKind == ScheduledTaskTriggerKind.WEEKLY) {
                            daysOfWeek = pickerDaysOfWeek
                        }
                        showTimePicker = false
                    },
                )
            }
        },
    ) {
        item(key = "basic_content") {
            SmallTitle(text = stringResource(R.string.scheduled_editor_section_content))
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextField(
                        state = nameState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        inputTransformation = InputTransformation.maxLengthTrim(80),
                        label = stringResource(R.string.scheduled_editor_name_label_with_example),
                    )
                    TextField(
                        state = promptState,
                        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 4, maxHeightInLines = 10),
                        inputTransformation = InputTransformation.maxLengthTrim(8000),
                        label = stringResource(R.string.scheduled_editor_prompt_label),
                    )
                }
            }
        }

        item(key = "schedule_section") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SmallTitle(
                    text = stringResource(R.string.scheduled_editor_section_schedule),
                    insideMargin = PaddingValues(start = 28.dp, top = 6.dp, end = 8.dp, bottom = 0.dp),
                )
                Text(
                    text = nextRunPreview,
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (scheduleError != null) {
                        MiuixTheme.colorScheme.error
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 6.dp),
                )
            }
            QuickOptionPillsRow(
                title = "",
                options = triggerTabs,
                selected = triggerKind,
                onSelect = { next ->
                    triggerKind = next
                    if (next == ScheduledTaskTriggerKind.ONCE && onceTriggerAtMs <= System.currentTimeMillis()) {
                        onceTriggerAtMs = System.currentTimeMillis() + onceDelayMinutes * 60_000L
                    }
                },
                onCardSurface = false,
            )
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                when (triggerKind) {
                    ScheduledTaskTriggerKind.DAILY,
                    ScheduledTaskTriggerKind.WEEKDAYS,
                    ScheduledTaskTriggerKind.WEEKLY -> {
                        val timeSlots = ScheduledTaskScheduleCalculator.resolvedTimeSlots(currentSchedule)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.scheduled_editor_multi_times_title),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            DailyTimeChipsRow(
                                slots = timeSlots,
                                onEdit = { idx ->
                                    val slot = timeSlots.getOrNull(idx) ?: LocalTime.of(hour, minute)
                                    editingTimeIndex = idx
                                    pickerHour = slot.hour
                                    pickerMinute = slot.minute
                                    pickerDaysOfWeek = daysOfWeek
                                    showTimePicker = true
                                },
                                onRemove = { idx ->
                                    if (timeSlots.size <= 1) {
                                        Toast.makeText(
                                            context,
                                            resources.getString(R.string.scheduled_editor_keep_one_time),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    } else {
                                        val remaining = timeSlots.toMutableList().apply { removeAt(idx) }
                                        dailyTimes = ScheduledTaskScheduleCalculator.normalizedDailyTimeStrings(remaining)
                                        remaining.firstOrNull()?.let {
                                            hour = it.hour
                                            minute = it.minute
                                        }
                                    }
                                },
                                onAdd = {
                                    val suggested = timeSlots.lastOrNull()?.plusHours(1) ?: LocalTime.of(9, 0)
                                    editingTimeIndex = null
                                    pickerHour = suggested.hour
                                    pickerMinute = suggested.minute
                                    pickerDaysOfWeek = daysOfWeek
                                    showTimePicker = true
                                },
                            )
                            if (triggerKind == ScheduledTaskTriggerKind.WEEKLY) {
                                WeekdaySelectorRow(
                                    selectedDays = daysOfWeek,
                                    onToggleDay = { day ->
                                        daysOfWeek = if (day in daysOfWeek && daysOfWeek.size > 1) {
                                            daysOfWeek - day
                                        } else {
                                            daysOfWeek + day
                                        }
                                    },
                                    horizontalPadding = 0.dp,
                                )
                            }
                        }
                    }
                    ScheduledTaskTriggerKind.INTERVAL -> {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            QuickOptionPillsRow(
                                title = stringResource(R.string.scheduled_editor_interval_label),
                                options = intervalChoices.map { it to ScheduledTaskScheduleCalculator.formatInterval(it) },
                                selected = intervalMinutes,
                                onSelect = { intervalMinutes = it },
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 12.dp),
                            ) {
                                CustomMinutesTextField(
                                    label = "自定义间隔（分钟，${ScheduledTaskScheduleCalculator.MIN_INTERVAL_MINUTES}–${ScheduledTaskScheduleCalculator.MAX_INTERVAL_MINUTES}）",
                                    minutes = intervalMinutes,
                                    onMinutesChange = { intervalMinutes = it },
                                )
                            }
                        }
                    }
                    ScheduledTaskTriggerKind.ONCE -> {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            QuickOptionPillsRow(
                                title = stringResource(R.string.scheduled_editor_once_delay_label),
                                options = onceDelayOptions,
                                selected = onceDelayMinutes,
                                onSelect = { mins ->
                                    onceDelayMinutes = mins
                                    onceTriggerAtMs = System.currentTimeMillis() + mins * 60_000L
                                },
                            )
                            if (onceTriggerAtMs <= previewNowMs) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .padding(bottom = 12.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MiuixTheme.colorScheme.error.copy(alpha = 0.10f))
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "所选触发时间已过，请调整为未来时间",
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = MiuixTheme.colorScheme.error,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        text = "改为明天",
                                        onClick = {
                                            val zone = ZoneId.systemDefault()
                                            val targetTime = Instant.ofEpochMilli(onceTriggerAtMs)
                                                .atZone(zone)
                                                .toLocalTime()
                                            val tomorrow = LocalDate.now(zone).plusDays(1)
                                            onceTriggerAtMs = LocalDateTime.of(tomorrow, targetTime)
                                                .atZone(zone)
                                                .toInstant()
                                                .toEpochMilli()
                                        },
                                    )
                                }
                            }
                        }
                    }
                    ScheduledTaskTriggerKind.CRON -> {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            TextField(
                                state = cronExpressionState,
                                lineLimits = TextFieldLineLimits.SingleLine,
                                inputTransformation = InputTransformation.maxLengthTrim(80),
                                label = stringResource(R.string.scheduled_editor_cron_label),
                            )
                        }
                    }
                    ScheduledTaskTriggerKind.CONDITION -> {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            QuickOptionPillsRow(
                                title = stringResource(R.string.scheduled_editor_condition_interval_label),
                                options = intervalChoices.map { it to ScheduledTaskScheduleCalculator.formatInterval(it) },
                                selected = intervalMinutes,
                                onSelect = { intervalMinutes = it },
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 12.dp),
                            ) {
                                CustomMinutesTextField(
                                    label = "自定义检查间隔（分钟，${ScheduledTaskScheduleCalculator.MIN_INTERVAL_MINUTES}–${ScheduledTaskScheduleCalculator.MAX_INTERVAL_MINUTES}）",
                                    minutes = intervalMinutes,
                                    onMinutesChange = { intervalMinutes = it },
                                )
                            }
                        }
                    }
                }
                if (triggerKind == ScheduledTaskTriggerKind.CONDITION || triggerKind != ScheduledTaskTriggerKind.ONCE) {
                    if (triggerKind != ScheduledTaskTriggerKind.CONDITION) {
                        SwitchPreference(
                            title = stringResource(R.string.scheduled_editor_smart_condition_title),
                            summary = stringResource(R.string.scheduled_editor_smart_condition_summary),
                            checked = smartConditionEnabled,
                            onCheckedChange = { smartConditionEnabled = it },
                        )
                    }
                    if (triggerKind == ScheduledTaskTriggerKind.CONDITION || smartConditionEnabled) {
                        ConditionRuleEditorSection(
                            conditionGoalState = conditionGoalState,
                            conditionNotify = conditionNotify,
                            onConditionNotifyChange = { conditionNotify = it },
                            cooldownMinutes = conditionCooldownMinutes,
                            onCooldownMinutesChange = { conditionCooldownMinutes = it },
                        )
                    }
                }
            }
        }

        item(key = "delivery_section") {
            SmallTitle(text = stringResource(R.string.scheduled_editor_section_delivery))
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                GlassDropdownPreference(
                    title = stringResource(R.string.scheduled_editor_result_notification),
                    items = deliveryOptions.map { it.second },
                    selectedIndex = deliveryOptions.indexOfFirst { it.first == deliveryMode }.coerceAtLeast(0),
                    onSelectedIndexChange = { idx -> deliveryMode = deliveryOptions[idx].first },
                    backdrop = currentGlassOverlayBackdrop(),
                )
                SwitchPreference(
                    title = stringResource(R.string.scheduled_editor_show_progress_title),
                    summary = stringResource(R.string.scheduled_editor_show_progress_summary),
                    checked = showRunningNotification,
                    onCheckedChange = { showRunningNotification = it },
                )
            }
        }

        item(key = "advanced_toggle") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                ArrowPreference(
                    title = stringResource(
                        if (showAdvanced) {
                            R.string.scheduled_editor_advanced_collapse
                        } else {
                            R.string.scheduled_editor_advanced_expand
                        },
                    ),
                    summary = if (showAdvanced) null else stringResource(R.string.scheduled_editor_advanced_summary),
                    onClick = { showAdvanced = !showAdvanced },
                )
            }
        }

        if (showAdvanced) {
            item(key = "advanced_model") {
                SmallTitle(text = stringResource(R.string.scheduled_editor_section_model))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = stringResource(R.string.scheduled_field_model),
                        summary = modelSummary,
                        onClick = { showModelSheet = true },
                    )
                    if (effortOptions.size > 1) {
                        GlassDropdownPreference(
                            title = stringResource(R.string.scheduled_editor_reasoning_effort),
                            items = effortLabels,
                            selectedIndex = selectedEffortIndex,
                            onSelectedIndexChange = { idx ->
                                selectedReasoningEffort = effortOptions[idx]?.wireValue
                            },
                            backdrop = currentGlassOverlayBackdrop(),
                        )
                    }
                }
            }

            item(key = "advanced_caps") {
                SmallTitle(text = stringResource(R.string.scheduled_editor_section_capabilities))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    SwitchPreference(
                        title = stringResource(R.string.scheduled_cap_browser_title),
                        summary = stringResource(R.string.scheduled_cap_browser_summary),
                        checked = capabilities.browserTools,
                        onCheckedChange = { capabilities = capabilities.copy(browserTools = it) },
                    )
                    SwitchPreference(
                        title = stringResource(R.string.scheduled_cap_device_read_title),
                        summary = stringResource(R.string.scheduled_cap_device_read_summary),
                        checked = capabilities.deviceReadTools,
                        onCheckedChange = { capabilities = capabilities.copy(deviceReadTools = it) },
                    )
                    SwitchPreference(
                        title = stringResource(R.string.scheduled_cap_device_action_title),
                        summary = stringResource(R.string.scheduled_cap_device_action_summary),
                        checked = capabilities.deviceActionTools,
                        onCheckedChange = { capabilities = capabilities.copy(deviceActionTools = it) },
                    )
                    SwitchPreference(
                        title = stringResource(R.string.scheduled_cap_terminal_title),
                        summary = stringResource(R.string.scheduled_cap_terminal_summary),
                        checked = capabilities.terminalTools,
                        onCheckedChange = { capabilities = capabilities.copy(terminalTools = it) },
                    )
                    SwitchPreference(
                        title = stringResource(R.string.scheduled_cap_mcp_title),
                        summary = stringResource(R.string.scheduled_cap_mcp_summary),
                        checked = capabilities.mcpTools,
                        onCheckedChange = { capabilities = capabilities.copy(mcpTools = it) },
                    )
                    SwitchPreference(
                        title = stringResource(R.string.scheduled_cap_gui_title),
                        summary = stringResource(R.string.scheduled_cap_gui_summary),
                        checked = capabilities.guiTools,
                        onCheckedChange = { capabilities = capabilities.copy(guiTools = it) },
                    )
                }
            }

            item(key = "advanced_session") {
                SmallTitle(text = stringResource(R.string.scheduled_editor_section_session_policy))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    GlassDropdownPreference(
                        title = stringResource(R.string.scheduled_editor_session_mode),
                        items = sessionOptions.map { it.second },
                        selectedIndex = sessionOptions.indexOfFirst { it.first == sessionMode }.coerceAtLeast(0),
                        onSelectedIndexChange = { idx -> sessionMode = sessionOptions[idx].first },
                        backdrop = currentGlassOverlayBackdrop(),
                    )
                    GlassDropdownPreference(
                        title = stringResource(R.string.scheduled_editor_misfire_policy),
                        items = misfireOptions.map { it.second },
                        selectedIndex = misfireOptions.indexOfFirst { it.first == misfirePolicy }.coerceAtLeast(0),
                        onSelectedIndexChange = { idx -> misfirePolicy = misfireOptions[idx].first },
                        backdrop = currentGlassOverlayBackdrop(),
                    )
                    SwitchPreference(
                        title = stringResource(R.string.scheduled_editor_quiet_hours_title),
                        summary = stringResource(R.string.scheduled_editor_quiet_hours_summary),
                        checked = quietHoursEnabled,
                        onCheckedChange = { quietHoursEnabled = it },
                    )
                    GlassDropdownPreference(
                        title = stringResource(R.string.scheduled_editor_timeout),
                        items = timeoutLabels,
                        selectedIndex = timeoutChoices.indexOf(timeoutSeconds).coerceAtLeast(1),
                        onSelectedIndexChange = { idx -> timeoutSeconds = timeoutChoices[idx] },
                        backdrop = currentGlassOverlayBackdrop(),
                    )
                }
            }
        }

        if (isCopying) {
            item(key = "copy_enabled_toggle") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    SwitchPreference(
                        title = stringResource(R.string.scheduled_editor_enable_after_save),
                        summary = stringResource(R.string.scheduled_editor_enable_after_save_summary),
                        checked = enabledOnSave,
                        onCheckedChange = { enabledOnSave = it },
                    )
                }
            }
        }

        if (upcomingRuns.isNotEmpty()) {
            item(key = "upcoming_preview") {
                UpcomingRunsPreviewCard(
                    upcomingRuns = upcomingRuns,
                    nowMs = previewNowMs,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyTimeChipsRow(
    slots: List<LocalTime>,
    onEdit: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onAdd: () -> Unit,
) {
    val pillBg = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    val ink = MiuixTheme.colorScheme.onSurface
    val subtle = MiuixTheme.colorScheme.onSurfaceVariantSummary
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        slots.forEachIndexed { index, slot ->
            Row(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(pillBg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clickable(role = Role.Button) { onEdit(index) }
                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Waiting),
                        contentDescription = null,
                        tint = subtle,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = ScheduledTaskScheduleCalculator.formatHourMinute(slot.hour, slot.minute),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = ink,
                    )
                }
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .heightIn(min = 40.dp)
                        .clickable(role = Role.Button) { onRemove(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                        contentDescription = stringResource(R.string.scheduled_editor_remove_time),
                        tint = subtle,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .height(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                .clickable(role = Role.Button, onClick = onAdd)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.scheduled_editor_add_time),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun ConditionRuleEditorSection(
    conditionGoalState: TextFieldState,
    conditionNotify: ScheduledTaskConditionNotify,
    onConditionNotifyChange: (ScheduledTaskConditionNotify) -> Unit,
    cooldownMinutes: Int,
    onCooldownMinutesChange: (Int) -> Unit,
) {
    val notifyOptions = listOf(
        ScheduledTaskConditionNotify.BECOMES_MET to stringResource(R.string.scheduled_condition_notify_becomes_met),
        ScheduledTaskConditionNotify.EACH_TIME_MET to stringResource(R.string.scheduled_condition_notify_each_time),
    )
    val cooldownOptions = listOf(
        0 to stringResource(R.string.scheduled_condition_cooldown_none),
        60 to stringResource(R.string.scheduled_condition_cooldown_1h),
        360 to stringResource(R.string.scheduled_condition_cooldown_6h),
        1440 to stringResource(R.string.scheduled_condition_cooldown_once_a_day),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextField(
            state = conditionGoalState,
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 4),
            label = stringResource(R.string.scheduled_editor_condition_goal_label),
        )
        Text(
            text = stringResource(R.string.scheduled_condition_notify_title),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            notifyOptions.forEach { (mode, label) ->
                val active = conditionNotify == mode
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (active) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                            else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                        )
                        .clickable(role = Role.Button) { onConditionNotifyChange(mode) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                        color = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        Text(
            text = stringResource(R.string.scheduled_condition_cooldown_title),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            cooldownOptions.forEach { (mins, label) ->
                val active = cooldownMinutes == mins
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (active) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                            else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                        )
                        .clickable(role = Role.Button) { onCooldownMinutesChange(mins) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                        color = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        CustomMinutesTextField(
            label = "自定义冷却时间（分钟，0 表示不限）",
            minutes = cooldownMinutes,
            onMinutesChange = onCooldownMinutesChange,
        )
    }
}

@Composable
private fun CustomMinutesTextField(
    label: String,
    minutes: Int,
    onMinutesChange: (Int) -> Unit,
) {
    val fieldState = remember { TextFieldState(minutes.toString()) }
    LaunchedEffect(minutes) {
        val currentText = fieldState.text.toString().trim()
        val parsed = currentText.toIntOrNull()
        if (parsed != minutes && !(currentText.isEmpty() && minutes == 0)) {
            fieldState.setTextAndPlaceCursorAtEnd(minutes.toString())
        }
    }
    LaunchedEffect(fieldState.text) {
        val raw = fieldState.text.toString().trim()
        if (raw.isEmpty()) {
            if (minutes != 0) onMinutesChange(0)
        } else {
            val parsed = raw.toIntOrNull()
            if (parsed != null && parsed >= 0 && parsed != minutes) {
                onMinutesChange(parsed)
            }
        }
    }
    TextField(
        state = fieldState,
        lineLimits = TextFieldLineLimits.SingleLine,
        inputTransformation = InputTransformation.maxLengthTrim(6),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        label = label,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun UpcomingRunsPreviewCard(
    upcomingRuns: List<Long>,
    nowMs: Long,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val firstLabel = ScheduledTaskScheduleCalculator.formatNextRunLabel(upcomingRuns.first(), nowMs)
            Text(
                text = stringResource(R.string.scheduled_next_run_prefix, firstLabel),
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.scheduled_upcoming_preview_title),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 2.dp),
            )
            upcomingRuns.forEachIndexed { index, epochMs ->
                Text(
                    text = "${index + 1}  ${ScheduledTaskScheduleCalculator.formatNextRunLabel(epochMs, nowMs)}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun WeekdaySelectorRow(
    selectedDays: Set<Int>,
    onToggleDay: (Int) -> Unit,
    horizontalPadding: Dp = 16.dp,
) {
    val labels = listOf(
        1 to stringResource(R.string.scheduled_weekday_narrow_mon),
        2 to stringResource(R.string.scheduled_weekday_narrow_tue),
        3 to stringResource(R.string.scheduled_weekday_narrow_wed),
        4 to stringResource(R.string.scheduled_weekday_narrow_thu),
        5 to stringResource(R.string.scheduled_weekday_narrow_fri),
        6 to stringResource(R.string.scheduled_weekday_narrow_sat),
        7 to stringResource(R.string.scheduled_weekday_narrow_sun),
    )
    val colors = MiuixTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val activeBg = colors.primary
    val activeFg = colors.onPrimary
    val inactiveBg = colors.onSurface.copy(alpha = if (isDark) 0.09f else 0.06f)
    val inactiveFg = colors.onSurface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        labels.forEach { (day, label) ->
            val selected = day in selectedDays
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (selected) activeBg else inactiveBg)
                    .clickable(role = Role.Checkbox) { onToggleDay(day) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) activeFg else inactiveFg,
                )
            }
        }
    }
}

@Composable
private fun <T> QuickOptionPillsRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onCardSurface: Boolean = true,
) {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val inactiveBg = if (onCardSurface) {
        colors.onSurface.copy(alpha = if (isDark) 0.09f else 0.06f)
    } else {
        colors.surfaceContainer
    }
    val inactiveFg = if (onCardSurface) colors.onSurface else colors.onSurfaceVariantSummary
    val horizontalPadding = if (onCardSurface) 16.dp else 12.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title.isNotBlank()) {
            Text(
                text = title,
                fontSize = 13.sp,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = horizontalPadding),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val interactionSource = remember { MutableInteractionSource() }
                val bg by animateColorAsState(
                    targetValue = if (isSelected) colors.primary else inactiveBg,
                    animationSpec = tween(durationMillis = 160),
                    label = "quick_pill_bg",
                )
                val fg by animateColorAsState(
                    targetValue = if (isSelected) colors.onPrimary else inactiveFg,
                    animationSpec = tween(durationMillis = 160),
                    label = "quick_pill_fg",
                )
                Box(
                    modifier = Modifier
                        .glassPress(interactionSource)
                        .squircleSurface(color = bg, cornerRadius = 18.dp)
                        .then(
                            if (isSelected || onCardSurface) {
                                Modifier
                            } else {
                                Modifier.squircleBorder(
                                    width = 0.5.dp,
                                    color = colors.outline.copy(alpha = 0.28f),
                                    cornerRadius = 18.dp,
                                )
                            },
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.RadioButton,
                        ) { onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                        color = fg,
                    )
                }
            }
        }
    }
}
