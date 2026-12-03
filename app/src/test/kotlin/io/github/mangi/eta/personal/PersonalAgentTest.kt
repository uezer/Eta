package io.github.mangi.eta.personal

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PersonalAgentTest {
    @Test
    fun `delegate_task tool creates task and returns assistant reply`() = runBlocking {
        val store = InMemoryPersonalStore()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val started = mutableListOf<Pair<String, String>>()
        val actions = object : PersonalActions {
            override fun startTask(conversationId: String, goal: String) { started += conversationId to goal }
            override fun reviseTask(conversationId: String, instruction: String) = "ok"
            override fun cancelTask(conversationId: String) = "cancelled"
            override fun remember(text: String, quote: String) = "saved: $text"
            override fun readMemory() = ""
        }
        var turn = 0
        val llm = PersonalLlmClient { _, _, _, _ ->
            turn++
            if (turn == 1) {
                PersonalLlmReply("", listOf(PersonalToolCall("c1", "delegate_task", """{"title":"查天气","goal":"查询上海周末天气"}""")))
            } else {
                PersonalLlmReply("已经为你派发后台任务查询上海周末天气。")
            }
        }
        val coordinator = PersonalAgentCoordinator(store, scope, { llm }, actions)
        coordinator.send("帮我查一下上海周末天气")
        repeat(40) {
            if (!coordinator.busy.value && store.state.value.messages.size >= 2) return@repeat
            delay(50)
        }
        assertEquals(1, started.size)
        assertEquals(1, store.state.value.tasks.size)
        assertTrue(store.state.value.messages.last().text.contains("上海周末天气"))
        scope.cancel()
    }
}
