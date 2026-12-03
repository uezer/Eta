package io.github.mangi.eta.voicecall

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCallControllerTest {
    @Test
    fun `startCall submitUserUtterance mute and endCall update state cleanly`() = runBlocking {
        VoiceCallSessionHolder.llmResponder = VoiceCallLlmResponder { Result.success("收到，这就帮你查。") }
        VoiceCallSessionHolder.startCall(null)
        assertTrue(VoiceCallSessionHolder.state.value.active)
        VoiceCallSessionHolder.submitUserUtterance("今天天气怎么样")
        repeat(20) { if (VoiceCallSessionHolder.state.value.captions.size >= 2) return@repeat; delay(50) }
        assertEquals(2, VoiceCallSessionHolder.state.value.captions.size)
        VoiceCallSessionHolder.toggleMute()
        assertTrue(VoiceCallSessionHolder.state.value.muted)
        VoiceCallSessionHolder.endCall()
        assertFalse(VoiceCallSessionHolder.state.value.active)
    }
}
