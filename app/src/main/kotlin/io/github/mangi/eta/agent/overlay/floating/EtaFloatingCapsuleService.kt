package io.github.mangi.eta.agent.overlay.floating

import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.voice.VoiceInteractionSession
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeClient
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.mangi.eta.agent.virtualdisplay.VirtualDisplayController
import io.github.mangi.eta.agent.voice.EtaAssistantOverlayService
import io.github.mangi.eta.agent.voice.EtaAssistantScreenContexts
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AssistantOverlaySettings
import io.github.mangi.eta.data.repository.AppearanceSettingsRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.MainActivity
import io.github.mangi.eta.ui.app.AgentAppTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled

/**
 * 常驻屏幕边缘的悬浮胶囊、扇形快捷菜单与原地浮窗任务卡片服务（Phase 1 + Phase 1.5）：
 *
 * - A1：闲置 3 秒收缩为 20dp 贴边半圆标签（可关闭贴边收起，改为静置淡化）；空闲点击展开 Mika 同款透明错峰扇形菜单；
 * - A1b：有任务运行中点击悬浮球原地弹出 Mika 同款浮窗任务卡片（实时计时、虚拟屏微缩/放大预览、插话引导、一键停止、后台静音）；
 * - A1c：支持三档显示模式（关闭 / 仅任务期间 / 一直显示）、静置不透明度、卡片缩放、全屏自动隐藏与自定义 4 个扇形快捷入口。
 */
