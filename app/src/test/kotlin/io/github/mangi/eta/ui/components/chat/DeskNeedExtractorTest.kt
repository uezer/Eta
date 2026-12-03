package io.github.mangi.eta.ui.components.chat

import io.github.mangi.eta.personal.PersonalTask
import org.junit.Assert.assertEquals
import org.junit.Test

class DeskNeedExtractorTest {
    @Test
    fun `extracts bracketed and numbered options and classifies tasks`() {
        assertEquals(listOf("生椰拿铁", "美式"), DeskNeedExtractor.extractOptions("请选择 [生椰拿铁|美式]"))
        val tasks = listOf(
            PersonalTask("1", "c1", "点咖啡", "g", "s", 1L, "needs_you", "选哪杯 [拿铁|美式]"),
            PersonalTask("2", "c2", "付款", "g", "s", 2L, "needs_you", "请确认支付 50 元"),
            PersonalTask("3", "c3", "登录", "g", "s", 3L, "needs_you", "需要你输入图形验证码接管"),
            PersonalTask("4", "c4", "回复", "g", "s", 4L, "needs_you", "对方问你几点到"),
        )
        val items = DeskNeedExtractor.fromPersonalTasks(tasks)
        assertEquals(listOf(DeskNeedKind.CHOOSE, DeskNeedKind.CONFIRM, DeskNeedKind.TAKEOVER, DeskNeedKind.ANSWER), items.map { it.kind })
    }
}
