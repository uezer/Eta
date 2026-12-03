package io.github.mangi.eta.agent.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRunControllerSteerTest {
    @Test
    fun withdrawBeforeConsumeRemovesItemAndPreventsDuplicateWithdraw() {
        val controller = AgentRunController()
        assertTrue(controller.steer(1, "先等等，换个方案"))
        assertTrue(controller.steer(2, "顺便查下天气"))
        assertTrue(controller.hasPendingSteering)

        assertEquals("先等等，换个方案", controller.withdrawSteer(1))
        assertNull(controller.withdrawSteer(1))

        val next = controller.pollSteeringEntry()
        assertEquals(2, next?.id)
        assertEquals("顺便查下天气", next?.text)
        assertFalse(controller.hasPendingSteering)
    }

    @Test
    fun withdrawAfterConsumeOrSealReturnsNull() {
        val controller = AgentRunController()
        assertTrue(controller.steer(1, "已读消息"))
        val consumed = controller.pollSteeringEntry()
        assertEquals(1, consumed?.id)
        assertNull(controller.withdrawSteer(1))

        assertNull(controller.pollSteeringEntryOrSeal())
        assertFalse(controller.steer(2, "已封口"))
    }

    @Test
    fun editSteerUpdatesPendingEntryInPlace() {
        val controller = AgentRunController()
        assertTrue(controller.steer(3, "原内容"))
        assertTrue(controller.editSteer(3, "修改后的内容"))
        assertFalse(controller.editSteer(99, "不存在"))
        assertEquals("修改后的内容", controller.pollSteeringMessage())
    }
}
