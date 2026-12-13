package io.github.mangi.eta.ui.screens.remote

import android.app.KeyguardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.remote.EtaRemoteUnlockGuard
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.FooterHint
import io.github.mangi.eta.ui.components.SecureTextField
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.components.StatusIdle
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.components.StatusWarning
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.components.glassOverlayTextFieldColors
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.MyDevice
import top.yukonga.miuix.kmp.icon.symbol.Security2
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * E2 硬件唤醒与加盐 PIN 解锁守卫 UI 状态容器。
 * 与 [RemoteAccessScreen] 的 GlassDialog overlay 协同工作，避免嵌套弹窗层级错位。
 */
internal class DeviceGuardUiState(
    initialHasPin: Boolean,
) {
    var hasPin by mutableStateOf(initialHasPin)
    var showPinEditor by mutableStateOf(false)
    var showVerifyDialog by mutableStateOf(false)
    var showClearConfirm by mutableStateOf(false)
    var lastWakeResult by mutableStateOf<String?>(null)
    var lastVerifyResult by mutableStateOf<Pair<Boolean, String>?>(null)
    var failedStrikes by mutableIntStateOf(0)
    var lockedUntilMs by mutableLongStateOf(0L)
    var remainingLockSeconds by mutableIntStateOf(0)

    val isLockedOut: Boolean
        get() = remainingLockSeconds > 0
}

@Composable
internal fun rememberDeviceGuardUiState(guard: EtaRemoteUnlockGuard): DeviceGuardUiState {
    val state = remember(guard) { DeviceGuardUiState(guard.hasPin()) }
    LaunchedEffect(state.lockedUntilMs) {
        while (true) {
            val now = System.currentTimeMillis()
            val remainMs = state.lockedUntilMs - now
            if (remainMs <= 0L) {
                state.remainingLockSeconds = 0
                break
            }
            state.remainingLockSeconds = ((remainMs + 999L) / 1000L).toInt().coerceAtLeast(1)
            delay(500L)
        }
    }
    return state
}

/**
 * 远程亮屏与加盐 PIN 解锁守卫设置区（对齐 Mika DeviceAccessSection + Eta E2 守卫逻辑）。
 */
