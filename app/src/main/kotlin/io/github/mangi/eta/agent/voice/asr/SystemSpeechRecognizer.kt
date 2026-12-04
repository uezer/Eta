package io.github.mangi.eta.agent.voice.asr

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.voice.audio.SpeechErrorCode
import io.github.mangi.eta.agent.voice.audio.SpeechFailure
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.model.SpeechSettings
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

internal data class SystemSpeechCapability(
    val available: Boolean,
    val onDevice: Boolean,
    val externalServices: List<ComponentName>,
)

internal class SystemSpeechUnavailableException(
    val failure: SpeechFailure,
) : Exception(failure.userMessage)

internal object SystemSpeechRecognizer {
    private const val ERROR_TOO_MANY_REQUESTS = 10
    private const val ERROR_SERVER_DISCONNECTED = 11
    private const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
    private const val ERROR_LANGUAGE_UNAVAILABLE = 13

    fun capability(context: Context): SystemSpeechCapability {
        val appContext = context.applicationContext
        val onDevice = runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) }
            .getOrDefault(false)
        val externalServices = resolveExternalServices(appContext)
        val online = runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }
            .getOrDefault(false) && externalServices.isNotEmpty()
        return SystemSpeechCapability(
            available = onDevice || online,
            onDevice = onDevice,
            externalServices = externalServices,
        )
    }

    fun create(context: Context): SpeechRecognizer? {
        val appContext = context.applicationContext
        resolveExternalService(appContext)?.let { component ->
            return SpeechRecognizer.createSpeechRecognizer(appContext, component)
        }
        return if (SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
        } else {
            null
        }
    }

    internal fun resolveExternalService(context: Context): ComponentName? =
        resolveExternalServices(context).firstOrNull()

    internal fun resolveExternalServices(context: Context): List<ComponentName> {
        val configured = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                VOICE_RECOGNITION_SERVICE,
            )?.let(ComponentName::unflattenFromString)
        }.getOrNull()
        val services = runCatching {
            context.packageManager.queryIntentServices(
                Intent(RecognitionService.SERVICE_INTERFACE),
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
            )
        }.getOrDefault(emptyList())
        return selectExternalServices(services, context.packageName, configured)
    }

    internal fun selectExternalService(
        services: List<ResolveInfo>,
        ownPackage: String,
        configured: ComponentName?,
    ): ComponentName? = selectExternalServices(services, ownPackage, configured).firstOrNull()

    internal fun selectExternalServices(
        services: List<ResolveInfo>,
        ownPackage: String,
        configured: ComponentName?,
    ): List<ComponentName> = services
        .asSequence()
        .mapNotNull { it.serviceInfo }
        .filter {
            it.packageName != ownPackage && it.exported && it.enabled &&
                it.applicationInfo?.enabled != false
        }
        .filter {
            val component = ComponentName(it.packageName, it.name)
            component == configured ||
                it.permission == "android.permission.BIND_SPEECH_RECOGNITION_SERVICE"
        }
        .sortedWith(
            compareByDescending<android.content.pm.ServiceInfo> {
                ComponentName(it.packageName, it.name) == configured
            }.thenByDescending {
                (it.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0
            },
        )
        .map { ComponentName(it.packageName, it.name) }
        .toList()

    /**
     * 归一化识别语言标签（对齐 Mika：去掉 zh-Hans-CN 中的脚本子标签，输出 zh-CN / en-US 等标准 BCP-47）。
     */
    internal fun resolveLanguageTag(configuredLanguage: String, defaultLocale: Locale = Locale.getDefault()): String {
        val trimmed = configuredLanguage.trim()
        val locale = if (trimmed.isNotEmpty()) Locale.forLanguageTag(trimmed) else defaultLocale
        val language = locale.language.ifBlank { defaultLocale.language }.ifBlank { "zh" }
        val country = locale.country.ifBlank {
            when (language.lowercase(Locale.ROOT)) {
                "zh" -> "CN"
                "en" -> "US"
                "ja" -> "JP"
                "ko" -> "KR"
                else -> ""
            }
        }
        return if (country.isNotEmpty()) "$language-$country" else language
    }

    /**
     * 将系统 SpeechRecognizer 错误码映射为 Eta 的 SpeechFailure；
     * 返回 null 表示本段未听到语音（ERROR_NO_MATCH / ERROR_SPEECH_TIMEOUT）。
     */
    internal fun mapError(
        code: Int,
        hasOwnRecordAudioPermission: Boolean = false,
    ): SpeechFailure? = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
        -> null
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechFailure(
            SpeechErrorCode.PERMISSION,
            if (hasOwnRecordAudioPermission) {
                "系统语音识别服务缺少录音权限，请在系统设置中检查语音识别服务应用的麦克风权限"
            } else {
                AppStrings.get(R.string.voice_i18n_mic_permission_required, "请允许 Eta 使用麦克风")
            },
        )
        SpeechRecognizer.ERROR_AUDIO -> SpeechFailure(
            SpeechErrorCode.AUDIO,
            AppStrings.get(R.string.voice_i18n_system_asr_audio_error, "系统麦克风录音失败，请重试"),
        )
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_SERVER,
        ERROR_SERVER_DISCONNECTED,
        -> SpeechFailure(
            SpeechErrorCode.NETWORK,
            AppStrings.get(R.string.voice_i18n_network_unavailable, "无法连接语音服务，请检查网络"),
        )
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
        ERROR_TOO_MANY_REQUESTS,
        -> SpeechFailure(
            SpeechErrorCode.RATE_LIMITED,
            AppStrings.get(R.string.voice_i18n_system_asr_busy, "系统语音识别正忙，请稍后重试"),
        )
        else -> SpeechFailure(
            SpeechErrorCode.CONFIGURATION,
            AppStrings.get(
                R.string.voice_i18n_system_asr_unavailable,
                "当前设备的系统内置语音识别不可用，请在语音设置中配置云端识别服务",
            ),
        )
    }

    /**
     * 当系统内置识别尚未听到任何文字就报服务级/语言级不可用错误时，允许回退到外部服务或已配置的云端 ASR。
     */
    internal fun isFallbackEligibleError(code: Int): Boolean = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
        SpeechRecognizer.ERROR_AUDIO,
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
        ERROR_TOO_MANY_REQUESTS,
        -> false
        SpeechRecognizer.ERROR_CLIENT,
        ERROR_LANGUAGE_NOT_SUPPORTED,
        ERROR_LANGUAGE_UNAVAILABLE,
        -> true
        else -> mapError(code)?.code == SpeechErrorCode.CONFIGURATION
    }

    private const val VOICE_RECOGNITION_SERVICE = "voice_recognition_service"
}

