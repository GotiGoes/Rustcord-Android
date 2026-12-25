package app.rustcord.android.ui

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
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TOKEN_REGEX = Regex(
    """(```[\s\S]*?```)|(https?://[^\s<>]+)|(\*\*[^*\n]+\*\*)|(__[^_\n]+__)|(\*[^*\n]+\*)|(~~[^~\n]+~~)|(\|\|[^|\n]+\|\|)|(`[^`\n]+`)|(<@!?(\d+)>|<#(\d+)>|(@(?:everyone|here)\b))"""
)

fun buildDiscordMarkdown(
    raw: String,
    edited: Boolean,
    userLookup: Map<String, String> = emptyMap(),
    channelLookup: Map<String, String> = emptyMap()
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in TOKEN_REGEX.findAll(raw)) {
        if (match.range.first > cursor) {
            append(raw.substring(cursor, match.range.first))
        }
        val token = match.value
        when {
            token.startsWith("```") && token.endsWith("```") && token.length >= 6 -> {
                val inner = token.substring(3, token.length - 3)
                    .substringAfter("\n", token.substring(3, token.length - 3))
                    .trim()
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = Color(0xFF1E1F22),
                        color = Color(0xFFE3E5E8)
                    )
                )
                append("\n$inner\n")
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
            token.startsWith("**") && token.endsWith("**") -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                append(token.substring(2, token.length - 2))
                pop()
            }
            token.startsWith("__") && token.endsWith("__") -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.Underline))
                append(token.substring(2, token.length - 2))
                pop()
            }
            token.startsWith("*") && token.endsWith("*") -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                append(token.substring(1, token.length - 1))
                pop()
            }
            token.startsWith("~~") && token.endsWith("~~") -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                append(token.substring(2, token.length - 2))
                pop()
            }
            token.startsWith("||") && token.endsWith("||") -> {
                pushStyle(
                    SpanStyle(
                        background = Color(0xFF1E1F22),
                        color = Color(0xFF949BA4)
                    )
                )
                append(" ${token.substring(2, token.length - 2)} ")
                pop()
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
            token.startsWith("<@") -> {
                val uid = token.filter { it.isDigit() }
                val name = userLookup[uid] ?: "user"
                pushStyle(
                    SpanStyle(
                        background = RustCordColors.Blurple.copy(alpha = 0.32f),
                        color = Color(0xFFC9CDFB),
                        fontWeight = FontWeight.Medium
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
                        background = RustCordColors.Blurple.copy(alpha = 0.32f),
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
    if (edited) {
        pushStyle(SpanStyle(color = RustCordColors.TextMuted, fontStyle = FontStyle.Italic))
        append(" (edited)")
        pop()
    }
}

private val TIME_FMT_24 = DateTimeFormatter.ofPattern("HH:mm")
private val TIME_FMT_12 = DateTimeFormatter.ofPattern("h:mm a")
private val DATE_HEADER_FMT = DateTimeFormatter.ofPattern("MMMM d, yyyy")
private val SHORT_DATE_FMT_24 = DateTimeFormatter.ofPattern("dd/MM/yy HH:mm")
private val SHORT_DATE_FMT_12 = DateTimeFormatter.ofPattern("dd/MM/yy h:mm a")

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
