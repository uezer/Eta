package io.github.mangi.eta.voicecall

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import io.github.mangi.eta.agent.model.AgentMessage
import io.github.mangi.eta.agent.model.provider.ProviderClientFactory
import io.github.mangi.eta.agent.model.provider.ProviderRequest
import io.github.mangi.eta.agent.model.provider.ProviderRequestPurpose
import io.github.mangi.eta.agent.runtime.AgentRunController
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

enum class VoiceCallShape(val zhLabel: String) { Web("连接中"), Globe("待机"), Wave("声波"), Orbits("办事") }

data class VoiceCallUiState(
    val active: Boolean = false,
    val startedAtMs: Long? = null,
    val shape: VoiceCallShape = VoiceCallShape.Globe,
    val audioLevel: Float = 0f,
    val muted: Boolean = false,
    val speakerOn: Boolean = true,
    val listening: Boolean = false,
    val speaking: Boolean = false,
    val thinking: Boolean = false,
    val hasMicPermission: Boolean = false,
    val statusText: String = "未在通话中",
    val partialTranscript: String = "",
    val captions: List<String> = emptyList(),
)

fun interface VoiceCallLlmResponder { suspend fun reply(history: List<Pair<String, String>>): Result<String> }

internal object EtaVoiceCallLlmResponder : VoiceCallLlmResponder {
    override suspend fun reply(history: List<Pair<String, String>>): Result<String> = withContext(Dispatchers.IO) {
        val baseConfig = RuntimeConfigRepository.currentRuntimeConfig()
            ?: return@withContext Result.failure(IllegalStateException("尚未配置主模型，请先在模型设置中配置 API"))
        val sysPrompt = "你是 Eta 实时语音助手。请用自然、口语化、简短的中文回复用户（每次 1-3 句话），不要输出 Markdown 符号或代码块，便于语音直接朗读。"
        val config = baseConfig.copy(systemPrompt = sysPrompt)
        val messages = buildList<AgentMessage> {
            add(AgentMessage.system(sysPrompt))
            history.takeLast(12).forEach { (r, c) ->
                when (r) {
                    "assistant" -> add(AgentMessage.assistant(content = c))
                    "system" -> add(AgentMessage.system(c))
                    else -> add(AgentMessage.userText(c))
                }
            }
        }
        val request = ProviderRequest(config, messages, emptyList(), "eta-voice-call", ProviderRequestPurpose.CHAT)
        try {
            val response = runInterruptible { ProviderClientFactory.getClient(config).complete(request, AgentRunController()) }
            val text = response.assistantMessage.textContent.trim()
            if (text.isBlank()) Result.failure(IllegalStateException("模型返回空回复")) else Result.success(text)
        } catch (ce: CancellationException) { throw ce } catch (e: Throwable) { Result.failure(e) }
    }
}

object VoiceCallSessionHolder {
    private val _state = MutableStateFlow(VoiceCallUiState())
    val state: StateFlow<VoiceCallUiState> = _state.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler: Handler? by lazy { runCatching { Looper.getMainLooper()?.let { Handler(it) } }.getOrNull() }
    private val history = mutableListOf<Pair<String, String>>()
    @Volatile private var appContext: Context? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var activeReplyJob: Job? = null
    var llmResponder: VoiceCallLlmResponder = EtaVoiceCallLlmResponder

    fun startCall(context: Context? = null) {
        context?.applicationContext?.let { appContext = it }
        val ctx = appContext
        val micGranted = ctx != null && ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        history.clear()
        _state.value = VoiceCallUiState(
            active = true, startedAtMs = System.currentTimeMillis(), shape = VoiceCallShape.Web,
            hasMicPermission = micGranted,
            statusText = if (micGranted) "正在接通…" else "在听你说（可先打字或授予麦克风权限）",
        )
        if (ctx != null) {
            applySpeakerRoute(ctx, true); initTts(ctx)
            if (micGranted) startListeningLoop() else _state.update { it.copy(shape = VoiceCallShape.Globe) }
        } else {
            _state.update { it.copy(shape = VoiceCallShape.Globe, statusText = "在听你说") }
        }
    }

    fun onMicPermissionGranted(context: Context) {
        appContext = context.applicationContext
        _state.update { it.copy(hasMicPermission = true) }
        if (_state.value.active && !_state.value.muted) startListeningLoop()
    }

    fun setShape(shape: VoiceCallShape, level: Float = if (shape == VoiceCallShape.Wave) 0.55f else 0.08f) {
        _state.update { it.copy(shape = shape, audioLevel = level) }
    }

    fun toggleMute() {
        val nextMuted = !_state.value.muted
        _state.update { it.copy(muted = nextMuted, audioLevel = if (nextMuted) 0f else it.audioLevel, statusText = if (nextMuted) "已静音" else "在听你说") }
        if (nextMuted) stopRecognizer() else if (_state.value.active && _state.value.hasMicPermission) startListeningLoop()
    }

