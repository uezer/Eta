package io.github.mangi.eta.miniapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class MiniAppEngineTest {
    @Test
    fun `create version rollback kv undo and notification feed routing work`() {
        val store = MiniAppStore(Files.createTempDirectory("eta-miniapp-test").toFile())
        val app = store.createApp("喝水", "记录喝水", "<html>v1</html>")
        store.publishVersion(app.id, "<html>v2</html>", "v2")
        store.rollbackVersion(app.id, 1)
        assertEquals("<html>v1</html>", store.state.value.apps.first().currentHtml())
        store.setKv(app.id, "cups", "1"); store.setKv(app.id, "cups", "2")
        assertTrue(store.undoLastKv(app.id))
        assertEquals("1", store.state.value.apps.first().kv["cups"])
        store.addFeed(app.id, "notification", "tencent")
        store.ingestNotification("com.tencent.mm", "快递", "已放丰巢")
        assertTrue(store.state.value.apps.first().feeds.first().lastPayload.contains("已放丰巢"))
    }
}
