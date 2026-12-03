package io.github.mangi.eta.agent.teach

import io.github.mangi.eta.agent.knowledge.KnowledgeEntry
import io.github.mangi.eta.agent.knowledge.KnowledgeKind
import io.github.mangi.eta.agent.knowledge.KnowledgeSource

internal enum class TeachPhase {
    IDLE,
    RECORDING,
    PAUSED,
    REVIEWING,
    SAVED;

    fun collects(): Boolean = this == RECORDING
    fun isActive(): Boolean = this == RECORDING || this == PAUSED
}

internal enum class TeachEventKind { CLICK, LONG_CLICK, TEXT, SCROLL, WINDOW }

internal enum class TeachKind(val zhLabel: String) {
    CLICK("点击"),
    LONG_CLICK("长按"),
    TYPE("输入"),
    SCROLL("滑动"),
    WINDOW("切换页面"),
}

internal data class TeachObservation(
    val atMs: Long,
    val kind: TeachEventKind,
    val packageName: String?,
    val className: String?,
    val title: String?,
    val text: String?,
    val description: String?,
    val viewId: String?,
    val password: Boolean = false,
    val displayId: Int = 0,
)

internal data class TeachStep(
    val id: Int,
    val atMs: Long,
    val packageName: String?,
    val window: String?,
    val kind: TeachKind,
    val nodeName: String?,
    val viewId: String?,
    val sensitiveOmitted: Boolean = false,
    val note: String? = null,
)

internal data class TeachDraft(
    val slug: String,
    val displayTitle: String,
    val description: String,
    val targetPackage: String?,
    val markdownBody: String,
) {
    fun toKnowledgeEntry(): KnowledgeEntry = KnowledgeEntry(
        kind = KnowledgeKind.APP,
        name = slug,
        display = displayTitle,
        description = description,
        packages = listOfNotNull(targetPackage?.takeIf { it.isNotBlank() }),
        aliases = listOf(displayTitle),
        body = markdownBody,
        source = KnowledgeSource.LEARNED,
    )
}

internal data class TeachSession(
    val id: String,
    val goal: String,
    val phase: TeachPhase,
    val steps: List<TeachStep> = emptyList(),
    val truncated: Boolean = false,
    val draft: TeachDraft? = null,
    val updatedAtMs: Long = 0L,
    val savedDisplayName: String? = null,
)
