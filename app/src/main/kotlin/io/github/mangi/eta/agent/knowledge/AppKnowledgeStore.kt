package io.github.mangi.eta.agent.knowledge

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * App 与网站使用知识库：
 * 1. 从 `assets/knowledge/index.json` + Markdown 懒加载 49 份 App 与 29 份站点内置指南；
 * 2. 合并用户补充笔记（`filesDir/knowledge/notes/`）与教学/自学习条目（`filesDir/knowledge/learned/`）；
 * 3. 提供按包名、域名、任务文案的确定性按需匹配与 Prompt 预算注入（绝不全量塞入 System Prompt）。
 *
 * 匹配算法适配自 Mika `KnowledgeStore.kt`（Apache-2.0）。
 */
internal class AppKnowledgeStore(
    private val bundledEntries: List<KnowledgeEntry>,
    private val bodyLoader: (KnowledgeEntry) -> String? = { it.body },
    private val notesProvider: () -> Map<String, String> = { emptyMap() },
    private val learnedProvider: () -> List<KnowledgeEntry> = { emptyList() },
) {
    private val bodyCache = ConcurrentHashMap<String, String>()

    fun allEntries(): List<KnowledgeEntry> {
        val notes = notesProvider()
        val learned = learnedProvider()
        val learnedKeys = learned.map { keyOf(it.kind, it.name) }.toSet()
        val mergedBundled = bundledEntries.map { entry ->
            val key = keyOf(entry.kind, entry.name)
            val note = notes[key] ?: notes[entry.name]
            if (note.isNullOrBlank()) entry else entry.copy(userNotes = note)
        }.filterNot { keyOf(it.kind, it.name) in learnedKeys }
        val mergedLearned = learned.map { entry ->
            val key = keyOf(entry.kind, entry.name)
            val note = notes[key] ?: notes[entry.name]
            if (note.isNullOrBlank()) entry else entry.copy(userNotes = note)
        }
        return (mergedLearned + mergedBundled).sortedWith(
            compareBy<KnowledgeEntry>({ it.kind.ordinal }, { it.display.lowercase() }, { it.name })
        )
    }

    fun resolveBody(entry: KnowledgeEntry): KnowledgeEntry {
        val loaded = entry.body ?: bodyCache[keyOf(entry.kind, entry.name)] ?: bodyLoader(entry)?.also {
            bodyCache[keyOf(entry.kind, entry.name)] = it
        }
        return entry.copy(body = loaded)
    }

    fun byPackage(packageName: String): KnowledgeEntry? {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return null
        val match = allEntries().firstOrNull { entry ->
            entry.kind == KnowledgeKind.APP && entry.packages.any { it.equals(pkg, ignoreCase = true) }
        } ?: return null
        return resolveBody(match)
    }

    fun byDomain(urlOrHost: String): KnowledgeEntry? {
        val host = KnowledgeSiteMatch.extractHost(urlOrHost) ?: return null
        val siteEntries = allEntries().filter { it.kind == KnowledgeKind.SITE && it.domains.isNotEmpty() }
        val best = KnowledgeSiteMatch.best(host, siteEntries) { it.domains }.firstOrNull() ?: return null
        return resolveBody(best)
    }

    fun matchTask(
        text: String,
        limit: Int = 2,
        installedApps: List<Pair<String, String>> = emptyList(),
    ): List<KnowledgeEntry> {
        val lower = text.lowercase()
        if (lower.isBlank()) return emptyList()
        val installedPkgs = installedApps.map { it.first }.toSet()
        val followers = (APP_KINDS + installedApps.map { it.second.trim().lowercase() }.filter { it.length >= 2 }).distinct()
        return allEntries()
            .mapNotNull { entry -> scoreEntry(entry, lower, followers)?.let { entry to it } }
            .sortedWith(
                compareBy<Pair<KnowledgeEntry, Int>>(
                    { it.first.packages.none(installedPkgs::contains) },
                    { it.first.source != KnowledgeSource.LEARNED },
                    { -it.second },
                )
            )
            .map { it.first }
            .distinctBy { it.serviceKey }
            .take(limit)
            .map(::resolveBody)
    }

    fun search(query: String, kind: KnowledgeKind? = null): List<KnowledgeEntry> {
        val entries = allEntries().filter { kind == null || it.kind == kind }
        val q = query.trim().lowercase()
        if (q.isEmpty()) return entries
        val tokens = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return entries.mapNotNull { entry ->
            val names = (listOf(entry.name, entry.display) + entry.aliases + entry.packages + entry.domains)
                .map { it.lowercase() }
            val desc = entry.description.lowercase()
            val score = tokens.sumOf { t ->
                when {
                    names.any { it == t } -> 100
                    names.any { it.contains(t) || (it.length >= 2 && t.contains(it)) } -> 60
                    desc.contains(t) -> 20
                    else -> 0
                }
            }
            if (score > 0) entry to score else null
        }.sortedByDescending { it.second }.map { it.first }
    }

    fun buildContextualGuidance(
        userPrompt: String,
        foregroundPackage: String? = null,
        browserUrl: String? = null,
        installedApps: List<Pair<String, String>> = emptyList(),
        maxEntries: Int = 2,
        maxTotalChars: Int = 3600,
    ): String {
        val picked = LinkedHashMap<String, KnowledgeEntry>()
        foregroundPackage?.takeIf { it.isNotBlank() }?.let { pkg ->
            byPackage(pkg)?.let { picked[keyOf(it.kind, it.name)] = it }
        }
        browserUrl?.takeIf { it.isNotBlank() }?.let { url ->
            byDomain(url)?.let { picked[keyOf(it.kind, it.name)] = it }
        }
        if (picked.size < maxEntries) {
            matchTask(userPrompt, limit = maxEntries, installedApps = installedApps).forEach { entry ->
                if (picked.size < maxEntries) {
                    picked.putIfAbsent(keyOf(entry.kind, entry.name), entry)
                }
            }
        }
        if (picked.isEmpty()) return ""
        val sb = StringBuilder()
        sb.appendLine("以下为按当前任务/前台应用/网页按需匹配的 App 与网站使用参考知识（如与实时界面不一致，以当前真实屏幕为准）：")
        sb.appendLine("<app_site_knowledge>")
        var remaining = maxTotalChars
        for (entry in picked.values) {
            val content = entry.combinedBody()?.trim().orEmpty()
            if (content.isEmpty() || remaining < 120) continue
            val header = buildString {
                append("### [")
                append(if (entry.kind == KnowledgeKind.APP) "App" else "网站")
                append("] ")
                append(entry.display)
                append(" (")
                append(entry.name)
                append(")")
                if (entry.packages.isNotEmpty()) append(" | packages=${entry.packages.joinToString(",")}")
                if (entry.domains.isNotEmpty()) append(" | domains=${entry.domains.joinToString(",")}")
                if (entry.pace == "careful") append(" | pace=careful")
            }
            val snippet = if (content.length <= remaining) content else content.take(remaining) + "\n…(已按预算截断)"
            sb.appendLine(header)
            sb.appendLine(snippet)
            sb.appendLine()
            remaining -= (header.length + snippet.length)
        }
        sb.append("</app_site_knowledge>")
        return sb.toString().trim()
    }

    private fun scoreEntry(entry: KnowledgeEntry, text: String, followers: List<String>): Int? {
        var best = -1
        val terms = (listOf(entry.display, entry.name) + entry.aliases).map { it.trim().lowercase() }
        val others = followers.filter { follower -> terms.none { it.endsWith(follower) } }
        for (term in terms) {
            if (term.length < 2 || term in GENERIC_EN || (term.all { it.isDigit() } && term.length < 3)) continue
            val hit = if (term in GENERIC_ZH) {
                NAMING_PREFIXES.any { text.contains(it + term) }
            } else {
                containsTerm(text, term, others)
            }
            if (hit) best = maxOf(best, term.length)
        }
        for (domain in entry.domains) {
            val clean = domain.trim().lowercase()
            if (clean.length >= 3 && containsTerm(text, clean)) {
                best = maxOf(best, clean.length)
            }
        }
        return best.takeIf { it >= 0 }
    }

    private fun containsTerm(text: String, term: String, others: List<String> = emptyList()): Boolean {
        var from = 0
        while (true) {
            val idx = text.indexOf(term, from)
            if (idx < 0) return false
            val before = text.getOrNull(idx - 1)
            val after = text.getOrNull(idx + term.length)
            val leftOk = !term.first().isAsciiAlnum() || before == null || !before.isAsciiAlnum()
            val rightOk = !term.last().isAsciiAlnum() || after == null || !after.isAsciiAlnum()
            val namesOther = others.any { text.startsWith(it, idx + term.length) }
            if (leftOk && rightOk && !namesOther) return true
            from = idx + 1
        }
    }

    private fun Char.isAsciiAlnum(): Boolean = this in 'a'..'z' || this in '0'..'9'

    companion object {
        private const val INDEX_ASSET = "knowledge/index.json"
        private val GENERIC_EN = setOf("app", "apps", "web", "www", "site", "browser")
        private val GENERIC_ZH = setOf(
            "设置", "浏览器", "搜索", "地图", "相机", "相册", "日历", "时钟", "天气", "音乐",
            "视频", "文件", "短信", "电话", "邮件", "商城", "应用", "手机",
        )
        private val NAMING_PREFIXES = listOf("打开", "进入", "去")
        private val APP_KINDS = listOf(
            "应用市场", "应用商店", "浏览器", "钱包", "日历", "时钟", "相机", "图库", "文件管理", "主题", "云空间",
            "运动健康", "计算器", "便签", "备忘录", "录音机", "游戏中心", "手机管家", "天气",
        )

        @Volatile
        private var cachedInstance: AppKnowledgeStore? = null

        fun keyOf(kind: KnowledgeKind, name: String): String = "${kind.wireValue}:$name"

        fun getInstance(context: Context): AppKnowledgeStore {
            cachedInstance?.let { return it }
            synchronized(this) {
                cachedInstance?.let { return it }
                val appContext = context.applicationContext
                val bundled = loadBundledIndex(appContext)
                val store = AppKnowledgeStore(
                    bundledEntries = bundled,
                    bodyLoader = { entry -> loadBundledBody(appContext, entry) },
                    notesProvider = { loadUserNotes(appContext) },
                    learnedProvider = { loadLearnedEntries(appContext) },
                )
                cachedInstance = store
                return store
            }
        }

        fun saveUserNote(context: Context, kind: KnowledgeKind, name: String, note: String) {
            val file = noteFile(context.applicationContext, kind, name)
            val trimmed = note.trim()
            if (trimmed.isEmpty()) {
                file.delete()
            } else {
                file.parentFile?.mkdirs()
                file.writeText(trimmed, Charsets.UTF_8)
            }
        }

        fun readUserNote(context: Context, kind: KnowledgeKind, name: String): String {
            val file = noteFile(context.applicationContext, kind, name)
            return if (file.isFile) runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("") else ""
        }

        fun saveLearnedEntry(context: Context, entry: KnowledgeEntry) {
            val dir = File(context.applicationContext.filesDir, "knowledge/learned/${entry.kind.subdir}/${entry.name}")
            dir.mkdirs()
            val file = File(dir, entry.kind.mainFile)
            val markdown = buildString {
                appendLine("---")
                appendLine("name: ${entry.name}")
                appendLine("display: ${entry.display}")
                appendLine("description: ${entry.description}")
                if (entry.packages.isNotEmpty()) {
                    appendLine("packages: [${entry.packages.joinToString(", ") { "\"$it\"" }}]")
                }
                if (entry.domains.isNotEmpty()) {
                    appendLine("domains: [${entry.domains.joinToString(", ") { "\"$it\"" }}]")
                }
                if (entry.aliases.isNotEmpty()) {
                    appendLine("aliases: [${entry.aliases.joinToString(", ") { "\"$it\"" }}]")
                }
                entry.openHint?.takeIf { it.isNotBlank() }?.let { appendLine("open: $it") }
                appendLine("---")
                append(entry.body.orEmpty().trim())
                appendLine()
            }
            file.writeText(markdown, Charsets.UTF_8)
        }

        fun deleteLearnedEntry(context: Context, kind: KnowledgeKind, name: String): Boolean {
            val dir = File(context.applicationContext.filesDir, "knowledge/learned/${kind.subdir}/$name")
            return dir.deleteRecursively()
        }

        fun parseIndexJson(jsonText: String): List<KnowledgeEntry> {
            val array = JSONArray(jsonText)
            val out = ArrayList<KnowledgeEntry>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                out += KnowledgeEntry(
                    kind = KnowledgeKind.fromWire(obj.optString("kind")),
                    name = obj.optString("name"),
                    display = obj.optString("display").ifBlank { obj.optString("name") },
                    description = obj.optString("description"),
                    packages = obj.optJSONArray("packages").toStringList(),
                    domains = obj.optJSONArray("domains").toStringList(),
                    aliases = obj.optJSONArray("aliases").toStringList(),
                    relatedApps = obj.optJSONArray("apps").toStringList(),
                    relatedSites = obj.optJSONArray("sites").toStringList(),
                    openHint = obj.optString("open").takeIf { it.isNotBlank() },
                    mode = obj.optString("mode").takeIf { it.isNotBlank() },
                    pace = obj.optString("pace").takeIf { it.isNotBlank() },
                    assetPath = obj.optString("file").takeIf { it.isNotBlank() }?.let { "knowledge/$it" },
                    source = KnowledgeSource.BUNDLED,
                )
            }
            return out
        }

        private fun loadBundledIndex(context: Context): List<KnowledgeEntry> =
            runCatching {
                context.assets.open(INDEX_ASSET).bufferedReader(Charsets.UTF_8).use { parseIndexJson(it.readText()) }
            }.getOrDefault(emptyList())

        private fun loadBundledBody(context: Context, entry: KnowledgeEntry): String? {
            val path = entry.assetPath ?: return null
            return runCatching {
                val raw = context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
                KnowledgeFrontMatter.parse(raw).second
            }.getOrNull()
        }

        private fun loadUserNotes(context: Context): Map<String, String> {
            val root = File(context.filesDir, "knowledge/notes")
            if (!root.isDirectory) return emptyMap()
            val out = LinkedHashMap<String, String>()
            KnowledgeKind.entries.forEach { kind ->
                val sub = File(root, kind.subdir)
                sub.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
                    val file = File(dir, "NOTES.md")
                    if (file.isFile) {
                        val text = runCatching { file.readText(Charsets.UTF_8).trim() }.getOrDefault("")
                        if (text.isNotEmpty()) {
                            out[keyOf(kind, dir.name)] = text
                        }
                    }
                }
            }
            return out
        }

        private fun loadLearnedEntries(context: Context): List<KnowledgeEntry> {
            val root = File(context.filesDir, "knowledge/learned")
            if (!root.isDirectory) return emptyList()
            val out = mutableListOf<KnowledgeEntry>()
            KnowledgeKind.entries.forEach { kind ->
                val sub = File(root, kind.subdir)
                sub.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
                    val file = File(dir, kind.mainFile)
                    if (file.isFile) {
                        runCatching {
                            val (meta, body) = KnowledgeFrontMatter.parse(file.readText(Charsets.UTF_8))
                            out += KnowledgeEntry(
                                kind = kind,
                                name = (meta["name"] as? String)?.ifBlank { null } ?: dir.name,
                                display = (meta["display"] as? String)?.ifBlank { null } ?: dir.name,
                                description = (meta["description"] as? String).orEmpty(),
                                packages = meta["packages"].asStringList(),
                                domains = meta["domains"].asStringList(),
                                aliases = meta["aliases"].asStringList(),
                                openHint = (meta["open"] as? String)?.takeIf { it.isNotBlank() },
                                body = body,
                                source = KnowledgeSource.LEARNED,
                            )
                        }
                    }
                }
            }
            return out
        }

        private fun noteFile(context: Context, kind: KnowledgeKind, name: String): File =
            File(context.filesDir, "knowledge/notes/${kind.subdir}/$name/NOTES.md")

        private fun JSONArray?.toStringList(): List<String> {
            if (this == null) return emptyList()
            return List(length()) { optString(it).trim() }.filter { it.isNotEmpty() }
        }

        private fun Any?.asStringList(): List<String> = when (this) {
            is List<*> -> filterIsInstance<String>().map { it.trim() }.filter { it.isNotEmpty() }
            is String -> listOf(trim()).filter { it.isNotEmpty() }
            else -> emptyList()
        }
    }
}
