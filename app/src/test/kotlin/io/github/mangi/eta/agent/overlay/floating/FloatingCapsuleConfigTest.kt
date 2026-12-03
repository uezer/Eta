package io.github.mangi.eta.agent.overlay.floating

import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeWire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingCapsuleConfigTest {

    @Test
    fun idleOpacityRoundsToNearestStep() {
        assertEquals(FloatingCapsuleIdleOpacity.P35, FloatingCapsuleIdleOpacity.fromPercent(30))
        assertEquals(FloatingCapsuleIdleOpacity.P55, FloatingCapsuleIdleOpacity.fromPercent(55))
        assertEquals(FloatingCapsuleIdleOpacity.P75, FloatingCapsuleIdleOpacity.fromPercent(72))
        assertEquals(FloatingCapsuleIdleOpacity.P100, FloatingCapsuleIdleOpacity.fromPercent(100))
    }

    @Test
    fun cardScaleParsesWireValuesWithDefaultFallback() {
        assertEquals(FloatingCapsuleCardScale.SMALL, FloatingCapsuleCardScale.fromWireValue("small"))
        assertEquals(FloatingCapsuleCardScale.LARGE, FloatingCapsuleCardScale.fromWireValue("large"))
        assertEquals(FloatingCapsuleCardScale.XLARGE, FloatingCapsuleCardScale.fromWireValue("xlarge"))
        assertEquals(FloatingCapsuleCardScale.NORMAL, FloatingCapsuleCardScale.fromWireValue("unknown"))
    }

    @Test
    fun arcSlotCodecRejectsInvalidOrDuplicateAndPreservesValidCustomFour() {
        val custom = listOf(
            FloatingArcAction.VOICE,
            FloatingArcAction.ASK_SCREEN,
            FloatingArcAction.PROGRESS,
            FloatingArcAction.OPEN_APP,
        )
        val encoded = FloatingArcSlotCodec.format(custom)
        assertEquals(custom, FloatingArcSlotCodec.parse(encoded))

        // 重复项或不足 4 项均回退默认四格
        assertEquals(FloatingArcSlotCodec.DEFAULT, FloatingArcSlotCodec.parse("VOICE,VOICE,TYPE,OPEN_APP"))
        assertEquals(FloatingArcSlotCodec.DEFAULT, FloatingArcSlotCodec.parse("VOICE,TYPE"))
        assertEquals(FloatingArcSlotCodec.DEFAULT, FloatingArcSlotCodec.parse("HIDE,VOICE,TYPE,OPEN_APP"))
    }

    @Test
    fun buildArcActionsInsertsProgressOnTopWithoutDuplication() {
        val idle = FloatingArcSlotCodec.buildArcActions(FloatingArcSlotCodec.DEFAULT, activeRunCount = 0)
        assertEquals(5, idle.size)
        assertEquals(FloatingArcAction.HIDE, idle.last())

        val active = FloatingArcSlotCodec.buildArcActions(FloatingArcSlotCodec.DEFAULT, activeRunCount = 2)
        assertEquals(6, active.size)
        assertEquals(FloatingArcAction.PROGRESS, active.first())
        assertEquals(FloatingArcAction.HIDE, active.last())

        val customWithProgress = listOf(
            FloatingArcAction.ASK_SCREEN,
            FloatingArcAction.PROGRESS,
            FloatingArcAction.VOICE,
            FloatingArcAction.TYPE,
        )
        val dedupActive = FloatingArcSlotCodec.buildArcActions(customWithProgress, activeRunCount = 1)
        assertEquals(5, dedupActive.size)
        assertEquals(1, dedupActive.count { it == FloatingArcAction.PROGRESS })
        assertEquals(FloatingArcAction.PROGRESS, dedupActive.first())
    }

    @Test
    fun visibilityPolicyHonorsModeAndFullscreen() {
        assertFalse(
            FloatingCapsuleVisibilityPolicy.shouldShowCapsule(
                mode = FloatingCapsuleMode.OFF,
                activeRunCount = 2,
                isFullscreen = false,
                hideFullscreen = true,
                cardExpanded = false,
            ),
        )
        assertFalse(
            FloatingCapsuleVisibilityPolicy.shouldShowCapsule(
                mode = FloatingCapsuleMode.DURING_TASKS,
                activeRunCount = 0,
                isFullscreen = false,
                hideFullscreen = true,
                cardExpanded = false,
            ),
        )
        assertTrue(
            FloatingCapsuleVisibilityPolicy.shouldShowCapsule(
                mode = FloatingCapsuleMode.DURING_TASKS,
                activeRunCount = 1,
                isFullscreen = false,
                hideFullscreen = true,
                cardExpanded = false,
            ),
        )
        assertFalse(
            FloatingCapsuleVisibilityPolicy.shouldShowCapsule(
                mode = FloatingCapsuleMode.ALWAYS,
                activeRunCount = 1,
                isFullscreen = true,
                hideFullscreen = true,
                cardExpanded = false,
            ),
        )
        assertTrue(
            FloatingCapsuleVisibilityPolicy.shouldShowCapsule(
                mode = FloatingCapsuleMode.ALWAYS,
                activeRunCount = 1,
                isFullscreen = true,
                hideFullscreen = true,
                cardExpanded = true,
            ),
        )
    }

    @Test
    fun debugDemoRunsIncludeRunningWaitingPausedAndRespectInitialState() {
        val defaultOrder = EtaFloatingCapsuleService.buildDebugDemoRuns(nowMs = 100_000L)
        assertEquals(3, defaultOrder.size)
        assertTrue(defaultOrder[0].virtualDisplayActive)
        assertTrue(defaultOrder[1].waitingForPackage.isNotBlank())
        assertEquals(AgentRuntimeWire.RunPhase.Paused, defaultOrder[2].phase)

        val pausedFirst = EtaFloatingCapsuleService.buildDebugDemoRuns(
            nowMs = 100_000L,
            initialState = EtaFloatingCapsuleService.DEBUG_STATE_PAUSED,
        )
        assertEquals(AgentRuntimeWire.RunPhase.Paused, pausedFirst.first().phase)

        val waitingFirst = EtaFloatingCapsuleService.buildDebugDemoRuns(
            nowMs = 100_000L,
            initialState = EtaFloatingCapsuleService.DEBUG_STATE_WAITING,
        )
        assertTrue(waitingFirst.first().waitingForPackage.isNotBlank())
    }
}
