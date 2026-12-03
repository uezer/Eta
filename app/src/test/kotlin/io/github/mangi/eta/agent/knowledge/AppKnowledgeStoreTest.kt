package io.github.mangi.eta.agent.knowledge

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppKnowledgeStoreTest {
    @Test
    fun frontMatterParsesScalarsAndQuotedLists() {
        val md = """
            ---
            name: alibaba-1688
            display: "阿里巴巴"
            packages: ["com.alibaba.wireless"]
            aliases: ["1688", "阿里巴巴, 采购"]
            ---
            ## 是什么
            采购批发平台
        """.trimIndent()
        val (meta, body) = KnowledgeFrontMatter.parse(md)
        assertEquals("alibaba-1688", meta["name"])
        assertEquals("阿里巴巴", meta["display"])
        assertEquals(listOf("com.alibaba.wireless"), meta["packages"])
        assertEquals(listOf("1688", "阿里巴巴, 采购"), meta["aliases"])
        assertTrue(body.contains("采购批发平台"))
    }

    @Test
    fun siteMatchPrefersMostSpecificDomain() {
        val general = KnowledgeEntry(
            kind = KnowledgeKind.SITE,
            name = "example.com",
            display = "Example",
            description = "Root",
            domains = listOf("example.com"),
        )
        val specific = KnowledgeEntry(
            kind = KnowledgeKind.SITE,
            name = "shop.example.com",
            display = "Example Shop",
            description = "Shop",
            domains = listOf("shop.example.com"),
        )
        val best = KnowledgeSiteMatch.best("https://www.shop.example.com/item/1".let {
            KnowledgeSiteMatch.extractHost(it)!!
        }, listOf(general, specific)) { it.domains }
        assertEquals(listOf(specific), best)
        assertNull(KnowledgeSiteMatch.score("notexample.com", listOf("example.com")))
    }

    @Test
    fun storeMatchesPackageDomainTaskAndRespectsGenericChineseGuard() {
        val xhsApp = KnowledgeEntry(
            kind = KnowledgeKind.APP,
            name = "xiaohongshu",
            display = "小红书",
            description = "种草社区",
            packages = listOf("com.xingin.xhs"),
            aliases = listOf("xhs"),
            relatedSites = listOf("xiaohongshu.com"),
            body = "小红书 App 使用指南",
        )
        val xhsSite = KnowledgeEntry(
            kind = KnowledgeKind.SITE,
            name = "xiaohongshu.com",
            display = "小红书网页版",
            description = "网页版",
            domains = listOf("xiaohongshu.com"),
            relatedApps = listOf("xiaohongshu"),
            body = "小红书网页指南",
        )
        val settingsApp = KnowledgeEntry(
            kind = KnowledgeKind.APP,
            name = "android-settings",
            display = "设置",
            description = "系统设置",
            packages = listOf("com.android.settings"),
            body = "系统设置指南",
        )
        val store = AppKnowledgeStore(
            bundledEntries = listOf(xhsApp, xhsSite, settingsApp),
            notesProvider = { mapOf("app:xiaohongshu" to "优先按最新排序") },
        )

        val pkgHit = store.byPackage("com.xingin.xhs")
        assertNotNull(pkgHit)
        assertTrue(pkgHit!!.combinedBody()!!.contains("优先按最新排序"))

        assertEquals("xiaohongshu.com", store.byDomain("https://www.xiaohongshu.com/explore")?.name)

        assertTrue(store.matchTask("帮我设置一个闹钟").isEmpty())
        assertEquals(listOf("android-settings"), store.matchTask("打开设置看看WiFi").map { it.name })

        val hits = store.matchTask("在小红书搜一下咖啡馆", limit = 2)
        assertEquals(1, hits.size)

        val guidance = store.buildContextualGuidance(
            userPrompt = "帮我在小红书找笔记",
            foregroundPackage = "com.xingin.xhs",
        )
        assertTrue(guidance.contains("<app_site_knowledge>"))
        assertTrue(guidance.contains("小红书 App 使用指南"))
        assertTrue(guidance.contains("优先按最新排序"))
        assertFalse(guidance.contains("系统设置指南"))
    }

    @Test
    fun allBundledAssetsIndexAndMarkdownFilesAreValid() {
        val candidates = listOf(
            File("src/main/assets/knowledge"),
            File("app/src/main/assets/knowledge"),
        )
        val knowledgeDir = candidates.firstOrNull { it.isDirectory }
            ?: error("knowledge assets directory not found from ${File(".").absolutePath}")
        val indexFile = File(knowledgeDir, "index.json")
        assertTrue("index.json must exist", indexFile.isFile)
        val entries = AppKnowledgeStore.parseIndexJson(indexFile.readText(Charsets.UTF_8))
        val apps = entries.filter { it.kind == KnowledgeKind.APP }
        val sites = entries.filter { it.kind == KnowledgeKind.SITE }
        assertEquals(49, apps.size)
        assertEquals(29, sites.size)
        entries.forEach { entry ->
            val rel = entry.assetPath!!.removePrefix("knowledge/")
            val mdFile = File(knowledgeDir, rel)
            assertTrue("Missing markdown file: $rel", mdFile.isFile)
            val (_, body) = KnowledgeFrontMatter.parse(mdFile.readText(Charsets.UTF_8))
            assertTrue("Empty body in $rel", body.isNotBlank())
        }
    }
}
