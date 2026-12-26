package app.rustcord.android

import org.json.JSONArray
import org.json.JSONObject

data class DiscordUser(
    val id: String,
    val username: String,
    val globalName: String?,
    val avatar: String?,
    val bot: Boolean = false,
    val premiumType: Int = 0,
    val serverTag: String? = null,
    val serverTagBadgeUrl: String? = null,
    val decorationUrl: String? = null,
    val nameplateUrl: String? = null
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
    val recipients: List<DiscordUser> = emptyList(),
    val messageCount: Int = 0,
    val lastMessageId: String? = null,
    val preview: String? = null
) {
    val isCategory: Boolean get() = type == 4
    val isVoice: Boolean get() = type == 2 || type == 13
    val isStage: Boolean get() = type == 13
    val isForum: Boolean get() = type == 15 || type == 16
    val isThread: Boolean get() = type in listOf(10, 11, 12)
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
    val contentType: String?,
    val proxyUrl: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val durationSecs: Double? = null,
    val waveform: String? = null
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
                it.endsWith(".mp4") || it.endsWith(".webm") || it.endsWith(".mov") ||
                    it.endsWith(".mkv") || it.endsWith(".m3u8") || it.endsWith(".mpd")
            }

    val isVoiceMessage: Boolean
        get() = !waveform.isNullOrBlank() || (isAudio && durationSecs != null && durationSecs > 0.0)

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
    val fields: List<DiscordEmbedField> = emptyList(),
    val videoUrl: String? = null,
    val authorName: String? = null,
    val providerName: String? = null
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

data class DiscordSticker(
    val id: String,
    val name: String,
    val formatType: Int
) {
    val imageUrl: String?
        get() = when (formatType) {
            1, 2 -> "https://media.discordapp.net/stickers/$id.png?size=320"
            4 -> "https://media.discordapp.net/stickers/$id.gif?size=320"
            else -> null
        }
}

data class DiscordPollAnswer(
    val id: Int,
    val text: String,
    val emoji: String?,
    val count: Int,
    val meVoted: Boolean
)

data class DiscordPoll(
    val question: String,
    val answers: List<DiscordPollAnswer>,
    val allowMultiselect: Boolean,
    val isFinalized: Boolean,
    val expiry: String?
) {
    val totalVotes: Int get() = answers.sumOf { it.count }
}

data class ForwardedSnapshot(
    val content: String,
    val timestamp: String,
    val attachments: List<DiscordAttachment>,
    val embeds: List<DiscordEmbed>,
    val stickers: List<DiscordSticker>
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
    val referencedMessage: ReferencedMessage?,
    val stickers: List<DiscordSticker> = emptyList(),
    val poll: DiscordPoll? = null,
    val forwardedSnapshot: ForwardedSnapshot? = null,
    val memberRoleIds: List<String> = emptyList(),
    val memberNick: String? = null,
    val components: String = "",
    val applicationId: String = "",
    val flags: Long = 0
)

data class VoiceParticipant(
    val userId: String,
    val channelId: String,
    val guildId: String?,
    val displayName: String,
    val avatarUrl: String?,
    val selfMute: Boolean = false,
    val selfDeaf: Boolean = false,
    val speaking: Boolean = false,
    val selfVideo: Boolean = false,
    val selfStream: Boolean = false,
    val suppress: Boolean = false,
    val requestToSpeakTimestamp: String? = null
)

object DiscordParsers {
    private fun JSONObject.optStr(key: String): String? =
        if (has(key) && !isNull(key)) optString(key) else null

