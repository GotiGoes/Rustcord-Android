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
import java.time.OffsetDateTime
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TOKEN_REGEX = Regex(
    """(https?://[^\s<>]+)|(\*\*[^*\n]+\*\*)|(\*[^*\n]+\*)|(~~[^~\n]+~~)|(`[^`\n]+`)|(<@!?\d+>|<#\d+>)"""
)

fun buildDiscordMarkdown(raw: String, edited: Boolean): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in TOKEN_REGEX.findAll(raw)) {
        if (match.range.first > cursor) {
            append(raw.substring(cursor, match.range.first))
        }
        val token = match.value
        when {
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
            token.startsWith("<@") || token.startsWith("<#") -> {
                pushStyle(
                    SpanStyle(
                        background = RustCordColors.Blurple.copy(alpha = 0.32f),
                        color = Color(0xFFC9CDFB),
                        fontWeight = FontWeight.Medium
                    )
                )
                val label = if (token.startsWith("<#")) "#channel" else "@user"
                append(" $label ")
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

private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")
private val DATE_HEADER_FMT = DateTimeFormatter.ofPattern("MMMM d, yyyy")
private val SHORT_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yy HH:mm")

fun formatLocalTimestamp(iso: String): String {
    return runCatching {
        val zoned = OffsetDateTime.parse(iso).atZoneSameInstant(ZoneId.systemDefault())
        val today = LocalDate.now()
        val msgDate = zoned.toLocalDate()
        when (msgDate) {
            today -> "Today at ${zoned.format(TIME_FMT)}"
            today.minusDays(1) -> "Yesterday at ${zoned.format(TIME_FMT)}"
            else -> zoned.format(SHORT_DATE_FMT)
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
