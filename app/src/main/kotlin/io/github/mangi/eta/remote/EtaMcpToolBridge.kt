package io.github.mangi.eta.remote

import android.content.Context
import android.util.Base64
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityKeeper
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.model.catalog.AgentToolCatalog
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeClient
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.mangi.eta.agent.tool.AgentLocalTools
import io.github.mangi.eta.agent.tool.AgentToolCapabilities
import io.github.mangi.eta.agent.tool.AgentToolRequirements
import io.github.mangi.eta.agent.tool.ToolExecutionDecision
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.data.repository.AgentMemoryRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class McpToolCallResult(
    val content: JSONArray,
    val isError: Boolean = false,
) {
    companion object {
        fun text(text: String, isError: Boolean = false): McpToolCallResult =
            McpToolCallResult(
                content = JSONArray().put(
                    JSONObject().put("type", "text").put("text", text),
                ),
                isError = isError,
            )
    }
}

/**
 * 全功能 MCP 桥接层：
 * 1. 高层编排工具：run_task / get_task_status / list_tasks / steer_task / cancel_task / wake_device / get_device_capabilities
 * 2. 底层直通工具：自动同步 AgentToolCatalog 中全部已启用工具（屏幕观察/截图、手势、应用、设备、浏览器、文件、终端、记忆、技能等），
 *    直接路由到 AgentLocalTools 执行，并按 MCP 规范返回文本与 Base64 图片块。
 */
