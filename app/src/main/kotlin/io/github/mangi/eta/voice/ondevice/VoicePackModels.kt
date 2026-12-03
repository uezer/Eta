package io.github.mangi.eta.voice.ondevice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.security.MessageDigest

enum class VoicePackKind(val label: String) { ASR("语音识别"), TTS("语音合成") }

data class VoicePackEntry(
    val id: String,
    val displayName: String,
    val kind: VoicePackKind,
    val languages: List<String>,
    val totalBytes: Long,
    val license: String,
    val recommended: Boolean = false,
    val downloadUrl: String,
    val mirrorUrl: String,
    val sha256: String = "",
)

enum class VoicePackStage { IDLE, DOWNLOADING, VERIFYING, INSTALLED, FAILED }

data class VoicePackDownloadProgress(
    val packId: String,
    val stage: VoicePackStage = VoicePackStage.IDLE,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val error: String? = null,
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
}

sealed interface VoicePackPreflight {
    data object Ready : VoicePackPreflight
    data class ConfirmMetered(val bytes: Long) : VoicePackPreflight
    data class NoSpace(val needed: Long, val free: Long) : VoicePackPreflight
}

object VoicePackCatalog {
    val packs: List<VoicePackEntry> = listOf(
        VoicePackEntry("sherpa-paraformer-zh", "中文离线识别（Paraformer）", VoicePackKind.ASR, listOf("zh-CN"), 168L * 1024L * 1024L, "Apache-2.0", true,
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-paraformer-bilingual-zh-en.tar.bz2",
            "https://gh-proxy.com/https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-paraformer-bilingual-zh-en.tar.bz2"),
        VoicePackEntry("sherpa-vits-zh-aishell3", "中文离线朗读（VITS AISHELL3）", VoicePackKind.TTS, listOf("zh-CN"), 84L * 1024L * 1024L, "Apache-2.0", true,
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-icefall-zh-aishell3.tar.bz2",
            "https://gh-proxy.com/https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-icefall-zh-aishell3.tar.bz2"),
        VoicePackEntry("sherpa-whisper-tiny-en", "英文轻量识别（Whisper Tiny）", VoicePackKind.ASR, listOf("en-US"), 75L * 1024L * 1024L, "MIT", false,
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-tiny.en.tar.bz2",
            "https://gh-proxy.com/https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-tiny.en.tar.bz2"),
        VoicePackEntry("sherpa-vits-piper-en", "英文自然朗读（Piper Lessac）", VoicePackKind.TTS, listOf("en-US"), 64L * 1024L * 1024L, "MIT", false,
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-medium.tar.bz2",
            "https://gh-proxy.com/https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-lessac-medium.tar.bz2"),
    )
}

class VoicePackStore(private val rootDir: File) {
    private val _installed = MutableStateFlow<Set<String>>(emptySet())
    val installed: StateFlow<Set<String>> = _installed.asStateFlow()
    private val _activePackId = MutableStateFlow<String?>(null)
    val activePackId: StateFlow<String?> = _activePackId.asStateFlow()
    private val _mirrorEnabled = MutableStateFlow(true)
    val mirrorEnabled: StateFlow<Boolean> = _mirrorEnabled.asStateFlow()

    init { refresh() }
    fun packFile(packId: String): File = File(rootDir, "$packId.pack")

    fun refresh() {
        rootDir.mkdirs()
        val found = VoicePackCatalog.packs.filter { packFile(it.id).let { f -> f.exists() && f.length() > 0L } }.map { it.id }.toSet()
        _installed.value = found
        if (_activePackId.value !in found) _activePackId.value = found.firstOrNull()
    }

    fun setMirrorEnabled(enabled: Boolean) { _mirrorEnabled.value = enabled }
    fun setActive(packId: String) { if (packId in _installed.value) _activePackId.value = packId }
    fun delete(packId: String) { packFile(packId).delete(); refresh() }
    fun installDebugLocalPack(entry: VoicePackEntry) {
        rootDir.mkdirs()
        packFile(entry.id).writeText("eta-debug-voicepack:${entry.id}", Charsets.UTF_8)
        refresh()
        _activePackId.value = entry.id
    }

    companion object {
        fun sha256Of(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
