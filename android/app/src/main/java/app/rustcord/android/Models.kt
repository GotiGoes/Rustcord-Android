package app.rustcord.android

import org.json.JSONArray
import org.json.JSONObject

data class DiscordUser(
    val id: String,
    val username: String,
    val globalName: String?,
    val avatar: String?,
    val bot: Boolean = false
) {
    val displayName: String
        get() = globalName?.takeIf { it.isNotBlank() } ?: username

    val avatarUrl: String?
        get() = avatar?.takeIf { it.isNotBlank() }?.let {
            val ext = if (it.startsWith("a_")) "gif" else "png"
            "https://cdn.discordapp.com/avatars/$id/$it.$ext?size=128"
        }
}

data class DiscordGuild(
    val id: String,
    val name: String,
    val icon: String?
) {
    val iconUrl: String?
        get() = icon?.takeIf { it.isNotBlank() }?.let {
            "https://cdn.discordapp.com/icons/$id/$it.png?size=128"
        }

    val initials: String
        get() = name
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "?" }
}

data class DiscordChannel(
    val id: String,
    val type: Int,
    val guildId: String? = null,
    val name: String? = null,
    val topic: String? = null,
    val position: Int = 0,
    val parentId: String? = null,
    val recipients: List<DiscordUser> = emptyList()
) {
    val isCategory: Boolean get() = type == 4
    val isVoice: Boolean get() = type == 2 || type == 13
    val isTextLike: Boolean get() = type in listOf(0, 1, 3, 5, 10, 11, 12)

    val displayName: String
        get() = when {
            !name.isNullOrBlank() -> name
            recipients.isNotEmpty() -> recipients.joinToString(", ") { it.displayName }
            else -> "channel-$id"
        }
}

data class DiscordAttachment(
    val id: String,
    val filename: String,
    val size: Long,
    val url: String,
    val contentType: String?
) {
    val isImage: Boolean
        get() = contentType?.startsWith("image/") == true ||
            filename.lowercase().let {
                it.endsWith(".png") || it.endsWith(".jpg") || it.endsWith(".jpeg") ||
                    it.endsWith(".webp") || it.endsWith(".gif")
            }

    val isVideo: Boolean
        get() = contentType?.startsWith("video/") == true ||
            filename.lowercase().let {
                it.endsWith(".mp4") || it.endsWith(".webm") || it.endsWith(".mov") || it.endsWith(".mkv")
            }

    val isAudio: Boolean
        get() = contentType?.startsWith("audio/") == true ||
            filename.lowercase().let {
                it.endsWith(".mp3") || it.endsWith(".ogg") || it.endsWith(".wav") ||
                    it.endsWith(".m4a") || it.endsWith(".flac") || it.endsWith(".opus")
            }

    val formattedSize: String
        get() = when {
            size >= 1_048_576L -> String.format("%.1f MB", size / 1_048_576.0)
            size >= 1_024L -> "${size / 1_024L} KB"
            else -> "$size B"
        }
}

data class DiscordEmbedField(
    val name: String,
    val value: String,
    val inline: Boolean = false
)

data class DiscordEmbed(
    val title: String?,
    val description: String?,
    val url: String?,
    val color: Int?,
    val imageUrl: String?,
    val footerText: String?,
    val fields: List<DiscordEmbedField> = emptyList()
)

data class DiscordReaction(
    val emojiName: String,
    val emojiId: String?,
    val count: Int,
    val me: Boolean
) {
    val apiKey: String
        get() = if (!emojiId.isNullOrBlank()) "$emojiName:$emojiId" else emojiName
}

data class ReferencedMessage(
    val id: String,
    val authorName: String,
    val content: String
)

data class DiscordMessage(
    val id: String,
    val channelId: String,
    val author: DiscordUser,
    val content: String,
    val timestamp: String,
    val editedTimestamp: String?,
    val pinned: Boolean,
    val attachments: List<DiscordAttachment>,
    val embeds: List<DiscordEmbed>,
    val reactions: List<DiscordReaction>,
    val referencedMessage: ReferencedMessage?
)

data class VoiceParticipant(
    val userId: String,
    val channelId: String,
    val guildId: String?,
    val displayName: String,
    val avatarUrl: String?,
    val selfMute: Boolean = false,
    val selfDeaf: Boolean = false,
    val speaking: Boolean = false
)

object DiscordParsers {
    private fun JSONObject.optStr(key: String): String? =
        if (has(key) && !isNull(key)) optString(key) else null

    fun parseUser(obj: JSONObject): DiscordUser = DiscordUser(
        id = obj.optString("id"),
        username = obj.optString("username", "Unknown"),
        globalName = obj.optStr("global_name"),
        avatar = obj.optStr("avatar"),
        bot = obj.optBoolean("bot", false)
    )

