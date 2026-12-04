/*
 * Phase 8 (H2) Mini Apps icon, color palette, templates, and time formatting helpers.
 * Styled 1:1 after Mika MiniAppIcon.kt with proportional squircle radius (size * 0.28f)
 * and Miuix KMP theming for Eta.
 */
package io.github.mangi.eta.ui.screens.miniapp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** 列表页 4 列网格中图标的标准尺寸（对标 Mika MiniAppIconSize）。 */
internal val MiniAppIconSize: Dp = 48.dp

/** 卡片、弹窗头部中的紧凑图标尺寸（对标 Mika MiniAppCardView 36.dp）。 */
internal val MiniAppCardIconSize: Dp = 36.dp

/** 可选图标强调色板。 */
internal val MiniAppColorPalette: List<Long> = listOf(
    0xFF2563EB, // 钴蓝
    0xFF0EA5E9, // 天蓝
    0xFF10B981, // 翠绿
    0xFFF59E0B, // 琥珀
    0xFFEF4444, // 珊瑚红
    0xFF8B5CF6, // 紫罗兰
    0xFFEC4899, // 玫粉
    0xFF475569, // 石墨
)

internal data class MiniAppTemplate(
    val name: String,
    val prompt: String,
    val colorHex: Long,
)

/** 新建小应用模板快捷芯片。 */
internal val MiniAppTemplates: List<MiniAppTemplate> = listOf(
    MiniAppTemplate(
        name = "喝水打卡",
        prompt = "记录每日饮水杯数与目标进度条，支持 +1 杯、重置今日和展示最近饮水时间，数据保存到 KV。",
        colorHex = 0xFF0EA5E9,
    ),
    MiniAppTemplate(
        name = "每日记账",
        prompt = "极简收支记账本，支持输入金额、分类（餐饮/交通/购物/其他）与备注，汇总今日和本月总额并支持删除单条。",
        colorHex = 0xFF10B981,
    ),
    MiniAppTemplate(
        name = "番茄专注",
        prompt = "25 分钟番茄工作法倒计时器，支持开始、暂停、重置、切换短休息（5 分钟），并记录今日完成番茄数。",
        colorHex = 0xFFEF4444,
    ),
    MiniAppTemplate(
        name = "汇率换算",
        prompt = "常用货币（CNY/USD/EUR/JPY/HKD）快速互转计算器，支持自定义汇率并持久保存。",
        colorHex = 0xFFF59E0B,
    ),
    MiniAppTemplate(
        name = "习惯打卡",
        prompt = "每日微习惯清单，支持添加/删除习惯、勾选今日完成状态并统计连续打卡天数。",
        colorHex = 0xFF8B5CF6,
    ),
    MiniAppTemplate(
        name = "快捷备忘",
        prompt = "轻量级便签列表，支持新增、置顶、搜索和一键清空已完成事项，使用 KV 持久化保存。",
        colorHex = 0xFF2563EB,
    ),
)

/**
 * 小应用圆角图标：遵循 Mika 0.28f 等比圆角与 0.42f 字号比例，
 * 支持可选角标（如多版本角标或数据源活跃指示点）。
 */
@Composable
internal fun MiniAppIcon(
    letter: String,
    colorHex: Long,
    size: Dp = MiniAppIconSize,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    showFeedDot: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(size * 0.28f)
    val displayLetter = letter.trim().take(1).ifEmpty { "应" }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(Color(colorHex))
                .border(0.5.dp, Color.White.copy(alpha = 0.18f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = displayLetter,
                color = Color.White,
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }

        if (!badgeText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surface)
                    .padding(1.5.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(colors.primaryContainer)
                    .padding(horizontal = 4.dp, vertical = 0.5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badgeText,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                    maxLines = 1,
                )
            }
        } else if (showFeedDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(colors.primary),
            )
        }
    }
}

/** 按系统界面语言格式化短日期时间（对标 Mika shortTime）。 */
internal fun shortTime(ms: Long): String {
    if (ms <= 0L) return ""
    return runCatching {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
            .withLocale(Locale.getDefault())
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(ms))
    }.getOrDefault("")
}
