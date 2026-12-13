package io.github.mangi.eta.ui.screens.scheduled

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.scheduler.ScheduledTaskHealthChecker
import io.github.mangi.eta.agent.scheduler.ScheduledTaskHealthSnapshot
import io.github.mangi.eta.agent.scheduler.ScheduledTaskRunner
import io.github.mangi.eta.agent.scheduler.ScheduledTaskScheduleCalculator
import io.github.mangi.eta.data.model.ScheduledTask
import io.github.mangi.eta.data.model.ScheduledTaskPresets
import io.github.mangi.eta.data.repository.ScheduledTaskRepository
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.TopBarActionButton
import io.github.mangi.eta.ui.navigation.AppRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ScheduledTasksScreen(
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val tasks by remember(context) { ScheduledTaskRepository.observeTasks(context) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val activeTaskIds by ScheduledTaskRunner.activeTaskIds.collectAsStateWithLifecycle()
    var health by remember(context) { mutableStateOf(ScheduledTaskHealthChecker.inspect(context)) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var selectedFilter by rememberSaveable { mutableIntStateOf(0) }
    val filterBackdrop = rememberLayerBackdrop()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                health = ScheduledTaskHealthChecker.inspect(context)
                nowMs = System.currentTimeMillis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val onToggleEnabled: (ScheduledTask, Boolean) -> Unit = { task, enabled ->
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    ScheduledTaskRepository.setEnabled(task.id, enabled, context = context)
                }
            }.onFailure {
                Toast.makeText(
                    context,
                    resources.getString(R.string.scheduled_toast_toggle_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        health = ScheduledTaskHealthChecker.inspect(context)
        if (!granted) {
            openNotificationSettings(context)
        }
    }

    val onFixBattery: () -> Unit = {
        runCatching {
            context.startActivity(ScheduledTaskHealthChecker.batteryOptimizationIntent(context))
        }.onFailure {
            runCatching {
                context.startActivity(ScheduledTaskHealthChecker.batterySettingsFallbackIntent(context))
            }
        }
    }

    val onFixExactAlarm: () -> Unit = {
        runCatching {
            context.startActivity(ScheduledTaskHealthChecker.exactAlarmSettingsIntent(context))
        }.onFailure {
            runCatching {
                context.startActivity(ScheduledTaskHealthChecker.appDetailsIntent(context))
            }
        }
    }

    val onFixNotification: () -> Unit = {
        val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings(context)
        }
    }

    val title = stringResource(R.string.route_scheduled_tasks)
    val createLabel = stringResource(R.string.route_scheduled_task_new)

    ScaffoldPage(
        title = title,
        onBack = onBack,
        actions = {
            TopBarActionButton(
                icon = MiuixIcons.Symbol.Add,
                contentDescription = createLabel,
                onClick = { onNavigate(AppRoute.ScheduledTaskEditor()) },
            )
        },
    ) {
        if (!health.allHealthy) {
            item(key = "health_banner") {
                HealthBannerCard(
                    health = health,
                    onFixBattery = onFixBattery,
                    onFixExactAlarm = onFixExactAlarm,
                    onFixNotification = onFixNotification,
                )
            }
        }
        if (tasks.isEmpty()) {
            item(key = "empty_intro") {
                SmallTitle(text = stringResource(R.string.scheduled_section_quick_start))
            }
            item(key = "presets_card") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ScheduledTaskPresets.all.forEach { preset ->
                        ArrowPreference(
                            title = stringResource(preset.titleRes),
                            summary = "${ScheduledTaskScheduleCalculator.describeSchedule(preset.schedule)} · ${stringResource(preset.subtitleRes)}",
                            onClick = { onNavigate(AppRoute.ScheduledTaskEditor(presetId = preset.id)) },
                        )
                    }
                }
            }
            item(key = "empty_hint") {
                Text(
                    text = stringResource(R.string.scheduled_empty_hint),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp),
                )
            }
        } else {
            val runningTasks = tasks.filter { it.enabled }
            val stoppedTasks = tasks.filter { !it.enabled }
            val filteredTasks = when (selectedFilter) {
                1 -> runningTasks
                2 -> stoppedTasks
                else -> tasks
            }
            item(key = "filter_bar") {
                val colors = MiuixTheme.colorScheme
                val tabs = listOf(
                    "全部 (${tasks.size})",
                    "运行中 (${runningTasks.size})",
                    "已停止 (${stoppedTasks.size})",
                )
                GlassSegmentedTabRow(
                    tabs = tabs,
                    selectedIndex = selectedFilter.coerceIn(0, tabs.lastIndex),
                    onSelect = { selectedFilter = it },
                    backdrop = filterBackdrop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    surfaceAlpha = 0f,
                    shadow = null,
                    height = 36.dp,
                    trackColor = colors.surfaceContainerHigh,
                    indicatorColor = colors.surface,
                    selectedContentColor = colors.onSurface,
                    contentColor = colors.onSurfaceVariantSummary,
                )
            }
            item(key = "tasks_header") {
                SmallTitle(
                    text = stringResource(
                        R.string.scheduled_section_all_tasks,
                        runningTasks.size,
                        tasks.size,
                    ),
                )
            }
            if (filteredTasks.isEmpty()) {
                item(key = "filtered_empty") {
                    Text(
                        text = when (selectedFilter) {
                            1 -> "当前没有运行中的定时任务"
                            2 -> "当前没有已停止的定时任务"
                            else -> stringResource(R.string.scheduled_empty_hint)
                        },
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            } else {
                itemsIndexed(
                    items = filteredTasks,
                    key = { _, item -> item.id },
                ) { _, task ->
                    ScheduledTaskCard(
                        task = task,
                        isRunning = task.id in activeTaskIds,
                        nowMs = nowMs,
                        onClick = { onNavigate(AppRoute.ScheduledTaskDetail(task.id)) },
                        onToggle = { checked -> onToggleEnabled(task, checked) },
                    )
                }
            }
        }
        if (BuildConfig.DEBUG) {
            item(key = "debug_preview_a8") {
                SmallTitle(text = stringResource(R.string.scheduled_debug_preview_title))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    ArrowPreference(
                        title = stringResource(R.string.scheduled_debug_preview_multi_time),
                        summary = stringResource(R.string.scheduled_debug_preview_multi_time_summary),
                        onClick = { onNavigate(AppRoute.ScheduledTaskEditor(debugDemoMultiTime = true)) },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.scheduled_debug_preview_condition),
                        summary = stringResource(R.string.scheduled_debug_preview_condition_summary),
                        onClick = { onNavigate(AppRoute.ScheduledTaskEditor(debugDemoCondition = true)) },
                    )
                    val firstTask = tasks.firstOrNull()
                    if (firstTask != null) {
                        ArrowPreference(
                            title = stringResource(R.string.scheduled_debug_preview_copy),
                            summary = firstTask.name,
                            onClick = { onNavigate(AppRoute.ScheduledTaskEditor(copyFromTaskId = firstTask.id)) },
                        )
                    }
                }
            }
        }
    }
}

