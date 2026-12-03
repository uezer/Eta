package io.github.mangi.eta.agent.overlay.floating

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import io.github.mangi.eta.R
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 系统下拉状态栏快捷设置磁贴（Phase 1.5 - A1c，对齐 Mika `CapsuleTileService`）：
 *
 * Manifest 默认禁用，由用户在「助手与浮层设置」里主动开启「允许添加到系统快捷设置」后才对系统可见；
 * 点击一键在「关闭」与「一直显示」之间切换悬浮胶囊，无悬浮窗权限时引导跳转授权。
 */
internal class EtaFloatingCapsuleTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        collectJob?.cancel()
        collectJob = scope.launch {
            RuntimeConfigRepository.assistantOverlaySettingsFlow().collect { settings ->
                refreshTile(settings.resolvedFloatingBallMode)
            }
        }
    }

    override fun onStopListening() {
        collectJob?.cancel()
        collectJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            unlockAndRun { toggleCapsule() }
        } else {
            toggleCapsule()
        }
    }

    private fun toggleCapsule() {
        scope.launch {
            val current = runCatching {
                RuntimeConfigRepository.assistantOverlaySettingsFlow().first()
            }.getOrDefault(io.github.mangi.eta.data.model.AssistantOverlaySettings())
            val currentMode = current.resolvedFloatingBallMode
            if (currentMode != FloatingCapsuleMode.OFF) {
                RuntimeConfigRepository.setAssistantOverlaySettings(
                    current.copy(
                        floatingBallEnabled = false,
                        floatingBallMode = FloatingCapsuleMode.OFF.wireValue,
                    ),
                )
                EtaFloatingCapsuleService.syncWithSettings(this@EtaFloatingCapsuleTileService, false)
                refreshTile(FloatingCapsuleMode.OFF)
                return@launch
            }

            if (!Settings.canDrawOverlays(this@EtaFloatingCapsuleTileService)) {
                Toast.makeText(
                    this@EtaFloatingCapsuleTileService,
                    getString(R.string.floating_capsule_permission_needed),
                    Toast.LENGTH_SHORT,
                ).show()
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (Build.VERSION.SDK_INT >= 34) {
                    startActivityAndCollapse(
                        PendingIntent.getActivity(
                            this@EtaFloatingCapsuleTileService,
                            7410,
                            intent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    startActivityAndCollapse(intent)
                }
                return@launch
            }

            RuntimeConfigRepository.setAssistantOverlaySettings(
                current.copy(
                    floatingBallEnabled = true,
                    floatingBallMode = FloatingCapsuleMode.ALWAYS.wireValue,
                ),
            )
            EtaFloatingCapsuleService.syncWithSettings(this@EtaFloatingCapsuleTileService, true)
            refreshTile(FloatingCapsuleMode.ALWAYS)
        }
    }

    private fun refreshTile(mode: FloatingCapsuleMode) {
        val tile = qsTile ?: return
        val canDraw = Settings.canDrawOverlays(this)
        tile.label = getString(R.string.floating_capsule_tile_label)
        tile.state = if (mode != FloatingCapsuleMode.OFF && canDraw) {
            Tile.STATE_ACTIVE
        } else {
            Tile.STATE_INACTIVE
        }
        tile.subtitle = when {
            mode == FloatingCapsuleMode.OFF -> getString(R.string.floating_capsule_mode_off)
            !canDraw -> getString(R.string.floating_capsule_tile_need_permission)
            mode == FloatingCapsuleMode.DURING_TASKS -> getString(R.string.floating_capsule_mode_tasks)
            else -> getString(R.string.floating_capsule_mode_always)
        }
        tile.updateTile()
    }

    companion object {
        private fun component(context: Context): ComponentName =
            ComponentName(context.applicationContext, EtaFloatingCapsuleTileService::class.java)

        fun isAvailable(context: Context): Boolean =
            context.packageManager.getComponentEnabledSetting(component(context)) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED

        fun setAvailable(context: Context, available: Boolean) {
            val state = if (available) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            context.packageManager.setComponentEnabledSetting(
                component(context),
                state,
                PackageManager.DONT_KILL_APP,
            )
            if (available) {
                runCatching { requestListeningState(context, component(context)) }
            }
        }
    }
}
