package app.rustcord.android

import android.net.Uri
import org.json.JSONObject
import java.util.UUID

enum class RencordCategory(val label: String) {
    PRIVACY("Privacy"),
    CHAT("Chat"),
    UI("Interface"),
    VOICE("Voice"),
    DEVELOPER("Developer")
}

data class RencordPluginMeta(
    val id: String,
    val name: String,
    val description: String,
    val category: RencordCategory,
    val defaultEnabled: Boolean = false
)

/**
 * Rencord: RustCord's built-in mod system (ported from desktop crates/rencord).
 * All plugins listed here are wired directly into the Android chat, voice, and UI pipeline.
 */
object RencordRegistry {
    const val CLEAR_URLS = "clear_urls"
    const val SILENT_TYPING = "silent_typing"
    const val ANONYMISE_FILE_NAMES = "anonymise_file_names"
    const val STREAMER_MODE_ON_STREAM = "streamer_mode_on_stream"
    const val DO_NOT_TRACK = "do_not_track"

    const val MESSAGE_LOGGER = "message_logger"
    const val NO_REPLY_MENTION = "no_reply_mention"
    const val CHARACTER_COUNTER = "character_counter"
    const val UNINDENT = "unindent"
    const val SILENT_MESSAGE_TOGGLE = "silent_message_toggle"
    const val SHOW_ME_YOUR_NAME = "show_me_your_name"
    const val COPY_MESSAGE_QUOTE = "copy_message_quote"
    const val COPY_MESSAGE_TIMESTAMP = "copy_message_timestamp"
    const val VIEW_RAW = "view_raw"

    const val BETTER_ROLE_DOT = "better_role_dot"
    const val MEMBER_COUNT = "member_count"
    const val CALL_TIMER = "call_timer"
    const val VOICE_CHAT_DOUBLE_CLICK = "voice_chat_double_click"
    const val FAKE_NITRO_EMOJI = "fake_nitro_emoji"
    const val CHANNEL_EXPORTER = "channel_exporter"
    const val AUTO_SCROLL_BOTTOM = "auto_scroll_bottom"
    const val HIDE_BLOCKED_MESSAGES = "hide_blocked_messages"

    const val TEXT_REPLACE = "text_replace"
    const val SEND_TIMESTAMPS = "send_timestamps"
    const val REPLY_TIMESTAMP = "reply_timestamp"
    const val SERVER_DETAILS = "server_details"
    const val OWNER_CROWN = "force_owner_crown"
    const val STAFF_TAG = "staff_tag"
    const val PLATFORM_INDICATORS = "platform_indicators"
    const val TIMEOUT_DURATION = "show_timeout_duration"
    const val COPY_ATTACHMENT_LINKS = "copy_attachment_links"
    const val REVERSE_IMAGE_SEARCH = "reverse_image_search"
    const val ALWAYS_TRUST = "always_trust"
    const val NO_MOSAIC = "no_mosaic"

