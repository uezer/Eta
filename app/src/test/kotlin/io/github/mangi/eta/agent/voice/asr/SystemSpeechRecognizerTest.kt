package io.github.mangi.eta.agent.voice.asr

import android.app.Application
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.speech.SpeechRecognizer
import io.github.mangi.eta.agent.voice.audio.SpeechErrorCode
import io.github.mangi.eta.data.model.AsrProvider
import io.github.mangi.eta.data.model.DoubaoSpeechConfig
import io.github.mangi.eta.data.model.SpeechCredentials
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.repository.SpeechSettingsRepository
import java.util.Locale
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SystemSpeechRecognizerTest {
    private fun service(
        packageName: String,
        name: String,
        permission: String? = null,
        exported: Boolean = true,
    ) = ResolveInfo().apply {
        serviceInfo = ServiceInfo().apply {
            this.packageName = packageName
            this.name = name
            this.permission = permission
            this.exported = exported
            this.enabled = true
            applicationInfo = ApplicationInfo().apply { enabled = true }
        }
    }

    @Test fun configuredRecognitionServiceCanOmitBindPermission() {
        val configured = ComponentName("com.google.android.tts", "GoogleTTSRecognitionService")
        assertEquals(
            configured,
            SystemSpeechRecognizer.selectExternalService(
                listOf(service(configured.packageName, configured.className)),
                "io.github.mangi.eta",
                configured,
            ),
        )
    }

    @Test fun unconfiguredServiceWithoutBindPermissionIsNotSelected() {
        assertNull(
            SystemSpeechRecognizer.selectExternalService(
                listOf(service("third.party", "Recognizer")),
                "io.github.mangi.eta",
                null,
            ),
        )
    }

    @Test fun unexportedAndSelfRecognitionServicesAreExcluded() {
        val configured = ComponentName("third.party", "Hidden")
        assertNull(
            SystemSpeechRecognizer.selectExternalService(
                listOf(
                    service("third.party", "Hidden", exported = false),
                    service("io.github.mangi.eta", "EtaRecognitionService", permission = "android.permission.BIND_SPEECH_RECOGNITION_SERVICE"),
                ),
                "io.github.mangi.eta",
                configured,
            ),
        )
    }

    @Test fun languageTagNormalizesScriptSubtagsAndDefaultsRegion() {
        assertEquals("zh-CN", SystemSpeechRecognizer.resolveLanguageTag("", Locale.forLanguageTag("zh-Hans-CN")))
        assertEquals("zh-TW", SystemSpeechRecognizer.resolveLanguageTag("zh-Hant-TW", Locale.US))
        assertEquals("en-US", SystemSpeechRecognizer.resolveLanguageTag("en", Locale.CHINA))
        assertEquals("ja-JP", SystemSpeechRecognizer.resolveLanguageTag("ja", Locale.CHINA))
    }

    @Test fun errorMappingAndFallbackEligibilityMatchSystemSpeechPolicy() {
        assertNull(SystemSpeechRecognizer.mapError(SpeechRecognizer.ERROR_NO_MATCH))
        assertNull(SystemSpeechRecognizer.mapError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
        assertEquals(SpeechErrorCode.PERMISSION, SystemSpeechRecognizer.mapError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)?.code)
        assertEquals(SpeechErrorCode.AUDIO, SystemSpeechRecognizer.mapError(SpeechRecognizer.ERROR_AUDIO)?.code)
        assertEquals(SpeechErrorCode.NETWORK, SystemSpeechRecognizer.mapError(SpeechRecognizer.ERROR_NETWORK)?.code)
        assertFalse(SystemSpeechRecognizer.isFallbackEligibleError(SpeechRecognizer.ERROR_NO_MATCH))
        assertFalse(SystemSpeechRecognizer.isFallbackEligibleError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
        assertTrue(SystemSpeechRecognizer.isFallbackEligibleError(SpeechRecognizer.ERROR_CLIENT))
        assertTrue(SystemSpeechRecognizer.isFallbackEligibleError(12)) // ERROR_LANGUAGE_NOT_SUPPORTED
        assertTrue(SystemSpeechRecognizer.isFallbackEligibleError(13)) // ERROR_LANGUAGE_UNAVAILABLE
    }

    @Test fun cloudFallbackAsrFollowsConfiguredCredentialPriority() {
        val base = SpeechSettings(asr = AsrProvider.SYSTEM)
        assertNull(SpeechSettingsRepository.resolveCloudFallbackAsr(base, SpeechCredentials()))
        assertEquals(
            AsrProvider.DEEPSEEK,
            SpeechSettingsRepository.resolveCloudFallbackAsr(base, SpeechCredentials(), hasProviderDeepSeekKey = true),
        )
        assertEquals(
            AsrProvider.MIMO,
            SpeechSettingsRepository.resolveCloudFallbackAsr(base, SpeechCredentials(mimoAsr = "k-mimo"), hasProviderDeepSeekKey = true),
        )
        assertEquals(
            AsrProvider.DOUBAO,
            SpeechSettingsRepository.resolveCloudFallbackAsr(
                base,
                SpeechCredentials(doubaoAsr = "k-db", mimoAsr = "k-mimo"),
            ),
        )
        // Legacy auth without appId skips Doubao
        assertEquals(
            AsrProvider.MIMO,
            SpeechSettingsRepository.resolveCloudFallbackAsr(
                base.copy(doubaoAsr = DoubaoSpeechConfig(legacyAuth = true, appId = "")),
                SpeechCredentials(doubaoAsr = "k-db", mimoAsr = "k-mimo"),
            ),
        )
        assertEquals(
            AsrProvider.QWEN_REALTIME,
            SpeechSettingsRepository.resolveCloudFallbackAsr(
                base,
                SpeechCredentials(qwenAsr = "k-qwen", doubaoAsr = "k-db"),
            ),
        )
    }
}
