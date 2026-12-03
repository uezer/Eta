package io.github.mangi.eta.ui.components.chat

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow

/**
 * 聊天页画中画小窗手势物理（对齐 Mika `PipPhysics`）：
 * 松手按速度投射落点吸附最近四角，采用临界阻尼弹簧（阻尼比 1、响应 0.4s）平滑归位。
 */
internal object ChatPipPhysics {
    enum class Corner { TopStart, TopEnd, BottomStart, BottomEnd }

    data class Bounds(
        val width: Float,
        val height: Float,
        val pipWidth: Float,
        val pipHeight: Float,
        val margin: Float,
        val top: Float,
        val bottom: Float,
    ) {
        fun position(corner: Corner): Pair<Float, Float> {
            val left = margin
            val right = maxOf(left, width - pipWidth - margin)
            val upper = top + margin
            val lower = maxOf(upper, height - pipHeight - bottom - margin)
            return when (corner) {
                Corner.TopStart -> left to upper
                Corner.TopEnd -> right to upper
                Corner.BottomStart -> left to lower
                Corner.BottomEnd -> right to lower
            }
        }
    }

    private const val DECELERATION = 0.998f
    private const val MAX_DT = 0.032f
    private const val REST_DISTANCE = 0.5f
    private const val REST_VELOCITY = 5f

    fun restingInsets(
        collapsedTop: Float,
        collapsedBottom: Float,
        safeTop: Float,
        safeBottom: Float,
        collapsedShare: Float,
    ): Pair<Float, Float> {
        val s = collapsedShare.coerceIn(0f, 1f)
        fun at(safe: Float, collapsed: Float) = safe + (collapsed - safe) * s
        return at(safeTop, collapsedTop) to at(safeBottom, collapsedBottom)
    }

    fun project(velocity: Float): Float =
        (velocity / 1000f) * DECELERATION / (1f - DECELERATION)

    fun snapCorner(x: Float, y: Float, vx: Float, vy: Float, bounds: Bounds): Corner {
        val px = x + project(vx)
        val py = y + project(vy)
        return Corner.entries.minBy { corner ->
            val (cx, cy) = bounds.position(corner)
            hypot(cx - px, cy - py)
        }
    }

    data class Motion(val position: Float, val velocity: Float)

    class Spring(response: Float = 0.4f, dampingRatio: Float = 1f) {
        private val stiffness = (2 * PI / response).pow(2).toFloat()
        private val damping = (4 * PI * dampingRatio / response).toFloat()

        fun step(motion: Motion, target: Float, dt: Float): Motion {
            val t = dt.coerceIn(0f, MAX_DT)
            val v = motion.velocity + (-stiffness * (motion.position - target) - damping * motion.velocity) * t
            return Motion(motion.position + v * t, v)
        }

        fun settled(motion: Motion, target: Float): Boolean =
            abs(motion.position - target) < REST_DISTANCE && abs(motion.velocity) < REST_VELOCITY
    }
}

/**
 * 画中画小窗尺寸与双指缩放适配（对齐 Mika `PipSizing`）。
 */
internal object ChatPipSizing {
    const val MIN_SCALE = 0.65f
    const val MAX_SCALE = 1.8f

    fun scale(value: Float): Float =
        if (value.isFinite()) value.coerceIn(MIN_SCALE, MAX_SCALE) else 1f

    data class Size(val width: Float, val height: Float)

    fun fit(
        baseWidth: Float,
        aspect: Float,
        availableWidth: Float,
        availableHeight: Float,
        inset: Float,
    ): Size {
        val ratio = aspect.takeIf { it.isFinite() && it > 0f } ?: 2.2f
        val width = availableWidth.coerceAtLeast(1f)
        val height = availableHeight.coerceAtLeast(1f)
        val padding = min(inset.coerceAtLeast(0f), min(width / 2f, height / 2f))
        val content = min(
            (baseWidth - padding).coerceAtLeast(0.1f),
            min(width - padding, (height - padding) / ratio),
        )
        return Size(content + padding, content * ratio + padding)
    }
}
