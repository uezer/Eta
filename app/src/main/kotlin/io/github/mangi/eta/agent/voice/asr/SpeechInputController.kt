package io.github.mangi.eta.agent.voice.asr

import android.content.Context
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.voice.audio.SpeechAudioCapture
import io.github.mangi.eta.agent.voice.audio.SpeechAudioLease
import io.github.mangi.eta.agent.voice.audio.SpeechErrorCode
import io.github.mangi.eta.agent.voice.audio.SpeechFailure
import io.github.mangi.eta.agent.voice.audio.SpeechRecorder
import io.github.mangi.eta.agent.voice.audio.collectSpeechAudio
import io.github.mangi.eta.agent.voice.audio.speechFailure
import io.github.mangi.eta.agent.voice.audio.validateSpeechSettings
import io.github.mangi.eta.agent.voice.ui.EtaSpeechPhase
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.model.AsrProvider
import io.github.mangi.eta.data.model.SpeechCredentials
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.provider.SpeechModelCatalog
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

internal data class SpeechInputState(
    val phase: EtaSpeechPhase = EtaSpeechPhase.IDLE,
    val preview: String = "",
    val level: Float = 0f,
    val progress: String = "",
    val error: String? = null,
    val configureAvailable: Boolean = false,
    val holdToTalk: Boolean = false,
) {
    val active: Boolean get() = phase != EtaSpeechPhase.IDLE
}