private data class HealthIssueItem(
    val title: String,
    val summary: String,
    val actionText: String,
    val onFix: () -> Unit,
)

@Composable
private fun HealthBannerCard(
    health: ScheduledTaskHealthSnapshot,
    onFixBattery: () -> Unit,
    onFixExactAlarm: () -> Unit,
    onFixNotification: () -> Unit,
) {
    val issues = buildList {
        if (!health.canScheduleExactAlarms) {
            add(
                HealthIssueItem(
                    title = stringResource(R.string.scheduled_health_exact_alarm_title),
                    summary = stringResource(R.string.scheduled_health_exact_alarm_summary),
                    actionText = stringResource(R.string.scheduled_health_exact_alarm_action),
                    onFix = onFixExactAlarm,
                ),
            )
        }
        if (!health.ignoringBatteryOptimizations) {
            add(
                HealthIssueItem(
                    title = stringResource(R.string.scheduled_health_battery_title),
                    summary = stringResource(R.string.scheduled_health_battery_summary),
                    actionText = stringResource(R.string.scheduled_health_battery_action),
                    onFix = onFixBattery,
                ),
            )
        }
        if (!health.notificationsEnabled) {
            add(
                HealthIssueItem(
                    title = stringResource(R.string.scheduled_health_notification_title),
                    summary = stringResource(R.string.scheduled_health_notification_summary),
                    actionText = stringResource(R.string.scheduled_health_notification_action),
                    onFix = onFixNotification,
                ),
            )
        }
    }
    if (issues.isEmpty()) return
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = 8.dp, bottom = 12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            issues.forEach { issue ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = issue.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = issue.summary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    TextButton(
                        text = issue.actionText,
                        onClick = issue.onFix,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScheduledTaskCard(
    task: ScheduledTask,
    isRunning: Boolean,
    nowMs: Long,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val scheduleLine = buildScheduleMetaLine(task, nowMs)
    val statusLine = buildStatusMetaLine(task, isRunning, nowMs)
    val dotColor = ScheduledTaskUiFormatting.statusDotColor(
        status = task.lastStatus,
        runningNow = isRunning,
        autoDisabled = !task.autoDisabledReason.isNullOrBlank(),
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        BasicComponent(
            onClick = onClick,
            title = task.name.ifBlank { stringResource(R.string.scheduled_unnamed_task) },
            summary = scheduleLine,
            bottomAction = {
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    Text(
                        text = statusLine,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            endActions = {
                Switch(
                    checked = task.enabled,
                    onCheckedChange = onToggle,
                )
            },
        )
    }
}

@Composable
private fun buildScheduleMetaLine(task: ScheduledTask, nowMs: Long): String {
    val scheduleText = ScheduledTaskScheduleCalculator.describeSchedule(task.schedule)
    val deliveryText = ScheduledTaskUiFormatting.deliveryBadge(task.deliveryMode)
    val nextText = if (task.enabled && task.nextRunAt != null) {
        " · " + stringResource(
            R.string.scheduled_meta_next_run,
            ScheduledTaskScheduleCalculator.formatNextRunLabel(task.nextRunAt, nowMs),
        )
    } else ""
    return "$scheduleText · $deliveryText$nextText"
}

@Composable
private fun buildStatusMetaLine(task: ScheduledTask, isRunning: Boolean, nowMs: Long): String {
    if (isRunning) return stringResource(R.string.scheduled_status_running_background)
    if (!task.autoDisabledReason.isNullOrBlank()) return task.autoDisabledReason
    if (task.lastStatus == null) {
        return stringResource(
            if (task.enabled) R.string.scheduled_status_awaiting_first_run else R.string.scheduled_status_paused,
        )
    }
    val statusText = ScheduledTaskUiFormatting.statusLabel(task.lastStatus, runningNow = false)
    val timeText = ScheduledTaskUiFormatting.formatTimestamp(task.lastRunAt, nowMs)
    val summarySnippet = task.lastSummary.trim().take(36)
    return buildString {
        if (timeText.isNotEmpty()) append(timeText).append(" · ")
        append(statusText)
        if (summarySnippet.isNotEmpty()) append(" · ").append(summarySnippet)
    }
}

private fun openNotificationSettings(context: Context) {
    runCatching {
        context.startActivity(ScheduledTaskHealthChecker.notificationSettingsIntent(context))
    }.onFailure {
        runCatching {
            context.startActivity(ScheduledTaskHealthChecker.appDetailsIntent(context))
        }
    }
}