    val ALL_PLUGINS: List<RencordPluginMeta> = listOf(
        RencordPluginMeta(TEXT_REPLACE, "TextReplace", "Your own find => replace rules, run on messages you send.", RencordCategory.CHAT, false),
        RencordPluginMeta(SEND_TIMESTAMPS, "SendTimestamps", "Write HH:MM in a message and it becomes a live Discord timestamp.", RencordCategory.CHAT, false),
        RencordPluginMeta(REPLY_TIMESTAMP, "ReplyTimestamp", "Shows when the replied-to message was sent.", RencordCategory.UI, false),
        RencordPluginMeta(COPY_ATTACHMENT_LINKS, "CopyAttachmentLinks", "Copy a message's attachment links (spoilers excluded).", RencordCategory.CHAT, false),
        RencordPluginMeta(REVERSE_IMAGE_SEARCH, "ReverseImageSearch", "Search an opened picture with Google Lens, Yandex, TinEye and more.", RencordCategory.UI, false),
        RencordPluginMeta(ALWAYS_TRUST, "AlwaysTrust", "Open links to other sites without the Leaving RustCord prompt.", RencordCategory.PRIVACY, false),
        RencordPluginMeta(SERVER_DETAILS, "ServerDetails", "Members, boosts and creation date in server info.", RencordCategory.UI, false),
        RencordPluginMeta(OWNER_CROWN, "ForceOwnerCrown", "Crown beside the server owner's messages.", RencordCategory.UI, false),
        RencordPluginMeta(STAFF_TAG, "StaffTag", "Tags admins and moderators beside their names.", RencordCategory.UI, false),
        RencordPluginMeta(PLATFORM_INDICATORS, "PlatformIndicators", "Shows whether someone is on desktop, mobile or web.", RencordCategory.UI, false),
        RencordPluginMeta(TIMEOUT_DURATION, "ShowTimeoutDuration", "Shows how long a timed-out member has left.", RencordCategory.UI, false),
        RencordPluginMeta(NO_MOSAIC, "NoMosaic", "Show multiple images separately instead of as a grid.", RencordCategory.UI, false),
        RencordPluginMeta(
            id = CLEAR_URLS,
            name = "ClearURLs",
            description = "Automatically strips tracking parameters (utm_*, fbclid, si, gclid, igshid) from links you send.",
            category = RencordCategory.PRIVACY,
            defaultEnabled = true
        ),
        RencordPluginMeta(
            id = SILENT_TYPING,
            name = "SilentTyping",
            description = "Suppresses outbound typing indicators so others don't see when you are typing.",
            category = RencordCategory.PRIVACY,
            defaultEnabled = false
        ),
        RencordPluginMeta(
            id = ANONYMISE_FILE_NAMES,
            name = "AnonymiseFileNames",
            description = "Replaces uploaded attachment filenames with random hex strings before sending.",
            category = RencordCategory.PRIVACY,
            defaultEnabled = false
        ),
        RencordPluginMeta(
            id = STREAMER_MODE_ON_STREAM,
            name = "StreamerModeOnStream",
            description = "Automatically enables Streamer Mode whenever screen sharing is active.",
            category = RencordCategory.PRIVACY,
            defaultEnabled = true
        ),
        RencordPluginMeta(
            id = DO_NOT_TRACK,
            name = "DoNotTrack",
            description = "Blocks Discord telemetry/science events locally (always respected by RustCord core).",
            category = RencordCategory.PRIVACY,
            defaultEnabled = true
        ),
        RencordPluginMeta(
            id = MESSAGE_LOGGER,
            name = "MessageLogger",
            description = "Keeps deleted messages visible in chat with a red tint and preserves original edited text.",
            category = RencordCategory.CHAT,
            defaultEnabled = false
        ),
        RencordPluginMeta(
            id = NO_REPLY_MENTION,
            name = "NoReplyMention",
            description = "Defaults reply mentions to OFF so replying doesn't ping the author automatically.",
            category = RencordCategory.CHAT,
            defaultEnabled = false
        ),
        RencordPluginMeta(
            id = CHARACTER_COUNTER,
            name = "CharacterCounter",
            description = "Displays a live character counter (len / 2000) inside the message composer.",
            category = RencordCategory.CHAT,
            defaultEnabled = true
        ),
        RencordPluginMeta(
            id = UNINDENT,
            name = "Unindent",
            description = "Trims common leading indentation inside fenced code blocks before sending.",
            category = RencordCategory.CHAT,
            defaultEnabled = true
        ),
        RencordPluginMeta(
            id = SILENT_MESSAGE_TOGGLE,
            name = "SilentMessageToggle",
            description = "Adds a bell-off toggle to the composer to send @silent messages without push notifications.",
            category = RencordCategory.CHAT,
            defaultEnabled = true
        ),
        RencordPluginMeta(
            id = SHOW_ME_YOUR_NAME,
            name = "ShowMeYourName",
            description = "Displays @username alongside server nicknames in chat messages.",
            category = RencordCategory.UI,
            defaultEnabled = false
        ),
        RencordPluginMeta(
            id = BETTER_ROLE_DOT,
            name = "BetterRoleDot",
            description = "Shows a colored role dot next to usernames in chat (matches RustCord accessibility style).",
            category = RencordCategory.UI,
            defaultEnabled = false
        ),
        RencordPluginMeta(
            id = MEMBER_COUNT,
            name = "MemberCount",
            description = "Shows an online / total member count pill in the channel header and member drawer.",
            category = RencordCategory.UI,
            defaultEnabled = true
        ),
        RencordPluginMeta(
            id = CALL_TIMER,
            name = "CallTimer",
            description = "Displays a live elapsed duration timer (MM:SS) in the Voice Connected bar and Voice Room.",
            category = RencordCategory.VOICE,
            defaultEnabled = true
        ),
        RencordPluginMeta(
            id = VOICE_CHAT_DOUBLE_CLICK,
            name = "VoiceChatDoubleClick",
            description = "Requires tapping a voice channel twice to join, preventing accidental voice connections.",
            category = RencordCategory.VOICE,
            defaultEnabled = false
        ),
        RencordPluginMeta(
            id = FAKE_NITRO_EMOJI,
            name = "FakeNitro Emoji Links",
            description = "Converts custom <:emoji:id> tags into CDN image links when sending so non-Nitro accounts can use custom emojis anywhere.",
            category = RencordCategory.CHAT,
            defaultEnabled = false
        ),
        RencordPluginMeta(
            id = CHANNEL_EXPORTER,
            name = "Channel Chat Exporter",
            description = "Adds Export Chat (.txt) to the channel menu to copy a timestamped transcript of loaded messages.",
            category = RencordCategory.DEVELOPER,
            defaultEnabled = true
        ),
        RencordPluginMeta(
            id = AUTO_SCROLL_BOTTOM,
            name = "Auto-Scroll on New Message",
            description = "Automatically scrolls to the newest message whenever incoming chat arrives.",
            category = RencordCategory.UI,
            defaultEnabled = true
        ),
        RencordPluginMeta(
            id = HIDE_BLOCKED_MESSAGES,
            name = "Hide Blocked Messages",
            description = "Completely hides messages sent by users you have blocked.",
            category = RencordCategory.PRIVACY,
            defaultEnabled = false
        ),
        RencordPluginMeta(
            id = COPY_MESSAGE_QUOTE,
            name = "CopyMessageQuote",
            description = "Adds 'Copy as Quote' (> quoted text) to the message long-press menu.",
            category = RencordCategory.CHAT,
            defaultEnabled = true
        ),
        RencordPluginMeta(
            id = COPY_MESSAGE_TIMESTAMP,
            name = "CopyMessageTimestamp",
            description = "Adds 'Copy Discord Timestamp' (<t:unix:F>) to the message long-press menu.",
            category = RencordCategory.CHAT,
            defaultEnabled = true
        ),
        RencordPluginMeta(
            id = VIEW_RAW,
            name = "ViewRaw",
            description = "Adds 'View Raw JSON' to the message long-press menu to inspect raw message payloads.",
            category = RencordCategory.DEVELOPER,
            defaultEnabled = false
        )
    )