internal class EtaFloatingCapsuleService : Service(), LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var windowManager: WindowManager? = null
    private var ballView: ComposeView? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var arcView: ComposeView? = null
    private var taskCardView: ComposeView? = null
    private var taskCardParams: WindowManager.LayoutParams? = null

    private val edgeRightState = mutableStateOf(true)
    private val yFractionState = mutableStateOf(FloatingCapsuleGeometry.DEFAULT_Y_FRACTION)
    private val tuckedAtEdgeState = mutableStateOf(false)
    private val idleDimmedState = mutableStateOf(false)
    private val arcExpandedState = mutableStateOf(false)
    private val arcClosingState = mutableStateOf(false)
    private val taskCardExpandedState = mutableStateOf(false)
    private val taskCardClosingState = mutableStateOf(false)
    private val taskCardInputActiveState = mutableStateOf(false)
    private val activeRunsState = mutableStateOf<List<AgentRuntimeWire.ActiveRunSnapshot>>(emptyList())
    private val settingsState = mutableStateOf(AssistantOverlaySettings())

    private var pendingAction: FloatingArcAction? = null
    private var openArcAfterCardClose: Boolean = false
    private var pollJob: Job? = null
    private var debugDemoMode: Boolean = false
    private var foregroundStarted: Boolean = false
    private var mainActivityForeground: Boolean = false
    private var activityCallbacksRegistered: Boolean = false

    private val activityLifecycleCallbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) {
            if (activity is MainActivity) {
                mainActivityForeground = true
                refreshBallVisibility()
            }
        }

        override fun onActivityPaused(activity: Activity) {
            if (activity is MainActivity) {
                mainActivityForeground = false
                refreshBallVisibility()
            }
        }

        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    private val tuckRunnable = Runnable {
        if (!arcExpandedState.value && !taskCardExpandedState.value) {
            if (settingsState.value.floatingBallHideAtEdge) {
                tuckedAtEdgeState.value = true
                applyDockedLayout()
            } else {
                idleDimmedState.value = true
            }
        }
    }

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        activeInstance = this
        ensureForegroundNotification()
        mainActivityForeground = EtaApp.isMainActivityResumed
        runCatching {
            application?.registerActivityLifecycleCallbacks(activityLifecycleCallbacks)
            activityCallbacksRegistered = true
        }

        scope.launch {
            RuntimeConfigRepository.assistantOverlaySettingsFlow().collect { settings ->
                settingsState.value = settings
                edgeRightState.value = settings.floatingBallEdgeRight
                yFractionState.value = FloatingCapsuleGeometry.clampYFraction(settings.floatingBallYFraction)
                if (!settings.floatingBallHideAtEdge && tuckedAtEdgeState.value) {
                    tuckedAtEdgeState.value = false
                }
                if (!settings.isFloatingBallActive && !debugDemoMode) {
                    removeAllWindows()
                    stopForegroundSafely()
                    stopSelf()
                } else {
                    refreshBallVisibility()
                }
            }
        }
        startActiveRunsPolling()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForegroundNotification()
        when (intent?.action) {
            ACTION_STOP, ACTION_HIDE -> {
                debugDemoMode = false
                cancelRestartFallback(applicationContext)
                VirtualDisplayController.setDebugDemoSnapshot(false)
                removeAllWindows()
                stopForegroundSafely()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_DEBUG_DEMO_EDGE_TAB -> {
                if (BuildConfig.DEBUG && Settings.canDrawOverlays(this)) {
                    debugDemoMode = true
                    activeRunsState.value = emptyList()
                    VirtualDisplayController.setDebugDemoSnapshot(false)
                    if (taskCardView != null) finishDismissTaskCard()
                    if (arcView != null) finishDismissArcMenu()
                    ensureBallWindow()
                    mainHandler.removeCallbacks(tuckRunnable)
                    tuckedAtEdgeState.value = true
                    idleDimmedState.value = false
                    ballView?.visibility = View.VISIBLE
                    applyDockedLayout()
                }
                return START_STICKY
            }
            ACTION_DEBUG_DEMO_ARC_IDLE -> {
                if (BuildConfig.DEBUG && Settings.canDrawOverlays(this)) {
                    debugDemoMode = true
                    activeRunsState.value = emptyList()
                    VirtualDisplayController.setDebugDemoSnapshot(false)
                    if (taskCardView != null) finishDismissTaskCard()
                    if (arcView != null) finishDismissArcMenu()
                    ensureBallWindow()
                    cancelTuck()
                    showArcMenu()
                }
                return START_STICKY
            }
            ACTION_DEBUG_DEMO_ARC_ACTIVE -> {
                if (BuildConfig.DEBUG && Settings.canDrawOverlays(this)) {
                    debugDemoMode = true
                    activeRunsState.value = buildDebugDemoRuns(System.currentTimeMillis())
                    if (taskCardView != null) finishDismissTaskCard()
                    if (arcView != null) finishDismissArcMenu()
                    ensureBallWindow()
                    cancelTuck()
                    showArcMenu()
                }
                return START_STICKY
            }
            ACTION_DEBUG_DEMO_TASK_CARD -> {
                if (BuildConfig.DEBUG && Settings.canDrawOverlays(this)) {
                    debugDemoMode = true
                    val initialState = intent.getStringExtra(EXTRA_DEBUG_INITIAL_STATE)
                    activeRunsState.value = buildDebugDemoRuns(System.currentTimeMillis(), initialState)
                    VirtualDisplayController.setDebugDemoSnapshot(true)
                    ensureBallWindow()
                    cancelTuck()
                    if (arcView != null) finishDismissArcMenu()
                    if (taskCardView != null) finishDismissTaskCard()
                    showTaskCard()
                }
                return START_STICKY
            }
            ACTION_DEBUG_DEMO_PIP -> {
                if (BuildConfig.DEBUG) {
                    debugDemoMode = true
                    val userControlling = intent.getBooleanExtra(EXTRA_DEBUG_USER_CONTROLLING, false)
                    if (taskCardView != null) finishDismissTaskCard()
                    if (arcView != null) finishDismissArcMenu()
                    VirtualDisplayController.setDebugDemoSnapshot(
                        active = true,
                        userControlling = userControlling,
                    )
                }
                return START_STICKY
            }
            ACTION_DEBUG_CLEAR_DEMO -> {
                if (BuildConfig.DEBUG) {
                    debugDemoMode = false
                    activeRunsState.value = emptyList()
                    VirtualDisplayController.setDebugDemoSnapshot(false)
                    if (taskCardView != null) finishDismissTaskCard()
                    if (arcView != null) finishDismissArcMenu()
                    if (!settingsState.value.isFloatingBallActive) {
                        removeAllWindows()
                        stopForegroundSafely()
                        stopSelf()
                        return START_NOT_STICKY
                    }
                    refreshBallVisibility()
                }
                return START_STICKY
            }
            else -> {
                if (!Settings.canDrawOverlays(this)) {
                    AndroidAgentLogger.warn("Floating capsule start skipped: missing overlay permission")
                    stopForegroundSafely()
                    stopSelf()
                    return START_NOT_STICKY
                }
                refreshBallVisibility()
                revealBallAndScheduleTuck()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        mainActivityForeground = false
        if ((settingsState.value.isFloatingBallActive || debugDemoMode) && Settings.canDrawOverlays(this)) {
            ensureForegroundNotification()
            refreshBallVisibility()
            scheduleRestartFallback(applicationContext)
        }
    }

    override fun onDestroy() {
        activeInstance = null
        mainHandler.removeCallbacks(tuckRunnable)
        pollJob?.cancel()
        if (activityCallbacksRegistered) {
            runCatching { application?.unregisterActivityLifecycleCallbacks(activityLifecycleCallbacks) }
            activityCallbacksRegistered = false
        }
        removeAllWindows()
        stopForegroundSafely()
        scope.cancel()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }

    private fun ensureForegroundNotification() {
        if (foregroundStarted) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(
                NotificationChannel(
                    FG_CHANNEL_ID,
                    getString(R.string.floating_capsule_title),
                    NotificationManager.IMPORTANCE_MIN,
                ).apply {
                    setShowBadge(false)
                    setSound(null, null)
                },
            )
            val notification = Notification.Builder(this, FG_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(getString(R.string.floating_capsule_title))
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    FG_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(FG_NOTIFICATION_ID, notification)
            }
            foregroundStarted = true
        }.onFailure { throwable ->
            AndroidAgentLogger.warn("Floating capsule startForeground skipped: ${throwable.safeLogType()}")
        }
    }

    private fun stopForegroundSafely() {
        if (!foregroundStarted) return
        foregroundStarted = false
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    }



    private fun startActiveRunsPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            val client = AgentRuntimeClient(applicationContext, AndroidAgentLogger)
            while (isActive) {
                if (debugDemoMode) {
                    delay(ACTIVE_POLL_MS)
                    continue
                }
                val runs = withContext(Dispatchers.IO) {
                    when (val result = client.queryActiveRuns()) {
                        is AgentRuntimeClient.ActiveRunsQuery.Known -> result.runs
                        AgentRuntimeClient.ActiveRunsQuery.Unavailable -> emptyList()
                    }
                }
                activeRunsState.value = runs
                if (runs.isEmpty() && taskCardExpandedState.value && !taskCardClosingState.value) {
                    taskCardClosingState.value = true
                }
                refreshBallVisibility()
                delay(
                    if (runs.isNotEmpty() || arcExpandedState.value || taskCardExpandedState.value) {
                        ACTIVE_POLL_MS
                    } else {
                        IDLE_POLL_MS
                    },
                )
            }
        }
    }

    private fun isSystemFullscreen(): Boolean {
        val wm = windowManager ?: (getSystemService(Context.WINDOW_SERVICE) as? WindowManager) ?: return false
        return runCatching {
            val insets = wm.currentWindowMetrics.windowInsets
            !insets.isVisible(WindowInsets.Type.statusBars())
        }.getOrDefault(false)
    }

    private fun refreshBallVisibility() {
        val cardOrArcExpanded = taskCardExpandedState.value || arcExpandedState.value
        if (!debugDemoMode && mainActivityForeground && !cardOrArcExpanded) {
            ballView?.visibility = View.GONE
            return
        }
        val settings = settingsState.value
        val shouldShow = debugDemoMode || FloatingCapsuleVisibilityPolicy.shouldShowCapsule(
            mode = settings.resolvedFloatingBallMode,
            activeRunCount = activeRunsState.value.size,
            isFullscreen = isSystemFullscreen(),
            hideFullscreen = settings.floatingBallHideFullscreen,
            cardExpanded = cardOrArcExpanded,
        )
        if (!shouldShow) {
            ballView?.visibility = View.GONE
            return
        }
        ensureBallWindow()
        if (!arcExpandedState.value && !taskCardExpandedState.value) {
            ballView?.visibility = View.VISIBLE
            applyDockedLayout()
        }
    }

    private fun ensureBallWindow() {
        if (ballView != null || !Settings.canDrawOverlays(this)) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm
        val ballSizePx = dpToPx(BALL_SIZE_DP)
        val (screenW, screenH) = screenBounds()
        val lp = WindowManager.LayoutParams(
            ballSizePx,
            ballSizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (edgeRightState.value) (screenW - ballSizePx).coerceAtLeast(0) else 0
            y = FloatingCapsuleGeometry.ballCenterY(yFractionState.value, screenH) - ballSizePx / 2
        }

        val view = createComposeView {
            val settings = settingsState.value
            val activeCount = activeRunsState.value.size
            val opacity = settings.resolvedIdleOpacity.alpha
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                if (tuckedAtEdgeState.value && settings.floatingBallHideAtEdge) {
                    FloatingCapsuleEdgeTab(
                        edgeRight = edgeRightState.value,
                        activeRunCount = activeCount,
                        idleOpacity = opacity,
                        onReveal = { revealBallAndScheduleTuck() },
                    )
                } else {
                    FloatingCapsuleBall(
                        activeRunCount = activeCount,
                        idleDimmed = idleDimmedState.value,
                        idleOpacity = opacity,
                        onTap = {
                            cancelTuck()
                            if (activeRunsState.value.isNotEmpty()) {
                                showTaskCard()
                            } else {
                                showArcMenu()
                            }
                        },
                        onLongPress = {
                            cancelTuck()
                            showArcMenu()
                        },
                        onDragDelta = { dx, dy ->
                            cancelTuck()
                            moveBallBy(dx, dy)
                        },
                        onDragEnd = {
                            snapAndPersistPosition()
                            scheduleTuck()
                        },
                    )
                }
            }
        }
        runCatching { wm.addView(view, lp) }.onFailure { throwable ->
            AndroidAgentLogger.warn("Floating capsule addView failed: ${throwable.safeLogType()}")
            return
        }
        ballView = view
        ballParams = lp
        scheduleTuck()
    }

    private fun revealBallAndScheduleTuck() {
        tuckedAtEdgeState.value = false
        idleDimmedState.value = false
        applyDockedLayout()
        scheduleTuck()
    }

    private fun moveBallBy(dx: Float, dy: Float) {
        val wm = windowManager ?: return
        val view = ballView ?: return
        val lp = ballParams ?: return
        val (screenW, screenH) = screenBounds()
        val ballSizePx = dpToPx(BALL_SIZE_DP)
        lp.width = ballSizePx
        lp.height = ballSizePx
        lp.x = (lp.x + dx.roundToInt()).coerceIn(0, (screenW - ballSizePx).coerceAtLeast(0))
        lp.y = (lp.y + dy.roundToInt()).coerceIn(0, (screenH - ballSizePx).coerceAtLeast(0))
        runCatching { wm.updateViewLayout(view, lp) }
    }

    private fun snapAndPersistPosition() {
        val lp = ballParams ?: return
        val (screenW, screenH) = screenBounds()
        val ballSizePx = dpToPx(BALL_SIZE_DP)
        val snapped = FloatingCapsuleGeometry.snapToEdge(
            centerX = lp.x + ballSizePx / 2f,
            centerY = lp.y + ballSizePx / 2f,
            screenWidth = screenW,
            screenHeight = screenH,
        )
        edgeRightState.value = snapped.edgeRight
        yFractionState.value = snapped.yFraction
        applyDockedLayout()
        scope.launch {
            RuntimeConfigRepository.setAssistantOverlaySettings(
                settingsState.value.copy(
                    floatingBallEdgeRight = snapped.edgeRight,
                    floatingBallYFraction = snapped.yFraction,
                ),
            )
        }
    }

    private fun applyDockedLayout() {
        val wm = windowManager ?: return
        val view = ballView ?: return
        val lp = ballParams ?: return
        val (screenW, screenH) = screenBounds()
        val tucked = tuckedAtEdgeState.value && settingsState.value.floatingBallHideAtEdge
        val w = if (tucked) dpToPx(EDGE_TAB_WIDTH_DP) else dpToPx(BALL_SIZE_DP)
        val h = if (tucked) dpToPx(EDGE_TAB_HEIGHT_DP) else dpToPx(BALL_SIZE_DP)
        lp.width = w
        lp.height = h
        lp.x = if (edgeRightState.value) (screenW - w).coerceAtLeast(0) else 0
        lp.y = (FloatingCapsuleGeometry.ballCenterY(yFractionState.value, screenH) - h / 2)
            .coerceIn(0, (screenH - h).coerceAtLeast(0))
        runCatching { wm.updateViewLayout(view, lp) }
    }

    private fun showTaskCard() {
        if (taskCardView != null || arcView != null) return
        val wm = windowManager ?: return
        val overlayLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        openArcAfterCardClose = false
        taskCardClosingState.value = false
        taskCardInputActiveState.value = false
        taskCardExpandedState.value = true
        ballView?.visibility = View.INVISIBLE

        val view = createComposeView {
            val vdSnapshot by VirtualDisplayController.snapshots.collectAsStateWithLifecycle()
            val mutedPkgs by VirtualDisplayController.mutedPackages.collectAsStateWithLifecycle()
            FloatingTaskCardOverlay(
                runs = activeRunsState.value,
                virtualDisplay = vdSnapshot,
                mutedPackages = mutedPkgs,
                edgeRight = edgeRightState.value,
                cardScale = settingsState.value.resolvedCardScale,
                closing = taskCardClosingState.value,
                inputActive = taskCardInputActiveState.value,
                onOpenInput = { setTaskCardFocusable(true) },
                onSendSteer = { runId, text ->
                    setTaskCardFocusable(false)
                    sendSteerToRun(runId, text)
                },
                onTogglePause = { runId, currentlyPaused ->
                    togglePauseFromCard(runId, currentlyPaused)
                },
                onStopRun = { runId -> cancelRunFromCard(runId) },
                onToggleMute = { pkg ->
                    VirtualDisplayController.togglePackageMute(applicationContext, pkg)
                },
                onOpenConversation = { conversationId ->
                    taskCardClosingState.value = true
                    openConversationOrTasksActivity(conversationId)
                },
                onOpenArcMenu = {
                    openArcAfterCardClose = true
                    taskCardClosingState.value = true
                },
                onDragCard = { _, _ -> /* 卡片偏移由 FloatingTaskCardOverlay 内部维护并回传 */ },
                onHideCapsule = { disableAndStopCapsule() },
                onRequestClose = { taskCardClosingState.value = true },
                onClosed = { finishDismissTaskCard() },
            )
        }
        runCatching { wm.addView(view, overlayLp) }.onFailure { throwable ->
            taskCardExpandedState.value = false
            ballView?.visibility = View.VISIBLE
            AndroidAgentLogger.warn("Floating task card addView failed: ${throwable.safeLogType()}")
            return
        }
        taskCardView = view
        taskCardParams = overlayLp
    }

    private fun setTaskCardFocusable(focusable: Boolean) {
        taskCardInputActiveState.value = focusable
        val wm = windowManager ?: return
        val view = taskCardView ?: return
        val lp = taskCardParams ?: return
        lp.flags = if (focusable) {
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        runCatching { wm.updateViewLayout(view, lp) }
    }

    private fun finishDismissTaskCard() {
        taskCardExpandedState.value = false
        taskCardClosingState.value = false
        taskCardInputActiveState.value = false
        val wm = windowManager
        taskCardView?.let { view ->
            runCatching { wm?.removeViewImmediate(view) }
        }
        taskCardView = null
        taskCardParams = null
        val reopenArc = openArcAfterCardClose
        openArcAfterCardClose = false
        if (reopenArc) {
            showArcMenu()
        } else {
            refreshBallVisibility()
            scheduleTuck()
        }
    }

    private fun sendSteerToRun(runId: String, text: String) {
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                AgentRuntimeClient(applicationContext, AndroidAgentLogger).steerRun(runId, text)
            }
            val msgRes = when (outcome) {
                is AgentRuntimeClient.SteerOutcome.Accepted -> R.string.floating_task_card_steer_sent
                else -> R.string.floating_task_card_steer_failed
            }
            Toast.makeText(applicationContext, getString(msgRes), Toast.LENGTH_SHORT).show()
        }
    }

    private fun togglePauseFromCard(runId: String, currentlyPaused: Boolean) {
        scope.launch {
            withContext(Dispatchers.IO) {
                val client = AgentRuntimeClient(applicationContext, AndroidAgentLogger)
                if (currentlyPaused) {
                    client.resumeRun()
                } else {
                    client.pauseRun(runId)
                }
            }
        }
    }

    private fun cancelRunFromCard(runId: String) {
        scope.launch {
            withContext(Dispatchers.IO) {
                AgentRuntimeClient(applicationContext, AndroidAgentLogger).cancelRun(runId)
            }
            Toast.makeText(
                applicationContext,
                getString(R.string.floating_task_card_stopped_toast),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun showArcMenu() {
        if (arcView != null || taskCardView != null) return
        val wm = windowManager ?: return
        val lp = ballParams ?: return
        val (screenW, screenH) = screenBounds()
        val anchorX = lp.x + lp.width / 2
        val anchorY = lp.y + lp.height / 2
        val overlayLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        pendingAction = null
        arcClosingState.value = false
        arcExpandedState.value = true
        ballView?.visibility = View.INVISIBLE

        val view = createComposeView {
            FloatingCapsuleArcOverlay(
                edgeRight = edgeRightState.value,
                anchorX = anchorX,
                anchorY = anchorY,
                screenWidth = screenW,
                screenHeight = screenH,
                activeRunCount = activeRunsState.value.size,
                customSlots = settingsState.value.resolvedArcSlots,
                showHideAction = settingsState.value.floatingBallShowHideAction,
                closing = arcClosingState.value,
                onAction = { action ->
                    pendingAction = action
                    arcClosingState.value = true
                },
                onRequestClose = {
                    pendingAction = null
                    arcClosingState.value = true
                },
                onClosed = {
                    val chosen = pendingAction
                    pendingAction = null
                    finishDismissArcMenu()
                    if (chosen != null) handleArcAction(chosen)
                },
            )
        }
        runCatching { wm.addView(view, overlayLp) }.onFailure { throwable ->
            arcExpandedState.value = false
            ballView?.visibility = View.VISIBLE
            AndroidAgentLogger.warn("Floating capsule arc addView failed: ${throwable.safeLogType()}")
            return
        }
        arcView = view
    }

    private fun finishDismissArcMenu() {
        arcExpandedState.value = false
        arcClosingState.value = false
        val wm = windowManager
        arcView?.let { view ->
            runCatching { wm?.removeViewImmediate(view) }
        }
        arcView = null
        refreshBallVisibility()
        scheduleTuck()
    }

    private fun handleArcAction(action: FloatingArcAction) {
        when (action) {
            FloatingArcAction.PROGRESS -> {
                if (activeRunsState.value.isNotEmpty()) {
                    showTaskCard()
                } else {
                    openActiveTasksActivity()
                }
            }
            FloatingArcAction.ASK_SCREEN -> launchAskScreenAssistant()
            FloatingArcAction.VOICE,
            FloatingArcAction.TYPE,
            -> {
                val inputMode = if (action == FloatingArcAction.TYPE) {
                    EtaAssistantOverlayService.INPUT_MODE_TEXT
                } else {
                    EtaAssistantOverlayService.INPUT_MODE_VOICE
                }
                startAssistantOverlay(
                    Intent(this, EtaAssistantOverlayService::class.java).apply {
                        this.action = EtaAssistantOverlayService.ACTION_SHOW
                        putExtra(EtaAssistantOverlayService.EXTRA_INPUT_MODE, inputMode)
                    },
                )
            }
            FloatingArcAction.OPEN_APP -> {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    },
                )
            }
            FloatingArcAction.HIDE -> disableAndStopCapsule()
        }
    }

    private fun launchAskScreenAssistant() {
        ballView?.visibility = View.GONE
        scope.launch {
            delay(120L)
            val captured = withContext(Dispatchers.IO) {
                captureCurrentScreenContextForAsk()
            }
            val intent = Intent(this@EtaFloatingCapsuleService, EtaAssistantOverlayService::class.java).apply {
                action = EtaAssistantOverlayService.ACTION_SHOW
                putExtra(
                    EtaAssistantOverlayService.EXTRA_INPUT_MODE,
                    EtaAssistantOverlayService.INPUT_MODE_ASK_SCREEN,
                )
                captured?.first?.let { putExtra(EtaAssistantOverlayService.EXTRA_SCREEN_CONTEXT_ID, it) }
                captured?.second?.let { putExtra(EtaAssistantOverlayService.EXTRA_SCREEN_TEXT, it) }
            }
            startAssistantOverlay(intent)
            refreshBallVisibility()
        }
    }

    private fun captureCurrentScreenContextForAsk(): Pair<String, String?>? {
        val a11y = AgentAccessibilityService.current() ?: return null
        val snapshot = runCatching { a11y.captureNodeSnapshot(maxNodes = 80) }.getOrNull()
        val pkg = snapshot?.packageName?.takeIf { it.isNotBlank() }
            ?: runCatching { a11y.currentPackageName() }.getOrNull()
        val screenText = snapshot?.nodes
            ?.asSequence()
            ?.mapNotNull { node ->
                node.text.trim().ifBlank { node.desc.trim() }.takeIf { it.isNotBlank() }
            }
            ?.distinct()
            ?.joinToString("\n")
            ?.take(4_000)
            ?.takeIf { it.isNotBlank() }
        val shot = runCatching {
            a11y.captureDisplayScreenshot(Display.DEFAULT_DISPLAY).bitmap
        }.getOrNull()
        val foregroundApps = pkg?.let { listOf(ComponentName(it, "")) }.orEmpty()
        val ctx = EtaAssistantScreenContexts.begin(
            flags = if (shot != null) VoiceInteractionSession.SHOW_WITH_SCREENSHOT else 0,
            foregroundApps = foregroundApps,
        )
        if (shot != null) {
            ctx.acceptScreenshot(shot)
        }
        return ctx.id to screenText
    }

    private fun startAssistantOverlay(intent: Intent) {
        runCatching {
            ContextCompat.startForegroundService(this, intent)
        }.onFailure {
            runCatching { startService(intent) }
        }
    }

    private fun disableAndStopCapsule() {
        debugDemoMode = false
        VirtualDisplayController.setDebugDemoSnapshot(false)
        scope.launch {
            RuntimeConfigRepository.setAssistantOverlaySettings(
                settingsState.value.copy(
                    floatingBallEnabled = false,
                    floatingBallMode = FloatingCapsuleMode.OFF.wireValue,
                ),
            )
        }
        removeAllWindows()
        stopForegroundSafely()
        stopSelf()
    }

    private fun openConversationOrTasksActivity(conversationId: String) {
        val trimmed = conversationId.trim()
        val intent = if (trimmed.isNotEmpty() && !debugDemoMode) {
            Intent(this, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_CONVERSATION_ID
                putExtra(MainActivity.EXTRA_CONVERSATION_ID, trimmed)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        } else {
            Intent(this, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_ACTIVE_TASKS
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        }
        startActivity(intent)
    }

    private fun openActiveTasksActivity() {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                this.action = MainActivity.ACTION_OPEN_ACTIVE_TASKS
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
        )
    }

    private fun scheduleTuck() {
        mainHandler.removeCallbacks(tuckRunnable)
        mainHandler.postDelayed(tuckRunnable, IDLE_TUCK_DELAY_MS)
    }

    private fun cancelTuck() {
        mainHandler.removeCallbacks(tuckRunnable)
        idleDimmedState.value = false
        if (tuckedAtEdgeState.value) {
            tuckedAtEdgeState.value = false
            applyDockedLayout()
        }
    }

    private fun removeAllWindows() {
        pendingAction = null
        openArcAfterCardClose = false
        arcExpandedState.value = false
        arcClosingState.value = false
        taskCardExpandedState.value = false
        taskCardClosingState.value = false
        taskCardInputActiveState.value = false
        val wm = windowManager
        taskCardView?.let { view ->
            runCatching { wm?.removeViewImmediate(view) }
        }
        taskCardView = null
        taskCardParams = null
        arcView?.let { view ->
            runCatching { wm?.removeViewImmediate(view) }
        }
        arcView = null
        ballView?.let { view ->
            runCatching { wm?.removeViewImmediate(view) }
        }
        ballView = null
        ballParams = null
    }

    private fun screenBounds(): Pair<Int, Int> {
        val wm = windowManager ?: (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
        val bounds = wm?.currentWindowMetrics?.bounds
        return if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
            bounds.width() to bounds.height()
        } else {
            val dm = resources.displayMetrics
            dm.widthPixels to dm.heightPixels
        }
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).roundToInt()

    private fun createComposeView(content: @androidx.compose.runtime.Composable () -> Unit): ComposeView =
        ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@EtaFloatingCapsuleService)
            setViewTreeSavedStateRegistryOwner(this@EtaFloatingCapsuleService)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                val appearance by AppearanceSettingsRepository.settingsFlow()
                    .collectAsStateWithLifecycle(initialValue = AppearanceSettings())
                AgentAppTheme(appearance = appearance, provideGlassHost = false) {
                    CompositionLocalProvider(LocalSquircleEnabled provides false) {
                        content()
                    }
                }
            }
        }

    companion object {
        const val ACTION_START = "io.github.mangi.eta.floating.START"
        const val ACTION_STOP = "io.github.mangi.eta.floating.STOP"
        const val ACTION_HIDE = "io.github.mangi.eta.floating.HIDE"
        const val ACTION_DEBUG_DEMO_EDGE_TAB = "io.github.mangi.eta.floating.DEBUG_DEMO_EDGE_TAB"
        const val ACTION_DEBUG_DEMO_ARC_IDLE = "io.github.mangi.eta.floating.DEBUG_DEMO_ARC_IDLE"
        const val ACTION_DEBUG_DEMO_ARC_ACTIVE = "io.github.mangi.eta.floating.DEBUG_DEMO_ARC_ACTIVE"
        const val ACTION_DEBUG_DEMO_TASK_CARD = "io.github.mangi.eta.floating.DEBUG_DEMO_TASK_CARD"
        const val ACTION_DEBUG_DEMO_PIP = "io.github.mangi.eta.floating.DEBUG_DEMO_PIP"
        const val ACTION_DEBUG_CLEAR_DEMO = "io.github.mangi.eta.floating.DEBUG_CLEAR_DEMO"
        const val EXTRA_DEBUG_INITIAL_STATE = "extra_debug_initial_state"
        const val EXTRA_DEBUG_USER_CONTROLLING = "extra_debug_user_controlling"
        const val DEBUG_STATE_RUNNING = "running"
        const val DEBUG_STATE_WAITING = "waiting"
        const val DEBUG_STATE_PAUSED = "paused"

        private const val FG_CHANNEL_ID = "eta_floating_capsule"
        private const val FG_NOTIFICATION_ID = 4205
        private const val BALL_SIZE_DP = 48
        private const val EDGE_TAB_WIDTH_DP = 20
        private const val EDGE_TAB_HEIGHT_DP = 40
        private const val IDLE_TUCK_DELAY_MS = 3_000L
        private const val ACTIVE_POLL_MS = 1_500L
        private const val IDLE_POLL_MS = 4_000L

        @Volatile
        private var activeInstance: EtaFloatingCapsuleService? = null

        fun isRunning(): Boolean = activeInstance != null

        internal fun buildDebugDemoRuns(
            nowMs: Long,
            initialState: String? = null,
        ): List<AgentRuntimeWire.ActiveRunSnapshot> {
            val running = AgentRuntimeWire.ActiveRunSnapshot(
                runId = "demo-run-1",
                conversationId = "demo-conv-1",
                phase = AgentRuntimeWire.RunPhase.Running,
                statusText = "正在后台虚拟屏中打开微信并检索未读消息…",
                startedAtEpochMs = nowMs - 14_000L,
                virtualDisplayActive = true,
                targetAppPackage = "com.tencent.mm",
            )
            val waiting = AgentRuntimeWire.ActiveRunSnapshot(
                runId = "demo-run-2",
                conversationId = "demo-conv-2",
                phase = AgentRuntimeWire.RunPhase.Running,
                statusText = "等待微信席位释放后继续发送文件",
                startedAtEpochMs = nowMs - 5_000L,
                virtualDisplayActive = false,
                targetAppPackage = "com.tencent.mm",
                waitingForPackage = "com.tencent.mm",
            )
            val paused = AgentRuntimeWire.ActiveRunSnapshot(
                runId = "demo-run-3",
                conversationId = "demo-conv-3",
                phase = AgentRuntimeWire.RunPhase.Paused,
                statusText = "已暂停：等待你确认后再继续支付宝账单查询",
                startedAtEpochMs = nowMs - 26_000L,
                virtualDisplayActive = false,
                targetAppPackage = "com.eg.android.AlipayGphone",
            )
            return when (initialState?.lowercase()) {
                DEBUG_STATE_WAITING -> listOf(waiting, running, paused)
                DEBUG_STATE_PAUSED -> listOf(paused, running, waiting)
                else -> listOf(running, waiting, paused)
            }
        }

        private const val RESTART_REQUEST_CODE = 4206
        private const val RESTART_FALLBACK_DELAY_MS = 1_200L
        private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun syncFromStoredSettings(context: Context) {
            val appContext = context.applicationContext
            syncScope.launch {
                val enabled = runCatching {
                    RuntimeConfigRepository.assistantOverlaySettingsFlow().first().isFloatingBallActive
                }.getOrDefault(false)
                if (enabled) {
                    withContext(Dispatchers.Main) {
                        syncWithSettings(appContext, enabled = true)
                    }
                }
            }
        }

        private fun cancelRestartFallback(context: Context) {
            val appContext = context.applicationContext
            val restartIntent = Intent(appContext, EtaFloatingCapsuleService::class.java).apply {
                action = ACTION_START
            }
            val flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            val pendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(appContext, RESTART_REQUEST_CODE, restartIntent, flags)
            } else {
                PendingIntent.getService(appContext, RESTART_REQUEST_CODE, restartIntent, flags)
            } ?: return
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            runCatching { alarmManager?.cancel(pendingIntent) }
            runCatching { pendingIntent.cancel() }
        }

        private fun scheduleRestartFallback(context: Context) {
            val appContext = context.applicationContext
            val restartIntent = Intent(appContext, EtaFloatingCapsuleService::class.java).apply {
                action = ACTION_START
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(appContext, RESTART_REQUEST_CODE, restartIntent, flags)
            } else {
                PendingIntent.getService(appContext, RESTART_REQUEST_CODE, restartIntent, flags)
            }
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            runCatching {
                alarmManager.set(
                    AlarmManager.ELAPSED_REALTIME,
                    SystemClock.elapsedRealtime() + RESTART_FALLBACK_DELAY_MS,
                    pendingIntent,
                )
            }
        }

        fun syncWithSettings(context: Context, enabled: Boolean) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, EtaFloatingCapsuleService::class.java)
            if (enabled && Settings.canDrawOverlays(appContext)) {
                intent.action = ACTION_START
                runCatching {
                    ContextCompat.startForegroundService(appContext, intent)
                }.onFailure {
                    runCatching { appContext.startService(intent) }
                }
            } else {
                cancelRestartFallback(appContext)
                runCatching { appContext.stopService(intent) }
            }
        }
    }
}
