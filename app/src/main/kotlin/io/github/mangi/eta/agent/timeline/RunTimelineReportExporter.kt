package io.github.mangi.eta.agent.timeline

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal enum class TimelineStepStatus(val zhLabel: String) {
    OK("成功"),
    GUARDED("守卫拦截"),
    HANDOFF("人工接管"),
    FAILED("失败"),
}

@Serializable
internal data class TimelineStepEntry(
    val stepIndex: Int,
    val title: String,
    val toolName: String,
    val durationMs: Long,
    val status: TimelineStepStatus,
    val detail: String,
    val frameCaption: String = "",
    val tokens: Int = 0,
)

@Serializable
internal data class SourceCitation(
    val stepIndex: Int,
    val title: String,
    val sourceRef: String,
    val excerpt: String,
)

@Serializable
internal data class RunTimelineReport(
    val runId: String,
    val taskTitle: String,
    val finishedAtMs: Long,
    val totalDurationMs: Long,
    val totalTokens: Int,
    val steps: List<TimelineStepEntry>,
    val sources: List<SourceCitation>,
)

internal object RunTimelineReportExporter {
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    fun exportMarkdown(report: RunTimelineReport): String = buildString {
        appendLine("# 任务执行报告：${report.taskTitle}")
        appendLine()
        appendLine("- Run ID: `${report.runId}`")
        appendLine("- 总耗时: ${formatDuration(report.totalDurationMs)}")
        appendLine("- Token 消耗: ${report.totalTokens}")
        appendLine("- 总步数: ${report.steps.size}")
        appendLine()
        appendLine("## 执行时间线")
        report.steps.forEach { step ->
            appendLine("${step.stepIndex}. **[${step.status.zhLabel}] ${step.title}** (`${step.toolName}`, ${formatDuration(step.durationMs)})")
            if (step.detail.isNotBlank()) appendLine("   - 详情：${step.detail}")
            if (step.frameCaption.isNotBlank()) appendLine("   - 画面帧：${step.frameCaption}")
        }
        if (report.sources.isNotEmpty()) {
            appendLine()
            appendLine("## 答案来源溯源")
            report.sources.forEach { src ->
                appendLine("- [第 ${src.stepIndex} 步] **${src.title}** (`${src.sourceRef}`)：${src.excerpt}")
            }
        }
    }.trim()

    fun exportJson(report: RunTimelineReport): String = json.encodeToString(report)

    fun formatDuration(ms: Long): String = when {
        ms < 1000L -> "${ms}ms"
        ms < 60_000L -> String.format(java.util.Locale.ROOT, "%.1fs", ms / 1000.0)
        else -> "${ms / 60_000L}m ${(ms % 60_000L) / 1000L}s"
    }

    fun buildDemoReport(): RunTimelineReport = RunTimelineReport(
        runId = "demo-run-a11",
        taskTitle = "对比淘宝与京东的降噪耳机到手价",
        finishedAtMs = System.currentTimeMillis(),
        totalDurationMs = 28_400L,
        totalTokens = 4_820,
        steps = listOf(
            TimelineStepEntry(1, "打开淘宝并搜索型号", "launch_app", 2_300L, TimelineStepStatus.OK, "在后台虚拟屏启动淘宝并输入关键词", "淘宝搜索结果列表页（共 12 件商品）", 920),
            TimelineStepEntry(2, "批量浏览节流检查", "batch_pacing_guard", 1_100L, TimelineStepStatus.GUARDED, "连续翻页触发随机间隔保护（1.1s）", "商品详情页 - 领券后 ¥1,399", 640),
            TimelineStepEntry(3, "登录校验人工接管", "present_to_user", 14_500L, TimelineStepStatus.HANDOFF, "用户完成滑块验证并交还控制权", "京东商品页 - 叠加满减后 ¥1,349", 1_180),
            TimelineStepEntry(4, "汇总价格与购买建议", "respond", 3_200L, TimelineStepStatus.OK, "生成双平台比价表并附带来源摘录", "最终总结输出完成", 2_080),
        ),
        sources = listOf(
            SourceCitation(2, "淘宝官方旗舰店详情页", "com.taobao.taobao", "跨店满减后到手价 ¥1,399，赠收纳包"),
            SourceCitation(3, "京东自营商品详情页", "com.jingdong.app.mall", "Plus 券后 ¥1,349，次日达"),
        ),
    )
}
