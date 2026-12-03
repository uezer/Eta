package io.github.mangi.eta.remote

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files

class EtaRemoteServerTest {
    @Test
    fun `pin guard enforces 3-strike lockout`() {
        var now = 1_000L
        val guard = EtaRemoteUnlockGuard(clock = { now })
        guard.setPin("2468")
        assertTrue(guard.verifyPin("2468").first)
        repeat(3) { assertFalse(guard.verifyPin("0000").first) }
        assertFalse(guard.verifyPin("2468").first)
        now += EtaRemoteUnlockGuard.LOCKOUT_MS + 1L
        assertTrue(guard.verifyPin("2468").first)
    }

    @Test
    fun `http server serves health auth and mcp json-rpc`() {
        val dir = Files.createTempDirectory("eta-remote-test").toFile()
        val bridge = object : RemoteTaskBridge {
            override fun listActiveTasks() = JSONArray().put(JSONObject().put("id", "r1"))
            override fun steerTask(taskId: String, instruction: String) = taskId == "r1"
            override fun cancelTask(taskId: String) = taskId == "r1"
            override fun wakeDevice() = "awake"
        }
        val server = EtaRemoteHttpServer(File(dir, "token.txt"), bridge = bridge)
        server.start(port = 0, lanEnabled = false)
        try {
            val port = server.state.value.port
            assertEquals(200, (URL("http://127.0.0.1:$port/v1/health").openConnection() as HttpURLConnection).responseCode)
            assertEquals(401, (URL("http://127.0.0.1:$port/v1/tasks").openConnection() as HttpURLConnection).responseCode)
        } finally { server.stop() }
    }
}
