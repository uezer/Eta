/*
 * Clean-slate Phase 6 (C3) Android InCallService & TelecomManager bridge.
 */
package io.github.mangi.eta.calls

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

object LiveCallBridge {
    private val _snapshot = MutableStateFlow(LiveCallSnapshot())
    val snapshot: StateFlow<LiveCallSnapshot> = _snapshot.asStateFlow()

    @Volatile
    internal var activeService: EtaInCallService? = null

    @Volatile
    internal var activeCall: Call? = null

    internal fun publish(snapshot: LiveCallSnapshot) {
        _snapshot.value = snapshot
    }

    fun answer() {
        runCatching { activeCall?.answer(VideoProfile.STATE_AUDIO_ONLY) }
    }

    fun hangup() {
        runCatching { activeCall?.disconnect() }
    }

    fun toggleMute() {
        val next = !_snapshot.value.muted
        runCatching { activeService?.setMuted(next) }
        _snapshot.update { it.copy(muted = next) }
    }

    fun toggleSpeaker() {
        val next = !_snapshot.value.speakerOn
        val route = if (next) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE
        runCatching { activeService?.setAudioRoute(route) }
        _snapshot.update { it.copy(speakerOn = next) }
    }

    fun hasCallPhonePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE,
        ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun dialOutbound(context: Context, number: String): Boolean {
        val clean = number.trim()
        if (clean.isEmpty()) return false
        val uri = Uri.fromParts("tel", clean, null)
        if (hasCallPhonePermission(context)) {
            val telecom = context.getSystemService(TelecomManager::class.java)
            val placed = runCatching {
                telecom?.placeCall(uri, Bundle())
                telecom != null
            }.getOrDefault(false)
            if (placed) return true

            val callIntent = Intent(Intent.ACTION_CALL, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(callIntent); true }.getOrDefault(false)) {
                return true
            }
        }
        val dialIntent = Intent(Intent.ACTION_DIAL, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(dialIntent); true }.getOrDefault(false)
    }
}

class EtaInCallService : InCallService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var countdownJob: Job? = null

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            syncCall(call)
        }
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        LiveCallBridge.activeService = this
        LiveCallBridge.activeCall = call
        call.registerCallback(callback)
        syncCall(call)
        maybeStartAutoAnswerCountdown(call)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        countdownJob?.cancel()
        call.unregisterCallback(callback)
        if (LiveCallBridge.activeCall === call) {
            LiveCallBridge.activeCall = null
            LiveCallBridge.publish(LiveCallSnapshot())
        }
    }

    private fun maybeStartAutoAnswerCountdown(call: Call) {
        val cfg = AiCallStore.get(applicationContext).state.value.config
        if (!cfg.enabled || cfg.screeningMode == CallScreeningMode.OFF) return
        val number = call.details?.handle?.schemeSpecificPart.orEmpty()
        if (cfg.screeningMode == CallScreeningMode.ALLOWLIST_ONLY && number !in cfg.allowlist) return
        if (call.details?.state != Call.STATE_RINGING) return

        countdownJob?.cancel()
        countdownJob = scope.launch {
            for (sec in cfg.autoAnswerDelaySec.coerceIn(1, 30) downTo 1) {
                LiveCallBridge.publish(
                    LiveCallBridge.snapshot.value.copy(
                        active = true,
                        number = number,
                        isRinging = true,
                        stateLabel = "响铃中 · ${sec}s 后 AI 自动接听",
                        countdownSec = sec,
                    ),
                )
                delay(1_000L)
            }
            LiveCallBridge.answer()
        }
    }

    private fun syncCall(call: Call) {
        val number = call.details?.handle?.schemeSpecificPart.orEmpty().ifBlank { "未知号码" }
        val state = call.details?.state ?: Call.STATE_NEW
        val label = when (state) {
            Call.STATE_RINGING -> "来电响铃中"
            Call.STATE_DIALING, Call.STATE_CONNECTING -> "正在呼叫…"
            Call.STATE_ACTIVE -> "通话中"
            Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> "已挂断"
            else -> "连接中"
        }
        if (state != Call.STATE_RINGING) countdownJob?.cancel()
        LiveCallBridge.publish(
            LiveCallBridge.snapshot.value.copy(
                active = state != Call.STATE_DISCONNECTED,
                number = number,
                isRinging = state == Call.STATE_RINGING,
                stateLabel = label,
                countdownSec = if (state == Call.STATE_RINGING) LiveCallBridge.snapshot.value.countdownSec else null,
            ),
        )
    }
}
