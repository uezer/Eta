package io.github.mangi.eta.agent.teach

import java.util.Locale

internal object TeachTraceEngine {
    const val MAIN_DISPLAY_ID = 0
    const val MAX_STEPS = 24
    private const val CLICK_DEDUP_MS = 400L
    private const val SCROLL_MERGE_MS = 1_000L
    private const val TYPE_MERGE_MS = 2_000L
    private const val WINDOW_MERGE_MS = 800L

    private val GENERIC_CLASSES = setOf(
        "FrameLayout", "LinearLayout", "RelativeLayout", "View", "ViewGroup", "DecorView", "PopupDecorView",
    )

    private val SENSITIVE_PATTERNS = listOf(
        Regex("\\b\\d{6}\\b"),
        Regex("(?i)(password|passwd|secret|token|api[_-]?key|验证码|密码|支付密码)"),
    )

    fun isGoalSafe(goal: String): Boolean {
        val trimmed = goal.trim()
        return trimmed.isNotEmpty() && trimmed.length <= 200 && !containsSensitive(trimmed)
    }

    fun containsSensitive(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return SENSITIVE_PATTERNS.any { it.containsMatchIn(text) }
    }

    fun reduce(session: TeachSession, event: TeachObservation, ownPackage: String): TeachSession {
        if (!session.phase.collects()) return session
        if (event.displayId != MAIN_DISPLAY_ID) return session
        val pkg = event.packageName?.trim()?.takeIf { it.isNotEmpty() } ?: return session
        if (pkg == ownPackage) return session

        val sensitive = event.password ||
            containsSensitive(event.text) ||
            containsSensitive(event.description)

        val kind = when (event.kind) {
            TeachEventKind.CLICK -> TeachKind.CLICK
            TeachEventKind.LONG_CLICK -> TeachKind.LONG_CLICK
            TeachEventKind.TEXT -> TeachKind.TYPE
            TeachEventKind.SCROLL -> TeachKind.SCROLL
            TeachEventKind.WINDOW -> TeachKind.WINDOW
        }

        val simpleClass = event.className?.substringAfterLast('.')?.takeUnless { it in GENERIC_CLASSES }
        val nodeName = if (sensitive) {
            null
        } else {
            listOfNotNull(event.description, event.text, event.title, simpleClass)
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
                ?.take(48)
        }
        val windowLabel = if (sensitive) null else event.title?.trim()?.takeIf { it.isNotEmpty() }?.take(48)
        val viewId = if (sensitive) null else event.viewId?.substringAfterLast('/')?.trim()?.takeIf { it.isNotEmpty() }

        val nextId = (session.steps.maxOfOrNull { it.id } ?: 0) + 1
        val step = TeachStep(
            id = nextId,
            atMs = event.atMs,
            packageName = pkg,
            window = windowLabel,
            kind = kind,
            nodeName = nodeName,
            viewId = viewId,
            sensitiveOmitted = sensitive,
        )

        val last = session.steps.lastOrNull()
        if (last != null && shouldMerge(last, step)) {
            val merged = last.copy(
                atMs = step.atMs,
                nodeName = last.nodeName ?: step.nodeName,
                viewId = last.viewId ?: step.viewId,
                window = last.window ?: step.window,
                sensitiveOmitted = last.sensitiveOmitted || step.sensitiveOmitted,
            )
            return session.copy(steps = session.steps.dropLast(1) + merged, updatedAtMs = event.atMs)
        }
        if (session.steps.size >= MAX_STEPS) {
            return session.copy(truncated = true, updatedAtMs = event.atMs)
        }
        return session.copy(steps = session.steps + step, updatedAtMs = event.atMs)
    }

    fun removeStep(session: TeachSession, stepId: Int): TeachSession =
        session.copy(steps = session.steps.filterNot { it.id == stepId })

    fun annotateStep(session: TeachSession, stepId: Int, note: String?): TeachSession {
        val cleaned = note?.trim()?.takeIf { it.isNotEmpty() && !containsSensitive(it) }
        return session.copy(
            steps = session.steps.map { step ->
                if (step.id == stepId) step.copy(note = cleaned) else step
            },
        )
    }

    fun draftKnowledge(session: TeachSession): TeachDraft {
        val primaryPackage = session.steps
            .mapNotNull { it.packageName }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
        val cleanGoal = session.goal.trim().ifBlank { "自定义操作流程" }
        val slug = buildSlug(primaryPackage, cleanGoal)
        val body = buildString {
            appendLine("## 目标")
            appendLine(cleanGoal)
            appendLine()
            appendLine("## 示范步骤")
            session.steps.forEachIndexed { index, step ->
                val target = when {
                    step.sensitiveOmitted -> "[敏感内容已脱敏]"
                    !step.nodeName.isNullOrBlank() -> "「${step.nodeName}」"
                    !step.viewId.isNullOrBlank() -> "控件(${step.viewId})"
                    !step.window.isNullOrBlank() -> "页面「${step.window}」"
                    else -> step.packageName.orEmpty()
                }
                append("${index + 1}. ${step.kind.zhLabel} $target")
                if (!step.note.isNullOrBlank()) {
                    append(" —— 备注：${step.note}")
                }
                appendLine()
            }
            if (session.truncated) {
                appendLine()
                appendLine("> 注：本次示范超过 $MAX_STEPS 步，已保留前 $MAX_STEPS 个关键动作。")
            }
            appendLine()
            appendLine("## 使用提示")
            appendLine("执行同类任务时优先参考上述页面路径与控件名称；若界面改版，以当前真实屏幕为准。")
        }.trim()

        return TeachDraft(
            slug = slug,
            displayTitle = cleanGoal.take(28),
            description = "用户示范学习（${session.steps.size} 步）",
            targetPackage = primaryPackage,
            markdownBody = body,
        )
    }

    private fun shouldMerge(last: TeachStep, next: TeachStep): Boolean {
        if (last.packageName != next.packageName || last.kind != next.kind) return false
        val delta = next.atMs - last.atMs
        if (delta < 0) return false
        return when (next.kind) {
            TeachKind.CLICK, TeachKind.LONG_CLICK ->
                delta <= CLICK_DEDUP_MS && last.nodeName == next.nodeName && last.viewId == next.viewId
            TeachKind.SCROLL -> delta <= SCROLL_MERGE_MS
            TeachKind.TYPE -> delta <= TYPE_MERGE_MS && last.viewId == next.viewId
            TeachKind.WINDOW -> delta <= WINDOW_MERGE_MS && last.window == next.window
        }
    }

    private fun buildSlug(pkg: String?, goal: String): String {
        val base = pkg?.substringAfterLast('.')?.lowercase(Locale.ROOT)
            ?.replace(Regex("[^a-z0-9-]"), "-")
            ?.trim('-')
            ?.takeIf { it.length >= 2 }
            ?: "teach"
        val hash = (goal.hashCode().toLong() and 0xffffffffL).toString(36).take(5)
        return "teach-$base-$hash"
    }
}
