/*
 * Clean-slate Phase 6 (C5) VoiceCallBall, 1:1 adapted from Mika VoiceCallBall.kt.
 * 340-dot Fibonacci 3D sphere with smooth 4-shape morphing (Web / Globe / Wave / Orbits),
 * volume-driven amplitude & angular velocity, and light/dark adaptive depth shading.
 */
package io.github.mangi.eta.ui.screens.voicecall

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.mangi.eta.voicecall.VoiceCallShape
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private val NearColor = Color(0xFF8EFAFF)
private val FarColor = Color(0xFF123A72)
private const val CAMERA = 3.4f
private const val DEFAULT_DOT_RADIUS = 0.023f
const val VOICE_WAVE_LEVEL = 0.04f

/**
 * Light/dark theme adaptive near & far dot colors matching Mika's ballColors().
 */
internal fun voiceCallBallColors(
    primary: Color,
    background: Color,
    isDark: Boolean,
    failed: Boolean = false,
): Pair<Color, Color> {
    val badTone = if (isDark) Color(0xFFFF6961) else Color(0xFFE5483D)
    val tone = if (failed) badTone else primary
    return if (isDark) {
        lerp(tone, Color.White, 0.45f) to lerp(background, tone, 0.35f)
    } else {
        tone to lerp(background, tone, 0.22f)
    }
}

/**
 * Reads system animator duration scale so VoiceCallBall & LevelBars honor reduce-motion accessibility.
 */
@Composable
internal fun rememberSystemReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

@Composable
fun VoiceCallBall(
    shape: VoiceCallShape,
    level: Float,
    modifier: Modifier = Modifier,
    dotCount: Int = 340,
    dotRadius: Float = DEFAULT_DOT_RADIUS,
    near: Color = NearColor,
    far: Color = FarColor,
    reduceMotion: Boolean = false,
) {
    val effectiveReduceMotion = reduceMotion || rememberSystemReduceMotion()
    val ball = remember(dotCount) { DotBall(dotCount) }
    var startNanos by remember { mutableLongStateOf(0L) }
    var timeNanos by remember { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, effectiveReduceMotion) {
        if (effectiveReduceMotion) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                withFrameNanos { frameNanos ->
                    if (startNanos == 0L) startNanos = frameNanos
                    timeNanos = frameNanos
                }
            }
        }
    }
    Canvas(modifier) {
        val elapsedSec = if (effectiveReduceMotion || startNanos == 0L) {
            0f
        } else {
            ((timeNanos - startNanos) / 1e9).toFloat()
        }
        ball.draw(
            scope = this,
            shape = shape,
            level = level.coerceIn(0f, 1f),
            t = elapsedSec,
            static = effectiveReduceMotion,
            dotRadius = dotRadius,
            near = near,
            far = far,
        )
    }
}

private class Dot(
    val x: Float,
    val y: Float,
    val z: Float,
    val theta: Float,
    val orbit: Int,
    val orbitAngle: Float,
)

private class DotBall(count: Int) {
    private val dots: Array<Dot>
    private val webPairs: IntArray
    private val sx: FloatArray
    private val sy: FloatArray
    private val sr: FloatArray
    private val sd: FloatArray
    private val sz: FloatArray
    private val order: IntArray
    private val weights = FloatArray(VoiceCallShape.entries.size)
    private var lastT = -1f
    private var smoothLevel = 0f
    private var rotY = 0f

    private val orbitTiltX = floatArrayOf(0.5f, -0.9f, 1.9f)
    private val orbitTiltY = floatArrayOf(0f, 0.7f, -0.5f)
    private val orbitSpeed = floatArrayOf(0.9f, -0.7f, 1.15f)
    private val cosTiltX = FloatArray(ORBIT_COUNT) { cos(orbitTiltX[it]) }
    private val sinTiltX = FloatArray(ORBIT_COUNT) { sin(orbitTiltX[it]) }
    private val cosTiltY = FloatArray(ORBIT_COUNT) { cos(orbitTiltY[it]) }
    private val sinTiltY = FloatArray(ORBIT_COUNT) { sin(orbitTiltY[it]) }

    init {
        val golden = PI.toFloat() * (3f - sqrt(5f))
        val perOrbit = (count / ORBIT_COUNT).coerceAtLeast(1)
        dots = Array(count) { i ->
            val y = 1f - 2f * (i + 0.5f) / count
            val r = sqrt((1f - y * y).coerceAtLeast(0f))
            val theta = golden * i
            Dot(
                x = r * cos(theta),
                y = y,
                z = r * sin(theta),
                theta = theta,
                orbit = i % ORBIT_COUNT,
                orbitAngle = (i / ORBIT_COUNT) * (2f * PI.toFloat()) / perOrbit,
            )
        }
        val pairs = ArrayList<Int>(count * 3)
        for (i in dots.indices) {
            for (j in i + 1 until dots.size) {
                val dx = dots[i].x - dots[j].x
                val dy = dots[i].y - dots[j].y
                val dz = dots[i].z - dots[j].z
                if (dx * dx + dy * dy + dz * dz < WEB_CHORD2) {
                    pairs.add(i)
                    pairs.add(j)
                }
            }
        }
        webPairs = pairs.toIntArray()
        sx = FloatArray(count)
        sy = FloatArray(count)
        sr = FloatArray(count)
        sd = FloatArray(count)
        sz = FloatArray(count)
        order = IntArray(count) { it }
    }

