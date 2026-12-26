package app.rustcord.android.ui

import app.rustcord.android.CodeHighlight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import coil.compose.AsyncImage
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val INLINE_TOKEN_REGEX = Regex(
    """(\\[\\*_~|`>#\-<\[\]])|(```[\s\S]*?```)|(\[[^\]\n]+]\(<?https?://[^)\s]+\))|(<https?://[^\s<>]+>)|(https?://[^\s<>]+)|(\*\*\*[^*\n]+\*\*\*)|(\*\*[^\n]+?\*\*)|(__[^\n]+?__)|(\*[^*\n]+\*)|((?<![A-Za-z0-9_])_(?!_)[^_\n]+_(?![A-Za-z0-9_]))|(~~[^\n]+?~~)|(\|\|[^|\n]+\|\|)|(`[^`\n]+`)|(<t:(-?\d+)(?::([tTdDfFR]))?>)|(<a?:[a-zA-Z0-9_]+:\d+>)|(</[^:>\n]+:\d+>)|(<@&\d+>)|(<@!?\d+>)|(<#\d+>)|(@(?:everyone|here)\b)"""
)

/** Role id to (name, colour) for `<@&id>` mentions. */
typealias RoleLookup = Map<String, Pair<String, Int>>

private val CUSTOM_EMOJI_REGEX = Regex("<(a?):[a-zA-Z0-9_]+:(\\d+)>")

// Like Discord, a message made only of custom emoji shows them large.
private fun isUnicodeEmojiPart(cp: Int): Boolean =
    cp >= 0x1F000 || cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF || cp in 0x2300..0x23FF ||
        cp == 0x200D || cp == 0xFE0F || cp == 0x20E3

fun isEmojiOnly(raw: String): Boolean {
    val rest = CUSTOM_EMOJI_REGEX.replace(raw, "")
    var custom = rest.length != raw.length
    var unicode = false
    var i = 0
    while (i < rest.length) {
        val cp = rest.codePointAt(i)
        i += Character.charCount(cp)
        if (Character.isWhitespace(cp)) continue
        if (!isUnicodeEmojiPart(cp)) return false
        unicode = true
    }
    return (custom || unicode) && raw.length <= 200
}

