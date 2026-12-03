package io.github.mangi.eta.agent.teach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TeachTraceEngineTest {
    private val ownPkg = "io.github.mangi.eta"

    @Test
    fun ignoresOwnPackageAndNonMainDisplay() {
        val base = TeachSession("s1", "查咖啡馆", TeachPhase.RECORDING)
        val ownEvent = TeachObservation(1000L, TeachEventKind.CLICK, ownPkg, null, null, "开始", null, null)
        val virtualEvent = TeachObservation(1100L, TeachEventKind.CLICK, "com.xingin.xhs", null, null, "搜索", null, null, displayId = 2)
        assertEquals(0, TeachTraceEngine.reduce(base, ownEvent, ownPkg).steps.size)
        assertEquals(0, TeachTraceEngine.reduce(base, virtualEvent, ownPkg).steps.size)
    }

    @Test
    fun redactsPasswordAndSensitiveContent() {
        val base = TeachSession("s1", "登录示例", TeachPhase.RECORDING)
        val pwdEvent = TeachObservation(1000L, TeachEventKind.TEXT, "com.example.app", null, "登录", "mySecret123", "密码框", "et_pwd", password = true)
        val otpEvent = TeachObservation(4000L, TeachEventKind.TEXT, "com.example.app", null, "验证", "验证码 482910", null, "et_code", password = false)
        val after1 = TeachTraceEngine.reduce(base, pwdEvent, ownPkg)
        val after2 = TeachTraceEngine.reduce(after1, otpEvent, ownPkg)
        assertEquals(2, after2.steps.size)
        assertTrue(after2.steps[0].sensitiveOmitted)
        assertNull(after2.steps[0].nodeName)
        assertTrue(after2.steps[1].sensitiveOmitted)
        assertNull(after2.steps[1].nodeName)
    }

    @Test
    fun mergesRapidScrollsAndDraftsKnowledge() {
        var session = TeachSession("s1", "小红书找最新咖啡店", TeachPhase.RECORDING)
        session = TeachTraceEngine.reduce(session, TeachObservation(1000L, TeachEventKind.CLICK, "com.xingin.xhs", null, "首页", "搜索", null, "btn_search"), ownPkg)
        session = TeachTraceEngine.reduce(session, TeachObservation(2000L, TeachEventKind.SCROLL, "com.xingin.xhs", null, "结果", null, null, "list"), ownPkg)
        session = TeachTraceEngine.reduce(session, TeachObservation(2500L, TeachEventKind.SCROLL, "com.xingin.xhs", null, "结果", null, null, "list"), ownPkg)
        assertEquals(2, session.steps.size)
        session = TeachTraceEngine.annotateStep(session, session.steps.first().id, "顶部放大镜图标")
        val draft = TeachTraceEngine.draftKnowledge(session)
        assertEquals("com.xingin.xhs", draft.targetPackage)
        assertTrue(draft.markdownBody.contains("搜索"))
        assertTrue(draft.markdownBody.contains("顶部放大镜图标"))
        assertFalse(TeachTraceEngine.isGoalSafe("记住我的密码 123456"))
    }
}
