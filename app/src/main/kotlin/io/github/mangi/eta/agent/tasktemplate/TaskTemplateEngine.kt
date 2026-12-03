package io.github.mangi.eta.agent.tasktemplate

internal object TaskTemplateEngine {
    const val MAX_FIELDS = 8
    private val PLACEHOLDER_REGEX = Regex("\\{\\{\\s*([^{}]+?)\\s*\\}\\}")

    fun fields(prompt: String): List<String> {
        val seen = LinkedHashSet<String>()
        PLACEHOLDER_REGEX.findAll(prompt).forEach { match ->
            val name = match.groupValues[1].trim()
            if (name.isNotEmpty()) seen += name
        }
        return seen.toList()
    }

    fun hasPlaceholders(prompt: String): Boolean = fields(prompt).isNotEmpty()

    fun render(prompt: String, values: Map<String, String>): String? {
        val required = fields(prompt)
        if (required.size > MAX_FIELDS) return null
        if (required.any { values[it].isNullOrBlank() }) return null
        return PLACEHOLDER_REGEX.replace(prompt) { match ->
            val key = match.groupValues[1].trim()
            values[key]?.trim().orEmpty()
        }
    }

    data class StarterTemplate(val title: String, val prompt: String)

    val STARTER_TEMPLATES: List<StarterTemplate> = listOf(
        StarterTemplate(
            title = "小红书搜附近探店",
            prompt = "在小红书搜索「{{城市}} {{关键词}}」，按最新排序整理前 5 条高赞笔记的店名、地址与避坑点。",
        ),
        StarterTemplate(
            title = "全网比价查询",
            prompt = "帮我对比「{{商品名称}}」在淘宝、京东和拼多多的当前到手价与评价，给出性价比最高的购买建议。",
        ),
        StarterTemplate(
            title = "查询火车票余票",
            prompt = "帮我查 {{日期}} 从 {{出发站}} 到 {{到达站}} 的高铁车次、历时与二等座余票。",
        ),
        StarterTemplate(
            title = "总结当前网页并提炼待办",
            prompt = "读取我刚才浏览的网页内容，用 3 条要点总结核心结论，并列出需要我跟进的待办事项。",
        ),
    )
}
