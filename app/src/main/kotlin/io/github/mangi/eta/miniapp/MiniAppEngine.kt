package io.github.mangi.eta.miniapp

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
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

@Serializable data class MiniAppVersion(val version: Int, val note: String, val html: String, val createdAtMs: Long)
@Serializable data class MiniAppFeed(val id: String, val kind: String, val target: String, val lastSyncedAtMs: Long = 0L, val lastPayload: String = "")
@Serializable data class MiniAppKvUndo(val key: String, val previousValue: String?)
@Serializable data class MiniAppRecord(
    val id: String, val name: String, val iconText: String, val colorHex: Long, val description: String,
    val activeVersion: Int = 1, val versions: List<MiniAppVersion> = emptyList(),
    val kv: Map<String, String> = emptyMap(), val kvUndoStack: List<MiniAppKvUndo> = emptyList(),
    val feeds: List<MiniAppFeed> = emptyList(), val logs: List<String> = emptyList(),
) {
    fun currentHtml(): String = versions.firstOrNull { it.version == activeVersion }?.html ?: versions.lastOrNull()?.html.orEmpty()
}
@Serializable data class MiniAppStoreState(val apps: List<MiniAppRecord> = emptyList())

class MiniAppStore(private val rootDir: File) {
    private val file = File(rootDir, "miniapps-v1.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(load())
    val state: StateFlow<MiniAppStoreState> = _state.asStateFlow()

    private fun load(): MiniAppStoreState = if (!file.exists()) MiniAppStoreState()
        else runCatching { json.decodeFromString<MiniAppStoreState>(file.readText(Charsets.UTF_8)) }.getOrDefault(MiniAppStoreState())

    @Synchronized private fun save(change: (MiniAppStoreState) -> MiniAppStoreState) {
        val next = change(_state.value); if (next == _state.value) return
        rootDir.mkdirs(); val tmp = File(rootDir, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(next), Charsets.UTF_8)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        _state.value = next
    }

    fun sqlDbFile(appId: String): File = File(rootDir, "db/$appId/data.db")

    fun createApp(name: String, description: String, html: String, colorHex: Long = 0xFF2563EB): MiniAppRecord {
        val record = MiniAppRecord("ma-${UUID.randomUUID().toString().take(8)}", name.trim().ifBlank { "小应用" }, name.trim().take(1).ifBlank { "应" }, colorHex, description.trim(), 1, listOf(MiniAppVersion(1, "初始版本", html, System.currentTimeMillis())))
        save { it.copy(apps = listOf(record) + it.apps) }; return record
    }

    fun publishVersion(appId: String, html: String, note: String = "更新源码") {
        save { s -> s.copy(apps = s.apps.map { a -> if (a.id != appId) a else { val v = (a.versions.maxOfOrNull { it.version } ?: 0) + 1; a.copy(activeVersion = v, versions = (a.versions + MiniAppVersion(v, note, html, System.currentTimeMillis())).takeLast(15)) } }) }
    }

    fun rollbackVersion(appId: String, version: Int) = save { s -> s.copy(apps = s.apps.map { if (it.id == appId && it.versions.any { v -> v.version == version }) it.copy(activeVersion = version) else it }) }

    fun setKv(appId: String, key: String, value: String) = save { s -> s.copy(apps = s.apps.map { a -> if (a.id != appId) a else a.copy(kv = a.kv + (key to value), kvUndoStack = (a.kvUndoStack + MiniAppKvUndo(key, a.kv[key])).takeLast(20)) }) }
    fun deleteKv(appId: String, key: String) = save { s -> s.copy(apps = s.apps.map { a -> if (a.id != appId || key !in a.kv) a else a.copy(kv = a.kv - key, kvUndoStack = (a.kvUndoStack + MiniAppKvUndo(key, a.kv[key])).takeLast(20)) }) }
    fun undoLastKv(appId: String): Boolean {
        var undone = false
        save { s -> s.copy(apps = s.apps.map { a -> if (a.id != appId || a.kvUndoStack.isEmpty()) a else { undone = true; val last = a.kvUndoStack.last(); a.copy(kv = if (last.previousValue == null) a.kv - last.key else a.kv + (last.key to last.previousValue), kvUndoStack = a.kvUndoStack.dropLast(1)) } }) }
        return undone
    }
    fun appendLog(appId: String, line: String) = save { s -> s.copy(apps = s.apps.map { if (it.id == appId) it.copy(logs = (it.logs + line.take(300)).takeLast(80)) else it }) }
    fun addFeed(appId: String, kind: String, target: String) { val c = target.trim(); if (c.isEmpty()) return; save { s -> s.copy(apps = s.apps.map { if (it.id == appId) it.copy(feeds = it.feeds + MiniAppFeed("fd-${UUID.randomUUID().toString().take(6)}", kind, c)) else it }) } }
    fun recordFeedPayload(appId: String, feedId: String, payload: String) = save { s -> s.copy(apps = s.apps.map { a -> if (a.id != appId) a else a.copy(feeds = a.feeds.map { if (it.id == feedId) it.copy(lastSyncedAtMs = System.currentTimeMillis(), lastPayload = payload.take(1500)) else it }) }) }
    fun ingestNotification(packageName: String, title: String, text: String) {
        val payload = "[$packageName] $title: $text".trim()
        _state.value.apps.flatMap { a -> a.feeds.filter { it.kind == "notification" && (it.target == "*" || packageName.contains(it.target, ignoreCase = true)) }.map { a.id to it.id } }
            .forEach { (appId, feedId) -> recordFeedPayload(appId, feedId, payload); appendLog(appId, "通知推送：$payload") }
    }
    fun deleteApp(appId: String) = save { s -> s.copy(apps = s.apps.filterNot { it.id == appId }) }
    fun seedDemoApp(): MiniAppRecord = createApp("喝水打卡", "记录每日饮水杯数（演示小应用）",
        """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><style>body{font-family:sans-serif;padding:24px;text-align:center}button{padding:12px 24px;border-radius:999px;border:0;background:#0ea5e9;color:#fff;font-size:16px}</style></head><body><h2>今日喝水</h2><h1 id="c">0 杯</h1><button onclick="add()">+ 喝一杯</button><script>let n=parseInt((window.EtaMiniApp&&EtaMiniApp.getKv('cups'))||'0',10)||0;function r(){document.getElementById('c').textContent=n+' 杯';}function add(){n++;if(window.EtaMiniApp){EtaMiniApp.setKv('cups',String(n));EtaMiniApp.appendLog('喝水+1 -> '+n);}r();}r();</script></body></html>""", 0xFF0EA5E9)
}

object MiniAppWebpageFetcher {
    suspend fun fetch(urlStr: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 12_000; setRequestProperty("User-Agent", "Eta-MiniApp-Feed/1.0") }
            try { if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}"); conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().take(2000) } } finally { conn.disconnect() }
        }
    }
}

