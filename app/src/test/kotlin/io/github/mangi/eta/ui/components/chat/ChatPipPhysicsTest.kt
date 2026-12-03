package io.github.mangi.eta.ui.components.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPipPhysicsTest {

    @Test
    fun snapCornerProjectsVelocityToOppositeCorner() {
        val bounds = ChatPipPhysics.Bounds(
            width = 1080f,
            height = 2400f,
            pipWidth = 280f,
            pipHeight = 600f,
            margin = 36f,
            top = 120f,
            bottom = 260f,
        )
        // 在右下角但向左上方快速甩出，应吸附到左上角
        val corner = ChatPipPhysics.snapCorner(
            x = 700f,
            y = 1400f,
            vx = -2500f,
            vy = -3000f,
            bounds = bounds,
        )
        assertEquals(ChatPipPhysics.Corner.TopStart, corner)
    }

    @Test
    fun criticallyDampedSpringSettlesAtTargetWithoutOvershoot() {
        val spring = ChatPipPhysics.Spring(response = 0.4f, dampingRatio = 1f)
        var motion = ChatPipPhysics.Motion(position = 0f, velocity = 0f)
        val target = 500f
        var steps = 0
        while (!spring.settled(motion, target) && steps < 200) {
            motion = spring.step(motion, target, 0.016f)
            assertTrue("Should not significantly overshoot", motion.position <= target + 2f)
            steps++
        }
        assertTrue("Spring should settle within 200 frames", spring.settled(motion, target))
    }

    @Test
    fun pipSizingFitsWithinAvailableBoundsAndClampsScale() {
        assertEquals(ChatPipSizing.MIN_SCALE, ChatPipSizing.scale(0.1f), 0.001f)
        assertEquals(ChatPipSizing.MAX_SCALE, ChatPipSizing.scale(5.0f), 0.001f)
        assertEquals(1f, ChatPipSizing.scale(Float.NaN), 0.001f)

        val fitted = ChatPipSizing.fit(
            baseWidth = 600f,
            aspect = 2.0f,
            availableWidth = 400f,
            availableHeight = 700f,
            inset = 16f,
        )
        assertTrue(fitted.width <= 400.1f)
        assertTrue(fitted.height <= 700.1f)
    }
}