    fun parseUser(obj: JSONObject): DiscordUser = DiscordUser(
        serverTag = obj.optJSONObject("primary_guild")
            ?.takeIf { it.optBoolean("identity_enabled", true) }?.optStr("tag"),
        serverTagBadgeUrl = obj.optJSONObject("primary_guild")?.let { tag ->
            val guildId = tag.optStr("identity_guild_id")
            val badge = tag.optStr("badge")
            if (guildId == null || badge == null) null
            else "https://cdn.discordapp.com/clan-badges/$guildId/$badge.png?size=32"
        },
        decorationUrl = obj.optJSONObject("avatar_decoration_data")?.optStr("asset")
            ?.let { "https://cdn.discordapp.com/avatar-decoration-presets/$it.png?size=96" },
        nameplateUrl = obj.optJSONObject("collectibles")?.optJSONObject("nameplate")?.optStr("asset")
            ?.let { "https://cdn.discordapp.com/assets/collectibles/${it}static.png" },
        id = obj.optString("id"),
        username = obj.optString("username", "Unknown"),
        globalName = obj.optStr("global_name"),
        avatar = obj.optStr("avatar"),
        bot = obj.optBoolean("bot", false),
        premiumType = obj.optInt("premium_type", 0)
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

    fun parseChannel(o: JSONObject): DiscordChannel {
        val recArr = o.optJSONArray("recipients")
        val recipients = if (recArr != null) {
            (0 until recArr.length()).map { idx -> parseUser(recArr.getJSONObject(idx)) }
        } else {
            emptyList()
        }
        return DiscordChannel(
            id = o.optString("id"),
            type = o.optInt("type", 0),
            guildId = o.optStr("guild_id"),
            name = o.optStr("name"),
            topic = o.optStr("topic"),
            position = o.optInt("position", 0),
            parentId = o.optStr("parent_id"),
            recipients = recipients,
            lastMessageId = o.optStr("last_message_id"),
            messageCount = o.optInt("message_count", o.optInt("total_message_sent", 0))
        )
    }

    fun parseChannels(arr: JSONArray): List<DiscordChannel> =
        (0 until arr.length()).map { i -> parseChannel(arr.getJSONObject(i)) }

    fun parseAttachments(attArr: JSONArray?): List<DiscordAttachment> {
        if (attArr == null) return emptyList()
        return (0 until attArr.length()).map { i ->
            val a = attArr.getJSONObject(i)
            DiscordAttachment(
                id = a.optString("id"),
                filename = a.optString("filename", "file"),
                size = a.optLong("size", 0L),
                url = a.optString("url"),
                contentType = a.optStr("content_type"),
                proxyUrl = a.optStr("proxy_url"),
                width = if (a.has("width") && !a.isNull("width")) a.optInt("width") else null,
                height = if (a.has("height") && !a.isNull("height")) a.optInt("height") else null,
                durationSecs = if (a.has("duration_secs") && !a.isNull("duration_secs")) a.optDouble("duration_secs") else null,
                waveform = a.optStr("waveform")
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
                fields = fields,
                videoUrl = e.optJSONObject("video")?.optStr("url")
                    ?: e.optJSONObject("video")?.optStr("proxy_url"),
                authorName = e.optJSONObject("author")?.optStr("name"),
                providerName = e.optJSONObject("provider")?.optStr("name")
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

        fun parseStickers(arr: JSONArray?): List<DiscordSticker> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val s = arr.optJSONObject(i) ?: return@mapNotNull null
                val sid = s.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                DiscordSticker(
                    id = sid,
                    name = s.optString("name", "Sticker"),
                    formatType = s.optInt("format_type", 1)
                )
            }
        }

        val stickers = parseStickers(o.optJSONArray("sticker_items"))

        val pollObj = o.optJSONObject("poll")
        val poll = if (pollObj != null) {
            val qText = pollObj.optJSONObject("question")?.optString("text", "") ?: ""
            val resultsObj = pollObj.optJSONObject("results")
            val countMap = mutableMapOf<Int, Pair<Int, Boolean>>()
            val countsArr = resultsObj?.optJSONArray("answer_counts")
            if (countsArr != null) {
                for (i in 0 until countsArr.length()) {
                    val c = countsArr.optJSONObject(i) ?: continue
                    countMap[c.optInt("id")] = c.optInt("count", 0) to c.optBoolean("me_voted", false)
                }
            }
            val ansArr = pollObj.optJSONArray("answers")
            val answers = if (ansArr != null) {
                (0 until ansArr.length()).mapNotNull { i ->
                    val a = ansArr.optJSONObject(i) ?: return@mapNotNull null
                    val aid = a.optInt("answer_id", i + 1)
                    val media = a.optJSONObject("poll_media")
                    val aText = media?.optString("text", "") ?: ""
                    val aEmoji = media?.optJSONObject("emoji")?.optStr("name")
                    val (cnt, meV) = countMap[aid] ?: (0 to false)
                    DiscordPollAnswer(aid, aText, aEmoji, cnt, meV)
                }
            } else emptyList()
            if (qText.isNotBlank() && answers.isNotEmpty()) {
                DiscordPoll(
                    question = qText,
                    answers = answers,
                    allowMultiselect = pollObj.optBoolean("allow_multiselect", false),
                    isFinalized = resultsObj?.optBoolean("is_finalized", false) ?: false,
                    expiry = pollObj.optStr("expiry")
                )
            } else null
        } else null

        val snapArr = o.optJSONArray("message_snapshots")
        val forwarded = snapArr?.optJSONObject(0)?.optJSONObject("message")?.let { sm ->
            ForwardedSnapshot(
                content = sm.optString("content", ""),
                timestamp = sm.optString("timestamp", ""),
                attachments = parseAttachments(sm.optJSONArray("attachments")),
                embeds = parseEmbeds(sm.optJSONArray("embeds")),
                stickers = parseStickers(sm.optJSONArray("sticker_items"))
            )
        }

        val memberObj = o.optJSONObject("member")
        val memberRoles = memberObj?.optJSONArray("roles")?.let { arr ->
            (0 until arr.length()).mapNotNull { idx -> arr.optString(idx).takeIf { it.isNotBlank() } }
        }.orEmpty()
        val memberNick = memberObj?.optStr("nick")

        return DiscordMessage(
            components = o.optJSONArray("components")?.toString().orEmpty(),
            applicationId = o.optString("application_id"),
            flags = o.optLong("flags"),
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
            referencedMessage = ref,
            stickers = stickers,
            poll = poll,
            forwardedSnapshot = forwarded,
            memberRoleIds = memberRoles,
            memberNick = memberNick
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

    fun parseRole(o: JSONObject): DiscordRole = DiscordRole(
        id = o.optString("id"),
        name = o.optString("name", "Role"),
        color = o.optInt("color", 0),
        position = o.optInt("position", 0),
        permissions = o.optString("permissions").toLongOrNull() ?: 0L
    )

    fun parseRoles(arr: JSONArray): List<DiscordRole> =
        (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            if (o.optString("id").isBlank()) return@mapNotNull null
            parseRole(o)
        }.sortedByDescending { it.position }

    fun parseScheduledEvents(arr: JSONArray): List<DiscordScheduledEvent> =
        (0 until arr.length()).mapNotNull { idx ->
            val o = arr.optJSONObject(idx) ?: return@mapNotNull null
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val meta = o.optJSONObject("entity_metadata")
            DiscordScheduledEvent(
                id = id,
                guildId = o.optString("guild_id"),
                name = o.optString("name", "Event"),
                description = o.optStr("description"),
                startTime = o.optString("scheduled_start_time"),
                location = meta?.optStr("location"),
                userCount = o.optInt("user_count", 0),
                entityType = o.optInt("entity_type", 2),
                status = o.optInt("status", 1)
            )
        }

    fun parseUserProfile(o: JSONObject): DiscordUserProfile {
        val userObj = o.optJSONObject("user") ?: o
        val user = parseUser(userObj)
        val profileObj = o.optJSONObject("user_profile")
        val guildMemberObj = o.optJSONObject("guild_member")
        val guildProfileObj = o.optJSONObject("guild_member_profile")

        val bannerHash = guildProfileObj?.optStr("banner")
            ?: profileObj?.optStr("banner")
            ?: userObj.optStr("banner")

        val accent = when {
            guildProfileObj != null && guildProfileObj.has("accent_color") && !guildProfileObj.isNull("accent_color") ->
                guildProfileObj.optInt("accent_color")
            profileObj != null && profileObj.has("accent_color") && !profileObj.isNull("accent_color") ->
                profileObj.optInt("accent_color")
            userObj.has("accent_color") && !userObj.isNull("accent_color") ->
                userObj.optInt("accent_color")
            else -> null
        }

        val bio = guildProfileObj?.optStr("bio")?.takeIf { it.isNotBlank() }
            ?: profileObj?.optStr("bio")?.takeIf { it.isNotBlank() }
            ?: userObj.optStr("bio")?.takeIf { it.isNotBlank() }

        val pronouns = guildProfileObj?.optStr("pronouns")?.takeIf { it.isNotBlank() }
            ?: profileObj?.optStr("pronouns")?.takeIf { it.isNotBlank() }

        val flags = userObj.optLong("public_flags", 0L)
        val badges = buildList {
            if ((flags and (1L shl 0)) != 0L) add("Discord Staff")
            if ((flags and (1L shl 1)) != 0L) add("Partner")
            if ((flags and (1L shl 2)) != 0L) add("HypeSquad Events")
            if ((flags and (1L shl 3)) != 0L) add("Bug Hunter")
            if ((flags and (1L shl 6)) != 0L) add("HypeSquad Bravery")
            if ((flags and (1L shl 7)) != 0L) add("HypeSquad Brilliance")
            if ((flags and (1L shl 8)) != 0L) add("HypeSquad Balance")
            if ((flags and (1L shl 9)) != 0L) add("Early Supporter")
            if ((flags and (1L shl 14)) != 0L) add("Bug Hunter Gold")
            if ((flags and (1L shl 16)) != 0L) add("Verified Bot")
            if ((flags and (1L shl 17)) != 0L) add("Verified Developer")
            if ((flags and (1L shl 22)) != 0L) add("Active Developer")
            val badgeArr = o.optJSONArray("badges")
            if (badgeArr != null) {
                for (i in 0 until badgeArr.length()) {
                    val desc = badgeArr.optJSONObject(i)?.optString("description")?.takeIf { it.isNotBlank() }
                    if (desc != null && desc !in this) add(desc)
                }
            }
        }

        val guildNick = guildMemberObj?.optStr("nick")
        val guildRoleIds = guildMemberObj?.optJSONArray("roles")?.let { arr ->
            (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
        }.orEmpty()
        val premiumSince = o.optStr("premium_since")

        val badgeIcons = o.optJSONArray("badges")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val badge = arr.optJSONObject(i) ?: return@mapNotNull null
                val icon = badge.optStr("icon")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                badge.optString("description") to "https://cdn.discordapp.com/badge-icons/$icon.png"
            }
        }.orEmpty()

        val widgetArr = o.optJSONArray("widgets")
        val widgets = (0 until (widgetArr?.length() ?: 0)).mapNotNull { i ->
            val data = widgetArr?.optJSONObject(i)?.optJSONObject("data") ?: return@mapNotNull null
            val games = data.optJSONArray("games") ?: return@mapNotNull null
            ProfileWidget(data.optString("type"), (0 until games.length()).mapNotNull { j ->
                games.optJSONObject(j)?.let { g ->
                    WidgetGame(g.optString("game_id"), if (g.isNull("comment")) "" else g.optString("comment"))
                }
            })
        }

        return DiscordUserProfile(
            widgets = widgets,
            badgeIcons = badgeIcons,
            serverJoinedAt = guildMemberObj?.optStr("joined_at"),
            user = user,
            bannerHash = bannerHash,
            accentColor = accent,
            bio = bio,
            pronouns = pronouns,
            publicFlags = flags,
            badges = badges,
            guildNick = guildNick,
            guildRoleIds = guildRoleIds,
            premiumSince = premiumSince,
            mutualGuildIds = o.optJSONArray("mutual_guilds")?.let { a ->
                (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.optString("id")?.takeIf { it.isNotBlank() } }
            }.orEmpty(),
            mutualFriends = o.optJSONArray("mutual_friends")?.let { a ->
                (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { parseUser(it) } }
            }.orEmpty()
        )
    }

    fun parseInviteInfo(obj: JSONObject): DiscordInviteInfo {
        val guild = obj.optJSONObject("guild")
        val guildId = guild?.optString("id")?.takeIf { it.isNotBlank() }
        val iconHash = guild?.optString("icon")?.takeIf { it.isNotBlank() && it != "null" }
        val iconUrl = if (guildId != null && iconHash != null) {
            "https://cdn.discordapp.com/icons/$guildId/$iconHash.png?size=128"
        } else null
        val ch = obj.optJSONObject("channel")
        val inviter = obj.optJSONObject("inviter")
        return DiscordInviteInfo(
            code = obj.optString("code"),
            guildId = guildId,
            guildName = guild?.optString("name")?.takeIf { it.isNotBlank() } ?: "Discord Server",
            guildIconUrl = iconUrl,
            guildDescription = guild?.optString("description")?.takeIf { it.isNotBlank() && it != "null" },
            channelName = ch?.optString("name")?.takeIf { it.isNotBlank() },
            inviterName = inviter?.optString("global_name")?.takeIf { it.isNotBlank() && it != "null" }
                ?: inviter?.optString("username")?.takeIf { it.isNotBlank() },
            approximateMemberCount = obj.optInt("approximate_member_count", 0),
            approximatePresenceCount = obj.optInt("approximate_presence_count", 0)
        )
    }

    fun parseGifResults(raw: Any?): List<GifSearchResult> {
        val arr = when (raw) {
            is JSONArray -> raw
            is JSONObject -> raw.optJSONArray("gifs") ?: raw.optJSONArray("results") ?: return emptyList()
            else -> return emptyList()
        }
        val out = mutableListOf<GifSearchResult>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url").takeIf { it.isNotBlank() }
                ?: o.optString("gif_src").takeIf { it.isNotBlank() }
                ?: o.optString("src").takeIf { it.isNotBlank() }
                ?: continue
            val preview = o.optString("gif_src").takeIf { it.isNotBlank() }
                ?: o.optString("preview").takeIf { it.isNotBlank() }
                ?: o.optString("src").takeIf { it.isNotBlank() }
                ?: url
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: url.hashCode().toString()
            val title = o.optString("title").takeIf { it.isNotBlank() } ?: "GIF"
            out.add(GifSearchResult(id = id, title = title, url = url, previewUrl = preview))
        }
        return out
    }

    fun parseGuildBans(arr: JSONArray): List<DiscordGuildBan> =
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val uObj = o.optJSONObject("user") ?: return@mapNotNull null
            DiscordGuildBan(
                user = parseUser(uObj),
                reason = o.optStr("reason")
            )
        }

