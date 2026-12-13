package io.github.mangi.eta.ui.screens.calls

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Mic
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Phone
import top.yukonga.miuix.kmp.icon.symbol.Security2
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val REQUIRED_PHONE_PERMISSIONS: Array<String> = arrayOf(
    Manifest.permission.CALL_PHONE,
    Manifest.permission.READ_PHONE_STATE,
    Manifest.permission.ANSWER_PHONE_CALLS,
)

internal enum class CallSetupStep(
    val title: String,
    val subtitle: String,
    val icon: VariableSymbol,
    val actionLabel: String,
) {
    PHONE(
        title = "电话与自动接听权限",
        subtitle = "授予拨打电话、读取通话状态与接听权限，支持 AI 外呼与来电处理",
        icon = MiuixIcons.Symbol.Phone,
        actionLabel = "去授权",
    ),
    DIALER(
        title = "默认电话与接管",
        subtitle = "授予 Eta 默认拨号器角色，来电时可接管响铃、自动接听与通话控制",
        icon = MiuixIcons.Symbol.Phone,
        actionLabel = "去设置",
    ),
    AUDIO(
        title = "麦克风与通话音频",
        subtitle = "允许麦克风录音权限，用于实时语音听写与 AI 对话",
        icon = MiuixIcons.Symbol.Mic,
        actionLabel = "去授权",
    ),
    NOTIFICATIONS(
        title = "来电与代接通知",
        subtitle = "允许推送通知，以便展示来电倒计时、通话状态与跟进提醒",
        icon = MiuixIcons.Symbol.Notifications,
        actionLabel = "去开启",
    ),
    STANDBY(
        title = "后台待命与省电策略",
        subtitle = "设为无限制耗电，避免熄屏或后台待命时系统中断自动接听",
        icon = MiuixIcons.Symbol.Security2,
        actionLabel = "去设置",
    ),
}

internal data class CallDeviceReadiness(
    val phonePermissionsGranted: Boolean,
    val isDefaultDialer: Boolean,
    val micGranted: Boolean,
    val notificationsAllowed: Boolean,
    val batteryUnrestricted: Boolean,
) {
    val hasMissingRuntimePermissions: Boolean
        get() = !phonePermissionsGranted || !micGranted || !notificationsAllowed

    fun missingSteps(config: AiCallConfig): List<CallSetupStep> = buildList {
        if (!phonePermissionsGranted) add(CallSetupStep.PHONE)
        if (!isDefaultDialer) add(CallSetupStep.DIALER)
        if (!micGranted) add(CallSetupStep.AUDIO)
        if (!notificationsAllowed) add(CallSetupStep.NOTIFICATIONS)
        if (config.enabled && !batteryUnrestricted) add(CallSetupStep.STANDBY)
    }
}

internal fun inspectCallDeviceReadiness(context: Context): CallDeviceReadiness {
    val phonePermissionsGranted = REQUIRED_PHONE_PERMISSIONS.all { perm ->
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    val telecom = context.getSystemService(TelecomManager::class.java)
    val roleManager = context.getSystemService(RoleManager::class.java)
    val isDefaultDialer = runCatching {
        telecom?.defaultDialerPackage == context.packageName ||
            roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) == true
    }.getOrDefault(false)

    val micGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED

    val postNotifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
    val notificationsAllowed = postNotifGranted &&
        runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(true)

    val power = context.getSystemService(PowerManager::class.java)
    val batteryUnrestricted = runCatching {
        power?.isIgnoringBatteryOptimizations(context.packageName) == true
    }.getOrDefault(false)

    return CallDeviceReadiness(
        phonePermissionsGranted = phonePermissionsGranted,
        isDefaultDialer = isDefaultDialer,
        micGranted = micGranted,
        notificationsAllowed = notificationsAllowed,
        batteryUnrestricted = batteryUnrestricted,
    )
}