internal class EtaMcpToolBridge(
    private val appContext: Context,
    private val client: AgentRuntimeClient,
    private val guard: EtaRemoteUnlockGuard,
) : RemoteTaskBridge {

    private data class McpTaskRecord(
        val runId: String,
        val prompt: String,
        val startedAtMs: Long,
        @Volatile var finished: Boolean = false,
        @Volatile var success: Boolean = false,
        @Volatile var reply: String = "",
        @Volatile var error: String = "",
        val latch: CountDownLatch = CountDownLatch(1),
    )

    private val taskExecutor = Executors.newCachedThreadPool()
    private val taskRecords = ConcurrentHashMap<String, McpTaskRecord>()

    private val localTools: AgentLocalTools by lazy {
        AgentLocalTools(
            context = appContext,
            logger = AndroidAgentLogger,
            browserRunId = "mcp-session",
            beforeToolExecution = { toolName ->
                if (!AgentToolRequirements.requiresAccessibility(toolName)) {
                    ToolExecutionDecision.Allow
                } else {
                    val accessibility = AgentAccessibilityKeeper.ensureEnabledForGuiOperation(appContext)
                    if (accessibility.available) {
                        ToolExecutionDecision.Allow
                    } else {
                        ToolExecutionDecision.Reject(
                            code = accessibility.code,
                            message = accessibility.message,
                        )
                    }
                }
            },
        )
    }

    override fun listActiveTasks(): JSONArray = JSONArray().apply {
        val seen = HashSet<String>()
        val res = client.queryActiveRuns()
        if (res is AgentRuntimeClient.ActiveRunsQuery.Known) {
            res.runs.forEach {
                seen += it.runId
                put(
                    JSONObject()
                        .put("id", it.runId)
                        .put("phase", it.phase.name)
                        .put("status", it.statusText)
                        .put("package", it.targetAppPackage),
                )
            }
        }
        taskRecords.values
            .sortedByDescending { it.startedAtMs }
            .take(10)
            .forEach { rec ->
                if (seen.add(rec.runId)) {
                    put(
                        JSONObject()
                            .put("id", rec.runId)
                            .put("phase", if (rec.finished) (if (rec.success) "Completed" else "Failed") else "Running")
                            .put("status", if (rec.finished) (rec.reply.ifBlank { rec.error }).take(200) else "运行中")
                            .put("prompt", rec.prompt.take(120)),
                    )
                }
            }
    }

    override fun steerTask(taskId: String, instruction: String): Boolean =
        client.steerRun(taskId, instruction) is AgentRuntimeClient.SteerOutcome.Accepted

    override fun cancelTask(taskId: String): Boolean {
        client.cancelRun(taskId)
        return true
    }

    override fun wakeDevice(): String = guard.wakeDevice(appContext)

    override fun listMcpTools(): JSONArray {
        val result = JSONArray()
        val seenNames = HashSet<String>()

        fun addTool(name: String, description: String, inputSchema: JSONObject) {
            if (seenNames.add(name)) {
                result.put(
                    JSONObject()
                        .put("name", name)
                        .put("description", description)
                        .put("inputSchema", inputSchema),
                )
            }
        }

        // 1. 高层编排与设备管理 MCP 工具
        addTool(
            name = "run_task",
            description = "向 Eta 发送自然语言任务指令，由手机端 Agent 自主规划并执行多步操作（与在 Eta App 内直接发消息一致）。",
            inputSchema = JSONObject()
                .put("type", "object")
                .put(
                    "properties",
                    JSONObject()
                        .put(
                            "prompt",
                            JSONObject()
                                .put("type", "string")
                                .put("description", "要让 Eta 执行的自然语言任务指令"),
                        )
                        .put(
                            "wait_for_result",
                            JSONObject()
                                .put("type", "boolean")
                                .put("description", "是否同步等待任务完成并返回最终答复；默认 false（立即返回 run_id，可随后调用 get_task_status 查询）"),
                        )
                        .put(
                            "timeout_seconds",
                            JSONObject()
                                .put("type", "integer")
                                .put("description", "当 wait_for_result=true 时的最长等待秒数（默认 120，最大 170）"),
                        ),
                )
                .put("required", JSONArray().put("prompt")),
        )
        addTool(
            name = "get_task_status",
            description = "查询指定 run_id 的任务运行状态、当前阶段或最终执行结果。",
            inputSchema = JSONObject()
                .put("type", "object")
                .put(
                    "properties",
                    JSONObject().put(
                        "run_id",
                        JSONObject()
                            .put("type", "string")
                            .put("description", "run_task 返回的任务 run_id"),
                    ),
                )
                .put("required", JSONArray().put("run_id")),
        )
        addTool(
            name = "list_tasks",
            description = "列出手机端当前正在运行及最近通过 MCP 发起的任务。",
            inputSchema = JSONObject()
                .put("type", "object")
                .put("properties", JSONObject()),
        )
        addTool(
            name = "steer_task",
            description = "向正在运行的任务补充插话引导指令。",
            inputSchema = JSONObject()
                .put("type", "object")
                .put(
                    "properties",
                    JSONObject()
                        .put("task_id", JSONObject().put("type", "string").put("description", "运行中任务的 ID"))
                        .put("instruction", JSONObject().put("type", "string").put("description", "补充指令内容")),
                )
                .put("required", JSONArray().put("task_id").put("instruction")),
        )
        addTool(
            name = "cancel_task",
            description = "立即停止指定的活跃任务。",
            inputSchema = JSONObject()
                .put("type", "object")
                .put(
                    "properties",
                    JSONObject().put("task_id", JSONObject().put("type", "string").put("description", "要停止的任务 ID")),
                )
                .put("required", JSONArray().put("task_id")),
        )
        addTool(
            name = "wake_device",
            description = "唤醒手机屏幕。",
            inputSchema = JSONObject()
                .put("type", "object")
                .put("properties", JSONObject()),
        )
        addTool(
            name = "get_device_capabilities",
            description = "查询当前手机的实时能力与授权状态（Root、无障碍、通知、定位、虚拟屏及已开放的工具数量）。",
            inputSchema = JSONObject()
                .put("type", "object")
                .put("properties", JSONObject()),
        )

        // 2. 自动反射并开放 AgentToolCatalog 中全部已启用的内置工具
        val catalog = buildEnabledCatalog()
        for (i in 0 until catalog.length()) {
            val item = catalog.optJSONObject(i) ?: continue
            val fn = item.optJSONObject("function") ?: continue
            val name = fn.optString("name").trim()
            if (name.isEmpty()) continue
            val desc = fn.optString("description")
            val params = fn.optJSONObject("parameters") ?: JSONObject()
                .put("type", "object")
                .put("properties", JSONObject())
            addTool(name, desc, params)
        }
        return result
    }

    override fun callMcpTool(name: String, args: JSONObject): McpToolCallResult = when (name) {
        "run_task" -> handleRunTask(args)
        "get_task_status" -> handleGetTaskStatus(args)
        "list_tasks" -> McpToolCallResult.text(listActiveTasks().toString())
        "steer_task" -> {
            val taskId = args.optString("task_id").trim()
            val instruction = args.optString("instruction").trim()
            if (taskId.isEmpty() || instruction.isEmpty()) {
                McpToolCallResult.text("""{"ok":false,"error":"task_id and instruction are required"}""", isError = true)
            } else {
                val accepted = steerTask(taskId, instruction)
                McpToolCallResult.text(JSONObject().put("ok", accepted).put("accepted", accepted).toString(), isError = !accepted)
            }
        }
        "cancel_task" -> {
            val taskId = args.optString("task_id").trim()
            if (taskId.isEmpty()) {
                McpToolCallResult.text("""{"ok":false,"error":"task_id is required"}""", isError = true)
            } else {
                val cancelled = cancelTask(taskId)
                McpToolCallResult.text(JSONObject().put("ok", cancelled).put("cancelled", cancelled).toString())
            }
        }
        "wake_device" -> McpToolCallResult.text(JSONObject().put("ok", true).put("detail", wakeDevice()).toString())
        "get_device_capabilities" -> handleGetDeviceCapabilities()
        else -> executeBuiltInTool(name, args)
    }

    private fun buildEnabledCatalog(): JSONArray {
        val capabilities = AgentToolCapabilities.capture(appContext)
        val memoryEnabled = runCatching { runBlocking { AgentMemoryRepository.isEnabled() } }.getOrDefault(false)
        return AgentToolCatalog.build(
            terminalTools = Prefs.isEnabled(Prefs.Keys.AGENT_TERMINAL_TOOLS),
            browserTools = Prefs.isEnabled(Prefs.Keys.AGENT_BROWSER_TOOLS),
            deviceDirectTools = Prefs.isEnabled(Prefs.Keys.AGENT_DEVICE_DIRECT_TOOLS),
            deviceSensitiveReadTools = Prefs.isEnabled(Prefs.Keys.AGENT_DEVICE_SENSITIVE_READ_TOOLS),
            deviceSensitiveActionTools = Prefs.isEnabled(Prefs.Keys.AGENT_DEVICE_SENSITIVE_ACTION_TOOLS),
            skillGitHubDiscovery = false,
            skillGitHubInstall = false,
            memoryTools = memoryEnabled,
            memoryWritable = true,
            capabilities = capabilities,
            localWebSearch = true,
            disabledTools = Prefs.disabledTools(),
        )
    }

    private fun handleGetDeviceCapabilities(): McpToolCallResult {
        val cap = AgentToolCapabilities.capture(appContext)
        val catalog = buildEnabledCatalog()
        val payload = JSONObject()
            .put("ok", true)
            .put("root_available", cap.rootAvailable)
            .put("lsposed_available", cap.lsposedAvailable)
            .put("accessibility_available", cap.accessibilityAvailable)
            .put("notifications_allowed", cap.notificationsAllowed)
            .put("usage_allowed", cap.usageAllowed)
            .put("location_allowed", cap.locationAllowed)
            .put("calendar_readable", cap.calendarReadable)
            .put("calendar_writable", cap.calendarWritable)
            .put("virtual_display_enabled", Prefs.isEnabled(Prefs.Keys.AGENT_VIRTUAL_DISPLAY_ENABLED))
            .put("browser_tools_enabled", Prefs.isEnabled(Prefs.Keys.AGENT_BROWSER_TOOLS))
            .put("terminal_tools_enabled", Prefs.isEnabled(Prefs.Keys.AGENT_TERMINAL_TOOLS))
            .put("device_direct_tools_enabled", Prefs.isEnabled(Prefs.Keys.AGENT_DEVICE_DIRECT_TOOLS))
            .put("builtin_tool_count", catalog.length())
            .put("total_mcp_tool_count", catalog.length() + 7)
        return McpToolCallResult.text(payload.toString())
    }

    private fun handleRunTask(args: JSONObject): McpToolCallResult {
        val prompt = args.optString("prompt").trim()
        if (prompt.isEmpty()) {
            return McpToolCallResult.text("""{"ok":false,"error":"prompt is required"}""", isError = true)
        }
        val waitForResult = args.optBoolean("wait_for_result", false)
        val timeoutSeconds = args.optInt("timeout_seconds", 120).coerceIn(5, 170)
        val config = runCatching { runBlocking { RuntimeConfigRepository.currentRuntimeConfig() } }.getOrNull()
            ?: return McpToolCallResult.text(
                """{"ok":false,"error":"Eta 尚未配置可用模型，请先在 Eta 设置中配置模型后再调用 run_task（底层直通工具不受影响）"}""",
                isError = true,
            )

        val runId = "mcp-${UUID.randomUUID()}"
        val record = McpTaskRecord(
            runId = runId,
            prompt = prompt,
            startedAtMs = System.currentTimeMillis(),
        )
        taskRecords[runId] = record

        taskExecutor.execute {
            try {
                val request = AgentRuntimeWire.RunRequest(
                    runId = runId,
                    prompt = prompt,
                    config = config,
                    images = emptyList(),
                )
                val res = client.run(request) { }
                record.success = res.ok
                record.reply = res.content
                record.error = res.error.orEmpty()
            } catch (t: Throwable) {
                record.success = false
                record.error = t.message ?: t.javaClass.simpleName
            } finally {
                record.finished = true
                record.latch.countDown()
            }
        }

        if (!waitForResult) {
            return McpToolCallResult.text(
                JSONObject()
                    .put("ok", true)
                    .put("run_id", runId)
                    .put("status", "running")
                    .put("message", "任务已启动，可调用 get_task_status 查询进度与结果")
                    .toString(),
            )
        }

        val completed = runCatching {
            record.latch.await(timeoutSeconds.toLong(), TimeUnit.SECONDS)
        }.getOrDefault(false)

        return if (completed) {
            val payload = JSONObject()
                .put("ok", record.success)
                .put("run_id", runId)
                .put("status", if (record.success) "completed" else "failed")
                .put("reply", record.reply)
                .put("error", record.error)
            McpToolCallResult.text(payload.toString(), isError = !record.success)
        } else {
            val payload = JSONObject()
                .put("ok", true)
                .put("run_id", runId)
                .put("status", "running")
                .put("message", "等待超过 ${timeoutSeconds}s，任务仍在后台运行，请继续调用 get_task_status 查询")
            McpToolCallResult.text(payload.toString())
        }
    }

    private fun handleGetTaskStatus(args: JSONObject): McpToolCallResult {
        val runId = args.optString("run_id").trim()
        if (runId.isEmpty()) {
            return McpToolCallResult.text("""{"ok":false,"error":"run_id is required"}""", isError = true)
        }
        val active = (client.queryActiveRuns() as? AgentRuntimeClient.ActiveRunsQuery.Known)
            ?.runs
            ?.firstOrNull { it.runId == runId }
        val rec = taskRecords[runId]
        val payload = JSONObject().put("run_id", runId)
        when {
            rec != null && rec.finished -> {
                payload
                    .put("ok", rec.success)
                    .put("status", if (rec.success) "completed" else "failed")
                    .put("reply", rec.reply)
                    .put("error", rec.error)
                return McpToolCallResult.text(payload.toString(), isError = !rec.success)
            }
            active != null -> {
                payload
                    .put("ok", true)
                    .put("status", "running")
                    .put("phase", active.phase.name)
                    .put("status_text", active.statusText)
                    .put("package", active.targetAppPackage)
                return McpToolCallResult.text(payload.toString())
            }
            rec != null -> {
                payload
                    .put("ok", true)
                    .put("status", "running")
                return McpToolCallResult.text(payload.toString())
            }
            else -> {
                payload
                    .put("ok", false)
                    .put("status", "not_found")
                return McpToolCallResult.text(payload.toString(), isError = true)
            }
        }
    }

    private fun executeBuiltInTool(name: String, args: JSONObject): McpToolCallResult {
        val call = AgentModelClient.ToolCall(
            id = "mcp_${UUID.randomUUID()}",
            name = name,
            argumentsJson = args.toString(),
        )
        return try {
            val res = localTools.execute(call)
            val content = JSONArray()
            if (res.content.isNotBlank()) {
                content.put(JSONObject().put("type", "text").put("text", res.content))
            }
            for (img in res.images) {
                val base64 = extractBase64(img.reference) ?: continue
                content.put(
                    JSONObject()
                        .put("type", "image")
                        .put("data", base64)
                        .put("mimeType", img.mimeType.ifBlank { "image/jpeg" }),
                )
            }
            if (content.length() == 0) {
                content.put(JSONObject().put("type", "text").put("text", """{"ok":true}"""))
            }
            val isError = runCatching {
                val parsed = JSONObject(res.content)
                parsed.has("ok") && !parsed.optBoolean("ok", true)
            }.getOrDefault(false)
            McpToolCallResult(content = content, isError = isError)
        } catch (t: Throwable) {
            McpToolCallResult.text(
                JSONObject()
                    .put("ok", false)
                    .put("tool", name)
                    .put("error", t.message ?: t.javaClass.simpleName)
                    .toString(),
                isError = true,
            )
        }
    }

    private fun extractBase64(reference: String): String? {
        if (reference.isBlank()) return null
        if (reference.startsWith("data:")) {
            val comma = reference.indexOf(',')
            return if (comma >= 0 && comma + 1 < reference.length) reference.substring(comma + 1) else null
        }
        val file = File(reference)
        if (file.isFile && file.canRead()) {
            return runCatching {
                Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            }.getOrNull()
        }
        return null
    }
}