internal class SpeechInputController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val automaticEndpoint: Boolean = false,
    private val beforeCapture: () -> Unit = {},
    private val afterCapture: () -> Unit = {},
    private val refiner: SpeechTranscriptRefiner = SpeechTranscriptRefiner(),
    private val createRecorder: () -> SpeechAudioCapture = ::SpeechRecorder,
    private val recognizeSystem: suspend (
        Context,
        SpeechSettings,
        Boolean,
        Int,
        (() -> Unit) -> Unit,
        () -> Unit,
        (Float) -> Unit,
        (String) -> Unit,
    ) -> String = ::recognizeWithSystemSpeech,
    private val recognizeStream: suspend (
        SpeechSettings,
        SpeechCredentials,
        ReceiveChannel<ByteArray>,
        () -> Unit,
        (String) -> Unit,
        () -> Unit,
        Int,
    ) -> String = ::recognizeSpeechStream,
    private val recognizeFile: suspend (
        Context,
        SpeechSettings,
        SpeechCredentials,
        ByteArray,
        (String) -> Unit,
    ) -> String = ::recognizeSpeechFile,
    private val loadSettings: suspend () -> SpeechSettings = SpeechSettingsRepository::settings,
    private val loadCredentials: suspend () -> SpeechCredentials = { SpeechSettingsRepository.credentials(context) },
    private val hasProviderDeepSeekKey: suspend () -> Boolean = {
        SpeechSettingsRepository.deepSeekProviderCredentials() != null
    },
    private val onHoldResult: ((String) -> Unit)? = null,
    private val onResult: (String) -> Unit,
) {
    private val mutableState = MutableStateFlow(SpeechInputState())
    val state = mutableState.asStateFlow()
    private var generation = 0L
    private var finishRequested = false
    private var job: Job? = null
    private var recorder: SpeechAudioCapture? = null
    private var systemFinish: (() -> Unit)? = null
    private var lease: SpeechAudioLease? = null
    private var capturing = false

    /**
     * [holdToTalk] 表示用户按住说话：松手才结束，期间的停顿不会自动发送。
     * 停顿自动发送只对构造时声明 [automaticEndpoint] 的入口生效，聊天听写始终等待用户确认。
     */
    fun start(settings: SpeechSettings? = null, credentials: SpeechCredentials? = null, holdToTalk: Boolean = false) {
        cancel()
        val session = generation
        mutableState.value = SpeechInputState(
            phase = EtaSpeechPhase.STARTING,
            progress = AppStrings.get(R.string.voice_i18n_progress_connecting, "正在连接"),
            holdToTalk = holdToTalk,
        )
        job = scope.launch(Dispatchers.Main.immediate) {
            try {
                val rawConfig = settings ?: loadSettings()
                if (!rawConfig.recognitionEnabled) {
                    if (generation == session) {
                        mutableState.value = SpeechInputState()
                    }
                    return@launch
                }
                lease = SpeechAudioLease(context) { cancel() }.also { it.acquire(playback = false) }
                val rawSecrets = credentials ?: loadCredentials()
                val (initialConfig, initialSecrets) = SpeechSettingsRepository.resolveDeepSeekFallback(rawConfig, rawSecrets)
                validateSpeechSettings(initialConfig, initialSecrets, synthesis = false)
                val endpointSilenceMs = if (automaticEndpoint && !holdToTalk) initialConfig.autoSendSilenceMs else 0

                fun update(transform: (SpeechInputState) -> SpeechInputState) {
                    scope.launch(Dispatchers.Main.immediate) {
                        if (generation == session) mutableState.value = transform(mutableState.value)
                    }
                }
                fun listeningProgress(isHold: Boolean): String = if (isHold) {
                    AppStrings.get(
                        R.string.voice_i18n_progress_hold_to_talk,
                        "松开发送，移出取消",
                    )
                } else {
                    AppStrings.get(
                        R.string.voice_i18n_progress_listening_tap_done,
                        "正在聆听，点击完成结束",
                    )
                }

                val text = if (initialConfig.asr == AsrProvider.SYSTEM) {
                    try {
                        beforeCapture()
                        capturing = true
                        try {
                            recognizeSystem(
                                context,
                                initialConfig,
                                holdToTalk,
                                endpointSilenceMs,
                                { finishCallback ->
                                    if (generation == session) systemFinish = finishCallback
                                },
                                {
                                    update {
                                        it.copy(
                                            phase = EtaSpeechPhase.LISTENING,
                                            progress = listeningProgress(it.holdToTalk),
                                        )
                                    }
                                },
                                { level -> update { it.copy(level = level) } },
                                { preview -> update { it.copy(preview = preview) } },
                            )
                        } finally {
                            systemFinish = null
                            if (generation == session) releaseCapture()
                        }
                    } catch (unavailable: SystemSpeechUnavailableException) {
                        val fallbackProvider = SpeechSettingsRepository.resolveCloudFallbackAsr(
                            initialConfig,
                            initialSecrets,
                            hasProviderDeepSeekKey = false,
                        ) ?: if (runCatching { hasProviderDeepSeekKey() }.getOrDefault(false)) {
                            AsrProvider.DEEPSEEK
                        } else {
                            throw unavailable.failure
                        }
                        AndroidAgentLogger.warn(
                            "Eta system speech unavailable; falling back to cloud ASR provider=$fallbackProvider",
                        )
                        val (fallbackConfig, fallbackSecrets) = SpeechSettingsRepository.resolveDeepSeekFallback(
                            initialConfig.copy(asr = fallbackProvider),
                            initialSecrets,
                        )
                        validateSpeechSettings(fallbackConfig, fallbackSecrets, synthesis = false)
                        update {
                            it.copy(
                                phase = EtaSpeechPhase.STARTING,
                                level = 0f,
                                progress = AppStrings.get(
                                    R.string.voice_i18n_system_asr_fallback_cloud,
                                    "系统识别不可用，已切换云端识别",
                                ),
                            )
                        }
                        runCloudRecognition(
                            session = session,
                            config = fallbackConfig,
                            secrets = fallbackSecrets,
                            endpointSilenceMs = endpointSilenceMs,
                            update = ::update,
                            listeningProgress = ::listeningProgress,
                        )
                    }
                } else {
                    runCloudRecognition(
                        session = session,
                        config = initialConfig,
                        secrets = initialSecrets,
                        endpointSilenceMs = endpointSilenceMs,
                        update = ::update,
                        listeningProgress = ::listeningProgress,
                    )
                }

                if (text.isBlank()) {
                    throw SpeechFailure(
                        SpeechErrorCode.NO_SPEECH,
                        AppStrings.get(R.string.voice_i18n_no_speech_recognized, "没有识别到语音，请重试"),
                    )
                }
                val final = refined(session, initialConfig.refineTranscript, text)
                if (generation == session) {
                    val holdMode = mutableState.value.holdToTalk
                    cancel()
                    if (holdMode && onHoldResult != null) {
                        onHoldResult(final)
                    } else {
                        onResult(final)
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) throw error
                if (generation == session) {
                    val failure = error.speechFailure()
                    AndroidAgentLogger.warn("Eta speech recognition failed: code=${failure.code} type=${error.javaClass.simpleName}")
                    cancel()
                    mutableState.value = SpeechInputState(
                        error = failure.userMessage,
                        configureAvailable = failure.code == SpeechErrorCode.CONFIGURATION ||
                            failure.code == SpeechErrorCode.CREDENTIALS ||
                            failure.code == SpeechErrorCode.AUTHENTICATION,
                    )
                }
            } finally {
                if (generation == session) cancel()
            }
        }
    }

    private suspend fun runCloudRecognition(
        session: Long,
        config: SpeechSettings,
        secrets: SpeechCredentials,
        endpointSilenceMs: Int,
        update: ((SpeechInputState) -> SpeechInputState) -> Unit,
        listeningProgress: (Boolean) -> String,
    ): String {
        val audio = createRecorder()
        recorder = audio
        return coroutineScope {
            var recording: Job? = null
            val begin = {
                if (recording == null) {
                    beforeCapture()
                    capturing = true
                    recording = launch {
                        try {
                            audio.record(
                                onReady = {
                                    update {
                                        it.copy(
                                            phase = EtaSpeechPhase.LISTENING,
                                            progress = listeningProgress(it.holdToTalk),
                                        )
                                    }
                                },
                                onLevel = { level -> update { it.copy(level = level) } },
                            )
                        } finally {
                            if (generation == session) releaseCapture()
                        }
                        update {
                            it.copy(
                                phase = EtaSpeechPhase.RECOGNIZING,
                                level = 0f,
                                progress = if (it.holdToTalk) {
                                    AppStrings.get(
                                        R.string.voice_i18n_progress_recognizing_and_sending,
                                        "正在识别并发送",
                                    )
                                } else {
                                    AppStrings.get(R.string.voice_i18n_progress_recognizing, "正在识别")
                                },
                            )
                        }
                    }
                }
                Unit
            }
            try {
                if (SpeechModelCatalog.asrCapabilities(config.asr).streaming) {
                    recognizeStream(
                        config,
                        secrets,
                        audio.frames,
                        begin,
                        { preview -> update { it.copy(preview = preview) } },
                        { audio.finish() },
                        endpointSilenceMs,
                    )
                } else {
                    begin()
                    val wav = withTimeout(65_000) { collectSpeechAudio(audio.frames) }
                    // 关闭通道可能同步唤醒收集器，旧会话不能在取消传播完成前启动请求。
                    coroutineContext.ensureActive()
                    if (generation != session) throw CancellationException("Speech session replaced")
                    recognizeFile(context, config, secrets, wav) { progress ->
                        update { it.copy(phase = EtaSpeechPhase.RECOGNIZING, progress = progress) }
                    }
                }
            } finally {
                audio.cancel()
                recording?.cancel()
            }
        }
    }

    /** 纠错失败不影响交付；只有纠错仍属于当前会话时才展示进度。 */
    private suspend fun refined(session: Long, refineTranscript: Boolean, text: String): String {
        if (!refineTranscript || generation != session) return text
        mutableState.value = mutableState.value.copy(
            phase = EtaSpeechPhase.RECOGNIZING,
            preview = text,
            progress = AppStrings.get(R.string.voice_i18n_progress_refining, "正在校对"),
            level = 0f,
        )
        return try {
            refiner.refine(text)
        } catch (error: Exception) {
            if (error is CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) throw error
            val failure = error.speechFailure()
            AndroidAgentLogger.warn("Eta speech refine skipped: code=${failure.code} type=${error.javaClass.simpleName}")
            text
        }
    }

    fun finish() {
        if (!mutableState.value.active || finishRequested) return
        finishRequested = true
        if (mutableState.value.phase == EtaSpeechPhase.STARTING) { cancel(); return }
        systemFinish?.invoke() ?: recorder?.finish()
        val progressText = if (mutableState.value.holdToTalk) {
            AppStrings.get(R.string.voice_i18n_progress_recognizing_and_sending, "正在识别并发送")
        } else {
            AppStrings.get(R.string.voice_i18n_progress_recognizing, "正在识别")
        }
        mutableState.value = mutableState.value.copy(phase = EtaSpeechPhase.RECOGNIZING, progress = progressText, level = 0f)
    }

    fun cancel() {
        generation++
        finishRequested = false
        // 先取消识别协程，避免关闭录音通道被当作正常录音完成而提交请求。
        job?.cancel(); job = null
        systemFinish = null
        recorder?.cancel(); recorder = null
        releaseCapture()
        lease?.close(); lease = null
        mutableState.value = SpeechInputState()
    }

    private fun releaseCapture() {
        if (capturing) afterCapture()
        capturing = false
    }
}
