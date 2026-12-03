package io.github.mangi.eta.ui.screens.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserPagePromptBuilderTest {
    @Test
    fun buildsPagePromptAndFormatsCountdown() {
        assertTrue(BrowserPagePromptBuilder.isAskableUrl("https://example.com/article"))
        assertFalse(BrowserPagePromptBuilder.isAskableUrl("about:blank"))

        val prompt = BrowserPagePromptBuilder.buildPageAskPrompt(
            title = "Eta Release Notes",
            url = "https://example.com/notes",
            instruction = "请总结这一页的核心内容",
        )
        assertTrue(prompt.contains("请总结这一页的核心内容"))
        assertTrue(prompt.contains("Eta Release Notes"))
        assertTrue(prompt.contains("https://example.com/notes"))

        assertEquals("10:00", BrowserPagePromptBuilder.formatKeepAliveCountdown(600))
        assertEquals("01:05", BrowserPagePromptBuilder.formatKeepAliveCountdown(65))
        assertEquals("00:00", BrowserPagePromptBuilder.formatKeepAliveCountdown(-5))
    }
}
