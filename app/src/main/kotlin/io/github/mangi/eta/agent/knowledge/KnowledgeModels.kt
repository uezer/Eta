package io.github.mangi.eta.agent.knowledge

internal enum class KnowledgeKind(val wireValue: String, val subdir: String, val mainFile: String) {
    APP("app", "apps", "APP.md"),
    SITE("site", "sites", "SITE.md");

    companion object {
        fun fromWire(value: String): KnowledgeKind =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: APP
    }
}

internal enum class KnowledgeSource {
    BUNDLED,
    LEARNED,
}

internal data class KnowledgeEntry(
    val kind: KnowledgeKind,
    val name: String,
    val display: String,
    val description: String,
    val packages: List<String> = emptyList(),
    val domains: List<String> = emptyList(),
    val aliases: List<String> = emptyList(),
    val relatedApps: List<String> = emptyList(),
    val relatedSites: List<String> = emptyList(),
    val openHint: String? = null,
    val mode: String? = null,
    val pace: String? = null,
    val assetPath: String? = null,
    val body: String? = null,
    val userNotes: String? = null,
    val source: KnowledgeSource = KnowledgeSource.BUNDLED,
) {
    val serviceKey: String
        get() = when (kind) {
            KnowledgeKind.APP -> (listOf(name) + relatedSites).sorted().first()
            KnowledgeKind.SITE -> (listOf(name) + relatedApps).sorted().first()
        }

    fun combinedBody(): String? {
        val base = body?.trim().orEmpty()
        val notes = userNotes?.trim().orEmpty()
        return when {
            base.isEmpty() && notes.isEmpty() -> null
            notes.isEmpty() -> base
            base.isEmpty() -> "$USER_NOTES_HEADER\n$notes"
            else -> "$base\n\n$USER_NOTES_HEADER\n$notes"
        }
    }

    companion object {
        const val USER_NOTES_HEADER =
            "## 用户补充笔记（如与上方说明或当前真实屏幕冲突，以当前屏幕为准）"
    }
}
