package io.github.mangi.eta.agent.workflow

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
internal data class WorkflowStepDef(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val instruction: String,
    val pauseAfter: Boolean = false,
)

@Serializable
internal enum class WorkflowPhase(val zhLabel: String) {
    ACTIVE("进行中"),
    PAUSED("已暂停"),
    REVIEW("待人工复核"),
    COMPLETED("已完成"),
}

@Serializable
internal data class WorkflowStepState(
    val stepId: String,
    val title: String,
    val done: Boolean = false,
    val needsReview: Boolean = false,
    val outputSummary: String = "",
    val problem: String = "",
)

@Serializable
internal data class WorkflowRunState(
    val steps: List<WorkflowStepState> = emptyList(),
)

internal object WorkflowEngine {
    const val MIN_STEPS = 2
    const val MAX_STEPS = 8
    private val json = Json { ignoreUnknownKeys = true }

    fun validateTemplate(title: String, steps: List<WorkflowStepDef>): String? {
        if (title.trim().isEmpty()) return "模板标题不能为空"
        if (steps.size !in MIN_STEPS..MAX_STEPS) return "步骤数需在 $MIN_STEPS 到 $MAX_STEPS 之间"
        if (steps.any { it.title.trim().isEmpty() || it.instruction.trim().isEmpty() }) {
            return "每一步的标题与指令都不能为空"
        }
        return null
    }

    fun encodeSteps(steps: List<WorkflowStepDef>): String = json.encodeToString(steps)
    fun decodeSteps(raw: String): List<WorkflowStepDef> =
        runCatching { json.decodeFromString<List<WorkflowStepDef>>(raw) }.getOrDefault(emptyList())

    fun encodeState(state: WorkflowRunState): String = json.encodeToString(state)
    fun decodeState(raw: String): WorkflowRunState =
        runCatching { json.decodeFromString<WorkflowRunState>(raw) }.getOrDefault(WorkflowRunState())

    fun initialRunState(steps: List<WorkflowStepDef>): WorkflowRunState =
        WorkflowRunState(steps = steps.map { WorkflowStepState(stepId = it.id, title = it.title) })

    fun buildStepPrompt(
        templateTitle: String,
        stepIndex: Int,
        totalSteps: Int,
        step: WorkflowStepDef,
        userInput: String,
        previousSummary: String?,
    ): String = buildString {
        appendLine("【多步任务】$templateTitle（第 ${stepIndex + 1}/$totalSteps 步：${step.title}）")
        if (userInput.isNotBlank()) {
            appendLine("【任务输入】$userInput")
        }
        if (!previousSummary.isNullOrBlank()) {
            appendLine("【上一步结果】$previousSummary")
        }
        appendLine("【本步指令】")
        append(step.instruction.trim())
    }

    fun markStepDone(
        state: WorkflowRunState,
        stepIndex: Int,
        summary: String,
        pauseAfter: Boolean,
    ): Pair<WorkflowRunState, WorkflowPhase> {
        val nextSteps = state.steps.mapIndexed { idx, item ->
            if (idx == stepIndex) item.copy(done = true, needsReview = false, outputSummary = summary.trim(), problem = "")
            else item
        }
        val allDone = nextSteps.all { it.done }
        val nextPhase = when {
            allDone -> WorkflowPhase.COMPLETED
            pauseAfter -> WorkflowPhase.PAUSED
            else -> WorkflowPhase.ACTIVE
        }
        return WorkflowRunState(nextSteps) to nextPhase
    }

    fun markStepReview(
        state: WorkflowRunState,
        stepIndex: Int,
        problem: String,
    ): Pair<WorkflowRunState, WorkflowPhase> {
        val nextSteps = state.steps.mapIndexed { idx, item ->
            if (idx == stepIndex) item.copy(done = false, needsReview = true, problem = problem.trim())
            else item
        }
        return WorkflowRunState(nextSteps) to WorkflowPhase.REVIEW
    }
}
