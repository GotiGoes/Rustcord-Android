package app.rustcord.android

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.TimeZone

enum class ConnectionStatus {
    DISCONNECTED, CONNECTING, CONNECTED, RECONNECTING, AUTH_FAILED
}

data class RustCordUiState(
    val isLoggedIn: Boolean = false,
    val isConnecting: Boolean = false,
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val currentUser: DiscordUser? = null,
    val presenceStatus: String = "online",
    val guilds: List<DiscordGuild> = emptyList(),
    val selectedGuildId: String? = null, // null = Direct Messages
    val dmChannels: List<DiscordChannel> = emptyList(),
    val guildChannels: Map<String, List<DiscordChannel>> = emptyMap(),
    val selectedChannel: DiscordChannel? = null,
    val messages: List<DiscordMessage> = emptyList(),
    val pinnedMessages: List<DiscordMessage> = emptyList(),
    val showPinsSheet: Boolean = false,
    val isLoadingMessages: Boolean = false,
    val isLoadingOlder: Boolean = false,
    val isSending: Boolean = false,
    val replyingTo: DiscordMessage? = null,
    val editingMessage: DiscordMessage? = null,
    val typingUsers: Map<String, Long> = emptyMap(),
    val compactMode: Boolean = false,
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
        RustCordUiState(compactMode = storage.isCompactMode())
    )
    val state: StateFlow<RustCordUiState> = _state.asStateFlow()

    private var pollJob: Job? = null
    private var lastTypingSentMs: Long = 0L

    init {
        storage.loadToken()?.let { saved ->
            login(saved)
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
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
        RustCordBridge.disconnect()
        storage.clearToken()
        _state.value = RustCordUiState(compactMode = storage.isCompactMode())
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            val guildsRes = RustCordBridge.getGuilds()
            val dmsRes = RustCordBridge.getDmChannels()

            val guilds = guildsRes.getOrElse { emptyList() }
            val dms = dmsRes.getOrElse { emptyList() }

            _state.update {
                it.copy(
                    guilds = guilds,
                    dmChannels = dms,
                    errorMessage = guildsRes.exceptionOrNull()?.message ?: dmsRes.exceptionOrNull()?.message
                )
            }

            if (dms.isNotEmpty()) {
                selectChannel(dms.first())
            } else if (guilds.isNotEmpty()) {
                selectGuild(guilds.first().id)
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
        val cached = _state.value.guildChannels[guildId]
        if (cached != null) {
            return
        }
        viewModelScope.launch {
            RustCordBridge.getGuildChannels(guildId)
                .onSuccess { channels ->
                    _state.update { s ->
                        s.copy(guildChannels = s.guildChannels + (guildId to channels))
                    }
                    val firstText = channels.firstOrNull { it.isTextLike }
                    if (_state.value.selectedChannel == null && firstText != null) {
                        selectChannel(firstText)
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun selectChannel(channel: DiscordChannel) {
        if (!channel.isTextLike) return
        _state.update {
            it.copy(
                selectedChannel = channel,
                messages = emptyList(),
                isLoadingMessages = true,
                replyingTo = null,
                editingMessage = null,
                typingUsers = emptyMap()
            )
        }
        viewModelScope.launch {
            RustCordBridge.getMessages(channel.id)
                .onSuccess { msgs ->
                    _state.update { s ->
                        if (s.selectedChannel?.id == channel.id) {
                            s.copy(messages = msgs, isLoadingMessages = false)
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
        _state.value.selectedChannel?.let { selectChannel(it) }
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

    fun sendMessage(text: String) {
        val trimmed = text.trim()
        val s = _state.value
        val ch = s.selectedChannel ?: return
        if (trimmed.isEmpty() || s.isSending) return

        val editing = s.editingMessage
        val replying = s.replyingTo

        _state.update { it.copy(isSending = true) }
        viewModelScope.launch {
            val result = if (editing != null) {
                RustCordBridge.editMessage(ch.id, editing.id, trimmed)
            } else {
                RustCordBridge.sendMessage(ch.id, trimmed, replying?.id.orEmpty())
            }

            result
                .onSuccess { msg ->
                    _state.update { cur ->
                        val updated = if (cur.messages.any { it.id == msg.id }) {
                            cur.messages.map { if (it.id == msg.id) msg else it }
                        } else {
                            cur.messages + msg
                        }
                        cur.copy(
                            messages = updated,
                            isSending = false,
                            replyingTo = null,
                            editingMessage = null
                        )
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(isSending = false, errorMessage = err.message) }
                }
        }
    }

    fun sendAttachment(filename: String, bytes: ByteArray, mimeType: String, caption: String = "") {
        val ch = _state.value.selectedChannel ?: return
        if (bytes.isEmpty()) return

        _state.update { it.copy(isSending = true) }
        viewModelScope.launch {
            RustCordBridge.sendAttachment(ch.id, caption, filename, bytes, mimeType)
                .onSuccess { msg ->
                    _state.update { cur ->
                        val updated = if (cur.messages.any { it.id == msg.id }) cur.messages else cur.messages + msg
                        cur.copy(messages = updated, isSending = false)
                    }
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
                        cur.copy(messages = cur.messages.filterNot { it.id == message.id })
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

    fun setPresence(status: String) {
        _state.update { it.copy(presenceStatus = status) }
        RustCordBridge.updatePresence(status, "")
    }

    fun setCompactMode(enabled: Boolean) {
        storage.setCompactMode(enabled)
        _state.update { it.copy(compactMode = enabled) }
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
                // Prune expired typing indicators (> 9 seconds old)
                val now = System.currentTimeMillis()
                if (_state.value.typingUsers.any { now - it.value > 9_000L }) {
                    _state.update { cur ->
                        cur.copy(typingUsers = cur.typingUsers.filterValues { now - it <= 9_000L })
                    }
                }
                delay(350L)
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
                if (st == ConnectionStatus.AUTH_FAILED) {
                    _state.update {
                        it.copy(errorMessage = "Discord rejected the token (4004). Please sign in again.")
                    }
                }
            }
            "MESSAGE_CREATE" -> {
                val msg = DiscordParsers.parseMessage(payload)
                _state.update { cur ->
                    if (cur.selectedChannel?.id == msg.channelId && cur.messages.none { it.id == msg.id }) {
                        cur.copy(
                            messages = cur.messages + msg,
                            typingUsers = cur.typingUsers - msg.author.displayName
                        )
                    } else {
                        cur
                    }
                }
            }
            "MESSAGE_UPDATE" -> {
                val id = payload.optString("id")
                val cid = payload.optString("channel_id")
                if (_state.value.selectedChannel?.id == cid && payload.has("content")) {
                    val newContent = payload.optString("content")
                    val editedTs = if (!payload.isNull("edited_timestamp")) payload.optString("edited_timestamp") else null
                    _state.update { cur ->
                        cur.copy(
                            messages = cur.messages.map { m ->
                                if (m.id == id) m.copy(content = newContent, editedTimestamp = editedTs ?: m.editedTimestamp)
                                else m
                            }
                        )
                    }
                }
            }
            "MESSAGE_DELETE" -> {
                val id = payload.optString("id")
                val cid = payload.optString("channel_id")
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
                        cur.copy(
                            messages = cur.messages.map { m ->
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
                        )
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
