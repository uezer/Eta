package io.github.mangi.eta.proactive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ProactiveTriageEngineTest {
    @Test
    fun `respects lock gate blocked packages and classifies 3 tiers`() {
        val store = ProactiveTriageStore(File(Files.createTempDirectory("eta-proactive-test").toFile(), "state-v1.json"))
        store.setEnabled(true); store.setPauseWhileLocked(true); store.blockPackage("com.spam.app")
        assertNull(store.ingest("com.spam.app", "广告", "优惠", false))
        assertNull(store.ingest("com.tencent.mm", "张三", "验证码 1234", true))
        val urgent = store.ingest("com.sf.app", "顺丰", "取件码 9988", false)
        assertEquals(NoticeTier.URGENT, urgent?.tier)
        assertTrue("快递物流" in store.state.value.learnedTopics)
    }
}
