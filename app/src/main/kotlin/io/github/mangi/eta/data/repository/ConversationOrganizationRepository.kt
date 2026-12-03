package io.github.mangi.eta.data.repository

import android.content.Context
import io.github.mangi.eta.agent.conversation.ConversationOrgSummary
import io.github.mangi.eta.agent.conversation.ConversationOrganizationEngine
import io.github.mangi.eta.data.db.ConversationOrgEntity
import io.github.mangi.eta.data.db.EtaDatabase
import kotlinx.coroutines.flow.Flow

internal object ConversationOrganizationRepository {
    private const val PREF_FILE = "eta_conversation_org"
    private const val KEY_AUTO_ARCHIVE_DAYS = "auto_archive_days"

    fun observeAll(context: Context): Flow<List<ConversationOrgEntity>> =
        EtaDatabase.get(context).conversationOrgDao().observeAll()

    fun getAutoArchiveDays(context: Context): Int =
        context.applicationContext.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
            .getInt(KEY_AUTO_ARCHIVE_DAYS, 0)

    fun setAutoArchiveDays(context: Context, days: Int) {
        val safe = if (days in ConversationOrganizationEngine.AUTO_ARCHIVE_DAYS) days else 0
        context.applicationContext.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_AUTO_ARCHIVE_DAYS, safe)
            .apply()
    }

    suspend fun assignProject(context: Context, conversationId: String, projectName: String?) {
        val dao = EtaDatabase.get(context).conversationOrgDao()
        val existing = dao.find(conversationId)
        val clean = projectName?.trim()?.takeIf { it.isNotEmpty() }
        dao.upsert(
            (existing ?: ConversationOrgEntity(conversationId = conversationId)).copy(
                projectName = clean,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun archive(context: Context, conversationId: String, nowMs: Long = System.currentTimeMillis()) {
        val dao = EtaDatabase.get(context).conversationOrgDao()
        val existing = dao.find(conversationId)
        dao.upsert(
            (existing ?: ConversationOrgEntity(conversationId = conversationId)).copy(
                archivedAt = nowMs,
                updatedAt = nowMs,
            ),
        )
    }

    suspend fun restore(context: Context, conversationId: String, nowMs: Long = System.currentTimeMillis()) {
        val dao = EtaDatabase.get(context).conversationOrgDao()
        val existing = dao.find(conversationId)
        dao.upsert(
            (existing ?: ConversationOrgEntity(conversationId = conversationId)).copy(
                archivedAt = null,
                restoredAt = nowMs,
                updatedAt = nowMs,
            ),
        )
    }

    suspend fun runAutoArchive(
        context: Context,
        keepIds: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        val days = getAutoArchiveDays(context)
        if (days <= 0) return 0
        val db = EtaDatabase.get(context)
        val orgById = db.conversationOrgDao().all().associateBy { it.conversationId }
        val summaries = db.conversationDao().conversations().map { meta ->
            val org = orgById[meta.id]
            ConversationOrgSummary(
                id = meta.id,
                title = meta.title,
                updatedAtMs = meta.updatedAt,
                isPinned = meta.isPinned,
                projectName = org?.projectName,
                archivedAtMs = org?.archivedAt,
                restoredAtMs = org?.restoredAt,
            )
        }
        val toArchive = ConversationOrganizationEngine.autoArchiveCandidates(summaries, days, nowMs, keepIds)
        toArchive.forEach { id -> archive(context, id, nowMs) }
        return toArchive.size
    }
}
