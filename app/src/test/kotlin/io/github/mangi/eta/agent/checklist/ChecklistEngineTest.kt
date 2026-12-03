package io.github.mangi.eta.agent.checklist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChecklistEngineTest {
    @Test
    fun computesExactLineDiffPreservingDuplicatesAndReorder() {
        val diff = ChecklistEngine.diff(
            before = "- 身份证\n- 充电宝\n- 洗漱包",
            after = "- 身份证\n- 充电宝\n- 雨伞\n- 充电宝",
        )
        assertEquals(listOf("- 雨伞", "- 充电宝"), diff.added)
        assertEquals(listOf("- 洗漱包"), diff.removed)
        assertFalse(diff.reordered)

        val reordered = ChecklistEngine.diff("- A\n- B", "- B\n- A")
        assertTrue(reordered.added.isEmpty())
        assertTrue(reordered.removed.isEmpty())
        assertTrue(reordered.reordered)
    }

    @Test
    fun retainsAtMostTenRevisionsAndBuildsMergePrompt() {
        var revisions = emptyList<ChecklistRevision>()
        for (i in 1..12) {
            revisions = ChecklistEngine.appendRevision(revisions, "清单", "条目 $i", i * 1000L)
        }
        assertEquals(10, revisions.size)
        assertEquals(12, revisions.first().version)
        assertEquals(3, revisions.last().version)

        val prompt = ChecklistEngine.buildMergeUpdatePrompt("打包清单", "- 身份证", "加上防晒霜")
        assertTrue(prompt.contains("打包清单"))
        assertTrue(prompt.contains("加上防晒霜"))
    }
}
