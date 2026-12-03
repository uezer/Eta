package io.github.mangi.eta.data.repository

import android.content.Context
import io.github.mangi.eta.agent.checklist.ChecklistEngine
import io.github.mangi.eta.agent.checklist.ChecklistRevision
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.SavedChecklistEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID

internal object SavedChecklistRepository {
    fun observeAll(context: Context): Flow<List<SavedChecklistEntity>> =
        EtaDatabase.get(context).savedChecklistDao().observeAll()

    suspend fun saveRevision(
        context: Context,
        title: String,
        body: String,
        id: String? = null,
    ): SavedChecklistEntity {
        val dao = EtaDatabase.get(context).savedChecklistDao()
        val now = System.currentTimeMillis()
        val targetId = id ?: UUID.randomUUID().toString()
        val existing = dao.findById(targetId)
        val oldRevisions = existing?.let { ChecklistEngine.decodeRevisions(it.revisionsJson) }.orEmpty()
        val nextRevisions = ChecklistEngine.appendRevision(oldRevisions, title, body, now)
        val latest = nextRevisions.first()
        val entity = SavedChecklistEntity(
            id = targetId,
            title = latest.title,
            body = latest.body,
            version = latest.version,
            revisionsJson = ChecklistEngine.encodeRevisions(nextRevisions),
            updatedAt = now,
        )
        dao.upsert(entity)
        return entity
    }

    suspend fun delete(context: Context, id: String) {
        EtaDatabase.get(context).savedChecklistDao().deleteById(id)
    }

    suspend fun seedDemoChecklist(context: Context) {
        val now = System.currentTimeMillis()
        val r1 = ChecklistRevision(
            version = 1,
            title = "周末短途出行打包清单",
            body = "- 身份证与充电宝\n- 换洗衣物 2 套\n- 洗漱包",
            savedAtMs = now - 86_400_000L,
        )
        val r2 = ChecklistRevision(
            version = 2,
            title = "周末短途出行打包清单",
            body = "- 身份证与充电宝\n- 换洗衣物 2 套\n- 雨伞与薄外套\n- 耳机与数据线",
            savedAtMs = now,
        )
        EtaDatabase.get(context).savedChecklistDao().upsert(
            SavedChecklistEntity(
                id = "demo-trip-checklist",
                title = r2.title,
                body = r2.body,
                version = r2.version,
                revisionsJson = ChecklistEngine.encodeRevisions(listOf(r2, r1)),
                updatedAt = now,
            ),
        )
    }
}
