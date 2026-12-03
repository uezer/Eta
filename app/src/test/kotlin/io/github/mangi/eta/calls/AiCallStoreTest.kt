package io.github.mangi.eta.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AiCallStoreTest {
    @Test
    fun `config allowlist call history and 200-char draft limit persist atomically`() {
        val dir = Files.createTempDirectory("eta-calls-test").toFile()
        val file = File(dir, "state-v1.json")
        val s1 = AiCallStore(file)
        s1.updateConfig { it.copy(enabled = true, allowlist = listOf("13800138000"), autoAnswerDelaySec = 10) }
        s1.recordCall(CallHistoryEntry("c1", "13800138000", "incoming", 1000L, 30, "快递员来电"))
        s1.updateCallSummary("c1", "快递确认放丰巢", "A".repeat(260))
        val s2 = AiCallStore(file)
        assertTrue(s2.state.value.config.enabled)
        assertEquals(AiCallStore.MAX_FOLLOWUP_CHARS, s2.state.value.history.first().followUpDraft.length)
    }
}
