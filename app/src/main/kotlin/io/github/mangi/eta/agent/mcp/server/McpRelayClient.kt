package io.github.mangi.eta.agent.mcp.server

import java.net.InetAddress
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

/**
 * 手机端主动出站连接中继服务器的 WebSocket 客户端：
 * - 不触碰 Android API，便于 JVM 端到端单测；
 * - 收到中继封装的 HTTP-over-WSS 请求后，在独立工作线程池调用 [handler]（与本地 HTTP 复用同一 [McpServerDispatcher]），
 *   保留客户端的 `Authorization` / `Origin` / `Mcp-*` 头部，端到端执行手机侧令牌校验、能力分级与敏感调用确认；
 * - 仅将来源地址标为回环并将 `Host` 归一为 `127.0.0.1`，因此无需开启手机局域网监听即可安全使用。
 */
internal class McpRelayClient(
    private val endpoint: McpRelayEndpoint,
    private val secret: String,
    private val handler: (McpHttpRequest) -> McpHttpResponse,
    private val onStateChange: (State) -> Unit,
    private val pingIntervalMs: Long = DEFAULT_PING_INTERVAL_MS,
    private val maxConcurrentRequests: Int = DEFAULT_MAX_CONCURRENT,
    private val initialBackoffMs: Long = DEFAULT_INITIAL_BACKOFF_MS,
    private val maxBackoffMs: Long = DEFAULT_MAX_BACKOFF_MS,
    client: OkHttpClient? = null,
) : AutoCloseable {

    enum class State {
        DISABLED,
        CONNECTING,
        CONNECTED,
        RECONNECTING,
        AUTH_FAILED,
        ERROR,
    }

    private val ownsClient = client == null
    private val httpClient: OkHttpClient = (client ?: OkHttpClient()).newBuilder()
        .pingInterval(pingIntervalMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(0L, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val closed = AtomicBoolean(false)
    private val stateLock = Any()
    private val workerIds = AtomicInteger()
    private val workers = ThreadPoolExecutor(
        0,
        maxConcurrentRequests,
        30L,
        TimeUnit.SECONDS,
        SynchronousQueue(),
    ) { runnable ->
        Thread(runnable, "eta-mcp-relay-${workerIds.incrementAndGet()}").apply { isDaemon = true }
    }
    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "eta-mcp-relay-timer").apply { isDaemon = true }
    }
    private val inflightTasks = ConcurrentHashMap<String, Future<*>>()

    private var activeSocket: WebSocket? = null
    private var reconnectFuture: ScheduledFuture<*>? = null
    private var reconnectAttempt = 0
    @Volatile
    private var currentState: State = State.DISABLED

    fun start(): McpRelayClient {
        synchronized(stateLock) {
            if (closed.get() || activeSocket != null) return this
            reconnectAttempt = 0
            connectLocked(initial = true)
        }
        return this
    }

    /** 手机切换 Wi-Fi / 移动网络时主动触发：跳过等待旧连接超时，立即重建出站隧道。 */
    fun reconnectNow() {
        synchronized(stateLock) {
            if (closed.get() || currentState == State.AUTH_FAILED) return
            reconnectFuture?.cancel(false)
            reconnectFuture = null
            reconnectAttempt = 0
            val previous = activeSocket
            activeSocket = null
            previous?.close(CLOSE_NORMAL, "Network changed")
            connectLocked(initial = false)
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        val socketToClose: WebSocket?
        synchronized(stateLock) {
            reconnectFuture?.cancel(false)
            reconnectFuture = null
            socketToClose = activeSocket
            activeSocket = null
        }
        socketToClose?.close(CLOSE_NORMAL, "Server stopped")
        inflightTasks.values.forEach { it.cancel(true) }
        inflightTasks.clear()
        scheduler.shutdownNow()
        workers.shutdownNow()
        if (ownsClient) {
            httpClient.dispatcher.executorService.shutdown()
            httpClient.connectionPool.evictAll()
        }
        publishState(State.DISABLED)
    }

    private fun connectLocked(initial: Boolean) {
        if (closed.get()) return
        publishState(if (initial) State.CONNECTING else State.RECONNECTING)
        val request = Request.Builder()
            .url(endpoint.tunnelUrl)
            .header("Authorization", "Bearer $secret")
            .build()
        val listener = RelaySocketListener()
        val ws = httpClient.newWebSocket(request, listener)
        activeSocket = ws
    }

    private fun scheduleReconnectLocked() {
        if (closed.get()) return
        reconnectFuture?.cancel(false)
        val shift = reconnectAttempt.coerceAtMost(10)
        val baseDelay = (initialBackoffMs shl shift).coerceAtMost(maxBackoffMs)
        val jitter = if (baseDelay > 4) ThreadLocalRandom.current().nextLong(baseDelay / 4 + 1) else 0L
        reconnectAttempt += 1
        publishState(State.RECONNECTING)
        reconnectFuture = scheduler.schedule(
            {
                synchronized(stateLock) {
                    reconnectFuture = null
                    if (!closed.get() && activeSocket == null) {
                        connectLocked(initial = false)
                    }
                }
            },
            baseDelay + jitter,
            TimeUnit.MILLISECONDS,
        )
    }

    private fun publishState(state: State) {
        if (currentState == state) return
        currentState = state
        try {
            onStateChange(state)
        } catch (_: RuntimeException) {
        }
    }

    private inner class RelaySocketListener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            synchronized(stateLock) {
                if (closed.get() || activeSocket !== webSocket) {
                    webSocket.close(CLOSE_NORMAL, "Stale socket")
                    return
                }
                reconnectAttempt = 0
                publishState(State.CONNECTED)
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (closed.get() || activeSocket !== webSocket) return
            val envelope = runCatching { JSONObject(text) }.getOrNull() ?: return
            when (envelope.optString("type")) {
                "hello" -> Unit
                "ping" -> {
                    webSocket.send(JSONObject().put("type", "pong").toString())
                }
                "cancel" -> {
                    val id = envelope.optString("id").takeIf { it.isNotBlank() } ?: return
                    inflightTasks.remove(id)?.cancel(true)
                }
                "request" -> dispatchRequest(webSocket, envelope)
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, reason)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            synchronized(stateLock) {
                if (closed.get() || activeSocket !== webSocket) return
                activeSocket = null
                scheduleReconnectLocked()
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            val httpCode = response?.code
            synchronized(stateLock) {
                if (closed.get() || activeSocket !== webSocket) return
                activeSocket = null
                if (httpCode == 401 || httpCode == 403) {
                    publishState(State.AUTH_FAILED)
                } else {
                    scheduleReconnectLocked()
                }
            }
        }
    }

    private fun dispatchRequest(webSocket: WebSocket, envelope: JSONObject) {
        val id = envelope.optString("id").takeIf { it.isNotBlank() } ?: return
        val method = envelope.optString("method").uppercase(Locale.ROOT)
        val target = envelope.optString("target").ifBlank { McpServerDispatcher.ENDPOINT_PATH }
        val bodyBase64 = envelope.optString("bodyBase64", "")

        val headers = linkedMapOf<String, String>()
        envelope.optJSONObject("headers")?.let { rawHeaders ->
            val keys = rawHeaders.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = rawHeaders.optString(key, "")
                if (key.isNotBlank()) {
                    headers[key.lowercase(Locale.ROOT)] = value
                }
            }
        }
        // 已通过独立中继密钥鉴权，将 Host 归一为回环，使手机无需开启局域网监听也能走完整 McpServerAccess 校验。
        headers["host"] = "127.0.0.1"

        val bodyBytes = try {
            if (bodyBase64.isEmpty()) ByteArray(0) else Base64.getDecoder().decode(bodyBase64)
        } catch (_: IllegalArgumentException) {
            sendResponse(webSocket, id, McpHttpResponse(400, body = """{"jsonrpc":"2.0","id":null,"error":{"code":-32600,"message":"Invalid base64 body"}}"""))
            return
        }
        if (bodyBytes.size > MAX_BODY_BYTES) {
            sendResponse(webSocket, id, McpHttpResponse(413, body = """{"jsonrpc":"2.0","id":null,"error":{"code":-32600,"message":"Payload too large"}}"""))
            return
        }

        val httpRequest = McpHttpRequest(
            method = method,
            target = target,
            headers = headers,
            body = bodyBytes,
            remoteAddress = InetAddress.getLoopbackAddress(),
        )

        try {
            val future = workers.submit {
                try {
                    val response = runCatching { handler(httpRequest) }
                        .getOrElse { McpHttpResponse(500) }
                    sendResponse(webSocket, id, response)
                } finally {
                    inflightTasks.remove(id)
                }
            }
            inflightTasks[id] = future
        } catch (_: RejectedExecutionException) {
            sendResponse(webSocket, id, McpHttpResponse(503))
        }
    }

    private fun sendResponse(webSocket: WebSocket, id: String, response: McpHttpResponse) {
        if (closed.get() || activeSocket !== webSocket) return
        val headersJson = JSONObject()
        response.headers.forEach { (k, v) -> headersJson.put(k, v) }
        val payload = JSONObject()
            .put("type", "response")
            .put("id", id)
            .put("status", response.status)
            .put("headers", headersJson)
            .put("body", response.body)
        response.contentType?.let { payload.put("contentType", it) }
        webSocket.send(payload.toString())
    }

    companion object {
        private const val CLOSE_NORMAL = 1000
        private const val CONNECT_TIMEOUT_SECONDS = 15L
        private const val DEFAULT_PING_INTERVAL_MS = 25_000L
        private const val DEFAULT_MAX_CONCURRENT = 16
        private const val DEFAULT_INITIAL_BACKOFF_MS = 1_000L
        private const val DEFAULT_MAX_BACKOFF_MS = 30_000L
        private const val MAX_BODY_BYTES = 1024 * 1024
    }
}
