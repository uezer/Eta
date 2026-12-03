package io.github.mangi.eta.ui.screens.browser

import java.util.Locale

/**
 * H7 内置浏览器页内「问助手」提示词与后台保活倒计时格式化工具。
 */
internal object BrowserPagePromptBuilder {
    const val DEFAULT_KEEP_ALIVE_SECONDS = 10 * 60

    fun isAskableUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        return trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
    }

    fun buildPageAskPrompt(
        title: String,
        url: String,
        instruction: String,
    ): String {
        val cleanTitle = title.trim().ifBlank { url.trim() }
        val cleanUrl = url.trim()
        val cleanInstruction = instruction.trim()
        return buildString {
            append(cleanInstruction)
            append("\n\n当前网页：")
            append(cleanTitle)
            if (cleanUrl.isNotBlank() && cleanUrl != cleanTitle) {
                append("\n")
                append(cleanUrl)
            }
        }
    }

    fun formatKeepAliveCountdown(remainingSeconds: Int): String {
        val clamped = remainingSeconds.coerceAtLeast(0)
        val minutes = clamped / 60
        val seconds = clamped % 60
        return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}
