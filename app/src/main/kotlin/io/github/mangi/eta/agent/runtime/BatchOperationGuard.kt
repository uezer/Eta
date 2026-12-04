package io.github.mangi.eta.agent.runtime

import io.github.mangi.eta.agent.model.provider.AgentModelClient
import java.net.URI
import kotlin.random.Random
import org.json.JSONObject

/**
 * 批量任务节流与反限流熔断保护（对齐 Mika `OutwardPacing.kt` + `WebBarrier.kt`，不依赖 F2）。
 *
 * - 同域名 / 同应用包名的连续对外操作自动插入递增随机间隔，避免触发站方/App 风控；
 * - 实时检测工具输出中的限流/风控关键词（短文本或 JSON 错误字段），命中后自动熔断并回报模型停止重试。
 */
internal class BatchOperationGuard(
    private val enabled: Boolean = true,
    private val random: Random = Random.Default,
    private val limits: Limits = Limits(),
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    data class Limits(
        val firstGapMs: LongRange = 1_500L..3_500L,
        val perActionMs: Pair<Long, Long> = 300L to 600L,
        val maxGapMs: Long = 12_000L,
        val windowMs: Long = 30 * 60_000L,
    )

    data class CircuitTrip(
        val target: String,
        val matchedKeyword: String,
        val atMs: Long,
    )

    private data class DoneRecord(
        val target: String,
        val atMs: Long,
        val gapMs: Long,
    )

    private val lock = Any()
    private val history = ArrayDeque<DoneRecord>()
    private val trippedTargets = LinkedHashMap<String, CircuitTrip>()

    fun targetFor(toolName: String, argsJson: String): String? {
        if (toolName !in PACED_TOOL_NAMES && !toolName.startsWith("browser_")) return null
        val obj = runCatching { JSONObject(argsJson) }.getOrNull()
        if (toolName == "browser_use") {
            val action = obj?.optString("action").orEmpty().trim().lowercase()
            if (action in BROWSER_READ_ONLY_ACTIONS) return null
        }
        val url = obj?.optString("url").orEmpty()
            .ifBlank { obj?.optString("target_url").orEmpty() }
            .ifBlank { obj?.optString("uri").orEmpty() }
        if (url.isNotBlank()) {
            val host = extractRegistrableHost(url)
            if (host != null) return "web:$host"
        }
        val pkg = obj?.optString("package_name").orEmpty()
            .ifBlank { obj?.optString("package").orEmpty() }
            .ifBlank { obj?.optString("app_package").orEmpty() }
        if (pkg.isNotBlank()) return "app:${pkg.lowercase()}"
        return when {
            toolName == "web_search" -> "web:search"
            toolName == "browser_use" ||
                toolName.startsWith("browser_") ||
                toolName == "fetch_url" ||
                toolName == "web_fetch" -> "web:browser"
            else -> "app:gui"
        }
    }

    fun waitBefore(target: String, nowMs: Long = clockMs()): Long = synchronized(lock) {
        if (!enabled) return@synchronized 0L
        prune(nowMs)
        val last = history.lastOrNull { it.target == target } ?: return@synchronized 0L
        (last.gapMs - (nowMs - last.atMs)).coerceIn(0L, limits.maxGapMs)
    }

    fun noteDone(target: String, nowMs: Long = clockMs()) = synchronized(lock) {
        if (!enabled) return@synchronized
        prune(nowMs)
        val count = history.count { it.target == target } + 1
        history.addLast(DoneRecord(target, nowMs, computeGapAfter(count)))
    }

    fun activeCircuit(target: String): CircuitTrip? = synchronized(lock) {
        trippedTargets[target]
    }

    fun execute(
        call: AgentModelClient.ToolCall,
        runController: AgentRunController,
        block: () -> AgentModelClient.ToolResult,
    ): AgentModelClient.ToolResult {
        if (!enabled) return block()
        val target = targetFor(call.name, call.argumentsJson) ?: return block()

        activeCircuit(target)?.let { trip ->
            return circuitOpenResult(target, trip.matchedKeyword)
        }

        val waitMs = waitBefore(target)
        if (waitMs > 0L) {
            runController.awaitRetryDelay(waitMs)
        }

        val result = block()
        noteDone(target)

        val keyword = detectRateLimitOrRisk(result.content)
        if (keyword != null) {
            val trip = CircuitTrip(target = target, matchedKeyword = keyword, atMs = clockMs())
            synchronized(lock) { trippedTargets[target] = trip }
            return circuitOpenResult(target, keyword, originalSnippet = result.content.take(240))
        }
        return result
    }

    private fun computeGapAfter(n: Int): Long {
        val extra = (n - 1).toLong().coerceAtLeast(0L)
        val lo = (limits.firstGapMs.first + extra * limits.perActionMs.first).coerceAtMost(limits.maxGapMs)
        val hi = (limits.firstGapMs.last + extra * limits.perActionMs.second).coerceAtMost(limits.maxGapMs)
        return if (lo >= hi) hi else random.nextLong(lo, hi + 1)
    }

    private fun prune(nowMs: Long) {
        while (history.isNotEmpty() && nowMs - history.first().atMs > limits.windowMs) {
            history.removeFirst()
        }
    }

    private fun circuitOpenResult(
        target: String,
        matchedKeyword: String,
        originalSnippet: String? = null,
    ): AgentModelClient.ToolResult {
        val payload = JSONObject()
            .put("ok", false)
            .put("code", "RATE_LIMIT_CIRCUIT_OPEN")
            .put("target", target)
            .put("matched_signal", matchedKeyword)
            .put(
                "message",
                "检测到站点/应用限流或风控提示（$matchedKeyword），已自动熔断保护并中止针对 $target 的后续批量操作。请立即停止重试，并向用户汇总已完成进度与剩余项。",
            )
        if (!originalSnippet.isNullOrBlank()) {
            payload.put("snippet", originalSnippet)
        }
        return AgentModelClient.ToolResult(payload.toString())
    }

    companion object {
        private const val INTERSTITIAL_MAX_CHARS = 800
        private const val API_MESSAGE_MAX_CHARS = 240

        private val PACED_TOOL_NAMES = setOf(
            "tap", "tap_element", "tap_area", "click",
            "long_press", "long_press_element", "double_tap",
            "swipe", "scroll", "scroll_element",
            "type", "type_text", "input_text",
            "launch_app", "open_app", "open_uri",
            "web_search", "fetch_url", "web_fetch", "browser_use",
        )

        private val BROWSER_READ_ONLY_ACTIONS = setOf(
            "snapshot",
            "get_text",
            "screenshot",
            "get_readable",
            "find_elements",
            "get_page_info",
            "wait_for_selector",
        )

        private val RISK_KEYWORDS = listOf(
            "操作过于频繁", "访问过于频繁", "请求过于频繁", "操作频繁", "访问频繁",
            "访问异常", "异常访问", "访问行为异常", "环境异常", "环境存在异常",
            "存在安全风险", "当前访问存在风险", "访问受限", "触发风控", "账号存在风险",
            "toomanyrequests", "ratelimit", "rate_limit", "unusualtraffic", "unusualactivity",
            "suspiciousactivity", "automatedrequests", "accesstemporarilyrestricted",
            "requestwasblocked", "requesthasbeenblocked", "http429", "status429",
        )

        private val API_MESSAGE_KEYS = setOf(
            "message", "msg", "errmsg", "errormsg", "error_msg", "errormessage", "error", "tip", "tips", "toast", "reason",
        )

        fun detectRateLimitOrRisk(content: String?): String? {
            val raw = content?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (raw.startsWith("{")) {
                val obj = runCatching { JSONObject(raw) }.getOrNull()
                if (obj != null) {
                    val status = obj.optInt("status", obj.optInt("http_status", -1))
                    if (status == 429) return "HTTP 429"
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        if (key.lowercase() !in API_MESSAGE_KEYS) continue
                        val value = obj.optString(key).trim()
                        if (value.isEmpty() || value.length > API_MESSAGE_MAX_CHARS) continue
                        val compact = value.lowercase().filterNot(Char::isWhitespace)
                        RISK_KEYWORDS.firstOrNull { it in compact }?.let { return value.take(80) }
                    }
                    // 对短 JSON 错误或短页面文本做兜底检查
                    val bodyText = obj.optString("text").ifBlank { obj.optString("content") }
                    if (bodyText.isNotBlank() && bodyText.length <= INTERSTITIAL_MAX_CHARS) {
                        val compact = bodyText.lowercase().filterNot(Char::isWhitespace)
                        RISK_KEYWORDS.firstOrNull { it in compact }?.let { return it }
                    }
                    return null
                }
            }
            val compact = raw.lowercase().filterNot(Char::isWhitespace)
            if (compact.length > INTERSTITIAL_MAX_CHARS) return null
            return RISK_KEYWORDS.firstOrNull { it in compact }
        }

        fun extractRegistrableHost(url: String): String? {
            val host = runCatching { URI(url.trim()).host }.getOrNull()?.lowercase()?.trim('.') ?: return null
            if (host.isBlank()) return null
            val parts = host.split('.').filter { it.isNotBlank() }
            if (parts.size <= 2) return host
            val lastTwo = parts.takeLast(2).joinToString(".")
            return if (lastTwo in setOf("com.cn", "org.cn", "gov.cn", "co.uk", "co.jp") && parts.size >= 3) {
                parts.takeLast(3).joinToString(".")
            } else {
                lastTwo
            }
        }
    }
}
