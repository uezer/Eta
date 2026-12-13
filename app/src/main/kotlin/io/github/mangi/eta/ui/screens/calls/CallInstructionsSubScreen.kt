package io.github.mangi.eta.ui.screens.calls

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.calls.AiCallConfig
import io.github.mangi.eta.calls.AiCallStore
import io.github.mangi.eta.calls.CallScreeningMode
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Phone
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val MAX_SCRIPT_CHARS = 800

private data class GreetingPreset(
    val title: String,
    val script: String,
)

private val GREETING_PRESETS = listOf(
    GreetingPreset(
        title = "快递 / 外卖",
        script = "您好，我是机主的 AI 助手 Eta。机主目前不方便接电话，如果是快递或外卖请直接放在门口或驿站，有取件码或特殊情况请告诉我，我会立刻转达。",
    ),
    GreetingPreset(
        title = "开会 / 忙碌中",
        script = "您好，机主现在正在开会不方便接听，我是 AI 助手 Eta。请问您贵姓、有什么事项需要转达？会议结束后机主会尽快回电。",
    ),
    GreetingPreset(
        title = "陌生来电筛选",
        script = "您好，这里是机主的 AI 助手 Eta。请简单说明您的来电目的与联系单位，我会记录要点后转告机主；推销或广告请勿重复致电，谢谢。",
    ),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CallInstructionsSubScreen(
    store: AiCallStore,
    onBack: () -> Unit,
) {
    val state by store.state.collectAsState()
    val colors = MiuixTheme.colorScheme
    var newNumber by rememberSaveable { mutableStateOf("") }
    var scriptDraft by rememberSaveable(state.config.greetingScript) {
        mutableStateOf(state.config.greetingScript)
    }
    var feedback by remember { mutableStateOf<String?>(null) }

    val scriptTooLong = scriptDraft.length > MAX_SCRIPT_CHARS
    val scriptDirty = scriptDraft.trim() != state.config.greetingScript.trim()

    Scaffold(
        topBar = {
            TopAppBar(
                title = "来电范围与白名单指令",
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
                .imePadding()
                .testTag("call-instructions"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("intro") {
                CallFooterNote(
                    text = "决定哪些来电由 Eta 自动接听，以及接通后应当如何自我介绍与沟通。",
                )
            }

            if (!feedback.isNullOrBlank()) {
                item("feedback") {
                    CallFooterNote(
                        text = feedback.orEmpty(),
                        color = colors.primary,
                        polite = true,
                    )
                }
            }

            item("mode_label") {
                CallSectionLabel("接听范围")
            }

            item("mode") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        CallScreeningMode.entries.forEachIndexed { index, mode ->
                            val selected = state.config.screeningMode == mode
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 46.dp),
                                    color = colors.dividerLine.copy(alpha = 0.6f),
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (selected) colors.primary.copy(alpha = 0.08f) else Color.Transparent)
                                    .clickable(role = Role.RadioButton) {
                                        store.updateConfig { it.copy(screeningMode = mode) }
                                        feedback = "已切换为「${mode.label}」"
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("call-scope-${mode.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CallRadioDot(selected = selected)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = mode.label,
                                        fontSize = 14.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = colors.onSurface,
                                    )
                                    Text(
                                        text = mode.desc,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = colors.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item("allowlist_label") {
                CallSectionLabel("白名单号码（${state.config.allowlist.size}）")
            }

            item("allowlist") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextField(
                                value = newNumber,
                                onValueChange = { newNumber = it },
                                label = "输入号码（如 13800138000）",
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("call-allowlist-input"),
                            )
                            Button(
                                onClick = {
                                    val clean = newNumber.trim()
                                    if (clean.isNotEmpty()) {
                                        store.updateConfig { it.copy(allowlist = (it.allowlist + clean).distinct()) }
                                        newNumber = ""
                                        feedback = "已添加白名单号码：$clean"
                                    }
                                },
                                enabled = newNumber.isNotBlank(),
                                colors = ButtonDefaults.buttonColorsPrimary(),
                                modifier = Modifier.testTag("call-allowlist-add"),
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text("添加", fontSize = 13.sp)
                            }
                        }

                        if (state.config.allowlist.isEmpty()) {
                            Text(
                                text = "暂未添加白名单号码。在「仅代接白名单」模式下，仅此列表内的号码会触发 AI 自动代接。",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = colors.onSurfaceVariantSummary,
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.surfaceContainerHigh.copy(alpha = 0.65f)),
                            ) {
                                state.config.allowlist.forEachIndexed { idx, num ->
                                    if (idx > 0) {
                                        HorizontalDivider(color = colors.dividerLine.copy(alpha = 0.5f))
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Phone),
                                                contentDescription = null,
                                                tint = colors.primary,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Text(
                                                text = "\u2066$num\u2069",
                                                fontSize = 14.sp,
                                                color = colors.onSurface,
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                store.updateConfig { it.copy(allowlist = it.allowlist - num) }
                                                feedback = "已移除号码：$num"
                                            },
                                            modifier = Modifier.size(30.dp),
                                        ) {
                                            Icon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                                                contentDescription = "移除 $num",
                                                tint = colors.onSurfaceVariantSummary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item("script_label") {
                CallSectionLabel("AI 接听开场白与场景指令")
            }

            item("script") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "快捷模板（点击填入，可继续修改）",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GREETING_PRESETS.forEach { preset ->
                                CallSelectChip(
                                    label = preset.title,
                                    selected = scriptDraft.trim() == preset.script.trim(),
                                    onClick = {
                                        scriptDraft = preset.script
                                        feedback = "已载入「${preset.title}」模板，点击下方保存生效"
                                    },
                                )
                            }
                        }

                        TextField(
                            value = scriptDraft,
                            onValueChange = { scriptDraft = it },
                            label = "告诉 Eta 接听电话后怎么说…",
                            minLines = 3,
                            maxLines = 7,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("call-instruction-script-input"),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${scriptDraft.length} / $MAX_SCRIPT_CHARS 字" +
                                    if (scriptTooLong) "（已超出长度限制）" else "",
                                fontSize = 12.sp,
                                color = if (scriptTooLong) colors.error else colors.onSurfaceVariantSummary,
                            )
                            TextButton(
                                text = "恢复默认",
                                onClick = {
                                    scriptDraft = AiCallConfig().greetingScript
                                    feedback = "已恢复默认开场白，点击保存生效"
                                },
                            )
                        }

                        Button(
                            onClick = {
                                val cleaned = scriptDraft.trim()
                                store.updateConfig { it.copy(greetingScript = cleaned) }
                                scriptDraft = cleaned
                                feedback = "已保存 AI 接听指令"
                            },
                            enabled = scriptDraft.isNotBlank() && !scriptTooLong && scriptDirty,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("call-instruction-save"),
                        ) {
                            Text(if (scriptDirty) "保存指令" else "当前指令已保存")
                        }
                    }
                }
            }
        }
    }
}
