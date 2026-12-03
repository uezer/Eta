package io.github.mangi.eta.agent.voice.ui

import io.github.mangi.eta.R
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenContextSuggestionEngineTest {
    @Test
    fun classifiesCommonScreenContextsAndReturnsThreeChips() {
        assertEquals(
            ScreenContextSuggestionEngine.ScreenScene.VERIFICATION_CODE,
            ScreenContextSuggestionEngine.classify("com.android.mms", "【菜鸟驿站】您的取件码为 18-3-2045，请及时领取"),
        )
        assertEquals(
            ScreenContextSuggestionEngine.ScreenScene.CHAT_OR_MESSAGE,
            ScreenContextSuggestionEngine.classify("com.tencent.mm", "今晚七点一起吃饭吗？"),
        )
        assertEquals(
            ScreenContextSuggestionEngine.ScreenScene.SHOPPING_PRODUCT,
            ScreenContextSuggestionEngine.classify("com.taobao.taobao", "到手价 ¥299 立即购买"),
        )
        assertEquals(
            ScreenContextSuggestionEngine.ScreenScene.SCHEDULE_OR_TRIP,
            ScreenContextSuggestionEngine.classify("com.MobileTicket", "G102 检票口 5B 出发时间 09:30"),
        )
        assertEquals(
            ScreenContextSuggestionEngine.ScreenScene.ARTICLE_OR_WEB,
            ScreenContextSuggestionEngine.classify("com.android.chrome", "AI Agent 架构设计指南"),
        )
        assertEquals(
            ScreenContextSuggestionEngine.ScreenScene.GENERIC,
            ScreenContextSuggestionEngine.classify(null, null),
        )

        val shoppingChips = ScreenContextSuggestionEngine.suggestResIds("com.jingdong.app.mall", "商品详情 ¥1999")
        assertEquals(3, shoppingChips.size)
        assertEquals(R.string.ask_screen_chip_compare_specs, shoppingChips.first())
    }
}
