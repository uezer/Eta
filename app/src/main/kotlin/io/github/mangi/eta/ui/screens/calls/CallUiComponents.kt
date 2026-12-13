package io.github.mangi.eta.ui.screens.calls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.rotate
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

internal val CallOkColor = Color(0xFF1B8A5A)
internal val CallWarnColor = Color(0xFFC97A10)
internal val CallWarnSurface = Color(0x1AC97A10)
internal val CallOkSurface = Color(0x1A1B8A5A)

internal enum class CallTileTone {
    Neutral,
    Primary,
    Ok,
    Warn,
    Danger,
}

@Composable
internal fun callToneColor(tone: CallTileTone): Color {
    val colors = MiuixTheme.colorScheme
    return when (tone) {
        CallTileTone.Neutral -> colors.onSurfaceVariantSummary
        CallTileTone.Primary -> colors.primary
        CallTileTone.Ok -> CallOkColor
        CallTileTone.Warn -> CallWarnColor
        CallTileTone.Danger -> colors.error
    }
}

@Composable
internal fun callToneContainer(tone: CallTileTone): Color {
    val colors = MiuixTheme.colorScheme
    return when (tone) {
        CallTileTone.Neutral -> colors.surfaceContainerHigh
        CallTileTone.Primary -> colors.primary.copy(alpha = 0.13f)
        CallTileTone.Ok -> CallOkSurface
        CallTileTone.Warn -> CallWarnSurface
        CallTileTone.Danger -> colors.error.copy(alpha = 0.13f)
    }
}

@Composable
internal fun CallIconTile(
    icon: VariableSymbol,
    tone: CallTileTone = CallTileTone.Neutral,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(callToneContainer(tone)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(icon),
            contentDescription = null,
            tint = callToneColor(tone),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
internal fun CallSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    SmallTitle(
        text = text,
        modifier = modifier.padding(top = 4.dp, bottom = 2.dp),
    )
}

@Composable
internal fun CallFooterNote(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    polite: Boolean = false,
) {
    Text(
        text = text,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = color,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .then(if (polite) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
    )
}

@Composable
internal fun CallStatusPill(
    text: String,
    tone: CallTileTone,
    modifier: Modifier = Modifier,
    showDot: Boolean = false,
) {
    val fg = callToneColor(tone)
    val bg = callToneContainer(tone)
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .border(BorderStroke(1.dp, fg.copy(alpha = 0.25f)), CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (showDot) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(fg, CircleShape),
            )
        }
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun CallExpandPill(
    expanded: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val rotation by animateFloatAsState(
        targetValue = if (expanded) -90f else 90f,
        label = "call-expand-rotation",
    )
    Box(
        modifier = modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(if (expanded) colors.primary.copy(alpha = 0.14f) else colors.surfaceContainerHigh)
            .border(
                width = 1.dp,
                color = if (expanded) colors.primary.copy(alpha = 0.35f) else colors.dividerLine,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
            contentDescription = null,
            tint = if (expanded) colors.primary else colors.onSurfaceVariantSummary,
            modifier = Modifier
                .size(15.dp)
                .rotate(rotation),
        )
    }
}

@Composable
internal fun CallAccordionCard(
    icon: VariableSymbol,
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
    testTag: String? = null,
    content: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainerHigh.copy(alpha = 0.72f))
            .border(
                width = 1.dp,
                color = if (expanded) colors.primary.copy(alpha = 0.32f) else colors.dividerLine.copy(alpha = 0.7f),
                shape = shape,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    painter = rememberSymbolPainter(icon),
                    contentDescription = null,
                    tint = if (expanded) colors.primary else colors.onSurfaceVariantSummary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!trailingText.isNullOrBlank()) {
                    Text(
                        text = trailingText,
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
                CallExpandPill(expanded = expanded)
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = colors.dividerLine.copy(alpha = 0.6f))
                Spacer(Modifier.height(8.dp))
                content()
            }
        }
    }
}

