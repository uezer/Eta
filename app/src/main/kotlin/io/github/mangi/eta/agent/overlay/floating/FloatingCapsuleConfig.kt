package io.github.mangi.eta.agent.overlay.floating

/**
 * 悬浮胶囊静置不透明度四档（对齐 Mika `CapsuleIdleOpacity`）。
 */
internal enum class FloatingCapsuleIdleOpacity(val percent: Int) {
    P35(35),
    P55(55),
    P75(75),
    P100(100);

    val alpha: Float get() = percent / 100f

    companion object {
        val DEFAULT = P75

        fun fromPercent(percent: Int): FloatingCapsuleIdleOpacity =
            entries.minByOrNull { kotlin.math.abs(it.percent - percent) } ?: DEFAULT
    }
}

/**
 * 悬浮任务卡片缩放四档（对齐 Mika `CapsuleCardScale`）。
 */
internal enum class FloatingCapsuleCardScale(
    val wireValue: String,
    val factor: Float,
) {
    SMALL("small", 0.85f),
    NORMAL("normal", 1.0f),
    LARGE("large", 1.15f),
    XLARGE("xlarge", 1.30f);

    companion object {
        val DEFAULT = NORMAL

        fun fromWireValue(value: String?): FloatingCapsuleCardScale =
            entries.firstOrNull { it.wireValue == value } ?: DEFAULT
    }
}

/**
 * 扇形快捷菜单自定义四格的编解码（对齐 Mika `CapsuleLauncher`）：
 * 固定 4 格、不允许重复、读不出或非法时整体回退 [DEFAULT]，不拼半份。
 */
internal object FloatingArcSlotCodec {
    const val SLOT_COUNT = 4

    /** 可供用户放进扇形固定 4 格的候选入口（不含不可移除的 HIDE）。 */
    val CANDIDATES: List<FloatingArcAction> = listOf(
        FloatingArcAction.ASK_SCREEN,
        FloatingArcAction.VOICE,
        FloatingArcAction.TYPE,
        FloatingArcAction.OPEN_APP,
        FloatingArcAction.PROGRESS,
    )

    val DEFAULT: List<FloatingArcAction> = listOf(
        FloatingArcAction.ASK_SCREEN,
        FloatingArcAction.VOICE,
        FloatingArcAction.TYPE,
        FloatingArcAction.OPEN_APP,
    )

    fun parse(raw: String?): List<FloatingArcAction> {
        if (raw.isNullOrBlank()) return DEFAULT
        val parsed = raw.split(',').mapNotNull { token ->
            val trimmed = token.trim()
            CANDIDATES.firstOrNull { it.name == trimmed }
        }
        return if (parsed.size == SLOT_COUNT && parsed.distinct().size == SLOT_COUNT) {
            parsed
        } else {
            DEFAULT
        }
    }

    fun format(slots: List<FloatingArcAction>): String {
        val valid = slots.filter { it in CANDIDATES }.distinct()
        val finalSlots = if (valid.size == SLOT_COUNT) valid else DEFAULT
        return finalSlots.joinToString(",") { it.name }
    }

    /**
     * 组合当前扇形菜单项（对齐 Mika `CapsuleLauncher.items`）：
     * - 有任务运行中：顶部插入 `PROGRESS` 状态入口（若四格里已含 `PROGRESS` 则不重复）+ 其余自定义格 + 底部 `HIDE`；
     * - 空闲状态：自定义 4 格 + 底部 `HIDE`（共 5 项，124dp 紧凑半径）。
     */
    fun buildArcActions(
        customSlots: List<FloatingArcAction>,
        activeRunCount: Int,
        showHideAction: Boolean = true,
    ): List<FloatingArcAction> {
        val four = if (customSlots.size == SLOT_COUNT && customSlots.distinct().size == SLOT_COUNT) {
            customSlots
        } else {
            DEFAULT
        }
        val base = if (activeRunCount > 0) {
            val rest = four.filter { it != FloatingArcAction.PROGRESS }
            listOf(FloatingArcAction.PROGRESS) + rest
        } else {
            four
        }
        return if (showHideAction) base + FloatingArcAction.HIDE else base
    }
}

/**
 * 悬浮胶囊显示与隐藏纯策略（对齐 Mika `CapsuleMode` + `CapsuleFullscreen`）。
 */
internal object FloatingCapsuleVisibilityPolicy {
    fun shouldShowCapsule(
        mode: FloatingCapsuleMode,
        activeRunCount: Int,
        isFullscreen: Boolean,
        hideFullscreen: Boolean,
        cardExpanded: Boolean,
    ): Boolean {
        if (mode == FloatingCapsuleMode.OFF) return false
        if (mode == FloatingCapsuleMode.DURING_TASKS && activeRunCount <= 0 && !cardExpanded) return false
        if (hideFullscreen && isFullscreen && !cardExpanded) return false
        return true
    }
}
