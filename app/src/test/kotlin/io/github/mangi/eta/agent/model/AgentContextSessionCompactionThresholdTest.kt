package io.github.mangi.eta.agent.model

import io.github.mangi.eta.agent.model.provider.AgentModelClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentContextSessionCompactionThresholdTest {
    @Test
    fun absoluteCompactionTriggerOverridesContextWindowRatio() {
        val config = AgentModelClient.ModelConfig(
            baseUrl = "https://example.com",
            apiKey = "test-key",
            model = "gpt-test",
            contextWindow = 100_000,
            compactionTriggerTokens = 40_000,
            systemPrompt = "system",
        )
        assertEquals(40_000, config.resolvedCompactionTriggerTokens())
    }

    @Test
    fun fallsBackToRatioWhenAbsoluteTriggerUnset() {
        val config = AgentModelClient.ModelConfig(
            baseUrl = "https://example.com",
            apiKey = "test-key",
            model = "gpt-test",
            contextWindow = 100_000,
            compactionTriggerTokens = null,
            systemPrompt = "system",
        )
        assertEquals(85_000, config.resolvedCompactionTriggerTokens())
    }

    @Test
    fun absoluteTriggerWorksEvenWithoutKnownContextWindow() {
        val config = AgentModelClient.ModelConfig(
            baseUrl = "https://example.com",
            apiKey = "test-key",
            model = "gpt-test",
            contextWindow = null,
            compactionTriggerTokens = 32_000,
            systemPrompt = "system",
        )
        assertEquals(32_000, config.resolvedCompactionTriggerTokens())

        val unsetBoth = config.copy(compactionTriggerTokens = null)
        assertNull(unsetBoth.resolvedCompactionTriggerTokens())
    }
}
