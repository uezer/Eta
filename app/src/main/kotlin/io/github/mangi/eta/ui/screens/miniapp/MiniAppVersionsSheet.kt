/*
 * Phase 8 (H2) Mini Apps Versions bottom sheet, aligned 1:1 with Mika MiniAppVersionsSheet.kt:
 * - Newest-first version rows with version label, formatted timestamp, and change note
 * - Active version displays "当前" badge; other versions offer "用这一版" rollback button with Toast feedback
 */
package io.github.mangi.eta.ui.screens.miniapp

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.miniapp.MiniAppRecord
import io.github.mangi.eta.miniapp.MiniAppStore
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MiniAppVersionsSheet(
    app: MiniAppRecord,
    store: MiniAppStore,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MiuixTheme.colorScheme
    val versions = app.versions.sortedByDescending { it.version }

    MiniAppBottomSheet(
        title = "版本历史",
        subtitle = "共 ${versions.size} 个版本 · 当前为第 ${app.activeVersion} 版",
        onDismiss = onDismiss,
    ) {
        if (versions.isEmpty()) {
            MiniAppEmptyNote("暂无历史版本记录。")
            return@MiniAppBottomSheet
        }

        versions.forEachIndexed { index, v ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = colors.dividerLine,
                )
            }
            val isCurrent = v.version == app.activeVersion
            val timeStr = shortTime(v.createdAtMs)
            val noteStr = v.note.trim()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "第 ${v.version} 版",
                        fontSize = 15.sp,
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                        color = colors.onSurface,
                        maxLines = 1,
                    )
                    if (timeStr.isNotEmpty()) {
                        Text(
                            text = timeStr,
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary,
                            maxLines = 1,
                        )
                    }
                    if (noteStr.isNotEmpty()) {
                        Text(
                            text = noteStr,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = colors.onSurfaceSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surfaceContainerHigh)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "当前",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurfaceVariantSummary,
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.primaryContainer)
                            .clickable(role = Role.Button) {
                                store.rollbackVersion(app.id, v.version)
                                Toast.makeText(context, "已切回第 ${v.version} 版", Toast.LENGTH_SHORT).show()
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "用这一版",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.primary,
                        )
                    }
                }
            }
        }

        MiniAppFooterNote("切换历史版本不会清空该小应用已保存的 SQLite 和 KV 数据，最多保留最近 15 个版本。")
    }
}
