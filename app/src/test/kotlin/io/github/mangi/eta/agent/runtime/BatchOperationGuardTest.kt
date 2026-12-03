package io.github.mangi.eta.agent.runtime

import io.github.mangi.eta.agent.model.provider.AgentModelClient
import kotlin.random.Random
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchOperationGuardTest {
    @Test
    fun pacesSameDomainProgressivelyWithoutAffectingOtherDomains() {
        var now = 10_000L
        val guard = BatchOperationGuard(
            enabled = true,
            random = Random(42),
            limits = BatchOperationGuard.Limits(
                firstGapMs = 1_000L..1_000L,
                perActionMs = 500L to 500L,
                maxGapMs = 5_000L,
            ),
            clockMs = { now },
        )

        val siteA = guard.targetFor("fetch_url", """{"url":"https://m.example.com/item/1"}""")!!
        val siteA2 = guard.targetFor("fetch_url", """{"url":"https://www.example.com/item/2"}""")!!
        val siteB = guard.targetFor("fetch_url", """{"url":"https://other.org/page"}""")!!

        assertEquals(siteA, siteA2)
        assertEquals(0L, guard.waitBefore(siteA, now))
        guard.noteDone(siteA, now)
        assertEquals(1_000L, guard.waitBefore(siteA, now))
        assertEquals(0L, guard.waitBefore(siteB, now))

        now += 400L
        assertEquals(600L, guard.waitBefore(siteA, now))

        now += 1_000L
        guard.noteDone(siteA, now)
        assertEquals(1_500L, guard.waitBefore(siteA, now))
    }

    @Test
    fun tripsCircuitOnRateLimitSignalAndIgnoresLongArticles() {
        assertNotNull(BatchOperationGuard.detectRateLimitOrRisk("""{"ok":false,"msg":"操作过于频繁，请稍后再试"}"""))
        assertNotNull(BatchOperationGuard.detectRateLimitOrRisk("""{"status":429,"error":"Too many requests"}"""))
        assertNotNull(BatchOperationGuard.detectRateLimitOrRisk("安全提示：当前访问存在风险，请稍后再试"))

        val longArticle = "这是一篇关于如何避免操作过于频繁触发风控的技术文章。".repeat(60)
        assertNull(BatchOperationGuard.detectRateLimitOrRisk(longArticle))

        val guard = BatchOperationGuard(
            enabled = true,
            limits = BatchOperationGuard.Limits(firstGapMs = 0L..0L, perActionMs = 0L to 0L, maxGapMs = 0L),
        )
        val controller = AgentRunController()
        val call = AgentModelClient.ToolCall(
            id = "c1",
            name = "fetch_url",
            argumentsJson = """{"url":"https://shop.example.com/list"}""",
        )
        val first = guard.execute(call, controller) {
            AgentModelClient.ToolResult("""{"ok":false,"error":"操作过于频繁"}""")
        }
        val firstJson = JSONObject(first.content)
        assertEquals("RATE_LIMIT_CIRCUIT_OPEN", firstJson.optString("code"))

        var executedSecond = false
        val second = guard.execute(call, controller) {
            executedSecond = true
            AgentModelClient.ToolResult("""{"ok":true}""")
        }
        assertTrue(!executedSecond)
        assertEquals("RATE_LIMIT_CIRCUIT_OPEN", JSONObject(second.content).optString("code"))
    }
}