    fun draw(
        scope: DrawScope,
        shape: VoiceCallShape,
        level: Float,
        t: Float,
        static: Boolean,
        dotRadius: Float,
        near: Color,
        far: Color,
    ) {
        val radius = scope.size.minDimension / 2f
        if (radius <= 0f) return
        val cx = scope.size.width / 2f
        val cy = scope.size.height / 2f
        val dt = if (lastT < 0f || static) 0f else (t - lastT).coerceIn(0f, 0.05f)
        for (k in weights.indices) {
            val target = if (k == shape.ordinal) 1f else 0f
            weights[k] = when {
                lastT < 0f || static -> target
                else -> weights[k] + (target - weights[k]) * (dt * 8f).coerceAtMost(1f)
            }
        }
        lastT = t
        smoothLevel = if (static) {
            level
        } else {
            smoothLevel + (level - smoothLevel) * (dt * 18f).coerceAtMost(1f)
        }

        // Smooth phase integration: 0.45 rad/s idle rotation matching Mika, gently boosted by live voice level
        if (static) {
            rotY = 0f
        } else {
            rotY = (rotY + dt * (BASE_ROT_SPEED + smoothLevel * LEVEL_ROT_BOOST)) % TWO_PI
        }
        val cosY = cos(rotY)
        val sinY = sin(rotY)
        val cosT = cos(TILT_X)
        val sinT = sin(TILT_X)
        val w = weights
        val breath = 1f + 0.02f * w[1] * sin(t * 0.7f)
        val n = dots.size

        for (i in 0 until n) {
            val d = dots[i]
            val wave = 1f + WAVE_AMP * smoothLevel * (
                0.35f + 0.65f * sin(3f * d.theta + t * 3.5f) * sin(2.5f * d.y + t * 2f)
            )
            val orbitIdx = d.orbit
            val orbitAngle = d.orbitAngle + t * orbitSpeed[orbitIdx]
            var ox = cos(orbitAngle)
            var oz = sin(orbitAngle)
            // Orbit plane: X tilt then Y tilt using precomputed trig tables
            val oy = -oz * sinTiltX[orbitIdx]
            oz *= cosTiltX[orbitIdx]
            val tx = ox * cosTiltY[orbitIdx] + oz * sinTiltY[orbitIdx]
            oz = -ox * sinTiltY[orbitIdx] + oz * cosTiltY[orbitIdx]
            ox = tx

            val sphereW = w[0] + w[1]
            val bx = sphereW * d.x + w[2] * d.x * wave + w[3] * ox
            val by = sphereW * d.y + w[2] * d.y * wave + w[3] * oy
            val bz = sphereW * d.z + w[2] * d.z * wave + w[3] * oz

            val rx = bx * cosY + bz * sinY
            val rz1 = -bx * sinY + bz * cosY
            val ry = by * cosT - rz1 * sinT
            val rz = by * sinT + rz1 * cosT
            val persp = CAMERA / (CAMERA - rz)
            sx[i] = cx + rx * radius * persp * BALL_SCALE * breath
            sy[i] = cy + ry * radius * persp * BALL_SCALE * breath
            sr[i] = radius * dotRadius * persp
            sd[i] = ((rz + 1.3f) / 2.6f).coerceIn(0f, 1f)
            sz[i] = rz
        }

        // Painter's algorithm (far -> near); insertion sort is near O(n) under frame-to-frame coherence
        for (i in 1 until n) {
            val v = order[i]
            val vz = sz[v]
            var j = i - 1
            while (j >= 0 && sz[order[j]] > vz) {
                order[j + 1] = order[j]
                j--
            }
            order[j + 1] = v
        }

        // Web edges drawn underneath the dots
        val webW = w[0]
        if (webW > 0.01f) {
            val strokeW = radius * 0.006f
            for (p in 0 until webPairs.size / 2) {
                val a = webPairs[2 * p]
                val b = webPairs[2 * p + 1]
                val depth = (sd[a] + sd[b]) * 0.5f
                scope.drawLine(
                    color = lerp(far, near, depth),
                    start = Offset(sx[a], sy[a]),
                    end = Offset(sx[b], sy[b]),
                    strokeWidth = strokeW,
                    alpha = webW * (0.05f + 0.3f * depth),
                )
            }
        }

        for (k in 0 until n) {
            val i = order[k]
            val depth = sd[i]
            var alpha = 0.38f + 0.62f * depth
            if (webW > 0.01f) {
                alpha *= 1f - webW * (0.3f + 0.3f * sin(t * 2.4f - dots[i].y * 5f))
            }
            scope.drawCircle(
                color = lerp(far, near, depth),
                radius = sr[i],
                center = Offset(sx[i], sy[i]),
                alpha = alpha.coerceIn(0f, 1f),
            )
        }
    }

    private companion object {
        const val ORBIT_COUNT = 3
        const val WEB_CHORD2 = 0.09f
        const val WAVE_AMP = 0.26f
        const val TILT_X = 0.32f
        const val BALL_SCALE = 0.82f
        const val BASE_ROT_SPEED = 0.45f
        const val LEVEL_ROT_BOOST = 0.55f
        const val TWO_PI = (2.0 * PI).toFloat()
    }
}
