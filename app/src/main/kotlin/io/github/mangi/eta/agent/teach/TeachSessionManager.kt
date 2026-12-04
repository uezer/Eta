package io.github.mangi.eta.agent.teach

import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.knowledge.AppKnowledgeStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal data class TeachUiState(
    val session: TeachSession? = null,
    val noticeMessage: String? = null,
)

/**
 * 教学式学习（B2）运行时状态管理器。
 * 无障碍服务仅在 [isRecording] 为 true 时转发主屏事件，平时零开销。
 */
internal object TeachSessionManager {
    private const val SESSION_DIR = "teach"
    private const val SESSION_FILE = "active_session.json"

    private val _state = MutableStateFlow(TeachUiState())
    val state: StateFlow<TeachUiState> = _state.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var restored = false

    fun isRecording(): Boolean = _state.value.session?.phase == TeachPhase.RECORDING

    fun isAccessibilityConnected(): Boolean = AgentAccessibilityService.isAvailable()

    /**
     * 恢复进程持久化中的未完成示范会话（对齐 Mika `TeachRecovery`：
     * 若上次进程退出时处于录制中，恢复为 PAUSED 避免静默采集）。
     */
    fun restore(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (restored) return
        synchronized(this) {
            if (restored) return
            restored = true
            if (_state.value.session != null) return
            val loaded = loadPersistedSession(app) ?: return
            val recovered = if (loaded.phase == TeachPhase.RECORDING) {
                loaded.copy(phase = TeachPhase.PAUSED, updatedAtMs = System.currentTimeMillis())
            } else {
                loaded
            }
            _state.value = TeachUiState(session = recovered, noticeMessage = null)
            if (recovered != loaded) {
                persistSession(app, recovered)
            }
        }
    }

    fun start(goal: String, context: Context? = null): String? {
        context?.applicationContext?.let { appContext = it }
        val trimmed = goal.trim()
        if (trimmed.isEmpty()) {
            _state.value = _state.value.copy(noticeMessage = "请先输入你想教 Eta 的目标。")
            return "need_goal"
        }
        if (!TeachTraceEngine.isGoalSafe(trimmed)) {
            _state.value = _state.value.copy(noticeMessage = "目标包含敏感词或超长，请修改后再开始示范。")
            return "secret_goal"
        }
        if (!isAccessibilityConnected()) {
            _state.value = _state.value.copy(noticeMessage = "无障碍服务尚未连接，请先在系统设置中开启 Eta 无障碍服务后再开始示范。")
            return "no_accessibility"
        }
        val session = TeachSession(
            id = UUID.randomUUID().toString().take(8),
            goal = trimmed,
            phase = TeachPhase.RECORDING,
            updatedAtMs = System.currentTimeMillis(),
        )
        _state.value = TeachUiState(session = session, noticeMessage = null)
        persistIfPossible(session)
        return null
    }

    fun pause() {
        val cur = _state.value.session ?: return
        if (cur.phase == TeachPhase.RECORDING) {
            val next = cur.copy(phase = TeachPhase.PAUSED, updatedAtMs = System.currentTimeMillis())
            _state.value = _state.value.copy(session = next, noticeMessage = null)
            persistIfPossible(next)
        }
    }

    fun resume(): String? {
        val cur = _state.value.session ?: return null
        if (cur.phase != TeachPhase.PAUSED) return null
        if (!isAccessibilityConnected()) {
            _state.value = _state.value.copy(noticeMessage = "无障碍服务尚未连接，请先在系统设置中开启 Eta 无障碍服务后再继续。")
            return "no_accessibility"
        }
        val next = cur.copy(phase = TeachPhase.RECORDING, updatedAtMs = System.currentTimeMillis())
        _state.value = _state.value.copy(session = next, noticeMessage = null)
        persistIfPossible(next)
        return null
    }

    fun finishAndDraft() {
        val cur = _state.value.session ?: return
        if (cur.steps.isEmpty()) {
            _state.value = _state.value.copy(noticeMessage = "还没有记录到操作步骤，请先去目标 App 示范一遍。")
            return
        }
        val draft = TeachTraceEngine.draftKnowledge(cur)
        val next = cur.copy(
            phase = TeachPhase.REVIEWING,
            draft = draft,
            updatedAtMs = System.currentTimeMillis(),
        )
        _state.value = TeachUiState(session = next, noticeMessage = null)
        persistIfPossible(next)
    }

