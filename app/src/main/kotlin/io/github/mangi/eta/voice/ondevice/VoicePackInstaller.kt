package io.github.mangi.eta.voice.ondevice

import android.content.Context
import android.net.ConnectivityManager
import android.os.StatFs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap

class VoicePackInstaller private constructor(private val appContext: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val rootDir = File(appContext.filesDir, "voice_packs")
    val store: VoicePackStore = VoicePackStore(rootDir)

    private val _progress = MutableStateFlow<Map<String, VoicePackDownloadProgress>>(emptyMap())
    val progress: StateFlow<Map<String, VoicePackDownloadProgress>> = _progress.asStateFlow()
    private val activeJobs = ConcurrentHashMap<String, Job>()

    fun preflight(entry: VoicePackEntry): VoicePackPreflight {
        rootDir.mkdirs()
        val freeBytes = runCatching { StatFs(rootDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
        val needed = (entry.totalBytes * 1.15).toLong()
        if (freeBytes < needed) return VoicePackPreflight.NoSpace(needed = needed, free = freeBytes)
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm?.isActiveNetworkMetered == true) return VoicePackPreflight.ConfirmMetered(entry.totalBytes)
        return VoicePackPreflight.Ready
    }

    fun startDownload(entry: VoicePackEntry) {
        activeJobs[entry.id]?.cancel()
        val job = scope.launch {
            val urls = if (store.mirrorEnabled.value) listOf(entry.mirrorUrl, entry.downloadUrl)
            else listOf(entry.downloadUrl, entry.mirrorUrl)
            var lastError: String? = null
            for (url in urls.distinct()) {
                val tmp = File(rootDir, "${entry.id}.part")
                try {
                    updateProgress(VoicePackDownloadProgress(entry.id, VoicePackStage.DOWNLOADING, 0L, entry.totalBytes))
                    downloadStream(url, tmp, entry)
                    updateProgress(VoicePackDownloadProgress(entry.id, VoicePackStage.VERIFYING, tmp.length(), tmp.length()))
                    if (entry.sha256.isNotBlank() && !VoicePackStore.sha256Of(tmp).equals(entry.sha256, ignoreCase = true)) {
                        tmp.delete()
                        throw IllegalStateException("SHA-256 校验不匹配")
                    }
                    val target = store.packFile(entry.id)
                    Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    store.refresh()
                    updateProgress(VoicePackDownloadProgress(entry.id, VoicePackStage.INSTALLED, target.length(), target.length()))
                    return@launch
                } catch (ce: CancellationException) {
                    tmp.delete(); clearProgress(entry.id); throw ce
                } catch (e: Throwable) {
                    tmp.delete(); lastError = e.message ?: "下载失败"
                }
            }
            updateProgress(VoicePackDownloadProgress(entry.id, VoicePackStage.FAILED, error = lastError ?: "下载失败"))
        }
        activeJobs[entry.id] = job
    }

    fun cancel(packId: String) {
        activeJobs.remove(packId)?.cancel()
        clearProgress(packId)
    }

    private fun downloadStream(urlStr: String, target: File, entry: VoicePackEntry) {
        target.parentFile?.mkdirs()
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Eta-Android/4.0")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val total = conn.contentLengthLong.takeIf { it > 0L } ?: entry.totalBytes
            var downloaded = 0L; var lastEmit = 0L
            conn.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (scope.isActive) {
                        val read = input.read(buf); if (read <= 0) break
                        output.write(buf, 0, read); downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L) {
                            lastEmit = now
                            updateProgress(VoicePackDownloadProgress(entry.id, VoicePackStage.DOWNLOADING, downloaded, total))
                        }
                    }
                }
            }
        } finally { conn.disconnect() }
    }

    private fun updateProgress(item: VoicePackDownloadProgress) { _progress.update { it + (item.packId to item) } }
    private fun clearProgress(packId: String) { _progress.update { it - packId } }

    companion object {
        @Volatile private var instance: VoicePackInstaller? = null
        fun get(context: Context): VoicePackInstaller =
            instance ?: synchronized(this) { instance ?: VoicePackInstaller(context.applicationContext).also { instance = it } }
    }
}
