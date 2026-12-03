package io.github.mangi.eta.ui.screens.browser

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val KeptBannerBg = Color(0xFF1E8E5A).copy(alpha = 0.14f)
private val KeptBannerAccent = Color(0xFF1E8E5A)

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
                imageVector = Icons.Rounded.PushPin,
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
                    imageVector = Icons.Rounded.Close,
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
 * 内置浏览器页内「问助手」底部工具条（对齐 Mika `PageAskBar`）。
 */
@Composable
internal fun BrowserPageAskBar(
    visible: Boolean,
    keptActive: Boolean,
    onToggleKeepAlive: () -> Unit,
    onAskSummarize: () -> Unit,
    onAskKeyPoints: () -> Unit,
    onAskCustom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(visible = visible, modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 8.dp),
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
                BrowserAskChip(
                    label = stringResource(R.string.browser_ask_this_page),
                    highlighted = true,
                    onClick = onAskCustom,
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
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = stringResource(R.string.browser_keep_page_toggle),
                    tint = if (keptActive) KeptBannerAccent else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = stringResource(R.string.browser_keep_page_short),
                    fontSize = 12.sp,
                    fontWeight = if (keptActive) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (keptActive) KeptBannerAccent else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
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
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (highlighted) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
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
