package io.github.mangi.eta.agent.checklist

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class ChecklistRevision(
    val version: Int,
    val title: String,
    val body: String,
    val savedAtMs: Long,
)

internal data class ChecklistChanges(
    val added: List<String>,
    val removed: List<String>,
    val reordered: Boolean,
)

internal object ChecklistEngine {
    const val MAX_REVISIONS = 10
    private val json = Json { ignoreUnknownKeys = true }

    fun encodeRevisions(revisions: List<ChecklistRevision>): String =
        json.encodeToString(revisions.take(MAX_REVISIONS))

    fun decodeRevisions(raw: String): List<ChecklistRevision> =
        runCatching { json.decodeFromString<List<ChecklistRevision>>(raw) }.getOrDefault(emptyList())

    fun appendRevision(
        existing: List<ChecklistRevision>,
        title: String,
        body: String,
        nowMs: Long,
    ): List<ChecklistRevision> {
        val nextVersion = (existing.firstOrNull()?.version ?: 0) + 1
        val revision = ChecklistRevision(
            version = nextVersion,
            title = title.trim(),
            body = body.trim(),
            savedAtMs = nowMs,
        )
        return (listOf(revision) + existing).take(MAX_REVISIONS)
    }

    fun diff(before: String, after: String): ChecklistChanges {
        fun nonBlankLines(text: String): List<String> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        fun excess(first: List<String>, second: List<String>): List<String> {
            val counts = second.groupingBy { it }.eachCount().toMutableMap()
            return first.filter { line ->
                val count = counts[line] ?: 0
                if (count > 0) {
                    counts[line] = count - 1
                    false
                } else {
                    true
                }
            }
        }
        val a = nonBlankLines(before)
        val b = nonBlankLines(after)
        val added = excess(b, a)
        val removed = excess(a, b)
        return ChecklistChanges(
            added = added,
            removed = removed,
            reordered = a != b && added.isEmpty() && removed.isEmpty(),
        )
    }

    fun buildMergeUpdatePrompt(title: String, currentBody: String, addition: String): String = buildString {
        appendLine("请基于以下已有清单，把新增信息合并更新进去（去重、保持条目清晰，并保留原有未变动条目）：")
        appendLine()
        appendLine("【清单名称】$title")
        appendLine("【当前内容】")
        appendLine(currentBody.trim())
        appendLine()
        appendLine("【追加信息】")
        append(addition.trim())
    }
}
