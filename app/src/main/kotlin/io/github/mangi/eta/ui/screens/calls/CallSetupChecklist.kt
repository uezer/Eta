package io.github.mangi.eta.ui.screens.calls

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.calls.AiCallConfig
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class CallSetupStep(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val actionLabel: String,
) {
    DIALER(
        title = "默认电话与接管",
        subtitle = "授予 Eta 默认拨号器角色，来电时可接管响铃、自动接听与通话控制",
        icon = Icons.Rounded.Call,
        actionLabel = "去设置",
    ),
    AUDIO(
        title = "麦克风与通话音频",
        subtitle = "允许麦克风录音权限，用于实时语音听写与 AI 对话",
        icon = Icons.Rounded.Mic,
        actionLabel = "去授权",
    ),
    NOTIFICATIONS(
        title = "来电与代接通知",
        subtitle = "允许推送通知，以便展示来电倒计时、通话状态与跟进提醒",
        icon = Icons.Rounded.Notifications,
        actionLabel = "去开启",
    ),
    STANDBY(
        title = "后台待命与省电策略",
        subtitle = "设为无限制耗电，避免熄屏或后台待命时系统中断自动接听",
        icon = Icons.Rounded.Shield,
        actionLabel = "去设置",
    ),
}

internal data class CallDeviceReadiness(
    val isDefaultDialer: Boolean,
    val micGranted: Boolean,
    val notificationsAllowed: Boolean,
    val batteryUnrestricted: Boolean,
) {
    fun missingSteps(config: AiCallConfig): List<CallSetupStep> = buildList {
        if (!isDefaultDialer) add(CallSetupStep.DIALER)
        if (!micGranted) add(CallSetupStep.AUDIO)
        if (!notificationsAllowed) add(CallSetupStep.NOTIFICATIONS)
        if (config.enabled && !batteryUnrestricted) add(CallSetupStep.STANDBY)
    }
}

internal fun inspectCallDeviceReadiness(context: Context): CallDeviceReadiness {
    val telecom = context.getSystemService(TelecomManager::class.java)
    val isDefaultDialer = runCatching {
        telecom?.defaultDialerPackage == context.packageName
    }.getOrDefault(false)

    val micGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED

    val postNotifGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
    val notificationsAllowed = postNotifGranted &&
        runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(true)

    val power = context.getSystemService(PowerManager::class.java)
    val batteryUnrestricted = runCatching {
        power?.isIgnoringBatteryOptimizations(context.packageName) == true
    }.getOrDefault(false)

    return CallDeviceReadiness(
        isDefaultDialer = isDefaultDialer,
        micGranted = micGranted,
        notificationsAllowed = notificationsAllowed,
        batteryUnrestricted = batteryUnrestricted,
    )
}

internal class CallDeviceActions(
    val readiness: CallDeviceReadiness,
    val requestDefaultDialer: () -> Unit,
    val requestMicPermission: () -> Unit,
    val requestNotificationPermission: () -> Unit,
    val openNotificationSettings: () -> Unit,
    val openBatterySettings: () -> Unit,
    val openAppSettings: () -> Unit,
)

@Composable
internal fun rememberCallDeviceActions(
    onFeedback: (String) -> Unit,
): CallDeviceActions {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var readiness by remember(context) { mutableStateOf(inspectCallDeviceReadiness(context)) }

    fun refresh() {
        readiness = inspectCallDeviceReadiness(context)
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        refresh()
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        refresh()
        if (!granted) onFeedback("未获得麦克风权限，可在系统应用设置中手动开启")
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        refresh()
        if (!granted) onFeedback("未获得通知权限，可在系统通知设置中手动开启")
    }

    val openAppSettings: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent); true }.getOrDefault(false).not()) {
            onFeedback("无法打开系统应用设置页面")
        }
    }

    val openNotificationSettings: () -> Unit = {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(intent); true }.getOrDefault(false).not()) {
            openAppSettings()
        }
    }

    val openBatterySettings: () -> Unit = {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent); true }.getOrDefault(false).not()) {
            openAppSettings()
        }
    }

    val requestDefaultDialer: () -> Unit = {
        val roleManager = context.getSystemService(RoleManager::class.java)
        val launched = if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
            runCatching {
                roleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER))
                true
            }.getOrDefault(false)
        } else {
            false
        }
        if (!launched) {
            val fallback = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(fallback); true }.getOrDefault(false).not()) {
                onFeedback("请在系统“默认应用”中将电话应用设为 Eta")
            }
        }
    }

    val requestMicPermission: () -> Unit = {
        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    val requestNotificationPermission: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings()
        }
    }

    return CallDeviceActions(
        readiness = readiness,
        requestDefaultDialer = requestDefaultDialer,
        requestMicPermission = requestMicPermission,
        requestNotificationPermission = requestNotificationPermission,
        openNotificationSettings = openNotificationSettings,
        openBatterySettings = openBatterySettings,
        openAppSettings = openAppSettings,
    )
}

/**
 * 顶部就绪状态卡片（对应 Mika CallReadyCard）：
 * - 全部就绪时展示绿色状态卡与待命说明
 * - 有缺失项时展示警告底色卡片、缺失项计数与清单，一键进入就绪检查页
 */