@Composable
internal fun CallRadioDot(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .border(
                width = 2.dp,
                color = if (selected) colors.primary else colors.onSurfaceVariantSummary.copy(alpha = 0.55f),
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(colors.primary, CircleShape),
            )
        }
    }
}

@Composable
internal fun CallSelectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) colors.primary else colors.surfaceContainerHigh)
            .border(
                width = 1.dp,
                color = if (selected) colors.primary else colors.dividerLine.copy(alpha = 0.6f),
                shape = CircleShape,
            )
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.onPrimary else colors.onSurface,
            maxLines = 1,
        )
    }
}

internal sealed interface CallDialKey {
    data class Symbol(val char: Char) : CallDialKey
    data object Backspace : CallDialKey
}

internal object CallDialLayouts {
    private val digitRows = listOf("123", "456", "789").map { row -> row.map(CallDialKey::Symbol) }

    val number: List<List<CallDialKey>> =
        digitRows + listOf(listOf(CallDialKey.Symbol('+'), CallDialKey.Symbol('0'), CallDialKey.Backspace))
}

internal fun replaceNumberSelection(input: TextFieldValue, replacement: String): TextFieldValue {
    val range = input.selection
    return TextFieldValue(
        text = input.text.replaceRange(range.min, range.max, replacement),
        selection = TextRange(range.min + replacement.length),
    )
}

internal fun deleteNumberSelection(input: TextFieldValue): TextFieldValue {
    val range = input.selection
    if (!range.collapsed) return replaceNumberSelection(input, "")
    if (range.end == 0) return input
    val previous = Character.offsetByCodePoints(input.text, range.end, -1)
    return replaceNumberSelection(input.copy(selection = TextRange(previous, range.end)), "")
}

internal fun normalizeDialNumber(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val hasLeadingPlus = trimmed.startsWith("+")
    val digits = trimmed.filter(Char::isDigit)
    if (digits.length < 3 || digits.length > 20) return null
    val invalidChar = trimmed.any { ch -> !(ch.isDigit() || ch in "+ -().") }
    if (invalidChar) return null
    return if (hasLeadingPlus) "+$digits" else digits
}

@Composable
internal fun CallDialPad(
    enabled: Boolean,
    canDelete: Boolean,
    onKey: (Char) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val outer = LocalLayoutDirection.current
    val colors = MiuixTheme.colorScheme
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("call-dial-pad"),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CallDialLayouts.number.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    row.forEach { key ->
                        CompositionLocalProvider(LocalLayoutDirection provides outer) {
                            when (key) {
                                CallDialKey.Backspace -> CallDialKeyCell(
                                    enabled = enabled && canDelete,
                                    tag = "call-dial-backspace",
                                    onClick = onBackspace,
                                ) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Clear),
                                        contentDescription = "删除",
                                        tint = colors.onSurface,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }

                                is CallDialKey.Symbol -> CallDialKeyCell(
                                    enabled = enabled,
                                    tag = "call-dial-key-${key.char}",
                                    onClick = { onKey(key.char) },
                                ) {
                                    Text(
                                        text = key.char.toString(),
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.CallDialKeyCell(
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh)
            .alpha(if (enabled) 1f else 0.42f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

internal fun formatCallShortTime(atMs: Long, locale: Locale = Locale.getDefault()): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = atMs }
    val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    val format = if (sameDay) {
        DateFormat.getTimeInstance(DateFormat.SHORT, locale)
    } else {
        DateFormat.getDateInstance(DateFormat.SHORT, locale)
    }
    return format.format(Date(atMs))
}

internal fun formatCallDuration(durationSec: Int): String {
    val safe = durationSec.coerceAtLeast(0)
    val min = safe / 60
    val sec = safe % 60
    return if (min > 0) "${min}分${sec}秒" else "${sec}秒"
}
