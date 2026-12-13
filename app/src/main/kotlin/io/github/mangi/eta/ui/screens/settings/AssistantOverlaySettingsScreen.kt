package io.github.mangi.eta.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.overlay.floating.EtaFloatingCapsuleService
import io.github.mangi.eta.agent.overlay.floating.EtaFloatingCapsuleTileService
import io.github.mangi.eta.agent.overlay.floating.FloatingArcAction
import io.github.mangi.eta.agent.overlay.floating.FloatingArcSlotCodec
import io.github.mangi.eta.agent.overlay.floating.FloatingCapsuleCardScale
import io.github.mangi.eta.agent.overlay.floating.FloatingCapsuleIdleOpacity
import io.github.mangi.eta.agent.overlay.floating.FloatingCapsuleMode
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.model.AssistantOverlaySettings
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.OptionalModelPickerContent
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.model.AgentModelPickerProjector
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.CollapseList
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AssistantOverlaySettingsScreen(
    onBack: () -> Unit,
    onOpenActiveTasks: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val providers by ProviderRepository.providersFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val primaryProviderId by RuntimeConfigRepository.selectedProviderIdFlow().collectAsStateWithLifecycle(initialValue = null)
    val primaryModelId by RuntimeConfigRepository.selectedModelIdFlow().collectAsStateWithLifecycle(initialValue = null)
    val overlaySettings by RuntimeConfigRepository.assistantOverlaySettingsFlow()
        .collectAsStateWithLifecycle(initialValue = AssistantOverlaySettings())

    val agentPrefs = remember(context) {
        Prefs.initLocal(context)
        context.applicationContext.getSharedPreferences("eta_agent_preferences", Context.MODE_PRIVATE)
    }
    var topCapsuleEnabled by remember {
        mutableStateOf(
            agentPrefs.getBoolean(
                Prefs.Keys.AGENT_VIRTUAL_DISPLAY_TOP_CAPSULE_ENABLED,
                Prefs.Keys.BOOLEAN_DEFAULTS[Prefs.Keys.AGENT_VIRTUAL_DISPLAY_TOP_CAPSULE_ENABLED] ?: true,
            ),
        )
    }
    var quickSettingsTileEnabled by remember {
        mutableStateOf(EtaFloatingCapsuleTileService.isAvailable(context))
    }
    var pendingMode by remember { mutableStateOf<FloatingCapsuleMode?>(null) }

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }

    val latestOverlaySettings by rememberUpdatedState(overlaySettings)
    val applyCapsuleMode: (FloatingCapsuleMode) -> Unit = { mode ->
        val active = mode != FloatingCapsuleMode.OFF
        scope.launch {
            RuntimeConfigRepository.setAssistantOverlaySettings(
                latestOverlaySettings.copy(
                    floatingBallEnabled = active,
                    floatingBallMode = mode.wireValue,
                ),
            )
            EtaFloatingCapsuleService.syncWithSettings(context, active)
        }
    }

    // 悬浮窗授权页返回时自动复检权限并应用之前选中的模式
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val target = pendingMode
                if (target != null) {
                    pendingMode = null
                    if (Settings.canDrawOverlays(context)) {
                        applyCapsuleMode(target)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val pickerState = remember(providers, primaryProviderId, primaryModelId) {
        AgentModelPickerProjector.project(providers, primaryProviderId, primaryModelId)
    }
    val resolvedCustom = remember(providers, overlaySettings.modelId) {
        overlaySettings.modelId?.takeIf { it.isNotBlank() }?.let { id ->
            providers.enabledModel(id)
        }
    }
    val primaryModelName = pickerState.selectedModel?.displayName
    val followTitle = stringResource(R.string.assistant_overlay_settings_follow_primary)
    val followSubtitle = primaryModelName?.let {
        stringResource(R.string.assistant_overlay_settings_follow_primary_with_name, it)
    } ?: stringResource(R.string.assistant_overlay_settings_follow_primary_hint)
    val modelSummary = when {
        resolvedCustom != null -> "${resolvedCustom.provider.name} / ${resolvedCustom.model.displayName}"
        !primaryModelName.isNullOrBlank() ->
            stringResource(R.string.assistant_overlay_settings_follow_primary_with_name, primaryModelName)
        else -> followTitle
    }

    val effectiveCapabilities = remember(providers, resolvedCustom, primaryModelId) {
        val target = resolvedCustom ?: providers.enabledModel(primaryModelId)
        target?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }
    }
    val effortOptions = remember(effectiveCapabilities) {
        val efforts = effectiveCapabilities?.selectableEfforts.orEmpty()
        listOf<ReasoningEffort?>(null) + efforts
    }
    val followDefaultLabel = stringResource(R.string.assistant_overlay_settings_reasoning_follow_default)
    val providerDefaultLabel = stringResource(R.string.conversation_title_settings_reasoning_provider_default)
    val effortLabels = remember(effortOptions, followDefaultLabel, providerDefaultLabel) {
        effortOptions.map { effort ->
            when (effort) {
                null -> followDefaultLabel
                ReasoningEffort.DEFAULT -> providerDefaultLabel
                else -> effort.displayName
            }
        }
    }
    val selectedEffortIndex = remember(effortOptions, overlaySettings.reasoningEffort) {
        val current = overlaySettings.resolvedReasoningEffort
        effortOptions.indexOf(current).takeIf { it >= 0 } ?: 0
    }

    var showModelSheet by remember { mutableStateOf(false) }
    var showArcEntriesSheet by remember { mutableStateOf(false) }

    val onSelectModel: (String?) -> Unit = { modelId ->
        showModelSheet = false
        val nextTarget = modelId?.let { providers.enabledModel(it) } ?: providers.enabledModel(primaryModelId)
        val nextCapabilities = nextTarget?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }
        val currentEffort = overlaySettings.resolvedReasoningEffort
        val keepEffort = currentEffort != null &&
            nextCapabilities?.selectableEfforts?.contains(currentEffort) == true
        scope.launch {
            RuntimeConfigRepository.setAssistantOverlaySettings(
                overlaySettings.copy(
                    modelId = modelId,
                    reasoningEffort = if (keepEffort) currentEffort.wireValue else null,
                ),
            )
        }
    }
    val onEffortChange: (Int) -> Unit = { index ->
        val chosen = effortOptions.getOrNull(index)
        scope.launch {
            RuntimeConfigRepository.setAssistantOverlaySettings(
                overlaySettings.copy(reasoningEffort = chosen?.wireValue),
            )
        }
    }

    val overlayPermissionPrompt = stringResource(R.string.floating_capsule_permission_needed)
    val openOverlayPermissionSettings: () -> Unit = {
        Toast.makeText(context, overlayPermissionPrompt, Toast.LENGTH_SHORT).show()
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    val currentMode = overlaySettings.resolvedFloatingBallMode
    val capsuleEnabled = currentMode != FloatingCapsuleMode.OFF

    val onSelectMode: (FloatingCapsuleMode) -> Unit = { nextMode ->
        val active = nextMode != FloatingCapsuleMode.OFF
        if (active && !Settings.canDrawOverlays(context)) {
            pendingMode = nextMode
            openOverlayPermissionSettings()
        } else {
            pendingMode = null
            applyCapsuleMode(nextMode)
        }
    }

    val opacityEntries = FloatingCapsuleIdleOpacity.entries
    val opacityLabels = opacityEntries.map { "${it.percent}%" }
    val selectedOpacityIndex = opacityEntries.indexOf(overlaySettings.resolvedIdleOpacity).coerceAtLeast(0)

    val scaleEntries = FloatingCapsuleCardScale.entries
    val scaleLabels = listOf(
        stringResource(R.string.floating_capsule_card_size_small),
        stringResource(R.string.floating_capsule_card_size_normal),
        stringResource(R.string.floating_capsule_card_size_large),
        stringResource(R.string.floating_capsule_card_size_xlarge),
    )
    val selectedScaleIndex = scaleEntries.indexOf(overlaySettings.resolvedCardScale).coerceAtLeast(0)

    val currentArcSlots = overlaySettings.resolvedArcSlots
    val arcSummary = currentArcSlots.joinToString(" · ") { arcActionLabel(it, context) }

    val onTopCapsuleToggle: (Boolean) -> Unit = { enabled ->
        topCapsuleEnabled = enabled
        agentPrefs.edit()
            .putBoolean(Prefs.Keys.AGENT_VIRTUAL_DISPLAY_TOP_CAPSULE_ENABLED, enabled)
            .apply()
    }

    val onQuickTileToggle: (Boolean) -> Unit = { enabled ->
        EtaFloatingCapsuleTileService.setAvailable(context, enabled)
        quickSettingsTileEnabled = EtaFloatingCapsuleTileService.isAvailable(context)
    }

    val pageTitle = stringResource(R.string.assistant_overlay_settings_title)
    val groupTitle = stringResource(R.string.assistant_overlay_settings_group)
    val modelTitle = stringResource(R.string.assistant_overlay_settings_model)
    val effortTitle = stringResource(R.string.conversation_title_settings_reasoning_effort)
    val unsupportedSummary = stringResource(R.string.conversation_title_settings_reasoning_unsupported)
    val noteText = stringResource(R.string.assistant_overlay_settings_note)

    ScaffoldPage(
        title = pageTitle,
        onBack = onBack,
        overlay = {
            GlassBottomSheet(
                show = showModelSheet,
                backdrop = currentGlassOverlayBackdrop(),
                progressiveBlur = false,
                title = modelTitle,
                onDismissRequest = { showModelSheet = false },
                insideMargin = DpSize(0.dp, 0.dp),
            ) { _ ->
                OptionalModelPickerContent(
                    pickerState = pickerState,
                    selectedSecondaryModelId = resolvedCustom?.model?.id,
                    followTitle = followTitle,
                    followSubtitle = followSubtitle,
                    onSelectModel = onSelectModel,
                )
            }
            GlassBottomSheet(
                show = showArcEntriesSheet,
                backdrop = currentGlassOverlayBackdrop(),
                progressiveBlur = false,
                title = stringResource(R.string.floating_capsule_arc_entries_title),
                onDismissRequest = { showArcEntriesSheet = false },
                insideMargin = DpSize(0.dp, 0.dp),
            ) { _ ->
                ArcEntriesPickerContent(
                    selectedSlots = currentArcSlots,
                    onUpdateSlots = { updated ->
                        scope.launch {
                            RuntimeConfigRepository.setAssistantOverlaySettings(
                                overlaySettings.copy(
                                    floatingBallArcEntries = FloatingArcSlotCodec.format(updated),
                                ),
                            )
                        }
                    },
                )
            }
        },
    ) {
        item(key = "floating_capsule_mode_group") {
            SmallTitle(stringResource(R.string.floating_capsule_mode_title))
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                FloatingCapsuleMode.entries.forEach { mode ->
                    CapsuleModeRadioRow(
                        title = modeTitle(mode),
                        subtitle = modeSubtitle(mode),
                        selected = mode == currentMode,
                        onClick = { onSelectMode(mode) },
                    )
                }
            }
        }

        item(key = "floating_capsule_group") {
            SmallTitle(stringResource(R.string.floating_capsule_settings_group))
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                ArrowPreference(
                    title = stringResource(R.string.floating_capsule_arc_entries_title),
                    summary = arcSummary,
                    onClick = { showArcEntriesSheet = true },
                )
                if (capsuleEnabled) {
                    GlassDropdownPreference(
                        title = stringResource(R.string.floating_capsule_idle_opacity_title),
                        items = opacityLabels,
                        selectedIndex = selectedOpacityIndex,
                        backdrop = currentGlassOverlayBackdrop(),
                        onSelectedIndexChange = { idx ->
                            val chosen = opacityEntries.getOrElse(idx) { FloatingCapsuleIdleOpacity.DEFAULT }
                            scope.launch {
                                RuntimeConfigRepository.setAssistantOverlaySettings(
                                    overlaySettings.copy(floatingBallIdleOpacity = chosen.percent),
                                )
                            }
                        },
                    )
                    GlassDropdownPreference(
                        title = stringResource(R.string.floating_capsule_card_size_title),
                        items = scaleLabels,
                        selectedIndex = selectedScaleIndex,
                        backdrop = currentGlassOverlayBackdrop(),
                        onSelectedIndexChange = { idx ->
                            val chosen = scaleEntries.getOrElse(idx) { FloatingCapsuleCardScale.DEFAULT }
                            scope.launch {
                                RuntimeConfigRepository.setAssistantOverlaySettings(
                                    overlaySettings.copy(floatingBallCardScale = chosen.wireValue),
                                )
                            }
                        },
                    )
                } else {
                    BasicComponent(
                        title = stringResource(R.string.floating_capsule_idle_opacity_title),
                        summary = opacityLabels.getOrElse(selectedOpacityIndex) { "${FloatingCapsuleIdleOpacity.DEFAULT.percent}%" },
                        enabled = false,
                    )
                    BasicComponent(
                        title = stringResource(R.string.floating_capsule_card_size_title),
                        summary = scaleLabels.getOrElse(selectedScaleIndex) { "" },
                        enabled = false,
                    )
                }
                SwitchPreference(
                    title = stringResource(R.string.floating_capsule_hide_at_edge_title),
                    summary = stringResource(R.string.floating_capsule_hide_at_edge_summary),
                    checked = overlaySettings.floatingBallHideAtEdge,
                    onCheckedChange = { checked ->
                        scope.launch {
                            RuntimeConfigRepository.setAssistantOverlaySettings(
                                overlaySettings.copy(floatingBallHideAtEdge = checked),
                            )
                        }
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.floating_capsule_hide_fullscreen_title),
                    summary = stringResource(R.string.floating_capsule_hide_fullscreen_summary),
                    checked = overlaySettings.floatingBallHideFullscreen,
                    onCheckedChange = { checked ->
                        scope.launch {
                            RuntimeConfigRepository.setAssistantOverlaySettings(
                                overlaySettings.copy(floatingBallHideFullscreen = checked),
                            )
                        }
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.floating_capsule_show_hide_action_title),
                    summary = stringResource(R.string.floating_capsule_show_hide_action_summary),
                    checked = overlaySettings.floatingBallShowHideAction,
                    onCheckedChange = { checked ->
                        scope.launch {
                            RuntimeConfigRepository.setAssistantOverlaySettings(
                                overlaySettings.copy(floatingBallShowHideAction = checked),
                            )
                        }
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.floating_capsule_tile_toggle_title),
                    summary = stringResource(R.string.floating_capsule_tile_toggle_summary),
                    checked = quickSettingsTileEnabled,
                    onCheckedChange = onQuickTileToggle,
                )
                SwitchPreference(
                    title = stringResource(R.string.virtual_display_auto_mute_title),
                    summary = stringResource(R.string.virtual_display_auto_mute_summary),
                    checked = overlaySettings.virtualDisplayAutoMute,
                    onCheckedChange = { checked ->
                        scope.launch {
                            RuntimeConfigRepository.setAssistantOverlaySettings(
                                overlaySettings.copy(virtualDisplayAutoMute = checked),
                            )
                        }
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.virtual_display_top_capsule_toggle_title),
                    summary = stringResource(R.string.virtual_display_top_capsule_toggle_summary),
                    checked = topCapsuleEnabled,
                    onCheckedChange = onTopCapsuleToggle,
                )
                ArrowPreference(
                    title = stringResource(R.string.active_tasks_title),
                    summary = stringResource(R.string.active_tasks_settings_summary),
                    onClick = onOpenActiveTasks,
                )
            }
        }

        item(key = "assistant_overlay_settings_group") {
            SmallTitle(groupTitle)
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp),
            ) {
                ArrowPreference(
                    title = modelTitle,
                    summary = modelSummary,
                    onClick = { showModelSheet = true },
                )
                if (effortOptions.size > 1) {
                    GlassDropdownPreference(
                        title = effortTitle,
                        items = effortLabels,
                        selectedIndex = selectedEffortIndex,
                        backdrop = currentGlassOverlayBackdrop(),
                        onSelectedIndexChange = onEffortChange,
                    )
                } else {
                    BasicComponent(
                        title = effortTitle,
                        summary = unsupportedSummary,
                        enabled = false,
                    )
                }
            }
        }

        if (BuildConfig.DEBUG) {
            item(key = "floating_capsule_debug_preview_group") {
                SmallTitle(stringResource(R.string.floating_capsule_debug_preview_title))
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    val launchDemo: (String, Intent.() -> Unit) -> Unit = { action, extras ->
                        val needsOverlay = action != EtaFloatingCapsuleService.ACTION_DEBUG_DEMO_PIP &&
                            action != EtaFloatingCapsuleService.ACTION_DEBUG_CLEAR_DEMO
                        if (needsOverlay && !Settings.canDrawOverlays(context)) {
                            openOverlayPermissionSettings()
                        } else {
                            val intent = Intent(context, EtaFloatingCapsuleService::class.java).apply {
                                this.action = action
                                extras()
                            }
                            runCatching {
                                ContextCompat.startForegroundService(context, intent)
                            }.onFailure {
                                runCatching { context.startService(intent) }
                            }
                            if (action == EtaFloatingCapsuleService.ACTION_DEBUG_DEMO_PIP) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.floating_capsule_debug_pip_hint),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    }
                    ArrowPreference(
                        title = stringResource(R.string.floating_capsule_debug_edge_tab),
                        onClick = { launchDemo(EtaFloatingCapsuleService.ACTION_DEBUG_DEMO_EDGE_TAB) {} },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.floating_capsule_debug_arc_idle),
                        onClick = { launchDemo(EtaFloatingCapsuleService.ACTION_DEBUG_DEMO_ARC_IDLE) {} },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.floating_capsule_debug_arc_active),
                        onClick = { launchDemo(EtaFloatingCapsuleService.ACTION_DEBUG_DEMO_ARC_ACTIVE) {} },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.floating_capsule_debug_card_running),
                        onClick = {
                            launchDemo(EtaFloatingCapsuleService.ACTION_DEBUG_DEMO_TASK_CARD) {
                                putExtra(
                                    EtaFloatingCapsuleService.EXTRA_DEBUG_INITIAL_STATE,
                                    EtaFloatingCapsuleService.DEBUG_STATE_RUNNING,
                                )
                            }
                        },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.floating_capsule_debug_card_paused),
                        onClick = {
                            launchDemo(EtaFloatingCapsuleService.ACTION_DEBUG_DEMO_TASK_CARD) {
                                putExtra(
                                    EtaFloatingCapsuleService.EXTRA_DEBUG_INITIAL_STATE,
                                    EtaFloatingCapsuleService.DEBUG_STATE_PAUSED,
                                )
                            }
                        },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.floating_capsule_debug_pip_running),
                        summary = stringResource(R.string.floating_capsule_debug_pip_hint),
                        onClick = {
                            launchDemo(EtaFloatingCapsuleService.ACTION_DEBUG_DEMO_PIP) {
                                putExtra(EtaFloatingCapsuleService.EXTRA_DEBUG_USER_CONTROLLING, false)
                            }
                        },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.floating_capsule_debug_pip_takeover),
                        summary = stringResource(R.string.floating_capsule_debug_pip_hint),
                        onClick = {
                            launchDemo(EtaFloatingCapsuleService.ACTION_DEBUG_DEMO_PIP) {
                                putExtra(EtaFloatingCapsuleService.EXTRA_DEBUG_USER_CONTROLLING, true)
                            }
                        },
                    )
                    ArrowPreference(
                        title = stringResource(R.string.floating_capsule_debug_clear),
                        onClick = { launchDemo(EtaFloatingCapsuleService.ACTION_DEBUG_CLEAR_DEMO) {} },
                    )
                }
            }
        }

        item(key = "assistant_overlay_settings_note") {
            FooterHint(noteText)
        }
    }
}