@Composable
internal fun CallReadyCard(
    missing: List<CallSetupStep>,
    config: AiCallConfig,
    onOpenChecklist: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val done = missing.isEmpty()
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("call-ready-card"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (done) colors.surface else CallWarnSurface)
                .padding(horizontal = 14.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CallIconTile(
                icon = if (done) Icons.Rounded.CheckCircle else Icons.Rounded.Shield,
                tone = if (done) CallTileTone.Ok else CallTileTone.Warn,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = if (done) "通话环境已就绪" else "还差 ${missing.size} 项准备即可代接",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (done) colors.onSurface else CallWarnColor,
                )
                Text(
                    text = when {
                        !done -> missing.joinToString(" · ") { it.title }
                        config.enabled -> "自动代接待命中 · 响铃 ${config.autoAnswerDelaySec} 秒后接听"
                        else -> "已满足手动接听与发起外呼条件，随时可开启自动代接"
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = colors.onSurfaceVariantSummary,
                )
            }
            Button(
                onClick = onOpenChecklist,
                colors = if (done) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.testTag("call-ready-open"),
            ) {
                Text(
                    text = if (done) "查看" else "去完成",
                    fontSize = 12.sp,
                )
            }
        }
    }
}

/**
 * 独立就绪检查清单子页（对应 Mika CallChecklistPage）：
 * 逐项展示默认拨号器、麦克风音频、来电通知与后台待命策略，并提供一键跳转入口。
 */
@Composable
internal fun CallChecklistSubScreen(
    config: AiCallConfig,
    device: CallDeviceActions,
    onBack: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val missing = device.readiness.missingSteps(config)

    Scaffold(
        topBar = {
            TopAppBar(
                title = "通话就绪检查清单",
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("call-checklist"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("intro") {
                CallFooterNote(
                    text = "AI 电话需要系统默认拨号器接管来电状态，并配合麦克风与通知权限完成代接和外呼。完成下方检查后即可稳定运行。",
                )
            }

            item("steps") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        CallSetupStep.entries.forEachIndexed { index, step ->
                            val isReady = when (step) {
                                CallSetupStep.DIALER -> device.readiness.isDefaultDialer
                                CallSetupStep.AUDIO -> device.readiness.micGranted
                                CallSetupStep.NOTIFICATIONS -> device.readiness.notificationsAllowed
                                CallSetupStep.STANDBY -> device.readiness.batteryUnrestricted
                            }
                            val optionalNow = step == CallSetupStep.STANDBY && !config.enabled && !isReady
                            val tone = when {
                                isReady -> CallTileTone.Ok
                                optionalNow -> CallTileTone.Neutral
                                else -> CallTileTone.Warn
                            }
                            val statusText = when {
                                isReady -> "已就绪"
                                optionalNow -> "开启自动代接时建议配置"
                                else -> "待完成"
                            }
                            val onAction: () -> Unit = when (step) {
                                CallSetupStep.DIALER -> device.requestDefaultDialer
                                CallSetupStep.AUDIO -> device.requestMicPermission
                                CallSetupStep.NOTIFICATIONS -> device.requestNotificationPermission
                                CallSetupStep.STANDBY -> device.openBatterySettings
                            }

                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 64.dp),
                                    color = colors.dividerLine.copy(alpha = 0.6f),
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 13.dp)
                                    .testTag("call-step-${step.name.lowercase()}"),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CallIconTile(icon = step.icon, tone = tone)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = step.title,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = colors.onSurface,
                                        )
                                        CallStatusPill(text = statusText, tone = tone)
                                    }
                                    Text(
                                        text = step.subtitle,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = colors.onSurfaceVariantSummary,
                                    )
                                }
                                if (!isReady) {
                                    Button(
                                        onClick = onAction,
                                        colors = if (optionalNow) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColorsPrimary(),
                                        modifier = Modifier.testTag("call-step-${step.name.lowercase()}-go"),
                                    ) {
                                        Text(step.actionLabel, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item("system_shortcuts_label") {
                CallSectionLabel("系统快捷入口")
            }

            item("system_shortcuts") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ArrowPreference(
                            title = "系统通知渠道设置",
                            summary = "调整来电与代接提醒的响铃、横幅和锁屏显示",
                            onClick = device.openNotificationSettings,
                        )
                        HorizontalDivider(color = colors.dividerLine.copy(alpha = 0.5f))
                        ArrowPreference(
                            title = "电池与后台运行策略",
                            summary = if (device.readiness.batteryUnrestricted) "已允许无限制后台运行" else "建议设为无限制以防止后台断连",
                            onClick = device.openBatterySettings,
                        )
                        HorizontalDivider(color = colors.dividerLine.copy(alpha = 0.5f))
                        ArrowPreference(
                            title = "应用权限详情页",
                            summary = "在系统设置中检查 Eta 的所有权限状态",
                            onClick = device.openAppSettings,
                        )
                    }
                }
            }

            item("summary_note") {
                CallFooterNote(
                    text = if (missing.isEmpty()) {
                        "所有必需项均已就绪。返回「接听」页即可启用 AI 代接，或在「外呼任务」页发起拨号。"
                    } else {
                        "提示：在系统设置中完成授权后返回本页，状态会自动刷新。"
                    },
                )
            }
        }
    }
}
