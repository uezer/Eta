package io.github.mangi.eta.data.model

import kotlinx.serialization.Serializable

/**
 * OpenAI Responses / Chat Completions 响应速度档位（对齐 Mika `OpenAiServiceTier`）。
 *
 * [DEFAULT] 不显式传递 `service_tier`，由服务端按默认档位处理。
 */
@Serializable
enum class ModelServiceTier(
    val wireValue: String,
    val requestValue: String?,
) {
    DEFAULT("default", null),
    FAST("fast", "priority"),
    ULTRAFAST("ultrafast", "ultrafast");

    companion object {
        fun fromWireValue(raw: String?): ModelServiceTier {
            val normalized = raw?.trim().orEmpty()
            return entries.firstOrNull { it.wireValue.equals(normalized, ignoreCase = true) }
                ?: entries.firstOrNull { it.requestValue != null && it.requestValue.equals(normalized, ignoreCase = true) }
                ?: DEFAULT
        }
    }
}
