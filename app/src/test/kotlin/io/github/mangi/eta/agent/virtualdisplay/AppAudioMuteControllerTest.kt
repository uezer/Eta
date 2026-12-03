package io.github.mangi.eta.agent.virtualdisplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppAudioMuteControllerTest {

    @Test
    fun autoMuteLifecycleAndUserOverrideWorkLikeMika() {
        val mutedOps = mutableListOf<String>()
        val restoredOps = mutableListOf<String>()
        var autoMute = true
        val controller = AppAudioMuteController(
            muteBackend = { pkg -> mutedOps += pkg; true },
            restoreBackend = { pkg -> restoredOps += pkg; true },
            autoMuteEnabled = { autoMute },
        )

        // 启动前预静音，启动失败时立即恢复
        controller.beforeOpen("com.example.video")
        assertTrue(controller.isPackageMuted("com.example.video"))
        controller.notOpened("com.example.video")
        assertFalse(controller.isPackageMuted("com.example.video"))
        assertEquals(listOf("com.example.video"), restoredOps)

        // 正常打开后静音；用户显式恢复声音后，本次不再自动重静
        controller.opened("com.example.shop")
        assertTrue(controller.isPackageMuted("com.example.shop"))
        assertTrue(controller.unmuteByUser("com.example.shop"))
        assertFalse(controller.isPackageMuted("com.example.shop"))
        assertTrue(controller.isPackageUserUnmuted("com.example.shop"))

        val beforeCount = mutedOps.size
        controller.opened("com.example.shop")
        assertEquals(beforeCount, mutedOps.size)

        // 用户显式再静音后回到托管列表，restoreAll 统一恢复
        assertTrue(controller.muteAgainByUser("com.example.shop"))
        assertTrue(controller.isPackageMuted("com.example.shop"))
        assertFalse(controller.isPackageUserUnmuted("com.example.shop"))

        controller.restoreAll()
        assertTrue(controller.mutedPackages.value.isEmpty())
        assertTrue(controller.userUnmutedPackages.value.isEmpty())
        assertTrue(restoredOps.contains("com.example.shop"))
    }

    @Test
    fun disabledAutoMuteDoesNotMuteAutomatically() {
        val mutedOps = mutableListOf<String>()
        val controller = AppAudioMuteController(
            muteBackend = { pkg -> mutedOps += pkg; true },
            restoreBackend = { true },
            autoMuteEnabled = { false },
        )

        controller.beforeOpen("com.example.music")
        controller.opened("com.example.music")
        assertTrue(mutedOps.isEmpty())
    }
}
