package io.github.mangi.eta.remote

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import java.security.MessageDigest
import java.security.SecureRandom

class EtaRemoteUnlockGuard(private val clock: () -> Long = System::currentTimeMillis) {
    private var saltHex = ""; private var pinHashHex = ""; private var failedAttempts = 0; private var lockedUntilMs = 0L
    @Synchronized fun hasPin(): Boolean = pinHashHex.isNotEmpty()
    @Synchronized fun setPin(pin: String) {
        val clean = pin.trim(); require(clean.length in 4..12 && clean.all { it.isDigit() }) { "PIN 需为 4-12 位数字" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        saltHex = salt.joinToString("") { "%02x".format(it) }; pinHashHex = hash(saltHex, clean); failedAttempts = 0; lockedUntilMs = 0L
    }
    @Synchronized fun clearPin() { saltHex = ""; pinHashHex = ""; failedAttempts = 0; lockedUntilMs = 0L }
    @Synchronized fun verifyPin(candidate: String): Pair<Boolean, String> {
        if (pinHashHex.isEmpty()) return false to "尚未设置远程解锁 PIN"
        val now = clock()
        if (now < lockedUntilMs) return false to "输错次数过多，已锁定（剩余 ${((lockedUntilMs - now) / 1000L).coerceAtLeast(1L)}s）"
        return if (hash(saltHex, candidate.trim()) == pinHashHex) { failedAttempts = 0; true to "PIN 校验通过" }
        else {
            failedAttempts++
            if (failedAttempts >= MAX_ATTEMPTS) { lockedUntilMs = now + LOCKOUT_MS; failedAttempts = 0; false to "连续输错 $MAX_ATTEMPTS 次，已锁定 60 秒" }
            else false to "PIN 错误（剩余 ${MAX_ATTEMPTS - failedAttempts} 次机会）"
        }
    }
    fun wakeDevice(context: Context): String {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return "PowerManager 不可用"
        @Suppress("DEPRECATION") runCatching { pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "eta:remote_wake").acquire(3_000L) }
        val locked = (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked == true
        return if (locked) "已唤醒屏幕（当前处于锁屏状态）" else "已唤醒屏幕（设备已解锁）"
    }
    private fun hash(salt: String, pin: String): String = MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    companion object { const val MAX_ATTEMPTS = 3; const val LOCKOUT_MS = 60_000L }
}
