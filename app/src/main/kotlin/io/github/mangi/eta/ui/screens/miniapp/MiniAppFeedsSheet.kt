/*
 * Phase 8 (H2) Mini Apps Feeds bottom sheet, aligned 1:1 with Mika MiniAppFeedsSheet.kt:
 * - Webpage & Notification feed creation with segmented selector and quick filters
 * - Notification listener permission check & quick jump to system settings
 * - Live webpage fetch with per-feed loading state, last-synced timestamp, and payload preview
 */
package io.github.mangi.eta.ui.screens.miniapp

import android.content.Context
import android.content.Intent
import android.provider.Settings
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.miniapp.MiniAppFeed
import io.github.mangi.eta.miniapp.MiniAppRecord
import io.github.mangi.eta.miniapp.MiniAppStore
import io.github.mangi.eta.miniapp.MiniAppWebpageFetcher
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val NotificationPresets = listOf(
    "所有应用" to "*",
    "微信" to "com.tencent.mm",
    "支付宝" to "com.eg.android.AlipayGphone",
    "短信" to "mms",
)

@Composable
internal fun MiniAppFeedsSheet(
    app: MiniAppRecord,
    store: MiniAppStore,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MiuixTheme.colorScheme

    var feedKind by remember { mutableStateOf("webpage") }
    var feedTarget by remember { mutableStateOf("") }
    var fetchingFeedId by remember { mutableStateOf<String?>(null) }

    var resumes by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumes++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val hasNotificationAccess = remember(resumes) { isNotificationAccessEnabled(context) }

    MiniAppBottomSheet(
        title = "数据来源",
        subtitle = if (app.feeds.isEmpty()) "支持网页抓取与通知路由" else "已配置 ${app.feeds.size} 个数据源",
        onDismiss = onDismiss,
    ) {
        // 种类切换胶囊（网页抓取 / 通知路由）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceContainerHigh)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FeedKindTab(
                label = "网页抓取",
                selected = feedKind == "webpage",
                modifier = Modifier.weight(1f),
                onClick = { feedKind = "webpage" },
            )
            FeedKindTab(
                label = "通知路由",
                selected = feedKind == "notification",
                modifier = Modifier.weight(1f),
                onClick = { feedKind = "notification" },
            )
        }

        // 通知使用权提示条（对标 Mika FeedControl.GrantAccess）
        if (feedKind == "notification" && !hasNotificationAccess) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.primaryContainer.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "开启系统通知使用权后，Eta 才能把对应应用的通知路由到这个小应用。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "去开启",
                    onClick = { openNotificationListenerSettings(context) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }

        // 添加数据源输入栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = feedTarget,
                onValueChange = { feedTarget = it },
                label = if (feedKind == "webpage") "输入网页 URL（https://…）" else "应用包名关键词或 *",
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    val clean = feedTarget.trim()
                    if (clean.isEmpty()) return@Button
                    store.addFeed(app.id, feedKind, clean)
                    feedTarget = ""
                    Toast.makeText(context, "已添加数据源", Toast.LENGTH_SHORT).show()
                },
                enabled = feedTarget.isNotBlank(),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text("添加")
            }
        }

        // 通知路由快捷预设芯片
        if (feedKind == "notification") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NotificationPresets.forEach { (label, pkg) ->
                    val active = feedTarget.trim() == pkg
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) colors.primaryContainer else colors.surfaceContainerHigh)
                            .clickable(role = Role.Button) { feedTarget = pkg }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                            color = if (active) colors.primary else colors.onSurface,
                        )
                    }
                }
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = colors.dividerLine,
        )

        if (app.feeds.isEmpty()) {
            MiniAppEmptyNote("还没有配置数据来源。添加网页 URL 或通知路由后，小应用即可接收外部数据。")
        } else {
            app.feeds.forEachIndexed { index, feed ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = colors.dividerLine,
                    )
                }
                FeedItemRow(
                    feed = feed,
                    fetching = fetchingFeedId == feed.id,
                    busy = fetchingFeedId != null,
                    onFetch = {
                        if (fetchingFeedId != null) return@FeedItemRow
                        fetchingFeedId = feed.id
                        scope.launch {
                            val result = MiniAppWebpageFetcher.fetch(feed.target)
                            val payload = result.getOrElse { "拉取失败：${it.message}" }
                            store.recordFeedPayload(app.id, feed.id, payload)
                            store.appendLog(
                                app.id,
                                if (result.isSuccess) "Feed 拉取完成（${payload.length} 字符）" else payload,
                            )
                            fetchingFeedId = null
                            Toast.makeText(
                                context,
                                if (result.isSuccess) "已拉取最新内容" else "拉取失败，请检查地址",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
            }
            MiniAppFooterNote("网页抓取结果与匹配到的通知会写入该小应用的数据记录与运行日志。")
        }
    }
}

@Composable
private fun FeedKindTab(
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
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.onSurface else colors.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun FeedItemRow(
    feed: MiniAppFeed,
    fetching: Boolean,
    busy: Boolean,
    onFetch: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val isWeb = feed.kind == "webpage"
    val kindLabel = if (isWeb) "网页抓取" else "通知路由"
    val syncedText = if (feed.lastSyncedAtMs > 0L) "上次同步 ${shortTime(feed.lastSyncedAtMs)}" else "尚未同步"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(
                    if (isWeb) MiuixIcons.Symbol.GlobalVpn else MiuixIcons.Symbol.Notifications,
                ),
                contentDescription = kindLabel,
                tint = colors.primary,
                modifier = Modifier.size(18.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = feed.target,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$kindLabel · $syncedText",
                fontSize = 12.sp,
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (feed.lastPayload.isNotBlank()) {
                Text(
                    text = feed.lastPayload.replace('\n', ' ').take(100),
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceContainerHigh)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                )
            }
        }

        if (isWeb) {
            if (fetching) {
                InfiniteProgressIndicator(size = 20.dp)
            } else {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.primaryContainer)
                        .clickable(enabled = !busy, role = Role.Button, onClick = onFetch)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                        contentDescription = "立即拉取",
                        tint = colors.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "拉取",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.primary,
                    )
                }
            }
        }
    }
}

private fun isNotificationAccessEnabled(context: Context): Boolean = runCatching {
    val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
    enabled.contains(context.packageName)
}.getOrDefault(false)

private fun openNotificationListenerSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