    fun acceptDraft(context: Context, editedTitle: String, editedBody: String): Boolean {
        appContext = context.applicationContext
        val cur = _state.value.session ?: return false
        val draft = cur.draft ?: return false
        val finalDraft = draft.copy(
            displayTitle = editedTitle.trim().ifBlank { draft.displayTitle },
            markdownBody = editedBody.trim().ifBlank { draft.markdownBody },
        )
        AppKnowledgeStore.saveLearnedEntry(context, finalDraft.toKnowledgeEntry())
        val next = cur.copy(
            phase = TeachPhase.SAVED,
            draft = finalDraft,
            savedDisplayName = finalDraft.displayTitle,
            updatedAtMs = System.currentTimeMillis(),
        )
        _state.value = TeachUiState(session = next, noticeMessage = null)
        clearPersistedIfPossible()
        return true
    }

    fun removeStep(stepId: Int) {
        val cur = _state.value.session ?: return
        val next = TeachTraceEngine.removeStep(cur, stepId).copy(updatedAtMs = System.currentTimeMillis())
        _state.value = _state.value.copy(session = next, noticeMessage = null)
        persistIfPossible(next)
    }

    fun annotateStep(stepId: Int, note: String): Boolean {
        val cur = _state.value.session ?: return false
        val trimmed = note.trim()
        if (trimmed.isNotEmpty() && TeachTraceEngine.containsSensitive(trimmed)) {
            _state.value = _state.value.copy(noticeMessage = "备注包含疑似密码或验证码等敏感信息，已拒绝保存。")
            return false
        }
        val next = TeachTraceEngine.annotateStep(cur, stepId, trimmed).copy(updatedAtMs = System.currentTimeMillis())
        _state.value = _state.value.copy(session = next, noticeMessage = null)
        persistIfPossible(next)
        return true
    }

    fun clearNotice() {
        if (_state.value.noticeMessage != null) {
            _state.value = _state.value.copy(noticeMessage = null)
        }
    }

    fun discard() {
        _state.value = TeachUiState(session = null, noticeMessage = null)
        clearPersistedIfPossible()
    }

    fun onAccessibilityEvent(event: AccessibilityEvent, ownPackage: String) {
        val cur = _state.value.session ?: return
        if (!cur.phase.collects()) return
        val kind = when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> TeachEventKind.CLICK
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> TeachEventKind.LONG_CLICK
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> TeachEventKind.TEXT
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> TeachEventKind.SCROLL
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> TeachEventKind.WINDOW
            else -> return
        }
        val source = runCatching { event.source }.getOrNull()
        val displayId = resolveDisplayId(event, source)
        if (displayId != TeachTraceEngine.MAIN_DISPLAY_ID) return