fun customEmojiInlineContent(raw: String, fontScale: Float): Map<String, InlineTextContent> {
    val side = (if (isEmojiOnly(raw)) 48f else 20f) * fontScale
    return CUSTOM_EMOJI_REGEX.findAll(raw).associate { match ->
        val (animated, id) = match.destructured
        val ext = if (animated == "a") "gif" else "png"
        "emoji_$id" to InlineTextContent(
            Placeholder(side.sp, side.sp, PlaceholderVerticalAlign.TextCenter)
        ) { alt ->
            AsyncImage(
                model = "https://cdn.discordapp.com/emojis/$id.$ext?size=128",
                contentDescription = alt,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

fun buildDiscordMarkdown(
    raw: String,
    edited: Boolean,
    userLookup: Map<String, String> = emptyMap(),
    channelLookup: Map<String, String> = emptyMap(),
    use24Hour: Boolean = true,
    accentColor: Color = RustCordColors.Blurple,
    revealedSpoilers: Set<Int> = emptySet(),
    onToggleSpoiler: ((Int) -> Unit)? = null,
    roleLookup: RoleLookup = emptyMap()
): AnnotatedString = buildAnnotatedString {
    var spoilerIndex = 0

    // Preprocess line-level Markdown prefixes (headings, subtext, blockquotes) outside code blocks
    // Keep the arm in Discord's /shrug, which escaping would swallow.
    val segments = splitCodeBlocks(raw.replace("¯\\_(ツ)", "¯\\\\\\_(ツ)"))
    segments.forEach { (isCodeBlock, segText) ->
        if (isCodeBlock) {
            val rawInner = segText.removePrefix("```").removeSuffix("```")
            val nlIdx = rawInner.indexOf('\n')
            var language = ""
            var inner = rawInner
            if (nlIdx >= 0) {
                val firstLine = rawInner.substring(0, nlIdx).trim()
                if (firstLine.isEmpty() || firstLine.matches(Regex("[a-zA-Z0-9_+#.-]{1,20}"))) {
                    language = firstLine
                    inner = rawInner.substring(nlIdx + 1)
                }
            }
            append("\n")
            appendCodeBlock(inner.trim('\n').trimEnd(), language)
            append("\n")
        } else {
            val lines = segText.split("\n")
            var quotingRest = false
            lines.forEachIndexed { lineIdx, rawLine ->
                if (lineIdx > 0) append("\n")
                var line = rawLine
                if (line.startsWith(">>> ")) {
                    quotingRest = true
                    line = "> " + line.removePrefix(">>> ")
                } else if (quotingRest) {
                    line = "> $line"
                }
                val bullet = BULLET_REGEX.find(line)
                if (bullet != null) {
                    val indent = if (bullet.groupValues[1].isEmpty()) "  •  " else "       ◦  "
                    line = indent + line.substring(bullet.range.last + 1)
                }
                when {
                    line.startsWith("### ") -> {
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 15.5.sp))
                        spoilerIndex = appendInlineTokens(
                            line.removePrefix("### "),
                            userLookup,
                            channelLookup,
                            use24Hour,
                            accentColor,
                            revealedSpoilers,
                            onToggleSpoiler,
                            spoilerIndex,
                            roleLookup
                        )
                        pop()
                    }
                    line.startsWith("## ") -> {
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 17.sp))
                        spoilerIndex = appendInlineTokens(
                            line.removePrefix("## "),
                            userLookup,
                            channelLookup,
                            use24Hour,
                            accentColor,
                            revealedSpoilers,
                            onToggleSpoiler,
                            spoilerIndex,
                            roleLookup
                        )
                        pop()
                    }
                    line.startsWith("# ") -> {
                        pushStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, fontSize = 19.sp))
                        spoilerIndex = appendInlineTokens(
                            line.removePrefix("# "),
                            userLookup,
                            channelLookup,
                            use24Hour,
                            accentColor,
                            revealedSpoilers,
                            onToggleSpoiler,
                            spoilerIndex,
                            roleLookup
                        )
                        pop()
                    }
                    line.startsWith("-# ") -> {
                        pushStyle(SpanStyle(color = RustCordColors.TextMuted, fontSize = 11.5.sp))
                        spoilerIndex = appendInlineTokens(
                            line.removePrefix("-# "),
                            userLookup,
                            channelLookup,
                            use24Hour,
                            accentColor,
                            revealedSpoilers,
                            onToggleSpoiler,
                            spoilerIndex,
                            roleLookup
                        )
                        pop()
                    }
                    line.startsWith("> ") -> {
                        pushStyle(SpanStyle(color = RustCordColors.TextMuted, fontWeight = FontWeight.Bold))
                        append("┃ ")
                        pop()
                        pushStyle(SpanStyle(color = RustCordColors.TextSecondary))
                        spoilerIndex = appendInlineTokens(
                            line.removePrefix("> "),
                            userLookup,
                            channelLookup,
                            use24Hour,
                            accentColor,
                            revealedSpoilers,
                            onToggleSpoiler,
                            spoilerIndex,
                            roleLookup
                        )
                        pop()
                    }
                    else -> {
                        spoilerIndex = appendInlineTokens(
                            line,
                            userLookup,
                            channelLookup,
                            use24Hour,
                            accentColor,
                            revealedSpoilers,
                            onToggleSpoiler,
                            spoilerIndex,
                            roleLookup
                        )
                    }
                }
            }
        }
    }

    if (edited) {
        pushStyle(SpanStyle(color = RustCordColors.TextMuted, fontStyle = FontStyle.Italic, fontSize = 11.5.sp))
        append(" (edited)")
        pop()
    }
}

private val CODE_BLOCK_REGEX = Regex("""```[\s\S]*?```""")

private fun splitCodeBlocks(raw: String): List<Pair<Boolean, String>> {
    val result = mutableListOf<Pair<Boolean, String>>()
    var cursor = 0
    for (m in CODE_BLOCK_REGEX.findAll(raw)) {
        if (m.range.first > cursor) {
            result.add(false to raw.substring(cursor, m.range.first))
        }
        result.add(true to m.value)
        cursor = m.range.last + 1
    }
    if (cursor < raw.length) {
        result.add(false to raw.substring(cursor))
    }
    return result
}

