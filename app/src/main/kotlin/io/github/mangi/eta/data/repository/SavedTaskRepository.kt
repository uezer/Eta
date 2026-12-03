package io.github.mangi.eta.data.repository

import android.content.Context
import io.github.mangi.eta.agent.tasktemplate.TaskTemplateEngine
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.SavedTaskEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID

internal object SavedTaskRepository {
    fun observeAll(context: Context): Flow<List<SavedTaskEntity>> =
        EtaDatabase.get(context).savedTaskDao().observeAll()

    suspend fun save(context: Context, title: String, prompt: String, id: String? = null): SavedTaskEntity {
        val now = System.currentTimeMillis()
        val cleanTitle = title.trim().ifBlank { prompt.trim().take(24) }
        val cleanPrompt = prompt.trim()
        val entity = SavedTaskEntity(
            id = id ?: UUID.randomUUID().toString(),
            title = cleanTitle,
            prompt = cleanPrompt,
            usageCount = 0,
            createdAt = now,
            updatedAt = now,
        )
        EtaDatabase.get(context).savedTaskDao().upsert(entity)
        return entity
    }

    suspend fun markUsed(context: Context, id: String) {
        EtaDatabase.get(context).savedTaskDao().markUsed(id, System.currentTimeMillis())
    }

    suspend fun delete(context: Context, id: String) {
        EtaDatabase.get(context).savedTaskDao().deleteById(id)
    }

    suspend fun seedStarterTemplates(context: Context) {
        val dao = EtaDatabase.get(context).savedTaskDao()
        val existingTitles = dao.all().map { it.title }.toSet()
        val now = System.currentTimeMillis()
        TaskTemplateEngine.STARTER_TEMPLATES.forEachIndexed { idx, starter ->
            if (starter.title !in existingTitles) {
                dao.upsert(
                    SavedTaskEntity(
                        id = "starter-${idx + 1}",
                        title = starter.title,
                        prompt = starter.prompt,
                        createdAt = now - idx * 1000L,
                        updatedAt = now - idx * 1000L,
                    ),
                )
            }
        }
    }
}
