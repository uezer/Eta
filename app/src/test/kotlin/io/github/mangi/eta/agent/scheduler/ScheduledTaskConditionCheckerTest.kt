package io.github.mangi.eta.agent.scheduler

import io.github.mangi.eta.data.model.ScheduledTaskConditionNotify
import io.github.mangi.eta.data.model.ScheduledTaskSchedule
import io.github.mangi.eta.data.model.ScheduledTaskTriggerKind
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduledTaskConditionCheckerTest {
    @Test
    fun parseExtractsMarkdownWrappedJsonAndNormalizesValue() {
        val raw = """
            ```json
            {"met": true, "value": "  ¥620   最低  ", "evidence": "航班降价至 620"}
            ```
        """.trimIndent()
        val parsed = ScheduledTaskConditionChecker.ConditionOutcome.parse(raw)
        assertTrue(parsed is ScheduledTaskConditionChecker.ConditionOutcome.Checked)
        val checked = parsed as ScheduledTaskConditionChecker.ConditionOutcome.Checked
        assertTrue(checked.met)
        assertEquals("¥620 最低", checked.value)
        assertEquals("航班降价至 620", checked.evidence)
    }

    @Test
    fun parseRejectsMissingMetBoolean() {
        val parsed = ScheduledTaskConditionChecker.ConditionOutcome.parse("""{"met":"yes"}""")
        assertTrue(parsed is ScheduledTaskConditionChecker.ConditionOutcome.Error)
    }

    @Test
    fun becomesMetDedupsRepeatedTrueAndRespectsCooldown() {
        val schedule = ScheduledTaskSchedule(
            kind = ScheduledTaskTriggerKind.CONDITION,
            intervalMinutes = 60,
            conditionGoal = "机票低于 650",
            conditionNotify = ScheduledTaskConditionNotify.BECOMES_MET,
            conditionCooldownMinutes = 1440,
        )
        val t0 = 1_700_000_000_000L
        val s0 = ScheduledTaskConditionChecker.ConditionMemoSnapshot()

        // First check: not met, seeds baseline
        val d1 = ScheduledTaskConditionChecker.afterCheck(
            schedule,
            s0,
            ScheduledTaskConditionChecker.ConditionOutcome.Checked(met = false, evidence = "¥720", value = "¥720"),
            nowMs = t0,
            slotMs = t0,
        )
        assertFalse(d1.fire)
        assertEquals(ScheduledTaskConditionChecker.REASON_NOT_MET, d1.reason)
        assertEquals("¥720", d1.nextSnapshot.baselineValue)

        // Second check: becomes met -> fires
        val t1 = t0 + 60 * 60_000L
        val d2 = ScheduledTaskConditionChecker.afterCheck(
            schedule,
            d1.nextSnapshot,
            ScheduledTaskConditionChecker.ConditionOutcome.Checked(met = true, evidence = "¥620", value = "¥620"),
            nowMs = t1,
            slotMs = t1,
        )
        assertTrue(d2.fire)
        assertNull(d2.reason)
        assertEquals("¥620", d2.nextSnapshot.baselineValue)
        assertEquals(t1, d2.nextSnapshot.lastFiredAtMs)

        // Third check: still met -> deduped as unchanged
        val t2 = t1 + 60 * 60_000L
        val d3 = ScheduledTaskConditionChecker.afterCheck(
            schedule,
            d2.nextSnapshot,
            ScheduledTaskConditionChecker.ConditionOutcome.Checked(met = true, evidence = "¥610", value = "¥610"),
            nowMs = t2,
            slotMs = t2,
        )
        assertFalse(d3.fire)
        assertEquals(ScheduledTaskConditionChecker.REASON_UNCHANGED, d3.reason)

        // Reset to not met, then met again within 24h cooldown -> blocked by cooldown
        val t3 = t2 + 60 * 60_000L
        val d4 = ScheduledTaskConditionChecker.afterCheck(
            schedule,
            d3.nextSnapshot,
            ScheduledTaskConditionChecker.ConditionOutcome.Checked(met = false, evidence = "¥700", value = "¥700"),
            nowMs = t3,
            slotMs = t3,
        )
        assertFalse(d4.fire)

        val t4 = t3 + 60 * 60_000L
        val d5 = ScheduledTaskConditionChecker.afterCheck(
            schedule,
            d4.nextSnapshot,
            ScheduledTaskConditionChecker.ConditionOutcome.Checked(met = true, evidence = "¥600", value = "¥600"),
            nowMs = t4,
            slotMs = t4,
        )
        assertFalse(d5.fire)
        assertEquals(ScheduledTaskConditionChecker.REASON_COOLDOWN, d5.reason)

        // After 24h cooldown -> fires again
        val t5 = t1 + 1440 * 60_000L + 60_000L
        val d6 = ScheduledTaskConditionChecker.afterCheck(
            schedule,
            d5.nextSnapshot,
            ScheduledTaskConditionChecker.ConditionOutcome.Checked(met = true, evidence = "¥590", value = "¥590"),
            nowMs = t5,
            slotMs = t5,
        )
        assertTrue(d6.fire)
    }

    @Test
    fun memoRoundTripPreservesSnapshot() {
        val snapshot = ScheduledTaskConditionChecker.ConditionMemoSnapshot(
            lastConditionMet = true,
            lastValue = "¥620",
            baselineValue = "¥620",
            baselineAtMs = 123456L,
            lastFiredAtMs = 123456L,
        )
        val encoded = ScheduledTaskConditionChecker.encodeMemo(snapshot)
        val decoded = ScheduledTaskConditionChecker.parseMemo(encoded)
        assertEquals(snapshot, decoded)

        val prompt = ScheduledTaskConditionChecker.buildConditionCheckPrompt("降价了", decoded, ZoneId.of("UTC"))
        assertTrue(prompt.contains("¥620"))
        assertNotNull(prompt)
    }
}