private fun AnnotatedString.Builder.appendInlineTokens(
    raw: String,
    userLookup: Map<String, String>,
    channelLookup: Map<String, String>,
    use24Hour: Boolean,
    accentColor: Color,
    revealedSpoilers: Set<Int>,
    onToggleSpoiler: ((Int) -> Unit)?,
    startSpoilerIdx: Int,
    roleLookup: RoleLookup
): Int {
    var cursor = 0
    var spoilerIdx = startSpoilerIdx
    for (match in INLINE_TOKEN_REGEX.findAll(raw)) {
        if (match.range.first > cursor) {
            append(raw.substring(cursor, match.range.first))
        }
        val token = match.value
        fun nested(marker: Int, style: SpanStyle) {
            pushStyle(style)
            spoilerIdx = appendInlineTokens(
                token.substring(marker, token.length - marker), userLookup, channelLookup, use24Hour,
                accentColor, revealedSpoilers, onToggleSpoiler, spoilerIdx, roleLookup
            )
            pop()
        }
        when {
            token.length == 2 && token[0] == '\\' -> append(token.substring(1))
            token.startsWith("<http") -> {
                val url = token.substring(1, token.length - 1)
                pushLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = Color(0xFF00A8FC)))))
                append(url)
                pop()
            }
            token.startsWith("</") -> {
                pushStyle(SpanStyle(background = accentColor.copy(alpha = 0.22f), color = Color(0xFFC9CDFB)))
                append(" /${token.substring(2, token.lastIndexOf(':'))} ")
                pop()
            }
            token.startsWith("<@&") -> {
                val role = roleLookup[token.filter { it.isDigit() }]
                val rgb = role?.second ?: 0
                val color = if (rgb != 0) Color(0xFF000000L or rgb.toLong()) else Color(0xFFC9CDFB)
                pushStyle(SpanStyle(color = color, background = color.copy(alpha = 0.18f), fontWeight = FontWeight.Medium))
                append(" @${role?.first ?: "role"} ")
                pop()
            }
            token.startsWith("[") && token.contains("](") && token.endsWith(")") -> {
                val sep = token.indexOf("](")
                val label = token.substring(1, sep)
                val url = token.substring(sep + 2, token.length - 1).removeSurrounding("<", ">")
                pushLink(
                    LinkAnnotation.Url(
                        url = url,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = Color(0xFF00A8FC),
                                textDecoration = TextDecoration.Underline
                            )
                        )
                    )
                )
                append(label)
                pop()
            }
            token.startsWith("http://") || token.startsWith("https://") -> {
                pushLink(
                    LinkAnnotation.Url(
                        url = token,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = Color(0xFF00A8FC),
                                textDecoration = TextDecoration.Underline
                            )
                        )
                    )
                )
                append(token)
                pop()
            }
            token.startsWith("***") && token.endsWith("***") ->
                nested(3, SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic))
            token.startsWith("**") && token.endsWith("**") -> nested(2, SpanStyle(fontWeight = FontWeight.Bold))
            token.startsWith("__") && token.endsWith("__") ->
                nested(2, SpanStyle(textDecoration = TextDecoration.Underline))
            token.startsWith("*") && token.endsWith("*") -> nested(1, SpanStyle(fontStyle = FontStyle.Italic))
            token.startsWith("_") && token.endsWith("_") -> nested(1, SpanStyle(fontStyle = FontStyle.Italic))
            token.startsWith("~~") && token.endsWith("~~") ->
                nested(2, SpanStyle(textDecoration = TextDecoration.LineThrough))
            token.startsWith("||") && token.endsWith("||") -> {
                val myIdx = spoilerIdx++
                val isRevealed = myIdx in revealedSpoilers
                val inner = token.substring(2, token.length - 2)
                val style = if (isRevealed) {
                    SpanStyle(
                        background = Color(0xFF404249),
                        color = Color(0xFFF2F3F5)
                    )
                } else {
                    SpanStyle(
                        background = Color(0xFF1E1F22),
                        color = Color.Transparent
                    )
                }
                if (onToggleSpoiler != null) {
                    pushLink(
                        LinkAnnotation.Clickable(
                            tag = "spoiler_$myIdx",
                            styles = TextLinkStyles(style = style),
                            linkInteractionListener = { onToggleSpoiler(myIdx) }
                        )
                    )
                    append(" $inner ")
                    pop()
                } else {
                    pushStyle(style)
                    append(" $inner ")
                    pop()
                }
            }
            token.startsWith("`") && token.endsWith("`") -> {
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = Color(0xFF1E1F22),
                        color = Color(0xFFE3E5E8)
                    )
                )
                append(" ${token.substring(1, token.length - 1)} ")
                pop()
            }
            token.startsWith("<t:") && token.endsWith(">") -> {
                val body = token.removePrefix("<t:").removeSuffix(">")
                val parts = body.split(":")
                val epochSec = parts.firstOrNull()?.toLongOrNull()
                val styleCode = parts.getOrNull(1) ?: "f"
                val formatted = if (epochSec != null) {
                    formatDiscordDynamicTimestamp(epochSec, styleCode, use24Hour)
                } else {
                    token
                }
                pushStyle(
                    SpanStyle(
                        background = Color(0xFF3F4147),
                        color = Color(0xFFE3E5E8)
                    )
                )
                append(" $formatted ")
                pop()
            }
            (token.startsWith("<:") || token.startsWith("<a:")) && token.endsWith(">") -> {
                val parts = token.removeSuffix(">").split(":")
                val emojiName = parts.getOrNull(1) ?: "emoji"
                pushStyle(
                    SpanStyle(
                        background = Color(0xFF383A40),
                        color = Color(0xFFE3E5E8),
                        fontWeight = FontWeight.Medium
                    )
                )
                val emojiId = parts.getOrNull(2)
                if (emojiId != null) {
                    appendInlineContent("emoji_$emojiId", ":$emojiName:")
                } else {
                    append(":$emojiName:")
                }
                pop()
            }
            token.startsWith("<@") -> {
                val uid = token.filter { it.isDigit() }
                val name = userLookup[uid] ?: "user"
                val style = SpanStyle(
                    background = accentColor.copy(alpha = 0.22f),
                    color = Color(0xFFC9CDFB),
                    fontWeight = FontWeight.Medium
                )
                pushLink(
                    LinkAnnotation.Clickable(
                        tag = "user_$uid",
                        styles = TextLinkStyles(style = style),
                        linkInteractionListener = { MentionClicks.handler?.invoke(uid, name) }
                    )
                )
                append(" @$name ")
                pop()
            }
            token.startsWith("<#") -> {
                val cid = token.filter { it.isDigit() }
                val name = channelLookup[cid] ?: "channel"
                pushStyle(
                    SpanStyle(
                        background = accentColor.copy(alpha = 0.22f),
                        color = Color(0xFFC9CDFB),
                        fontWeight = FontWeight.Medium
                    )
                )
                append(" #$name ")
                pop()
            }
            token == "@everyone" || token == "@here" -> {
                pushStyle(
                    SpanStyle(
                        background = RustCordColors.MentionBar.copy(alpha = 0.28f),
                        color = Color(0xFFFFD580),
                        fontWeight = FontWeight.SemiBold
                    )
                )
                append(" $token ")
                pop()
            }
            else -> append(token)
        }
        cursor = match.range.last + 1
    }
    if (cursor < raw.length) {
        append(raw.substring(cursor))
    }
    return spoilerIdx
}

