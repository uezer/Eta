package io.github.mangi.eta.agent.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunTimelineReportExporterTest {
    @Test
    fun exportsStructuredMarkdownAndJsonWithSources() {
        val demo = RunTimelineReportExporter.buildDemoReport()
        val md = RunTimelineReportExporter.exportMarkdown(demo)
        assertTrue(md.contains("# 任务执行报告"))
        assertTrue(md.contains("## 执行时间线"))
        assertTrue(md.contains("## 答案来源溯源"))
        assertTrue(md.contains("守卫拦截"))
        assertTrue(md.contains("人工接管"))

        val json = RunTimelineReportExporter.exportJson(demo)
        assertTrue(json.contains("demo-run-a11"))
        assertTrue(json.contains("com.taobao.taobao"))
        assertEquals("28.4s", RunTimelineReportExporter.formatDuration(28_400L))
    }
}
