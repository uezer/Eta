package io.github.mangi.eta.agent.model.provider

import io.github.mangi.eta.agent.model.provider.openai.ResponsesRequestBuilder
import io.github.mangi.eta.data.model.ModelServiceTier
import io.github.mangi.eta.data.model.ProviderSourceTypes
import io.github.mangi.eta.data.model.ProviderTypes
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ProviderServiceTierTest {
    @Test
    fun parsesWireAndRequestValues() {
        assertEquals(ModelServiceTier.DEFAULT, ModelServiceTier.fromWireValue(null))
        assertEquals(ModelServiceTier.FAST, ModelServiceTier.fromWireValue("fast"))
        assertEquals(ModelServiceTier.FAST, ModelServiceTier.fromWireValue("priority"))
        assertEquals(ModelServiceTier.ULTRAFAST, ModelServiceTier.fromWireValue("ultrafast"))
    }

    @Test
    fun responsesRequestIncludesServiceTierOnlyWhenNonDefault() {
        val base = AgentModelClient.ModelConfig(
            providerType = ProviderTypes.OPENAI_COMPATIBLE,
            providerSourceType = ProviderSourceTypes.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            apiKey = "test-key",
            model = "gpt-5",
            systemPrompt = "sys",
            serviceTier = ModelServiceTier.DEFAULT,
        )
        val defaultReq = ResponsesRequestBuilder.build(base, JSONArray(), JSONArray())
        assertFalse(defaultReq.has("service_tier"))

        val fastReq = ResponsesRequestBuilder.build(
            base.copy(serviceTier = ModelServiceTier.FAST),
            JSONArray(),
            JSONArray(),
        )
        assertEquals("priority", fastReq.optString("service_tier"))

        val ultraReq = JSONObject()
        ProviderReasoning.applyServiceTier(ultraReq, base.copy(serviceTier = ModelServiceTier.ULTRAFAST))
        assertEquals("ultrafast", ultraReq.optString("service_tier"))
    }
}
