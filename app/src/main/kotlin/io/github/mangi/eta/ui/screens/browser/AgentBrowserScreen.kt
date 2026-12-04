package io.github.mangi.eta.ui.screens.browser

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.setTextAndSelectAll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.browser.AgentBrowserSession
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.agent.voice.EtaAssistantOverlayService
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val EXTRA_AUTO_SUBMIT = "io.github.mangi.eta.agent.voice.extra.AUTO_SUBMIT"

/** 挂载会话原有的 WebView，页面自身持有地址栏及系统栏 Insets。 */
@Composable
internal fun AgentBrowserScreen(
    session: AgentBrowserSession,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val isZh = remember { Locale.getDefault().language == "zh" }
    val noExternalAppMessage = stringResource(R.string.browser_no_external_app)
    val snapshot by session.snapshots.collectAsStateWithLifecycle()
    val address = remember(session) { TextFieldState() }
    var addressFocused by remember(session) { mutableStateOf(false) }
    var actionPending by remember(session) { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var keepAliveActive by remember(session) { mutableStateOf(false) }
    var keepAliveRemainingSec by remember(session) { mutableIntStateOf(BrowserPagePromptBuilder.DEFAULT_KEEP_ALIVE_SECONDS) }
    var keepAliveWakeLock by remember(session) { mutableStateOf<PowerManager.WakeLock?>(null) }
    val keepAliveLeaseId = remember(session) { "browser-keep-alive:${System.identityHashCode(session)}" }
    val askablePage = BrowserPagePromptBuilder.isAskableUrl(snapshot.url)
    val summarizePrompt = stringResource(R.string.browser_ask_prompt_summarize)
    val keyPointsPrompt = stringResource(R.string.browser_ask_prompt_keypoints)
    val customPrompt = stringResource(R.string.browser_ask_prompt_custom)

    fun releaseKeepAliveResources() {
        AgentExecutionService.release(keepAliveLeaseId)
        runCatching {
            keepAliveWakeLock?.let { wakeLock ->
                if (wakeLock.isHeld) wakeLock.release()
            }
        }
        keepAliveWakeLock = null
    }

    fun activateKeepAliveNow(checkBatteryOptimization: Boolean) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (checkBatteryOptimization) {
            val ignoringBatteryOpt = powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true
            if (!ignoringBatteryOpt) {
                val batteryHint = if (isZh) {
                    "建议允许 Eta 忽略电池优化，以防止后台保活被系统回收"
                } else {
                    "Allow Eta to ignore battery optimizations for reliable background keep-alive"
                }
                Toast.makeText(context, batteryHint, Toast.LENGTH_LONG).show()
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            "package:${context.packageName}".toUri(),
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
        }

        val acquired = AgentExecutionService.acquire(
            context = context.applicationContext,
            id = keepAliveLeaseId,
            allowBoundFallback = true,
        ) {
            keepAliveActive = false
            releaseKeepAliveResources()
        }
        if (!acquired) {
            val failedMsg = if (isZh) "无法启动后台保活服务，请检查通知权限" else "Unable to start background keep-alive service"
            Toast.makeText(context, failedMsg, Toast.LENGTH_SHORT).show()
            return
        }

        runCatching {
            keepAliveWakeLock?.let { wakeLock ->
                if (wakeLock.isHeld) wakeLock.release()
            }
            val wakeLock = powerManager?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "eta:browser_keep_alive",
            )?.apply {
                setReferenceCounted(false)
                acquire(BrowserPagePromptBuilder.DEFAULT_KEEP_ALIVE_SECONDS * 1_000L)
            }
            keepAliveWakeLock = wakeLock
        }

        keepAliveRemainingSec = BrowserPagePromptBuilder.DEFAULT_KEEP_ALIVE_SECONDS
        keepAliveActive = true
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            activateKeepAliveNow(checkBatteryOptimization = true)
        } else {
            val deniedHint = if (isZh) {
                "需要通知权限才能显示前台保活状态，请在系统设置中开启通知权限"
            } else {
                "Notification permission is required for foreground keep-alive"
            }
            Toast.makeText(context, deniedHint, Toast.LENGTH_LONG).show()
        }
    }

    fun requestEnableKeepAlive(userInitiated: Boolean) {
        val hasNotificationPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!hasNotificationPermission) {
            if (userInitiated) {
                val notifyHint = if (isZh) {
                    "开启网页后台保活前，请先授予通知权限"
                } else {
                    "Please grant notification permission before enabling page keep-alive"
                }
                Toast.makeText(context, notifyHint, Toast.LENGTH_LONG).show()
                runCatching {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            return
        }
        activateKeepAliveNow(checkBatteryOptimization = userInitiated)
    }

    fun disableKeepAlive() {
        keepAliveActive = false
        releaseKeepAliveResources()
    }

    DisposableEffect(session) {
        onDispose {
            releaseKeepAliveResources()
        }
    }

    LaunchedEffect(snapshot.lastAgentRunId, askablePage) {
        if (!snapshot.lastAgentRunId.isNullOrBlank() && askablePage && !keepAliveActive) {
            requestEnableKeepAlive(userInitiated = false)
        }
    }
    LaunchedEffect(keepAliveActive) {
        if (!keepAliveActive) {
            releaseKeepAliveResources()
            return@LaunchedEffect
        }
        while (keepAliveActive && keepAliveRemainingSec > 0) {
            delay(1_000L)
            keepAliveRemainingSec -= 1
        }
        if (keepAliveRemainingSec <= 0) {
            disableKeepAlive()
        }
    }

    fun launchAskPage(instruction: String, autoSubmit: Boolean = false) {
        if (!askablePage) return
        if (!Settings.canDrawOverlays(context)) {
            val overlayHint = if (isZh) {
                "请先授予悬浮窗权限，再在浏览器内唤起 Eta 助手"
            } else {
                "Please grant overlay permission to ask Eta from the browser"
            }
            Toast.makeText(context, overlayHint, Toast.LENGTH_LONG).show()
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        "package:${context.packageName}".toUri(),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return
        }
        val prompt = BrowserPagePromptBuilder.buildPageAskPrompt(
            title = snapshot.title,
            url = snapshot.url,
            instruction = instruction,
        )
        runCatching {
            val intent = Intent(context, EtaAssistantOverlayService::class.java).apply {
                action = EtaAssistantOverlayService.ACTION_SHOW
                putExtra(EtaAssistantOverlayService.EXTRA_INPUT_MODE, EtaAssistantOverlayService.INPUT_MODE_TEXT)
                putExtra(EtaAssistantOverlayService.EXTRA_INITIAL_PROMPT, prompt)
                putExtra(EXTRA_AUTO_SUBMIT, autoSubmit)
            }
            ContextCompat.startForegroundService(context, intent)
        }.onFailure { failure ->
            AndroidAgentLogger.warn("Browser ask overlay launch failed: type=${failure.safeLogType()}")
        }
    }

    // 编辑期间不覆盖用户输入；非编辑态仅显示域名，进入编辑时还原完整地址。
    LaunchedEffect(address, addressFocused) {
        if (addressFocused) {
            address.setTextAndSelectAll(snapshot.displayUrl)
        }
    }
    LaunchedEffect(address, snapshot.displayUrl, snapshot.host, addressFocused) {
        if (!addressFocused) address.setTextAndPlaceCursorAtEnd(snapshot.host.ifBlank { snapshot.displayUrl })
    }
    LaunchedEffect(snapshot.error) {
        snapshot.error?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    fun launchBrowserAction(action: () -> Unit) {
        if (actionPending) return
        actionPending = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AndroidAgentLogger.warn("Browser user action failed: type=${failure.safeLogType()}")
                Toast.makeText(context, R.string.browser_user_action_failed, Toast.LENGTH_SHORT).show()
            } finally {
                actionPending = false
            }
        }
    }

    fun navigate() {
        val input = address.text.toString().trim()
        val target = if (input.isNotBlank() && input == snapshot.displayUrl) {
            snapshot.url
        } else {
            resolveBrowserAddress(input) ?: return
        }
        if (target.isBlank() || actionPending) return
        focusManager.clearFocus()
        keyboard?.hide()
        launchBrowserAction { session.navigateFromUser(context.applicationContext, target) }
    }

    val onConfirmClear: () -> Unit = {
        showClearDataDialog = false
        launchBrowserAction { BrowserSessionRegistry.clearSharedBrowsingData(context.applicationContext) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .imePadding()
            .navigationBarsPadding(),
    ) {
        BrowserAddressBar(
            snapshot = snapshot,
            address = address,
            focused = addressFocused,
            onFocusChange = { addressFocused = it },
            actionPending = actionPending,
            onExit = onBack,
            onGo = ::navigate,
            onBack = { launchBrowserAction { session.goBackFromUser() } },
            onForward = { launchBrowserAction { session.goForwardFromUser() } },
            onRefreshOrStop = {
                if (snapshot.isLoading) {
                    session.stopFromUser()
                } else {
                    launchBrowserAction { session.reloadFromUser() }
                }
            },
            onOpenExternal = {
                if (snapshot.url.startsWith("http://") || snapshot.url.startsWith("https://")) {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, snapshot.url.toUri()))
                    } catch (_: android.content.ActivityNotFoundException) {
                        Toast.makeText(context, noExternalAppMessage, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onClosePage = {
                focusManager.clearFocus()
                keyboard?.hide()
                disableKeepAlive()
                launchBrowserAction { session.resetFromUser() }
            },
            onClearData = { showClearDataDialog = true },
        )
        BrowserKeptPageBar(
            visible = keepAliveActive && askablePage,
            hostLabel = snapshot.host.ifBlank { snapshot.title },
            remainingSeconds = keepAliveRemainingSec,
            onCloseKept = {
                disableKeepAlive()
                launchBrowserAction { session.resetFromUser() }
            },
        )
        BrowserWebViewHost(session = session, modifier = Modifier.weight(1f))
        BrowserPageAskBar(
            visible = askablePage,
            keptActive = keepAliveActive,
            onToggleKeepAlive = {
                if (keepAliveActive) {
                    disableKeepAlive()
                } else {
                    requestEnableKeepAlive(userInitiated = true)
                }
            },
            onAskSummarize = { launchAskPage(summarizePrompt, autoSubmit = true) },
            onAskKeyPoints = { launchAskPage(keyPointsPrompt, autoSubmit = true) },
            onAskCustom = { launchAskPage(customPrompt, autoSubmit = false) },
            onAskQuestion = { question -> launchAskPage(question, autoSubmit = true) },
        )
    }

    GlassDialog(
        show = showClearDataDialog,
        backdrop = currentGlassOverlayBackdrop(),
        title = stringResource(R.string.browser_clear_shared_data),
        summary = stringResource(R.string.browser_clear_shared_data_message),
        onDismissRequest = { showClearDataDialog = false },
    ) {
        DialogActions(
            confirmText = stringResource(R.string.browser_clear_shared_data),
            confirmEnabled = !actionPending,
            destructive = true,
            onCancel = { showClearDataDialog = false },
            onConfirm = onConfirmClear,
        )
    }
}