    fun parseGuildEmojis(arr: JSONArray): List<DiscordCustomEmoji> =
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = o.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            DiscordCustomEmoji(
                id = id,
                name = name,
                animated = o.optBoolean("animated", false)
            )
        }

    fun parseGuildStickers(arr: JSONArray): List<DiscordSticker> =
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            DiscordSticker(
                id = id,
                name = o.optString("name", "Sticker"),
                formatType = o.optInt("format_type", 1)
            )
        }

    fun parseAuditLogs(o: JSONObject): List<DiscordAuditLogEntry> {
        val usersMap = mutableMapOf<String, String>()
        val uArr = o.optJSONArray("users")
        if (uArr != null) {
            for (i in 0 until uArr.length()) {
                val uo = uArr.optJSONObject(i) ?: continue
                val u = parseUser(uo)
                usersMap[u.id] = u.displayName
            }
        }
        val entries = o.optJSONArray("audit_log_entries") ?: return emptyList()
        return (0 until entries.length()).mapNotNull { i ->
            val e = entries.optJSONObject(i) ?: return@mapNotNull null
            val id = e.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val uid = e.optStr("user_id")
            DiscordAuditLogEntry(
                id = id,
                actionType = e.optInt("action_type", 0),
                userId = uid,
                actorName = uid?.let { usersMap[it] },
                targetId = e.optStr("target_id"),
                reason = e.optStr("reason")
            )
        }
    }

    fun parseSoundboardSounds(o: JSONObject): List<DiscordSoundboardSound> {
        val arr = o.optJSONArray("items") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val item = arr.optJSONObject(i) ?: return@mapNotNull null
            val sid = item.optString("sound_id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            DiscordSoundboardSound(
                soundId = sid,
                name = item.optString("name", "Sound"),
                volume = item.optDouble("volume", 1.0).toFloat(),
                emojiName = item.optStr("emoji_name"),
                emojiId = item.optStr("emoji_id"),
                guildId = item.optStr("guild_id")
            )
        }
    }

    fun parseGuildCommands(o: JSONObject): List<SlashCommandItem> {
        val arr = o.optJSONArray("application_commands") ?: return emptyList()
        val apps = HashMap<String, String>()
        val icons = HashMap<String, String>()
        o.optJSONArray("applications")?.let { appArr ->
            for (i in 0 until appArr.length()) {
                val a = appArr.optJSONObject(i) ?: continue
                val id = a.optString("id")
                val name = a.optString("name")
                if (id.isNotBlank() && name.isNotBlank()) apps[id] = name
                a.optStr("icon")?.let { icons[id] = "https://cdn.discordapp.com/app-icons/$id/$it.png?size=64" }
            }
        }
        return (0 until arr.length()).mapNotNull { i ->
            val c = arr.optJSONObject(i) ?: return@mapNotNull null
            if (c.optInt("type", 1) != 1) return@mapNotNull null // CHAT_INPUT only
            val id = c.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = c.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val desc = c.optString("description", "")
            val appName = apps[c.optString("application_id")]
            SlashCommandItem(
                id = id,
                name = name,
                description = desc,
                appName = appName.orEmpty(),
                appIconUrl = icons[c.optString("application_id")],
                usage = "/$name ",
                isBuiltIn = false
            )
        }.sortedBy { it.appName.lowercase() }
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
    val isVoice: Boolean,
    val isForum: Boolean = false
)

