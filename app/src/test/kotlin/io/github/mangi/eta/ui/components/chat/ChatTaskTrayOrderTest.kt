package io.github.mangi.eta.ui.components.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatTaskTrayOrderTest {
    @Test
    fun ordersNeedsYouFirstThenRunningThenQueuedByRecency() {
        val items = listOf(
            ChatTrayTaskItem("1", "c1", "排队任务", "等待席位", ChatTrayPriority.QUEUED, 5000L),
            ChatTrayTaskItem("2", "c2", "较早运行", "浏览页面", ChatTrayPriority.RUNNING, 3000L),
            ChatTrayTaskItem("3", "c3", "需人工处理", "请确认支付", ChatTrayPriority.NEEDS_YOU, 2000L),
            ChatTrayTaskItem("4", "c4", "最新运行", "提取价格", ChatTrayPriority.RUNNING, 6000L),
        )
        val sorted = ChatTaskTrayOrdering.sort(items)
        assertEquals(listOf("3", "4", "2", "1"), sorted.map { it.runId })
    }
}