/**
 * 通过 Android 系统内置 SpeechRecognizer 执行实时流式识别（对齐 Mika `SystemSpeechSession`）：
 * 优先本机离线识别，失败时自动切换外部系统识别服务；若仍不可用且未听到语音，抛出 [SystemSpeechUnavailableException]
 * 供 [SpeechInputController] 自动回退至已配置的云端 ASR。
 */
internal suspend fun recognizeWithSystemSpeech(
    context: Context,
    settings: SpeechSettings,
    holdToTalk: Boolean,
    endpointSilenceMs: Int,
    registerFinish: (() -> Unit) -> Unit,
    onReady: () -> Unit,
    onLevel: (Float) -> Unit,
    onPreview: (String) -> Unit,
): String {
    val appContext = context.applicationContext
    val capability = SystemSpeechRecognizer.capability(appContext)
    if (!capability.available) {
        throw SystemSpeechUnavailableException(
            SpeechFailure(
                SpeechErrorCode.CONFIGURATION,
                AppStrings.get(
                    R.string.voice_i18n_system_asr_unavailable,
                    "当前设备的系统内置语音识别不可用，请在语音设置中配置云端识别服务",
                ),
            ),
        )
    }
    val languageTag = SystemSpeechRecognizer.resolveLanguageTag(settings.language)
    val mainHandler = Handler(Looper.getMainLooper())
    val deferred = CompletableDeferred<String>()
    val completedSegments = StringBuilder()
    var latestPartial = ""
    var recognizer: SpeechRecognizer? = null
    var usingOnDevice = false
    var serviceIndex = 0
    var finishing = false
    var answered = false
    var readyNotified = false
    val externalServices = capability.externalServices

    fun currentTranscript(): String {
        val base = completedSegments.toString().trim()
        val partial = latestPartial.trim()
        return when {
            base.isEmpty() -> partial
            partial.isEmpty() -> base
            else -> "$base $partial"
        }
    }

    lateinit var startAttempt: (Boolean) -> Unit
    lateinit var silenceRunnable: Runnable
    lateinit var finalWaitRunnable: Runnable

    fun teardownOnMain() {
        mainHandler.removeCallbacks(silenceRunnable)
        mainHandler.removeCallbacks(finalWaitRunnable)
        val rec = recognizer
        recognizer = null
        usingOnDevice = false
        rec?.let { runCatching { it.destroy() } }
    }

    fun completeText(text: String) {
        teardownOnMain()
        deferred.complete(text.trim())
    }

    fun failWith(throwable: Throwable) {
        teardownOnMain()
        deferred.completeExceptionally(throwable)
    }

    silenceRunnable = Runnable {
        if (deferred.isCompleted) return@Runnable
        val heard = currentTranscript().isNotBlank()
        if (!answered && !finishing) {
            if (usingOnDevice && externalServices.isNotEmpty()) {
                startAttempt(false)
                return@Runnable
            }
            if (!usingOnDevice && serviceIndex + 1 < externalServices.size) {
                serviceIndex++
                startAttempt(false)
                return@Runnable
            }
        }
        if (answered || heard) {
            completeText(currentTranscript())
        } else {
            failWith(
                SystemSpeechUnavailableException(
                    SpeechFailure(
                        SpeechErrorCode.CONFIGURATION,
                        AppStrings.get(
                            R.string.voice_i18n_system_asr_no_response,
                            "系统语音识别服务未响应，请重试或在语音设置中切换云端服务",
                        ),
                    ),
                ),
            )
        }
    }

    finalWaitRunnable = Runnable {
        if (deferred.isCompleted) return@Runnable
        val text = currentTranscript()
        if (answered || text.isNotBlank()) {
            completeText(text)
        } else {
            failWith(
                SystemSpeechUnavailableException(
                    SpeechFailure(
                        SpeechErrorCode.CONFIGURATION,
                        AppStrings.get(
                            R.string.voice_i18n_system_asr_no_response,
                            "系统语音识别服务未响应，请重试或在语音设置中切换云端服务",
                        ),
                    ),
                ),
            )
        }
    }

    fun buildIntent(onDeviceMode: Boolean): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        if (onDeviceMode) {
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        if (endpointSilenceMs > 0) {
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, endpointSilenceMs.toLong())
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, endpointSilenceMs.toLong())
        }
    }

    fun listenOnMain(rec: SpeechRecognizer, onDeviceMode: Boolean) {
        mainHandler.removeCallbacks(silenceRunnable)
        mainHandler.postDelayed(silenceRunnable, NO_RESPONSE_TIMEOUT_MS)
        runCatching { rec.startListening(buildIntent(onDeviceMode)) }.onFailure {
            if (!answered && onDeviceMode && externalServices.isNotEmpty()) {
                startAttempt(false)
            } else {
                failWith(
                    SystemSpeechUnavailableException(
                        SpeechFailure(
                            SpeechErrorCode.CONFIGURATION,
                            AppStrings.get(
                                R.string.voice_i18n_system_asr_unavailable,
                                "当前设备的系统内置语音识别不可用，请在语音设置中配置云端识别服务",
                            ),
                        ),
                    ),
                )
            }
        }
    }

    startAttempt = { preferOnDevice ->
        teardownOnMain()
        answered = false
        val rec = if (preferOnDevice && capability.onDevice) {
            runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext) }.getOrNull()
        } else {
            val component = externalServices.getOrNull(serviceIndex)
            runCatching {
                if (component != null) {
                    SpeechRecognizer.createSpeechRecognizer(appContext, component)
                } else {
                    SpeechRecognizer.createSpeechRecognizer(appContext)
                }
            }.getOrNull()
        }
        if (rec == null) {
            if (preferOnDevice && externalServices.isNotEmpty()) {
                startAttempt(false)
            } else {
                failWith(
                    SystemSpeechUnavailableException(
                        SpeechFailure(
                            SpeechErrorCode.CONFIGURATION,
                            AppStrings.get(
                                R.string.voice_i18n_system_asr_unavailable,
                                "当前设备的系统内置语音识别不可用，请在语音设置中配置云端识别服务",
                            ),
                        ),
                    ),
                )
            }
        } else {
            usingOnDevice = preferOnDevice && capability.onDevice
            recognizer = rec
            rec.setRecognitionListener(
                object : RecognitionListener {
                    private fun isCurrent(): Boolean = recognizer === rec && !deferred.isCompleted

                    private fun markHeard() {
                        answered = true
                        mainHandler.removeCallbacks(silenceRunnable)
                        if (!readyNotified) {
                            readyNotified = true
                            onReady()
                        }
                    }

                    override fun onReadyForSpeech(params: Bundle?) {
                        if (isCurrent()) markHeard()
                    }

                    override fun onBeginningOfSpeech() {
                        if (isCurrent()) markHeard()
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        if (!isCurrent()) return
                        markHeard()
                        onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {
                        if (isCurrent()) markHeard()
                    }

                    override fun onEndOfSpeech() {
                        if (isCurrent()) markHeard()
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {
                        if (isCurrent()) markHeard()
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        if (!isCurrent()) return
                        markHeard()
                        val text = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        if (text.isNotBlank()) {
                            latestPartial = text
                            onPreview(currentTranscript())
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        if (!isCurrent()) return
                        markHeard()
                        val text = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                            .trim()
                        if (text.isNotBlank()) {
                            if (completedSegments.isNotEmpty()) completedSegments.append(' ')
                            completedSegments.append(text)
                            latestPartial = ""
                            onPreview(currentTranscript())
                        }
                        val autoSubmit = endpointSilenceMs > 0 && !holdToTalk
                        if (finishing || autoSubmit) {
                            completeText(currentTranscript())
                        } else {
                            // 按住说话或手动点击完成模式下，单句结束后继续聆听下一段。
                            mainHandler.post { if (isCurrent()) listenOnMain(rec, usingOnDevice) }
                        }
                    }

                    override fun onError(error: Int) {
                        if (!isCurrent()) return
                        val heard = currentTranscript().isNotBlank()
                        if (!heard && SystemSpeechRecognizer.isFallbackEligibleError(error)) {
                            if (usingOnDevice && externalServices.isNotEmpty()) {
                                startAttempt(false)
                                return
                            }
                            if (!usingOnDevice && serviceIndex + 1 < externalServices.size) {
                                serviceIndex++
                                startAttempt(false)
                                return
                            }
                        }
                        val hasOwnMicPermission = appContext.checkSelfPermission(
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                        val mapped = SystemSpeechRecognizer.mapError(
                            code = error,
                            hasOwnRecordAudioPermission = hasOwnMicPermission,
                        )
                        when {
                            mapped == null && !finishing && (holdToTalk || endpointSilenceMs == 0) -> {
                                markHeard()
                                mainHandler.postDelayed(
                                    { if (isCurrent() && !finishing) listenOnMain(rec, usingOnDevice) },
                                    180L,
                                )
                            }
                            mapped == null || heard -> completeText(currentTranscript())
                            finishing && error == SpeechRecognizer.ERROR_CLIENT -> completeText(currentTranscript())
                            SystemSpeechRecognizer.isFallbackEligibleError(error) ->
                                failWith(SystemSpeechUnavailableException(mapped))
                            else -> failWith(mapped)
                        }
                    }
                },
            )
            listenOnMain(rec, usingOnDevice)
        }
    }

    registerFinish {
        mainHandler.post {
            if (deferred.isCompleted || finishing) return@post
            finishing = true
            runCatching { recognizer?.stopListening() }.onFailure {
                completeText(currentTranscript())
            }
            if (!deferred.isCompleted) {
                mainHandler.postDelayed(finalWaitRunnable, FINAL_WAIT_TIMEOUT_MS)
            }
        }
    }

    mainHandler.post {
        startAttempt(capability.onDevice)
    }

    return try {
        deferred.await()
    } catch (cancel: CancellationException) {
        mainHandler.post {
            runCatching { recognizer?.cancel() }
            teardownOnMain()
        }
        throw cancel
    }
}

private const val NO_RESPONSE_TIMEOUT_MS = 3_500L
private const val FINAL_WAIT_TIMEOUT_MS = 2_000L
