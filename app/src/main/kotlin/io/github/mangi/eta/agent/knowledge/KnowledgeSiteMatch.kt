package io.github.mangi.eta.agent.knowledge

/**
 * 站点域名最具体匹配器：主机名等于条目某个域名或是其子域名则命中，
 * 多条命中时取命中域名最长（最具体）的一批。
 * 适配自 Mika `SiteMatch.kt`（Apache-2.0）。
 */
internal object KnowledgeSiteMatch {
    fun score(host: String, domains: List<String>): Int? {
        val normalized = normalizeHost(host) ?: return null
        return domains
            .mapNotNull { normalizeHost(it) }
            .filter { normalized == it || normalized.endsWith(".$it") }
            .maxOfOrNull { it.length }
    }

    fun <T> best(host: String, items: List<T>, domains: (T) -> List<String>): List<T> {
        val scored = items.mapNotNull { item ->
            score(host, domains(item))?.let { item to it }
        }
        val top = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored.filter { it.second == top }.map { it.first }
    }

    fun extractHost(urlOrHost: String): String? {
        val trimmed = urlOrHost.trim()
        if (trimmed.isEmpty()) return null
        val withoutScheme = trimmed
            .substringAfter("://", trimmed)
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfter('@')
            .substringBefore(':')
        return normalizeHost(withoutScheme)
    }

    private fun normalizeHost(raw: String): String? {
        val cleaned = raw.trim().lowercase().removePrefix("www.").trimEnd('.')
        return cleaned.takeIf { it.isNotEmpty() && '.' in it }
    }
}
