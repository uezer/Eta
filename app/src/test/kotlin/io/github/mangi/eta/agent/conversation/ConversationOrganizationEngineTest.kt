package io.github.mangi.eta.agent.conversation

import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationOrganizationEngineTest {
    @Test
    fun selectsOnlyStaleUnpinnedUnrestoredConversationsForAutoArchive() {
        val dayMs = 24L * 60L * 60L * 1000L
        val now = 100L * dayMs
        val items = listOf(
            ConversationOrgSummary("stale", "旧对话", now - 40 * dayMs, isPinned = false, projectName = "工作"),
            ConversationOrgSummary("pinned", "置顶旧对话", now - 40 * dayMs, isPinned = true, projectName = "工作"),
            ConversationOrgSummary("restored", "刚恢复旧对话", now - 40 * dayMs, isPinned = false, restoredAtMs = now - 2 * dayMs),
            ConversationOrgSummary("fresh", "最近对话", now - 5 * dayMs, isPinned = false, projectName = "生活"),
            ConversationOrgSummary("active", "运行中旧对话", now - 40 * dayMs, isPinned = false),
        )
        val candidates = ConversationOrganizationEngine.autoArchiveCandidates(
            items = items,
            days = 30,
            nowMs = now,
            keepIds = setOf("active"),
        )
        assertEquals(listOf("stale"), candidates)
        assertEquals(listOf("工作", "生活"), ConversationOrganizationEngine.projectNames(items))
    }
}
