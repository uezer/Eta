package io.github.mangi.eta.ui.screens.browser

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import java.util.Locale
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Bookmark
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val KeptBannerBg = Color(0xFF1E8E5A).copy(alpha = 0.14f)
private val KeptBannerAccent = Color(0xFF1E8E5A)
private val AskSparkAccent = Color(0xFF7B5CFF)

/**
 * 后台保活网页状态条（对齐 Mika `KeptPageRow`）：展示保活倒计时与一键关闭按钮。
 */
@Composable
internal fun BrowserKeptPageBar(
    visible: Boolean,
    hostLabel: String,
    remainingSeconds: Int,
    onCloseKept: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(visible = visible, modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(KeptBannerBg)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Bookmark),
                contentDescription = null,
                tint = KeptBannerAccent,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(
                    R.string.browser_kept_page_status,
                    hostLabel.ifBlank { stringResource(R.string.browser_current_page_fallback) },
                    BrowserPagePromptBuilder.formatKeepAliveCountdown(remainingSeconds),
                ),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = KeptBannerAccent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(KeptBannerAccent.copy(alpha = 0.16f))
                    .clickable(role = Role.Button, onClick = onCloseKept)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                    contentDescription = null,
                    tint = KeptBannerAccent,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = stringResource(R.string.browser_kept_page_close),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = KeptBannerAccent,
                )
            }
        }
    }
}

/**
 * 内置浏览器页内「问 Eta」底部工具条（对齐 Mika `BrowserPageAsk.kt`）：
 * 顶部快捷芯片（总结本页 / 提取要点）+ 保活状态切换，底部页内直接输入提问框。
 */
@Composable
internal fun BrowserPageAskBar(
    visible: Boolean,
    keptActive: Boolean,
    onToggleKeepAlive: () -> Unit,
    onAskSummarize: () -> Unit,
    onAskKeyPoints: () -> Unit,
    onAskCustom: () -> Unit,
    onAskQuestion: (String) -> Unit = { _ -> onAskCustom() },
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val isZh = remember { Locale.getDefault().language == "zh" }
    var draft by rememberSaveable { mutableStateOf("") }
    val canSend = draft.isNotBlank()

    fun submitDraft() {
        val question = draft.trim()
        if (question.isEmpty()) return
        draft = ""
        focusManager.clearFocus()
        keyboard?.hide()
        onAskQuestion(question)
    }

    AnimatedVisibility(visible = visible, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BrowserAskChip(
                        label = stringResource(R.string.browser_ask_chip_summarize),
                        onClick = onAskSummarize,
                    )
                    BrowserAskChip(
                        label = stringResource(R.string.browser_ask_chip_keypoints),
                        onClick = onAskKeyPoints,
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (keptActive) KeptBannerBg
                            else MiuixTheme.colorScheme.surfaceContainerHigh,
                        )
                        .clickable(role = Role.Button, onClick = onToggleKeepAlive)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Bookmark),
                        contentDescription = stringResource(R.string.browser_keep_page_toggle),
                        tint = if (keptActive) KeptBannerAccent else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.browser_keep_page_short),
                        fontSize = 12.sp,
                        fontWeight = if (keptActive) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (keptActive) KeptBannerAccent else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                    .padding(start = 12.dp, end = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Ai),
                    contentDescription = null,
                    tint = AskSparkAccent,
                    modifier = Modifier.size(17.dp),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 10.dp),
                ) {
                    if (draft.isEmpty()) {
                        Text(
                            text = if (isZh) "问问 Eta 关于这一页…" else "Ask Eta about this page…",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = TextStyle(
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                        ),
                        maxLines = 3,
                        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { if (canSend) submitDraft() }),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(
                            if (canSend) MiuixTheme.colorScheme.primary
                            else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                        )
                        .clickable(enabled = canSend, role = Role.Button, onClick = ::submitDraft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Send),
                        contentDescription = stringResource(R.string.browser_ask_this_page),
                        tint = if (canSend) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowserAskChip(
    label: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (highlighted) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                else MiuixTheme.colorScheme.surfaceContainerHigh,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (highlighted) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Ai),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            color = if (highlighted) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}