    val DEFAULT_ENABLED_IDS: Set<String> = ALL_PLUGINS.filter { it.defaultEnabled }.map { it.id }.toSet()
}

object RencordEngine {
    private val TRACKING_PARAMS = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "utm_id",
        "fbclid", "gclid", "dclid", "msclkid", "yclid", "igshid", "igsh", "si",
        "feature", "ref", "ref_src", "ref_url", "mc_cid", "mc_eid", "_hsenc", "_hsmi",
        "mkt_tok", "spm", "s", "t", "share_id", "mibextid"
    )

    private val URL_REGEX = Regex("""https?://[^\s<>()"]+""")
    private val CODE_BLOCK_REGEX = Regex("""```([a-zA-Z0-9_+-]*)\n([\s\S]*?)```""")

    fun cleanUrlsInText(text: String): String {
        if (!text.contains("http://") && !text.contains("https://")) return text
        return URL_REGEX.replace(text) { match ->
            cleanSingleUrl(match.value)
        }
    }

    fun cleanSingleUrl(rawUrl: String): String {
        return runCatching {
            val uri = Uri.parse(rawUrl)
            val queryNames = uri.queryParameterNames
            if (queryNames.isEmpty()) return rawUrl
            val kept = queryNames.filterNot { name ->
                val lower = name.lowercase()
                lower in TRACKING_PARAMS || lower.startsWith("utm_")
            }
            if (kept.size == queryNames.size) return rawUrl
            val builder = uri.buildUpon().clearQuery()
            for (name in kept) {
                uri.getQueryParameters(name).forEach { value ->
                    builder.appendQueryParameter(name, value)
                }
            }
            builder.build().toString()
        }.getOrDefault(rawUrl)
    }

    fun unindentCodeBlocks(text: String): String {
        if (!text.contains("```")) return text
        return CODE_BLOCK_REGEX.replace(text) { match ->
            val lang = match.groupValues[1]
            val body = match.groupValues[2]
            val lines = body.lines()
            val minIndent = lines
                .filter { it.isNotBlank() }
                .minOfOrNull { line -> line.takeWhile { it == ' ' || it == '\t' }.length }
                ?: 0
            if (minIndent <= 0) {
                match.value
            } else {
                val trimmed = lines.joinToString("\n") { line ->
                    if (line.length >= minIndent) line.drop(minIndent) else line.trimStart()
                }
                "```$lang\n$trimmed```"
            }
        }
    }

    fun anonymizeFilename(original: String): String {
        val ext = original.substringAfterLast('.', "").takeIf { it.length in 1..10 && it.all { c -> c.isLetterOrDigit() } }
        val rand = UUID.randomUUID().toString().replace("-", "").take(10)
        return if (ext != null) "$rand.$ext" else rand
    }

    fun formatQuote(msg: DiscordMessage): String {
        val body = msg.content.lines().joinToString("\n") { "> $it" }
        val author = msg.memberNick?.takeIf { it.isNotBlank() } ?: msg.author.displayName
        return "$body\n— $author"
    }

    fun formatDiscordTimestamp(messageId: String): String {
        val snowflake = messageId.toLongOrNull() ?: return "<t:${System.currentTimeMillis() / 1000L}:F>"
        val unixSec = ((snowflake ushr 22) + 1420070400000L) / 1000L
        return "<t:$unixSec:F>"
    }

    fun formatRawJson(msg: DiscordMessage): String {
        return JSONObject().apply {
            put("id", msg.id)
            put("channel_id", msg.channelId)
            put("author_id", msg.author.id)
            put("author_name", msg.memberNick ?: msg.author.displayName)
            put("author_username", msg.author.username)
            put("timestamp", msg.timestamp)
            put("edited_timestamp", msg.editedTimestamp ?: JSONObject.NULL)
            put("pinned", msg.pinned)
            put("content", msg.content)
            put("attachments_count", msg.attachments.size)
            put("embeds_count", msg.embeds.size)
            put("reactions_count", msg.reactions.size)
        }.toString(2)
    }

    fun formatCallDuration(startedAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val elapsedSec = ((nowMs - startedAtMs) / 1000L).coerceAtLeast(0L)
        val hours = elapsedSec / 3600L
        val mins = (elapsedSec % 3600L) / 60L
        val secs = elapsedSec % 60L
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format("%02d:%02d", mins, secs)
        }
    }
}

fun applyFakeNitroEmojis(text: String): String {
    val regex = Regex("<(a?):([a-zA-Z0-9_]+):(\\d+)>")
    return regex.replace(text) { m ->
        val animated = m.groupValues[1] == "a"
        val id = m.groupValues[3]
        val ext = if (animated) "gif" else "webp"
        "https://cdn.discordapp.com/emojis/$id.$ext?size=48&quality=lossless"
    }
}
