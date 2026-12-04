package io.github.mangi.eta.remote

import android.content.Context
import io.github.mangi.eta.agent.runtime.ipc.AgentRuntimeClient
import io.github.mangi.eta.core.AndroidAgentLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Executors

data class RemoteServerState(
    val running: Boolean = false,
    val port: Int = 18765,
    val lanEnabled: Boolean = false,
    val lanIp: String = "127.0.0.1",
    val token: String = "",
    val requestCount: Int = 0,
    val lastError: String? = null,
)

interface RemoteTaskBridge {
    fun listActiveTasks(): JSONArray
    fun steerTask(taskId: String, instruction: String): Boolean
    fun cancelTask(taskId: String): Boolean
    fun wakeDevice(): String

    fun listMcpTools(): JSONArray = JSONArray()
        .put(
            JSONObject()
                .put("name", "list_tasks")
                .put("description", "列出当前活跃任务")
                .put("inputSchema", JSONObject().put("type", "object").put("properties", JSONObject())),
        )
        .put(
            JSONObject()
                .put("name", "steer_task")
                .put("description", "向活跃任务补充指令")
                .put(
                    "inputSchema",
                    JSONObject()
                        .put("type", "object")
                        .put(
                            "properties",
                            JSONObject()
                                .put("task_id", JSONObject().put("type", "string"))
                                .put("instruction", JSONObject().put("type", "string")),
                        )
                        .put("required", JSONArray().put("task_id").put("instruction")),
                ),
        )
        .put(
            JSONObject()
                .put("name", "cancel_task")
                .put("description", "停止活跃任务")
                .put(
                    "inputSchema",
                    JSONObject()
                        .put("type", "object")
                        .put("properties", JSONObject().put("task_id", JSONObject().put("type", "string")))
                        .put("required", JSONArray().put("task_id")),
                ),
        )
        .put(
            JSONObject()
                .put("name", "wake_device")
                .put("description", "唤醒手机屏幕")
                .put("inputSchema", JSONObject().put("type", "object").put("properties", JSONObject())),
        )

    fun callMcpTool(name: String, args: JSONObject): McpToolCallResult = when (name) {
        "list_tasks" -> McpToolCallResult.text(listActiveTasks().toString())
        "steer_task" -> McpToolCallResult.text(
            JSONObject().put("accepted", steerTask(args.optString("task_id"), args.optString("instruction"))).toString(),
        )
        "cancel_task" -> McpToolCallResult.text(
            JSONObject().put("cancelled", cancelTask(args.optString("task_id"))).toString(),
        )
        "wake_device" -> McpToolCallResult.text(wakeDevice())
        else -> McpToolCallResult.text("unknown tool: $name", isError = true)
    }
}