internal class CallDeviceActions(
    val readiness: CallDeviceReadiness,
    val requestPhonePermissions: () -> Unit,
    val requestAllRuntimePermissions: () -> Unit,
    val requestDefaultDialer: () -> Unit,
    val requestMicPermission: () -> Unit,
    val requestNotificationPermission: () -> Unit,
    val openDefaultAppsSettings: () -> Unit,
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

    fun refresh(): CallDeviceReadiness {
        val latest = inspectCallDeviceReadiness(context)
        readiness = latest
        return latest
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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

    val openDefaultAppsSettings: () -> Unit = {
        val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent); true }.getOrDefault(false).not()) {
            openAppSettings()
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
        val directIntent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launchedDirect = runCatching { context.startActivity(directIntent); true }.getOrDefault(false)
        if (!launchedDirect) {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(fallback); true }.getOrDefault(false).not()) {
                openAppSettings()
            }
        }
    }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        val latest = refresh()
        if (latest.isDefaultDialer) {
            onFeedback("已将 Eta 设为默认电话应用")
        } else {
            onFeedback("未授予默认电话角色，可点下方「系统默认电话应用设置」手动切换")
        }
    }

    val phonePermsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val latest = refresh()
        if (latest.phonePermissionsGranted) {
            onFeedback("已获得电话与接听权限")
        } else {
            val deniedCount = results.values.count { !it }
            onFeedback("仍有 $deniedCount 项电话权限未授予，可在系统应用设置中手动开启")
        }
    }

    val allRuntimePermsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val latest = refresh()
        if (!latest.hasMissingRuntimePermissions) {
            onFeedback("电话、麦克风与通知权限已全部就绪")
        } else {
            onFeedback("部分运行时权限未授予，请继续完成剩余授权或前往系统应用设置")
        }
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        refresh()
        if (granted) {
            onFeedback("已获得麦克风权限")
        } else {
            onFeedback("未获得麦克风权限，可在系统应用设置中手动开启")
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        refresh()
        if (granted) {
            onFeedback("已获得通知权限")
        } else {
            onFeedback("未获得通知权限，可在系统通知设置中手动开启")
        }
    }

    val requestPhonePermissions: () -> Unit = {
        val missing = REQUIRED_PHONE_PERMISSIONS.filter { perm ->
            ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            phonePermsLauncher.launch(missing.toTypedArray())
        } else {
            refresh()
        }
    }

    val requestAllRuntimePermissions: () -> Unit = {
        val missing = buildList {
            REQUIRED_PHONE_PERMISSIONS.forEach { perm ->
                if (ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED) {
                    add(perm)
                }
            }
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (missing.isNotEmpty()) {
            allRuntimePermsLauncher.launch(missing.toTypedArray())
        } else {
            val latest = refresh()
            if (!latest.notificationsAllowed) {
                openNotificationSettings()
            }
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
            openDefaultAppsSettings()
        }
    }

    val requestMicPermission: () -> Unit = {
        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    val requestNotificationPermission: () -> Unit = {
        val needRuntime = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        if (needRuntime) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings()
        }
    }

    return CallDeviceActions(
        readiness = readiness,
        requestPhonePermissions = requestPhonePermissions,
        requestAllRuntimePermissions = requestAllRuntimePermissions,
        requestDefaultDialer = requestDefaultDialer,
        requestMicPermission = requestMicPermission,
        requestNotificationPermission = requestNotificationPermission,
        openDefaultAppsSettings = openDefaultAppsSettings,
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
                icon = if (done) MiuixIcons.Symbol.Ok else MiuixIcons.Symbol.Security2,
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
                    text = if (done) "查看" else "去授权",
                    fontSize = 12.sp,
                )
            }
        }
    }
}

/**
 * 独立就绪检查清单子页（对应 Mika CallChecklistPage）：
 * 逐项展示电话权限、默认拨号器、麦克风音频、来电通知与后台待命策略，并提供一键申请与系统跳转入口。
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
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                            contentDescription = "返回",
                        )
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
                    text = "AI 电话需要电话权限与系统默认拨号器接管来电状态，并配合麦克风与通知权限完成代接和外呼。完成下方检查后即可稳定运行。",
                )
            }

            if (device.readiness.hasMissingRuntimePermissions) {
                item("quick_grant") {
                    Button(
                        onClick = device.requestAllRuntimePermissions,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("call-grant-all-runtime"),
                    ) {
                        Text("一键申请电话 / 麦克风 / 通知权限", fontSize = 14.sp)
                    }
                }
            }

            item("steps") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        CallSetupStep.entries.forEachIndexed { index, step ->
                            val isReady = when (step) {
                                CallSetupStep.PHONE -> device.readiness.phonePermissionsGranted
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
                                CallSetupStep.PHONE -> device.requestPhonePermissions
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
                            title = "系统默认电话应用设置",
                            summary = if (device.readiness.isDefaultDialer) "Eta 已是默认电话应用" else "在系统默认应用中将「电话」设为 Eta",
                            onClick = device.openDefaultAppsSettings,
                        )
                        HorizontalDivider(color = colors.dividerLine.copy(alpha = 0.5f))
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
                        "提示：在系统弹窗或设置中完成授权后返回本页，状态会自动刷新。"
                    },
                )
            }
        }
    }
}
