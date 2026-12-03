package io.github.mangi.eta.voice.ondevice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class VoicePackStoreTest {
    @Test
    fun `install delete and sha256 verification work reliably`() {
        val dir = Files.createTempDirectory("eta-voicepack-test").toFile()
        val store = VoicePackStore(dir)
        val first = VoicePackCatalog.packs.first()
        store.installDebugLocalPack(first)
        assertTrue(first.id in store.installed.value)
        assertEquals(64, VoicePackStore.sha256Of(store.packFile(first.id)).length)
        store.delete(first.id)
        assertFalse(first.id in store.installed.value)
    }
}
