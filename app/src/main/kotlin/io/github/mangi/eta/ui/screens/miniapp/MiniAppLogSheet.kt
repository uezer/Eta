/*
 * Phase 8 (H2) Mini Apps Console Log, KV Store (with Undo), and SQLite Query bottom sheet.
 * Aligned with Mika MiniAppLogSheet.kt while preserving Eta's full SQLite + KV + Undo + Log bindings.
 */
package io.github.mangi.eta.ui.screens.miniapp

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.miniapp.AndroidMiniAppSqlDb
import io.github.mangi.eta.miniapp.MiniAppRecord
import io.github.mangi.eta.miniapp.MiniAppStore
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Reset
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class MiniAppInspectTab { LOGS, KV, SQL }

private val SqlPresets = listOf(
    "SQLite 版本" to "SELECT sqlite_version() AS version;",
    "查看数据表" to "SELECT name, type FROM sqlite_master WHERE type IN ('table','view');",
)

@Composable
internal fun MiniAppLogSheet(
    app: MiniAppRecord,
    store: MiniAppStore,
    sqlDb: AndroidMiniAppSqlDb,
    onReloadWebView: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme

    var activeTab by remember { mutableStateOf(MiniAppInspectTab.LOGS) }
    var sqlInput by remember { mutableStateOf("SELECT sqlite_version() AS version;") }
    var sqlOutput by remember { mutableStateOf("") }

    MiniAppBottomSheet(
        title = "日志与数据",
        subtitle = "日志 ${app.logs.size} 条 · KV ${app.kv.size} 项",
        onDismiss = onDismiss,
    ) {
        // 三段式分段控件：运行日志 / KV 存储 / SQLite
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceContainerHigh)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            InspectTabButton(
                label = "日志 (${app.logs.size})",
                selected = activeTab == MiniAppInspectTab.LOGS,
                modifier = Modifier.weight(1f),
                onClick = { activeTab = MiniAppInspectTab.LOGS },
            )
            InspectTabButton(
                label = "KV (${app.kv.size})",
                selected = activeTab == MiniAppInspectTab.KV,
                modifier = Modifier.weight(1f),
                onClick = { activeTab = MiniAppInspectTab.KV },
            )
            InspectTabButton(
                label = "SQLite",
                selected = activeTab == MiniAppInspectTab.SQL,
                modifier = Modifier.weight(1f),
                onClick = { activeTab = MiniAppInspectTab.SQL },
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = colors.dividerLine,
        )

        when (activeTab) {
            MiniAppInspectTab.LOGS -> {
                val recentLogs = app.logs.asReversed()
                if (recentLogs.isEmpty()) {
                    MiniAppEmptyNote("还没有运行日志。小应用调用 EtaMiniApp.appendLog() 或触发数据源后会显示在这里。")
                } else {
                    recentLogs.forEachIndexed { index, line ->
                        if (index > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = colors.dividerLine,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = "#${app.logs.size - index}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = colors.onSurfaceVariantSummary,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            Text(
                                text = line,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    MiniAppFooterNote("仅展示最近 80 条运行日志，按时间倒序排列。")
                }
            }

            MiniAppInspectTab.KV -> {
                if (app.kvUndoStack.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceContainerHigh)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "可撤销最近 ${app.kvUndoStack.size} 次 KV 变更",
                            fontSize = 12.5.sp,
                            color = colors.onSurfaceSecondary,
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.primaryContainer)
                                .clickable(role = Role.Button) {
                                    val ok = store.undoLastKv(app.id)
                                    if (ok) {
                                        onReloadWebView()
                                        Toast.makeText(context, "已撤销上次 KV 变更", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Reset),
                                contentDescription = "撤销",
                                tint = colors.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "撤销",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.primary,
                            )
                        }
                    }
                }

                if (app.kv.isEmpty()) {
                    MiniAppEmptyNote("当前没有 KV 键值数据。")
                } else {
                    val entries = app.kv.entries.toList()
                    entries.forEachIndexed { index, (k, v) ->
                        if (index > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = colors.dividerLine,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = k,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFamily = FontFamily.Monospace,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = v,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    color = colors.onSurfaceVariantSummary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = {
                                    store.deleteKv(app.id, k)
                                    onReloadWebView()
                                    Toast.makeText(context, "已删除键 $k", Toast.LENGTH_SHORT).show()
                                },
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                    contentDescription = "删除键值",
                                    tint = colors.onSurfaceVariantSummary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    MiniAppFooterNote("每个小应用拥有独立的 KV 命名空间，删除或撤销后会自动刷新页面。")
                }
            }

            MiniAppInspectTab.SQL -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SqlPresets.forEach { (label, query) ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surfaceContainerHigh)
                                    .clickable(role = Role.Button) {
                                        sqlInput = query
                                        sqlOutput = sqlDb.queryJson(query)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    color = colors.onSurface,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextField(
                            value = sqlInput,
                            onValueChange = { sqlInput = it },
                            label = "输入只读或 DDL/DML SQL…",
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                val trimmed = sqlInput.trim()
                                if (trimmed.isEmpty()) return@Button
                                sqlOutput = if (trimmed.startsWith("SELECT", ignoreCase = true) ||
                                    trimmed.startsWith("PRAGMA", ignoreCase = true)
                                ) {
                                    sqlDb.queryJson(trimmed)
                                } else {
                                    sqlDb.exec(trimmed)
                                }
                            },
                            enabled = sqlInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text("执行")
                        }
                    }

                    if (sqlOutput.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceContainerHigh)
                                .padding(12.dp),
                        ) {
                            Text(
                                text = sqlOutput.take(1200),
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                fontFamily = FontFamily.Monospace,
                                color = colors.onSurface,
                            )
                        }
                    }
                }
                MiniAppFooterNote("此 SQLite 数据库与该小应用完全隔离（WAL 模式），可通过 window.EtaMiniApp.sqlQuery/sqlExec 访问。")
            }
        }
    }
}

@Composable
private fun InspectTabButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) colors.surface else colors.surfaceContainerHigh)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.onSurface else colors.onSurfaceVariantSummary,
            maxLines = 1,
        )
    }
}
