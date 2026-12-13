/*
 * Clean-slate Phase 5 (G1) Personal Agent runtime & coordinator,
 * wired to Eta's real RuntimeConfigRepository + ProviderClientFactory + AgentRuntimeClient + MEMORY.md.
 */
package io.github.mangi.eta.personal

import android.content.Context
import io.github.mangi.eta.agent.model.AgentMessage
import io.github.mangi.eta.agent.model.AgentToolDefinition
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.model.provider.AssistantBlockKind
import io.github.mangi.eta.agent.model.provider.ProviderClientFactory
import io.github.mangi.eta.agent.model.provider.ProviderEvent
import io.github.mangi.eta.agent.model.provider.ProviderRequest
import io.github.mangi.eta.agent.model.provider.ProviderRequestPurpose
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeClient
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

data class PersonalToolSpec(
    val name: String,
    val description: String,
    val parametersSchema: String,
)

data class PersonalToolCall(
    val id: String,
    val name: String,
    val argsJson: String,
)

data class PersonalLlmReply(
    val text: String,
    val toolCalls: List<PersonalToolCall> = emptyList(),
)

fun interface PersonalLlmClient {
    suspend fun complete(
        systemPrompt: String,
        messages: JSONArray,
        tools: List<PersonalToolSpec>,
        onStreamDelta: (String) -> Unit,
    ): PersonalLlmReply
}