data class SavedAccount(
    val userId: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
    val token: String
)

data class DiscordRole(
    val id: String,
    val name: String,
    val color: Int,
    val position: Int,
    val permissions: Long = 0L
)

data class WidgetGame(val gameId: String, val note: String)

data class ProfileWidget(val kind: String, val games: List<WidgetGame>)

data class ProfileActivity(val title: String, val lines: List<String>, val image: String?)

data class GuildDetails(
    val ownerId: String,
    val members: Int,
    val online: Int,
    val boosts: Int,
    val boostTier: Int,
    val description: String
)

data class DiscordUserProfile(
    val user: DiscordUser,
    val bannerHash: String? = null,
    val accentColor: Int? = null,
    val bio: String? = null,
    val pronouns: String? = null,
    val publicFlags: Long = 0L,
    val badges: List<String> = emptyList(),
    val guildNick: String? = null,
    val guildRoleIds: List<String> = emptyList(),
    val premiumSince: String? = null,
    val mutualGuildIds: List<String> = emptyList(),
    val mutualFriends: List<DiscordUser> = emptyList(),
    /** Description to icon URL, as Discord's profile lists them. */
    val badgeIcons: List<Pair<String, String>> = emptyList(),
    val serverJoinedAt: String? = null,
    val widgets: List<ProfileWidget> = emptyList()
) {
    val bannerUrl: String?
        get() = bannerHash?.takeIf { it.isNotBlank() }?.let {
            val ext = if (it.startsWith("a_")) "gif" else "png"
            "https://cdn.discordapp.com/banners/${user.id}/$it.$ext?size=600"
        }
}