private val BULLET_REGEX = Regex("""^(\s*)[-*] +""")

private val ANSI_FG = longArrayOf(0xFF4F545C, 0xFFDC322F, 0xFF859900, 0xFFB58900, 0xFF268BD2, 0xFFD33682, 0xFF2AA198, 0xFFFFFFFF)
private val ANSI_BG = longArrayOf(0xFF002B36, 0xFFCB4B16, 0xFF586E75, 0xFF657B83, 0xFF839496, 0xFF6C71C4, 0xFF93A1A1, 0xFFFDF6E3)

private fun codeColor(kind: CodeHighlight.Kind) = when (kind) {
    CodeHighlight.Kind.KEYWORD -> Color(0xFFFF7B72)
    CodeHighlight.Kind.STRING -> Color(0xFFA5D6FF)
    CodeHighlight.Kind.COMMENT -> Color(0xFF8B949E)
    CodeHighlight.Kind.NUMBER -> Color(0xFF79C0FF)
    CodeHighlight.Kind.TYPE -> Color(0xFFFFA657)
    CodeHighlight.Kind.FUNCTION -> Color(0xFFD2A8FF)
    CodeHighlight.Kind.ADDED -> Color(0xFF7EE787)
    CodeHighlight.Kind.REMOVED -> Color(0xFFFFA198)
    CodeHighlight.Kind.META -> Color(0xFF79C0FF)
}

/** Appends a monospace block with syntax or ANSI colouring. */
fun AnnotatedString.Builder.appendCodeBlock(source: String, language: String) {
    pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0xFF1E1F22), color = Color(0xFFE3E5E8)))
    val base = length
    if (language.equals("ansi", ignoreCase = true)) {
        val (text, runs) = CodeHighlight.parseAnsi(source)
        append(text)
        runs.forEach { run ->
            addStyle(
                SpanStyle(
                    color = run.foreground?.let { Color(ANSI_FG[it - 30]) } ?: Color.Unspecified,
                    background = run.background?.let { Color(ANSI_BG[it - 40]) } ?: Color.Unspecified,
                    fontWeight = if (run.bold) FontWeight.Bold else null,
                    textDecoration = if (run.underline) TextDecoration.Underline else null
                ),
                base + run.start, base + run.end
            )
        }
    } else {
        append(source)
        CodeHighlight.highlight(source, language).forEach {
            addStyle(SpanStyle(color = codeColor(it.kind)), base + it.start, base + it.end)
        }
    }
    pop()
}

