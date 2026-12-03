package io.github.mangi.eta.agent.teach

import android.content.Context
import android.view.accessibility.AccessibilityEvent
import io.github.mangi.eta.agent.knowledge.AppKnowledgeStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

internal data class TeachUiState(
    val session: TeachSession? = null,
    val noticeMessage: String? = null,
)

internal object TeachSessionManager {
    private val _state = MutableStateFlow(TeachUiState())
    val state: StateFlow<TeachUiState> = _state.asStateFlow()

    fun isRecording(): Boolean = _state.value.session?.phase == TeachPhase.RECORDING

    fun start(goal: String): String? {
        val trimmed = goal.trim()
        if (trimmed.isEmpty()) {
            _state.value = _state.value.copy(noticeMessage = "请先输入你想教 Eta 的目标。")
            return "need_goal"
        }
        if (!TeachTraceEngine.isGoalSafe(trimmed)) {
            _state.value = _state.value.copy(noticeMessage = "目标包含敏感词或超长，请修改后再开始示范。")
            return "secret_goal"
        }
        val session = TeachSession(
            id = UUID.randomUUID().toString().take(8),
            goal = trimmed,
            phase = TeachPhase.RECORDING,
            updatedAtMs = System.currentTimeMillis(),
        )
        _state.value = TeachUiState(session = session, noticeMessage = null)
        return null
    }

    fun pause() {
        val cur = _state.value.session ?: return
        if (cur.phase == TeachPhase.RECORDING) {
            _state.value = _state.value.copy(session = cur.copy(phase = TeachPhase.PAUSED))
        }
    }

    fun resume() {
        val cur = _state.value.session ?: return
        if (cur.phase == TeachPhase.PAUSED) {
            _state.value = _state.value.copy(session = cur.copy(phase = TeachPhase.RECORDING))
        }
    }

    fun finishAndDraft() {
        val cur = _state.value.session ?: return
        if (cur.steps.isEmpty()) {
            _state.value = _state.value.copy(noticeMessage = "还没有记录到操作步骤，请先去目标 App 示范一遍。")
            return
        }
        val draft = TeachTraceEngine.draftKnowledge(cur)
        _state.value = TeachUiState(
            session = cur.copy(phase = TeachPhase.REVIEWING, draft = draft, updatedAtMs = System.currentTimeMillis()),
            noticeMessage = null,
        )
    }

    fun acceptDraft(context: Context, editedTitle: String, editedBody: String): Boolean {
        val cur = _state.value.session ?: return false
        val draft = cur.draft ?: return false
        val finalDraft = draft.copy(
            displayTitle = editedTitle.trim().ifBlank { draft.displayTitle },
            markdownBody = editedBody.trim().ifBlank { draft.markdownBody },
        )
        AppKnowledgeStore.saveLearnedEntry(context, finalDraft.toKnowledgeEntry())
        _state.value = TeachUiState(
            session = cur.copy(
                phase = TeachPhase.SAVED,
                draft = finalDraft,
                savedDisplayName = finalDraft.displayTitle,
                updatedAtMs = System.currentTimeMillis(),
            ),
            noticeMessage = null,
        )
        return true
    }

    fun removeStep(stepId: Int) {
        val cur = _state.value.session ?: return
        _state.value = _state.value.copy(session = TeachTraceEngine.removeStep(cur, stepId))
    }

    fun annotateStep(stepId: Int, note: String) {
        val cur = _state.value.session ?: return
        _state.value = _state.value.copy(session = TeachTraceEngine.annotateStep(cur, stepId, note))
    }

    fun discard() {
        _state.value = TeachUiState(session = null, noticeMessage = null)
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
        val observation = TeachObservation(
            atMs = System.currentTimeMillis(),
            kind = kind,
            packageName = event.packageName?.toString(),
            className = event.className?.toString(),
            title = event.text.firstOrNull()?.toString(),
            text = source?.text?.toString() ?: event.text.joinToString(" ").takeIf { it.isNotBlank() },
            description = event.contentDescription?.toString() ?: source?.contentDescription?.toString(),
            viewId = source?.viewIdResourceName,
            password = event.isPassword || (source?.isPassword == true),
            displayId = TeachTraceEngine.MAIN_DISPLAY_ID,
        )
        val updated = TeachTraceEngine.reduce(cur, observation, ownPackage)
        if (updated !== cur) {
            _state.value = _state.value.copy(session = updated)
        }
    }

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
}
