package io.github.mangi.eta.data.model

import io.github.mangi.eta.agent.overlay.floating.FloatingArcSlotCodec
import io.github.mangi.eta.agent.overlay.floating.FloatingCapsuleCardScale
import io.github.mangi.eta.agent.overlay.floating.FloatingCapsuleIdleOpacity
import io.github.mangi.eta.agent.overlay.floating.FloatingCapsuleMode
import kotlinx.serialization.Serializable

/**
 * 全局对话浮窗助手与悬浮胶囊配置。
 *
 * [modelId] 为空表示跟随当前主模型；[reasoningEffort] 为空表示跟随默认思考配置。
 * [floatingBallMode] 支持三档：off / during_tasks / always；旧配置中为空时按 [floatingBallEnabled] 自动兼容。
 */
@Serializable
internal data class AssistantOverlaySettings(
    val modelId: String? = null,
    val reasoningEffort: String? = null,
    val floatingBallEnabled: Boolean = false,
    val floatingBallMode: String = "",
    val floatingBallEdgeRight: Boolean = true,
    val floatingBallYFraction: Float = 0.55f,
    val floatingBallIdleOpacity: Int = FloatingCapsuleIdleOpacity.DEFAULT.percent,
    val floatingBallCardScale: String = FloatingCapsuleCardScale.DEFAULT.wireValue,
    val floatingBallHideAtEdge: Boolean = true,
    val floatingBallHideFullscreen: Boolean = true,
    val floatingBallShowHideAction: Boolean = true,
    val floatingBallArcEntries: String = FloatingArcSlotCodec.format(FloatingArcSlotCodec.DEFAULT),
    val virtualDisplayAutoMute: Boolean = true,
) {
    val resolvedReasoningEffort: ReasoningEffort?
        get() = ReasoningEffort.fromWireValue(reasoningEffort)

    val resolvedFloatingBallMode: FloatingCapsuleMode
        get() = if (floatingBallMode.isNotBlank()) {
            FloatingCapsuleMode.fromWireValue(floatingBallMode)
        } else if (floatingBallEnabled) {
            FloatingCapsuleMode.ALWAYS
        } else {
            FloatingCapsuleMode.OFF
        }

    val isFloatingBallActive: Boolean
        get() = resolvedFloatingBallMode != FloatingCapsuleMode.OFF

    val resolvedIdleOpacity: FloatingCapsuleIdleOpacity
        get() = FloatingCapsuleIdleOpacity.fromPercent(floatingBallIdleOpacity)

    val resolvedCardScale: FloatingCapsuleCardScale
        get() = FloatingCapsuleCardScale.fromWireValue(floatingBallCardScale)

    val resolvedArcSlots
        get() = FloatingArcSlotCodec.parse(floatingBallArcEntries)
}
