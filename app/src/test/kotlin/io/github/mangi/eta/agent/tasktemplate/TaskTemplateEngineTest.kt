package io.github.mangi.eta.agent.tasktemplate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskTemplateEngineTest {
    @Test
    fun extractsDeduplicatedOrderedPlaceholdersAndRenders() {
        val prompt = "帮我查 {{出发站}} 到 {{到达站}} 在 {{日期}} 的车次，顺便看看 {{到达站}} 天气。"
        assertEquals(listOf("出发站", "到达站", "日期"), TaskTemplateEngine.fields(prompt))
        assertTrue(TaskTemplateEngine.hasPlaceholders(prompt))
        val rendered = TaskTemplateEngine.render(
            prompt,
            mapOf("出发站" to "上海虹桥", "到达站" to "杭州东", "日期" to "明天"),
        )
        assertEquals("帮我查 上海虹桥 到 杭州东 在 明天 的车次，顺便看看 杭州东 天气。", rendered)
    }

    @Test
    fun rejectsMissingOrTooManyFields() {
        val prompt = "查 {{城市}} {{日期}}"
        assertNull(TaskTemplateEngine.render(prompt, mapOf("城市" to "北京")))
        val tooMany = (1..9).joinToString(" ") { "{{f$it}}" }
        assertNull(TaskTemplateEngine.render(tooMany, (1..9).associate { "f$it" to "v" }))
    }
}
