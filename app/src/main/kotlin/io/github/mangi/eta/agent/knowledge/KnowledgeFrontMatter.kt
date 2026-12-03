package io.github.mangi.eta.agent.knowledge

/**
 * 解析 APP.md / SITE.md 的 YAML 风格头部：
 * 支持 `key: value`、`key: [a, b]`、带引号字符串（引号内逗号不拆分）。
 * 适配自 Mika `FrontMatter.kt`（Apache-2.0）。
 */
internal object KnowledgeFrontMatter {
    fun parse(markdown: String): Pair<Map<String, Any>, String> {
        val text = markdown.removePrefix("\uFEFF").replace("\r\n", "\n")
        if (!text.startsWith("---\n")) return emptyMap<String, Any>() to text.trim()
        val lines = text.split("\n")
        val end = (1 until lines.size).firstOrNull { lines[it].trimEnd() == "---" }
            ?: return emptyMap<String, Any>() to text.trim()
        val map = LinkedHashMap<String, Any>()
        for (line in lines.subList(1, end)) {
            if (line.isBlank() || line.trimStart().startsWith("#")) continue
            val colonIdx = line.indexOf(':')
            if (colonIdx <= 0) continue
            val key = line.substring(0, colonIdx).trim()
            val raw = line.substring(colonIdx + 1).trim()
            map[key] = if (raw.startsWith("[") && raw.endsWith("]")) {
                splitList(raw.substring(1, raw.length - 1))
                    .map(::unquote)
                    .filter { it.isNotEmpty() }
            } else {
                unquote(raw)
            }
        }
        val body = lines.drop(end + 1).joinToString("\n").trim()
        return map to body
    }

    private fun splitList(source: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        for (c in source) {
            when {
                quote != null -> {
                    cur.append(c)
                    if (c == quote) quote = null
                }
                c == '"' || c == '\'' -> {
                    quote = c
                    cur.append(c)
                }
                c == ',' -> {
                    out += cur.toString()
                    cur.clear()
                }
                else -> cur.append(c)
            }
        }
        out += cur.toString()
        return out
    }

    private fun unquote(value: String): String {
        val trimmed = value.trim()
        return if (
            trimmed.length >= 2 &&
            (trimmed.first() == '"' || trimmed.first() == '\'') &&
            trimmed.last() == trimmed.first()
        ) {
            trimmed.substring(1, trimmed.length - 1)
        } else {
            trimmed
        }
    }
}
