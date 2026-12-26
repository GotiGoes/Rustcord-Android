package app.rustcord.android

import android.util.Log

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object RustCordBridge {
    init {
        System.loadLibrary("rustcord_android")
        nativeInit()
    }

    @JvmStatic private external fun nativeInit()
    @JvmStatic private external fun nativeConnect(token: String, locale: String, timezone: String): String
    @JvmStatic private external fun nativeDisconnect()
    @JvmStatic private external fun nativePollEvents(): String
    @JvmStatic private external fun nativeGetGuilds(): String
    @JvmStatic private external fun nativeGetGuildChannels(guildId: String): String
    @JvmStatic private external fun nativeGetDmChannels(): String
    @JvmStatic private external fun nativeGetMessages(channelId: String, beforeId: String): String
    @JvmStatic private external fun nativeGetPinnedMessages(channelId: String): String
    @JvmStatic private external fun nativeSendMessage(channelId: String, content: String, replyToId: String, pingReply: Boolean): String
    @JvmStatic private external fun nativeSendAttachment(
        channelId: String,
        content: String,
        filename: String,
        bytes: ByteArray,
        mimeType: String,
        replyToId: String,
        pingReply: Boolean
    ): String
    @JvmStatic private external fun nativeEditMessage(channelId: String, messageId: String, content: String): String
    @JvmStatic private external fun nativeDeleteMessage(channelId: String, messageId: String): String
    @JvmStatic private external fun nativeToggleReaction(channelId: String, messageId: String, emoji: String, add: Boolean): String
    @JvmStatic private external fun nativeAckMessage(channelId: String, messageId: String): String
    @JvmStatic private external fun nativeGetReactionUsers(channelId: String, messageId: String, emoji: String): String
    @JvmStatic private external fun nativeComponentInteraction(body: String): String
    @JvmStatic private external fun nativeSetGuildMuted(guildId: String, muted: Boolean): String
    @JvmStatic private external fun nativeRunCommand(channelId: String, commandId: String, args: String): String
    @JvmStatic private external fun nativeJoinApi(method: String, path: String, body: String): String
    @JvmStatic private external fun nativeTriggerTyping(channelId: String): String
    @JvmStatic private external fun nativeUpdatePresence(status: String, customText: String)
    @JvmStatic private external fun nativeSearchMessages(guildId: String, query: String): String
    @JvmStatic private external fun nativeJoinVoice(guildId: String, channelId: String, selfMute: Boolean, selfDeaf: Boolean)
    @JvmStatic private external fun nativeLeaveVoice()
    @JvmStatic private external fun nativeUpdateVoiceState(selfMute: Boolean, selfDeaf: Boolean)
    @JvmStatic private external fun nativeOpenDm(recipientId: String): String
    @JvmStatic private external fun nativeTogglePin(channelId: String, messageId: String, pin: Boolean): String
    @JvmStatic private external fun nativeSendVoiceOpus(opus: ByteArray)
    @JvmStatic private external fun nativePollVoiceAudio(): ByteArray
    @JvmStatic private external fun nativeGetRelationships(): String
    @JvmStatic private external fun nativeSendFriendRequest(username: String): String
    @JvmStatic private external fun nativeManageRelationship(userId: String, action: String): String
    @JvmStatic private external fun nativeGetThreads(guildId: String, channelId: String): String
    @JvmStatic private external fun nativeCreateThread(channelId: String, name: String, messageId: String, initialContent: String): String
    @JvmStatic private external fun nativeVotePoll(channelId: String, messageId: String, answerIdsCsv: String): String
    @JvmStatic private external fun nativeForwardMessage(targetChannelId: String, sourceChannelId: String, sourceMessageId: String): String
    @JvmStatic private external fun nativeGetUserProfile(userId: String, guildId: String): String
    @JvmStatic private external fun nativeGetGuildRoles(guildId: String): String
    @JvmStatic private external fun nativeSendVoiceMessage(
        channelId: String,
        oggBytes: ByteArray,
        durationSecs: Float,
        waveformB64: String,
        replyToId: String,
        pingReply: Boolean
    ): String
    @JvmStatic private external fun nativeGetGuildCommands(guildId: String): String
    @JvmStatic private external fun nativeSetVoiceVideo(selfMute: Boolean, selfDeaf: Boolean, selfVideo: Boolean)
    @JvmStatic private external fun nativeStartScreenShare(guildId: String, channelId: String)
    @JvmStatic private external fun nativeStopScreenShare(streamKey: String)
    @JvmStatic private external fun nativeSendVideoH264(frameBytes: ByteArray)
    @JvmStatic private external fun nativePollVideoFrames(): ByteArray
    @JvmStatic private external fun nativeGetInvite(code: String): String
    @JvmStatic private external fun nativeAcceptInvite(code: String): String
    @JvmStatic private external fun nativeCreateInvite(channelId: String, maxAge: Int, maxUses: Int): String
    @JvmStatic private external fun nativeGetFolders(): String
    @JvmStatic private external fun nativeGetGames(ids: String): String
    @JvmStatic private external fun nativeGetGuild(guildId: String): String
    @JvmStatic private external fun nativeCreateGuild(name: String, captcha: String): String
    @JvmStatic private external fun nativeDeleteMention(messageId: String): String
    @JvmStatic private external fun nativeLeaveGroup(channelId: String, silent: Boolean): String
    @JvmStatic private external fun nativeSetServerTag(guildId: String): String
    @JvmStatic private external fun nativeLeaveGuild(guildId: String): String
    @JvmStatic private external fun nativeCreateChannel(guildId: String, name: String, channelType: Int): String
    @JvmStatic private external fun nativeKickMember(guildId: String, userId: String): String
    @JvmStatic private external fun nativeBanMember(guildId: String, userId: String, deleteSeconds: Int): String
    @JvmStatic private external fun nativeTimeoutMember(guildId: String, userId: String, untilIso: String): String
    @JvmStatic private external fun nativeSetMemberNick(guildId: String, userId: String, nick: String): String
    @JvmStatic private external fun nativeUpdateMyProfile(globalName: String, bio: String, pronouns: String): String
    @JvmStatic private external fun nativeSearchGifs(query: String): String
    @JvmStatic private external fun nativeCreatePoll(
        channelId: String,
        question: String,
        answersJson: String,
        durationHours: Int,
        allowMultiselect: Boolean
    ): String
    @JvmStatic private external fun nativeCreateGroupDm(recipientIdsJson: String): String
    @JvmStatic private external fun nativeUpdateChannel(
        channelId: String,
        name: String,
        topic: String,
        rateLimitPerUser: Int
    ): String
    @JvmStatic private external fun nativeDeleteChannel(channelId: String): String
    @JvmStatic private external fun nativeGetGuildBans(guildId: String): String
    @JvmStatic private external fun nativeUnbanMember(guildId: String, userId: String): String
    @JvmStatic private external fun nativeGetGuildEmojis(guildId: String): String
    @JvmStatic private external fun nativeGetGuildStickers(guildId: String): String
    @JvmStatic private external fun nativeSendSticker(channelId: String, stickerId: String, replyTo: String): String
    @JvmStatic private external fun nativeGetGuildAuditLogs(guildId: String, limit: Int): String
    @JvmStatic private external fun nativeGetGuildSoundboardSounds(guildId: String): String
    @JvmStatic private external fun nativeSendSoundboardSound(channelId: String, soundId: String, sourceGuildId: String): String
    @JvmStatic private external fun nativeRingDmCall(channelId: String): String
    @JvmStatic private external fun nativeStopRingingDmCall(channelId: String): String
    @JvmStatic private external fun nativeCreateGuildRole(guildId: String, name: String, color: Int): String
    @JvmStatic private external fun nativeDeleteGuildRole(guildId: String, roleId: String): String
    @JvmStatic private external fun nativeAddMemberRole(guildId: String, userId: String, roleId: String): String
    @JvmStatic private external fun nativeRemoveMemberRole(guildId: String, userId: String, roleId: String): String
    @JvmStatic private external fun nativeGetGuildScheduledEvents(guildId: String): String
    @JvmStatic private external fun nativeUpdateThreadState(channelId: String, archived: Boolean, locked: Boolean): String
    @JvmStatic private external fun nativeUpdateStageVoiceState(guildId: String, channelId: String, requestToSpeak: Boolean, suppressMode: Int): String

    private fun unwrapObject(raw: String): Result<JSONObject> = runCatching {
        val obj = JSONObject(raw)
        if (!obj.optBoolean("ok", false)) {
            error(obj.optString("error", "Unknown RustCord error"))
        }
        obj.optJSONObject("data") ?: JSONObject()
    }

    private fun unwrapArray(raw: String): Result<JSONArray> = runCatching {
        val obj = JSONObject(raw)
        if (!obj.optBoolean("ok", false)) {
            error(obj.optString("error", "Unknown RustCord error"))
        }
        obj.optJSONArray("data") ?: JSONArray()
    }

    private fun unwrapUnit(raw: String): Result<Unit> = runCatching {
        val obj = JSONObject(raw)
        if (!obj.optBoolean("ok", false)) {
            error(obj.optString("error", "Unknown RustCord error"))
        }
    }

    suspend fun connect(token: String, locale: String, timezone: String): Result<DiscordUser> =
        withContext(Dispatchers.IO) {
            unwrapObject(nativeConnect(token, locale, timezone)).map { DiscordParsers.parseUser(it) }
        }

    fun disconnect() {
        nativeDisconnect()
    }

    suspend fun pollEvents(): JSONArray = withContext(Dispatchers.IO) {
        runCatching { JSONArray(nativePollEvents()) }.getOrElse { err ->
            Log.w("RustCordBridge", "Failed to parse gateway events JSON", err)
            JSONArray()
        }
    }

    suspend fun getGuilds(): Result<List<DiscordGuild>> = withContext(Dispatchers.IO) {
        unwrapArray(nativeGetGuilds()).map { DiscordParsers.parseGuilds(it) }
    }

    suspend fun getGuildChannels(guildId: String): Result<List<DiscordChannel>> = withContext(Dispatchers.IO) {
        unwrapArray(nativeGetGuildChannels(guildId)).map { DiscordParsers.parseChannels(it) }
    }

    suspend fun getDmChannels(): Result<List<DiscordChannel>> = withContext(Dispatchers.IO) {
        unwrapArray(nativeGetDmChannels()).map { DiscordParsers.parseChannels(it) }
    }

    suspend fun getMessages(channelId: String, beforeId: String = ""): Result<List<DiscordMessage>> =
        withContext(Dispatchers.IO) {
            unwrapArray(nativeGetMessages(channelId, beforeId)).map { DiscordParsers.parseMessages(it) }
        }

    suspend fun getPinnedMessages(channelId: String): Result<List<DiscordMessage>> =
        withContext(Dispatchers.IO) {
            unwrapArray(nativeGetPinnedMessages(channelId)).map { DiscordParsers.parseMessages(it) }
        }

    suspend fun sendMessage(
        channelId: String,
        content: String,
        replyToId: String = "",
        pingReply: Boolean = true
    ): Result<DiscordMessage> =
        withContext(Dispatchers.IO) {
            unwrapObject(nativeSendMessage(channelId, content, replyToId, pingReply)).map { DiscordParsers.parseMessage(it) }
        }

    suspend fun sendAttachment(
        channelId: String,
        content: String,
        filename: String,
        bytes: ByteArray,
        mimeType: String,
        replyToId: String = "",
        pingReply: Boolean = true
    ): Result<DiscordMessage> = withContext(Dispatchers.IO) {
        unwrapObject(nativeSendAttachment(channelId, content, filename, bytes, mimeType, replyToId, pingReply))
            .map { DiscordParsers.parseMessage(it) }
    }

    suspend fun editMessage(channelId: String, messageId: String, content: String): Result<DiscordMessage> =
        withContext(Dispatchers.IO) {
            unwrapObject(nativeEditMessage(channelId, messageId, content)).map { DiscordParsers.parseMessage(it) }
        }

    suspend fun deleteMessage(channelId: String, messageId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            unwrapUnit(nativeDeleteMessage(channelId, messageId))
        }

    suspend fun toggleReaction(channelId: String, messageId: String, emoji: String, add: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            unwrapUnit(nativeToggleReaction(channelId, messageId, emoji, add))
        }

    suspend fun ackMessage(channelId: String, messageId: String): Result<Unit> =
        withContext(Dispatchers.IO) { unwrapUnit(nativeAckMessage(channelId, messageId)) }

    suspend fun getReactionUsers(channelId: String, messageId: String, emoji: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            unwrapArray(nativeGetReactionUsers(channelId, messageId, emoji)).map { arr ->
                (0 until arr.length()).map { i ->
                    val u = arr.getJSONObject(i)
                    if (u.isNull("global_name")) u.optString("username") else u.optString("global_name")
                }
            }
        }

    suspend fun componentInteraction(body: String): Result<Unit> =
        withContext(Dispatchers.IO) { unwrapUnit(nativeComponentInteraction(body)) }

    suspend fun setGuildMuted(guildId: String, muted: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) { unwrapUnit(nativeSetGuildMuted(guildId, muted)) }

    suspend fun runCommand(channelId: String, commandId: String, args: String): Result<Unit> =
        withContext(Dispatchers.IO) { unwrapUnit(nativeRunCommand(channelId, commandId, args)) }

    suspend fun joinApi(method: String, path: String, body: JSONObject? = null): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            runCatching {
                val res = JSONObject(nativeJoinApi(method, path, body?.toString().orEmpty()))
                if (!res.optBoolean("ok")) error(res.optString("error", "Unknown RustCord error"))
                res.optJSONObject("data") ?: JSONObject()
            }
        }

    /** Like [joinApi], for endpoints that answer with a list. */
    suspend fun listApi(path: String): Result<JSONArray> =
        withContext(Dispatchers.IO) { unwrapArray(nativeJoinApi("GET", path, "")) }

    suspend fun triggerTyping(channelId: String): Unit = withContext(Dispatchers.IO) {
        nativeTriggerTyping(channelId)
    }

    fun updatePresence(status: String, customText: String = "") {
        nativeUpdatePresence(status, customText)
    }

    suspend fun searchMessages(guildId: String, query: String): Result<List<DiscordMessage>> =
        withContext(Dispatchers.IO) {
            unwrapArray(nativeSearchMessages(guildId, query)).map { DiscordParsers.parseMessages(it) }
        }

    fun joinVoice(guildId: String, channelId: String, selfMute: Boolean, selfDeaf: Boolean) {
        nativeJoinVoice(guildId, channelId, selfMute, selfDeaf)
    }

    fun leaveVoice() {
        nativeLeaveVoice()
    }

    fun updateVoiceState(selfMute: Boolean, selfDeaf: Boolean) {
        nativeUpdateVoiceState(selfMute, selfDeaf)
    }

    suspend fun openDm(recipientId: String): Result<DiscordChannel> = withContext(Dispatchers.IO) {
        unwrapObject(nativeOpenDm(recipientId)).map { obj ->
            DiscordParsers.parseChannels(JSONArray().put(obj)).first()
        }
    }

    suspend fun togglePin(channelId: String, messageId: String, pin: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            unwrapUnit(nativeTogglePin(channelId, messageId, pin))
        }

    fun sendVoiceOpus(opus: ByteArray) {
        nativeSendVoiceOpus(opus)
    }

    fun pollVoiceAudio(): ByteArray = nativePollVoiceAudio()

    suspend fun getRelationships(): Result<List<DiscordRelationship>> = withContext(Dispatchers.IO) {
        unwrapArray(nativeGetRelationships()).map { DiscordParsers.parseRelationships(it) }
    }

    suspend fun sendFriendRequest(username: String): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeSendFriendRequest(username))
    }

    suspend fun manageRelationship(userId: String, action: String): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeManageRelationship(userId, action))
    }

    suspend fun getThreads(guildId: String, channelId: String = ""): Result<List<DiscordChannel>> =
        withContext(Dispatchers.IO) {
            unwrapArray(nativeGetThreads(guildId, channelId)).map { DiscordParsers.parseChannels(it) }
        }

    suspend fun createThread(
        channelId: String,
        name: String,
        messageId: String = "",
        initialContent: String = ""
    ): Result<DiscordChannel> = withContext(Dispatchers.IO) {
        unwrapObject(nativeCreateThread(channelId, name, messageId, initialContent)).map { obj ->
            DiscordParsers.parseChannels(JSONArray().put(obj)).first()
        }
    }

    suspend fun votePoll(channelId: String, messageId: String, answerIds: List<Int>): Result<Unit> =
        withContext(Dispatchers.IO) {
            unwrapUnit(nativeVotePoll(channelId, messageId, answerIds.joinToString(",")))
        }

    suspend fun forwardMessage(
        targetChannelId: String,
        sourceChannelId: String,
        sourceMessageId: String
    ): Result<DiscordMessage> = withContext(Dispatchers.IO) {
        unwrapObject(nativeForwardMessage(targetChannelId, sourceChannelId, sourceMessageId)).map {
            DiscordParsers.parseMessage(it)
        }
    }

    suspend fun getUserProfile(userId: String, guildId: String? = null): Result<DiscordUserProfile> =
        withContext(Dispatchers.IO) {
            unwrapObject(nativeGetUserProfile(userId, guildId.orEmpty())).map {
                DiscordParsers.parseUserProfile(it)
            }
        }

    suspend fun getGuildRoles(guildId: String): Result<List<DiscordRole>> =
        withContext(Dispatchers.IO) {
            unwrapArray(nativeGetGuildRoles(guildId)).map {
                DiscordParsers.parseRoles(it)
            }
        }

    suspend fun sendVoiceMessage(
        channelId: String,
        oggBytes: ByteArray,
        durationSecs: Float,
        waveformB64: String,
        replyToId: String? = null,
        pingReply: Boolean = true
    ): Result<DiscordMessage> = withContext(Dispatchers.IO) {
        unwrapObject(
            nativeSendVoiceMessage(
                channelId,
                oggBytes,
                durationSecs,
                waveformB64,
                replyToId.orEmpty(),
                pingReply
            )
        ).map { DiscordParsers.parseMessage(it) }
    }

    suspend fun getGuildCommands(guildId: String): Result<List<SlashCommandItem>> =
        withContext(Dispatchers.IO) {
            unwrapObject(nativeGetGuildCommands(guildId)).map {
                DiscordParsers.parseGuildCommands(it)
            }
        }

    fun setVoiceVideo(selfMute: Boolean, selfDeaf: Boolean, selfVideo: Boolean) {
        nativeSetVoiceVideo(selfMute, selfDeaf, selfVideo)
    }

    fun startScreenShare(guildId: String, channelId: String) {
        nativeStartScreenShare(guildId, channelId)
    }

    fun stopScreenShare(streamKey: String) {
        nativeStopScreenShare(streamKey)
    }

    fun sendVideoH264(frameBytes: ByteArray) {
        if (frameBytes.isNotEmpty()) nativeSendVideoH264(frameBytes)
    }

    fun pollVideoFrames(): ByteArray = nativePollVideoFrames()

    suspend fun getInvite(code: String): Result<DiscordInviteInfo> = withContext(Dispatchers.IO) {
        unwrapObject(nativeGetInvite(code)).map { DiscordParsers.parseInviteInfo(it) }
    }

    suspend fun acceptInvite(code: String): Result<DiscordInviteInfo> = withContext(Dispatchers.IO) {
        unwrapObject(nativeAcceptInvite(code)).map { DiscordParsers.parseInviteInfo(it) }
    }

    suspend fun createInvite(channelId: String, maxAge: Int = 86400, maxUses: Int = 0): Result<String> =
        withContext(Dispatchers.IO) {
            unwrapObject(nativeCreateInvite(channelId, maxAge, maxUses)).map { obj ->
                val code = obj.optString("code")
                if (code.isBlank()) error("Invite code missing")
                "https://discord.gg/$code"
            }
        }

    suspend fun getFolders(): Result<JSONArray> = withContext(Dispatchers.IO) {
        unwrapArray(nativeGetFolders())
    }

    suspend fun getGames(ids: String): Result<JSONArray> = withContext(Dispatchers.IO) {
        unwrapArray(nativeGetGames(ids))
    }

    suspend fun getGuild(guildId: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        unwrapObject(nativeGetGuild(guildId))
    }

    suspend fun leaveGuild(guildId: String): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeLeaveGuild(guildId))
    }

    suspend fun createGuild(name: String, captcha: String = ""): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeCreateGuild(name, captcha))
    }

    suspend fun deleteMention(messageId: String): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeDeleteMention(messageId))
    }

    suspend fun leaveGroup(channelId: String, silent: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeLeaveGroup(channelId, silent))
    }

    suspend fun setServerTag(guildId: String): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeSetServerTag(guildId))
    }

    suspend fun createChannel(guildId: String, name: String, channelType: Int = 0): Result<DiscordChannel> =
        withContext(Dispatchers.IO) {
            unwrapObject(nativeCreateChannel(guildId, name, channelType)).map {
                DiscordParsers.parseChannel(it)
            }
        }

    suspend fun kickMember(guildId: String, userId: String): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeKickMember(guildId, userId))
    }

    suspend fun banMember(guildId: String, userId: String, deleteSeconds: Int = 0): Result<Unit> =
        withContext(Dispatchers.IO) {
            unwrapUnit(nativeBanMember(guildId, userId, deleteSeconds))
        }

    suspend fun timeoutMember(guildId: String, userId: String, untilIso: String?): Result<Unit> =
        withContext(Dispatchers.IO) {
            unwrapUnit(nativeTimeoutMember(guildId, userId, untilIso.orEmpty()))
        }

    suspend fun setMemberNick(guildId: String, userId: String, nick: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            unwrapUnit(nativeSetMemberNick(guildId, userId, nick))
        }

    suspend fun updateMyProfile(globalName: String, bio: String, pronouns: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            unwrapUnit(nativeUpdateMyProfile(globalName, bio, pronouns))
        }

    suspend fun searchGifs(query: String): Result<List<GifSearchResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = nativeSearchGifs(query)
            val root = org.json.JSONObject(raw)
            if (!root.optBoolean("ok", false)) {
                error(root.optString("error", "GIF search failed"))
            }
            val data = root.opt("data")
            DiscordParsers.parseGifResults(data)
        }
    }

    suspend fun createPoll(
        channelId: String,
        question: String,
        answers: List<Pair<String, String>>,
        durationHours: Int,
        allowMultiselect: Boolean
    ): Result<DiscordMessage> = withContext(Dispatchers.IO) {
        val arr = org.json.JSONArray()
        answers.forEach { (text, emoji) ->
            if (text.isNotBlank()) {
                arr.put(org.json.JSONObject().apply {
                    put("text", text.trim())
                    if (emoji.isNotBlank()) put("emoji", emoji.trim())
                })
            }
        }
        unwrapObject(
            nativeCreatePoll(channelId, question, arr.toString(), durationHours, allowMultiselect)
        ).map { DiscordParsers.parseMessage(it) }
    }

    suspend fun createGroupDm(recipientIds: List<String>): Result<DiscordChannel> = withContext(Dispatchers.IO) {
        val arr = org.json.JSONArray(recipientIds)
        unwrapObject(nativeCreateGroupDm(arr.toString())).map { DiscordParsers.parseChannel(it) }
    }

    suspend fun updateChannel(
        channelId: String,
        name: String,
        topic: String,
        rateLimitPerUser: Int
    ): Result<DiscordChannel> = withContext(Dispatchers.IO) {
        unwrapObject(nativeUpdateChannel(channelId, name, topic, rateLimitPerUser)).map {
            DiscordParsers.parseChannel(it)
        }
    }

    suspend fun deleteChannel(channelId: String): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeDeleteChannel(channelId))
    }

    suspend fun getGuildBans(guildId: String): Result<List<DiscordGuildBan>> = withContext(Dispatchers.IO) {
        unwrapArray(nativeGetGuildBans(guildId)).map { DiscordParsers.parseGuildBans(it) }
    }

    suspend fun unbanMember(guildId: String, userId: String): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeUnbanMember(guildId, userId))
    }

    suspend fun getGuildEmojis(guildId: String): Result<List<DiscordCustomEmoji>> = withContext(Dispatchers.IO) {
        unwrapArray(nativeGetGuildEmojis(guildId)).map { DiscordParsers.parseGuildEmojis(it) }
    }

    suspend fun getGuildStickers(guildId: String): Result<List<DiscordSticker>> = withContext(Dispatchers.IO) {
        unwrapArray(nativeGetGuildStickers(guildId)).map { DiscordParsers.parseGuildStickers(it) }
    }

    suspend fun sendSticker(
        channelId: String,
        stickerId: String,
        replyToId: String? = null
    ): Result<DiscordMessage> = withContext(Dispatchers.IO) {
        unwrapObject(nativeSendSticker(channelId, stickerId, replyToId.orEmpty())).map {
            DiscordParsers.parseMessage(it)
        }
    }

    suspend fun getGuildAuditLogs(guildId: String, limit: Int = 25): Result<List<DiscordAuditLogEntry>> =
        withContext(Dispatchers.IO) {
            unwrapObject(nativeGetGuildAuditLogs(guildId, limit)).map {
                DiscordParsers.parseAuditLogs(it)
            }
        }

    suspend fun getGuildSoundboardSounds(guildId: String): Result<List<DiscordSoundboardSound>> =
        withContext(Dispatchers.IO) {
            unwrapObject(nativeGetGuildSoundboardSounds(guildId)).map {
                DiscordParsers.parseSoundboardSounds(it)
            }
        }

    suspend fun sendSoundboardSound(
        channelId: String,
        soundId: String,
        sourceGuildId: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeSendSoundboardSound(channelId, soundId, sourceGuildId.orEmpty()))
    }

    suspend fun ringDmCall(channelId: String): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeRingDmCall(channelId))
    }

    suspend fun stopRingingDmCall(channelId: String): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeStopRingingDmCall(channelId))
    }

    suspend fun createGuildRole(guildId: String, name: String, color: Int): Result<DiscordRole> =
        withContext(Dispatchers.IO) {
            unwrapObject(nativeCreateGuildRole(guildId, name, color)).map { DiscordParsers.parseRole(it) }
        }

    suspend fun deleteGuildRole(guildId: String, roleId: String): Result<Unit> = withContext(Dispatchers.IO) {
        unwrapUnit(nativeDeleteGuildRole(guildId, roleId))
    }

    suspend fun addMemberRole(guildId: String, userId: String, roleId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            unwrapUnit(nativeAddMemberRole(guildId, userId, roleId))
        }

    suspend fun removeMemberRole(guildId: String, userId: String, roleId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            unwrapUnit(nativeRemoveMemberRole(guildId, userId, roleId))
        }

    suspend fun getGuildScheduledEvents(guildId: String): Result<List<DiscordScheduledEvent>> =
        withContext(Dispatchers.IO) {
            unwrapArray(nativeGetGuildScheduledEvents(guildId)).map { DiscordParsers.parseScheduledEvents(it) }
        }

    suspend fun updateThreadState(channelId: String, archived: Boolean, locked: Boolean): Result<DiscordChannel> =
        withContext(Dispatchers.IO) {
            unwrapObject(nativeUpdateThreadState(channelId, archived, locked)).map {
                DiscordParsers.parseChannel(it)
            }
        }

    suspend fun updateStageVoiceState(
        guildId: String,
        channelId: String,
        requestToSpeak: Boolean,
        suppress: Boolean? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val supMode = when (suppress) { true -> 1; false -> 0; null -> -1 }
        unwrapUnit(nativeUpdateStageVoiceState(guildId, channelId, requestToSpeak, supMode))
    }
}
