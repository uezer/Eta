/*
 * Clean-slate Phase 5 (G1) Personal Agent models & atomic persistence,
 * designed 1:1 after Mika core/personal/PersonalAgent.kt & FilePersonalStore.
 */
package io.github.mangi.eta.personal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

private val REPLY_METADATA_REGEX = Regex(
    """^\s*(?:(?:\[发送时间[：:][^\[\]\r\n]+(?:\[[^\]\r\n]+\])?\]|任务(?:已受理|结果)[ \t]*\[[^\]\r\n]+\][：:]?|任务已受理(?:[：:，,。！!]|(?=\r?\n|$)))\s*)+""",
)

internal fun stripPersonalReplyMetadata(text: String): String = REPLY_METADATA_REGEX.replaceFirst(text, "")

class PersonalSystemException(val systemType: String, message: String) : IllegalArgumentException(message)

@Serializable
data class PersonalMessage(
    val id: String,
    val role: String,
    val text: String,
    val at: Long,
    val taskId: String? = null,
    val handled: Boolean = true,
    val error: Boolean = false,
    val systemType: String? = null,
) {
    fun conversationText(): String = if (role == "assistant") stripPersonalReplyMetadata(text) else text
}

@Serializable
data class PersonalTask(
    val id: String,
    val conversationId: String,
    val title: String,
    val goal: String,
    val sourceId: String,
    val at: Long,
    val status: String = "queued",
    val detail: String = "",
    val result: String? = null,
    val delivered: Boolean = false,
    val detailSystemType: String? = null,
    val resultSystemType: String? = null,
) {
    val terminal: Boolean
        get() = status in TERMINAL_STATUSES

    val needsRefresh: Boolean
        get() = !terminal || !delivered

    private companion object {
        val TERMINAL_STATUSES = setOf("completed", "failed", "cancelled", "partial")
    }
}

@Serializable
data class PersonalState(
    val messages: List<PersonalMessage> = emptyList(),
    val tasks: List<PersonalTask> = emptyList(),
    val summary: String = "",
    val covered: Int = 0,
)

interface PersonalStore {
    val state: StateFlow<PersonalState>
    fun update(change: (PersonalState) -> PersonalState)
}

class InMemoryPersonalStore(initial: PersonalState = PersonalState()) : PersonalStore {
    private val _state = MutableStateFlow(initial)
    override val state: StateFlow<PersonalState> = _state.asStateFlow()

    @Synchronized
    override fun update(change: (PersonalState) -> PersonalState) {
        val next = change(_state.value)
        if (next != _state.value) {
            _state.value = next
        }
    }
}

class FilePersonalStore(private val file: File) : PersonalStore {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val _state = MutableStateFlow(loadInitial())
    override val state: StateFlow<PersonalState> = _state.asStateFlow()

    private fun loadInitial(): PersonalState {
        if (!file.exists()) return PersonalState()
        return runCatching {
            json.decodeFromString<PersonalState>(file.readText(Charsets.UTF_8))
        }.getOrElse {
            runCatching {
                val backup = File(file.parentFile, "${file.name}.unreadable-${System.currentTimeMillis()}")
                file.copyTo(backup, overwrite = false)
            }
            PersonalState(
                messages = listOf(
                    PersonalMessage(
                        id = UUID.randomUUID().toString(),
                        role = "assistant",
                        text = "历史记录暂时无法读取，原文件已保留备份。你可以继续聊。",
                        at = System.currentTimeMillis(),
                        error = true,
                        systemType = "history_unreadable",
                    ),
                ),
            )
        }
    }

    @Synchronized
    override fun update(change: (PersonalState) -> PersonalState) {
        val next = change(_state.value)
        if (next == _state.value) return
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(next), Charsets.UTF_8)
        runCatching {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }.onFailure {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        _state.value = next
    }
}

interface PersonalActions {
    fun startTask(conversationId: String, goal: String)
    fun reviseTask(conversationId: String, instruction: String): String
    fun cancelTask(conversationId: String): String
    fun remember(text: String, quote: String): String
    fun readMemory(): String
}
