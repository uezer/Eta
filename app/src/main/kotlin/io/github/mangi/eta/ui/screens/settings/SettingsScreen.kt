package io.github.mangi.eta.ui.screens.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.accessibility.AccessibilityProtectionClient
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.voice.AssistantRoleHelper
import io.github.mangi.eta.config.PowerAssistantTarget
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.model.StartupConversationMode
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.provider.BuiltinProviders
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.data.update.AppLatestRelease
import io.github.mangi.eta.data.update.AppUpdateChecker
import io.github.mangi.eta.ui.state.EnhancementSettingsHistory
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.LanguagePreference
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.model.AgentModelPickerProjector
import io.github.mangi.eta.ui.navigation.AppRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.runtime.setValue

@Composable
private fun SettingsGroupCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        content()
    }
}

private data class SettingsSystemStatus(
    val accessibilityGranted: Boolean = false,
    val accessibilityProtectionEnabled: Boolean = false,
)

@Volatile
private var cachedSettingsSystemStatus: SettingsSystemStatus? = null

/**
 * 模块配置界面。
 *
 * 开关默认值由 [Prefs.Keys.BOOLEAN_DEFAULTS] 统一定义。Eta Runtime 自己消费的开关写入
 * App 本地配置；仅 Hook 消费的开关通过 RemotePreferences 提交到 LSPosed。
 */
@Composable
internal fun SettingsScreen(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
    selectedRoute: AppRoute? = null,
) {
    SettingsPageContent(
        context = context,
        selectedRoute = selectedRoute,
        onNavigate = onNavigate,
        onBack = onBack,
    )
}

