package io.github.mangi.eta.calls

import android.content.Context
import io.github.mangi.eta.agent.model.AgentMessage
import io.github.mangi.eta.agent.model.provider.ProviderClientFactory
import io.github.mangi.eta.agent.model.provider.ProviderRequest
import io.github.mangi.eta.agent.model.provider.ProviderRequestPurpose
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

@Serializable
enum class CallScreeningMode(val label: String, val desc: String) {
    OFF("关闭自动接听", "仅手动接听或发起外呼"),
    UNKNOWN_ONLY("代接陌生来电", "仅对不在通讯录或白名单外的来电自动代接"),
    ALLOWLIST_ONLY("仅代接白名单", "只对下方白名单号码启用 AI 代接"),
    ALL("代接全部来电", "所有来电响铃倒计时结束后由 AI 代接"),
}

@Serializable
data class AiCallConfig(
    val enabled: Boolean = false,
    val screeningMode: CallScreeningMode = CallScreeningMode.UNKNOWN_ONLY,
    val autoAnswerDelaySec: Int = 6,
    val greetingScript: String = "您好，我现在不太方便接电话，我是机主的 AI 助手 Eta，请问有什么事我可以帮您转达？",
    val allowlist: List<String> = emptyList(),
)

@Serializable
data class CallHistoryEntry(
    val id: String, val number: String, val direction: String, val startedAtMs: Long,
    val durationSec: Int, val transcript: String, val summary: String = "", val followUpDraft: String = "",
)

@Serializable
data class AiCallStoreState(val config: AiCallConfig = AiCallConfig(), val history: List<CallHistoryEntry> = emptyList())

data class LiveCallSnapshot(
    val active: Boolean = false, val number: String = "", val stateLabel: String = "空闲",
    val isRinging: Boolean = false, val muted: Boolean = false, val speakerOn: Boolean = false, val countdownSec: Int? = null,
)

class AiCallStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AiCallStoreState> = _state.asStateFlow()

    private fun load(): AiCallStoreState =
        if (!file.exists()) AiCallStoreState()
        else runCatching { json.decodeFromString<AiCallStoreState>(file.readText(Charsets.UTF_8)) }.getOrDefault(AiCallStoreState())

    @Synchronized
    fun update(change: (AiCallStoreState) -> AiCallStoreState) {
        val next = change(_state.value)
        if (next == _state.value) return
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(next), Charsets.UTF_8)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        _state.value = next
    }

    fun updateConfig(change: (AiCallConfig) -> AiCallConfig) = update { it.copy(config = change(it.config)) }
    fun recordCall(entry: CallHistoryEntry) = update { it.copy(history = (listOf(entry) + it.history).take(60)) }
    fun updateCallSummary(callId: String, summary: String, draft: String) {
        val trimmed = draft.take(MAX_FOLLOWUP_CHARS)
        update { s -> s.copy(history = s.history.map { if (it.id == callId) it.copy(summary = summary, followUpDraft = trimmed) else it }) }
    }

    fun seedDemoCall() {
        recordCall(
            CallHistoryEntry(
                id = "demo-call-${UUID.randomUUID().toString().take(6)}", number = "13800138000", direction = "incoming",
                startedAtMs = System.currentTimeMillis() - 180_000L, durationSec = 46,
                transcript = "快递员：您好，您的顺丰包裹到了，放丰巢还是放门口？\nEta：您好，机主目前在开会，麻烦放丰巢 2 号柜。",
                summary = "顺丰快递员来电确认包裹投递方式，已告知放丰巢 2 号柜。",
                followUpDraft = "师傅您好，刚才开会没方便接听，麻烦包裹放丰巢 2 号柜即可，辛苦了！",
            ),
        )
    }

    companion object {
        const val MAX_FOLLOWUP_CHARS = 200
        @Volatile private var instance: AiCallStore? = null
        fun get(context: Context): AiCallStore =
            instance ?: synchronized(this) { instance ?: AiCallStore(File(context.applicationContext.filesDir, "calls/state-v1.json")).also { instance = it } }
    }
}

object AiCallSummaryGenerator {
    suspend fun generate(entry: CallHistoryEntry): Pair<String, String> = withContext(Dispatchers.IO) {
        val baseConfig = RuntimeConfigRepository.currentRuntimeConfig() ?: return@withContext fallbackSummary(entry)
        val prompt = """请根据以下通话记录，输出 JSON（不要 Markdown 代码块）：{"summary":"一句话通话要点","draft":"给对方的简短跟进短信草稿（200字以内）"}\n号码：${entry.number}\n记录：${entry.transcript}"""
        val sysPrompt = "你是专业通话秘书，只返回合法 JSON。"
        val config = baseConfig.copy(systemPrompt = sysPrompt)
        val req = ProviderRequest(
            config = config,
            messages = listOf(AgentMessage.system(sysPrompt), AgentMessage.userText(prompt)),
            tools = emptyList(),
            sessionId = "eta-call-summary",
            purpose = ProviderRequestPurpose.COMPACTION,
        )
        try {
            val raw = runInterruptible { ProviderClientFactory.getClient(config).complete(req, AgentRunController()) }
                .assistantMessage.textContent.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val obj = JSONObject(raw)
            val sum = obj.optString("summary").trim().ifBlank { fallbackSummary(entry).first }
            val draft = obj.optString("draft").trim().take(AiCallStore.MAX_FOLLOWUP_CHARS).ifBlank { fallbackSummary(entry).second }
            sum to draft
        } catch (ce: CancellationException) { throw ce } catch (_: Throwable) { fallbackSummary(entry) }
    }

    internal fun fallbackSummary(entry: CallHistoryEntry): Pair<String, String> {
        val firstLine = entry.transcript.lineSequence().firstOrNull { it.isNotBlank() }?.take(60) ?: "已完成通话"
        return "与 ${entry.number} 通话 ${entry.durationSec} 秒：$firstLine" to "您好，刚才的来电我已收到并记录，稍后方便时马上回复您。"
    }
}