data class SlashCommandItem(
    val id: String,
    val name: String,
    val description: String,
    val usage: String,
    val isBuiltIn: Boolean = false,
    val appName: String = "",
    val appIconUrl: String? = null
)


data class DiscordInviteInfo(
    val code: String,
    val guildId: String?,
    val guildName: String,
    val guildIconUrl: String?,
    val guildDescription: String?,
    val channelName: String?,
    val inviterName: String?,
    val approximateMemberCount: Int,
    val approximatePresenceCount: Int
)

data class GifSearchResult(
    val id: String,
    val title: String,
    val url: String,
    val previewUrl: String
)

data class ServerFolder(
    val id: String,
    val name: String,
    val colorHex: Long,
    val guildIds: List<String>
)

data class DiscordGuildBan(
    val user: DiscordUser,
    val reason: String? = null
)

data class DiscordCustomEmoji(
    val id: String,
    val name: String,
    val animated: Boolean = false
) {
    val cdnUrl: String
        get() = "https://cdn.discordapp.com/emojis/$id.${if (animated) "gif" else "png"}?size=64"
    val insertSyntax: String
        get() = if (animated) "<a:$name:$id>" else "<:$name:$id>"
}

data class DiscordAuditLogEntry(
    val id: String,
    val actionType: Int,
    val userId: String? = null,
    val actorName: String? = null,
    val targetId: String? = null,
    val reason: String? = null
) {
    val actionLabel: String
        get() = when (actionType) {
            1 -> "Guild Updated"
            10 -> "Channel Created"
            11 -> "Channel Updated"
            12 -> "Channel Deleted"
            20 -> "Member Kicked"
            22 -> "Member Banned"
            23 -> "Member Unbanned"
            24 -> "Member Updated"
            25 -> "Member Roles Updated"
            30 -> "Role Created"
            31 -> "Role Updated"
            32 -> "Role Deleted"
            40 -> "Invite Created"
            42 -> "Invite Deleted"
            60 -> "Emoji Created"
            72 -> "Message Deleted"
            73 -> "Messages Bulk Deleted"
            74 -> "Message Pinned"
            75 -> "Message Unpinned"
            110 -> "Thread Created"
            111 -> "Thread Updated"
            112 -> "Thread Deleted"
            else -> "Action #$actionType"
        }
}