@Composable
internal fun RemoteDeviceGuardSection(
    guard: EtaRemoteUnlockGuard,
    ui: DeviceGuardUiState,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val deviceSecure = remember(context) {
        runCatching {
            context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure
        }.getOrNull() ?: true
    }

    SmallTitle("远程亮屏与解锁守卫（E2）")
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 8.dp),
    ) {
        // 1. 硬件唤醒测试行
        BasicComponent(
            title = "设备硬件唤醒",
            summary = ui.lastWakeResult ?: "允许持有有效令牌的电脑经 /v1/device/wake 唤醒屏幕",
            startAction = {
                GuardStatusIcon(
                    background = colors.primary.copy(alpha = 0.12f),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.MyDevice),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
            endActions = {
                TextButton(
                    text = "测试唤醒",
                    minWidth = 0.dp,
                    minHeight = 32.dp,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    onClick = {
                        val result = guard.wakeDevice(context)
                        ui.lastWakeResult = result
                        onFeedback(result)
                        Toast.makeText(context, result, Toast.LENGTH_SHORT).show()
                    },
                )
            },
        )

        // 2. 加盐 PIN 守卫状态行
        val pinToneColor = when {
            ui.isLockedOut -> StatusError
            ui.hasPin -> StatusSuccess
            deviceSecure -> StatusWarning
            else -> StatusIdle
        }
        val pinSummary = when {
            ui.isLockedOut -> "连续输错 ${EtaRemoteUnlockGuard.MAX_ATTEMPTS} 次，已锁定（剩余 ${ui.remainingLockSeconds} 秒）"
            ui.hasPin -> "已保存加盐 SHA-256 PIN · 点此更换（连续输错 3 次锁定 60 秒）"
            deviceSecure -> "未设置 · 检测到设备已设锁屏密码，远程解锁默认拒绝"
            else -> "未设置 · 远程 /v1/device/unlock 默认拒绝"
        }

        BasicComponent(
            title = "远程解锁 PIN 凭据",
            summary = pinSummary,
            startAction = {
                GuardStatusIcon(
                    background = pinToneColor.copy(alpha = 0.14f),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(
                            if (ui.isLockedOut) MiuixIcons.Symbol.Lock else MiuixIcons.Symbol.Security2,
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
            onClick = { ui.showPinEditor = true },
        )

        // 3. 锁定/校验结果反馈胶囊（有状态时展示）
        if (ui.isLockedOut || ui.lastVerifyResult != null) {
            val (ok, msg) = if (ui.isLockedOut) {
                false to "守卫锁定中：还需等待 ${ui.remainingLockSeconds} 秒，或重新保存 PIN 立即解除锁定"
            } else {
                ui.lastVerifyResult!!
            }
            val bannerTint = if (ok) StatusSuccess else StatusError
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bannerTint.copy(alpha = 0.10f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(bannerTint),
                )
                Text(
                    text = msg,
                    fontSize = 12.sp,
                    color = bannerTint,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        // 4. 操作按钮行（对齐 Mika RowActions）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 14.dp, top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(
                text = if (ui.hasPin) "更换 PIN" else "设置 PIN",
                colors = ButtonDefaults.textButtonColorsPrimary(),
                minHeight = 36.dp,
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                onClick = { ui.showPinEditor = true },
            )
            if (ui.hasPin) {
                TextButton(
                    text = "校验测试",
                    minHeight = 36.dp,
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    onClick = { ui.showVerifyDialog = true },
                )
                TextButton(
                    text = "移除凭据",
                    minHeight = 36.dp,
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    onClick = { ui.showClearConfirm = true },
                )
            }
        }
    }

    FooterHint(
        "默认未启用解锁凭据。PIN 经随机盐 SHA-256 哈希后仅保存在本机，不会发送给模型或电脑；连续输错 ${EtaRemoteUnlockGuard.MAX_ATTEMPTS} 次将自动锁定 ${EtaRemoteUnlockGuard.LOCKOUT_MS / 1000} 秒。",
    )
}

/**
 * 挂载在 [ScaffoldPage] overlay 层的 E2 PIN 编辑、校验测试与清除确认弹窗。
 */
@Composable
internal fun RemoteDeviceGuardDialogs(
    guard: EtaRemoteUnlockGuard,
    ui: DeviceGuardUiState,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val pinState = remember { TextFieldState() }
    val repeatState = remember { TextFieldState() }
    var showPinPlain by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf<String?>(null) }

    val digitFilter = remember {
        InputTransformation {
            val filtered = asCharSequence().filter(Char::isDigit).take(12)
            if (filtered.length != length || asCharSequence().toString() != filtered.toString()) {
                replace(0, length, filtered)
            }
        }
    }

    fun closePinEditor() {
        pinState.clearText()
        repeatState.clearText()
        showPinPlain = false
        pinError = null
        ui.showPinEditor = false
    }

    // 1. 设置 / 更换 PIN 弹窗（双输入确认 + 掩码保护，对齐 Mika DeviceAccessSection）
    val pinValue = pinState.text.toString()
    val repeatValue = repeatState.text.toString()
    val mismatch = repeatValue.isNotEmpty() && pinValue != repeatValue
    val canSavePin = pinValue.length in 4..12 && pinValue == repeatValue

    GlassDialog(
        show = ui.showPinEditor,
        backdrop = currentGlassOverlayBackdrop(),
        title = if (ui.hasPin) "更换远程解锁 PIN" else "设置远程解锁 PIN",
        summary = "输入 4–12 位数字 PIN。新凭据将覆盖旧凭据并重置锁定计数。",
        onDismissRequest = ::closePinEditor,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SecureTextField(
                state = pinState,
                label = "新 PIN（4–12 位数字）",
                visible = showPinPlain,
                colors = glassOverlayTextFieldColors(),
                inputTransformation = digitFilter,
                trailingIcon = {
                    IconButton(onClick = { showPinPlain = !showPinPlain }) {
                        Icon(
                            painter = rememberSymbolPainter(
                                if (showPinPlain) MiuixIcons.Symbol.Show else MiuixIcons.Symbol.Hide,
                            ),
                            contentDescription = if (showPinPlain) "隐藏" else "显示",
                        )
                    }
                },
            )
            SecureTextField(
                state = repeatState,
                label = "再次确认 PIN",
                visible = showPinPlain,
                colors = glassOverlayTextFieldColors(),
                inputTransformation = digitFilter,
            )
            if (mismatch) {
                Text(
                    text = "两次输入的 PIN 不一致",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.error,
                )
            } else if (pinError != null) {
                Text(
                    text = pinError.orEmpty(),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.error,
                )
            } else {
                Text(
                    text = "采用随机 128-bit 盐 + SHA-256 哈希校验，不保存明文。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            DialogActions(
                modifier = Modifier.padding(top = 6.dp),
                confirmText = "保存凭据",
                confirmEnabled = canSavePin,
                onCancel = ::closePinEditor,
                onConfirm = {
                    runCatching {
                        guard.setPin(pinValue)
                        ui.hasPin = true
                        ui.failedStrikes = 0
                        ui.lockedUntilMs = 0L
                        ui.remainingLockSeconds = 0
                        ui.lastVerifyResult = null
                        onFeedback("远程解锁 PIN 已保存")
                        Toast.makeText(context, "远程解锁 PIN 已保存", Toast.LENGTH_SHORT).show()
                        closePinEditor()
                    }.onFailure { err ->
                        pinError = err.message ?: "PIN 格式无效"
                    }
                },
            )
        }
    }

    // 2. PIN 校验测试弹窗（真实调用 verifyPin，可直观验证 3 次失败 60 秒锁定）
    val testPinState = remember { TextFieldState() }
    var testMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    fun closeVerifyDialog() {
        testPinState.clearText()
        testMessage = null
        ui.showVerifyDialog = false
    }

    GlassDialog(
        show = ui.showVerifyDialog,
        backdrop = currentGlassOverlayBackdrop(),
        title = "测试 PIN 解锁守卫",
        summary = "直接调用本机 EtaRemoteUnlockGuard 校验，连续输错 3 次将触发 60 秒锁定。",
        onDismissRequest = ::closeVerifyDialog,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SecureTextField(
                state = testPinState,
                label = "输入待验证 PIN",
                visible = false,
                colors = glassOverlayTextFieldColors(),
                inputTransformation = digitFilter,
                enabled = !ui.isLockedOut,
            )
            val displayFeedback = if (ui.isLockedOut) {
                false to "输错次数过多，已锁定（剩余 ${ui.remainingLockSeconds} 秒）"
            } else {
                testMessage
            }
            displayFeedback?.let { (ok, msg) ->
                Text(
                    text = msg,
                    style = MiuixTheme.textStyles.body2,
                    color = if (ok) StatusSuccess else MiuixTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium,
                )
            }
            DialogActions(
                modifier = Modifier.padding(top = 6.dp),
                confirmText = if (ui.isLockedOut) "已锁定 (${ui.remainingLockSeconds}s)" else "立即校验",
                cancelText = "关闭",
                confirmEnabled = !ui.isLockedOut && testPinState.text.isNotEmpty(),
                onCancel = ::closeVerifyDialog,
                onConfirm = {
                    val result = guard.verifyPin(testPinState.text.toString())
                    testMessage = result
                    ui.lastVerifyResult = result
                    onFeedback(result.second)
                    if (result.first) {
                        ui.failedStrikes = 0
                        ui.lockedUntilMs = 0L
                        testPinState.clearText()
                    } else {
                        if (result.second.contains("已锁定")) {
                            val secMatch = Regex("(\\d+)\\s*[s秒]").find(result.second)
                            val secs = secMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 60L
                            ui.lockedUntilMs = System.currentTimeMillis() + secs * 1000L
                            ui.failedStrikes = 0
                        } else {
                            ui.failedStrikes += 1
                        }
                        testPinState.clearText()
                    }
                },
            )
        }
    }

    // 3. 移除 PIN 二次确认弹窗
    GlassDialog(
        show = ui.showClearConfirm,
        backdrop = currentGlassOverlayBackdrop(),
        title = "移除已保存的 PIN？",
        summary = "移除后，远程 /v1/device/unlock 请求将默认拒绝，直到重新设置新 PIN。",
        onDismissRequest = { ui.showClearConfirm = false },
    ) {
        DialogActions(
            confirmText = "移除",
            destructive = true,
            onCancel = { ui.showClearConfirm = false },
            onConfirm = {
                guard.clearPin()
                ui.hasPin = false
                ui.failedStrikes = 0
                ui.lockedUntilMs = 0L
                ui.remainingLockSeconds = 0
                ui.lastVerifyResult = null
                ui.showClearConfirm = false
                onFeedback("已清除远程解锁 PIN")
                Toast.makeText(context, "已移除远程解锁 PIN", Toast.LENGTH_SHORT).show()
            },
        )
    }
}

@Composable
private fun GuardStatusIcon(
    background: Color,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
