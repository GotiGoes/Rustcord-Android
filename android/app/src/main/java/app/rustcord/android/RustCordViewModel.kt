package app.rustcord.android

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import app.rustcord.android.ui.SoundEffects
import java.util.Locale
import java.util.TimeZone

enum class ConnectionStatus {
    DISCONNECTED, CONNECTING, CONNECTED, RECONNECTING, AUTH_FAILED
}

data class RustCordUiState(
    val isLoggedIn: Boolean = false,
    val isConnecting: Boolean = false,
    val hasSavedToken: Boolean = false,
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val currentUser: DiscordUser? = null,
    val presenceStatus: String = "online",
    val customStatusText: String = "",
    val guilds: List<DiscordGuild> = emptyList(),
    val selectedGuildId: String? = null,
    val dmChannels: List<DiscordChannel> = emptyList(),
    val guildChannels: Map<String, List<DiscordChannel>> = emptyMap(),
    val loadingGuildId: String? = null,
    val collapsedCategoryIds: Set<String> = emptySet(),
    val unreadChannelIds: Set<String> = emptySet(),
    val selectedChannel: DiscordChannel? = null,
    val messages: List<DiscordMessage> = emptyList(),
    val pinnedMessages: List<DiscordMessage> = emptyList(),
    val showPinsSheet: Boolean = false,
    val showSearchSheet: Boolean = false,
    val searchResults: List<DiscordMessage> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val isLoadingMessages: Boolean = false,
    val isLoadingOlder: Boolean = false,
    val isSending: Boolean = false,
    val replyingTo: DiscordMessage? = null,
    val editingMessage: DiscordMessage? = null,
    val typingUsers: Map<String, Long> = emptyMap(),
    val compactMode: Boolean = false,
    val themeMode: String = "dark",
    val fontScale: Float = 1.0f,
    val soundEffectsEnabled: Boolean = true,
    val autoPlayVideos: Boolean = true,
    val showMediaPreviews: Boolean = true,
    val errorMessage: String? = null
) {
    val activeChannels: List<DiscordChannel>
        get() = if (selectedGuildId == null) {
            dmChannels
        } else {
            guildChannels[selectedGuildId].orEmpty()
        }
}

class RustCordViewModel(application: Application) : AndroidViewModel(application) {
    private val storage = TokenStorage(application)
    private val _state = MutableStateFlow(
        RustCordUiState(
            hasSavedToken = storage.loadToken() != null,
            compactMode = storage.isCompactMode(),
            themeMode = storage.getThemeMode(),
            fontScale = storage.getFontScale(),
            soundEffectsEnabled = storage.isSoundEffectsEnabled(),
            autoPlayVideos = storage.isAutoPlayVideos(),
            showMediaPreviews = storage.isShowMediaPreviews()
        )
    )
    val state: StateFlow<RustCordUiState> = _state.asStateFlow()

    // Instant in-memory message cache per channelId so switching channels is 0ms
    private val messageCache = mutableMapOf<String, List<DiscordMessage>>()
    private var pollJob: Job? = null
    private var lastTypingSentMs: Long = 0L
    private var hasConnectedOnce: Boolean = false

