package io.github.mangi.eta.data.repository

import android.content.Context
import io.github.mangi.eta.agent.workflow.WorkflowEngine
import io.github.mangi.eta.agent.workflow.WorkflowPhase
import io.github.mangi.eta.agent.workflow.WorkflowStepDef
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.WorkflowRunEntity
import io.github.mangi.eta.data.db.WorkflowTemplateEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID

internal object WorkflowRepository {
    fun observeTemplates(context: Context): Flow<List<WorkflowTemplateEntity>> =
        EtaDatabase.get(context).workflowDao().observeTemplates()

    fun observeRuns(context: Context): Flow<List<WorkflowRunEntity>> =
        EtaDatabase.get(context).workflowDao().observeRuns()

    suspend fun saveTemplate(
        context: Context,
        title: String,
        steps: List<WorkflowStepDef>,
        id: String? = null,
    ): WorkflowTemplateEntity {
        val dao = EtaDatabase.get(context).workflowDao()
        val targetId = id ?: UUID.randomUUID().toString()
        val existing = dao.findTemplate(targetId)
        val entity = WorkflowTemplateEntity(
            id = targetId,
            revision = (existing?.revision ?: 0) + 1,
            title = title.trim(),
            stepsJson = WorkflowEngine.encodeSteps(steps),
            updatedAt = System.currentTimeMillis(),
        )
        dao.upsertTemplate(entity)
        return entity
    }

    suspend fun deleteTemplate(context: Context, id: String) {
        EtaDatabase.get(context).workflowDao().deleteTemplate(id)
    }

    suspend fun startRun(context: Context, template: WorkflowTemplateEntity, input: String): WorkflowRunEntity {
        val steps = WorkflowEngine.decodeSteps(template.stepsJson)
        val now = System.currentTimeMillis()
        val run = WorkflowRunEntity(
            id = UUID.randomUUID().toString(),
            templateId = template.id,
            templateTitle = template.title,
            input = input.trim(),
            phase = WorkflowPhase.ACTIVE.name,
            currentStepIndex = 0,
            stateJson = WorkflowEngine.encodeState(WorkflowEngine.initialRunState(steps)),
            createdAt = now,
            updatedAt = now,
        )
        EtaDatabase.get(context).workflowDao().upsertRun(run)
        return run
    }

    suspend fun advanceStepDone(context: Context, runId: String, summary: String) {
        val dao = EtaDatabase.get(context).workflowDao()
        val run = dao.findRun(runId) ?: return
        val template = dao.findTemplate(run.templateId)
        val defs = template?.let { WorkflowEngine.decodeSteps(it.stepsJson) }.orEmpty()
        val state = WorkflowEngine.decodeState(run.stateJson)
        val idx = run.currentStepIndex.coerceIn(0, (state.steps.size - 1).coerceAtLeast(0))
        val pauseAfter = defs.getOrNull(idx)?.pauseAfter == true
        val (nextState, nextPhase) = WorkflowEngine.markStepDone(state, idx, summary, pauseAfter)
        val nextIndex = if (nextPhase == WorkflowPhase.COMPLETED) idx else (idx + 1).coerceAtMost((nextState.steps.size - 1).coerceAtLeast(0))
        dao.upsertRun(
            run.copy(
                phase = nextPhase.name,
                currentStepIndex = nextIndex,
                stateJson = WorkflowEngine.encodeState(nextState),
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun flagReview(context: Context, runId: String, problem: String) {
        val dao = EtaDatabase.get(context).workflowDao()
        val run = dao.findRun(runId) ?: return
        val state = WorkflowEngine.decodeState(run.stateJson)
        val idx = run.currentStepIndex.coerceIn(0, (state.steps.size - 1).coerceAtLeast(0))
        val (nextState, nextPhase) = WorkflowEngine.markStepReview(state, idx, problem)
        dao.upsertRun(
            run.copy(
                phase = nextPhase.name,
                stateJson = WorkflowEngine.encodeState(nextState),
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun seedDemoWorkflow(context: Context) {
        val steps = listOf(
            WorkflowStepDef(id = "s1", title = "搜集候选信息", instruction = "在小红书与点评搜索目标城市高评分推荐，整理 5 家候选。", pauseAfter = false),
            WorkflowStepDef(id = "s2", title = "核对营业时间与预约", instruction = "确认候选商家的营业时间、是否需要预约与人均价格。", pauseAfter = true),
            WorkflowStepDef(id = "s3", title = "生成最终行程清单", instruction = "按顺路路线输出最终推荐清单与避坑建议。", pauseAfter = false),
        )
        val template = saveTemplate(context, "周末探店多步调研", steps, id = "demo-workflow-1")
        val run = startRun(context, template, "杭州西湖附近安静咖啡馆")
        advanceStepDone(context, run.id, "已收集 5 家候选咖啡馆与评价要点")
        flagReview(context, run.id, "其中 1 家商家页面需人工确认周末预约规则")
    }
}
