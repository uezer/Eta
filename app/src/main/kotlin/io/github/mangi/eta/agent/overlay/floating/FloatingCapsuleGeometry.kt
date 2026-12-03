package io.github.mangi.eta.agent.overlay.floating

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class FloatingCapsuleMode(val wireValue: String) {
    OFF("off"),
    DURING_TASKS("during_tasks"),
    ALWAYS("always");

    companion object {
        fun fromWireValue(value: String?): FloatingCapsuleMode =
            entries.firstOrNull { it.wireValue == value } ?: OFF
    }
}

internal enum class FloatingArcAction {
    PROGRESS,
    ASK_SCREEN,
    VOICE,
    TYPE,
    OPEN_APP,
    HIDE,
}

internal data class FloatingArcSlot(
    val action: FloatingArcAction,
    val centerX: Int,
    val centerY: Int,
    val angleDeg: Float,
)

internal data class FloatingBallPosition(
    val edgeRight: Boolean,
    val yFraction: Float,
)

/**
 * 纯 Kotlin 悬浮胶囊吸附与扇形快捷菜单几何计算（严格对齐 Mika `ArcLayout` 算法，无 Android 依赖）。
 *
 * - 按钮直径 46dp；6 项半径 165dp / 跨度 160°，少于 6 项（空闲 5 项）半径 124dp / 跨度 150°；
 * - 停右边向左展开，停左边向右展开，先取整偏移再加减确保严格左右镜像；
 * - 竖向空间不足（如横屏或键盘弹出）时自动收缩半径但不低于相邻按钮不重叠下限，并整体夹紧到 `[top, bottom]` 安全区。
 */
internal object FloatingCapsuleGeometry {
    const val BUTTON_DP = 46
    const val MIN_Y_FRACTION = 0.12f
    const val MAX_Y_FRACTION = 0.86f
    const val DEFAULT_Y_FRACTION = 0.55f

    /** 空闲时默认 5 项（124dp 紧凑半径）；有活跃任务时顶部插入状态入口变成 6 项（165dp 半径），统一委托给 [FloatingArcSlotCodec]。 */
    val IDLE_ACTIONS: List<FloatingArcAction>
        get() = FloatingArcSlotCodec.buildArcActions(FloatingArcSlotCodec.DEFAULT, activeRunCount = 0)

    val ACTIVE_ACTIONS: List<FloatingArcAction>
        get() = FloatingArcSlotCodec.buildArcActions(FloatingArcSlotCodec.DEFAULT, activeRunCount = 1)

    fun actionsFor(activeRunCount: Int): List<FloatingArcAction> =
        FloatingArcSlotCodec.buildArcActions(FloatingArcSlotCodec.DEFAULT, activeRunCount)

    fun radiusDp(count: Int): Int = if (count >= 6) 165 else 124

    fun spanDeg(count: Int): Int = if (count >= 6) 160 else 150

    fun clampYFraction(fraction: Float): Float =
        fraction.coerceIn(MIN_Y_FRACTION, MAX_Y_FRACTION)

    fun snapToEdge(
        centerX: Float,
        centerY: Float,
        screenWidth: Int,
        screenHeight: Int,
    ): FloatingBallPosition {
        val safeW = screenWidth.coerceAtLeast(1)
        val safeH = screenHeight.coerceAtLeast(1)
        val edgeRight = centerX >= safeW * 0.5f
        val yFraction = clampYFraction(centerY / safeH.toFloat())
        return FloatingBallPosition(edgeRight = edgeRight, yFraction = yFraction)
    }

    fun ballCenterY(yFraction: Float, screenHeight: Int): Int =
        (clampYFraction(yFraction) * screenHeight.coerceAtLeast(1)).roundToInt()

    /**
     * 计算扇形菜单各项在屏幕坐标系中的按钮中心点（像素）。
     */
    fun layoutArc(
        actions: List<FloatingArcAction> = ACTIVE_ACTIONS,
        edgeRight: Boolean,
        anchorX: Int,
        anchorY: Int,
        topBound: Int,
        bottomBound: Int,
        density: Float,
    ): List<FloatingArcSlot> {
        val n = actions.size
        if (n <= 0) return emptyList()
        val span = spanDeg(n).toDouble()
        val half = ceil(BUTTON_DP * density / 2.0).toInt()
        val room = (bottomBound - topBound - 2 * half).coerceAtLeast(1)
        val radiusPx = fitRadius(
            n = n,
            span = span,
            nominal = radiusDp(n) * density.toDouble(),
            button = BUTTON_DP * density.toDouble(),
            room = room,
        )
        val dir = if (edgeRight) -1 else 1
        val raw = actions.mapIndexed { i, action ->
            val deg = if (n == 1) 0.0 else -span / 2.0 + i * span / (n - 1)
            val theta = deg * (PI / 180.0)
            FloatingArcSlot(
                action = action,
                centerX = anchorX + dir * (cos(theta) * radiusPx).roundToInt(),
                centerY = anchorY + (sin(theta) * radiusPx).roundToInt(),
                angleDeg = deg.toFloat(),
            )
        }
        val upper = raw.first().centerY - half
        val lower = raw.last().centerY + half
        var shift = minOf(0, bottomBound - lower)
        if (upper + shift < topBound) {
            shift = topBound - upper
        }
        return raw.map { it.copy(centerY = it.centerY + shift) }
    }

    private fun fitRadius(
        n: Int,
        span: Double,
        nominal: Double,
        button: Double,
        room: Int,
    ): Double {
        if (n < 2) return nominal
        val reach = sin(Math.toRadians(span / 2.0))
        if (2.0 * reach * nominal <= room) return nominal
        val floor = button / (2.0 * sin(Math.toRadians(span / (n - 1) / 2.0))) + 1.0
        return maxOf((room - 1.0) / (2.0 * reach), floor).coerceAtMost(nominal)
    }
}
