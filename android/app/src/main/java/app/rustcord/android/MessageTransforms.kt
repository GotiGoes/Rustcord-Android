package app.rustcord.android

import java.net.URLEncoder
import java.time.ZonedDateTime

/** Plain-Kotlin ports of desktop Rencord plugin logic. */
object MessageTransforms {
    private val PROTECTED = Regex("""```[\s\S]*?```|`[^`\n]+`|<t:-?\d+(?::[tTdDfFR])?>|https?://\S+""")
    private val CODE_ONLY = Regex("""```[\s\S]*?```|`[^`\n]+`""")

    private fun outside(text: String, protected: Regex, change: (String) -> String): String {
        val out = StringBuilder()
        var cursor = 0
        for (m in protected.findAll(text)) {
            out.append(change(text.substring(cursor, m.range.first))).append(m.value)
            cursor = m.range.last + 1
        }
        return out.append(change(text.substring(cursor))).toString()
    }

    /** One `find => replace` rule per line. */
    fun parseRules(raw: String): List<Pair<String, String>> = raw.lines().mapNotNull { line ->
        val at = line.indexOf("=>")
        if (at < 0) return@mapNotNull null
        val find = line.substring(0, at).trim()
        if (find.isEmpty()) null else find to line.substring(at + 2).trim()
    }

    fun textReplace(text: String, rules: List<Pair<String, String>>): String =
        if (rules.isEmpty()) text else outside(text, CODE_ONLY) { part ->
            rules.fold(part) { acc, (find, replace) -> acc.replace(find, replace) }
        }

    private val CLOCK = Regex("""(?<![\w:])([01]?\d|2[0-3]):([0-5]\d)(?![\w:])""")

    /** `HH:MM` becomes a live timestamp for today, or tomorrow if that time has passed. */
    fun sendTimestamps(text: String, now: ZonedDateTime = ZonedDateTime.now()): String =
        outside(text, PROTECTED) { part ->
            CLOCK.replace(part) { m ->
                var at = now.withHour(m.groupValues[1].toInt()).withMinute(m.groupValues[2].toInt())
                    .withSecond(0).withNano(0)
                if (at.isBefore(now.withSecond(0).withNano(0))) at = at.plusDays(1)
                "<t:${at.toEpochSecond()}:t>"
            }
        }

    fun snowflakeMillis(id: String): Long? = id.toLongOrNull()?.let { (it ushr 22) + 1420070400000L }

    fun isSpoilerFile(filename: String) = filename.startsWith("SPOILER_")

    /** Non-spoiler HTTPS attachment links, one per line. */
    fun attachmentLinks(files: List<Pair<String, String>>): String =
        files.filter { (name, url) -> !isSpoilerFile(name) && url.startsWith("https://") }
            .joinToString("\n") { it.second }

    fun reverseImageSearch(imageUrl: String): List<Pair<String, String>> {
        val q = URLEncoder.encode(imageUrl, "UTF-8")
        return listOf(
            "Google Lens" to "https://lens.google.com/uploadbyurl?url=$q",
            "Yandex" to "https://yandex.com/images/search?rpt=imageview&url=$q",
            "TinEye" to "https://tineye.com/search?url=$q",
            "Bing" to "https://www.bing.com/images/search?view=detailv2&iss=sbi&q=imgurl:$q",
            "SauceNAO" to "https://saucenao.com/search.php?url=$q",
            "IQDB" to "https://iqdb.org/?url=$q"
        )
    }

    private val TRUSTED = listOf(
        "discord.com", "discord.gg", "discordapp.com", "discordapp.net", "discord.new",
        "discord.gift", "discordstatus.com"
    )

    fun hostOf(url: String): String =
        runCatching { java.net.URI(url).host?.lowercase() }.getOrNull().orEmpty()

    /** False for links that should show the "Leaving RustCord" prompt. */
    fun isTrustedLink(url: String): Boolean {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return true
        // Anything java.net.URI cannot parse (or that carries user info) is never trusted.
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        if (uri.userInfo != null) return false
        val host = uri.host?.lowercase() ?: return false
        return TRUSTED.any { host == it || host.endsWith(".$it") }
    }

    private val TEXT_EXTENSIONS = setOf(
        "txt", "md", "log", "json", "yaml", "yml", "toml", "ini", "cfg", "csv", "xml", "html", "css",
        "js", "ts", "jsx", "tsx", "rs", "py", "kt", "java", "c", "h", "cpp", "hpp", "cs", "go", "lua",
        "sh", "bat", "ps1", "sql", "diff", "patch"
    )

    fun textFileLanguage(filename: String): String? =
        filename.substringAfterLast('.', "").lowercase().takeIf { it in TEXT_EXTENSIONS }
}
