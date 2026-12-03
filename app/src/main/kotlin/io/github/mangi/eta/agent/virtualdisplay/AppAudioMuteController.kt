package io.github.mangi.eta.agent.virtualdisplay

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 后台虚拟屏操作 App 静音控制器（对齐 Mika `AppMuter` 状态机）：
 *
 * - [beforeOpen]：启动目标 App 前预静音，避免开头广告/视频外放；
 * - [opened]：虚拟屏观测到新前台 App 时补静；
 * - [notOpened]：启动失败/被拒时立即恢复预静音的 App，不误静；
 * - [releaseForTakeover]：用户接管时临时恢复声音，后续重新自动运行可再静；
 * - [unmuteByUser]：用户显式点击「恢复声音」，本次会话不再自动静它，直到 [muteAgainByUser]；
 * - [muteAgainByUser]：用户显式点击「静音」，重新纳入自动管理并由 [restoreAll] 统一恢复。
 */
internal class AppAudioMuteController(
    private val muteBackend: (packageName: String) -> Boolean,
    private val restoreBackend: (packageName: String) -> Boolean,
    private val autoMuteEnabled: () -> Boolean,
    private val isMutablePackage: (packageName: String) -> Boolean = { true },
    private val isOnMainDisplay: (packageName: String) -> Boolean = { false },
    private val onMuteFailed: (packageName: String) -> Unit = {},
) {
    private val muted = linkedSetOf<String>()
    private val early = linkedSetOf<String>()
    private val userUnmuted = linkedSetOf<String>()

    private val _mutedPackages = MutableStateFlow<Set<String>>(emptySet())
    val mutedPackages: StateFlow<Set<String>> = _mutedPackages.asStateFlow()

    private val _userUnmutedPackages = MutableStateFlow<Set<String>>(emptySet())
    val userUnmutedPackages: StateFlow<Set<String>> = _userUnmutedPackages.asStateFlow()

    @Synchronized
    fun isPackageMuted(packageName: String): Boolean = packageName in muted

    @Synchronized
    fun isPackageUserUnmuted(packageName: String): Boolean = packageName in userUnmuted

    @Synchronized
    fun beforeOpen(packageName: String) {
        if (packageName.isBlank()) return
        if (packageName in muted || packageName in userUnmuted || !wanted(packageName) || isOnMainDisplay(packageName)) {
            return
        }
        if (muteBackend(packageName)) {
            muted += packageName
            early += packageName
            publish()
        }
    }

    @Synchronized
    fun opened(packageName: String) {
        if (packageName.isBlank()) return
        early -= packageName
        if (packageName in muted || packageName in userUnmuted || !wanted(packageName)) return
        if (isOnMainDisplay(packageName) || !muteBackend(packageName)) {
            onMuteFailed(packageName)
            return
        }
        muted += packageName
        publish()
    }

    @Synchronized
    fun notOpened(packageName: String) {
        if (!early.remove(packageName)) return
        if (restoreBackend(packageName)) {
            muted -= packageName
            publish()
        }
    }

    @Synchronized
    fun releaseForTakeover(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        early -= packageName
        if (packageName !in muted) return true
        if (!restoreBackend(packageName)) return false
        muted -= packageName
        publish()
        return true
    }

    @Synchronized
    fun unmuteByUser(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        if (!restoreBackend(packageName)) return false
        early -= packageName
        muted -= packageName
        userUnmuted += packageName
        publish()
        return true
    }

    @Synchronized
    fun muteAgainByUser(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        if (!muteBackend(packageName)) return false
        early -= packageName
        userUnmuted -= packageName
        muted += packageName
        publish()
        return true
    }

    @Synchronized
    fun restoreAll() {
        val toRestore = muted.toList()
        muted.clear()
        early.clear()
        userUnmuted.clear()
        publish()
        for (pkg in toRestore) {
            restoreBackend(pkg)
        }
    }

    private fun wanted(packageName: String): Boolean =
        autoMuteEnabled() && isMutablePackage(packageName)

    private fun publish() {
        _mutedPackages.value = muted.toSet()
        _userUnmutedPackages.value = userUnmuted.toSet()
    }
}