@Composable
private fun SettingsPageContent(
    context: Context,
    selectedRoute: AppRoute?,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val enhancementHistory = remember(context.applicationContext) { EnhancementSettingsHistory(context) }
    var hasConnectedFramework by remember { mutableStateOf(enhancementHistory.hasConnected) }

    // 无障碍状态走异步查询，避免首帧进入设置页时在主线程触发同步 Binder IPC。
    var systemStatus by remember {
        mutableStateOf(cachedSettingsSystemStatus ?: SettingsSystemStatus())
    }
    val accessibilityGranted = systemStatus.accessibilityGranted
    val accessibilityProtectionEnabled = systemStatus.accessibilityProtectionEnabled
    var accessibilityProtectionPending by remember { mutableStateOf(false) }

    // 关于组：版本信息与更新检查。结果对话框在列表外渲染，状态需要页面级 owner。
    val appVersionName = BuildConfig.VERSION_NAME
    val appVersionSummary = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    val openUrl: (String) -> Unit = { url ->
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
    var checkingUpdate by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AppLatestRelease?>(null) }
    var retainedUpdate by remember { mutableStateOf<AppLatestRelease?>(null) }
    if (availableUpdate != null) retainedUpdate = availableUpdate
    val checkForUpdate: () -> Unit = {
        if (!checkingUpdate) {
            checkingUpdate = true
            coroutineScope.launch {
                val release = runCatching {
                    withContext(Dispatchers.IO) { AppUpdateChecker.fetchLatest() }
                }.getOrNull()
                checkingUpdate = false
                when {
                    release == null -> Toast.makeText(
                        context.applicationContext,
                        context.getString(R.string.ui_update_check_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                    AppUpdateChecker.isNewer(release.version, appVersionName) -> availableUpdate = release
                    else -> Toast.makeText(
                        context.applicationContext,
                        context.getString(R.string.ui_update_already_latest),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    // Provider / Model 选中状态展示
    val initialProviders = remember { ProviderRepository.cachedProviders() }
    val initialProviderId = remember { RuntimeConfigRepository.cachedSelectedProviderId() }
    val initialModelId = remember { RuntimeConfigRepository.cachedSelectedModelId() }
    val initialStartupMode = remember {
        RuntimeConfigRepository.cachedStartupConversationMode()
            ?: StartupConversationMode.NEW_CONVERSATION
    }
    val providers by ProviderRepository.providersFlow().collectAsStateWithLifecycle(initialValue = initialProviders)
    val selectedProviderId by RuntimeConfigRepository.selectedProviderIdFlow()
        .collectAsStateWithLifecycle(initialValue = initialProviderId)
    val selectedModelId by RuntimeConfigRepository.selectedModelIdFlow()
        .collectAsStateWithLifecycle(initialValue = initialModelId)
    val startupConversationMode by RuntimeConfigRepository.startupConversationModeFlow()
        .collectAsStateWithLifecycle(initialValue = initialStartupMode)
    val startupConversationModes = StartupConversationMode.entries
    val startupConversationItems = listOf(
        stringResource(R.string.settings_startup_conversation_new),
        stringResource(R.string.settings_startup_conversation_resume),
    )
    val onStartupConversationModeSelect: (Int) -> Unit = { index ->
        startupConversationModes.getOrNull(index)?.let { mode ->
            coroutineScope.launch {
                RuntimeConfigRepository.setStartupConversationMode(mode)
            }
        }
    }
    val selectedProvider = remember(providers, selectedProviderId) {
        providers.find { it.id == selectedProviderId }
    }
    val selectedModel = remember(selectedProvider, selectedModelId) {
        selectedProvider?.models?.find { it.id == selectedModelId }
    }
    val providerSummary = selectedProvider?.let { provider ->
        val providerDisplayName = BuiltinProviders.defaultNameRes(provider.id, provider.name)?.let { stringResource(it) } ?: provider.name
        "$providerDisplayName / ${selectedModel?.displayName ?: stringResource(R.string.settings_model_not_selected)}"
    } ?: stringResource(R.string.settings_not_configured)

    // prefs 绑定到 XposedService：service 到达时切换到 RemotePreferences（跨进程提交到
    // LSPosed 数据库）；未就绪时保持 null，UI 禁止修改。
    var prefs by remember {
        mutableStateOf(Prefs.cachedRemotePreferencesForUi(EtaApp.serviceInstance))
    }
    val agentPrefs = remember { Prefs.localAgentPreferences() }
    val pickerState = remember(providers, selectedProviderId, selectedModelId) {
        AgentModelPickerProjector.project(providers, selectedProviderId, selectedModelId)
    }
    val effectivePrimary = remember(providers, pickerState.selectedModel?.id) {
        providers.enabledModel(pickerState.selectedModel?.id)
    }
    val effectiveCapabilities = remember(effectivePrimary) {
        effectivePrimary?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }
    }
    val effortOptions = remember(effectiveCapabilities) {
        effectiveCapabilities?.selectableEfforts.orEmpty()
    }
    val providerDefaultLabel = stringResource(R.string.conversation_title_settings_reasoning_provider_default)
    val effortLabels = remember(effortOptions, providerDefaultLabel) {
        effortOptions.map { effort ->
            when (effort) {
                ReasoningEffort.DEFAULT -> providerDefaultLabel
                else -> effort.displayName
            }
        }
    }
    var savedDefaultEffort by remember(agentPrefs) {
        mutableStateOf(Prefs.defaultReasoningEffort(agentPrefs))
    }
    DisposableEffect(agentPrefs) {
        val targetPrefs = agentPrefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, key ->
            if (key == Prefs.Keys.AGENT_DEFAULT_REASONING_EFFORT) {
                savedDefaultEffort = Prefs.defaultReasoningEffort(changedPrefs)
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val effectiveSelectedEffort = remember(effectiveCapabilities, savedDefaultEffort) {
        effectiveCapabilities?.normalize(savedDefaultEffort) ?: ReasoningEffort.DEFAULT
    }
    val selectedEffortIndex = remember(effortOptions, effectiveSelectedEffort) {
        effortOptions.indexOf(effectiveSelectedEffort).takeIf { it >= 0 } ?: 0
    }
    val onDefaultEffortSelect: (Int) -> Unit = { index ->
        val chosen = effortOptions.getOrNull(index)
        val targetPrefs = agentPrefs
        if (chosen != null && targetPrefs != null) {
            if (putStringSync(targetPrefs, Prefs.Keys.AGENT_DEFAULT_REASONING_EFFORT, chosen.wireValue)) {
                savedDefaultEffort = chosen
                Prefs.reconcileAgentPreferences(EtaApp.serviceInstance)
            } else {
                Toast.makeText(
                    context.applicationContext,
                    context.getString(R.string.settings_write_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
    val defaultEffortTitle = stringResource(R.string.settings_default_reasoning_effort)
    val defaultEffortUnsupported = stringResource(R.string.conversation_title_settings_reasoning_unsupported)
    val defaultEffortEnabled = agentPrefs != null && effortOptions.size > 1
    var powerAssistantTarget by remember(prefs) {
        mutableStateOf(prefs?.let(Prefs::powerAssistantTarget) ?: enhancementHistory.powerTarget())
    }
    val openAssistantSettings: () -> Unit = {
        if (!AssistantRoleHelper.openSystemSettings(context)) {
            Toast.makeText(context, context.getString(R.string.settings_open_assistant_failed), Toast.LENGTH_SHORT).show()
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val refreshSystemStatuses: () -> Unit = {
        coroutineScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                SettingsSystemStatus(
                    accessibilityGranted = isAgentAccessibilityEnabled(context),
                    accessibilityProtectionEnabled = AccessibilityProtectionClient.isEnabled(context),
                )
            }
            cachedSettingsSystemStatus = snapshot
            systemStatus = snapshot
        }
    }
    LaunchedEffect(Unit) {
        refreshSystemStatuses()
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshSystemStatuses()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(prefs) {
        val targetPrefs = prefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, key ->
            if (key == Prefs.Keys.POWER_KEY_ASSISTANT_TARGET || key == Prefs.Keys.POWER_KEY_TAKEOVER) {
                powerAssistantTarget = Prefs.powerAssistantTarget(changedPrefs)
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    DisposableEffect(Unit) {
        var lastService = EtaApp.serviceInstance
        val initialCached = Prefs.cachedRemotePreferencesForUi(lastService)
        if (initialCached != null) {
            prefs = initialCached
            hasConnectedFramework = true
        }
        val listener = object : EtaApp.ServiceStateListener {
            override fun onServiceStateChanged(service: io.github.libxposed.service.XposedService?) {
                if (service === lastService && prefs != null) return
                lastService = service
                coroutineScope.launch {
                    val resolvedPrefs = withContext(Dispatchers.IO) {
                        Prefs.remotePreferencesForUi(service).also { connected ->
                            if (connected != null) {
                                enhancementHistory.captureConnected(connected)
                            }
                            Prefs.reconcileAgentPreferences(service)
                            RuntimeConfigRepository.ensureDefaults(service)
                        }
                    }
                    prefs = resolvedPrefs
                    if (resolvedPrefs != null) {
                        hasConnectedFramework = true
                    }
                }
            }
        }
        EtaApp.addServiceStateListener(listener, notifyImmediately = initialCached == null)
        onDispose { EtaApp.removeServiceStateListener(listener) }
    }
    val powerAssistantTargets = PowerAssistantTarget.entries
    val powerAssistantItems = powerAssistantTargets.map { target -> target.displayName() }
    val onPowerTargetSelect: (Int) -> Unit = { index ->
        val target = powerAssistantTargets.getOrNull(index)
        val targetPrefs = prefs
        if (target != null && targetPrefs != null) {
            if (putStringSync(
                    prefs = targetPrefs,
                    key = Prefs.Keys.POWER_KEY_ASSISTANT_TARGET,
                    value = target.persistedValue,
                )
            ) {
                powerAssistantTarget = target
                enhancementHistory.recordCommittedTarget(target)
            } else {
                Toast.makeText(
                    context.applicationContext,
                    context.getString(R.string.settings_write_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
    val onAccessibilityProtectionToggle: (Boolean) -> Unit = { enabled ->
        if (!accessibilityProtectionPending) {
            accessibilityProtectionPending = true
            AccessibilityProtectionClient.setEnabled(
                context = context,
                enabled = enabled,
            ) { result ->
                accessibilityProtectionPending = false
                val updated = systemStatus.copy(
                    accessibilityProtectionEnabled = result.enabled,
                    accessibilityGranted = isAgentAccessibilityEnabled(context),
                )
                cachedSettingsSystemStatus = updated
                systemStatus = updated
                val failureMessage = when (result.status) {
                    AccessibilityProtectionClient.ControlStatus.APPLIED -> null
                    AccessibilityProtectionClient.ControlStatus.UNAVAILABLE ->
                        context.getString(R.string.accessibility_protection_unavailable)
                    AccessibilityProtectionClient.ControlStatus.REJECTED ->
                        context.getString(R.string.accessibility_protection_rejected)
                }
                if (failureMessage != null) {
                    Toast.makeText(
                        context.applicationContext,
                        failureMessage,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    ScaffoldPage(
        title = stringResource(R.string.ui_set_up_7debf9),
        onBack = onBack,
        overlay = {
            val activeUpdate = availableUpdate ?: retainedUpdate
            GlassDialog(
                show = availableUpdate != null,
                backdrop = currentGlassOverlayBackdrop(),
                title = stringResource(R.string.ui_update_available_title),
                summary = activeUpdate?.let { update ->
                    stringResource(R.string.ui_update_available_message, update.version, appVersionName)
                },
                onDismissRequest = { availableUpdate = null },
                onDismissFinished = { if (availableUpdate == null) retainedUpdate = null },
            ) {
                DialogActions(
                    confirmText = stringResource(R.string.ui_update_go_download),
                    confirmEnabled = activeUpdate != null,
                    onCancel = { availableUpdate = null },
                    onConfirm = {
                        val target = activeUpdate
                        availableUpdate = null
                        if (target != null) openUrl(target.url)
                    },
                )
            }
        },
    ) {
        item(key = "section_agent_title") {
            SmallTitle(stringResource(R.string.settings_llm_providers))
        }
        item(key = "section_agent") {
            SettingsGroupCard {
                ArrowPreference(
                    title = stringResource(R.string.ui_model_provider_e8c7f5),
                    summary = providerSummary,
                    onClick = { onNavigate(AppRoute.ModelProviders) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.ModelProviders),
                )
                if (effortOptions.size > 1) {
                    GlassDropdownPreference(
                        title = defaultEffortTitle,
                        items = effortLabels,
                        selectedIndex = selectedEffortIndex,
                        backdrop = currentGlassOverlayBackdrop(),
                        enabled = defaultEffortEnabled,
                        onSelectedIndexChange = onDefaultEffortSelect,
                    )
                } else {
                    BasicComponent(
                        title = defaultEffortTitle,
                        summary = defaultEffortUnsupported,
                        enabled = false,
                    )
                }
            }
        }

        item(key = "section_conversation_memory_title") {
            SmallTitle(stringResource(R.string.settings_conversation_memory))
        }
        item(key = "section_conversation_memory") {
            SettingsGroupCard {
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_startup_conversation),
                    items = startupConversationItems,
                    selectedIndex = startupConversationModes.indexOf(startupConversationMode).coerceAtLeast(0),
                    backdrop = currentGlassOverlayBackdrop(),
                    onSelectedIndexChange = onStartupConversationModeSelect,
                )
                SwitchPref(
                    context = context,
                    prefs = agentPrefs,
                    title = stringResource(R.string.settings_auto_compaction),
                    summary = stringResource(R.string.settings_auto_compaction_summary),
                    key = Prefs.Keys.AGENT_AUTO_COMPACTION_ENABLED,
                    history = enhancementHistory,
                )
                SwitchPref(
                    context = context,
                    prefs = agentPrefs,
                    title = stringResource(R.string.settings_batch_pacing_title),
                    summary = stringResource(R.string.settings_batch_pacing_summary),
                    key = Prefs.Keys.AGENT_BATCH_PACING_ENABLED,
                    history = enhancementHistory,
                )
                ContextWindowBudgetPref(prefs = agentPrefs)
                ServiceTierPref(prefs = agentPrefs)
                ArrowPreference(
                    title = stringResource(R.string.route_token_usage),
                    summary = stringResource(R.string.token_usage_settings_summary),
                    onClick = { onNavigate(AppRoute.TokenUsage) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.TokenUsage),
                )
                ArrowPreference(
                    title = stringResource(R.string.route_knowledge_catalog),
                    summary = stringResource(R.string.knowledge_settings_summary),
                    onClick = { onNavigate(AppRoute.KnowledgeCatalog) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.KnowledgeCatalog),
                )
                ArrowPreference(
                    title = stringResource(R.string.route_teach),
                    summary = stringResource(R.string.teach_settings_summary),
                    onClick = { onNavigate(AppRoute.Teach) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Teach),
                )
                ArrowPreference(
                    title = stringResource(R.string.route_saved_tasks),
                    summary = stringResource(R.string.saved_tasks_settings_summary),
                    onClick = { onNavigate(AppRoute.SavedTasks) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.SavedTasks),
                )
                ArrowPreference(
                    title = stringResource(R.string.route_saved_checklists),
                    summary = stringResource(R.string.saved_checklists_settings_summary),
                    onClick = { onNavigate(AppRoute.SavedChecklists) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.SavedChecklists),
                )
                ArrowPreference(
                    title = stringResource(R.string.route_workflows),
                    summary = stringResource(R.string.workflows_settings_summary),
                    onClick = { onNavigate(AppRoute.Workflows) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Workflows),
                )
                ArrowPreference(
                    title = stringResource(R.string.route_run_timeline),
                    summary = stringResource(R.string.run_timeline_settings_summary),
                    onClick = { onNavigate(AppRoute.RunTimeline) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.RunTimeline),
                )
                ArrowPreference(
                    title = stringResource(R.string.route_conversation_projects),
                    summary = stringResource(R.string.conversation_projects_settings_summary),
                    onClick = { onNavigate(AppRoute.ConversationProjects) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.ConversationProjects),
                )
                ArrowPreference(
                    title = stringResource(R.string.conversation_title_settings_title),
                    onClick = { onNavigate(AppRoute.ConversationTitleSettings) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.ConversationTitleSettings),
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_memory_b55ff5),
                    onClick = { onNavigate(AppRoute.Memory) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Memory),
                )
            }
        }

        item(key = "section_extensions_title") {
            SmallTitle(stringResource(R.string.settings_extensions))
        }
        item(key = "section_extensions") {
            SettingsGroupCard {
                ArrowPreference(
                    title = stringResource(R.string.route_skills),
                    summary = stringResource(R.string.settings_skills_summary),
                    onClick = { onNavigate(AppRoute.Skills) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Skills),
                )
                ArrowPreference(
                    title = stringResource(R.string.route_mcp_servers),
                    summary = stringResource(R.string.settings_mcp_servers_summary),
                    onClick = { onNavigate(AppRoute.McpServers) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.McpServers),
                )
                ArrowPreference(
                    title = stringResource(R.string.route_remote_access),
                    onClick = { onNavigate(AppRoute.RemoteAccess) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.RemoteAccess),
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_misc_route_subagents),
                    summary = stringResource(R.string.settings_subagents_summary),
                    onClick = { onNavigate(AppRoute.Subagents) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Subagents),
                )
                ArrowPreference(
                    title = stringResource(R.string.conversation_dock_characters),
                    summary = stringResource(R.string.settings_characters_summary),
                    onClick = { onNavigate(AppRoute.Characters) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Characters),
                )
                ArrowPreference(
                    title = stringResource(R.string.route_scheduled_tasks),
                    onClick = { onNavigate(AppRoute.ScheduledTasks) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.ScheduledTasks),
                )
                ArrowPreference(
                    title = stringResource(R.string.route_proactive),
                    onClick = { onNavigate(AppRoute.Proactive) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Proactive),
                )
                ArrowPreference(
                    title = stringResource(R.string.active_tasks_title),
                    onClick = { onNavigate(AppRoute.ActiveTasks) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.ActiveTasks),
                )
            }
        }

        item(key = "section_tools_title") {
            SmallTitle(stringResource(R.string.ui_tool_a72ef1))
        }
        item(key = "section_tools") {
            SettingsGroupCard {
                ArrowPreference(
                    title = stringResource(R.string.settings_tools_list),
                    onClick = { onNavigate(AppRoute.Tools) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Tools),
                )
                ArrowPreference(
                    title = stringResource(R.string.web_tools_settings_title),
                    onClick = { onNavigate(AppRoute.WebToolsSettings) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.WebToolsSettings),
                )
                ArrowPreference(
                    title = stringResource(R.string.image_gen_settings_title),
                    onClick = { onNavigate(AppRoute.ImageGenSettings) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.ImageGenSettings),
                )
                SwitchPref(
                    context = context,
                    prefs = agentPrefs,
                    title = stringResource(R.string.settings_virtual_display_title),
                    summary = stringResource(R.string.settings_virtual_display_summary),
                    key = Prefs.Keys.AGENT_VIRTUAL_DISPLAY_ENABLED,
                    history = enhancementHistory,
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_linux_tool_environment_314d22),
                    onClick = { onNavigate(AppRoute.LinuxEnvironment) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.LinuxEnvironment),
                )
            }
        }

        item(key = "section_general_title") {
            SmallTitle(stringResource(R.string.settings_general))
        }
        item(key = "section_general") {
            SettingsGroupCard {
                ArrowPreference(
                    title = stringResource(R.string.appearance_title),
                    summary = stringResource(R.string.appearance_summary),
                    onClick = { onNavigate(AppRoute.AppearanceSettings) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.AppearanceSettings),
                )
                ArrowPreference(
                    title = stringResource(R.string.speech_settings_title),
                    onClick = { onNavigate(AppRoute.SpeechSettings) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.SpeechSettings),
                )
                LanguagePreference()
                SwitchPref(
                    context = context,
                    prefs = agentPrefs,
                    title = stringResource(R.string.settings_keep_screen_on),
                    key = Prefs.Keys.AGENT_KEEP_SCREEN_ON_ENABLED,
                    history = enhancementHistory,
                )
                ArrowPreference(
                    title = stringResource(R.string.data_backup_title),
                    onClick = { onNavigate(AppRoute.DataBackup) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.DataBackup),
                )
            }
        }

        item(key = "section_assistant_takeover_title") {
            SmallTitle(stringResource(R.string.ui_system_assistant_takes_over_f46043))
        }
        item(key = "section_assistant_takeover") {
            SettingsGroupCard {
                ArrowPreference(
                    title = stringResource(R.string.ui_eta_system_assistant_003e9b),
                    onClick = openAssistantSettings,
                )
                ArrowPreference(
                    title = stringResource(R.string.assistant_overlay_settings_title),
                    onClick = { onNavigate(AppRoute.AssistantOverlaySettings) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.AssistantOverlaySettings),
                )
                if (prefs != null || hasConnectedFramework) {
                    GlassDropdownPreference(
                        title = stringResource(R.string.ui_long_press_the_power_button_1958d0),
                        items = powerAssistantItems,
                        selectedIndex = powerAssistantTargets.indexOf(powerAssistantTarget),
                        backdrop = currentGlassOverlayBackdrop(),
                        onSelectedIndexChange = onPowerTargetSelect,
                        enabled = prefs != null,
                    )
                    SwitchPref(
                        context = context,
                        prefs = prefs,
                        title = stringResource(R.string.ui_automatically_set_default_assistant_f86963),
                        summary = stringResource(R.string.settings_auto_default_assistant_summary),
                        key = Prefs.Keys.ASSISTANT_AUTO_CONFIG,
                    )
                }
            }
        }

        if (prefs != null || hasConnectedFramework) {
            item(key = "section_circle_to_search_title") {
                SmallTitle(stringResource(R.string.ui_search_in_one_turn_179584))
            }
            item(key = "section_circle_to_search") {
                SettingsGroupCard {
                    SwitchPref(
                        context = context,
                        prefs = prefs,
                        title = stringResource(R.string.ui_long_press_on_the_gesture_bar_triggers_a_circle_to_s_b80117),
                        key = Prefs.Keys.GESTURE_BAR_CIRCLE_TO_SEARCH,
                    )
                    SwitchPref(
                        context = context,
                        prefs = prefs,
                        title = stringResource(R.string.ui_long_press_with_two_fingers_to_trigger_a_circle_sear_ab597a),
                        key = Prefs.Keys.DOUBLE_FINGER_CIRCLE_TO_SEARCH,
                    )
                }
            }
        }

        item(key = "section_permissions_title") {
            SmallTitle(stringResource(R.string.settings_permissions_enhancements))
        }
        item(key = "section_permissions") {
            SettingsGroupCard {
                ArrowPreference(
                    title = stringResource(R.string.ui_permission_health_3048bb),
                    onClick = { onNavigate(AppRoute.Permissions) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Permissions),
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_accessibility_enhancement_tools_8fd257),
                    endActions = {
                        val enabled = accessibilityGranted || AgentAccessibilityService.isAvailable()
                        Text(
                            text = stringResource(
                                if (enabled) R.string.status_enabled else R.string.status_disabled,
                            ),
                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                            color = if (enabled) {
                                MiuixTheme.colorScheme.onSurfaceVariantActions
                            } else {
                                MiuixTheme.colorScheme.primary
                            },
                        )
                    },
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                            )
                        }
                    },
                )
                if (prefs != null || hasConnectedFramework) {
                    SwitchPreference(
                        title = stringResource(R.string.ui_enforce_accessibility_55e838),
                        summary = stringResource(R.string.settings_enforce_accessibility_summary),
                        checked = accessibilityProtectionEnabled,
                        onCheckedChange = onAccessibilityProtectionToggle,
                        enabled = prefs != null && !accessibilityProtectionPending,
                    )
                }
                ArrowPreference(
                    title = stringResource(R.string.capability_enhancements),
                    onClick = { onNavigate(AppRoute.SystemEnhance) },
                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.SystemEnhance),
                )
            }
        }

        item(key = "section_about_title") {
            SmallTitle(stringResource(R.string.ui_about_bed172))
        }
        item(key = "section_about") {
            SettingsGroupCard {
                BasicComponent(
                    title = stringResource(R.string.ui_about_version_title),
                    summary = appVersionSummary,
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_about_update_title),
                    summary = if (checkingUpdate) {
                        stringResource(R.string.ui_about_update_checking)
                    } else {
                        null
                    },
                    enabled = !checkingUpdate,
                    onClick = checkForUpdate,
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_about_feedback_title),
                    onClick = { openUrl("https://github.com/Mangi-11/Eta/issues") },
                )
                ArrowPreference(
                    title = stringResource(R.string.ui_about_github_star_title),
                    summary = stringResource(R.string.ui_about_github_star_hint),
                    onClick = { openUrl("https://github.com/Mangi-11/Eta") },
                )
            }
        }
    }
}

@Composable
private fun SwitchPref(
    context: Context,
    prefs: SharedPreferences?,
    title: String,
    summary: String? = null,
    key: String,
    history: EnhancementSettingsHistory = remember(context.applicationContext) {
        EnhancementSettingsHistory(context)
    },
) {
    val enabled = prefs != null
    val default = Prefs.Keys.BOOLEAN_DEFAULTS[key] ?: true
    var checked by remember(prefs, key) {
        mutableStateOf(prefs?.getBoolean(key, default) ?: history.checked(key, default))
    }
    DisposableEffect(prefs, key) {
        val targetPrefs = prefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, changedKey ->
            if (changedKey == key) {
                checked = changedPrefs.getBoolean(key, default)
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val onToggle: (Boolean) -> Unit = { value ->
        val targetPrefs = prefs
        if (targetPrefs != null) {
            if (putBooleanSync(targetPrefs, key, value)) {
                checked = value
                history.recordCommittedBoolean(key, value)
                if (key in Prefs.Keys.LOCAL_AGENT_KEYS) {
                    Prefs.reconcileAgentPreferences(EtaApp.serviceInstance)
                }
            } else {
                Toast.makeText(
                    context.applicationContext,
                    context.getString(R.string.settings_write_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    SwitchPreference(
        title = title,
        summary = summary,
        checked = checked,
        onCheckedChange = onToggle,
        enabled = enabled,
    )
}

private fun putBooleanSync(
    prefs: SharedPreferences,
    key: String,
    value: Boolean,
): Boolean =
    runCatching { prefs.edit().putBoolean(key, value).commit() }.getOrDefault(false)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContextWindowBudgetPref(prefs: SharedPreferences?) {
    var showDialog by remember { mutableStateOf(false) }
    var customWindow by remember(prefs) {
        mutableStateOf(prefs?.getInt(Prefs.Keys.AGENT_CUSTOM_CONTEXT_WINDOW_TOKENS, 0) ?: 0)
    }
    var triggerTokens by remember(prefs) {
        mutableStateOf(prefs?.getInt(Prefs.Keys.AGENT_COMPACTION_TRIGGER_TOKENS, 0) ?: 0)
    }

    val summaryText = buildString {
        append(
            if (customWindow > 0) stringResource(R.string.settings_context_window_value, formatTokenK(customWindow))
            else stringResource(R.string.settings_context_window_default),
        )
        append(" · ")
        append(
            if (triggerTokens > 0) stringResource(R.string.settings_compaction_trigger_value, formatTokenK(triggerTokens))
            else stringResource(R.string.settings_compaction_trigger_default),
        )
    }

    ArrowPreference(
        title = stringResource(R.string.settings_context_budget_title),
        summary = summaryText,
        onClick = { showDialog = true },
    )

    if (showDialog) {
        val windowState = remember(showDialog) {
            TextFieldState(if (customWindow > 0) customWindow.toString() else "")
        }
        val triggerState = remember(showDialog) {
            TextFieldState(if (triggerTokens > 0) triggerTokens.toString() else "")
        }
        val windowPresets = listOf(
            0 to stringResource(R.string.settings_context_preset_model_default),
            32_000 to "32K",
            64_000 to "64K",
            128_000 to "128K",
            200_000 to "200K",
        )
        val triggerPresets = listOf(
            0 to stringResource(R.string.settings_compaction_preset_auto_85),
            24_000 to "24K",
            48_000 to "48K",
            96_000 to "96K",
            160_000 to "160K",
        )
        GlassDialog(
            show = true,
            title = stringResource(R.string.settings_context_budget_title),
            onDismissRequest = { showDialog = false },
            backdrop = currentGlassOverlayBackdrop(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.settings_context_window_label),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    windowPresets.forEach { (value, label) ->
                        val active = (windowState.text.toString().trim().toIntOrNull() ?: 0) == value
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (active) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                                )
                                .clickable(role = Role.Button) {
                                    windowState.setTextAndPlaceCursorAtEnd(if (value > 0) value.toString() else "")
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                color = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                TextField(
                    state = windowState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = stringResource(R.string.settings_context_window_input_hint),
                )
                Text(
                    text = stringResource(R.string.settings_compaction_trigger_label),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    triggerPresets.forEach { (value, label) ->
                        val active = (triggerState.text.toString().trim().toIntOrNull() ?: 0) == value
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (active) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                                )
                                .clickable(role = Role.Button) {
                                    triggerState.setTextAndPlaceCursorAtEnd(if (value > 0) value.toString() else "")
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                color = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                TextField(
                    state = triggerState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = stringResource(R.string.settings_compaction_trigger_input_hint),
                )
                if (BuildConfig.DEBUG) {
                    TextButton(
                        text = stringResource(R.string.settings_context_debug_demo),
                        onClick = {
                            windowState.setTextAndPlaceCursorAtEnd("64000")
                            triggerState.setTextAndPlaceCursorAtEnd("40000")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                val parsedWindow = windowState.text.toString().trim().toIntOrNull()
                val parsedTrigger = triggerState.text.toString().trim().toIntOrNull()
                val windowText = windowState.text.toString().trim()
                val triggerText = triggerState.text.toString().trim()
                val nextWindow = if (windowText.isEmpty()) 0 else (parsedWindow ?: -1)
                val nextTrigger = if (triggerText.isEmpty()) 0 else (parsedTrigger ?: -1)
                val validationError = when {
                    nextWindow < 0 || (nextWindow in 1..4095) -> "自定义上下文窗口需留空(默认)或 ≥ 4096"
                    nextTrigger < 0 || (nextTrigger in 1..1023) -> "压缩触发阈值需留空(默认)或 ≥ 1024"
                    nextWindow > 0 && nextTrigger > nextWindow -> "压缩触发阈值不能大于自定义上下文窗口"
                    else -> null
                }
                if (validationError != null) {
                    Text(
                        text = validationError,
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.error,
                    )
                }
                TextButton(
                    text = "恢复默认",
                    onClick = {
                        windowState.setTextAndPlaceCursorAtEnd("")
                        triggerState.setTextAndPlaceCursorAtEnd("")
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                DialogActions(
                    cancelText = stringResource(R.string.action_cancel),
                    confirmText = stringResource(R.string.action_confirm),
                    confirmEnabled = validationError == null,
                    onCancel = { showDialog = false },
                    onConfirm = {
                        if (validationError != null) return@DialogActions
                        prefs?.edit()
                            ?.putInt(Prefs.Keys.AGENT_CUSTOM_CONTEXT_WINDOW_TOKENS, nextWindow)
                            ?.putInt(Prefs.Keys.AGENT_COMPACTION_TRIGGER_TOKENS, nextTrigger)
                            ?.apply()
                        customWindow = nextWindow
                        triggerTokens = nextTrigger
                        showDialog = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ServiceTierPref(prefs: SharedPreferences?) {
    var selectedTier by remember(prefs) {
        mutableStateOf(
            io.github.mangi.eta.data.model.ModelServiceTier.fromWireValue(
                prefs?.getString(Prefs.Keys.AGENT_SERVICE_TIER, null),
            ),
        )
    }
    val options = listOf(
        io.github.mangi.eta.data.model.ModelServiceTier.DEFAULT to stringResource(R.string.settings_service_tier_default),
        io.github.mangi.eta.data.model.ModelServiceTier.FAST to stringResource(R.string.settings_service_tier_fast),
        io.github.mangi.eta.data.model.ModelServiceTier.ULTRAFAST to stringResource(R.string.settings_service_tier_ultrafast),
    )
    GlassDropdownPreference(
        title = stringResource(R.string.settings_service_tier_title),
        summary = stringResource(R.string.settings_service_tier_summary),
        items = options.map { it.second },
        selectedIndex = options.indexOfFirst { it.first == selectedTier }.coerceAtLeast(0),
        onSelectedIndexChange = { idx ->
            val next = options[idx].first
            selectedTier = next
            prefs?.edit()?.putString(Prefs.Keys.AGENT_SERVICE_TIER, next.wireValue)?.apply()
        },
        backdrop = currentGlassOverlayBackdrop(),
    )
}

private fun formatTokenK(tokens: Int): String =
    if (tokens >= 1000 && tokens % 1000 == 0) "${tokens / 1000}K" else tokens.toString()

private fun putStringSync(
    prefs: SharedPreferences,
    key: String,
    value: String,
): Boolean =
    runCatching { prefs.edit().putString(key, value).commit() }.getOrDefault(false)

@Composable
private fun PowerAssistantTarget.displayName(): String =
    when (this) {
        PowerAssistantTarget.OEM -> stringResource(R.string.power_assistant_system_default)
        PowerAssistantTarget.GEMINI -> "Gemini"
        PowerAssistantTarget.ETA -> "Eta"
    }

private fun isAgentAccessibilityEnabled(context: Context): Boolean {
    val expected = ComponentName(
        context,
        AgentAccessibilityService::class.java,
    ).flattenToString()
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ).orEmpty()
    return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
}

internal fun AppRoute?.matchesSettingsEntry(entry: AppRoute): Boolean =
    this?.settingsMasterEntry() == entry

private fun AppRoute.settingsMasterEntry(): AppRoute? = when (this) {
    AppRoute.ModelProviders,
    is AppRoute.ModelProviderDetail,
    is AppRoute.ModelProviderNew,
    AppRoute.CommunityCatalog,
    is AppRoute.CommunityCatalogProvider,
    -> AppRoute.ModelProviders

    AppRoute.ConversationTitleSettings -> AppRoute.ConversationTitleSettings
    AppRoute.Memory -> AppRoute.Memory
    AppRoute.Skills -> AppRoute.Skills

    AppRoute.McpServers,
    is AppRoute.McpServerDetail,
    AppRoute.McpServerHost,
    AppRoute.McpServerCalls,
    -> AppRoute.McpServers

    AppRoute.Subagents -> AppRoute.Subagents

    AppRoute.Characters,
    is AppRoute.CharacterDetail,
    is AppRoute.CharacterEditor,
    AppRoute.CharacterPersona,
    is AppRoute.CharacterMemory,
    -> AppRoute.Characters

    AppRoute.ScheduledTasks,
    is AppRoute.ScheduledTaskDetail,
    is AppRoute.ScheduledTaskEditor,
    -> AppRoute.ScheduledTasks

    AppRoute.Tools -> AppRoute.Tools
    AppRoute.WebToolsSettings -> AppRoute.WebToolsSettings

    AppRoute.ImageGenSettings,
    AppRoute.ImageGenGallery,
    -> AppRoute.ImageGenSettings

    AppRoute.LinuxEnvironment,
    AppRoute.SharedFolders,
    is AppRoute.LinuxFiles,
    -> AppRoute.LinuxEnvironment

    AppRoute.AppearanceSettings -> AppRoute.AppearanceSettings

    AppRoute.SpeechSettings,
    AppRoute.SpeechRecognition,
    AppRoute.SpeechSynthesis,
    AppRoute.SpeechOss,
    AppRoute.VoicePacks,
    -> AppRoute.SpeechSettings

    AppRoute.DataBackup -> AppRoute.DataBackup
    AppRoute.AssistantOverlaySettings -> AppRoute.AssistantOverlaySettings
    AppRoute.TokenUsage -> AppRoute.TokenUsage
    AppRoute.KnowledgeCatalog -> AppRoute.KnowledgeCatalog
    AppRoute.Teach -> AppRoute.Teach
    AppRoute.SavedTasks -> AppRoute.SavedTasks
    AppRoute.SavedChecklists -> AppRoute.SavedChecklists
    AppRoute.Workflows -> AppRoute.Workflows
    AppRoute.RunTimeline -> AppRoute.RunTimeline
    AppRoute.ConversationProjects -> AppRoute.ConversationProjects
    AppRoute.RemoteAccess -> AppRoute.RemoteAccess
    AppRoute.Proactive -> AppRoute.Proactive
    AppRoute.ActiveTasks -> AppRoute.ActiveTasks
    AppRoute.PersonalAgent -> AppRoute.PersonalAgent
    AppRoute.AiCalls -> AppRoute.AiCalls
    AppRoute.MiniApps -> AppRoute.MiniApps
    AppRoute.Permissions -> AppRoute.Permissions
    AppRoute.SystemEnhance -> AppRoute.SystemEnhance

    AppRoute.Home,
    is AppRoute.Browser,
    AppRoute.Terminal,
    AppRoute.Workspace,
    AppRoute.Settings,
    AppRoute.VoiceCall,
    -> null
}