        val observation = TeachObservation(
            atMs = System.currentTimeMillis(),
            kind = kind,
            packageName = event.packageName?.toString(),
            className = event.className?.toString(),
            title = event.text?.firstOrNull()?.toString(),
            text = source?.text?.toString() ?: event.text?.joinToString(" ")?.takeIf { it.isNotBlank() },
            description = event.contentDescription?.toString() ?: source?.contentDescription?.toString(),
            viewId = source?.viewIdResourceName,
            password = event.isPassword || (source?.isPassword == true),
            displayId = displayId,
        )
        val updated = TeachTraceEngine.reduce(cur, observation, ownPackage)
        if (updated !== cur) {
            _state.value = _state.value.copy(session = updated)
            if (updated.steps.size != cur.steps.size || updated.truncated != cur.truncated) {
                persistIfPossible(updated)
            }
        }
    }

    /** Debug 预览态一键加载（满足 R-002）。 */
    fun loadDebugDemo(phase: TeachPhase) {
        val now = System.currentTimeMillis()
        val demoSteps = listOf(
            TeachStep(1, now - 8_000, "com.xingin.xhs", "小红书首页", TeachKind.CLICK, "搜索", "search_bar"),
            TeachStep(2, now - 5_000, "com.xingin.xhs", "搜索页", TeachKind.TYPE, "输入咖啡店关键词", "search_input"),
            TeachStep(3, now - 2_000, "com.xingin.xhs", "搜索结果", TeachKind.CLICK, "最新排序", "filter_latest", note = "优先看最近一周笔记"),
        )
        val base = TeachSession(
            id = "demo",
            goal = "在小红书按最新排序查找附近咖啡馆",
            phase = phase,
            steps = demoSteps,
            updatedAtMs = now,
        )
        val finalSession = when (phase) {
            TeachPhase.REVIEWING -> base.copy(draft = TeachTraceEngine.draftKnowledge(base))
            TeachPhase.SAVED -> {
                val draft = TeachTraceEngine.draftKnowledge(base)
                base.copy(draft = draft, savedDisplayName = draft.displayTitle)
            }
            else -> base
        }
        _state.value = TeachUiState(session = finalSession, noticeMessage = null)
    }

    private fun resolveDisplayId(
        event: AccessibilityEvent,
        source: android.view.accessibility.AccessibilityNodeInfo?,
    ): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val eventDisplay = runCatching { event.displayId }.getOrNull()
            if (eventDisplay != null && eventDisplay != TeachTraceEngine.MAIN_DISPLAY_ID) {
                return eventDisplay
            }
            val windowDisplay = runCatching { source?.window?.displayId }.getOrNull()
            if (windowDisplay != null && windowDisplay != TeachTraceEngine.MAIN_DISPLAY_ID) {
                return windowDisplay
            }
        }
        return TeachTraceEngine.MAIN_DISPLAY_ID
    }

    private fun persistIfPossible(session: TeachSession) {
        if (session.id == "demo") return
        val ctx = appContext ?: return
        persistSession(ctx, session)
    }

    private fun clearPersistedIfPossible() {
        val ctx = appContext ?: return
        runCatching { sessionFile(ctx).delete() }
    }

    private fun sessionFile(context: Context): File =
        File(File(context.filesDir, SESSION_DIR), SESSION_FILE)

    private fun persistSession(context: Context, session: TeachSession) {
        runCatching {
            val file = sessionFile(context)
            file.parentFile?.mkdirs()
            val obj = JSONObject().apply {
                put("id", session.id)
                put("goal", session.goal)
                put("phase", session.phase.name)
                put("truncated", session.truncated)
                put("updatedAtMs", session.updatedAtMs)
                put("savedDisplayName", session.savedDisplayName ?: JSONObject.NULL)
                put(
                    "steps",
                    JSONArray().apply {
                        session.steps.forEach { step ->
                            put(
                                JSONObject().apply {
                                    put("id", step.id)
                                    put("atMs", step.atMs)
                                    put("packageName", step.packageName ?: JSONObject.NULL)
                                    put("window", step.window ?: JSONObject.NULL)
                                    put("kind", step.kind.name)
                                    put("nodeName", step.nodeName ?: JSONObject.NULL)
                                    put("viewId", step.viewId ?: JSONObject.NULL)
                                    put("sensitiveOmitted", step.sensitiveOmitted)
                                    put("note", step.note ?: JSONObject.NULL)
                                },
                            )
                        }
                    },
                )
                session.draft?.let { draft ->
                    put(
                        "draft",
                        JSONObject().apply {
                            put("slug", draft.slug)
                            put("displayTitle", draft.displayTitle)
                            put("description", draft.description)
                            put("targetPackage", draft.targetPackage ?: JSONObject.NULL)
                            put("markdownBody", draft.markdownBody)
                        },
                    )
                }
            }
            file.writeText(obj.toString(), Charsets.UTF_8)
        }
    }

    private fun loadPersistedSession(context: Context): TeachSession? = runCatching {
        val file = sessionFile(context)
        if (!file.isFile) return null
        val obj = JSONObject(file.readText(Charsets.UTF_8))
        val phase = TeachPhase.entries.firstOrNull { it.name == obj.optString("phase") } ?: return null
        if (phase == TeachPhase.IDLE || phase == TeachPhase.SAVED) return null
        val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
        val steps = buildList {
            for (i in 0 until stepsArr.length()) {
                val s = stepsArr.optJSONObject(i) ?: continue
                val kind = TeachKind.entries.firstOrNull { it.name == s.optString("kind") } ?: continue
                add(
                    TeachStep(
                        id = s.optInt("id", i + 1),
                        atMs = s.optLong("atMs", 0L),
                        packageName = s.optStringOrNull("packageName"),
                        window = s.optStringOrNull("window"),
                        kind = kind,
                        nodeName = s.optStringOrNull("nodeName"),
                        viewId = s.optStringOrNull("viewId"),
                        sensitiveOmitted = s.optBoolean("sensitiveOmitted", false),
                        note = s.optStringOrNull("note"),
                    ),
                )
            }
        }
        val draftObj = obj.optJSONObject("draft")
        val draft = draftObj?.let {
            TeachDraft(
                slug = it.optString("slug"),
                displayTitle = it.optString("displayTitle"),
                description = it.optString("description"),
                targetPackage = it.optStringOrNull("targetPackage"),
                markdownBody = it.optString("markdownBody"),
            )
        }
        TeachSession(
            id = obj.optString("id").ifBlank { UUID.randomUUID().toString().take(8) },
            goal = obj.optString("goal"),
            phase = phase,
            steps = steps,
            truncated = obj.optBoolean("truncated", false),
            draft = draft,
            updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
            savedDisplayName = obj.optStringOrNull("savedDisplayName"),
        )
    }.getOrNull()

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotEmpty() }
    }
}