@Composable
private fun CapsuleModeRadioRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .border(
                    width = if (selected) 6.dp else 1.5.dp,
                    color = if (selected) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.outline.copy(alpha = 0.65f)
                    },
                    shape = CircleShape,
                ),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun modeTitle(mode: FloatingCapsuleMode): String = when (mode) {
    FloatingCapsuleMode.OFF -> stringResource(R.string.floating_capsule_mode_off)
    FloatingCapsuleMode.DURING_TASKS -> stringResource(R.string.floating_capsule_mode_tasks)
    FloatingCapsuleMode.ALWAYS -> stringResource(R.string.floating_capsule_mode_always)
}

private fun modeSubtitle(mode: FloatingCapsuleMode): String = when (mode) {
    FloatingCapsuleMode.OFF -> "不显示悬浮胶囊，可在需要时随时重新开启"
    FloatingCapsuleMode.DURING_TASKS -> "仅在有后台任务运行时显示，任务结束后自动收起"
    FloatingCapsuleMode.ALWAYS -> "常驻屏幕边缘，随时点击展开快捷扇形入口"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArcEntriesPickerContent(
    selectedSlots: List<FloatingArcAction>,
    onUpdateSlots: (List<FloatingArcAction>) -> Unit,
) {
    val context = LocalContext.current
    var editingSlotIndex by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "点击任意格可替换为其他候选动作，使用右侧箭头调整 4 格顺序。",
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )

        selectedSlots.forEachIndexed { index, action ->
            val isEditing = editingSlotIndex == index
            val rowShape = RoundedCornerShape(14.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(rowShape)
                    .background(
                        if (isEditing) {
                            MiuixTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f)
                        },
                    )
                    .border(
                        width = 1.dp,
                        color = if (isEditing) {
                            MiuixTheme.colorScheme.primary.copy(alpha = 0.55f)
                        } else {
                            MiuixTheme.colorScheme.outline.copy(alpha = 0.25f)
                        },
                        shape = rowShape,
                    )
                    .clickable {
                        editingSlotIndex = if (isEditing) null else index
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${index + 1}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = arcActionLabel(action, context),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (isEditing) "选择下方候选动作替换此格" else "点击更换动作",
                            fontSize = 11.5.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    SlotOrderButton(
                        icon = MiuixIcons.Symbol.CollapseList,
                        contentDescription = "上移",
                        enabled = index > 0,
                        onClick = {
                            if (index > 0) {
                                val next = selectedSlots.toMutableList()
                                val item = next.removeAt(index)
                                next.add(index - 1, item)
                                if (editingSlotIndex == index) editingSlotIndex = index - 1
                                onUpdateSlots(next)
                            }
                        },
                    )
                    SlotOrderButton(
                        icon = MiuixIcons.Symbol.ExpandList,
                        contentDescription = "下移",
                        enabled = index < selectedSlots.lastIndex,
                        onClick = {
                            if (index < selectedSlots.lastIndex) {
                                val next = selectedSlots.toMutableList()
                                val item = next.removeAt(index)
                                next.add(index + 1, item)
                                if (editingSlotIndex == index) editingSlotIndex = index + 1
                                onUpdateSlots(next)
                            }
                        },
                    )
                }

                if (isEditing) {
                    val candidates = FloatingArcSlotCodec.CANDIDATES.filter { it != action }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        candidates.forEach { candidate ->
                            val existingIndex = selectedSlots.indexOf(candidate)
                            val chipLabel = if (existingIndex >= 0) {
                                "${arcActionLabel(candidate, context)}（与 #${existingIndex + 1} 互换）"
                            } else {
                                arcActionLabel(candidate, context)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                                    .border(
                                        width = 1.dp,
                                        color = MiuixTheme.colorScheme.outline.copy(alpha = 0.35f),
                                        shape = RoundedCornerShape(999.dp),
                                    )
                                    .clickable {
                                        val next = selectedSlots.toMutableList()
                                        if (existingIndex >= 0) {
                                            next[existingIndex] = action
                                            next[index] = candidate
                                        } else {
                                            next[index] = candidate
                                        }
                                        editingSlotIndex = null
                                        onUpdateSlots(next)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = chipLabel,
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlotOrderButton(
    icon: VariableSymbol,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .alpha(if (enabled) 1f else 0.32f)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(icon),
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(18.dp),
        )
    }
}

private fun arcActionLabel(action: FloatingArcAction, context: Context): String = when (action) {
    FloatingArcAction.PROGRESS -> context.getString(R.string.floating_capsule_action_progress)
    FloatingArcAction.ASK_SCREEN -> context.getString(R.string.floating_capsule_action_ask_screen)
    FloatingArcAction.VOICE -> context.getString(R.string.floating_capsule_action_voice)
    FloatingArcAction.TYPE -> context.getString(R.string.floating_capsule_action_type)
    FloatingArcAction.OPEN_APP -> context.getString(R.string.floating_capsule_action_open_app)
    FloatingArcAction.HIDE -> context.getString(R.string.floating_capsule_action_hide)
}