object MiniAppLlmGenerator {
    suspend fun generateHtml(name: String, prompt: String): String = withContext(Dispatchers.IO) {
        val baseConfig = RuntimeConfigRepository.currentRuntimeConfig() ?: return@withContext fallbackHtml(name, prompt)
        val sysPrompt = "你是移动端单文件 HTML 小应用生成器。只输出完整可运行的单文件 HTML，不要 Markdown 代码块。"
        val config = baseConfig.copy(systemPrompt = sysPrompt)
        val req = ProviderRequest(
            config = config,
            messages = listOf(AgentMessage.system(sysPrompt), AgentMessage.userText("应用名：$name\n需求：$prompt")),
            tools = emptyList(),
            sessionId = "eta-miniapp-gen",
            purpose = ProviderRequestPurpose.CHAT,
        )
        try {
            val raw = runInterruptible { ProviderClientFactory.getClient(config).complete(req, AgentRunController()) }.assistantMessage.textContent.trim().removePrefix("```html").removePrefix("```").removeSuffix("```").trim()
            if (raw.contains("<html", ignoreCase = true) || raw.contains("<body", ignoreCase = true)) raw else fallbackHtml(name, prompt)
        } catch (ce: CancellationException) { throw ce } catch (_: Throwable) { fallbackHtml(name, prompt) }
    }
    private fun fallbackHtml(name: String, prompt: String) = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"></head><body style="font-family:sans-serif;padding:20px"><h2>$name</h2><p>$prompt</p></body></html>"""
}

object MiniAppStoreRegistry {
    @Volatile private var store: MiniAppStore? = null
    fun get(context: Context): MiniAppStore = store ?: synchronized(this) { store ?: MiniAppStore(File(context.applicationContext.filesDir, "miniapps")).also { store = it } }
}
