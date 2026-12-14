package io.github.mangi.eta.agent.mcp.server

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class McpRelayClientTest {

    @Test
    fun parsesAndNormalizesRelayUrls() {
        val wss = McpRelayEndpoint.parse("wss://eta.itsezer.com:18443/tunnel")
        assertNotNull(wss)
        assertEquals("wss://eta.itsezer.com:18443/tunnel", wss!!.tunnelUrl)
        assertEquals("https://eta.itsezer.com:18443/mcp", wss.publicMcpUrl)
        assertEquals("eta.itsezer.com:18443", wss.displayHost)

        val httpsBare = McpRelayEndpoint.parse("https://eta.itsezer.com:18443")
        assertEquals(wss, httpsBare)

        val httpsMcp = McpRelayEndpoint.parse("https://eta.itsezer.com:18443/mcp")
        assertEquals(wss, httpsMcp)

        val wsLocal = McpRelayEndpoint.parse("http://192.168.31.141:8791/")
        assertNotNull(wsLocal)
        assertEquals("ws://192.168.31.141:8791/tunnel", wsLocal!!.tunnelUrl)
        assertEquals("http://192.168.31.141:8791/mcp", wsLocal.publicMcpUrl)

        val subPath = McpRelayEndpoint.parse("https://example.com/custom/tunnel")
        assertNotNull(subPath)
        assertEquals("wss://example.com/custom/tunnel", subPath!!.tunnelUrl)
        assertEquals("https://example.com/custom/mcp", subPath.publicMcpUrl)

        assertNull(McpRelayEndpoint.parse(""))
        assertNull(McpRelayEndpoint.parse("ftp://example.com/tunnel"))
        assertNull(McpRelayEndpoint.parse("wss://bad host/tunnel"))
    }

    @Test
    fun forwardsRequestsToDispatcherWithEndToEndTokenAndOriginProtection() {
        val phoneToken = "eta_secret_phone_token"
        val relaySecret = "eta_relay_secret_value"
        val backend = object : McpServerBackend {
            override val instructions = "relay test"
            override fun tools(): JSONArray = JSONArray().put(
                JSONObject()
                    .put("name", "ping_tool")
                    .put("description", "Ping")
                    .put("inputSchema", JSONObject().put("type", "object")),
            )

            override fun callTool(name: String, arguments: JSONObject, clientName: String): JSONObject? {
                if (name != "ping_tool") return null
                return JSONObject()
                    .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", """{"ok":true,"from":"$clientName"}""")))
                    .put("isError", false)
            }
        }
        // lanEnabled = false：验证中继路径下无需开启局域网监听，仍严格校验 Bearer Token 与 Origin
        val dispatcher = McpServerDispatcher(backend, McpServerAccess({ phoneToken }, { false }), "4.0.1")

        EmbeddedWsRelay(expectedSecret = relaySecret).use { server ->
            val connected = CountDownLatch(1)
            val endpoint = requireNotNull(McpRelayEndpoint.parse("ws://127.0.0.1:${server.port}/tunnel"))
            McpRelayClient(
                endpoint = endpoint,
                secret = relaySecret,
                handler = dispatcher::handle,
                onStateChange = { if (it == McpRelayClient.State.CONNECTED) connected.countDown() },
                pingIntervalMs = 0L,
            ).use { client ->
                client.start()
                assertTrue("Relay client failed to connect", connected.await(5, TimeUnit.SECONDS))

                // 1. 错误的手机 MCP 令牌被手机端 McpServerAccess 拒绝 (401)
                val unauthResp = server.sendRequestAndWait(
                    id = "req-unauth",
                    method = "POST",
                    target = "/mcp",
                    headers = mapOf("authorization" to "Bearer wrong_token"),
                    body = """{"jsonrpc":"2.0","id":1,"method":"ping"}""",
                )
                assertEquals(401, unauthResp.getInt("status"))

                // 2. 携带浏览器 Origin 头被手机端 McpServerAccess 拒绝 (403)
                val originResp = server.sendRequestAndWait(
                    id = "req-origin",
                    method = "POST",
                    target = "/mcp",
                    headers = mapOf(
                        "authorization" to "Bearer $phoneToken",
                        "origin" to "https://evil.example",
                    ),
                    body = """{"jsonrpc":"2.0","id":2,"method":"ping"}""",
                )
                assertEquals(403, originResp.getInt("status"))

                // 3. 合法初始化 + 会话工具调用端到端成功 (200)
                val initResp = server.sendRequestAndWait(
                    id = "req-init",
                    method = "POST",
                    target = "/mcp",
                    headers = mapOf("authorization" to "Bearer $phoneToken"),
                    body = JSONObject()
                        .put("jsonrpc", "2.0")
                        .put("id", 3)
                        .put("method", "initialize")
                        .put(
                            "params",
                            JSONObject()
                                .put("protocolVersion", "2025-11-25")
                                .put("clientInfo", JSONObject().put("name", "RelayClient").put("version", "1"))
                                .put("capabilities", JSONObject()),
                        ).toString(),
                )
                assertEquals(200, initResp.getInt("status"))
                val sessionId = initResp.getJSONObject("headers").getString("Mcp-Session-Id")
                assertTrue(sessionId.isNotBlank())

                val callResp = server.sendRequestAndWait(
                    id = "req-call",
                    method = "POST",
                    target = "/mcp",
                    headers = mapOf(
                        "authorization" to "Bearer $phoneToken",
                        "mcp-session-id" to sessionId,
                        "mcp-protocol-version" to "2025-11-25",
                    ),
                    body = JSONObject()
                        .put("jsonrpc", "2.0")
                        .put("id", 4)
                        .put("method", "tools/call")
                        .put("params", JSONObject().put("name", "ping_tool").put("arguments", JSONObject()))
                        .toString(),
                )
                assertEquals(200, callResp.getInt("status"))
                val callJson = JSONObject(callResp.getString("body"))
                val text = callJson.getJSONObject("result").getJSONArray("content").getJSONObject(0).getString("text")
                assertTrue(text.contains("RelayClient"))
            }
        }
    }

    @Test
    fun reportsAuthFailedOn401AndStopsRetrying() {
        EmbeddedWsRelay(expectedSecret = "correct_secret").use { server ->
            val authFailed = CountDownLatch(1)
            val states = CopyOnWriteArrayList<McpRelayClient.State>()
            val endpoint = requireNotNull(McpRelayEndpoint.parse("ws://127.0.0.1:${server.port}/tunnel"))
            McpRelayClient(
                endpoint = endpoint,
                secret = "wrong_secret",
                handler = { McpHttpResponse(200) },
                onStateChange = {
                    states += it
                    if (it == McpRelayClient.State.AUTH_FAILED) authFailed.countDown()
                },
                pingIntervalMs = 0L,
                initialBackoffMs = 50L,
            ).use { client ->
                client.start()
                assertTrue("Expected AUTH_FAILED state", authFailed.await(5, TimeUnit.SECONDS))
                Thread.sleep(200)
                assertEquals(1, server.upgradeAttempts.get())
                assertTrue(states.contains(McpRelayClient.State.AUTH_FAILED))
            }
        }
    }

    @Test
    fun reconnectsAutomaticallyAfterDisconnectAndOnReconnectNow() {
        val secret = "reconnect_secret"
        EmbeddedWsRelay(expectedSecret = secret).use { server ->
            val firstConnect = CountDownLatch(1)
            val secondConnect = CountDownLatch(1)
            val thirdConnect = CountDownLatch(1)
            val connectCount = AtomicInteger(0)
            val endpoint = requireNotNull(McpRelayEndpoint.parse("ws://127.0.0.1:${server.port}/tunnel"))
            McpRelayClient(
                endpoint = endpoint,
                secret = secret,
                handler = { McpHttpResponse(200, body = """{"ok":true}""") },
                onStateChange = {
                    if (it == McpRelayClient.State.CONNECTED) {
                        when (connectCount.incrementAndGet()) {
                            1 -> firstConnect.countDown()
                            2 -> secondConnect.countDown()
                            3 -> thirdConnect.countDown()
                        }
                    }
                },
                pingIntervalMs = 0L,
                initialBackoffMs = 50L,
                maxBackoffMs = 100L,
            ).use { client ->
                client.start()
                assertTrue(firstConnect.await(5, TimeUnit.SECONDS))

                // 服务端主动断开，客户端应自动指数退避重连
                server.dropCurrentConnection()
                assertTrue("Expected auto-reconnect", secondConnect.await(5, TimeUnit.SECONDS))

                // 模拟网络切换时主动触发立即重连
                client.reconnectNow()
                assertTrue("Expected reconnectNow to establish 3rd connection", thirdConnect.await(5, TimeUnit.SECONDS))

                val resp = server.sendRequestAndWait(
                    id = "after-reconnect",
                    method = "POST",
                    target = "/mcp",
                    headers = emptyMap(),
                    body = "{}",
                )
                assertEquals(200, resp.getInt("status"))
            }
        }
    }

    /** 仅用于单测的最小本地 RFC 6455 WebSocket 中继桩（纯 JVM，无外部依赖）。 */
    private class EmbeddedWsRelay(private val expectedSecret: String) : AutoCloseable {
        private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        private val executor = Executors.newCachedThreadPool()
        private val activeSocket = AtomicReference<Socket?>()
        private val incoming = LinkedBlockingQueue<JSONObject>()
        val upgradeAttempts = AtomicInteger(0)
        val port: Int get() = serverSocket.localPort

        init {
            executor.execute { acceptLoop() }
        }

        private fun acceptLoop() {
            while (!serverSocket.isClosed) {
                val socket = runCatching { serverSocket.accept() }.getOrNull() ?: return
                executor.execute { handleUpgrade(socket) }
            }
        }

        private fun handleUpgrade(socket: Socket) {
            try {
                val input = BufferedInputStream(socket.getInputStream())
                val output = socket.getOutputStream()
                val reqLine = readLine(input) ?: return
                if (!reqLine.startsWith("GET ")) return
                val headers = linkedMapOf<String, String>()
                while (true) {
                    val line = readLine(input) ?: return
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                }
                upgradeAttempts.incrementAndGet()
                if (headers["authorization"] != "Bearer $expectedSecret") {
                    output.write("HTTP/1.1 401 Unauthorized\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    output.flush()
                    socket.close()
                    return
                }
                val wsKey = requireNotNull(headers["sec-websocket-key"])
                val accept = Base64.getEncoder().encodeToString(
                    MessageDigest.getInstance("SHA-1").digest("${wsKey}258EAFA5-E914-47DA-95CA-C5AB0DC85B11".toByteArray()),
                )
                output.write(
                    (
                        "HTTP/1.1 101 Switching Protocols\r\n" +
                            "Upgrade: websocket\r\n" +
                            "Connection: Upgrade\r\n" +
                            "Sec-WebSocket-Accept: $accept\r\n\r\n"
                        ).toByteArray(),
                )
                output.flush()
                activeSocket.getAndSet(socket)?.let { runCatching { it.close() } }
                sendText(output, JSONObject().put("type", "hello").put("protocol", 1).toString())
                readFramesLoop(input, output)
            } catch (_: Exception) {
                // 测试结束或主动断开
            } finally {
                activeSocket.compareAndSet(socket, null)
                runCatching { socket.close() }
            }
        }

        fun sendRequestAndWait(
            id: String,
            method: String,
            target: String,
            headers: Map<String, String>,
            body: String,
        ): JSONObject {
            val socket = requireNotNull(activeSocket.get()) { "No active relay socket" }
            val headersJson = JSONObject()
            headers.forEach { (k, v) -> headersJson.put(k, v) }
            val envelope = JSONObject()
                .put("type", "request")
                .put("id", id)
                .put("method", method)
                .put("target", target)
                .put("headers", headersJson)
                .put("bodyBase64", Base64.getEncoder().encodeToString(body.toByteArray(Charsets.UTF_8)))
            synchronized(socket) {
                sendText(socket.getOutputStream(), envelope.toString())
            }
            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline) {
                val msg = incoming.poll(200, TimeUnit.MILLISECONDS) ?: continue
                if (msg.optString("type") == "response" && msg.optString("id") == id) return msg
            }
            error("Timed out waiting for response id=$id")
        }

        fun dropCurrentConnection() {
            activeSocket.getAndSet(null)?.let { runCatching { it.close() } }
        }

        override fun close() {
            dropCurrentConnection()
            runCatching { serverSocket.close() }
            executor.shutdownNow()
        }

        private fun readFramesLoop(input: InputStream, output: OutputStream) {
            while (true) {
                val b0 = input.read()
                if (b0 < 0) return
                val b1 = input.read()
                if (b1 < 0) return
                val opcode = b0 and 0x0f
                val masked = (b1 and 0x80) != 0
                var len = (b1 and 0x7f).toLong()
                if (len == 126L) {
                    len = ((input.read() shl 8) or input.read()).toLong()
                } else if (len == 127L) {
                    len = 0L
                    repeat(8) { len = (len shl 8) or (input.read().toLong() and 0xffL) }
                }
                val mask = if (masked) readExactly(input, 4) else ByteArray(0)
                val payload = readExactly(input, len.toInt())
                if (masked) {
                    for (i in payload.indices) payload[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
                }
                when (opcode) {
                    0x1 -> runCatching { JSONObject(payload.toString(Charsets.UTF_8)) }.getOrNull()?.let { incoming.offer(it) }
                    0x8 -> return
                    0x9 -> writeFrame(output, 0xA, payload)
                }
            }
        }

        private fun sendText(output: OutputStream, text: String) {
            writeFrame(output, 0x1, text.toByteArray(Charsets.UTF_8))
        }

        private fun writeFrame(output: OutputStream, opcode: Int, payload: ByteArray) {
            val out = ByteArrayOutputStream()
            out.write(0x80 or (opcode and 0x0f))
            when {
                payload.size < 126 -> out.write(payload.size)
                payload.size <= 0xffff -> {
                    out.write(126)
                    out.write((payload.size shr 8) and 0xff)
                    out.write(payload.size and 0xff)
                }
                else -> {
                    out.write(127)
                    val len = payload.size.toLong()
                    for (shift in 56 downTo 0 step 8) out.write(((len ushr shift) and 0xffL).toInt())
                }
            }
            out.write(payload)
            output.write(out.toByteArray())
            output.flush()
        }

        private fun readExactly(input: InputStream, count: Int): ByteArray {
            val buf = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val n = input.read(buf, offset, count - offset)
                if (n < 0) throw java.io.EOFException()
                offset += n
            }
            return buf
        }

        private fun readLine(input: InputStream): String? {
            val sb = StringBuilder()
            while (true) {
                val c = input.read()
                if (c < 0) return if (sb.isEmpty()) null else sb.toString()
                if (c == '\n'.code) {
                    if (sb.isNotEmpty() && sb.last() == '\r') sb.setLength(sb.length - 1)
                    return sb.toString()
                }
                sb.append(c.toChar())
            }
        }
    }
}
