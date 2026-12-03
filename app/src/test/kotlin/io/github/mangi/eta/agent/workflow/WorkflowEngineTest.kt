package io.github.mangi.eta.agent.workflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowEngineTest {
    @Test
    fun validatesStepBoundsAndTransitionsThroughPauseReviewAndComplete() {
        val singleStep = listOf(WorkflowStepDef(title = "A", instruction = "Do A"))
        assertNotNull(WorkflowEngine.validateTemplate("Bad", singleStep))

        val steps = listOf(
            WorkflowStepDef(id = "1", title = "搜集", instruction = "搜索评价", pauseAfter = true),
            WorkflowStepDef(id = "2", title = "汇总", instruction = "输出结论", pauseAfter = false),
        )
        assertNull(WorkflowEngine.validateTemplate("调研", steps))

        val init = WorkflowEngine.initialRunState(steps)
        val (after1, phase1) = WorkflowEngine.markStepDone(init, 0, "收集了 5 家", pauseAfter = true)
        assertEquals(WorkflowPhase.PAUSED, phase1)
        assertTrue(after1.steps[0].done)

        val (reviewed, reviewPhase) = WorkflowEngine.markStepReview(after1, 1, "需要人工确认价格")
        assertEquals(WorkflowPhase.REVIEW, reviewPhase)
        assertTrue(reviewed.steps[1].needsReview)

        val (completed, finalPhase) = WorkflowEngine.markStepDone(reviewed, 1, "全部完成", pauseAfter = false)
        assertEquals(WorkflowPhase.COMPLETED, finalPhase)
        assertTrue(completed.steps.all { it.done })

        val prompt = WorkflowEngine.buildStepPrompt("调研", 1, 2, steps[1], "西湖咖啡", "收集了 5 家")
        assertTrue(prompt.contains("第 2/2 步"))
        assertTrue(prompt.contains("收集了 5 家"))
    }
}
