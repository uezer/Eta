package io.github.mangi.eta.agent.voice.ui

import io.github.mangi.eta.R

/**
 * H5 问屏幕场景化建议芯片引擎：结合当前前台应用包名与屏幕文本生成 3 条高相关快捷建议。
 */
internal object ScreenContextSuggestionEngine {
    enum class ScreenScene {
        VERIFICATION_CODE,
        CHAT_OR_MESSAGE,
        SHOPPING_PRODUCT,
        SCHEDULE_OR_TRIP,
        ARTICLE_OR_WEB,
        GENERIC,
    }

    val defaultSuggestionResIds: List<Int> = listOf(
        R.string.voice_i18n_suggestion_summarize_screen,
        R.string.voice_i18n_suggestion_explain_page,
        R.string.voice_i18n_suggestion_extract_key_info,
    )

    private val CHAT_PACKAGES = setOf(
        "com.tencent.mm",
        "com.tencent.mobileqq",
        "com.tencent.wework",
        "com.ss.android.lark",
        "com.alibaba.android.rimet",
        "org.telegram.messenger",
        "com.whatsapp",
        "com.android.mms",
        "com.google.android.apps.messaging",
        "com.coloros.mms",
    )

    private val SHOPPING_PACKAGES = setOf(
        "com.taobao.taobao",
        "com.jingdong.app.mall",
        "com.xunmeng.pinduoduo",
        "com.sankuai.meituan",
        "com.dianping.v1",
        "com.xingin.xhs",
        "com.amazon.mShop.android.shopping",
        "com.taobao.idlefish",
    )

    private val TRIP_PACKAGES = setOf(
        "com.MobileTicket",
        "ctrip.android.view",
        "com.Qunar",
        "com.sdu.didi.psnger",
        "com.autonavi.minimap",
        "com.baidu.BaiduMap",
        "com.cainiao.wireless",
        "com.sf.activity",
    )

    private val WEB_OR_READ_PACKAGES = setOf(
        "com.android.chrome",
        "org.mozilla.firefox",
        "com.microsoft.emmx",
        "com.heytap.browser",
        "com.android.browser",
        "com.quark.browser",
        "com.zhihu.android",
        "com.ss.android.article.news",
        "com.tencent.weread",
    )

    private val VERIFICATION_REGEX = Regex("(验证码|校验码|动态码|取件码|核销码|verification code|one-time code|otp)", RegexOption.IGNORE_CASE)
    private val PRICE_SHOPPING_REGEX = Regex("(¥\\s*\\d+|￥\\s*\\d+|加入购物车|立即购买|领券|月销|到手价|好评率|规格参数|商品详情)")
    private val TRIP_ORDER_REGEX = Regex("(航班号|检票口|车次|出发时间|登机口|快递单号|取件地址|预计送达|订单号|乘车人)")
    private val CHAT_TEXT_REGEX = Regex("(发送|语音通话|视频通话|拍了拍|撤回了一条消息|回复)")

    fun classify(packageName: String?, screenText: String?): ScreenScene {
        val pkg = packageName?.trim().orEmpty()
        val text = screenText?.trim().orEmpty()

        if (text.isNotEmpty() && VERIFICATION_REGEX.containsMatchIn(text)) {
            return ScreenScene.VERIFICATION_CODE
        }
        if (pkg in TRIP_PACKAGES || (text.isNotEmpty() && TRIP_ORDER_REGEX.containsMatchIn(text))) {
            return ScreenScene.SCHEDULE_OR_TRIP
        }
        if (pkg in SHOPPING_PACKAGES || (text.isNotEmpty() && PRICE_SHOPPING_REGEX.containsMatchIn(text))) {
            return ScreenScene.SHOPPING_PRODUCT
        }
        if (pkg in CHAT_PACKAGES || (text.isNotEmpty() && CHAT_TEXT_REGEX.containsMatchIn(text))) {
            return ScreenScene.CHAT_OR_MESSAGE
        }
        if (pkg in WEB_OR_READ_PACKAGES || text.length >= 260) {
            return ScreenScene.ARTICLE_OR_WEB
        }
        return ScreenScene.GENERIC
    }

    fun suggestResIds(packageName: String?, screenText: String?): List<Int> =
        when (classify(packageName, screenText)) {
            ScreenScene.VERIFICATION_CODE -> listOf(
                R.string.ask_screen_chip_extract_code,
                R.string.ask_screen_chip_summarize_notice,
                R.string.ask_screen_chip_add_reminder,
            )
            ScreenScene.CHAT_OR_MESSAGE -> listOf(
                R.string.ask_screen_chip_draft_reply,
                R.string.ask_screen_chip_summarize_chat,
                R.string.ask_screen_chip_extract_todos,
            )
            ScreenScene.SHOPPING_PRODUCT -> listOf(
                R.string.ask_screen_chip_compare_specs,
                R.string.ask_screen_chip_extract_price_highlights,
                R.string.ask_screen_chip_worth_buying,
            )
            ScreenScene.SCHEDULE_OR_TRIP -> listOf(
                R.string.ask_screen_chip_extract_trip_info,
                R.string.ask_screen_chip_add_calendar,
                R.string.ask_screen_chip_summarize_order,
            )
            ScreenScene.ARTICLE_OR_WEB -> listOf(
                R.string.ask_screen_chip_summarize_article,
                R.string.ask_screen_chip_explain_terms,
                R.string.ask_screen_chip_extract_takeaways,
            )
            ScreenScene.GENERIC -> defaultSuggestionResIds
        }
}