    init {
        storage.loadToken()?.let { saved ->
            login(saved)
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun reportError(message: String) {
        _state.update { it.copy(errorMessage = message) }
    }

    fun retrySavedLogin() {
        val saved = storage.loadToken()
        if (saved != null) {
            login(saved)
        } else {
            _state.update { it.copy(hasSavedToken = false, errorMessage = "No saved token found.") }
        }
    }

    fun login(rawToken: String) {
        val token = rawToken.trim().removeSurrounding("\"")
        if (token.isBlank()) {
            _state.update { it.copy(errorMessage = "Please enter your Discord token.") }
            return
        }

        viewModelScope.launch {
            _state.update {
                it.copy(
                    isConnecting = true,
                    errorMessage = null,
                    connectionStatus = ConnectionStatus.CONNECTING
                )
            }
            val locale = Locale.getDefault().toLanguageTag().ifBlank { "en-US" }
            val timezone = TimeZone.getDefault().id

            RustCordBridge.connect(token, locale, timezone)
                .onSuccess { user ->
                    storage.saveToken(token)
                    _state.update {
                        it.copy(
                            isLoggedIn = true,
                            hasSavedToken = true,
                            isConnecting = false,
                            currentUser = user,
                            errorMessage = null
                        )
                    }
                    startGatewayPolling()
                    loadInitialData()
                }
                .onFailure { err ->
                    _state.update {
                        it.copy(
                            isConnecting = false,
                            connectionStatus = ConnectionStatus.DISCONNECTED,
                            errorMessage = err.message ?: "Login failed"
                        )
                    }
                }
        }
    }

    fun logout() {
        pollJob?.cancel()
        pollJob = null
        hasConnectedOnce = false
        messageCache.clear()
        RustCordBridge.disconnect()
        storage.clearToken()
        _state.value = RustCordUiState(
            hasSavedToken = false,
            compactMode = storage.isCompactMode(),
            themeMode = storage.getThemeMode(),
            fontScale = storage.getFontScale(),
            soundEffectsEnabled = storage.isSoundEffectsEnabled(),
            autoPlayVideos = storage.isAutoPlayVideos(),
            showMediaPreviews = storage.isShowMediaPreviews()
        )
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            val (guildsRes, dmsRes) = coroutineScope {
                val g = async { RustCordBridge.getGuilds() }
                val d = async { RustCordBridge.getDmChannels() }
                g.await() to d.await()
            }

            val guilds = guildsRes.getOrElse { emptyList() }
            val dms = dmsRes.getOrElse { emptyList() }

            _state.update {
                it.copy(
                    guilds = guilds,
                    dmChannels = dms,
                    errorMessage = guildsRes.exceptionOrNull()?.message ?: dmsRes.exceptionOrNull()?.message
                )
            }

            if (_state.value.selectedChannel == null) {
                if (dms.isNotEmpty()) {
                    selectChannel(dms.first())
                } else if (guilds.isNotEmpty()) {
                    selectGuild(guilds.first().id)
                }
            }
        }
    }

    fun selectDirectMessages() {
        _state.update { it.copy(selectedGuildId = null) }
        viewModelScope.launch {
            RustCordBridge.getDmChannels().onSuccess { dms ->
                _state.update { it.copy(dmChannels = dms) }
            }
        }
    }

    fun selectGuild(guildId: String) {
        _state.update { it.copy(selectedGuildId = guildId) }
        if (_state.value.guildChannels.containsKey(guildId)) {
            return
        }
        _state.update { it.copy(loadingGuildId = guildId) }
        viewModelScope.launch {
            RustCordBridge.getGuildChannels(guildId)
                .onSuccess { channels ->
                    _state.update { s ->
                        s.copy(
                            guildChannels = s.guildChannels + (guildId to channels),
                            loadingGuildId = if (s.loadingGuildId == guildId) null else s.loadingGuildId
                        )
                    }
                    val firstText = channels.firstOrNull { it.isTextLike }
                    if (_state.value.selectedChannel == null && firstText != null) {
                        selectChannel(firstText)
                    }
                }
                .onFailure { err ->
                    _state.update {
                        it.copy(
                            loadingGuildId = if (it.loadingGuildId == guildId) null else it.loadingGuildId,
                            errorMessage = err.message
                        )
                    }
                }
        }
    }

    fun toggleCategoryCollapse(categoryId: String) {
        _state.update { s ->
            val next = if (categoryId in s.collapsedCategoryIds) {
                s.collapsedCategoryIds - categoryId
            } else {
                s.collapsedCategoryIds + categoryId
            }
            s.copy(collapsedCategoryIds = next)
        }
    }

    fun selectChannel(channel: DiscordChannel) {
        if (!channel.isTextLike) return
        val cached = messageCache[channel.id]
        _state.update {
            it.copy(
                selectedChannel = channel,
                messages = cached ?: emptyList(),
                isLoadingMessages = cached == null,
                unreadChannelIds = it.unreadChannelIds - channel.id,
                replyingTo = null,
                editingMessage = null,
                typingUsers = emptyMap()
            )
        }
        viewModelScope.launch {
            RustCordBridge.getMessages(channel.id)
                .onSuccess { msgs ->
                    val existing = messageCache[channel.id].orEmpty()
                    val byId = LinkedHashMap<String, DiscordMessage>()
                    existing.forEach { byId[it.id] = it }
                    msgs.forEach { byId[it.id] = it }
                    val merged = byId.values.sortedBy { it.id.toLongOrNull() ?: 0L }.takeLast(150)
                    messageCache[channel.id] = merged
                    _state.update { s ->
                        if (s.selectedChannel?.id == channel.id) {
                            s.copy(messages = merged, isLoadingMessages = false)
                        } else {
                            s
                        }
                    }
                }
                .onFailure { err ->
                    _state.update {
                        it.copy(isLoadingMessages = false, errorMessage = err.message)
                    }
                }
        }
    }

    fun refreshChannel() {
        val ch = _state.value.selectedChannel ?: return
        messageCache.remove(ch.id)
        selectChannel(ch)
    }

    fun loadOlderMessages() {
        val s = _state.value
        val ch = s.selectedChannel ?: return
        val oldest = s.messages.firstOrNull()?.id ?: return
        if (s.isLoadingOlder || s.isLoadingMessages) return

        _state.update { it.copy(isLoadingOlder = true) }
        viewModelScope.launch {
            RustCordBridge.getMessages(ch.id, oldest)
                .onSuccess { older ->
                    _state.update { cur ->
                        if (cur.selectedChannel?.id == ch.id) {
                            val existingIds = cur.messages.mapTo(HashSet()) { it.id }
                            val merged = older.filter { it.id !in existingIds } + cur.messages
                            messageCache[ch.id] = merged
                            cur.copy(messages = merged, isLoadingOlder = false)
                        } else {
                            cur.copy(isLoadingOlder = false)
                        }
                    }
                }
                .onFailure {
                    _state.update { it.copy(isLoadingOlder = false) }
                }
        }
    }

    fun openPinnedMessages() {
        val ch = _state.value.selectedChannel ?: return
        _state.update { it.copy(showPinsSheet = true, pinnedMessages = emptyList()) }
        viewModelScope.launch {
            RustCordBridge.getPinnedMessages(ch.id)
                .onSuccess { pins -> _state.update { it.copy(pinnedMessages = pins) } }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun closePinnedMessages() {
        _state.update { it.copy(showPinsSheet = false) }
    }

    fun openSearchSheet() {
        _state.update { it.copy(showSearchSheet = true, searchResults = emptyList(), isSearching = false, searchError = null) }
    }

    fun closeSearchSheet() {
        _state.update { it.copy(showSearchSheet = false) }
    }

    fun searchMessages(query: String) {
        val gid = _state.value.selectedGuildId ?: return
        val q = query.trim()
        if (q.isEmpty()) return
        _state.update { it.copy(isSearching = true, searchResults = emptyList(), searchError = null) }
        viewModelScope.launch {
            RustCordBridge.searchMessages(gid, q)
                .onSuccess { hits ->
                    _state.update {
                        it.copy(
                            searchResults = hits,
                            isSearching = false,
                            searchError = if (hits.isEmpty()) "No matching messages found." else null
                        )
                    }
                }
                .onFailure { err ->
                    _state.update {
                        it.copy(
                            isSearching = false,
                            searchError = err.message ?: "Search failed."
                        )
                    }
                }
        }
    }

    fun startReply(message: DiscordMessage) {
        _state.update { it.copy(replyingTo = message, editingMessage = null) }
    }

    fun startEdit(message: DiscordMessage) {
        _state.update { it.copy(editingMessage = message, replyingTo = null) }
    }

    fun cancelComposerMode() {
        _state.update { it.copy(replyingTo = null, editingMessage = null) }
    }

    fun onComposerTextChanged(text: String) {
        val ch = _state.value.selectedChannel ?: return
        val now = System.currentTimeMillis()
        if (text.isNotBlank() && now - lastTypingSentMs > 7_000L) {
            lastTypingSentMs = now
            viewModelScope.launch { RustCordBridge.triggerTyping(ch.id) }
        }
    }

    fun sendMessage(text: String, onSent: (String) -> Unit = {}) {
        val trimmed = text.trim()
        val s = _state.value
        val ch = s.selectedChannel ?: return
        if (trimmed.isEmpty() || s.isSending) return

        val targetChannelId = ch.id
        val editing = s.editingMessage
        val replying = s.replyingTo

        _state.update { it.copy(isSending = true) }
        viewModelScope.launch {
            val result = if (editing != null) {
                RustCordBridge.editMessage(targetChannelId, editing.id, trimmed)
            } else {
                RustCordBridge.sendMessage(targetChannelId, trimmed, replying?.id.orEmpty())
            }

            result
                .onSuccess { msg ->
                    val base = messageCache[targetChannelId].orEmpty()
                    val updated = if (base.any { it.id == msg.id }) {
                        base.map { if (it.id == msg.id) msg else it }
                    } else {
                        base + msg
                    }
                    messageCache[targetChannelId] = updated
                    _state.update { cur ->
                        val sameChannel = cur.selectedChannel?.id == targetChannelId
                        cur.copy(
                            messages = if (sameChannel) updated else cur.messages,
                            isSending = false,
                            replyingTo = if (sameChannel) null else cur.replyingTo,
                            editingMessage = if (sameChannel) null else cur.editingMessage
                        )
                    }
                    onSent(targetChannelId)
                }
                .onFailure { err ->
                    _state.update { it.copy(isSending = false, errorMessage = err.message) }
                }
        }
    }

    fun sendAttachment(
        filename: String,
        bytes: ByteArray,
        mimeType: String,
        caption: String = "",
        onSent: (String) -> Unit = {}
    ) {
        val s = _state.value
        val ch = s.selectedChannel ?: return
        if (bytes.isEmpty() || s.isSending) return

        val targetChannelId = ch.id
        val replyToId = s.replyingTo?.id.orEmpty()

        _state.update { it.copy(isSending = true) }
        viewModelScope.launch {
            RustCordBridge.sendAttachment(targetChannelId, caption, filename, bytes, mimeType, replyToId)
                .onSuccess { msg ->
                    val base = messageCache[targetChannelId].orEmpty()
                    val updated = if (base.any { it.id == msg.id }) base else base + msg
                    messageCache[targetChannelId] = updated
                    _state.update { cur ->
                        val sameChannel = cur.selectedChannel?.id == targetChannelId
                        cur.copy(
                            messages = if (sameChannel) updated else cur.messages,
                            isSending = false,
                            replyingTo = if (sameChannel) null else cur.replyingTo
                        )
                    }
                    onSent(targetChannelId)
                }
                .onFailure { err ->
                    _state.update { it.copy(isSending = false, errorMessage = err.message) }
                }
        }
    }

    fun deleteMessage(message: DiscordMessage) {
        viewModelScope.launch {
            RustCordBridge.deleteMessage(message.channelId, message.id)
                .onSuccess {
                    _state.update { cur ->
                        val updated = cur.messages.filterNot { it.id == message.id }
                        messageCache[message.channelId] = updated
                        cur.copy(messages = updated)
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun toggleReaction(message: DiscordMessage, emojiApiKey: String, currentlyMine: Boolean) {
        viewModelScope.launch {
            RustCordBridge.toggleReaction(message.channelId, message.id, emojiApiKey, !currentlyMine)
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun setPresence(status: String, customText: String = _state.value.customStatusText) {
        _state.update { it.copy(presenceStatus = status, customStatusText = customText) }
        RustCordBridge.updatePresence(status, customText)
    }

    fun setCompactMode(enabled: Boolean) {
        storage.setCompactMode(enabled)
        _state.update { it.copy(compactMode = enabled) }
    }

    fun setThemeMode(mode: String) {
        storage.setThemeMode(mode)
        _state.update { it.copy(themeMode = mode) }
    }

    fun setFontScale(scale: Float) {
        val clamped = scale.coerceIn(0.85f, 1.25f)
        storage.setFontScale(clamped)
        _state.update { it.copy(fontScale = clamped) }
    }

    fun setSoundEffectsEnabled(enabled: Boolean) {
        storage.setSoundEffectsEnabled(enabled)
        _state.update { it.copy(soundEffectsEnabled = enabled) }
    }

    fun setAutoPlayVideos(enabled: Boolean) {
        storage.setAutoPlayVideos(enabled)
        _state.update { it.copy(autoPlayVideos = enabled) }
    }

    fun setShowMediaPreviews(enabled: Boolean) {
        storage.setShowMediaPreviews(enabled)
        _state.update { it.copy(showMediaPreviews = enabled) }
    }

    fun clearCache() {
        messageCache.clear()
        refreshChannel()
    }

    fun reconnectGateway() {
        val saved = storage.loadToken() ?: return
        login(saved)
    }

    private fun startGatewayPolling() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (isActive) {
                val events = RustCordBridge.pollEvents()
                if (events.length() > 0) {
                    for (i in 0 until events.length()) {
                        val ev = events.getJSONObject(i)
                        val kind = ev.optString("kind")
                        val payload = ev.optJSONObject("payload") ?: continue
                        handleGatewayEvent(kind, payload)
                    }
                }
                val now = System.currentTimeMillis()
                if (_state.value.typingUsers.any { now - it.value > 9_000L }) {
                    _state.update { cur ->
                        cur.copy(typingUsers = cur.typingUsers.filterValues { now - it <= 9_000L })
                    }
                }
                delay(150L)
            }
        }
    }

    private fun handleGatewayEvent(kind: String, payload: org.json.JSONObject) {
        when (kind) {
            "STATUS" -> {
                val st = when (payload.optString("state")) {
                    "CONNECTED" -> ConnectionStatus.CONNECTED
                    "CONNECTING" -> ConnectionStatus.CONNECTING
                    "RECONNECTING" -> ConnectionStatus.RECONNECTING
                    "AUTH_FAILED" -> ConnectionStatus.AUTH_FAILED
                    else -> ConnectionStatus.DISCONNECTED
                }
                _state.update { it.copy(connectionStatus = st) }
                if (st == ConnectionStatus.CONNECTED) {
                    val resumed = payload.optBoolean("resumed", true)
                    if (!resumed && hasConnectedOnce) {
                        _state.value.selectedChannel?.let { openCh ->
                            refetchChannelSilently(openCh.id)
                        }
                    }
                    hasConnectedOnce = true
                }
                if (st == ConnectionStatus.AUTH_FAILED) {
                    _state.update {
                        it.copy(errorMessage = "Discord rejected the token (4004). Please sign in again.")
                    }
                }
            }
            "MESSAGE_CREATE" -> {
                val msg = DiscordParsers.parseMessage(payload)
                val curState = _state.value
                val myId = curState.currentUser?.id
                val isDm = !payload.has("guild_id") || payload.isNull("guild_id") ||
                    curState.dmChannels.any { it.id == msg.channelId }
                val mentionsMe = myId != null && (
                    msg.content.contains("<@$myId>") ||
                        msg.content.contains("<@!$myId>") ||
                        payload.optJSONArray("mentions")?.let { arr ->
                            (0 until arr.length()).any { i -> arr.optJSONObject(i)?.optString("id") == myId }
                        } == true
                    )
                if (msg.author.id != myId &&
                    curState.soundEffectsEnabled &&
                    curState.presenceStatus != "dnd" &&
                    (isDm || mentionsMe)
                ) {
                    SoundEffects.playNotification(getApplication())
                }
                // Also update cached messages for background channels
                messageCache[msg.channelId]?.let { existing ->
                    if (existing.none { it.id == msg.id }) {
                        messageCache[msg.channelId] = (existing + msg).takeLast(120)
                    }
                }
                _state.update { cur ->
                    if (cur.selectedChannel?.id == msg.channelId) {
                        if (cur.messages.none { it.id == msg.id }) {
                            cur.copy(
                                messages = cur.messages + msg,
                                typingUsers = cur.typingUsers - msg.author.displayName
                            )
                        } else {
                            cur
                        }
                    } else if (msg.author.id != cur.currentUser?.id) {
                        cur.copy(unreadChannelIds = cur.unreadChannelIds + msg.channelId)
                    } else {
                        cur
                    }
                }
            }
            "MESSAGE_UPDATE" -> {
                val id = payload.optString("id")
                val cid = payload.optString("channel_id")
                val hasContent = payload.has("content") && !payload.isNull("content")
                val hasEditedTs = payload.has("edited_timestamp")
                val hasPinned = payload.has("pinned") && !payload.isNull("pinned")
                val hasEmbeds = payload.has("embeds") && !payload.isNull("embeds")
                val hasAttachments = payload.has("attachments") && !payload.isNull("attachments")
                if (hasContent || hasEditedTs || hasPinned || hasEmbeds || hasAttachments) {
                    val applyPatch: (DiscordMessage) -> DiscordMessage = { m ->
                        if (m.id != id) {
                            m
                        } else {
                            m.copy(
                                content = if (hasContent) payload.optString("content") else m.content,
                                editedTimestamp = if (hasEditedTs) {
                                    if (payload.isNull("edited_timestamp")) null else payload.optString("edited_timestamp")
                                } else {
                                    m.editedTimestamp
                                },
                                pinned = if (hasPinned) payload.optBoolean("pinned") else m.pinned,
                                embeds = if (hasEmbeds) DiscordParsers.parseEmbeds(payload.optJSONArray("embeds")) else m.embeds,
                                attachments = if (hasAttachments) DiscordParsers.parseAttachments(payload.optJSONArray("attachments")) else m.attachments
                            )
                        }
                    }
                    messageCache[cid]?.let { existing ->
                        messageCache[cid] = existing.map(applyPatch)
                    }
                    if (_state.value.selectedChannel?.id == cid) {
                        _state.update { cur ->
                            cur.copy(messages = cur.messages.map(applyPatch))
                        }
                    }
                }
            }
            "MESSAGE_DELETE" -> {
                val id = payload.optString("id")
                val cid = payload.optString("channel_id")
                messageCache[cid]?.let { existing ->
                    messageCache[cid] = existing.filterNot { it.id == id }
                }
                if (_state.value.selectedChannel?.id == cid) {
                    _state.update { cur ->
                        cur.copy(messages = cur.messages.filterNot { it.id == id })
                    }
                }
            }
            "TYPING_START" -> {
                val cid = payload.optString("channel_id")
                val uid = payload.optString("user_id")
                if (_state.value.selectedChannel?.id == cid && uid != _state.value.currentUser?.id) {
                    val memberUser = payload.optJSONObject("member")?.optJSONObject("user")
                    val name = memberUser?.let { DiscordParsers.parseUser(it).displayName } ?: "Someone"
                    _state.update { cur ->
                        cur.copy(typingUsers = cur.typingUsers + (name to System.currentTimeMillis()))
                    }
                }
            }
            "MESSAGE_REACTION_ADD", "MESSAGE_REACTION_REMOVE" -> {
                val cid = payload.optString("channel_id")
                val mid = payload.optString("message_id")
                val uid = payload.optString("user_id")
                val em = payload.optJSONObject("emoji") ?: return
                val emName = em.optString("name").takeIf { it.isNotBlank() } ?: return
                val emId = if (em.has("id") && !em.isNull("id")) em.optString("id") else null
                val isAdd = kind == "MESSAGE_REACTION_ADD"
                val isMe = uid == _state.value.currentUser?.id

                if (_state.value.selectedChannel?.id == cid) {
                    _state.update { cur ->
                        val updated = cur.messages.map { m ->
                            if (m.id != mid) return@map m
                            val idx = m.reactions.indexOfFirst { it.emojiName == emName && it.emojiId == emId }
                            val list = m.reactions.toMutableList()
                            if (isAdd) {
                                if (idx >= 0) {
                                    val old = list[idx]
                                    list[idx] = old.copy(count = old.count + 1, me = old.me || isMe)
                                } else {
                                    list.add(DiscordReaction(emName, emId, 1, isMe))
                                }
                            } else if (idx >= 0) {
                                val old = list[idx]
                                if (old.count <= 1) list.removeAt(idx)
                                else list[idx] = old.copy(count = old.count - 1, me = if (isMe) false else old.me)
                            }
                            m.copy(reactions = list)
                        }
                        messageCache[cid] = updated
                        cur.copy(messages = updated)
                    }
                }
            }
        }
    }

    private fun refetchChannelSilently(channelId: String) {
        viewModelScope.launch {
            RustCordBridge.getMessages(channelId)
                .onSuccess { msgs ->
                    val existing = messageCache[channelId].orEmpty()
                    val byId = LinkedHashMap<String, DiscordMessage>()
                    existing.forEach { byId[it.id] = it }
                    msgs.forEach { byId[it.id] = it }
                    val merged = byId.values.sortedBy { it.id.toLongOrNull() ?: 0L }.takeLast(150)
                    messageCache[channelId] = merged
                    _state.update { s ->
                        if (s.selectedChannel?.id == channelId) {
                            s.copy(messages = merged)
                        } else {
                            s
                        }
                    }
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        pollJob?.cancel()
    }
}