    fun toggleSpeaker() {
        val next = !_state.value.speakerOn
        _state.update { it.copy(speakerOn = next) }
        appContext?.let { applySpeakerRoute(it, next) }
    }

    fun interruptSpeaking() {
        activeReplyJob?.cancel(); runCatching { tts?.stop() }
        _state.update { it.copy(speaking = false, thinking = false, shape = VoiceCallShape.Globe, audioLevel = 0f, statusText = "在听你说") }
        if (_state.value.active && !_state.value.muted && _state.value.hasMicPermission) startListeningLoop()
    }

    fun submitUserUtterance(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || !_state.value.active) return
        interruptSpeaking()
        history += "user" to clean
        _state.update { it.copy(partialTranscript = "", thinking = true, shape = VoiceCallShape.Orbits, statusText = "在想…", captions = it.captions + "你：$clean") }
        activeReplyJob = scope.launch {
            val replyText = llmResponder.reply(history.toList()).getOrElse { it.message ?: "暂时无法连接到模型，请稍后再试。" }
            history += "assistant" to replyText
            _state.update { it.copy(thinking = false, speaking = true, shape = VoiceCallShape.Wave, audioLevel = 0.42f, statusText = "Eta 在说", captions = it.captions + "Eta：$replyText") }
            speakText(replyText)
        }
    }

    fun endCall() {
        activeReplyJob?.cancel(); stopRecognizer(); runCatching { tts?.stop() }
        _state.update { it.copy(active = false, listening = false, speaking = false, thinking = false, shape = VoiceCallShape.Globe, audioLevel = 0f, partialTranscript = "", statusText = "通话已结束") }
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        return "%d:%02d".format(Locale.US, totalSec / 60L, totalSec % 60L)
    }

    private fun startListeningLoop() {
        val ctx = appContext ?: return
        val handler = mainHandler ?: return
        handler.post {
            if (!_state.value.active || _state.value.muted) return@post
            if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
                _state.update { it.copy(shape = VoiceCallShape.Globe, listening = false, statusText = "系统语音识别不可用，可点击键盘打字") }
                return@post
            }
            stopRecognizerLocked()
            val sr = SpeechRecognizer.createSpeechRecognizer(ctx)
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { _state.update { it.copy(listening = true, shape = VoiceCallShape.Globe, statusText = "在听你说") } }
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) {
                    if (_state.value.muted || !_state.value.active) return
                    val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _state.update { s -> s.copy(audioLevel = norm, shape = if (norm > 0.12f) VoiceCallShape.Wave else VoiceCallShape.Globe) }
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { _state.update { it.copy(listening = false, audioLevel = 0f) } }
                override fun onError(error: Int) {
                    _state.update { it.copy(listening = false, audioLevel = 0f) }
                    if (_state.value.active && !_state.value.muted && !_state.value.speaking && !_state.value.thinking) handler.postDelayed({ startListeningLoop() }, 600L)
                }
                override fun onResults(results: Bundle?) {
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                    if (spoken.isNotEmpty()) submitUserUtterance(spoken) else if (_state.value.active && !_state.value.muted) handler.postDelayed({ startListeningLoop() }, 400L)
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotEmpty()) _state.update { it.copy(partialTranscript = partial) }
                }
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            }
            speechRecognizer = sr
            runCatching { sr.startListening(intent) }
        }
    }

    private fun stopRecognizer() { mainHandler?.post { stopRecognizerLocked() } }
    private fun stopRecognizerLocked() { runCatching { speechRecognizer?.cancel(); speechRecognizer?.destroy() }; speechRecognizer = null }

    private fun initTts(ctx: Context) {
        if (tts != null) return
        var engine: TextToSpeech? = null
        engine = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.language = Locale.SIMPLIFIED_CHINESE
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) {
                        _state.update { it.copy(speaking = false, shape = VoiceCallShape.Globe, audioLevel = 0f, statusText = "在听你说") }
                        if (_state.value.active && !_state.value.muted && _state.value.hasMicPermission) startListeningLoop()
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { _state.update { it.copy(speaking = false, shape = VoiceCallShape.Globe, audioLevel = 0f, statusText = "在听你说") } }
                })
                ttsReady = true
            }
        }
        tts = engine
    }

    private fun speakText(text: String) {
        if (!ttsReady || tts == null) { _state.update { it.copy(speaking = false, shape = VoiceCallShape.Globe, audioLevel = 0f, statusText = "在听你说") }; return }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vc-${UUID.randomUUID()}")
    }

    private fun applySpeakerRoute(ctx: Context, speakerOn: Boolean) {
        runCatching {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION") am.isSpeakerphoneOn = speakerOn
        }
    }
}