class EtaRemoteHttpServer(
    private val tokenFile: File,
    val unlockGuard: EtaRemoteUnlockGuard = EtaRemoteUnlockGuard(),
    private val bridge: RemoteTaskBridge,
) {
    private val _state = MutableStateFlow(RemoteServerState(token = loadOrCreateToken(), lanIp = detectLanIp()))
    val state: StateFlow<RemoteServerState> = _state.asStateFlow()

    @Volatile
    private var serverSocket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()

    private fun loadOrCreateToken(): String {
        if (tokenFile.exists()) {
            val e = runCatching { tokenFile.readText(Charsets.UTF_8).trim() }.getOrDefault("")
            if (e.length >= 16) return e
        }
        return regenerateTokenInternal()
    }

    private fun regenerateTokenInternal(): String {
        val tok = "eta_" + ByteArray(18).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        tokenFile.parentFile?.mkdirs()
        tokenFile.writeText(tok, Charsets.UTF_8)
        return tok
    }

    @Synchronized
    fun rotateToken(): String = regenerateTokenInternal().also { _state.value = _state.value.copy(token = it) }

    @Synchronized
    fun start(port: Int = _state.value.port, lanEnabled: Boolean = _state.value.lanEnabled) {
        stop()
        try {
            val ss = ServerSocket(port, 32, InetAddress.getByName(if (lanEnabled) "0.0.0.0" else "127.0.0.1"))
            serverSocket = ss
            _state.value = _state.value.copy(
                running = true,
                port = ss.localPort,
                lanEnabled = lanEnabled,
                lanIp = detectLanIp(),
                lastError = null,
            )
            pool.execute { acceptLoop(ss) }
        } catch (e: Throwable) {
            _state.value = _state.value.copy(running = false, lastError = e.message ?: "启动失败")
        }
    }

    @Synchronized
    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        _state.value = _state.value.copy(running = false)
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (!ss.isClosed) {
            try {
                val c = ss.accept()
                pool.execute { handleClient(c) }
            } catch (_: Throwable) {
                if (ss.isClosed) break
            }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 180_000
            val input = BufferedInputStream(s.getInputStream())
            val requestLine = readHttpLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val path = parts[1].substringBefore("?")
            val headers = mutableMapOf<String, String>()
            var contentLength = 0
            while (true) {
                val line = readHttpLine(input) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val k = line.substring(0, idx).trim().lowercase()
                    val v = line.substring(idx + 1).trim()
                    headers[k] = v
                    if (k == "content-length") contentLength = v.toIntOrNull() ?: 0
                }
            }
            if (method == "OPTIONS") {
                writeResponse(s, 204, "")
                return
            }
            val body = if (contentLength > 0) {
                val target = contentLength.coerceAtMost(2 * 1024 * 1024)
                val buf = ByteArray(target)
                var read = 0
                while (read < target) {
                    val n = input.read(buf, read, target - read)
                    if (n <= 0) break
                    read += n
                }
                String(buf, 0, read, Charsets.UTF_8)
            } else ""
            _state.value = _state.value.copy(requestCount = _state.value.requestCount + 1)
            if (path == "/v1/health" && method == "GET") {
                writeResponse(
                    s,
                    200,
                    JSONObject()
                        .put("status", "ok")
                        .put("service", "eta-remote")
                        .put("lan", _state.value.lanEnabled)
                        .toString(),
                )
                return
            }
            if (headers["authorization"].orEmpty() != "Bearer ${_state.value.token}") {
                writeResponse(s, 401, JSONObject().put("error", "unauthorized").toString())
                return
            }
            val (code, jsonBody) = dispatch(method, path, body)
            writeResponse(s, code, jsonBody)
        }
    }

    private fun readHttpLine(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (out.size() == 0) null else out.toString(Charsets.UTF_8.name())
            }
            if (b == '\n'.code) {
                val bytes = out.toByteArray()
                val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.UTF_8)
            }
            out.write(b)
            prev = b
        }
    }

    private fun dispatch(method: String, path: String, body: String): Pair<Int, String> = when {
        path == "/v1/tasks" && method == "GET" -> 200 to JSONObject().put("tasks", bridge.listActiveTasks()).toString()
        path.startsWith("/v1/tasks/") && path.endsWith("/steer") && method == "POST" -> {
            val ok = bridge.steerTask(
                path.removePrefix("/v1/tasks/").removeSuffix("/steer"),
                runCatching { JSONObject(body).optString("instruction") }.getOrDefault(""),
            )
            (if (ok) 200 else 404) to JSONObject().put("accepted", ok).toString()
        }
        path.startsWith("/v1/tasks/") && path.endsWith("/cancel") && method == "POST" -> {
            val ok = bridge.cancelTask(path.removePrefix("/v1/tasks/").removeSuffix("/cancel"))
            (if (ok) 200 else 404) to JSONObject().put("cancelled", ok).toString()
        }
        path == "/v1/device/wake" && method == "POST" ->
            200 to JSONObject().put("status", "ok").put("detail", bridge.wakeDevice()).toString()
        path == "/v1/device/unlock" && method == "POST" -> {
            val (ok, msg) = unlockGuard.verifyPin(runCatching { JSONObject(body).optString("pin") }.getOrDefault(""))
            (if (ok) 200 else 403) to JSONObject().put("unlocked", ok).put("message", msg).toString()
        }
        path == "/mcp" && method == "POST" -> handleMcp(body)
        path == "/mcp" && method == "GET" -> 405 to JSONObject().put("error", "method_not_allowed").toString()
        else -> 404 to JSONObject().put("error", "not_found").put("path", path).toString()
    }

    private fun handleMcp(body: String): Pair<Int, String> {
        val req = runCatching { JSONObject(body) }.getOrNull()
            ?: return 400 to JSONObject().put("error", "invalid_json").toString()
        val hasId = req.has("id") && !req.isNull("id")
        val id = if (hasId) req.opt("id") else JSONObject.NULL
        val method = req.optString("method")

        // JSON-RPC 2.0 notifications (e.g. notifications/initialized) do not expect a response body
        if (!hasId && method.startsWith("notifications/")) {
            return 202 to ""
        }

        val result: Any = when (method) {
            "initialize" -> {
                val clientProto = req.optJSONObject("params")?.optString("protocolVersion").orEmpty()
                val negotiated = if (clientProto == "2024-11-05" || clientProto == "2025-03-26") {
                    clientProto
                } else {
                    "2025-03-26"
                }
                JSONObject()
                    .put("protocolVersion", negotiated)
                    .put("serverInfo", JSONObject().put("name", "eta-mcp").put("version", "4.0.0"))
                    .put("capabilities", JSONObject().put("tools", JSONObject().put("listChanged", false)))
            }
            "ping" -> JSONObject()
            "tools/list" -> JSONObject().put("tools", bridge.listMcpTools())
            "tools/call" -> {
                val p = req.optJSONObject("params") ?: JSONObject()
                val name = p.optString("name")
                val args = p.optJSONObject("arguments") ?: JSONObject()
                val callResult = bridge.callMcpTool(name, args)
                JSONObject()
                    .put("content", callResult.content)
                    .put("isError", callResult.isError)
            }
            else -> return 200 to JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", id)
                .put("error", JSONObject().put("code", -32601).put("message", "Method not found: $method"))
                .toString()
        }
        return 200 to JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", id)
            .put("result", result)
            .toString()
    }

    private fun writeResponse(socket: Socket, code: Int, body: String) {
        val reason = when (code) {
            200 -> "OK"
            202 -> "Accepted"
            204 -> "No Content"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            else -> "OK"
        }
        val bytes = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
            if (bytes.isNotEmpty()) {
                append("Content-Type: application/json; charset=utf-8\r\n")
            }
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: Authorization, Content-Type, Mcp-Session-Id\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Connection: close\r\n\r\n")
        }
        val out = socket.getOutputStream()
        out.write(headers.toByteArray(Charsets.UTF_8))
        if (bytes.isNotEmpty()) out.write(bytes)
        out.flush()
    }

    private fun detectLanIp(): String = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress ?: "127.0.0.1"
    }.getOrDefault("127.0.0.1")
}

object EtaRemoteServiceRegistry {
    @Volatile
    private var server: EtaRemoteHttpServer? = null

    fun get(context: Context): EtaRemoteHttpServer =
        server ?: synchronized(this) { server ?: create(context.applicationContext).also { server = it } }

    private fun create(appContext: Context): EtaRemoteHttpServer {
        val client = AgentRuntimeClient(appContext, AndroidAgentLogger)
        val guard = EtaRemoteUnlockGuard()
        val bridge = EtaMcpToolBridge(appContext, client, guard)
        return EtaRemoteHttpServer(File(appContext.filesDir, "remote/token.txt"), guard, bridge)
    }
}
