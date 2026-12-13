package io.github.mangi.eta.proactive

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

@Serializable enum class NoticeTier(val label: String) { URGENT("紧急提醒"), ACTIONABLE("待办事项"), SILENT("静默归档") }
@Serializable data class TriagedNotice(val id: String, val packageName: String, val title: String, val body: String, val tier: NoticeTier, val reason: String, val atMs: Long)
@Serializable data class ProactiveState(
    val enabled: Boolean = false, val pauseWhileLocked: Boolean = true, val digestEnabled: Boolean = true,
    val blockedPackages: List<String> = emptyList(), val learnedTopics: List<String> = emptyList(),
    val observedContacts: List<String> = emptyList(), val notices: List<TriagedNotice> = emptyList(),
    val dailyDigest: String = "", val receivedCount: Int = 0, val skippedLockedCount: Int = 0,
)

class ProactiveTriageStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(load())
    val state: StateFlow<ProactiveState> = _state.asStateFlow()

    private fun load(): ProactiveState = if (!file.exists()) ProactiveState()
        else runCatching { json.decodeFromString<ProactiveState>(file.readText(Charsets.UTF_8)) }.getOrDefault(ProactiveState())

    @Synchronized private fun save(change: (ProactiveState) -> ProactiveState) {
        val next = change(_state.value); if (next == _state.value) return
        file.parentFile?.mkdirs(); val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(next), Charsets.UTF_8)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        _state.value = next
    }

    fun setEnabled(enabled: Boolean) = save { it.copy(enabled = enabled) }
    fun setPauseWhileLocked(pause: Boolean) = save { it.copy(pauseWhileLocked = pause) }
    fun setDigestEnabled(enabled: Boolean) = save { it.copy(digestEnabled = enabled) }
    fun blockPackage(pkg: String) { val c = pkg.trim(); if (c.isNotEmpty()) save { it.copy(blockedPackages = (it.blockedPackages + c).distinct()) } }
    fun unblockPackage(pkg: String) = save { it.copy(blockedPackages = it.blockedPackages - pkg) }
    fun removeTopic(topic: String) = save { it.copy(learnedTopics = it.learnedTopics - topic) }
    fun removeContact(contact: String) = save { it.copy(observedContacts = it.observedContacts - contact) }
    fun updateDigest(digest: String) = save { it.copy(dailyDigest = digest.trim()) }

    fun ingest(packageName: String, title: String, body: String, deviceLocked: Boolean, nowMs: Long = System.currentTimeMillis()): TriagedNotice? {
        val cur = _state.value
        if (!cur.enabled || packageName in cur.blockedPackages) return null
        if (deviceLocked && cur.pauseWhileLocked) { save { it.copy(skippedLockedCount = it.skippedLockedCount + 1) }; return null }
        val combined = "$title $body"
        val (tier, reason) = classify(combined)
        val notice = TriagedNotice("nt-${UUID.randomUUID().toString().take(8)}", packageName, title.trim().ifBlank { packageName }, body.trim().take(240), tier, reason, nowMs)
        val newTopic = extractTopic(combined)
        val newContact = title.trim().takeIf { it.length in 2..16 && !it.contains("通知") && !it.contains("系统") }
        save { s ->
            s.copy(
                receivedCount = s.receivedCount + 1,
                notices = (listOf(notice) + s.notices).take(80),
                learnedTopics = if (newTopic != null) (listOf(newTopic) + s.learnedTopics).distinct().take(30) else s.learnedTopics,
                observedContacts = if (newContact != null) (listOf(newContact) + s.observedContacts).distinct().take(30) else s.observedContacts,
            )
        }
        return notice
    }

    fun seedDemoNotices() {
        if (!_state.value.enabled) setEnabled(true)
        ingest("com.sf.activity", "顺丰速运", "您的快递已到达丰巢 2 号柜，取件码 482910", false)
        ingest("com.tencent.mm", "王经理", "明天上午 10 点产品评审会记得带最新报价单", false)
    }

    private fun classify(text: String): Pair<NoticeTier, String> = when {
        listOf("验证码", "取件码", "航班", "登机", "付款", "异常登录", "紧急", "逾期").any { text.contains(it) } -> NoticeTier.URGENT to "包含关键验证码或紧急提醒词"
        listOf("会议", "评审", "审批", "回复", "提醒", "快递", "外卖", "预约", "确认").any { text.contains(it) } -> NoticeTier.ACTIONABLE to "包含日程、快递或待处理事项"
        else -> NoticeTier.SILENT to "常规通知，已静默归档"
    }

    private fun extractTopic(text: String): String? = when {
        text.contains("快递") || text.contains("丰巢") || text.contains("顺丰") -> "快递物流"
        text.contains("会议") || text.contains("评审") -> "工作会议"
        text.contains("外卖") || text.contains("咖啡") -> "餐饮外卖"
        text.contains("账单") || text.contains("消费") -> "财务账单"
        else -> null
    }
}

object ProactiveLlmDistiller {
    suspend fun distillDailyDigest(notices: List<TriagedNotice>): String = withContext(Dispatchers.IO) {
        if (notices.isEmpty()) return@withContext "今日暂无可归纳的通知记录。"
        val baseConfig = RuntimeConfigRepository.currentRuntimeConfig() ?: return@withContext fallbackDigest(notices)
        val lines = notices.take(25).joinToString("\n") { "- [${it.tier.label}] ${it.title}: ${it.body}" }
        val sysPrompt = "你是手机主动通知秘书。请用简洁清晰的 3-5 条中文要点归纳今日重要通知，忽略广告。"
        val config = baseConfig.copy(systemPrompt = sysPrompt)
        val req = ProviderRequest(
            config = config,
            messages = listOf(AgentMessage.system(sysPrompt), AgentMessage.userText("今日通知列表：\n$lines")),
            tools = emptyList(),
            sessionId = "eta-proactive-digest",
            purpose = ProviderRequestPurpose.COMPACTION,
        )
        try { runInterruptible { ProviderClientFactory.getClient(config).complete(req, AgentRunController()) }.assistantMessage.textContent.trim().ifBlank { fallbackDigest(notices) } }
        catch (ce: CancellationException) { throw ce } catch (_: Throwable) { fallbackDigest(notices) }
    }
    private fun fallbackDigest(notices: List<TriagedNotice>): String =
        "共收到 ${notices.size} 条通知（紧急 ${notices.count { it.tier == NoticeTier.URGENT }} 条，待办 ${notices.count { it.tier == NoticeTier.ACTIONABLE }} 条）：\n" +
            notices.take(3).joinToString("\n") { "• [${it.tier.label}] ${it.title}：${it.body.take(40)}" }
}

object ProactiveStoreRegistry {
    @Volatile private var store: ProactiveTriageStore? = null
    fun get(context: Context): ProactiveTriageStore = store ?: synchronized(this) { store ?: ProactiveTriageStore(File(context.applicationContext.filesDir, "proactive/state-v1.json")).also { store = it } }
}