data class ScheduledMessage(
    val id: String,
    val channelId: String,
    val channelName: String,
    val content: String,
    val sendAtEpochMs: Long,
    val replyToId: String? = null,
    val replyPing: Boolean = true
)

data class QuickSnippet(
    val id: String,
    val trigger: String,
    val text: String
)

data class DiscordSoundboardSound(
    val soundId: String,
    val name: String,
    val volume: Float = 1f,
    val emojiName: String? = null,
    val emojiId: String? = null,
    val guildId: String? = null
)

data class IncomingDmCall(
    val channelId: String,
    val callerName: String,
    val callerAvatarUrl: String? = null
)

data class DiscordScheduledEvent(
    val id: String,
    val guildId: String,
    val name: String,
    val description: String? = null,
    val startTime: String = "",
    val location: String? = null,
    val userCount: Int = 0,
    val entityType: Int = 2,
    val status: Int = 1
) {
    val entityLabel: String
        get() = when (entityType) {
            1 -> "Stage Channel"
            2 -> "Voice Channel"
            3 -> location?.takeIf { it.isNotBlank() } ?: "External Event"
            else -> "Server Event"
        }
    val isLive: Boolean
        get() = status == 2
}

data class QueuedOutboxMessage(
    val id: String,
    val channelId: String,
    val channelName: String,
    val content: String,
    val createdAtMs: Long,
    val replyToId: String? = null,
    val replyPing: Boolean = true
)

data class SharedIncomingPayload(
    val text: String? = null,
    val filename: String? = null,
    val bytes: ByteArray? = null,
    val mimeType: String? = null
)