    fun parseGuilds(arr: JSONArray): List<DiscordGuild> =
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            DiscordGuild(
                id = o.optString("id"),
                name = o.optString("name", "Server"),
                icon = o.optStr("icon")
            )
        }

    fun parseChannels(arr: JSONArray): List<DiscordChannel> =
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val recArr = o.optJSONArray("recipients")
            val recipients = if (recArr != null) {
                (0 until recArr.length()).map { idx -> parseUser(recArr.getJSONObject(idx)) }
            } else {
                emptyList()
            }
            DiscordChannel(
                id = o.optString("id"),
                type = o.optInt("type", 0),
                guildId = o.optStr("guild_id"),
                name = o.optStr("name"),
                topic = o.optStr("topic"),
                position = o.optInt("position", 0),
                parentId = o.optStr("parent_id"),
                recipients = recipients
            )
        }

    fun parseAttachments(attArr: JSONArray?): List<DiscordAttachment> {
        if (attArr == null) return emptyList()
        return (0 until attArr.length()).map { i ->
            val a = attArr.getJSONObject(i)
            DiscordAttachment(
                id = a.optString("id"),
                filename = a.optString("filename", "file"),
                size = a.optLong("size", 0L),
                url = a.optString("url"),
                contentType = a.optStr("content_type")
            )
        }
    }

    fun parseEmbeds(embArr: JSONArray?): List<DiscordEmbed> {
        if (embArr == null) return emptyList()
        return (0 until embArr.length()).map { i ->
            val e = embArr.getJSONObject(i)
            val fieldsArr = e.optJSONArray("fields")
            val fields = if (fieldsArr != null) {
                (0 until fieldsArr.length()).map { fIdx ->
                    val f = fieldsArr.getJSONObject(fIdx)
                    DiscordEmbedField(
                        name = f.optString("name", ""),
                        value = f.optString("value", ""),
                        inline = f.optBoolean("inline", false)
                    )
                }
            } else {
                emptyList()
            }
            DiscordEmbed(
                title = e.optStr("title"),
                description = e.optStr("description"),
                url = e.optStr("url"),
                color = if (e.has("color") && !e.isNull("color")) e.optInt("color") else null,
                imageUrl = e.optJSONObject("image")?.optStr("url")
                    ?: e.optJSONObject("thumbnail")?.optStr("url"),
                footerText = e.optJSONObject("footer")?.optStr("text"),
                fields = fields
            )
        }
    }

    fun parseMessage(o: JSONObject): DiscordMessage {
        val authorObj = o.optJSONObject("author") ?: JSONObject()
        val attachments = parseAttachments(o.optJSONArray("attachments"))
        val embeds = parseEmbeds(o.optJSONArray("embeds"))

        val reactArr = o.optJSONArray("reactions")
        val reactions = if (reactArr != null) {
            (0 until reactArr.length()).mapNotNull { i ->
                val r = reactArr.getJSONObject(i)
                val em = r.optJSONObject("emoji") ?: return@mapNotNull null
                val name = em.optStr("name") ?: return@mapNotNull null
                DiscordReaction(
                    emojiName = name,
                    emojiId = em.optStr("id"),
                    count = r.optInt("count", 1),
                    me = r.optBoolean("me", false)
                )
            }
        } else {
            emptyList()
        }

        val refObj = o.optJSONObject("referenced_message")
        val ref = if (refObj != null && refObj.has("id")) {
            val refAuthor = refObj.optJSONObject("author")?.let { parseUser(it).displayName } ?: "User"
            ReferencedMessage(
                id = refObj.optString("id"),
                authorName = refAuthor,
                content = refObj.optString("content", "")
            )
        } else {
            null
        }

        return DiscordMessage(
            id = o.optString("id"),
            channelId = o.optString("channel_id"),
            author = parseUser(authorObj),
            content = o.optString("content", ""),
            timestamp = o.optString("timestamp", ""),
            editedTimestamp = o.optStr("edited_timestamp"),
            pinned = o.optBoolean("pinned", false),
            attachments = attachments,
            embeds = embeds,
            reactions = reactions,
            referencedMessage = ref
        )
    }

    fun parseMessages(arr: JSONArray): List<DiscordMessage> =
        (0 until arr.length()).map { parseMessage(arr.getJSONObject(it)) }

    fun parseRelationships(arr: JSONArray): List<DiscordRelationship> =
        (0 until arr.length()).mapNotNull { idx ->
            val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
            val userObj = obj.optJSONObject("user") ?: return@mapNotNull null
            DiscordRelationship(
                id = obj.optString("id", userObj.optString("id")),
                type = obj.optInt("type", 0),
                nickname = obj.optString("nickname").takeIf { it.isNotBlank() && it != "null" },
                user = parseUser(userObj)
            )
        }
}

data class BookmarkedMessage(
    val messageId: String,
    val channelId: String,
    val channelName: String,
    val guildId: String?,
    val authorName: String,
    val authorAvatarUrl: String?,
    val content: String,
    val timestamp: String
)

data class InboxMention(
    val messageId: String,
    val channelId: String,
    val channelName: String,
    val guildId: String? = null,
    val authorName: String,
    val authorAvatarUrl: String?,
    val content: String,
    val timestamp: String
)

data class DiscordRelationship(
    val id: String,
    val type: Int,
    val nickname: String?,
    val user: DiscordUser
) {
    val isFriend: Boolean get() = type == 1
    val isBlocked: Boolean get() = type == 2
    val isIncoming: Boolean get() = type == 3
    val isOutgoing: Boolean get() = type == 4
}

data class FavoriteChannel(
    val channelId: String,
    val guildId: String?,
    val name: String,
    val isDm: Boolean,
    val isVoice: Boolean
)

data class SavedAccount(
    val userId: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val token: String
)
