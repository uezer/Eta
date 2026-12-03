package io.github.mangi.eta.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "saved_tasks")
internal data class SavedTaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val prompt: String,
    @ColumnInfo(name = "usage_count", defaultValue = "0") val usageCount: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Dao
internal interface SavedTaskDao {
    @Query("SELECT * FROM saved_tasks ORDER BY updated_at DESC")
    fun observeAll(): Flow<List<SavedTaskEntity>>

    @Query("SELECT * FROM saved_tasks ORDER BY updated_at DESC")
    suspend fun all(): List<SavedTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SavedTaskEntity)

    @Query("UPDATE saved_tasks SET usage_count = usage_count + 1, updated_at = :nowMs WHERE id = :id")
    suspend fun markUsed(id: String, nowMs: Long)

    @Query("DELETE FROM saved_tasks WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Entity(tableName = "saved_checklists")
internal data class SavedChecklistEntity(
    @PrimaryKey val id: String,
    val title: String,
    val body: String,
    val version: Int,
    @ColumnInfo(name = "revisions_json") val revisionsJson: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Dao
internal interface SavedChecklistDao {
    @Query("SELECT * FROM saved_checklists ORDER BY updated_at DESC")
    fun observeAll(): Flow<List<SavedChecklistEntity>>

    @Query("SELECT * FROM saved_checklists WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): SavedChecklistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SavedChecklistEntity)

    @Query("DELETE FROM saved_checklists WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Entity(tableName = "workflow_templates")
internal data class WorkflowTemplateEntity(
    @PrimaryKey val id: String,
    val revision: Int,
    val title: String,
    @ColumnInfo(name = "steps_json") val stepsJson: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "workflow_runs")
internal data class WorkflowRunEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "template_id") val templateId: String,
    @ColumnInfo(name = "template_title") val templateTitle: String,
    val input: String,
    val phase: String,
    @ColumnInfo(name = "current_step_index") val currentStepIndex: Int,
    @ColumnInfo(name = "state_json") val stateJson: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Dao
internal interface WorkflowDao {
    @Query("SELECT * FROM workflow_templates ORDER BY updated_at DESC")
    fun observeTemplates(): Flow<List<WorkflowTemplateEntity>>

    @Query("SELECT * FROM workflow_templates WHERE id = :id LIMIT 1")
    suspend fun findTemplate(id: String): WorkflowTemplateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTemplate(entity: WorkflowTemplateEntity)

    @Query("DELETE FROM workflow_templates WHERE id = :id")
    suspend fun deleteTemplate(id: String)

    @Query("SELECT * FROM workflow_runs ORDER BY updated_at DESC LIMIT 30")
    fun observeRuns(): Flow<List<WorkflowRunEntity>>

    @Query("SELECT * FROM workflow_runs WHERE id = :id LIMIT 1")
    suspend fun findRun(id: String): WorkflowRunEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRun(entity: WorkflowRunEntity)

    @Query("DELETE FROM workflow_runs WHERE id = :id")
    suspend fun deleteRun(id: String)
}

@Entity(tableName = "conversation_org")
internal data class ConversationOrgEntity(
    @PrimaryKey @ColumnInfo(name = "conversation_id") val conversationId: String,
    @ColumnInfo(name = "project_name") val projectName: String? = null,
    @ColumnInfo(name = "archived_at") val archivedAt: Long? = null,
    @ColumnInfo(name = "restored_at") val restoredAt: Long? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long = 0L,
)

@Dao
internal interface ConversationOrgDao {
    @Query("SELECT * FROM conversation_org")
    fun observeAll(): Flow<List<ConversationOrgEntity>>

    @Query("SELECT * FROM conversation_org")
    suspend fun all(): List<ConversationOrgEntity>

    @Query("SELECT * FROM conversation_org WHERE conversation_id = :conversationId LIMIT 1")
    suspend fun find(conversationId: String): ConversationOrgEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ConversationOrgEntity)

    @Query("DELETE FROM conversation_org WHERE conversation_id = :conversationId")
    suspend fun delete(conversationId: String)
}