internal object EtaPersonalLlmClient : PersonalLlmClient {
    override suspend fun complete(
        systemPrompt: String,
        messages: JSONArray,
        tools: List<PersonalToolSpec>,
        onStreamDelta: (String) -> Unit,
    ): PersonalLlmReply = withContext(Dispatchers.IO) {
        val baseConfig = RuntimeConfigRepository.currentRuntimeConfig()
            ?: throw PersonalSystemException("no_model", "请先在设置里配置主模型，再回来接着聊。")
        val config = baseConfig.copy(systemPrompt = systemPrompt)
        val toolsArray = JSONArray().apply {
            tools.forEach { spec ->
                put(
                    JSONObject()
                        .put("type", "function")
                        .put(
                            "function",
                            JSONObject()
                                .put("name", spec.name)
                                .put("description", spec.description)
                                .put("parameters", JSONObject(spec.parametersSchema)),
                        ),
                )
            }
        }
        val typedMessages = buildList<AgentMessage> {
            if (systemPrompt.isNotBlank()) add(AgentMessage.system(systemPrompt))
            for (i in 0 until messages.length()) {
                val obj = messages.optJSONObject(i) ?: continue
                when (obj.optString("role")) {
                    "system" -> add(AgentMessage.system(obj.optString("content")))
                    "user" -> add(AgentMessage.userText(obj.optString("content")))
                    "assistant" -> {
                        val rawCalls = obj.optJSONArray("tool_calls")
                        val tcList = buildList {
                            if (rawCalls != null) {
                                for (j in 0 until rawCalls.length()) {
                                    val cObj = rawCalls.optJSONObject(j) ?: continue
                                    val fn = cObj.optJSONObject("function") ?: continue
                                    val fnName = fn.optString("name").trim()
                                    if (fnName.isNotEmpty()) {
                                        add(
                                            AgentModelClient.ToolCall(
                                                id = cObj.optString("id").ifBlank { "call-$j" },
                                                name = fnName,
                                                argumentsJson = fn.optString("arguments").ifBlank { "{}" },
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                        add(AgentMessage.assistant(content = obj.optString("content"), toolCalls = tcList))
                    }
                    "tool" -> add(
                        AgentMessage.ToolResult(
                            toolCallId = obj.optString("tool_call_id"),
                            content = obj.optString("content"),
                        ),
                    )
                }
            }
        }
        val client = ProviderClientFactory.getClient(config)
        val request = ProviderRequest(
            config = config,
            messages = typedMessages,
            tools = AgentToolDefinition.fromJsonArray(toolsArray),
            sessionId = "eta-personal-main",
            purpose = ProviderRequestPurpose.CHAT,
        )
        val streamed = StringBuilder()
        val response = runInterruptible {
            client.complete(request, AgentRunController()) { event ->
                if (event is ProviderEvent.BlockDelta && event.kind == AssistantBlockKind.TEXT) {
                    streamed.append(event.delta)
                    onStreamDelta(streamed.toString())
                }
            }
        }
        val msg = response.assistantMessage
        val content = msg.textContent.trim().ifBlank { streamed.toString().trim() }
        val calls = msg.toolCalls.map { tc ->
            PersonalToolCall(
                id = tc.id,
                name = tc.name,
                argsJson = tc.argumentsJson.ifBlank { "{}" },
            )
        }
        PersonalLlmReply(text = content, toolCalls = calls)
    }
}

class PersonalAgentCoordinator(
    val store: PersonalStore,
    private val scope: CoroutineScope,
    private val llmClientProvider: () -> PersonalLlmClient?,
    private val actions: PersonalActions,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ids: () -> String = { UUID.randomUUID().toString() },
) {
    val state: StateFlow<PersonalState> get() = store.state

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _streamingReply = MutableStateFlow("")
    val streamingReply: StateFlow<String> = _streamingReply.asStateFlow()

    private val wake = Channel<Unit>(Channel.CONFLATED)

    init {
        store.update { s ->
            if (s.messages.none { it.role == "user" && !it.handled }) {
                s
            } else {
                s.copy(
                    messages = s.messages.map { it.copy(handled = true) } +
                        entry(
                            role = "assistant",
                            text = "上次的回复中断了。聊天记录已保留，你可以接着说；已有任务可在档案里查看。",
                            error = true,
                            systemType = "interrupted",
                        ),
                )
            }
        }
        scope.launch {
            for (signal in wake) {
                while (state.value.messages.any { it.role == "user" && !it.handled }) {
                    respond()
                }
            }
        }
    }

    fun send(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (clean.length > 30_000) {
            throw PersonalSystemException("message_long", "这条消息太长，请分成几段发送。")
        }
        store.update { it.copy(messages = it.messages + entry("user", clean, handled = false)) }
        wake.trySend(Unit)
    }

    fun updateTask(
        id: String,
        status: String,
        detail: String = "",
        result: String? = null,
        detailSystemType: String? = null,
        resultSystemType: String? = null,
    ) {
        store.update { s ->
            val task = s.tasks.find { it.id == id } ?: return@update s
            if (task.terminal && task.delivered) return@update s
            val next = task.copy(
                status = status,
                detail = detail.ifBlank { task.detail },
                result = result ?: task.result,
                detailSystemType = detailSystemType ?: task.detailSystemType,
                resultSystemType = resultSystemType ?: task.resultSystemType,
            )
            val deliver = next.terminal && !next.delivered
            val deliveryText = when (status) {
                "completed", "partial" -> next.result ?: "任务已结束，打开任务查看结果。"
                "cancelled" -> next.result ?: "任务已停止，当前进展保留在任务记录里。"
                else -> next.result ?: next.detail.ifBlank { "任务没能完成，打开任务查看原因。" }
            }
            s.copy(
                tasks = s.tasks.map { if (it.id == id) next.copy(delivered = next.delivered || deliver) else it },
                messages = if (deliver) {
                    s.messages + entry(
                        role = "assistant",
                        text = deliveryText,
                        taskId = id,
                        error = status == "failed",
                        systemType = next.resultSystemType,
                    )
                } else {
                    s.messages
                },
            )
        }
    }

    private fun entry(
        role: String,
        text: String,
        taskId: String? = null,
        handled: Boolean = true,
        error: Boolean = false,
        systemType: String? = null,
    ): PersonalMessage = PersonalMessage(
        id = ids(),
        role = role,
        text = text,
        at = clock(),
        taskId = taskId,
        handled = handled,
        error = error,
        systemType = systemType,
    )

    private suspend fun respond() {
        _busy.value = true
        _streamingReply.value = ""
        val waiting = state.value.messages.filter { it.role == "user" && !it.handled }.take(HISTORY_LIMIT)
        val attemptedIds = waiting.mapTo(mutableSetOf()) { it.id }
        try {
            withTimeout(150_000L) {
                val client = llmClientProvider()
                    ?: throw PersonalSystemException("no_model", "请先在设置里选择主模型，再回来接着聊。")
                val snapshot = state.value
                val systemPrompt = buildSystemPrompt(snapshot, actions.readMemory(), waiting.last().at)
                val history = JSONArray()
                snapshot.messages
                    .drop(snapshot.covered.coerceAtLeast(0))
                    .filter { it.handled && it.role != "task" }
                    .takeLast(HISTORY_LIMIT - waiting.size)
                    .forEach { m ->
                        val text = m.conversationText()
                        if (text.isNotBlank()) {
                            history.put(JSONObject().put("role", m.role).put("content", text))
                        }
                    }
                waiting.forEach { m ->
                    history.put(JSONObject().put("role", "user").put("content", m.text))
                }
                val source = waiting.last().copy(text = waiting.joinToString("\n") { it.text })
                val receipts = mutableMapOf<String, String>()
                var answered = false
                repeat(8) {
                    if (answered) return@repeat
                    val reply = client.complete(systemPrompt, history, TOOLS) { partial ->
                        _streamingReply.value = stripPersonalReplyMetadata(partial)
                    }
                    if (reply.toolCalls.isEmpty()) {
                        val cleaned = stripPersonalReplyMetadata(reply.text).trim()
                        if (cleaned.isBlank()) {
                            throw PersonalSystemException("empty_reply", "模型没有返回可显示的回复，请再试一次。")
                        }
                        store.update { it.copy(messages = it.messages + entry("assistant", cleaned)) }
                        answered = true
                    } else {
                        val assistantToolObj = JSONObject()
                            .put("role", "assistant")
                            .put("content", reply.text)
                            .put(
                                "tool_calls",
                                JSONArray().apply {
                                    reply.toolCalls.forEach { tc ->
                                        put(
                                            JSONObject()
                                                .put("id", tc.id)
                                                .put("type", "function")
                                                .put(
                                                    "function",
                                                    JSONObject()
                                                        .put("name", tc.name)
                                                        .put("arguments", tc.argsJson),
                                                ),
                                        )
                                    }
                                },
                            )
                        history.put(assistantToolObj)
                        for (tc in reply.toolCalls) {
                            val key = "${tc.name}:${tc.argsJson}"
                            val resultJson = receipts.getOrPut(key) {
                                runCatching { executeTool(tc, source) }
                                    .getOrElse { jsonStatus("error", it.message ?: "操作未完成") }
                            }
                            history.put(
                                JSONObject()
                                    .put("role", "tool")
                                    .put("tool_call_id", tc.id)
                                    .put("content", resultJson),
                            )
                        }
                    }
                }
                if (!answered) {
                    throw PersonalSystemException("too_many_actions", "这一轮操作次数较多，已停下继续处理。已创建的任务仍在档案里。")
                }
            }
        } catch (_: TimeoutCancellationException) {
            store.update {
                it.copy(
                    messages = it.messages + entry(
                        role = "assistant",
                        text = "这次回复超时了。已有任务不会因此重做，你可以继续发消息。",
                        error = true,
                        systemType = "timeout",
                    ),
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            store.update {
                it.copy(
                    messages = it.messages + entry(
                        role = "assistant",
                        text = e.message ?: "回复失败，请稍后再试。",
                        error = true,
                        systemType = (e as? PersonalSystemException)?.systemType,
                    ),
                )
            }
        } finally {
            store.update { s ->
                s.copy(messages = s.messages.map { if (it.id in attemptedIds) it.copy(handled = true) else it })
            }
            _streamingReply.value = ""
            _busy.value = false
        }
    }

    private fun executeTool(call: PersonalToolCall, source: PersonalMessage): String {
        val args = runCatching { JSONObject(call.argsJson) }.getOrDefault(JSONObject())
        return when (call.name) {
            "delegate_task" -> {
                val title = args.optString("title").trim().ifBlank { args.optString("goal").trim().take(24) }
                val goal = args.optString("goal").trim()
                if (goal.isBlank()) return jsonStatus("error", "缺少任务目标 goal")
                val taskId = "pt-${ids().take(8)}"
                val convId = "personal-task-$taskId"
                val task = PersonalTask(
                    id = taskId,
                    conversationId = convId,
                    title = title.ifBlank { "后台任务" },
                    goal = goal,
                    sourceId = source.id,
                    at = clock(),
                    status = "running",
                    detail = "已派发执行",
                )
                store.update { it.copy(tasks = it.tasks + task) }
                runCatching { actions.startTask(convId, goal) }
                JSONObject()
                    .put("status", "ok")
                    .put("task_id", taskId)
                    .put("title", task.title)
                    .toString()
            }

            "revise_task" -> {
                val taskId = args.optString("task_id").trim()
                val instruction = args.optString("instruction").trim()
                val task = state.value.tasks.find { it.id == taskId }
                    ?: return jsonStatus("error", "未找到任务 $taskId")
                val msg = actions.reviseTask(task.conversationId, instruction)
                store.update { s ->
                    s.copy(tasks = s.tasks.map { if (it.id == taskId) it.copy(detail = instruction, status = "running") else it })
                }
                jsonStatus("ok", msg)
            }

            "stop_task" -> {
                val taskId = args.optString("task_id").trim()
                val task = state.value.tasks.find { it.id == taskId }
                    ?: return jsonStatus("error", "未找到任务 $taskId")
                val msg = actions.cancelTask(task.conversationId)
                updateTask(taskId, "cancelled", result = "已取消")
                jsonStatus("ok", msg)
            }

            "list_tasks" -> {
                val arr = JSONArray()
                state.value.tasks.takeLast(12).forEach { t ->
                    arr.put(
                        JSONObject()
                            .put("id", t.id)
                            .put("title", t.title)
                            .put("status", t.status)
                            .put("detail", t.detail),
                    )
                }
                JSONObject().put("tasks", arr).toString()
            }

            "remember" -> {
                val text = args.optString("text").trim()
                if (text.isBlank()) return jsonStatus("error", "缺少要记住的内容")
                val msg = actions.remember(text, source.text)
                jsonStatus("ok", msg)
            }

            else -> jsonStatus("error", "未知工具：${call.name}")
        }
    }

    private fun buildSystemPrompt(snapshot: PersonalState, memory: String, nowMs: Long): String {
        val nowStr = Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toString()
        val activeSummary = snapshot.tasks
            .filterNot { it.terminal }
            .joinToString("\n") { "- [${it.id}] ${it.title} (${it.status}): ${it.detail}" }
            .ifBlank { "（当前无进行中的后台任务）" }
        return buildString {
            appendLine("你是 Eta 个人助手。你可以和用户自然连续对话，并在用户明确交代上网、操作手机、处理文件等任务时调用 delegate_task 派发后台执行。")
            appendLine("当前时间：$nowStr")
            if (snapshot.summary.isNotBlank()) {
                appendLine("较早会话摘要：${snapshot.summary}")
            }
            if (memory.isNotBlank()) {
                appendLine("用户长期记忆（MEMORY.md）：\n${memory.take(2000)}")
            }
            appendLine("当前活跃任务：\n$activeSummary")
            appendLine("直接用自然简洁的中文回复，不要输出系统前缀或机器标记。")
        }
    }

    private fun jsonStatus(status: String, message: String): String =
        JSONObject().put("status", status).put("message", message).toString()

    companion object {
        private const val HISTORY_LIMIT = 40

        val TOOLS: List<PersonalToolSpec> = listOf(
            PersonalToolSpec(
                name = "delegate_task",
                description = "把需要操作手机、上网、查资料或处理文件的事项派发给后台任务执行，不阻塞当前聊天。",
                parametersSchema = """{"type":"object","properties":{"title":{"type":"string","description":"简短任务标题"},"goal":{"type":"string","description":"完整任务目标"}},"required":["title","goal"]}""",
            ),
            PersonalToolSpec(
                name = "revise_task",
                description = "向正在进行的后台任务补充或更正要求。",
                parametersSchema = """{"type":"object","properties":{"task_id":{"type":"string"},"instruction":{"type":"string"}},"required":["task_id","instruction"]}""",
            ),
            PersonalToolSpec(
                name = "stop_task",
                description = "停止正在进行的后台任务。",
                parametersSchema = """{"type":"object","properties":{"task_id":{"type":"string"}},"required":["task_id"]}""",
            ),
            PersonalToolSpec(
                name = "list_tasks",
                description = "查看当前与最近的后台任务状态。",
                parametersSchema = """{"type":"object","properties":{}}""",
            ),
            PersonalToolSpec(
                name = "remember",
                description = "当用户明确要求记住某条长期偏好或事实时，写入 MEMORY.md。",
                parametersSchema = """{"type":"object","properties":{"text":{"type":"string","description":"要记住的简明条目"}},"required":["text"]}""",
            ),
        )
    }
}

class EtaPersonalRuntime private constructor(private val appContext: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val memoryFile = File(appContext.filesDir, "MEMORY.md")
    private val runtimeClient = AgentRuntimeClient(appContext, AndroidAgentLogger)
    val store: FilePersonalStore = FilePersonalStore(File(appContext.filesDir, "personal/main-v1.json"))

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _memorySnapshot = MutableStateFlow(readMemoryFile())
    val memorySnapshot: StateFlow<String> = _memorySnapshot.asStateFlow()

    private val actions = object : PersonalActions {
        override fun startTask(conversationId: String, goal: String) {
            runCatching { runtimeClient.steerRun(conversationId, goal) }
        }

        override fun reviseTask(conversationId: String, instruction: String): String {
            runCatching { runtimeClient.steerRun(conversationId, instruction) }
            return "补充要求已转交该任务。"
        }

        override fun cancelTask(conversationId: String): String {
            runCatching { runtimeClient.cancelRun(conversationId) }
            return "已请求停止该任务。"
        }

        override fun remember(text: String, quote: String): String {
            appendManualMemory(text)
            return "已写入 MEMORY.md：$text"
        }

        override fun readMemory(): String = readMemoryFile()
    }

    val coordinator = PersonalAgentCoordinator(
        store = store,
        scope = scope,
        llmClientProvider = { EtaPersonalLlmClient },
        actions = actions,
    )

    val state: StateFlow<PersonalState> get() = coordinator.state
    val busy: StateFlow<Boolean> get() = coordinator.busy
    val streamingReply: StateFlow<String> get() = coordinator.streamingReply

    private val submitMutex = Mutex()

    suspend fun send(text: String) = submitMutex.withLock {
        withContext(Dispatchers.IO) { coordinator.send(text) }
    }

    fun reviseTask(taskId: String, instruction: String) {
        scope.launch {
            runCatching {
                val task = state.value.tasks.find { it.id == taskId } ?: return@launch
                actions.reviseTask(task.conversationId, instruction)
                store.update { s ->
                    s.copy(tasks = s.tasks.map { if (it.id == taskId) it.copy(detail = instruction, status = "running") else it })
                }
            }.onFailure { _error.value = it.message ?: "补充要求失败" }
        }
    }

    fun stopTask(taskId: String) {
        scope.launch {
            runCatching {
                val task = state.value.tasks.find { it.id == taskId } ?: return@launch
                actions.cancelTask(task.conversationId)
                coordinator.updateTask(taskId, "cancelled", result = "已取消")
            }.onFailure { _error.value = it.message ?: "停止任务失败" }
        }
    }

    fun appendManualMemory(line: String) {
        val clean = line.trim()
        if (clean.isEmpty()) return
        synchronized(memoryFile) {
            memoryFile.parentFile?.mkdirs()
            val prefix = if (memoryFile.exists() && memoryFile.length() > 0L) "\n" else "# Eta Long-Term Memory\n\n"
            memoryFile.appendText("$prefix- $clean", Charsets.UTF_8)
        }
        refreshMemorySnapshot()
    }

    fun refreshMemorySnapshot() {
        _memorySnapshot.value = readMemoryFile()
    }

    private fun readMemoryFile(): String =
        if (memoryFile.exists()) runCatching { memoryFile.readText(Charsets.UTF_8) }.getOrDefault("") else ""

    fun clearError() {
        _error.value = null
    }

    fun seedDemoPreview() {
        val now = System.currentTimeMillis()
        store.update { s ->
            val demoTask = PersonalTask(
                id = "demo-task-1",
                conversationId = "demo-conv-1",
                title = "查询上海周末天气并整理出行清单",
                goal = "查询本周末上海天气预报并按温度给出穿衣和出行建议",
                sourceId = "demo-msg-1",
                at = now - 60_000L,
                status = "running",
                detail = "正在汇总预报与穿衣建议…",
            )
            val demoMsgs = listOf(
                PersonalMessage("demo-msg-1", "user", "帮我查一下上海周末天气，顺便记一下我喜欢靠窗座位", now - 90_000L),
                PersonalMessage("demo-msg-2", "assistant", "已为你派发后台任务查询上海周末天气，并把「喜欢靠窗座位」记入长期记忆。我们随时可以继续聊别的。", now - 60_000L, taskId = "demo-task-1"),
            )
            s.copy(
                messages = s.messages.filterNot { it.id.startsWith("demo-") } + demoMsgs,
                tasks = s.tasks.filterNot { it.id.startsWith("demo-") } + demoTask,
            )
        }
    }

    fun clearDemoPreview() {
        store.update { s ->
            s.copy(
                messages = s.messages.filterNot { it.id.startsWith("demo-") },
                tasks = s.tasks.filterNot { it.id.startsWith("demo-") },
            )
        }
    }

    companion object {
        @Volatile
        private var instance: EtaPersonalRuntime? = null

        fun get(context: Context): EtaPersonalRuntime =
            instance ?: synchronized(this) {
                instance ?: EtaPersonalRuntime(context.applicationContext).also { instance = it }
            }
    }
}
