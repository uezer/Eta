package io.github.mangi.eta.agent.mcp.server

import java.net.URI
import java.util.Locale

/**
 * 归一化后的出站中继端点：
 * - [tunnelUrl]：手机主动建立 WebSocket 长连接的地址（如 `wss://eta.itsezer.com:18443/tunnel`）；
 * - [publicMcpUrl]：外部 MCP 客户端连接的 HTTP(S) 地址（如 `https://eta.itsezer.com:18443/mcp`）。
 */
internal data class McpRelayEndpoint(
    val tunnelUrl: String,
    val publicMcpUrl: String,
    val displayHost: String,
) {
    companion object {
        private const val TUNNEL_SUFFIX = "/tunnel"
        private const val MCP_SUFFIX = "/mcp"

        fun parse(raw: String): McpRelayEndpoint? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
            val (wsScheme, httpScheme) = when (scheme) {
                "wss", "https" -> "wss" to "https"
                "ws", "http" -> "ws" to "http"
                else -> return null
            }
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
            val port = uri.port
            if (port != -1 && port !in 1..65535) return null
            val authority = if (port != -1) "$host:$port" else host

            val cleanPath = (uri.rawPath ?: "").trimEnd('/')
            val basePath = when {
                cleanPath.isEmpty() -> ""
                cleanPath.endsWith(TUNNEL_SUFFIX) -> cleanPath.removeSuffix(TUNNEL_SUFFIX)
                cleanPath.endsWith(MCP_SUFFIX) -> cleanPath.removeSuffix(MCP_SUFFIX)
                else -> cleanPath
            }
            val tunnelPath = "$basePath$TUNNEL_SUFFIX"
            val mcpPath = "$basePath$MCP_SUFFIX"
            val query = uri.rawQuery?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()

            return McpRelayEndpoint(
                tunnelUrl = "$wsScheme://$authority$tunnelPath$query",
                publicMcpUrl = "$httpScheme://$authority$mcpPath",
                displayHost = authority,
            )
        }
    }
}
