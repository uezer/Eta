package io.github.mangi.eta.agent.conversation

internal data class ConversationOrgSummary(
    val id: String,
    val title: String,
    val updatedAtMs: Long,
    val isPinned: Boolean,
    val projectName: String? = null,
    val archivedAtMs: Long? = null,
    val restoredAtMs: Long? = null,
)

internal object ConversationOrganizationEngine {
    val AUTO_ARCHIVE_DAYS: List<Int> = listOf(0, 7, 30, 90, 180)
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun cutoff(days: Int, nowMs: Long): Long = nowMs - days * DAY_MS

    fun autoArchiveCandidates(
        items: List<ConversationOrgSummary>,
        days: Int,
        nowMs: Long,
        keepIds: Set<String> = emptySet(),
    ): List<String> {
        if (days <= 0) return emptyList()
        val cut = cutoff(days, nowMs)
        return items.asSequence()
            .filter { it.archivedAtMs == null && !it.isPinned }
            .filter { it.updatedAtMs < cut }
            .filter { it.restoredAtMs == null || it.restoredAtMs < cut }
            .filter { it.id !in keepIds }
            .map { it.id }
            .toList()
    }

    fun projectNames(items: List<ConversationOrgSummary>): List<String> =
        items.asSequence()
            .filter { it.archivedAtMs == null }
            .mapNotNull { it.projectName?.trim()?.takeIf { n -> n.isNotEmpty() } }
            .distinct()
            .sorted()
            .toList()
}
