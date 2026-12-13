package io.github.mangi.eta.ui.screens.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.personal.PersonalTask
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.icon.symbol.Waiting
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val PersonalWordmarkWeight = FontWeight.Medium

internal object PersonalType {
    val LargeTitle = TextStyle(fontSize = 28.sp, lineHeight = 35.sp, fontWeight = FontWeight.Bold)
    val Title = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val Wordmark = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = PersonalWordmarkWeight)
    val Body = TextStyle(fontSize = 15.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal)
    val BodyStrong = TextStyle(fontSize = 15.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val Caption = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal)
    val Label = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    val Hint = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal)
    val Micro = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Normal)
}

internal object PersonalSpace {
    val S4 = 4.dp
    val S8 = 8.dp
    val S12 = 12.dp
    val S16 = 16.dp
    val S20 = 20.dp
    val Page = 16.dp
    val ComposerInset = 12.dp
}

internal object PersonalSize {
    val IconButton = 40.dp
    val Button = 52.dp
    val Composer = 52.dp
    val Icon = 22.dp
    val SmallIcon = 16.dp
}

internal object PersonalShapes {
    val Tile = RoundedCornerShape(9.dp)
    val Chip = RoundedCornerShape(12.dp)
    val Button = RoundedCornerShape(14.dp)
    val Card = RoundedCornerShape(16.dp)
    val SheetTop = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    val Sheet = RoundedCornerShape(24.dp)
    val Dialog = RoundedCornerShape(28.dp)
    val Composer = RoundedCornerShape(24.dp)
    val Pill = CircleShape

    /** 用户消息气泡：右下角尾角 (6dp)，与 Mika 1:1 对称。 */
    val UserBubble = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 6.dp)

    /** 助手回复气泡：左下角尾角 (6dp)，与用户气泡对称。 */
    val AnswerBubble = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 6.dp, bottomEnd = 16.dp)
}

@Immutable
internal data class PersonalPalette(
    val bg: Color,
    val surface: Color,
    val fill: Color,
    val answer: Color,
    val neutralSoft: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val hair: Color,
    val edge: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val ok: Color,
    val okSoft: Color,
    val warn: Color,
    val warnSoft: Color,
    val bad: Color,
    val badSoft: Color,
    val isDark: Boolean,
)

@Composable
internal fun rememberPersonalPalette(): PersonalPalette {
    val cs = MiuixTheme.colorScheme
    val isDark = cs.background.luminance() < 0.5f
    val ok = if (isDark) Color(0xFF32C26D) else Color(0xFF1F9D55)
    val warn = if (isDark) Color(0xFFFFB340) else Color(0xFFB86E00)
    val bad = if (isDark) Color(0xFFFF6961) else Color(0xFFE5483D)
    val accent = cs.primary
    return PersonalPalette(
        bg = cs.background,
        surface = cs.surface,
        fill = if (isDark) Color(0x0FFFFFFF) else Color(0x0A000000),
        answer = if (isDark) cs.surfaceContainer else Color(0xFFF2F3F6),
        neutralSoft = if (isDark) Color(0x14FFFFFF) else Color(0x0B000000),
        ink = cs.onSurface,
        ink2 = cs.onSurfaceVariantSummary,
        ink3 = cs.onSurfaceVariantSummary.copy(alpha = if (isDark) 0.65f else 0.72f),
        hair = cs.dividerLine,
        edge = cs.outline.copy(alpha = if (isDark) 0.55f else 0.45f),
        accent = accent,
        accentSoft = accent.copy(alpha = if (isDark) 0.18f else 0.10f),
        onAccent = cs.onPrimary,
        ok = ok,
        okSoft = ok.copy(alpha = if (isDark) 0.20f else 0.12f),
        warn = warn,
        warnSoft = warn.copy(alpha = if (isDark) 0.20f else 0.12f),
        bad = bad,
        badSoft = bad.copy(alpha = if (isDark) 0.18f else 0.10f),
        isDark = isDark,
    )
}

internal data class PersonalTaskTone(
    val icon: VariableSymbol,
    val ink: Color,
    val fill: Color,
)

internal val PersonalTask.iconOnlyStatus: Boolean
    get() = status == "completed" || status == "failed"

internal fun personalTaskStatusLabel(status: String): String = when (status) {
    "running" -> "进行中"
    "queued" -> "排队中"
    "needs_you" -> "需要你"
    "paused" -> "等待继续"
    "finishing" -> "正在收尾"
    "completed" -> "已完成"
    "cancelled" -> "已停止"
    "partial" -> "部分完成"
    else -> "未完成"
}

internal fun personalTaskTone(task: PersonalTask, palette: PersonalPalette): PersonalTaskTone = when (task.status) {
    "completed" -> PersonalTaskTone(MiuixIcons.Symbol.Ok, palette.ok, palette.okSoft)
    "needs_you", "paused", "partial" -> PersonalTaskTone(MiuixIcons.Symbol.Info, palette.warn, palette.warnSoft)
    "failed" -> PersonalTaskTone(MiuixIcons.Symbol.Info, palette.bad, palette.badSoft)
    "cancelled" -> PersonalTaskTone(MiuixIcons.Symbol.Prohibit, palette.ink2, palette.fill)
    "queued" -> PersonalTaskTone(MiuixIcons.Symbol.Waiting, palette.ink2, palette.fill)
    else -> PersonalTaskTone(MiuixIcons.Symbol.Ai, palette.accent, palette.accentSoft)
}

internal fun Modifier.personalCardSurface(
    palette: PersonalPalette,
    shape: Shape = PersonalShapes.Card,
    elevation: Dp = 2.dp,
): Modifier = this
    .then(if (!palette.isDark && elevation > 0.dp) Modifier.shadow(elevation, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.18f)) else Modifier)
    .background(palette.surface, shape)
    .border(0.5.dp, palette.edge, shape)

internal fun Modifier.personalFloatShadow(
    palette: PersonalPalette,
    shape: Shape,
    elevation: Dp = 6.dp,
): Modifier = if (palette.isDark) {
    this
} else {
    this.shadow(
        elevation = elevation,
        shape = shape,
        ambientColor = Color.Black.copy(alpha = 0.18f),
        spotColor = Color.Black.copy(alpha = 0.18f),
    )
}

@Composable
internal fun PersonalEtaLogo(
    size: Dp,
    palette: PersonalPalette,
    modifier: Modifier = Modifier,
) {
    val fontSize = (size.value * 0.46f).sp
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        palette.accent.copy(alpha = if (palette.isDark) 0.28f else 0.16f),
                        palette.accent.copy(alpha = if (palette.isDark) 0.16f else 0.08f),
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "η",
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            color = palette.accent,
        )
    }
}

@Composable
internal fun PersonalBarIconButton(
    icon: VariableSymbol,
    contentDescription: String,
    onClick: () -> Unit,
    palette: PersonalPalette,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = palette.ink,
) {
    Box(
        modifier = modifier
            .size(PersonalSize.IconButton)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                onClickLabel = contentDescription,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(icon),
            contentDescription = contentDescription,
            modifier = Modifier
                .size(PersonalSize.Icon)
                .alpha(if (enabled) 1f else 0.35f),
            tint = tint,
        )
    }
}

@Composable
internal fun PersonalTextLink(
    text: String,
    onClick: () -> Unit,
    color: Color,
    modifier: Modifier = Modifier,
    style: TextStyle = PersonalType.Label,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .clip(PersonalShapes.Pill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = style,
            color = if (enabled) color else color.copy(alpha = 0.4f),
        )
    }
}