private val TIME_FMT_24 = DateTimeFormatter.ofPattern("HH:mm")
private val TIME_FMT_12 = DateTimeFormatter.ofPattern("h:mm a")
private val LONG_TIME_FMT_24 = DateTimeFormatter.ofPattern("HH:mm:ss")
private val LONG_TIME_FMT_12 = DateTimeFormatter.ofPattern("h:mm:ss a")
private val DATE_HEADER_FMT = DateTimeFormatter.ofPattern("MMMM d, yyyy")
private val SHORT_DATE_ONLY_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val SHORT_DATE_FMT_24 = DateTimeFormatter.ofPattern("dd/MM/yy HH:mm")
private val SHORT_DATE_FMT_12 = DateTimeFormatter.ofPattern("dd/MM/yy h:mm a")
private val FULL_DATE_24 = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy HH:mm")
private val FULL_DATE_12 = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy h:mm a")
private val MED_DATE_24 = DateTimeFormatter.ofPattern("MMMM d, yyyy HH:mm")
private val MED_DATE_12 = DateTimeFormatter.ofPattern("MMMM d, yyyy h:mm a")

private fun formatDiscordDynamicTimestamp(epochSec: Long, style: String, use24Hour: Boolean): String {
    return runCatching {
        val zoned = Instant.ofEpochSecond(epochSec).atZone(ZoneId.systemDefault())
        when (style) {
            "t" -> zoned.format(if (use24Hour) TIME_FMT_24 else TIME_FMT_12)
            "T" -> zoned.format(if (use24Hour) LONG_TIME_FMT_24 else LONG_TIME_FMT_12)
            "d" -> zoned.format(SHORT_DATE_ONLY_FMT)
            "D" -> zoned.format(DATE_HEADER_FMT)
            "F" -> zoned.format(if (use24Hour) FULL_DATE_24 else FULL_DATE_12)
            "R" -> {
                val diffSec = Instant.now().epochSecond - epochSec
                val future = diffSec < 0
                val a = abs(diffSec)
                val unit = when {
                    a < 60 -> "$a second${if (a == 1L) "" else "s"}"
                    a < 3600 -> "${a / 60} minute${if (a / 60 == 1L) "" else "s"}"
                    a < 86400 -> "${a / 3600} hour${if (a / 3600 == 1L) "" else "s"}"
                    a < 2592000 -> "${a / 86400} day${if (a / 86400 == 1L) "" else "s"}"
                    a < 31536000 -> "${a / 2592000} month${if (a / 2592000 == 1L) "" else "s"}"
                    else -> "${a / 31536000} year${if (a / 31536000 == 1L) "" else "s"}"
                }
                if (future) "in $unit" else "$unit ago"
            }
            else -> zoned.format(if (use24Hour) MED_DATE_24 else MED_DATE_12)
        }
    }.getOrElse { "<t:$epochSec:$style>" }
}

fun formatLocalTimestamp(iso: String, use24Hour: Boolean = true): String {
    return runCatching {
        val zoned = OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault())
        val today = LocalDate.now()
        val msgDate = zoned.toLocalDate()
        val timeFmt = if (use24Hour) TIME_FMT_24 else TIME_FMT_12
        val dateFmt = if (use24Hour) SHORT_DATE_FMT_24 else SHORT_DATE_FMT_12
        when (msgDate) {
            today -> "Today at ${zoned.format(timeFmt)}"
            today.minusDays(1) -> "Yesterday at ${zoned.format(timeFmt)}"
            else -> zoned.format(dateFmt)
        }
    }.getOrElse {
        if (iso.length >= 16) iso.substring(11, 16) else iso
    }
}

fun formatDateDivider(iso: String): String {
    return runCatching {
        OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault()).format(DATE_HEADER_FMT)
    }.getOrElse { "" }
}

/** Set by MainActivity so a tapped @mention can open that profile. */
object MentionClicks {
    var handler: ((userId: String, name: String) -> Unit)? = null
}
