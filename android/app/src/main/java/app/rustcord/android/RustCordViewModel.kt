package app.rustcord.android

import app.rustcord.android.ui.CaptchaChallenge
import app.rustcord.android.ui.CaptchaGate
import android.app.Application
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.view.Surface
import android.util.Log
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

enum class VoiceStatus {
    DISCONNECTED, CONNECTING, SECURING, CONNECTED, ERROR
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
    val mentionCounts: Map<String, Int> = emptyMap(),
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
    val replyPing: Boolean = true,
    val editingMessage: DiscordMessage? = null,
    val showInboxSheet: Boolean = false,
    val mentionsInbox: List<InboxMention> = emptyList(),
    val bookmarkedMessages: List<BookmarkedMessage> = emptyList(),
    val recentEmojis: List<String> = emptyList(),
    val favoriteChannels: List<FavoriteChannel> = emptyList(),
    val relationships: List<DiscordRelationship> = emptyList(),
    val isLoadingRelationships: Boolean = false,
    val showFriendsSheet: Boolean = false,
    val showQuickSwitcher: Boolean = false,
    val savedAccounts: List<SavedAccount> = emptyList(),
    val showAccountSwitcher: Boolean = false,
    val rememberLastChannel: Boolean = true,
    val friendStatusBanner: String? = null,
    val showThreadsSheet: Boolean = false,
    val threadsParentChannel: DiscordChannel? = null,
    val activeThreads: List<DiscordChannel> = emptyList(),
    val isLoadingThreads: Boolean = false,
    val forwardingMessage: DiscordMessage? = null,
    val typingUsers: Map<String, Long> = emptyMap(),
    val typingAvatars: Map<String, DiscordUser> = emptyMap(),
    val typingRoles: Map<String, Set<String>> = emptyMap(),
    val compactMode: Boolean = false,
    val themeMode: String = "dark",
    val accentColor: String = "blurple",
    val fontScale: Float = 1.0f,
    val messageDensity: String = "cozy",
    val avatarShape: String = "circle",
    val use24HourTime: Boolean = true,
    val highlightMentions: Boolean = true,
    val showEmbeds: Boolean = true,
    val showTypingIndicators: Boolean = true,
    val sendTypingIndicator: Boolean = true,
    val confirmBeforeDelete: Boolean = true,
    val developerMode: Boolean = false,
    val soundEffectsEnabled: Boolean = true,
    val autoPlayVideos: Boolean = true,
    val showMediaPreviews: Boolean = true,
    val voiceVadThreshold: Float = 220f,
    val voiceBitrateKbps: Int = 64,
    val autoMuteOnVoiceJoin: Boolean = false,
    val voiceStatus: VoiceStatus = VoiceStatus.DISCONNECTED,
    val voiceDaveE2ee: Boolean = false,
    val activeVoiceChannel: DiscordChannel? = null,
    val activeVoiceGuildName: String? = null,
    val voiceSelfMute: Boolean = false,
    val voiceSelfDeaf: Boolean = false,
    val voiceOutputRoute: AudioOutputRoute = AudioOutputRoute.SPEAKER,
    val voicePushToTalk: Boolean = false,
    val voicePttPressed: Boolean = false,
    val voiceUserVolumes: Map<String, Float> = emptyMap(),
    val voiceLocallyMutedUsers: Set<String> = emptySet(),
    val voicePingMs: Int = -1,
    val voiceTxPackets: Long = 0L,
    val voiceRxPackets: Long = 0L,
    val voiceCameraEnabled: Boolean = false,
    val voiceUseFrontCamera: Boolean = true,
    val voiceScreenShareEnabled: Boolean = false,
    val voiceVideoQuality: VideoQualityPreset = VideoQualityPreset.HD_720P,
    val voiceVideoTxFrames: Long = 0L,
    val voiceCameraAspectRatio: Float = 3f / 4f,
    val voiceAvailableRoutes: Set<AudioOutputRoute> = setOf(AudioOutputRoute.SPEAKER, AudioOutputRoute.EARPIECE),
    val voiceVideoSsrcToUser: Map<Int, String> = emptyMap(),
    val voiceActiveVideoSsrcs: List<Int> = emptyList(),
    val voiceSpotlightTarget: String? = null,
    val voiceFullscreenTarget: String? = null,
    val voiceActiveStreamKey: String? = null,
    val voiceParticipants: Map<String, List<VoiceParticipant>> = emptyMap(),
    val showVoiceSheet: Boolean = false,
    val showMembersSheet: Boolean = false,
    val inspectedUser: DiscordUser? = null,
    val inspectedProfile: DiscordUserProfile? = null,
    val isLoadingProfile: Boolean = false,
    val streamerMode: Boolean = false,
    // Phase 9: Authentic RustCord Appearance, Accessibility & Rencord Plugins
    val gradientThemeId: Int = -1,
    val uiTheme: String = "classic",
    val saturation: Float = 1.0f,
    val highContrast: Boolean = false,
    val reducedMotion: Boolean = false,
    val roleColorMode: String = "name",
    val enabledPlugins: Set<String> = RencordRegistry.DEFAULT_ENABLED_IDS,
    val textReplaceRules: String = "",
    val voiceConnectedAtMs: Long? = null,
    val deletedMessageIds: Set<String> = emptySet(),
    val editHistory: Map<String, List<String>> = emptyMap(),
    /** Message to scroll to and tint after a jump. */
    val highlightMessageId: String? = null,
    /** True while the chat shows an older window instead of the latest messages. */
    val viewingHistory: Boolean = false,
    val reminders: List<MessageReminder> = emptyList(),
    val silentNextMessage: Boolean = false,
    val pendingVoiceTapChannelId: String? = null,
    val pendingVoiceTapAtMs: Long = 0L,
    // Phase 10: Core Discord, Invites, Server Settings, Moderation, GIFs & Folders
    val pinnedDmIds: Set<String> = emptySet(),
    val mutedGuildIds: Set<String> = emptySet(),
    val favoriteGifs: List<GifSearchResult> = emptyList(),
    val friendNicknames: Map<String, String> = emptyMap(),
    val serverFolders: List<ServerFolder> = emptyList(),
    val guildOrder: List<String> = emptyList(),
    val presenceStatuses: Map<String, String> = emptyMap(),
    val presenceGames: Map<String, String> = emptyMap(),
    val expandedFolderIds: Set<String> = emptySet(),
    val inviteCache: Map<String, DiscordInviteInfo> = emptyMap(),
    val showServerInfoSheet: Boolean = false,
    val showJoinServerDialog: Boolean = false,
    val showGifPickerSheet: Boolean = false,
    val gifSearchResults: List<GifSearchResult> = emptyList(),
    val isSearchingGifs: Boolean = false,
    val lastCreatedInviteUrl: String? = null,
    val toastBanner: String? = null,
    val guildRoles: Map<String, List<DiscordRole>> = emptyMap(),
    val guildDetails: Map<String, GuildDetails> = emptyMap(),
    val userPlatforms: Map<String, String> = emptyMap(),
    val userActivities: Map<String, List<ProfileActivity>> = emptyMap(),
    /** "guildId:userId" to the time the timeout ends. */
    val timeouts: Map<String, Long> = emptyMap(),
    val memberRoleIds: Map<String, Map<String, List<String>>> = emptyMap(),
    val guildSlashCommands: Map<String, List<SlashCommandItem>> = emptyMap(),
    // Phase 11: Polls, Group DMs, Channel Edit, Bans, Audit Log, Custom Emojis/Stickers, Scheduler & Snippets
    val showCreatePollSheet: Boolean = false,
    val showCreateGroupDmSheet: Boolean = false,
    val showEditChannelSheet: Boolean = false,
    val showStickerPickerSheet: Boolean = false,
    val showScheduleMessageSheet: Boolean = false,
    val showQuickSnippetsSheet: Boolean = false,
    val guildEmojis: Map<String, List<DiscordCustomEmoji>> = emptyMap(),
    val guildStickers: Map<String, List<DiscordSticker>> = emptyMap(),
    val guildBans: Map<String, List<DiscordGuildBan>> = emptyMap(),
    val isLoadingBans: Boolean = false,
    val guildAuditLogs: Map<String, List<DiscordAuditLogEntry>> = emptyMap(),
    val isLoadingAuditLogs: Boolean = false,
    val scheduledMessages: List<ScheduledMessage> = emptyList(),
    val quickSnippets: List<QuickSnippet> = emptyList(),
    // Phase 12: Voice Audio FX, Soundboard & DM Calls
    val voiceNoiseSuppression: Boolean = true,
    val voiceEchoCancellation: Boolean = true,
    val voiceAutoGainControl: Boolean = true,
    val guildSoundboardSounds: Map<String, List<DiscordSoundboardSound>> = emptyMap(),
    val showSoundboardSheet: Boolean = false,
    val incomingCall: IncomingDmCall? = null,
    // Phase 13: Role Manager, Scheduled Events & Slash Command Builder
    val guildScheduledEvents: Map<String, List<DiscordScheduledEvent>> = emptyMap(),
    val isLoadingEvents: Boolean = false,
    val showServerEventsSheet: Boolean = false,
    val showSlashBuilderSheet: Boolean = false,
    // Phase 14: OS Share, Notifications, Offline Outbox
    val notificationsEnabled: Boolean = true,
    val queuedOutboxMessages: List<QueuedOutboxMessage> = emptyList(),
    val pendingSharedPayload: SharedIncomingPayload? = null,
    val errorMessage: String? = null
) {
    /** Unread channels we can name and open. Badges and the Inbox list both use this. */
    val unreadChannels: List<DiscordChannel>
        get() = (dmChannels + guildChannels.values.flatten())
            .filter { it.id in unreadChannelIds && it.type != 4 }
            .distinctBy { it.id }

    val activeChannels: List<DiscordChannel>
        get() = if (selectedGuildId == null) {
            dmChannels
        } else {
            guildChannels[selectedGuildId].orEmpty()
        }

    /**
     * The server of the open channel (null for DMs). The drawer can be browsing another
     * server, so anything that acts on the chat must use this, not [selectedGuildId].
     */
    val channelGuildId: String?
        get() {
            val channel = selectedChannel ?: return null
            if (channel.type == 1 || channel.type == 3) return null
            return channel.guildId?.takeIf { it.isNotBlank() }
                ?: guildChannels.entries.firstOrNull { entry -> entry.value.any { it.id == channel.id } }?.key
        }

    val channelGuildChannels: List<DiscordChannel>
        get() = channelGuildId?.let { guildChannels[it] }.orEmpty()
}

class RustCordViewModel(application: Application) : AndroidViewModel(application) {
    private val storage = TokenStorage(application)
    private var incomingRingtone: Ringtone? = null
    private val voiceAudioEngine = VoiceAudioEngine(
        context = application,
        onError = { err -> reportError(err) },
        onAvailableRoutesChanged = { routes, activeRoute ->
            _state.update { it.copy(voiceAvailableRoutes = routes, voiceOutputRoute = activeRoute) }
        }
    )
    private val videoStreamEngine = VideoStreamEngine(
        context = application,
        onStats = { frames -> _state.update { it.copy(voiceVideoTxFrames = frames) } },
        onStoppedExternally = { onCaptureStopped() },
        onError = { err -> reportError(err) },
        onVideoAspectRatio = { ratio -> _state.update { it.copy(voiceCameraAspectRatio = ratio) } }
    )
    private val _state = MutableStateFlow(
        RustCordUiState(
            hasSavedToken = storage.loadToken() != null,
            compactMode = storage.isCompactMode(),
            themeMode = storage.getThemeMode(),
            accentColor = storage.getAccentColor(),
            fontScale = storage.getFontScale(),
            messageDensity = storage.getMessageDensity(),
            avatarShape = storage.getAvatarShape(),
            use24HourTime = storage.isUse24HourTime(),
            highlightMentions = storage.isHighlightMentions(),
            showEmbeds = storage.isShowEmbeds(),
            showTypingIndicators = storage.isShowTypingIndicators(),
            sendTypingIndicator = storage.isSendTypingIndicator(),
            confirmBeforeDelete = storage.isConfirmBeforeDelete(),
            developerMode = storage.isDeveloperMode(),
            soundEffectsEnabled = storage.isSoundEffectsEnabled(),
            autoPlayVideos = storage.isAutoPlayVideos(),
            showMediaPreviews = storage.isShowMediaPreviews(),
            voiceVadThreshold = storage.getVoiceVadThreshold(),
            voiceBitrateKbps = storage.getVoiceBitrateKbps(),
            autoMuteOnVoiceJoin = storage.isAutoMuteOnVoiceJoin(),
            bookmarkedMessages = storage.loadBookmarks(),
            reminders = Reminders.load(getApplication()),
            recentEmojis = storage.loadRecentEmojis(),
            favoriteChannels = storage.loadFavoriteChannels(),
            savedAccounts = storage.loadSavedAccounts(),
            rememberLastChannel = storage.isRememberLastChannel(),
            streamerMode = storage.isStreamerMode(),
            gradientThemeId = storage.getGradientThemeId(),
            uiTheme = storage.getUiTheme(),
            saturation = storage.getSaturation(),
            highContrast = storage.isHighContrast(),
            reducedMotion = storage.isReducedMotion(),
            roleColorMode = storage.getRoleColorMode(),
            enabledPlugins = storage.getEnabledRencordPlugins(),
            textReplaceRules = storage.getTextReplaceRules(),
            pinnedDmIds = storage.getPinnedDmIds(),
            mutedGuildIds = storage.getMutedGuildIds(),
            favoriteGifs = storage.getFavoriteGifs(),
            friendNicknames = storage.getFriendNicknames(),
            serverFolders = storage.getServerFolders(),
            quickSnippets = storage.getQuickSnippets(),
            voiceNoiseSuppression = storage.isNoiseSuppressionEnabled(),
            voiceEchoCancellation = storage.isEchoCancellationEnabled(),
            voiceAutoGainControl = storage.isAutoGainControlEnabled(),
            notificationsEnabled = storage.isNotificationsEnabled()
        )
    )
    val state: StateFlow<RustCordUiState> = _state.asStateFlow()

    // Instant in-memory message cache per channelId so switching channels is 0ms
    private val messageCache = mutableMapOf<String, List<DiscordMessage>>()
    private val userCache = mutableMapOf<String, DiscordUser>()

    private fun rememberUser(user: DiscordUser?) {
        if (user != null && user.id.isNotBlank()) {
            userCache[user.id] = user
        }
    }
    private var pollJob: Job? = null
    private var channelLoadJob: Job? = null
    private var olderMessagesJob: Job? = null
    private val scheduledJobs = mutableMapOf<String, Job>()
    private val latestUnreadIds = mutableMapOf<String, String>()
    private var pendingJump: Pair<String, String>? = null
    private val unreadGuildIds = mutableSetOf<String>()
    private var unreadGuildJob: Job? = null
    val channelDrafts = mutableStateMapOf<String, String>()
    @Volatile private var isAppInForeground: Boolean = true
    @Volatile private var dataLoaded: Boolean = false
    @Volatile private var pendingNotificationTarget: Pair<String, String?>? = null
    private var retryingOutbox: Boolean = false
    private var lastTypingSentMs: Long = 0L
    private val selfLeftGuilds = mutableSetOf<String>()
    private var hasConnectedOnce: Boolean = false

    fun setAppInForeground(inForeground: Boolean) {
        isAppInForeground = inForeground
    }

    private var pendingNotificationMessageId: String? = null

    fun handleNotificationChannelTap(channelId: String, guildId: String? = null, messageId: String? = null) {
        if (channelId.isBlank()) return
        pendingNotificationMessageId = messageId
        if (dataLoaded) {
            openNotificationTarget(channelId, guildId)
        } else {
            pendingNotificationTarget = channelId to guildId
        }
    }

    private fun openNotificationTarget(channelId: String, guildId: String?) {
        val messageId = pendingNotificationMessageId
        pendingNotificationMessageId = null
        if (messageId != null) jumpToMessage(channelId, guildId, messageId)
        else jumpToChannelById(channelId, guildId)
    }

    private fun cancelAllScheduledJobs() {
        scheduledJobs.values.forEach { it.cancel() }
        scheduledJobs.clear()
    }

    private fun armScheduledMessageJob(item: ScheduledMessage) {
        scheduledJobs.remove(item.id)?.cancel()
        val delayMs = (item.sendAtEpochMs - System.currentTimeMillis()).coerceAtLeast(1_500L)
        scheduledJobs[item.id] = viewModelScope.launch {
            delay(delayMs)
            dispatchScheduledMessage(item)
        }
    }

    private fun restorePendingForUser(userId: String): Pair<List<ScheduledMessage>, List<QueuedOutboxMessage>> {
        val savedScheduled = storage.loadScheduledMessages(userId)
        val savedOutbox = storage.loadOutboxMessages(userId)
        val now = System.currentTimeMillis()
        val (future, overdue) = savedScheduled.partition { it.sendAtEpochMs > now }
        // Move messages that became overdue while the app was closed to the outbox for manual retry.
        val missed = overdue.map { item ->
            QueuedOutboxMessage(
                id = item.id,
                channelId = item.channelId,
                channelName = item.channelName,
                content = item.content,
                createdAtMs = item.sendAtEpochMs,
                replyToId = item.replyToId,
                replyPing = item.replyPing
            )
        }
        return future to (savedOutbox + missed)
    }

    private fun updateVoiceService() {
        val cur = _state.value
        val ch = cur.activeVoiceChannel ?: return
        VoiceForegroundService.startOrUpdate(
            context = getApplication(),
            channelName = ch.displayName,
            guildName = cur.activeVoiceGuildName,
            muted = cur.voiceSelfMute,
            mediaProjection = cur.voiceScreenShareEnabled,
            camera = cur.voiceCameraEnabled
        )
    }

    private fun onCaptureStopped() {
        val cur = _state.value
        if (cur.voiceScreenShareEnabled) {
            stopScreenShare()
        } else if (cur.voiceCameraEnabled) {
            _state.update { it.copy(voiceCameraEnabled = false) }
            if (cur.activeVoiceChannel != null) {
                RustCordBridge.setVoiceVideo(cur.voiceSelfMute, cur.voiceSelfDeaf, false)
            }
            updateVoiceService()
        }
    }

    private fun freshUiState(hasSavedToken: Boolean): RustCordUiState = RustCordUiState(
        hasSavedToken = hasSavedToken,
        compactMode = storage.isCompactMode(),
        themeMode = storage.getThemeMode(),
        accentColor = storage.getAccentColor(),
        fontScale = storage.getFontScale(),
        messageDensity = storage.getMessageDensity(),
        avatarShape = storage.getAvatarShape(),
        use24HourTime = storage.isUse24HourTime(),
        highlightMentions = storage.isHighlightMentions(),
        showEmbeds = storage.isShowEmbeds(),
        showTypingIndicators = storage.isShowTypingIndicators(),
        sendTypingIndicator = storage.isSendTypingIndicator(),
        confirmBeforeDelete = storage.isConfirmBeforeDelete(),
        developerMode = storage.isDeveloperMode(),
        soundEffectsEnabled = storage.isSoundEffectsEnabled(),
        autoPlayVideos = storage.isAutoPlayVideos(),
        showMediaPreviews = storage.isShowMediaPreviews(),
        voiceVadThreshold = storage.getVoiceVadThreshold(),
        voiceBitrateKbps = storage.getVoiceBitrateKbps(),
        autoMuteOnVoiceJoin = storage.isAutoMuteOnVoiceJoin(),
        bookmarkedMessages = storage.loadBookmarks(),
        reminders = Reminders.load(getApplication()),
        recentEmojis = storage.loadRecentEmojis(),
        favoriteChannels = storage.loadFavoriteChannels(),
        savedAccounts = storage.loadSavedAccounts(),
        rememberLastChannel = storage.isRememberLastChannel(),
        streamerMode = storage.isStreamerMode(),
        pinnedDmIds = storage.getPinnedDmIds(),
        mutedGuildIds = storage.getMutedGuildIds(),
        favoriteGifs = storage.getFavoriteGifs(),
        friendNicknames = storage.getFriendNicknames(),
        serverFolders = storage.getServerFolders(),
        quickSnippets = storage.getQuickSnippets(),
        voiceNoiseSuppression = storage.isNoiseSuppressionEnabled(),
        voiceEchoCancellation = storage.isEchoCancellationEnabled(),
        voiceAutoGainControl = storage.isAutoGainControlEnabled(),
        notificationsEnabled = storage.isNotificationsEnabled()
    )

    init {
        voiceAudioEngine.setAudioTuning(storage.getVoiceVadThreshold(), storage.getVoiceBitrateKbps())
        voiceAudioEngine.setAudioEffects(
            storage.isNoiseSuppressionEnabled(),
            storage.isEchoCancellationEnabled(),
            storage.isAutoGainControlEnabled()
        )
        _state.update { it.copy(voiceAvailableRoutes = voiceAudioEngine.getAvailableOutputRoutes()) }
        RemoteVideoHub.onActiveSsrcsChanged = { ssrcs ->
            _state.update { it.copy(voiceActiveVideoSsrcs = ssrcs) }
        }
        viewModelScope.launch {
            _state.map { Triple(it.currentUser?.id, it.scheduledMessages, it.queuedOutboxMessages) }
                .distinctUntilChanged()
                .collect { (uid, scheduled, outbox) ->
                    if (!uid.isNullOrBlank()) {
                        storage.saveScheduledMessages(uid, scheduled)
                        storage.saveOutboxMessages(uid, outbox)
                    }
                }
        }
        VoiceForegroundService.registerCallbacks(
            owner = this,
            onToggleMute = { toggleVoiceMute() },
            onDisconnect = { leaveVoiceChannel() },
            onError = { err -> reportError(err) }
        )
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

    fun login(
        rawToken: String,
        fallbackToken: String? = null,
        fallbackLabel: String? = null
    ) {
        val token = rawToken.trim().removeSurrounding("\"")
        if (token.isBlank()) {
            _state.update { it.copy(errorMessage = "Please enter your Discord token.") }
            return
        }

        pollJob?.cancel()
        pollJob = null
        channelLoadJob?.cancel()
        channelLoadJob = null
        olderMessagesJob?.cancel()
        olderMessagesJob = null
        cancelAllScheduledJobs()
        CaptchaGate.dismiss()
        dataLoaded = false
        hasConnectedOnce = false
        lastTypingSentMs = 0L
        stopIncomingRingtone()
        voiceAudioEngine.stop()
        videoStreamEngine.stop()
        VoiceForegroundService.stop(getApplication())
        messageCache.clear()
        userCache.clear()
        unreadGuildJob?.cancel()
        unreadGuildIds.clear()
        latestUnreadIds.clear()
        channelDrafts.clear()
        RustCordBridge.disconnect()

        viewModelScope.launch {
            val carryShare = _state.value.pendingSharedPayload
            _state.value = freshUiState(hasSavedToken = storage.loadToken() != null).copy(
                isConnecting = true,
                errorMessage = null,
                connectionStatus = ConnectionStatus.CONNECTING,
                pendingSharedPayload = carryShare
            )
            val locale = Locale.getDefault().toLanguageTag().ifBlank { "en-US" }
            val timezone = TimeZone.getDefault().id

            RustCordBridge.connect(token, locale, timezone)
                .onSuccess { user ->
                    storage.saveToken(token)
                    val updatedAccounts = storage.upsertSavedAccount(
                        SavedAccount(
                            userId = user.id,
                            username = user.username,
                            displayName = user.displayName,
                            avatarUrl = user.avatarUrl,
                            token = token
                        )
                    )
                    rememberUser(user)
                    val (restoredScheduled, restoredOutbox) = restorePendingForUser(user.id)
                    val storageWarn = if (!storage.isSecureStorageAvailable) {
                        "Encrypted storage is unavailable on this device; your session will stay in memory until restart."
                    } else null
                    _state.update {
                        it.copy(
                            isLoggedIn = true,
                            hasSavedToken = storage.isSecureStorageAvailable,
                            isConnecting = false,
                            currentUser = user,
                            savedAccounts = updatedAccounts,
                            favoriteChannels = storage.loadFavoriteChannels(user.id),
                            scheduledMessages = restoredScheduled,
                            queuedOutboxMessages = restoredOutbox,
                            showAccountSwitcher = false,
                            errorMessage = storageWarn
                        )
                    }
                    restoredScheduled.forEach { armScheduledMessageJob(it) }
                    startGatewayPolling()
                    loadInitialData()
                }
                .onFailure { err ->
                    if (!fallbackToken.isNullOrBlank() && fallbackToken != token) {
                        val reason = err.message ?: "Account switch failed"
                        RustCordBridge.connect(fallbackToken, locale, timezone)
                            .onSuccess { prevUser ->
                                storage.saveToken(fallbackToken)
                                rememberUser(prevUser)
                                val (restoredScheduled, restoredOutbox) = restorePendingForUser(prevUser.id)
                                _state.update {
                                    it.copy(
                                        isLoggedIn = true,
                                        hasSavedToken = storage.isSecureStorageAvailable,
                                        isConnecting = false,
                                        currentUser = prevUser,
                                        favoriteChannels = storage.loadFavoriteChannels(prevUser.id),
                                        scheduledMessages = restoredScheduled,
                                        queuedOutboxMessages = restoredOutbox,
                                        showAccountSwitcher = false,
                                        errorMessage = "Could not switch${fallbackLabel?.let { lbl -> " to $lbl" }.orEmpty()}: $reason. Restored previous account."
                                    )
                                }
                                restoredScheduled.forEach { armScheduledMessageJob(it) }
                                startGatewayPolling()
                                loadInitialData()
                            }
                            .onFailure {
                                _state.update {
                                    it.copy(
                                        isConnecting = false,
                                        connectionStatus = ConnectionStatus.DISCONNECTED,
                                        errorMessage = reason
                                    )
                                }
                            }
                    } else {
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
    }

    fun logout() {
        val prevUserId = _state.value.currentUser?.id
        pollJob?.cancel()
        pollJob = null
        channelLoadJob?.cancel()
        channelLoadJob = null
        olderMessagesJob?.cancel()
        olderMessagesJob = null
        cancelAllScheduledJobs()
        CaptchaGate.dismiss()
        dataLoaded = false
        pendingNotificationTarget = null
        hasConnectedOnce = false
        lastTypingSentMs = 0L
        stopIncomingRingtone()
        voiceAudioEngine.stop()
        videoStreamEngine.stop()
        VoiceForegroundService.stop(getApplication())
        messageCache.clear()
        userCache.clear()
        channelDrafts.clear()
        unreadGuildJob?.cancel()
        unreadGuildIds.clear()
        latestUnreadIds.clear()
        Reminders.clear(getApplication())
        RustCordBridge.disconnect()
        if (!prevUserId.isNullOrBlank()) {
            storage.removeSavedAccount(prevUserId)
            storage.clearAccountTransientCaches(prevUserId)
        } else {
            storage.clearChannelMessagesCache(null)
        }
        storage.clearToken()
        _state.value = freshUiState(hasSavedToken = false)
    }

    fun reloadGuilds() {
        viewModelScope.launch {
            RustCordBridge.getGuilds().onSuccess { g -> _state.update { it.copy(guilds = g) } }
        }
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            val (guildsRes, dmsRes, relsRes) = coroutineScope {
                val g = async { RustCordBridge.getGuilds() }
                val d = async { RustCordBridge.getDmChannels() }
                val r = async { RustCordBridge.getRelationships() }
                Triple(g.await(), d.await(), r.await())
            }

            val guilds = guildsRes.getOrElse { emptyList() }
            val dms = dmsRes.getOrElse { emptyList() }
            val rels = relsRes.getOrElse { emptyList() }
            dms.forEach { dm -> dm.recipients.forEach { rememberUser(it) } }
            rels.forEach { rememberUser(it.user) }

            _state.update {
                it.copy(
                    guilds = guilds,
                    dmChannels = dms,
                    relationships = rels,
                    errorMessage = guildsRes.exceptionOrNull()?.message ?: dmsRes.exceptionOrNull()?.message
                )
            }

            dataLoaded = true
            syncServerFolders()
            val pendingNotif = pendingNotificationTarget
            if (pendingNotif != null) {
                pendingNotificationTarget = null
                openNotificationTarget(pendingNotif.first, pendingNotif.second)
                return@launch
            }

            if (_state.value.selectedChannel == null) {
                val curUserId = _state.value.currentUser?.id
                val remembered = if (_state.value.rememberLastChannel && curUserId != null) {
                    storage.loadLastChannel(curUserId)
                } else null

                if (remembered != null) {
                    val (lastGuildId, lastChannelId) = remembered
                    if (lastGuildId == null) {
                        val dmMatch = dms.firstOrNull { it.id == lastChannelId }
                        if (dmMatch != null) {
                            selectChannel(dmMatch)
                            return@launch
                        }
                    } else if (guilds.any { it.id == lastGuildId }) {
                        jumpToChannelById(lastChannelId, lastGuildId, fallbackToFirstText = true)
                        return@launch
                    }
                }

                if (dms.isNotEmpty()) {
                    selectChannel(dms.first())
                } else if (guilds.isNotEmpty()) {
                    selectGuild(guilds.first().id)
                }
            }
        }
    }

    /** A fresh DM list keeps the previews and newer message ids seen live. */
    private fun mergeDms(old: List<DiscordChannel>, fresh: List<DiscordChannel>): List<DiscordChannel> {
        val known = old.associateBy { it.id }
        return fresh.map { next -> mergeDm(known[next.id], next) }
    }

    private fun mergeDm(prev: DiscordChannel?, next: DiscordChannel): DiscordChannel {
        if (prev == null) return next
        val prevId = prev.lastMessageId?.toLongOrNull() ?: 0L
        val nextId = next.lastMessageId?.toLongOrNull() ?: 0L
        return next.copy(
            recipients = next.recipients.ifEmpty { prev.recipients },
            lastMessageId = if (prevId >= nextId) prev.lastMessageId else next.lastMessageId,
            preview = if (prevId >= nextId) prev.preview else null
        )
    }

    /** After a reconnect that couldn't resume, anything may have changed. */
    private fun resyncAfterReconnect() {
        val open = _state.value.selectedChannel?.id
        messageCache.keys.toList().filter { it != open }.forEach { messageCache.remove(it) }
        val userId = _state.value.currentUser?.id
        viewModelScope.launch {
            val guilds = RustCordBridge.getGuilds().getOrNull()
            val dms = RustCordBridge.getDmChannels().getOrNull()
            val rels = RustCordBridge.getRelationships().getOrNull()
            if (_state.value.currentUser?.id != userId) return@launch
            _state.update {
                it.copy(
                    guilds = guilds ?: it.guilds,
                    dmChannels = dms?.let { list -> mergeDms(it.dmChannels, list) } ?: it.dmChannels,
                    relationships = rels ?: it.relationships
                )
            }
            syncServerFolders()
        }
    }

    fun refreshOwnUser() {
        val userId = _state.value.currentUser?.id ?: return
        viewModelScope.launch {
            RustCordBridge.getUserProfile(userId).onSuccess { profile ->
                _state.update {
                    if (it.currentUser?.id != userId) it else it.copy(
                        currentUser = it.currentUser.copy(
                            serverTag = profile.user.serverTag,
                            serverTagBadgeUrl = profile.user.serverTagBadgeUrl
                        )
                    )
                }
            }
        }
    }

    fun selectDirectMessages() {
        _state.update { it.copy(selectedGuildId = null) }
        viewModelScope.launch {
            RustCordBridge.getDmChannels().onSuccess { dms ->
                _state.update { it.copy(dmChannels = mergeDms(it.dmChannels, dms)) }
            }
        }
    }

    /** Some navigation paths skip selectGuild, so the emoji pickers call this when they open. */
    fun loadGuildEmojis(guildId: String) {
        if (_state.value.guildEmojis[guildId]?.isNotEmpty() == true) return
        viewModelScope.launch {
            RustCordBridge.getGuildEmojis(guildId)
                .onSuccess { e -> _state.update { it.copy(guildEmojis = it.guildEmojis + (guildId to e)) } }
                .onFailure { err -> _state.update { it.copy(errorMessage = "Server emojis: ${err.message}") } }
        }
    }

    fun selectGuild(guildId: String) {
        _state.update { it.copy(selectedGuildId = guildId) }
        loadGuildData(guildId)
        loadGuildChannelsIfNeeded(guildId)
    }

    /** Roles, commands, emojis and stickers; safe to call repeatedly. */
    fun loadGuildData(guildId: String) {
        val wantsDetails = listOf(RencordRegistry.SERVER_DETAILS, RencordRegistry.OWNER_CROWN, RencordRegistry.STAFF_TAG)
            .any { it in _state.value.enabledPlugins }
        if (wantsDetails && !_state.value.guildDetails.containsKey(guildId)) {
            viewModelScope.launch {
                RustCordBridge.getGuild(guildId).onSuccess { o ->
                    val details = GuildDetails(
                        ownerId = o.optString("owner_id"),
                        members = o.optInt("approximate_member_count"),
                        online = o.optInt("approximate_presence_count"),
                        boosts = o.optInt("premium_subscription_count"),
                        boostTier = o.optInt("premium_tier"),
                        description = if (o.isNull("description")) "" else o.optString("description")
                    )
                    _state.update { it.copy(guildDetails = it.guildDetails + (guildId to details)) }
                }
            }
        }
        if (!_state.value.guildRoles.containsKey(guildId)) {
            viewModelScope.launch {
                RustCordBridge.getGuildRoles(guildId).onSuccess { roles ->
                    _state.update { s ->
                        s.copy(guildRoles = s.guildRoles + (guildId to roles))
                    }
                }
            }
        }
        if (!_state.value.guildSlashCommands.containsKey(guildId)) {
            viewModelScope.launch {
                RustCordBridge.getGuildCommands(guildId).onSuccess { cmds ->
                    _state.update { s ->
                        s.copy(guildSlashCommands = s.guildSlashCommands + (guildId to cmds))
                    }
                }
            }
        }
        if (!_state.value.guildEmojis.containsKey(guildId)) {
            viewModelScope.launch {
                RustCordBridge.getGuildEmojis(guildId).onSuccess { emojis ->
                    _state.update { s ->
                        s.copy(guildEmojis = s.guildEmojis + (guildId to emojis))
                    }
                }
            }
        }
        if (!_state.value.guildStickers.containsKey(guildId)) {
            viewModelScope.launch {
                RustCordBridge.getGuildStickers(guildId).onSuccess { stickers ->
                    _state.update { s ->
                        s.copy(guildStickers = s.guildStickers + (guildId to stickers))
                    }
                }
            }
        }
    }

    private fun loadGuildChannelsIfNeeded(guildId: String) {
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
        val curUser = _state.value.currentUser
        if (_state.value.rememberLastChannel && curUser != null) {
            val gid = if (channel.type == 1 || channel.type == 3) null else (channel.guildId ?: _state.value.selectedGuildId)
            storage.saveLastChannel(curUser.id, gid, channel.id)
        }
        channelLoadJob?.cancel()
        olderMessagesJob?.cancel()
        // An older window may have been written into the cache, so drop it.
        if (_state.value.viewingHistory) {
            _state.value.selectedChannel?.let { messageCache.remove(it.id) }
        }
        val jumpTo = pendingJump?.takeIf { it.first == channel.id }?.second
        pendingJump = null
        _state.update { it.copy(viewingHistory = false, highlightMessageId = jumpTo) }
        val cached = if (jumpTo != null) null
            else messageCache[channel.id] ?: storage.loadChannelMessagesCache(curUser?.id, channel.id).takeIf { it.isNotEmpty() }
        _state.update {
            it.copy(
                selectedChannel = channel,
                messages = cached ?: emptyList(),
                isLoadingMessages = cached == null,
                isLoadingOlder = false,
                unreadChannelIds = it.unreadChannelIds - channel.id,
                mentionCounts = it.mentionCounts - channel.id,
                mentionsInbox = it.mentionsInbox.filterNot { m -> m.channelId == channel.id },
                replyingTo = null,
                editingMessage = null,
                typingUsers = emptyMap()
            )
        }
        if (jumpTo != null) {
            loadAround(channel.id, jumpTo)
            return
        }
        val knownBeforeFetch = messageCache[channel.id].orEmpty().mapTo(HashSet()) { it.id }
        channelLoadJob = viewModelScope.launch {
            RustCordBridge.getMessages(channel.id)
                .onSuccess { msgs ->
                    val existing = messageCache[channel.id].orEmpty()
                    val deleted = _state.value.deletedMessageIds
                    val byId = LinkedHashMap<String, DiscordMessage>()
                    // Server history wins; retain only messages arriving mid-fetch or kept by Message Logger.
                    existing.filter { it.id !in knownBeforeFetch || it.id in deleted }.forEach { byId[it.id] = it }
                    msgs.forEach { byId[it.id] = it }
                    val merged = byId.values.sortedBy { it.id.toLongOrNull() ?: 0L }.takeLast(150)
                    merged.forEach { rememberUser(it.author) }
                    messageCache[channel.id] = merged
                    if (isAppInForeground && _state.value.selectedChannel?.id == channel.id) markRead(channel.id, merged.lastOrNull()?.id)
                    storage.saveChannelMessagesCache(_state.value.currentUser?.id, channel.id, merged)
                    _state.update { s ->
                        if (s.selectedChannel?.id == channel.id) {
                            s.copy(messages = merged, isLoadingMessages = false)
                        } else {
                            s
                        }
                    }
                }
                .onFailure { err ->
                    _state.update { s ->
                        if (s.selectedChannel?.id == channel.id) {
                            s.copy(isLoadingMessages = false, errorMessage = err.message)
                        } else {
                            s
                        }
                    }
                }
        }
    }

    private fun loadAround(channelId: String, messageId: String) {
        messageCache.remove(channelId)
        channelLoadJob = viewModelScope.launch {
            RustCordBridge.listApi("/channels/$channelId/messages?around=$messageId&limit=50")
                .onSuccess { arr ->
                    val window = DiscordParsers.parseMessages(arr).sortedBy { it.id.toLongOrNull() ?: 0L }
                    window.forEach { rememberUser(it.author) }
                    val target = messageId.toLongOrNull() ?: 0L
                    // Discord returns up to 25 newer ones; fewer means we reached the latest.
                    val atEnd = window.count { (it.id.toLongOrNull() ?: 0L) > target } < 24
                    if (atEnd) {
                        messageCache[channelId] = window
                        markRead(channelId, window.lastOrNull()?.id)
                    }
                    _state.update { s ->
                        if (s.selectedChannel?.id == channelId) {
                            s.copy(messages = window, isLoadingMessages = false, viewingHistory = !atEnd)
                        } else s
                    }
                }
                .onFailure { err ->
                    _state.update { s ->
                        if (s.selectedChannel?.id == channelId) {
                            s.copy(isLoadingMessages = false, viewingHistory = true, errorMessage = err.message)
                        } else s
                    }
                }
        }
    }

    fun jumpToMessage(channelId: String, guildId: String?, messageId: String) {
        pendingJump = channelId to messageId
        // The open channel may be a thread, which the channel lists don't hold.
        val open = _state.value.selectedChannel?.takeIf { it.id == channelId }
        if (open != null) selectChannel(open) else jumpToChannelById(channelId, guildId)
    }

    private var newerJob: Job? = null

    fun loadNewerMessages() {
        val s = _state.value
        val channelId = s.selectedChannel?.id ?: return
        val newest = s.messages.lastOrNull()?.id ?: return
        if (!s.viewingHistory || newerJob?.isActive == true) return
        newerJob = viewModelScope.launch {
            RustCordBridge.listApi("/channels/$channelId/messages?after=$newest&limit=50")
                .onSuccess { arr ->
                    val newer = DiscordParsers.parseMessages(arr).sortedBy { it.id.toLongOrNull() ?: 0L }
                    newer.forEach { rememberUser(it.author) }
                    val cur = _state.value
                    // Ignore the answer if the user moved on while it loaded.
                    if (cur.selectedChannel?.id != channelId || cur.messages.lastOrNull()?.id != newest) return@onSuccess
                    val merged = cur.messages + newer
                    val atEnd = newer.size < 50
                    if (atEnd) {
                        messageCache[channelId] = merged
                        markRead(channelId, merged.lastOrNull()?.id)
                    }
                    _state.update { it.copy(messages = merged, viewingHistory = !atEnd) }
                }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.message) } }
        }
    }

    /** Marks this message and everything after it as unread, on all your devices. */
    fun markUnread(message: DiscordMessage) {
        val id = message.id.toLongOrNull() ?: return
        viewModelScope.launch {
            val body = org.json.JSONObject().put("manual", true).put("mention_count", 0)
            RustCordBridge.joinApi("POST", "/channels/${message.channelId}/messages/${id - 1}/ack", body)
                .onSuccess {
                    latestUnreadIds[message.channelId] = message.id
                    _state.update { it.copy(unreadChannelIds = it.unreadChannelIds + message.channelId) }
                    showToast("Marked unread")
                }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.message ?: "Could not mark unread") } }
        }
    }

    /** Tells Discord the channel is read, so other devices clear it too. */
    private fun markRead(channelId: String, messageId: String?) {
        if (messageId == null) return
        viewModelScope.launch { RustCordBridge.ackMessage(channelId, messageId) }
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

        olderMessagesJob?.cancel()
        _state.update { it.copy(isLoadingOlder = true) }
        olderMessagesJob = viewModelScope.launch {
            RustCordBridge.getMessages(ch.id, oldest)
                .onSuccess { older ->
                    _state.update { cur ->
                        if (cur.selectedChannel?.id == ch.id) {
                            val existingIds = cur.messages.mapTo(HashSet()) { it.id }
                            val merged = older.filter { it.id !in existingIds } + cur.messages
                            messageCache[ch.id] = merged
                            cur.copy(messages = merged, isLoadingOlder = false)
                        } else {
                            cur
                        }
                    }
                }
                .onFailure {
                    _state.update { cur ->
                        if (cur.selectedChannel?.id == ch.id) {
                            cur.copy(isLoadingOlder = false)
                        } else {
                            cur
                        }
                    }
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

    fun joinVoiceChannel(channel: DiscordChannel) {
        val gid = channel.guildId ?: return
        val cur = _state.value
        if (RencordRegistry.VOICE_CHAT_DOUBLE_CLICK in cur.enabledPlugins &&
            cur.activeVoiceChannel?.id != channel.id
        ) {
            val now = System.currentTimeMillis()
            if (cur.pendingVoiceTapChannelId != channel.id || now - cur.pendingVoiceTapAtMs > 3000L) {
                _state.update {
                    it.copy(
                        pendingVoiceTapChannelId = channel.id,
                        pendingVoiceTapAtMs = now
                    )
                }
                return
            }
            _state.update { it.copy(pendingVoiceTapChannelId = null, pendingVoiceTapAtMs = 0L) }
        }
        val guildName = cur.guilds.firstOrNull { it.id == gid }?.name
        val mute = if (cur.autoMuteOnVoiceJoin) true else cur.voiceSelfMute
        val deaf = cur.voiceSelfDeaf
        _state.update {
            it.copy(
                activeVoiceChannel = channel,
                activeVoiceGuildName = guildName,
                voiceSelfMute = mute,
                voicePttPressed = false,
                voicePingMs = -1,
                voiceTxPackets = 0L,
                voiceRxPackets = 0L,
                voiceStatus = VoiceStatus.CONNECTING,
                showVoiceSheet = true
            )
        }
        voiceAudioEngine.clearPerUserMixState()
        voiceAudioEngine.setMuteDeaf(mute, deaf)
        voiceAudioEngine.setOutputRoute(cur.voiceOutputRoute)
        voiceAudioEngine.setPushToTalk(cur.voicePushToTalk)
        VoiceForegroundService.startOrUpdate(getApplication(), channel.displayName, guildName, mute)
        RustCordBridge.joinVoice(gid, channel.id, mute, deaf)
    }

    fun attachCameraPreviewSurface(surface: Surface?) {
        videoStreamEngine.setPreviewSurface(surface)
    }

    fun setVoiceVideoQuality(preset: VideoQualityPreset) {
        _state.update { it.copy(voiceVideoQuality = preset) }
        if (_state.value.voiceCameraEnabled) {
            videoStreamEngine.startCamera(_state.value.voiceUseFrontCamera, preset)
        }
    }

    fun toggleVoiceCamera() {
        val cur = _state.value
        val ch = cur.activeVoiceChannel ?: return
        val next = !cur.voiceCameraEnabled
        if (next) {
            if (cur.voiceScreenShareEnabled) {
                stopScreenShare()
            }
            VoiceForegroundService.startOrUpdate(
                context = getApplication(),
                channelName = ch.displayName,
                guildName = cur.activeVoiceGuildName,
                muted = cur.voiceSelfMute,
                camera = true
            )
            val started = videoStreamEngine.startCamera(cur.voiceUseFrontCamera, cur.voiceVideoQuality)
            if (started) {
                RustCordBridge.setVoiceVideo(cur.voiceSelfMute, cur.voiceSelfDeaf, true)
                _state.update { it.copy(voiceCameraEnabled = true, voiceVideoTxFrames = 0L) }
            }
        } else {
            videoStreamEngine.stop()
            RustCordBridge.setVoiceVideo(cur.voiceSelfMute, cur.voiceSelfDeaf, false)
            VoiceForegroundService.startOrUpdate(
                context = getApplication(),
                channelName = ch.displayName,
                guildName = cur.activeVoiceGuildName,
                muted = cur.voiceSelfMute
            )
            _state.update { it.copy(voiceCameraEnabled = false, voiceVideoTxFrames = 0L) }
        }
    }

    fun flipVoiceCamera() {
        val cur = _state.value
        val nextFront = !cur.voiceUseFrontCamera
        _state.update { it.copy(voiceUseFrontCamera = nextFront) }
        if (cur.voiceCameraEnabled) {
            videoStreamEngine.startCamera(nextFront, cur.voiceVideoQuality)
        }
    }

    fun startScreenShare(resultCode: Int, resultData: Intent) {
        val cur = _state.value
        val ch = cur.activeVoiceChannel ?: return
        val gid = ch.guildId ?: return
        if (cur.voiceCameraEnabled) {
            RustCordBridge.setVoiceVideo(cur.voiceSelfMute, cur.voiceSelfDeaf, false)
        }
        // Android 14 requires foreground service type mediaProjection BEFORE getMediaProjection()
        VoiceForegroundService.startOrUpdate(
            context = getApplication(),
            channelName = ch.displayName,
            guildName = cur.activeVoiceGuildName,
            muted = cur.voiceSelfMute,
            mediaProjection = true
        )
        viewModelScope.launch {
            delay(180L)
            val started = videoStreamEngine.startScreenShare(resultCode, resultData, _state.value.voiceVideoQuality)
            if (started) {
                val uid = _state.value.currentUser?.id.orEmpty()
                val guessedKey = "guild:$gid:${ch.id}:$uid"
                RustCordBridge.startScreenShare(gid, ch.id)
                _state.update {
                    val autoStreamer = RencordRegistry.STREAMER_MODE_ON_STREAM in it.enabledPlugins
                    it.copy(
                        voiceCameraEnabled = false,
                        voiceScreenShareEnabled = true,
                        voiceActiveStreamKey = guessedKey,
                        voiceVideoTxFrames = 0L,
                        streamerMode = if (autoStreamer) true else it.streamerMode
                    )
                }
            }
        }
    }

    fun stopScreenShare() {
        val cur = _state.value
        val ch = cur.activeVoiceChannel
        val streamKey = cur.voiceActiveStreamKey
        videoStreamEngine.stop()
        if (!streamKey.isNullOrBlank()) {
            RustCordBridge.stopScreenShare(streamKey)
        }
        if (ch != null) {
            VoiceForegroundService.startOrUpdate(
                context = getApplication(),
                channelName = ch.displayName,
                guildName = cur.activeVoiceGuildName,
                muted = cur.voiceSelfMute
            )
        }
        _state.update {
            it.copy(
                voiceScreenShareEnabled = false,
                voiceActiveStreamKey = null,
                voiceVideoTxFrames = 0L,
                streamerMode = storage.isStreamerMode()
            )
        }
    }

    fun leaveVoiceChannel() {
        SoundboardPlayer.stopAll()
        val streamKey = _state.value.voiceActiveStreamKey
        if (!streamKey.isNullOrBlank()) {
            RustCordBridge.stopScreenShare(streamKey)
        }
        videoStreamEngine.stop()
        voiceAudioEngine.stop()
        VoiceForegroundService.stop(getApplication())
        RustCordBridge.leaveVoice()
        _state.update {
            it.copy(
                activeVoiceChannel = null,
                voiceConnectedAtMs = null,
                activeVoiceGuildName = null,
                voiceStatus = VoiceStatus.DISCONNECTED,
                voiceDaveE2ee = false,
                voicePttPressed = false,
                voicePingMs = -1,
                voiceTxPackets = 0L,
                voiceRxPackets = 0L,
                voiceCameraEnabled = false,
                voiceScreenShareEnabled = false,
                voiceActiveStreamKey = null,
                voiceVideoTxFrames = 0L,
                showVoiceSheet = false
            )
        }
    }

    fun toggleVoiceMute() {
        val nextMute = !_state.value.voiceSelfMute
        val deaf = if (!nextMute) false else _state.value.voiceSelfDeaf
        _state.update { it.copy(voiceSelfMute = nextMute, voiceSelfDeaf = deaf) }
        voiceAudioEngine.setMuteDeaf(nextMute, deaf)
        val ch = _state.value.activeVoiceChannel
        if (ch != null) {
            RustCordBridge.updateVoiceState(nextMute, deaf)
            VoiceForegroundService.startOrUpdate(
                context = getApplication(),
                channelName = ch.displayName,
                guildName = _state.value.activeVoiceGuildName,
                muted = nextMute,
                mediaProjection = _state.value.voiceScreenShareEnabled,
                camera = _state.value.voiceCameraEnabled
            )
        }
    }

    fun toggleVoiceDeaf() {
        val nextDeaf = !_state.value.voiceSelfDeaf
        val nextMute = if (nextDeaf) true else _state.value.voiceSelfMute
        _state.update { it.copy(voiceSelfMute = nextMute, voiceSelfDeaf = nextDeaf) }
        voiceAudioEngine.setMuteDeaf(nextMute, nextDeaf)
        val ch = _state.value.activeVoiceChannel
        if (ch != null) {
            RustCordBridge.updateVoiceState(nextMute, nextDeaf)
            VoiceForegroundService.startOrUpdate(
                context = getApplication(),
                channelName = ch.displayName,
                guildName = _state.value.activeVoiceGuildName,
                muted = nextMute,
                mediaProjection = _state.value.voiceScreenShareEnabled,
                camera = _state.value.voiceCameraEnabled
            )
        }
    }

    fun setVoiceOutputRoute(route: AudioOutputRoute) {
        val applied = voiceAudioEngine.setOutputRoute(route)
        if (applied) {
            _state.update { it.copy(voiceOutputRoute = route) }
        } else {
            val msg = if (route == AudioOutputRoute.BLUETOOTH) {
                "No Bluetooth audio device connected (or Bluetooth permission denied)."
            } else {
                "Could not switch audio output route."
            }
            _state.update { it.copy(errorMessage = msg) }
        }
    }

    fun setVoicePushToTalk(enabled: Boolean) {
        _state.update { it.copy(voicePushToTalk = enabled, voicePttPressed = false) }
        voiceAudioEngine.setPushToTalk(enabled)
    }

    fun setVoicePttPressed(pressed: Boolean) {
        if (!_state.value.voicePushToTalk) return
        _state.update { it.copy(voicePttPressed = pressed) }
        voiceAudioEngine.setPttActive(pressed)
    }

    fun setVoiceUserVolume(userId: String, gain: Float) {
        val clamped = gain.coerceIn(0f, 2f)
        _state.update { cur ->
            cur.copy(voiceUserVolumes = cur.voiceUserVolumes + (userId to clamped))
        }
        voiceAudioEngine.setUserVolume(userId, clamped)
    }

    fun toggleVoiceUserLocalMute(userId: String) {
        val currentlyMuted = userId in _state.value.voiceLocallyMutedUsers
        val nextMuted = !currentlyMuted
        _state.update { cur ->
            val nextSet = if (nextMuted) cur.voiceLocallyMutedUsers + userId else cur.voiceLocallyMutedUsers - userId
            cur.copy(voiceLocallyMutedUsers = nextSet)
        }
        voiceAudioEngine.setUserLocalMute(userId, nextMuted)
    }

    fun openVoiceSheet() {
        _state.update { it.copy(showVoiceSheet = true) }
    }

    fun closeVoiceSheet() {
        _state.update { it.copy(showVoiceSheet = false) }
    }

    fun openMembersSheet() {
        _state.update { it.copy(showMembersSheet = true) }
    }

    fun closeMembersSheet() {
        _state.update { it.copy(showMembersSheet = false) }
    }

    fun inspectUserId(userId: String, name: String) {
        inspectUser(userCache[userId] ?: DiscordUser(userId, name, null, null))
    }

    fun inspectUser(user: DiscordUser) {
        val gid = _state.value.channelGuildId
        _state.update {
            it.copy(
                inspectedUser = user,
                inspectedProfile = null,
                isLoadingProfile = true
            )
        }
        viewModelScope.launch {
            RustCordBridge.getUserProfile(user.id, gid)
                .onSuccess { profile ->
                    _state.update { cur ->
                        if (cur.inspectedUser?.id != user.id) {
                            cur
                        } else {
                            val nextRoles = if (gid != null && profile.guildRoleIds.isNotEmpty()) {
                                val existingMap = cur.memberRoleIds[gid].orEmpty()
                                cur.memberRoleIds + (gid to (existingMap + (user.id to profile.guildRoleIds)))
                            } else {
                                cur.memberRoleIds
                            }
                            cur.copy(
                                inspectedProfile = profile,
                                isLoadingProfile = false,
                                memberRoleIds = nextRoles
                            )
                        }
                    }
                }
                .onFailure {
                    _state.update { cur ->
                        if (cur.inspectedUser?.id == user.id) cur.copy(isLoadingProfile = false) else cur
                    }
                }
        }
    }

    fun closeUserProfile() {
        _state.update { it.copy(inspectedUser = null, inspectedProfile = null, isLoadingProfile = false) }
    }

    fun startDmWithUser(user: DiscordUser) {
        _state.update { it.copy(inspectedUser = null, inspectedProfile = null, isLoadingProfile = false) }
        viewModelScope.launch {
            RustCordBridge.openDm(user.id)
                .onSuccess { dm ->
                    _state.update { s ->
                        val updatedDms = if (s.dmChannels.any { it.id == dm.id }) s.dmChannels else listOf(dm) + s.dmChannels
                        s.copy(selectedGuildId = null, dmChannels = updatedDms)
                    }
                    selectChannel(dm)
                }
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = err.message ?: "Could not open DM") }
                }
        }
    }

    fun togglePinMessage(message: DiscordMessage) {
        viewModelScope.launch {
            RustCordBridge.togglePin(message.channelId, message.id, !message.pinned)
                .onSuccess {
                    messageCache[message.channelId]?.let { cached ->
                        messageCache[message.channelId] = cached.map {
                            if (it.id == message.id) it.copy(pinned = !message.pinned) else it
                        }
                    }
                    _state.update { cur ->
                        if (cur.selectedChannel?.id == message.channelId) {
                            cur.copy(
                                messages = cur.messages.map {
                                    if (it.id == message.id) it.copy(pinned = !message.pinned) else it
                                }
                            )
                        } else {
                            cur
                        }
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = err.message ?: "Failed to update pin") }
                }
        }
    }

    fun openSearchSheet() {
        _state.update { it.copy(showSearchSheet = true, searchResults = emptyList(), isSearching = false, searchError = null) }
    }

    fun closeSearchSheet() {
        _state.update { it.copy(showSearchSheet = false) }
    }

    fun searchMessages(query: String) {
        val gid = _state.value.channelGuildId ?: return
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
        val defaultPing = RencordRegistry.NO_REPLY_MENTION !in _state.value.enabledPlugins
        _state.update { it.copy(replyingTo = message, replyPing = defaultPing, editingMessage = null) }
    }

    fun toggleReplyPing() {
        _state.update { it.copy(replyPing = !it.replyPing) }
    }

    fun startEdit(message: DiscordMessage) {
        _state.update { it.copy(editingMessage = message, replyingTo = null) }
    }

    fun cancelComposerMode() {
        _state.update { it.copy(replyingTo = null, editingMessage = null) }
    }

    /** Fetch channels for servers with unreads that haven't been opened yet, one at a time. */
    private fun loadUnreadGuilds() {
        if (unreadGuildJob?.isActive == true) return
        unreadGuildJob = viewModelScope.launch {
            val tried = mutableSetOf<String>()
            while (true) {
                val gid = unreadGuildIds.firstOrNull {
                    it !in tried && it !in _state.value.guildChannels
                } ?: break
                tried += gid
                RustCordBridge.getGuildChannels(gid).onSuccess { fetched ->
                    _state.update { s -> s.copy(guildChannels = s.guildChannels + (gid to fetched)) }
                }
                delay(300)
            }
        }
    }

    fun openInboxSheet() {
        _state.update { it.copy(showInboxSheet = true) }
        loadUnreadGuilds()
    }

    fun closeInboxSheet() {
        _state.update { it.copy(showInboxSheet = false) }
    }

    fun markAllChannelsRead() {
        // Ack the newest message we know of per channel, so other devices clear too.
        val cur = _state.value
        val newest = mutableMapOf<String, String>()
        fun consider(channelId: String, messageId: String) {
            val known = newest[channelId]?.toLongOrNull() ?: 0L
            if ((messageId.toLongOrNull() ?: 0L) > known) newest[channelId] = messageId
        }
        cur.mentionsInbox.forEach { consider(it.channelId, it.messageId) }
        cur.unreadChannelIds.forEach { cid -> latestUnreadIds[cid]?.let { consider(cid, it) } }
        latestUnreadIds.clear()
        _state.update { it.copy(unreadChannelIds = emptySet(), mentionsInbox = emptyList()) }
        viewModelScope.launch {
            for ((channelId, messageId) in newest) {
                RustCordBridge.ackMessage(channelId, messageId)
                delay(250)
            }
        }
    }

    fun toggleBookmark(message: DiscordMessage) {
        val cur = _state.value
        val exists = cur.bookmarkedMessages.any { it.messageId == message.id }
        val next = if (exists) {
            cur.bookmarkedMessages.filterNot { it.messageId == message.id }
        } else {
            val chName = cur.selectedChannel?.displayName
                ?: cur.dmChannels.firstOrNull { it.id == message.channelId }?.displayName
                ?: cur.guildChannels.values.flatten().firstOrNull { it.id == message.channelId }?.displayName
                ?: "channel"
            val item = BookmarkedMessage(
                messageId = message.id,
                channelId = message.channelId,
                channelName = chName,
                guildId = cur.selectedChannel?.guildId,
                authorName = message.author.displayName,
                authorAvatarUrl = message.author.avatarUrl,
                content = message.content.ifBlank { "[Attachment]" },
                timestamp = message.timestamp
            )
            listOf(item) + cur.bookmarkedMessages
        }
        storage.saveBookmarks(next)
        _state.update { it.copy(bookmarkedMessages = next) }
    }

    fun removeBookmark(messageId: String) {
        val next = _state.value.bookmarkedMessages.filterNot { it.messageId == messageId }
        storage.saveBookmarks(next)
        _state.update { it.copy(bookmarkedMessages = next) }
    }

    fun setReminder(message: DiscordMessage, remindAtMs: Long) {
        val cur = _state.value
        val channel = cur.selectedChannel?.takeIf { it.id == message.channelId }
            ?: cur.dmChannels.firstOrNull { it.id == message.channelId }
            ?: cur.guildChannels.values.flatten().firstOrNull { it.id == message.channelId }
        val next = Reminders.add(
            getApplication(),
            MessageReminder(
                messageId = message.id,
                channelId = message.channelId,
                guildId = channel?.guildId,
                channelName = channel?.displayName ?: "channel",
                authorName = message.author.displayName,
                content = message.content.ifBlank { "[Attachment]" }.take(300),
                remindAtMs = remindAtMs
            )
        )
        _state.update { it.copy(reminders = next) }
    }

    fun removeReminder(messageId: String) {
        val next = Reminders.remove(getApplication(), messageId)
        _state.update { it.copy(reminders = next) }
    }

    fun recordEmojiUsed(emoji: String) {
        val next = (listOf(emoji) + _state.value.recentEmojis.filterNot { it == emoji }).take(18)
        storage.saveRecentEmojis(next)
        _state.update { it.copy(recentEmojis = next) }
    }

    fun jumpToChannelById(channelId: String, guildId: String? = null, fallbackToFirstText: Boolean = false) {
        val cur = _state.value
        val dm = cur.dmChannels.firstOrNull { it.id == channelId }
        if (dm != null) {
            _state.update { it.copy(selectedGuildId = null, showInboxSheet = false) }
            selectChannel(dm)
            return
        }
        for ((gid, channels) in cur.guildChannels) {
            val found = channels.firstOrNull { it.id == channelId }
            if (found != null) {
                _state.update { it.copy(selectedGuildId = gid, showInboxSheet = false) }
                selectChannel(found)
                return
            }
        }
        _state.update { it.copy(showInboxSheet = false) }
        if (!guildId.isNullOrBlank()) {
            _state.update { it.copy(selectedGuildId = guildId, loadingGuildId = guildId) }
            viewModelScope.launch {
                RustCordBridge.getGuildChannels(guildId)
                    .onSuccess { fetched ->
                        _state.update { s ->
                            s.copy(
                                guildChannels = s.guildChannels + (guildId to fetched),
                                loadingGuildId = if (s.loadingGuildId == guildId) null else s.loadingGuildId
                            )
                        }
                        val exact = fetched.firstOrNull { it.id == channelId }
                        if (exact != null) {
                            selectChannel(exact)
                        } else if (fallbackToFirstText) {
                            fetched.firstOrNull { it.isTextLike }?.let { selectChannel(it) }
                        } else {
                            _state.update { it.copy(errorMessage = "Channel is no longer available or you lack access.") }
                        }
                    }
                    .onFailure { err ->
                        _state.update { s ->
                            s.copy(
                                loadingGuildId = if (s.loadingGuildId == guildId) null else s.loadingGuildId,
                                errorMessage = err.message ?: "Failed to load server channels."
                            )
                        }
                    }
            }
        } else {
            val unloadedGuilds = cur.guilds.filter { !cur.guildChannels.containsKey(it.id) }
            if (unloadedGuilds.isNotEmpty()) {
                viewModelScope.launch {
                    for (g in unloadedGuilds) {
                        val fetched = RustCordBridge.getGuildChannels(g.id).getOrNull() ?: continue
                        _state.update { s ->
                            s.copy(guildChannels = s.guildChannels + (g.id to fetched))
                        }
                        val exact = fetched.firstOrNull { it.id == channelId }
                        if (exact != null) {
                            _state.update { it.copy(selectedGuildId = g.id) }
                            selectChannel(exact)
                            return@launch
                        }
                    }
                    if (!fallbackToFirstText) {
                        _state.update { it.copy(errorMessage = "Could not locate that channel.") }
                    }
                }
            } else if (!fallbackToFirstText) {
                _state.update { it.copy(errorMessage = "Could not locate that channel.") }
            }
        }
    }

    fun openQuickSwitcher() {
        _state.update { it.copy(showQuickSwitcher = true) }
    }

    fun closeQuickSwitcher() {
        _state.update { it.copy(showQuickSwitcher = false) }
    }

    fun openFriendsSheet() {
        _state.update { it.copy(showFriendsSheet = true, friendStatusBanner = null) }
        refreshRelationships()
    }

    fun closeFriendsSheet() {
        _state.update { it.copy(showFriendsSheet = false, friendStatusBanner = null) }
    }

    fun refreshRelationships() {
        _state.update { it.copy(isLoadingRelationships = true) }
        viewModelScope.launch {
            RustCordBridge.getRelationships()
                .onSuccess { list ->
                    _state.update { it.copy(relationships = list, isLoadingRelationships = false) }
                }
                .onFailure { err ->
                    _state.update { it.copy(isLoadingRelationships = false, friendStatusBanner = err.message ?: "Failed to load friends") }
                }
        }
    }

    fun sendFriendRequest(username: String) {
        val clean = username.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            RustCordBridge.sendFriendRequest(clean)
                .onSuccess {
                    _state.update { it.copy(friendStatusBanner = "Friend request sent to $clean") }
                    refreshRelationships()
                }
                .onFailure { err ->
                    _state.update { it.copy(friendStatusBanner = err.message ?: "Could not send friend request") }
                }
        }
    }

    fun acceptFriendRequest(userId: String) {
        viewModelScope.launch {
            RustCordBridge.manageRelationship(userId, "accept")
                .onSuccess {
                    _state.update { it.copy(friendStatusBanner = "Friend request accepted") }
                    refreshRelationships()
                }
                .onFailure { err ->
                    _state.update { it.copy(friendStatusBanner = err.message ?: "Failed to accept request") }
                }
        }
    }

    fun removeRelationship(userId: String) {
        viewModelScope.launch {
            RustCordBridge.manageRelationship(userId, "remove")
                .onSuccess {
                    _state.update { s ->
                        s.copy(
                            relationships = s.relationships.filterNot { it.id == userId || it.user.id == userId },
                            friendStatusBanner = "Updated"
                        )
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(friendStatusBanner = err.message ?: "Failed to update relationship") }
                }
        }
    }

    fun blockUser(userId: String) {
        viewModelScope.launch {
            RustCordBridge.manageRelationship(userId, "block")
                .onSuccess {
                    _state.update { it.copy(friendStatusBanner = "User blocked") }
                    refreshRelationships()
                }
                .onFailure { err ->
                    _state.update { it.copy(friendStatusBanner = err.message ?: "Failed to block user") }
                }
        }
    }

    fun toggleFavoriteChannel(channel: DiscordChannel) {
        val cur = _state.value
        val exists = cur.favoriteChannels.any { it.channelId == channel.id }
        val next = if (exists) {
            cur.favoriteChannels.filterNot { it.channelId == channel.id }
        } else {
            val isDm = channel.type == 1 || channel.type == 3
            val gid = if (isDm) null else (channel.guildId ?: cur.selectedGuildId)
            val entry = FavoriteChannel(
                channelId = channel.id,
                guildId = gid,
                name = channel.displayName,
                isDm = isDm,
                isVoice = channel.isVoice,
                isForum = channel.isForum
            )
            (listOf(entry) + cur.favoriteChannels).take(50)
        }
        storage.saveFavoriteChannels(next, _state.value.currentUser?.id)
        _state.update { it.copy(favoriteChannels = next) }
    }

    fun removeFavoriteChannel(channelId: String) {
        val next = _state.value.favoriteChannels.filterNot { it.channelId == channelId }
        storage.saveFavoriteChannels(next, _state.value.currentUser?.id)
        _state.update { it.copy(favoriteChannels = next) }
    }

    fun openAccountSwitcher() {
        _state.update { it.copy(showAccountSwitcher = true, savedAccounts = storage.loadSavedAccounts()) }
    }

    fun closeAccountSwitcher() {
        _state.update { it.copy(showAccountSwitcher = false) }
    }

    fun switchAccount(account: SavedAccount) {
        if (account.userId == _state.value.currentUser?.id) {
            _state.update { it.copy(showAccountSwitcher = false) }
            return
        }
        val prevToken = storage.loadToken()
        _state.update { it.copy(showAccountSwitcher = false) }
        login(account.token, fallbackToken = prevToken, fallbackLabel = account.displayName)
    }

    fun removeSavedAccount(userId: String) {
        val updated = storage.removeSavedAccount(userId)
        _state.update { it.copy(savedAccounts = updated) }
    }

    fun setRememberLastChannel(enabled: Boolean) {
        storage.setRememberLastChannel(enabled)
        _state.update { it.copy(rememberLastChannel = enabled) }
    }

    fun openThreadsSheet(parentChannel: DiscordChannel) {
        val gid = parentChannel.guildId ?: _state.value.selectedGuildId ?: ""
        _state.update {
            it.copy(
                showThreadsSheet = true,
                threadsParentChannel = parentChannel,
                activeThreads = emptyList(),
                isLoadingThreads = true
            )
        }
        viewModelScope.launch {
            RustCordBridge.getThreads(gid, parentChannel.id)
                .onSuccess { threads ->
                    _state.update { it.copy(activeThreads = threads, isLoadingThreads = false) }
                }
                .onFailure { err ->
                    _state.update { it.copy(isLoadingThreads = false, errorMessage = err.message ?: "Failed to load threads") }
                }
        }
    }

    fun closeThreadsSheet() {
        _state.update { it.copy(showThreadsSheet = false) }
    }

    fun createThread(
        parentChannel: DiscordChannel,
        name: String,
        messageId: String = "",
        initialContent: String = ""
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        viewModelScope.launch {
            RustCordBridge.createThread(parentChannel.id, cleanName, messageId, initialContent)
                .onSuccess { thread ->
                    _state.update { s ->
                        s.copy(
                            activeThreads = listOf(thread) + s.activeThreads.filterNot { it.id == thread.id },
                            showThreadsSheet = false
                        )
                    }
                    selectChannel(thread)
                }
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = err.message ?: "Could not create thread") }
                }
        }
    }

    fun votePoll(message: DiscordMessage, answerId: Int, currentlyVoted: Boolean) {
        val poll = message.poll ?: return
        if (poll.isFinalized) return
        val add = !currentlyVoted
        val nextSelectedIds = buildList {
            poll.answers.forEach { a ->
                when {
                    a.id == answerId -> if (add) add(a.id)
                    a.meVoted && (!add || poll.allowMultiselect) -> add(a.id)
                }
            }
        }
        fun updatePollInList(list: List<DiscordMessage>): List<DiscordMessage> = list.map { m ->
            if (m.id != message.id || m.poll == null) return@map m
            val nextAnswers = m.poll.answers.map { a ->
                when {
                    a.id == answerId -> a.copy(
                        count = if (add) a.count + 1 else (a.count - 1).coerceAtLeast(0),
                        meVoted = add
                    )
                    add && !m.poll.allowMultiselect && a.meVoted -> a.copy(
                        count = (a.count - 1).coerceAtLeast(0),
                        meVoted = false
                    )
                    else -> a
                }
            }
            m.copy(poll = m.poll.copy(answers = nextAnswers))
        }
        _state.update { cur ->
            val updated = updatePollInList(cur.messages)
            messageCache[message.channelId] = updated
            cur.copy(messages = updated)
        }
        viewModelScope.launch {
            RustCordBridge.votePoll(message.channelId, message.id, nextSelectedIds)
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = err.message ?: "Failed to submit poll vote") }
                    refetchChannelSilently(message.channelId)
                }
        }
    }

    fun openForwardSheet(message: DiscordMessage) {
        _state.update { it.copy(forwardingMessage = message) }
    }

    fun closeForwardSheet() {
        _state.update { it.copy(forwardingMessage = null) }
    }

    fun forwardMessageTo(targetChannelId: String) {
        val msg = _state.value.forwardingMessage ?: return
        _state.update { it.copy(forwardingMessage = null) }
        viewModelScope.launch {
            RustCordBridge.forwardMessage(targetChannelId, msg.channelId, msg.id)
                .onSuccess {
                    if (targetChannelId == _state.value.selectedChannel?.id) {
                        refetchChannelSilently(targetChannelId)
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = err.message ?: "Failed to forward message") }
                }
        }
    }

    fun onComposerTextChanged(text: String) {
        val s = _state.value
        if (!s.sendTypingIndicator) return
        val ch = s.selectedChannel ?: return
        val now = System.currentTimeMillis()
        if (text.isNotBlank() && now - lastTypingSentMs > 7_000L) {
            lastTypingSentMs = now
            viewModelScope.launch { RustCordBridge.triggerTyping(ch.id) }
        }
    }

    /** True if `text` names a bot command of this server, which is then run instead of sent. */
    private fun runBotCommand(text: String, onSent: (String) -> Unit): Boolean {
        val s = _state.value
        val ch = s.selectedChannel ?: return false
        if (!text.startsWith("/")) return false
        val name = text.drop(1).substringBefore(' ')
        val cmd = s.guildSlashCommands[s.channelGuildId]?.firstOrNull { it.name == name } ?: return false
        viewModelScope.launch {
            RustCordBridge.runCommand(ch.id, cmd.id, text.drop(1).substringAfter(' ', ""))
                .onSuccess { onSent(ch.id) }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.message) } }
        }
        return true
    }

    fun sendMessage(text: String, onSent: (String) -> Unit = {}) {
        if (_state.value.editingMessage == null && runBotCommand(text.trim(), onSent)) return
        val s = _state.value
        val ch = s.selectedChannel ?: return
        var processed = text.trim()
        if (processed.isEmpty() || s.isSending) return
        if (RencordRegistry.TEXT_REPLACE in s.enabledPlugins && s.editingMessage == null) {
            processed = MessageTransforms.textReplace(processed, MessageTransforms.parseRules(s.textReplaceRules)).trim()
            if (processed.isEmpty()) return
        }
        if (RencordRegistry.SEND_TIMESTAMPS in s.enabledPlugins && s.editingMessage == null) {
            processed = MessageTransforms.sendTimestamps(processed)
        }
        if (RencordRegistry.UNINDENT in s.enabledPlugins) {
            processed = RencordEngine.unindentCodeBlocks(processed)
        }
        if (RencordRegistry.CLEAR_URLS in s.enabledPlugins) {
            processed = RencordEngine.cleanUrlsInText(processed)
        }
        val editing = s.editingMessage
        if (editing == null && s.silentNextMessage && !processed.startsWith("@silent ")) {
            processed = "@silent $processed"
        }

        val targetChannelId = ch.id
        val replying = s.replyingTo

        if (_state.value.viewingHistory) refreshChannel()
        _state.update { it.copy(isSending = true, silentNextMessage = false) }
        viewModelScope.launch {
            val result = if (editing != null) {
                RustCordBridge.editMessage(targetChannelId, editing.id, processed)
            } else {
                RustCordBridge.sendMessage(targetChannelId, processed, replying?.id.orEmpty(), s.replyPing)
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
                    val isOffline = err.message?.let {
                        it.contains("dns", true) || it.contains("connect", true) || it.contains("timeout", true) || it.contains("network", true)
                    } == true
                    if (isOffline && editing == null && processed.isNotBlank()) {
                        val qItem = QueuedOutboxMessage(
                            id = "out_${System.currentTimeMillis()}",
                            channelId = targetChannelId,
                            channelName = ch.displayName,
                            content = processed,
                            createdAtMs = System.currentTimeMillis(),
                            replyToId = replying?.id,
                            replyPing = s.replyPing
                        )
                        var updatedOutbox: List<QueuedOutboxMessage> = emptyList()
                        _state.update { cur ->
                            updatedOutbox = cur.queuedOutboxMessages + qItem
                            cur.copy(
                                isSending = false,
                                replyingTo = if (cur.selectedChannel?.id == targetChannelId) null else cur.replyingTo,
                                queuedOutboxMessages = updatedOutbox
                            )
                        }
                        storage.saveOutboxMessages(_state.value.currentUser?.id, updatedOutbox)
                        showToast("Offline — queued message in outbox")
                    } else {
                        _state.update { it.copy(isSending = false, errorMessage = err.message) }
                    }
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
        if (s.editingMessage != null) {
            _state.update { it.copy(errorMessage = "Finish or cancel editing before sending an attachment.") }
            return
        }
        if (bytes.isEmpty() || s.isSending) return

        val targetChannelId = ch.id
        val replyToId = s.replyingTo?.id.orEmpty()

        val finalFilename = if (RencordRegistry.ANONYMISE_FILE_NAMES in s.enabledPlugins) {
            RencordEngine.anonymizeFilename(filename)
        } else {
            filename
        }
        val finalCaption = if (RencordRegistry.CLEAR_URLS in s.enabledPlugins) {
            RencordEngine.cleanUrlsInText(caption)
        } else {
            caption
        }

        if (_state.value.viewingHistory) refreshChannel()
        _state.update { it.copy(isSending = true) }
        viewModelScope.launch {
            RustCordBridge.sendAttachment(targetChannelId, finalCaption, finalFilename, bytes, mimeType, replyToId, s.replyPing)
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
                    messageCache[message.channelId]?.let { cached ->
                        messageCache[message.channelId] = cached.filterNot { it.id == message.id }
                    }
                    _state.update { cur ->
                        if (cur.selectedChannel?.id == message.channelId) {
                            cur.copy(messages = cur.messages.filterNot { it.id == message.id })
                        } else {
                            cur
                        }
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun toggleReaction(message: DiscordMessage, emojiApiKey: String, currentlyMine: Boolean) {
        viewModelScope.launch {
            val key = emojiApiKey.replace(Regex("^<a?:(\\w+:\\d+)>$"), "$1")
            val mine = currentlyMine || message.reactions.any { it.apiKey == key && it.me }
            RustCordBridge.toggleReaction(message.channelId, message.id, key, !mine)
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

    fun setAccentColor(accent: String) {
        storage.setAccentColor(accent)
        _state.update { it.copy(accentColor = accent) }
    }

    fun setMessageDensity(density: String) {
        storage.setMessageDensity(density)
        _state.update { it.copy(messageDensity = density) }
    }

    fun setAvatarShape(shape: String) {
        storage.setAvatarShape(shape)
        _state.update { it.copy(avatarShape = shape) }
    }

    fun setUse24HourTime(enabled: Boolean) {
        storage.setUse24HourTime(enabled)
        _state.update { it.copy(use24HourTime = enabled) }
    }

    fun setHighlightMentions(enabled: Boolean) {
        storage.setHighlightMentions(enabled)
        _state.update { it.copy(highlightMentions = enabled) }
    }

    fun setShowEmbeds(enabled: Boolean) {
        storage.setShowEmbeds(enabled)
        _state.update { it.copy(showEmbeds = enabled) }
    }

    fun setShowTypingIndicators(enabled: Boolean) {
        storage.setShowTypingIndicators(enabled)
        _state.update { it.copy(showTypingIndicators = enabled) }
    }

    fun setSendTypingIndicator(enabled: Boolean) {
        storage.setSendTypingIndicator(enabled)
        _state.update { it.copy(sendTypingIndicator = enabled) }
    }

    fun setConfirmBeforeDelete(enabled: Boolean) {
        storage.setConfirmBeforeDelete(enabled)
        _state.update { it.copy(confirmBeforeDelete = enabled) }
    }

    fun setDeveloperMode(enabled: Boolean) {
        storage.setDeveloperMode(enabled)
        _state.update { it.copy(developerMode = enabled) }
    }

    fun setVoiceVadThreshold(value: Float) {
        val clamped = value.coerceIn(80f, 800f)
        storage.setVoiceVadThreshold(clamped)
        voiceAudioEngine.setAudioTuning(clamped, _state.value.voiceBitrateKbps)
        _state.update { it.copy(voiceVadThreshold = clamped) }
    }

    fun setVoiceBitrateKbps(kbps: Int) {
        val clamped = kbps.coerceIn(32, 96)
        storage.setVoiceBitrateKbps(clamped)
        voiceAudioEngine.setAudioTuning(_state.value.voiceVadThreshold, clamped)
        _state.update { it.copy(voiceBitrateKbps = clamped) }
    }

    fun setAutoMuteOnVoiceJoin(enabled: Boolean) {
        storage.setAutoMuteOnVoiceJoin(enabled)
        _state.update { it.copy(autoMuteOnVoiceJoin = enabled) }
    }

    fun sendVoiceMessage(
        oggBytes: ByteArray,
        durationSecs: Float,
        waveformBase64: String,
        onDone: (String) -> Unit = {}
    ) {
        val ch = _state.value.selectedChannel ?: return
        val replyId = _state.value.replyingTo?.id
        val replyPing = _state.value.replyPing
        _state.update { it.copy(isSending = true, replyingTo = null) }
        viewModelScope.launch {
            RustCordBridge.sendVoiceMessage(ch.id, oggBytes, durationSecs, waveformBase64, replyId, replyPing)
                .onSuccess { msg ->
                    _state.update { cur ->
                        val nextMsgs = if (cur.selectedChannel?.id == ch.id && cur.messages.none { it.id == msg.id }) {
                            cur.messages + msg
                        } else {
                            cur.messages
                        }
                        cur.copy(isSending = false, messages = nextMsgs)
                    }
                    onDone(ch.id)
                }
                .onFailure { err ->
                    _state.update {
                        it.copy(
                            isSending = false,
                            errorMessage = err.message ?: "Failed to send voice message"
                        )
                    }
                }
        }
    }

    fun executeSlashCommand(rawInput: String, onHandled: (String) -> Unit): Boolean {
        val trimmed = rawInput.trim()
        if (!trimmed.startsWith("/")) return false
        val ch = _state.value.selectedChannel ?: return false
        val parts = trimmed.split(Regex("\\s+"), limit = 2)
        val cmd = parts[0].lowercase()
        val arg = parts.getOrNull(1)?.trim().orEmpty()

        return when (cmd) {
            "/shrug" -> {
                val msg = if (arg.isNotEmpty()) "$arg ¯\\_(ツ)_/¯" else "¯\\_(ツ)_/¯"
                sendMessage(msg, onHandled)
                true
            }
            "/tableflip" -> {
                val msg = if (arg.isNotEmpty()) "$arg (╯°□°)╯︵ ┻━┻" else "(╯°□°)╯︵ ┻━┻"
                sendMessage(msg, onHandled)
                true
            }
            "/unflip" -> {
                val msg = if (arg.isNotEmpty()) "$arg ┬─┬ノ( º _ ºノ)" else "┬─┬ノ( º _ ºノ)"
                sendMessage(msg, onHandled)
                true
            }
            "/me" -> {
                if (arg.isBlank()) {
                    reportError("Usage: /me <action>")
                } else {
                    sendMessage("_${arg}_", onHandled)
                }
                true
            }
            "/spoiler" -> {
                if (arg.isBlank()) {
                    reportError("Usage: /spoiler <text>")
                } else {
                    sendMessage("||$arg||", onHandled)
                }
                true
            }
            "/status" -> {
                val sParts = arg.split(Regex("\\s+"), limit = 2)
                val statusKey = sParts.getOrNull(0)?.lowercase().orEmpty()
                val customText = sParts.getOrNull(1).orEmpty()
                if (statusKey in listOf("online", "idle", "dnd", "invisible")) {
                    setPresence(statusKey, customText)
                    onHandled(ch.id)
                } else {
                    reportError("Usage: /status <online|idle|dnd|invisible> [message]")
                }
                true
            }
            "/thread" -> {
                if (arg.isBlank()) {
                    reportError("Usage: /thread <thread name>")
                } else {
                    createThread(ch, arg)
                    onHandled(ch.id)
                }
                true
            }
            "/search" -> {
                openSearchSheet()
                if (arg.isNotBlank()) searchMessages(arg)
                onHandled(ch.id)
                true
            }
            "/clear" -> {
                clearCache()
                onHandled(ch.id)
                true
            }
            else -> false
        }
    }

    fun setStreamerMode(enabled: Boolean) {
        storage.setStreamerMode(enabled)
        _state.update { it.copy(streamerMode = enabled) }
    }

    fun setGradientThemeId(id: Int) {
        storage.setGradientThemeId(id)
        _state.update { it.copy(gradientThemeId = id) }
    }

    fun setUiTheme(theme: String) {
        storage.setUiTheme(theme)
        _state.update { it.copy(uiTheme = theme) }
    }

    fun setSaturation(value: Float) {
        val clamped = value.coerceIn(0.0f, 1.0f)
        storage.setSaturation(clamped)
        _state.update { it.copy(saturation = clamped) }
    }

    fun setHighContrast(enabled: Boolean) {
        storage.setHighContrast(enabled)
        _state.update { it.copy(highContrast = enabled) }
    }

    fun setReducedMotion(enabled: Boolean) {
        storage.setReducedMotion(enabled)
        _state.update { it.copy(reducedMotion = enabled) }
    }

    fun setRoleColorMode(mode: String) {
        storage.setRoleColorMode(mode)
        _state.update { it.copy(roleColorMode = mode) }
    }

    fun toggleRencordPlugin(pluginId: String, enabled: Boolean) {
        val next = _state.value.enabledPlugins.toMutableSet()
        if (enabled) next.add(pluginId) else next.remove(pluginId)
        storage.setEnabledRencordPlugins(next)
        _state.update { it.copy(enabledPlugins = next) }
        if (pluginId == RencordRegistry.SILENT_TYPING && enabled) {
            setSendTypingIndicator(false)
        }
    }

    fun setTextReplaceRules(raw: String) {
        storage.setTextReplaceRules(raw)
        _state.update { it.copy(textReplaceRules = raw) }
    }

    fun isPluginEnabled(pluginId: String): Boolean = pluginId in _state.value.enabledPlugins

    fun toggleSilentNextMessage() {
        _state.update { it.copy(silentNextMessage = !it.silentNextMessage) }
    }

    fun dismissToastBanner() {
        _state.update { it.copy(toastBanner = null) }
    }

    fun showToast(msg: String) {
        _state.update { it.copy(toastBanner = msg) }
    }

    fun openServerInfoSheet() {
        _state.update { it.copy(showServerInfoSheet = true, lastCreatedInviteUrl = null) }
    }

    fun closeServerInfoSheet() {
        _state.update { it.copy(showServerInfoSheet = false) }
    }

    fun openJoinServerDialog() {
        _state.update { it.copy(showJoinServerDialog = true) }
    }

    fun closeJoinServerDialog() {
        _state.update { it.copy(showJoinServerDialog = false) }
    }

    fun openGifPicker() {
        _state.update { it.copy(showGifPickerSheet = true) }
        if (_state.value.gifSearchResults.isEmpty()) {
            searchGifs("")
        }
    }

    fun closeGifPicker() {
        _state.update { it.copy(showGifPickerSheet = false) }
    }

    fun searchGifs(query: String) {
        _state.update { it.copy(isSearchingGifs = true) }
        viewModelScope.launch {
            RustCordBridge.searchGifs(query)
                .onSuccess { list ->
                    _state.update { it.copy(gifSearchResults = list, isSearchingGifs = false) }
                }
                .onFailure { err ->
                    _state.update { it.copy(isSearchingGifs = false, errorMessage = err.message) }
                }
        }
    }

    fun toggleFavoriteGif(gif: GifSearchResult) {
        val cur = _state.value.favoriteGifs
        val next = if (cur.any { it.url == gif.url }) {
            cur.filterNot { it.url == gif.url }
        } else {
            listOf(gif) + cur
        }
        storage.saveFavoriteGifs(next)
        _state.update { it.copy(favoriteGifs = next) }
    }

    fun fetchInvitePreview(code: String) {
        val clean = code.trim()
        if (clean.isBlank() || clean in _state.value.inviteCache) return
        viewModelScope.launch {
            RustCordBridge.getInvite(clean).onSuccess { info ->
                _state.update { it.copy(inviteCache = it.inviteCache + (clean to info) + (info.code to info)) }
            }
        }
    }

    fun acceptInvite(code: String, onJoined: () -> Unit = {}) {
        val clean = code.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            RustCordBridge.acceptInvite(clean)
                .onSuccess { info ->
                    _state.update {
                        it.copy(
                            showJoinServerDialog = false,
                            inviteCache = it.inviteCache + (clean to info) + (info.code to info)
                        )
                    }
                    showToast("Joined ${info.guildName}!")
                    reloadGuilds()
                    app.rustcord.android.ui.ServerFlows.setupGuildId = info.guildId
                    onJoined()
                }
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = "Could not join invite: ${err.message}") }
                }
        }
    }

    fun createServer(name: String, captcha: String = "") {
        if (name.trim().length < 2) return
        viewModelScope.launch {
            RustCordBridge.createGuild(name.trim(), captcha)
                .onSuccess {
                    _state.update { it.copy(showJoinServerDialog = false) }
                    showToast("Server created.")
                    reloadGuilds()
                }
                .onFailure { err ->
                    val challenge = CaptchaChallenge.fromError(err.message.orEmpty())
                    if (challenge != null) {
                        _state.update { it.copy(showJoinServerDialog = false) }
                        CaptchaGate.show(challenge) { answer -> createServer(name, answer) }
                    } else {
                        _state.update { it.copy(errorMessage = "Could not create server: ${err.message}") }
                    }
                }
        }
    }

    fun removeMention(messageId: String) {
        viewModelScope.launch {
            RustCordBridge.deleteMention(messageId)
                .onSuccess {
                    _state.update { cur ->
                        cur.copy(mentionsInbox = cur.mentionsInbox.filterNot { it.messageId == messageId })
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = "Could not remove mention: ${err.message}") }
                }
        }
    }

    fun leaveGroup(channelId: String, silent: Boolean) {
        viewModelScope.launch {
            RustCordBridge.leaveGroup(channelId, silent)
                .onSuccess {
                    val wasOpen = _state.value.selectedChannel?.id == channelId
                    _state.update { cur ->
                        cur.copy(
                            dmChannels = cur.dmChannels.filterNot { it.id == channelId },
                            selectedChannel = if (wasOpen) null else cur.selectedChannel
                        )
                    }
                    if (wasOpen) _state.value.dmChannels.firstOrNull()?.let { selectChannel(it) }
                    showToast("Left group.")
                }
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = "Could not leave group: ${err.message}") }
                }
        }
    }

    fun createChannelInvite(channelId: String, maxAge: Int = 86400, maxUses: Int = 0) {
        viewModelScope.launch {
            RustCordBridge.createInvite(channelId, maxAge, maxUses)
                .onSuccess { url ->
                    _state.update { it.copy(lastCreatedInviteUrl = url) }
                    showToast("Invite created: $url")
                }
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = "Invite failed: ${err.message}") }
                }
        }
    }

    fun createGuildChannel(guildId: String, name: String, channelType: Int) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            RustCordBridge.createChannel(guildId, trimmed, channelType)
                .onSuccess { ch ->
                    _state.update { cur ->
                        val existing = cur.guildChannels[guildId].orEmpty()
                        val updated = if (existing.any { it.id == ch.id }) existing else existing + ch
                        cur.copy(guildChannels = cur.guildChannels + (guildId to updated))
                    }
                    showToast("Created #${ch.displayName}")
                }
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = "Create channel failed: ${err.message}") }
                }
        }
    }

    fun leaveGuild(guildId: String) {
        selfLeftGuilds += guildId
        viewModelScope.launch {
            RustCordBridge.leaveGuild(guildId)
                .onSuccess {
                    _state.update { cur ->
                        val remaining = cur.guilds.filterNot { it.id == guildId }
                        val wasSelected = cur.selectedGuildId == guildId
                        cur.copy(
                            guilds = remaining,
                            showServerInfoSheet = false,
                            selectedGuildId = if (wasSelected) null else cur.selectedGuildId,
                            selectedChannel = if (wasSelected) cur.dmChannels.firstOrNull() else cur.selectedChannel
                        )
                    }
                    showToast("Left server.")
                }
                .onFailure { err ->
                    _state.update { it.copy(errorMessage = "Leave server failed: ${err.message}") }
                }
        }
    }

    fun kickMember(guildId: String, userId: String) {
        viewModelScope.launch {
            RustCordBridge.kickMember(guildId, userId)
                .onSuccess { showToast("Member kicked.") }
                .onFailure { err -> _state.update { it.copy(errorMessage = "Kick failed: ${err.message}") } }
        }
    }

    fun banMember(guildId: String, userId: String, deleteSeconds: Int = 0) {
        viewModelScope.launch {
            RustCordBridge.banMember(guildId, userId, deleteSeconds)
                .onSuccess { showToast("Member banned.") }
                .onFailure { err -> _state.update { it.copy(errorMessage = "Ban failed: ${err.message}") } }
        }
    }

    fun timeoutMember(guildId: String, userId: String, durationMinutes: Int?) {
        val untilIso = durationMinutes?.let { mins ->
            java.time.Instant.now().plusSeconds(mins.toLong() * 60L).toString()
        }
        viewModelScope.launch {
            RustCordBridge.timeoutMember(guildId, userId, untilIso)
                .onSuccess {
                    showToast(if (durationMinutes != null) "Timed out for ${durationMinutes}m." else "Timeout removed.")
                }
                .onFailure { err -> _state.update { it.copy(errorMessage = "Timeout failed: ${err.message}") } }
        }
    }

    fun setMemberNickname(guildId: String, userId: String, nick: String) {
        viewModelScope.launch {
            RustCordBridge.setMemberNick(guildId, userId, nick)
                .onSuccess { showToast(if (nick.isBlank()) "Nickname reset." else "Nickname updated.") }
                .onFailure { err -> _state.update { it.copy(errorMessage = "Nickname failed: ${err.message}") } }
        }
    }

    fun setFriendNickname(userId: String, nick: String) {
        val next = _state.value.friendNicknames.toMutableMap()
        if (nick.isBlank()) next.remove(userId) else next[userId] = nick.trim()
        storage.saveFriendNicknames(next)
        _state.update { it.copy(friendNicknames = next) }
        showToast(if (nick.isBlank()) "Friend nickname cleared." else "Saved local nickname.")
    }

    fun updateMyProfile(globalName: String, bio: String, pronouns: String, onDone: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val currentName = _state.value.currentUser?.let { it.globalName ?: it.username }.orEmpty().trim()
            val trimmedNew = globalName.trim()
            val nameToSend = if (trimmedNew.isNotEmpty() && trimmedNew != currentName) trimmedNew else ""
            val res = RustCordBridge.updateMyProfile(nameToSend, bio, pronouns)
            res.onSuccess {
                if (nameToSend.isNotBlank()) {
                    _state.update { cur ->
                        cur.copy(currentUser = cur.currentUser?.copy(globalName = nameToSend))
                    }
                }
                showToast("Profile updated!")
            }.onFailure { err ->
                _state.update { it.copy(errorMessage = "Profile update failed: ${err.message}") }
            }
            onDone(res)
        }
    }

    fun togglePinDm(channelId: String) {
        val next = _state.value.pinnedDmIds.toMutableSet()
        val pinned = if (channelId in next) { next.remove(channelId); false } else { next.add(channelId); true }
        storage.setPinnedDmIds(next)
        _state.update { it.copy(pinnedDmIds = next) }
        showToast(if (pinned) "DM pinned to top." else "DM unpinned.")
    }

    fun toggleMuteGuild(guildId: String) {
        val next = _state.value.mutedGuildIds.toMutableSet()
        val muted = if (guildId in next) { next.remove(guildId); false } else { next.add(guildId); true }
        storage.setMutedGuildIds(next)
        _state.update { it.copy(mutedGuildIds = next) }
        viewModelScope.launch {
            RustCordBridge.setGuildMuted(guildId, muted)
                .onSuccess { showToast(if (muted) "Server muted." else "Server unmuted.") }
                .onFailure { showToast("Muted on this phone only: ${it.message}") }
        }
    }

    /** Imports Discord's folders, keeping the ones made on this phone. */
    private fun syncServerFolders() {
        viewModelScope.launch {
            val userId = _state.value.currentUser?.id
            RustCordBridge.getFolders().onSuccess { arr ->
                if (_state.value.currentUser?.id != userId) return@onSuccess
                val local = _state.value.serverFolders.filterNot { it.id.startsWith("discord_") }
                val taken = local.flatMap { it.guildIds }.toSet()
                val order = (0 until arr.length()).flatMap { i ->
                    val ids = arr.getJSONObject(i).getJSONArray("guild_ids")
                    (0 until ids.length()).map { ids.getString(it) }
                }
                _state.update { it.copy(guildOrder = order) }
                (0 until arr.length()).map { arr.getJSONObject(it) }
                    .firstOrNull { it.optString("id") == "status" }
                    ?.optString("name")
                    ?.let { text -> _state.update { it.copy(customStatusText = text) } }
                val synced = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.getJSONObject(i)
                    if (o.getString("id") == "0") return@mapNotNull null
                    val ids = o.getJSONArray("guild_ids")
                    val guildIds = (0 until ids.length()).map { ids.getString(it) }.filterNot { it in taken }
                    if (guildIds.isEmpty()) null else ServerFolder(
                        id = "discord_" + o.getString("id"),
                        name = o.optString("name").ifBlank { "Folder" },
                        colorHex = 0xFF000000L or (if (o.isNull("color")) 0x5865F2L else o.getLong("color")),
                        guildIds = guildIds
                    )
                }
                val next = synced + local
                storage.saveServerFolders(next)
                _state.update { it.copy(serverFolders = next) }
            }
        }
    }

    fun toggleFolderExpanded(folderId: String) {
        val next = _state.value.expandedFolderIds.toMutableSet()
        // BetterFolders: only one folder stays open at a time.
        if (!next.remove(folderId)) {
            next.clear()
            next.add(folderId)
        }
        _state.update { it.copy(expandedFolderIds = next) }
    }

    fun createServerFolder(name: String, colorHex: Long, guildIds: List<String>) {
        if (name.isBlank() || guildIds.isEmpty()) return
        val folder = ServerFolder(
            id = java.util.UUID.randomUUID().toString().take(8),
            name = name.trim(),
            colorHex = colorHex,
            guildIds = guildIds
        )
        val next = _state.value.serverFolders + folder
        storage.saveServerFolders(next)
        _state.update { it.copy(serverFolders = next, expandedFolderIds = it.expandedFolderIds + folder.id) }
        showToast("Created folder '${folder.name}'.")
    }

    fun deleteServerFolder(folderId: String) {
        val next = _state.value.serverFolders.filterNot { it.id == folderId }
        storage.saveServerFolders(next)
        _state.update { it.copy(serverFolders = next) }
        showToast("Folder removed.")
    }

    // ==================== Phase 11: Polls, Group DMs, Channel Edit, Bans, Audit Log, Stickers, Scheduler & Snippets ====================

    fun openCreatePollSheet() { _state.update { it.copy(showCreatePollSheet = true) } }
    fun closeCreatePollSheet() { _state.update { it.copy(showCreatePollSheet = false) } }

    fun createPoll(
        question: String,
        answers: List<Pair<String, String>>,
        durationHours: Int,
        allowMultiselect: Boolean
    ) {
        val ch = _state.value.selectedChannel ?: return
        val q = question.trim()
        val validAnswers = answers.filter { it.first.isNotBlank() }
        if (q.isBlank() || validAnswers.size < 2) {
            reportError("Enter a question and at least 2 answer choices.")
            return
        }
        viewModelScope.launch {
            RustCordBridge.createPoll(ch.id, q, validAnswers, durationHours, allowMultiselect)
                .onSuccess { msg ->
                    _state.update { s ->
                        val updated = if (s.messages.any { it.id == msg.id }) s.messages else (s.messages + msg)
                        messageCache[ch.id] = updated
                        s.copy(messages = updated, showCreatePollSheet = false)
                    }
                    showToast("Poll created!")
                }
                .onFailure { err -> reportError("Failed to create poll: ${err.message}") }
        }
    }

    fun openCreateGroupDmSheet() { _state.update { it.copy(showCreateGroupDmSheet = true) } }
    fun closeCreateGroupDmSheet() { _state.update { it.copy(showCreateGroupDmSheet = false) } }

    fun createGroupDm(recipientIds: List<String>, customName: String = "") {
        if (recipientIds.isEmpty()) {
            reportError("Select at least one friend for the Group DM.")
            return
        }
        viewModelScope.launch {
            RustCordBridge.createGroupDm(recipientIds)
                .onSuccess { ch ->
                    var finalCh = ch
                    if (customName.isNotBlank() && recipientIds.size > 1) {
                        RustCordBridge.updateChannel(ch.id, customName.trim(), "__KEEP__", -1)
                            .onSuccess { renamed -> finalCh = renamed }
                    }
                    _state.update { s ->
                        val exists = s.dmChannels.any { it.id == finalCh.id }
                        val updatedDms = if (exists) {
                            s.dmChannels.map { if (it.id == finalCh.id) finalCh else it }
                        } else {
                            listOf(finalCh) + s.dmChannels
                        }
                        s.copy(
                            dmChannels = updatedDms,
                            selectedGuildId = null,
                            showCreateGroupDmSheet = false
                        )
                    }
                    selectChannel(finalCh)
                    showToast("Group DM ready!")
                }
                .onFailure { err -> reportError("Could not create Group DM: ${err.message}") }
        }
    }

    fun openEditChannelSheet() { _state.update { it.copy(showEditChannelSheet = true) } }
    fun closeEditChannelSheet() { _state.update { it.copy(showEditChannelSheet = false) } }

    fun updateCurrentChannel(name: String, topic: String, rateLimitPerUser: Int) {
        val ch = _state.value.selectedChannel ?: return
        viewModelScope.launch {
            RustCordBridge.updateChannel(ch.id, name, topic, rateLimitPerUser)
                .onSuccess { updated ->
                    _state.update { s ->
                        val gid = updated.guildId ?: s.selectedGuildId
                        val nextGuildCh = if (gid != null) {
                            val list = s.guildChannels[gid].orEmpty().map { if (it.id == updated.id) updated else it }
                            s.guildChannels + (gid to list)
                        } else s.guildChannels
                        val nextDms = s.dmChannels.map { if (it.id == updated.id) updated else it }
                        s.copy(
                            selectedChannel = updated,
                            guildChannels = nextGuildCh,
                            dmChannels = nextDms,
                            showEditChannelSheet = false
                        )
                    }
                    showToast("Channel updated")
                }
                .onFailure { err -> reportError("Failed to update channel: ${err.message}") }
        }
    }

    fun deleteCurrentChannel() {
        val ch = _state.value.selectedChannel ?: return
        val gid = ch.guildId ?: _state.value.selectedGuildId
        viewModelScope.launch {
            RustCordBridge.deleteChannel(ch.id)
                .onSuccess {
                    _state.update { s ->
                        val nextGuildCh = if (gid != null) {
                            val list = s.guildChannels[gid].orEmpty().filterNot { it.id == ch.id }
                            s.guildChannels + (gid to list)
                        } else s.guildChannels
                        val nextDms = s.dmChannels.filterNot { it.id == ch.id }
                        s.copy(
                            selectedChannel = null,
                            messages = emptyList(),
                            guildChannels = nextGuildCh,
                            dmChannels = nextDms,
                            showEditChannelSheet = false
                        )
                    }
                    showToast("Channel deleted")
                }
                .onFailure { err -> reportError("Failed to delete channel: ${err.message}") }
        }
    }

    fun loadGuildBans(guildId: String) {
        _state.update { it.copy(isLoadingBans = true) }
        viewModelScope.launch {
            RustCordBridge.getGuildBans(guildId)
                .onSuccess { bans ->
                    _state.update { s ->
                        s.copy(guildBans = s.guildBans + (guildId to bans), isLoadingBans = false)
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(isLoadingBans = false) }
                    reportError("Could not load bans: ${err.message}")
                }
        }
    }

    fun unbanMember(guildId: String, userId: String) {
        viewModelScope.launch {
            RustCordBridge.unbanMember(guildId, userId)
                .onSuccess {
                    _state.update { s ->
                        val remaining = s.guildBans[guildId].orEmpty().filterNot { it.user.id == userId }
                        s.copy(guildBans = s.guildBans + (guildId to remaining))
                    }
                    showToast("User unbanned")
                }
                .onFailure { err -> reportError("Unban failed: ${err.message}") }
        }
    }

    fun loadGuildAuditLogs(guildId: String) {
        _state.update { it.copy(isLoadingAuditLogs = true) }
        viewModelScope.launch {
            RustCordBridge.getGuildAuditLogs(guildId, 25)
                .onSuccess { entries ->
                    _state.update { s ->
                        s.copy(guildAuditLogs = s.guildAuditLogs + (guildId to entries), isLoadingAuditLogs = false)
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(isLoadingAuditLogs = false) }
                    reportError("Could not load audit log: ${err.message}")
                }
        }
    }

    fun openStickerPickerSheet() {
        val gid = _state.value.channelGuildId
        if (gid != null && !_state.value.guildStickers.containsKey(gid)) {
            viewModelScope.launch {
                RustCordBridge.getGuildStickers(gid).onSuccess { stickers ->
                    _state.update { s -> s.copy(guildStickers = s.guildStickers + (gid to stickers)) }
                }
            }
        }
        _state.update { it.copy(showStickerPickerSheet = true) }
    }

    fun closeStickerPickerSheet() { _state.update { it.copy(showStickerPickerSheet = false) } }

    fun sendSticker(sticker: DiscordSticker) {
        val ch = _state.value.selectedChannel ?: return
        val replyId = _state.value.replyingTo?.id
        viewModelScope.launch {
            RustCordBridge.sendSticker(ch.id, sticker.id, replyId)
                .onSuccess { msg ->
                    _state.update { s ->
                        val updated = if (s.messages.any { it.id == msg.id }) s.messages else (s.messages + msg)
                        messageCache[ch.id] = updated
                        s.copy(messages = updated, replyingTo = null, showStickerPickerSheet = false)
                    }
                }
                .onFailure { err ->
                    val reason = if (err.message?.contains("Cannot use this sticker") == true) {
                        "you can't use this sticker here (it may need Nitro)."
                    } else {
                        err.message
                    }
                    reportError("Failed to send sticker: $reason")
                }
        }
    }

    fun openScheduleMessageSheet() { _state.update { it.copy(showScheduleMessageSheet = true) } }
    fun closeScheduleMessageSheet() { _state.update { it.copy(showScheduleMessageSheet = false) } }

    fun scheduleMessage(content: String, delayMinutes: Int) {
        val ch = _state.value.selectedChannel ?: return
        val trimmed = content.trim()
        if (trimmed.isBlank()) {
            reportError("Enter a message to schedule.")
            return
        }
        val mins = delayMinutes.coerceIn(1, 1440)
        val id = "sched_${System.currentTimeMillis()}"
        val sendAt = System.currentTimeMillis() + mins * 60_000L
        val item = ScheduledMessage(
            id = id,
            channelId = ch.id,
            channelName = ch.displayName,
            content = trimmed,
            sendAtEpochMs = sendAt
        )
        var nextSched: List<ScheduledMessage> = emptyList()
        _state.update { s ->
            nextSched = s.scheduledMessages + item
            s.copy(scheduledMessages = nextSched, showScheduleMessageSheet = false)
        }
        storage.saveScheduledMessages(_state.value.currentUser?.id, nextSched)
        armScheduledMessageJob(item)
        showToast("Scheduled for ${mins}m from now")
    }

    fun cancelScheduledMessage(id: String) {
        scheduledJobs.remove(id)?.cancel()
        var nextSched: List<ScheduledMessage> = emptyList()
        _state.update { s ->
            nextSched = s.scheduledMessages.filterNot { it.id == id }
            s.copy(scheduledMessages = nextSched)
        }
        storage.saveScheduledMessages(_state.value.currentUser?.id, nextSched)
        showToast("Scheduled message canceled")
    }

    fun sendScheduledMessageNow(id: String) {
        val item = _state.value.scheduledMessages.firstOrNull { it.id == id } ?: return
        scheduledJobs.remove(id)?.cancel()
        viewModelScope.launch {
            dispatchScheduledMessage(item)
        }
    }

    private suspend fun dispatchScheduledMessage(item: ScheduledMessage) {
        scheduledJobs.remove(item.id)
        var nextSched: List<ScheduledMessage> = emptyList()
        _state.update { s ->
            nextSched = s.scheduledMessages.filterNot { it.id == item.id }
            s.copy(scheduledMessages = nextSched)
        }
        storage.saveScheduledMessages(_state.value.currentUser?.id, nextSched)
        RustCordBridge.sendMessage(item.channelId, item.content, item.replyToId.orEmpty(), item.replyPing)
            .onSuccess { msg ->
                _state.update { s ->
                    if (s.selectedChannel?.id == item.channelId) {
                        val updated = if (s.messages.any { it.id == msg.id }) s.messages else (s.messages + msg)
                        messageCache[item.channelId] = updated
                        s.copy(messages = updated)
                    } else s
                }
                showToast("Sent scheduled message to #${item.channelName}")
            }
            .onFailure { err ->
                val rescued = QueuedOutboxMessage(
                    id = "out_${System.currentTimeMillis()}",
                    channelId = item.channelId,
                    channelName = item.channelName,
                    content = item.content,
                    createdAtMs = System.currentTimeMillis(),
                    replyToId = item.replyToId,
                    replyPing = item.replyPing
                )
                var nextOutbox: List<QueuedOutboxMessage> = emptyList()
                _state.update { s ->
                    nextOutbox = s.queuedOutboxMessages + rescued
                    s.copy(queuedOutboxMessages = nextOutbox)
                }
                storage.saveOutboxMessages(_state.value.currentUser?.id, nextOutbox)
                reportError("Scheduled send failed (saved to outbox): ${err.message}")
            }
    }

    fun openQuickSnippetsSheet() { _state.update { it.copy(showQuickSnippetsSheet = true) } }
    fun closeQuickSnippetsSheet() { _state.update { it.copy(showQuickSnippetsSheet = false) } }

    fun addQuickSnippet(trigger: String, text: String) {
        val tr = trigger.trim().removePrefix("/")
        val tx = text.trim()
        if (tr.isBlank() || tx.isBlank()) return
        val next = _state.value.quickSnippets + QuickSnippet("snip_${System.currentTimeMillis()}", tr, tx)
        storage.saveQuickSnippets(next)
        _state.update { it.copy(quickSnippets = next) }
        showToast("Snippet /$tr saved")
    }

    fun deleteQuickSnippet(id: String) {
        val next = _state.value.quickSnippets.filterNot { it.id == id }
        storage.saveQuickSnippets(next)
        _state.update { it.copy(quickSnippets = next) }
    }

    // ==================== Phase 12: Voice Audio FX, Soundboard & DM Calls ====================

    fun setVoiceNoiseSuppression(enabled: Boolean) {
        storage.setNoiseSuppressionEnabled(enabled)
        _state.update { it.copy(voiceNoiseSuppression = enabled) }
        voiceAudioEngine.setAudioEffects(enabled, _state.value.voiceEchoCancellation, _state.value.voiceAutoGainControl)
    }

    fun setVoiceEchoCancellation(enabled: Boolean) {
        storage.setEchoCancellationEnabled(enabled)
        _state.update { it.copy(voiceEchoCancellation = enabled) }
        voiceAudioEngine.setAudioEffects(_state.value.voiceNoiseSuppression, enabled, _state.value.voiceAutoGainControl)
    }

    fun setVoiceAutoGainControl(enabled: Boolean) {
        storage.setAutoGainControlEnabled(enabled)
        _state.update { it.copy(voiceAutoGainControl = enabled) }
        voiceAudioEngine.setAudioEffects(_state.value.voiceNoiseSuppression, _state.value.voiceEchoCancellation, enabled)
    }

    fun openSoundboardSheet() {
        val gid = _state.value.activeVoiceChannel?.guildId ?: _state.value.selectedGuildId
        if (gid != null && !_state.value.guildSoundboardSounds.containsKey(gid)) {
            viewModelScope.launch {
                RustCordBridge.getGuildSoundboardSounds(gid).onSuccess { sounds ->
                    _state.update { s -> s.copy(guildSoundboardSounds = s.guildSoundboardSounds + (gid to sounds)) }
                }
            }
        }
        _state.update { it.copy(showSoundboardSheet = true) }
    }

    fun closeSoundboardSheet() { _state.update { it.copy(showSoundboardSheet = false) } }

    fun playSoundboardSound(sound: DiscordSoundboardSound) {
        val voiceCh = _state.value.activeVoiceChannel ?: run {
            reportError("Join a voice channel first to play soundboard sounds.")
            return
        }
        viewModelScope.launch {
            RustCordBridge.sendSoundboardSound(voiceCh.id, sound.soundId, sound.guildId)
                .onSuccess { showToast("Played ${sound.name}") }
                .onFailure { err -> reportError("Soundboard failed: ${err.message}") }
        }
    }

    fun startDmCall(channel: DiscordChannel) {
        joinVoiceChannel(channel)
        viewModelScope.launch {
            RustCordBridge.ringDmCall(channel.id)
                .onSuccess { showToast("Ringing ${channel.displayName}…") }
                .onFailure { /* Joining voice still works even if ring fails */ }
        }
    }

    private fun startIncomingRingtone() {
        val cur = _state.value
        if (cur.streamerMode || cur.presenceStatus == "dnd") return
        stopIncomingRingtone()
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val rt = RingtoneManager.getRingtone(getApplication(), uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                rt?.isLooping = true
            }
            rt?.play()
            incomingRingtone = rt
        }
    }

    private fun stopIncomingRingtone() {
        runCatching { incomingRingtone?.stop() }
        incomingRingtone = null
        NotificationHelper.cancelIncomingCallNotification(getApplication())
    }

    fun acceptIncomingCall() {
        val call = _state.value.incomingCall ?: return
        stopIncomingRingtone()
        _state.update { it.copy(incomingCall = null, showVoiceSheet = true) }
        val dm = _state.value.dmChannels.firstOrNull { it.id == call.channelId }
            ?: DiscordChannel(id = call.channelId, type = 1, name = call.callerName)
        joinVoiceChannel(dm)
    }

    fun declineIncomingCall() {
        val call = _state.value.incomingCall ?: return
        stopIncomingRingtone()
        _state.update { it.copy(incomingCall = null) }
        viewModelScope.launch {
            RustCordBridge.stopRingingDmCall(call.channelId)
        }
    }

    fun setVoiceSpotlight(target: String?) {
        _state.update { it.copy(voiceSpotlightTarget = target) }
    }

    fun openFullscreenVideo(target: String?) {
        _state.update { it.copy(voiceFullscreenTarget = target) }
    }

    fun raiseStageHand() {
        val ch = _state.value.activeVoiceChannel ?: return
        val gid = ch.guildId ?: return
        viewModelScope.launch {
            RustCordBridge.updateStageVoiceState(gid, ch.id, requestToSpeak = true, suppress = null)
                .onSuccess { showToast("Raised hand to speak on stage") }
                .onFailure { reportError("Stage request failed: ${it.message}") }
        }
    }

    fun lowerStageHand() {
        val ch = _state.value.activeVoiceChannel ?: return
        val gid = ch.guildId ?: return
        viewModelScope.launch {
            RustCordBridge.updateStageVoiceState(gid, ch.id, requestToSpeak = false, suppress = null)
                .onSuccess { showToast("Lowered hand") }
                .onFailure { reportError("Stage update failed: ${it.message}") }
        }
    }

    fun moveStageToAudience() {
        val ch = _state.value.activeVoiceChannel ?: return
        val gid = ch.guildId ?: return
        viewModelScope.launch {
            RustCordBridge.updateStageVoiceState(gid, ch.id, requestToSpeak = false, suppress = true)
                .onSuccess { showToast("Moved to stage audience") }
                .onFailure { reportError("Stage update failed: ${it.message}") }
        }
    }

    // ==================== Phase 13: Role Manager, Scheduled Events, Threads & Slash Builder ====================

    fun createGuildRole(guildId: String, name: String, color: Int) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            RustCordBridge.createGuildRole(guildId, trimmed, color)
                .onSuccess { role ->
                    _state.update { s ->
                        val next = (listOf(role) + s.guildRoles[guildId].orEmpty()).distinctBy { it.id }
                        s.copy(guildRoles = s.guildRoles + (guildId to next))
                    }
                    showToast("Created role @${role.name}")
                }
                .onFailure { err -> reportError("Create role failed: ${err.message}") }
        }
    }

    fun deleteGuildRole(guildId: String, roleId: String) {
        viewModelScope.launch {
            RustCordBridge.deleteGuildRole(guildId, roleId)
                .onSuccess {
                    _state.update { s ->
                        val next = s.guildRoles[guildId].orEmpty().filterNot { it.id == roleId }
                        s.copy(guildRoles = s.guildRoles + (guildId to next))
                    }
                    showToast("Role deleted")
                }
                .onFailure { err -> reportError("Delete role failed: ${err.message}") }
        }
    }

    fun toggleMemberRole(guildId: String, userId: String, roleId: String, currentlyAssigned: Boolean) {
        viewModelScope.launch {
            val res = if (currentlyAssigned) {
                RustCordBridge.removeMemberRole(guildId, userId, roleId)
            } else {
                RustCordBridge.addMemberRole(guildId, userId, roleId)
            }
            res.onSuccess {
                _state.update { s ->
                    val guildMap = s.memberRoleIds[guildId].orEmpty().toMutableMap()
                    val cur = guildMap[userId].orEmpty().toMutableSet()
                    if (currentlyAssigned) cur.remove(roleId) else cur.add(roleId)
                    guildMap[userId] = cur.toList()
                    val nextProfile = s.inspectedProfile?.let { prof ->
                        if (prof.user.id == userId) {
                            val pSet = prof.guildRoleIds.toMutableSet()
                            if (currentlyAssigned) pSet.remove(roleId) else pSet.add(roleId)
                            prof.copy(guildRoleIds = pSet.toList())
                        } else prof
                    }
                    s.copy(
                        memberRoleIds = s.memberRoleIds + (guildId to guildMap),
                        inspectedProfile = nextProfile
                    )
                }
                showToast(if (currentlyAssigned) "Role removed" else "Role assigned")
            }.onFailure { err ->
                reportError("Role update failed: ${err.message}")
            }
        }
    }

    fun openServerEventsSheet() {
        val gid = _state.value.channelGuildId ?: return
        _state.update { it.copy(showServerEventsSheet = true, isLoadingEvents = true) }
        viewModelScope.launch {
            RustCordBridge.getGuildScheduledEvents(gid)
                .onSuccess { events ->
                    _state.update { s ->
                        s.copy(
                            guildScheduledEvents = s.guildScheduledEvents + (gid to events),
                            isLoadingEvents = false
                        )
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(isLoadingEvents = false) }
                    reportError("Could not load server events: ${err.message}")
                }
        }
    }

    fun closeServerEventsSheet() { _state.update { it.copy(showServerEventsSheet = false) } }

    fun updateThreadState(channelId: String, archived: Boolean, locked: Boolean) {
        viewModelScope.launch {
            RustCordBridge.updateThreadState(channelId, archived, locked)
                .onSuccess {
                    showToast(
                        when {
                            archived && locked -> "Thread archived & locked"
                            archived -> "Thread archived"
                            locked -> "Thread locked"
                            else -> "Thread reopened"
                        }
                    )
                }
                .onFailure { err -> reportError("Thread update failed: ${err.message}") }
        }
    }

    fun openSlashBuilderSheet() { _state.update { it.copy(showSlashBuilderSheet = true) } }
    fun closeSlashBuilderSheet() { _state.update { it.copy(showSlashBuilderSheet = false) } }

    // ==================== Phase 14: OS Share, Notifications, Offline Outbox & Chat Exporter ====================

    fun setNotificationsEnabled(enabled: Boolean) {
        storage.setNotificationsEnabled(enabled)
        _state.update { it.copy(notificationsEnabled = enabled) }
    }

    fun handleIncomingShare(payload: SharedIncomingPayload) {
        _state.update { it.copy(pendingSharedPayload = payload) }
    }

    fun consumeSharedPayload() {
        _state.update { it.copy(pendingSharedPayload = null) }
    }

    fun retryOutboxMessages() {
        val owner = _state.value.currentUser?.id ?: return
        val queued = _state.value.queuedOutboxMessages
        if (queued.isEmpty() || retryingOutbox) return
        retryingOutbox = true
        viewModelScope.launch {
            var sent = 0
            try {
                for (item in queued) {
                    if (_state.value.currentUser?.id != owner) break
                    if (_state.value.queuedOutboxMessages.none { it.id == item.id }) continue
                    val res = RustCordBridge.sendMessage(
                        item.channelId,
                        item.content,
                        item.replyToId.orEmpty(),
                        item.replyPing
                    )
                    if (res.isSuccess) {
                        if (_state.value.currentUser?.id != owner) break
                        sent++
                        // Persist per item, or sent messages come back after a restart and get sent twice.
                        if (_state.value.currentUser?.id == owner) {
                            _state.update { cur ->
                                cur.copy(queuedOutboxMessages = cur.queuedOutboxMessages.filterNot { it.id == item.id })
                            }
                            storage.saveOutboxMessages(owner, _state.value.queuedOutboxMessages)
                        }
                    }
                }
                if (sent > 0) showToast("Flushed $sent queued message${if (sent == 1) "" else "s"}")
            } finally {
                retryingOutbox = false
            }
        }
    }

    fun clearOutboxMessages() {
        _state.update { it.copy(queuedOutboxMessages = emptyList()) }
        storage.saveOutboxMessages(_state.value.currentUser?.id, emptyList())
    }

    fun exportCurrentChannelTranscript(): String {
        val s = _state.value
        val chName = s.selectedChannel?.displayName ?: "channel"
        val sb = StringBuilder()
        sb.appendLine("=== RustCord Export: #$chName (${s.messages.size} messages) ===")
        s.messages.forEach { m ->
            val ts = m.timestamp.take(19).replace("T", " ")
            sb.appendLine("[$ts] ${m.author.displayName}: ${m.content.ifBlank { "[Attachment]" }}")
        }
        return sb.toString()
    }

    fun exportSettingsJson(): String {
        return storage.exportSettingsJson(_state.value.currentUser?.id)
    }

    fun importSettingsJson(rawJson: String): Result<Int> {
        val uid = _state.value.currentUser?.id
        val res = storage.importSettingsJson(rawJson, uid)
        if (res.isSuccess) {
            voiceAudioEngine.setAudioTuning(storage.getVoiceVadThreshold(), storage.getVoiceBitrateKbps())
            _state.update {
                it.copy(
                    compactMode = storage.isCompactMode(),
                    themeMode = storage.getThemeMode(),
                    accentColor = storage.getAccentColor(),
                    fontScale = storage.getFontScale(),
                    messageDensity = storage.getMessageDensity(),
                    avatarShape = storage.getAvatarShape(),
                    use24HourTime = storage.isUse24HourTime(),
                    highlightMentions = storage.isHighlightMentions(),
                    showEmbeds = storage.isShowEmbeds(),
                    showTypingIndicators = storage.isShowTypingIndicators(),
                    sendTypingIndicator = storage.isSendTypingIndicator(),
                    confirmBeforeDelete = storage.isConfirmBeforeDelete(),
                    developerMode = storage.isDeveloperMode(),
                    soundEffectsEnabled = storage.isSoundEffectsEnabled(),
                    autoPlayVideos = storage.isAutoPlayVideos(),
                    showMediaPreviews = storage.isShowMediaPreviews(),
                    voiceVadThreshold = storage.getVoiceVadThreshold(),
                    voiceBitrateKbps = storage.getVoiceBitrateKbps(),
                    autoMuteOnVoiceJoin = storage.isAutoMuteOnVoiceJoin(),
                    rememberLastChannel = storage.isRememberLastChannel(),
                    streamerMode = storage.isStreamerMode(),
                    gradientThemeId = storage.getGradientThemeId(),
                    uiTheme = storage.getUiTheme(),
                    saturation = storage.getSaturation(),
                    highContrast = storage.isHighContrast(),
                    reducedMotion = storage.isReducedMotion(),
                    roleColorMode = storage.getRoleColorMode(),
                    enabledPlugins = storage.getEnabledRencordPlugins(),
                    textReplaceRules = storage.getTextReplaceRules(),
                    recentEmojis = storage.loadRecentEmojis(),
                    favoriteChannels = storage.loadFavoriteChannels(uid)
                )
            }
        }
        return res
    }

    fun resetSettingsToDefaults() {
        storage.resetSettings()
        voiceAudioEngine.setAudioTuning(220f, 64)
        _state.update {
            it.copy(
                compactMode = false,
                themeMode = "dark",
                accentColor = "blurple",
                fontScale = 1.0f,
                messageDensity = "cozy",
                avatarShape = "circle",
                use24HourTime = true,
                highlightMentions = true,
                showEmbeds = true,
                showTypingIndicators = true,
                sendTypingIndicator = true,
                confirmBeforeDelete = true,
                developerMode = false,
                soundEffectsEnabled = true,
                autoPlayVideos = true,
                showMediaPreviews = true,
                voiceVadThreshold = 220f,
                voiceBitrateKbps = 64,
                autoMuteOnVoiceJoin = false,
                streamerMode = false,
                gradientThemeId = -1,
                uiTheme = "classic",
                saturation = 1.0f,
                highContrast = false,
                reducedMotion = false,
                roleColorMode = "name",
                enabledPlugins = RencordRegistry.DEFAULT_ENABLED_IDS
            )
        }
    }

    fun clearCache() {
        messageCache.clear()
        userCache.clear()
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
                        runCatching {
                            val ev = events.optJSONObject(i) ?: return@runCatching
                            val kind = ev.optString("kind")
                            val payload = ev.optJSONObject("payload") ?: return@runCatching
                            handleGatewayEvent(kind, payload)
                        }.onFailure { err ->
                            Log.w("RustCordViewModel", "Error handling gateway event #$i", err)
                        }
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

    private fun rememberTimeout(guildId: String, userId: String, member: org.json.JSONObject?) {
        if (member == null || guildId.isBlank() || userId.isBlank()) return
        val until = if (member.isNull("communication_disabled_until")) 0L else runCatching {
            java.time.OffsetDateTime.parse(member.optString("communication_disabled_until")).toInstant().toEpochMilli()
        }.getOrDefault(0L)
        val key = "$guildId:$userId"
        _state.update {
            it.copy(timeouts = if (until > System.currentTimeMillis()) it.timeouts + (key to until) else it.timeouts - key)
        }
    }

    private fun handleGatewayEvent(kind: String, payload: org.json.JSONObject) {
        when (kind) {
            "GUILD_EMOJIS" -> {
                val arr = payload.optJSONArray("guilds")
                val found = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
                    val g = arr?.optJSONObject(i) ?: return@mapNotNull null
                    val emojis = g.optJSONArray("emojis") ?: return@mapNotNull null
                    g.optString("id") to DiscordParsers.parseGuildEmojis(emojis)
                }.toMap()
                _state.update { it.copy(guildEmojis = it.guildEmojis + found) }
            }
            "PRESENCES" -> {
                val items = payload.optJSONArray("items")
                _state.update { cur ->
                    val reset = payload.optBoolean("reset")
                    val statuses = if (reset) HashMap<String, String>() else HashMap(cur.presenceStatuses)
                    val games = if (reset) HashMap<String, String>() else HashMap(cur.presenceGames)
                    for (i in 0 until (items?.length() ?: 0)) {
                        val p = items?.optJSONObject(i) ?: continue
                        val id = p.optString("user_id")
                        statuses[id] = p.optString("status", "offline")
                        if (p.isNull("game")) games.remove(id) else games[id] = p.optString("game")
                    }
                    cur.copy(presenceStatuses = statuses, presenceGames = games)
                }
            }
            "USER_SETTINGS_PROTO_UPDATE" -> syncServerFolders()
            "PRESENCE_UPDATE" -> {
                val userId = payload.optString("user_id")
                val list = payload.optJSONArray("activities")
                val game = (0 until (list?.length() ?: 0))
                    .mapNotNull { list?.optJSONObject(it) }
                    .firstOrNull { it.optInt("type") == 0 }
                    ?.optString("name")
                _state.update {
                    it.copy(
                        presenceStatuses = it.presenceStatuses + (userId to payload.optString("status", "offline")),
                        presenceGames = if (game == null) it.presenceGames - userId else it.presenceGames + (userId to game)
                    )
                }
                val entry = payload.optString("user_id") to payload.optString("platforms")
                val arr = payload.optJSONArray("activities")
                val activities = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
                    val a = arr?.optJSONObject(i) ?: return@mapNotNull null
                    fun text(key: String) = if (a.isNull(key)) "" else a.optString(key)
                    val verb = when (a.optInt("type")) {
                        1 -> "Streaming "
                        2 -> "Listening to "
                        3 -> "Watching "
                        5 -> "Competing in "
                        else -> "Playing "
                    }
                    ProfileActivity(
                        title = verb + text("name"),
                        lines = listOf(text("details"), text("state")).filter { it.isNotBlank() },
                        image = text("image").takeIf { it.startsWith("spotify:") }
                            ?.let { "https://i.scdn.co/image/" + it.removePrefix("spotify:") }
                    )
                }
                _state.update {
                    it.copy(
                        userPlatforms = it.userPlatforms + entry,
                        userActivities = it.userActivities + (entry.first to activities)
                    )
                }
            }
            "GUILD_MEMBER_UPDATE" -> rememberTimeout(
                payload.optString("guild_id"), payload.optJSONObject("user")?.optString("id").orEmpty(), payload
            )
            "MESSAGE_CREATE" -> rememberTimeout(
                payload.optString("guild_id"), payload.optJSONObject("author")?.optString("id").orEmpty(), payload.optJSONObject("member")
            )
        }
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
                    if (!resumed) {
                        _state.update { it.copy(voiceParticipants = emptyMap()) }
                        if (hasConnectedOnce) {
                            resyncAfterReconnect()
                            _state.value.selectedChannel?.let { openCh ->
                                refetchChannelSilently(openCh.id)
                            }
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
                rememberUser(msg.author)
                _state.update { cur ->
                    if (cur.dmChannels.none { it.id == msg.channelId }) return@update cur
                    val who = if (msg.author.id == cur.currentUser?.id) "You" else msg.author.displayName
                    val body = msg.content.ifBlank {
                        if (msg.attachments.isNotEmpty()) "${msg.attachments.size} file(s)" else "Sent a message"
                    }
                    cur.copy(dmChannels = cur.dmChannels.map {
                        if (it.id == msg.channelId) it.copy(lastMessageId = msg.id, preview = "$who: $body") else it
                    })
                }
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
                val mentionsEveryone = msg.content.contains("@everyone") || msg.content.contains("@here")
                if (msg.author.id != myId && (mentionsMe || mentionsEveryone)) {
                    val chName = curState.dmChannels.firstOrNull { it.id == msg.channelId }?.displayName
                        ?: curState.guildChannels.values.flatten().firstOrNull { it.id == msg.channelId }?.displayName
                        ?: curState.selectedChannel?.takeIf { it.id == msg.channelId }?.displayName
                        ?: "channel"
                    val chGuildId = curState.guildChannels.entries
                        .firstOrNull { (_, list) -> list.any { it.id == msg.channelId } }?.key
                        ?: curState.selectedChannel?.takeIf { it.id == msg.channelId }?.guildId
                    val mentionItem = InboxMention(
                        messageId = msg.id,
                        channelId = msg.channelId,
                        channelName = chName,
                        guildId = chGuildId,
                        authorName = msg.author.displayName,
                        authorAvatarUrl = msg.author.avatarUrl,
                        content = msg.content.ifBlank { "[Attachment]" },
                        timestamp = msg.timestamp
                    )
                    _state.update { cur ->
                        cur.copy(mentionsInbox = (listOf(mentionItem) + cur.mentionsInbox.filterNot { it.messageId == msg.id }).take(50))
                    }
                }
                val prefs = getApplication<android.app.Application>().getSharedPreferences("notify", 0)
                val gidForPrefs = payload.optString("guild_id")
                val level = prefs.getInt("level_$gidForPrefs", 1) // 0 all, 1 mentions, 2 nothing
                val everyoneOnly = ("@everyone" in msg.content || "@here" in msg.content) && "<@$myId>" !in msg.content
                val pings = mentionsMe && !(everyoneOnly && prefs.getBoolean("suppress_$gidForPrefs", false))
                val alerts = isDm || (level != 2 && (level == 0 || pings))
                if (pings && msg.author.id != myId && !(isAppInForeground && curState.selectedChannel?.id == msg.channelId)) {
                    _state.update { it.copy(mentionCounts = it.mentionCounts + (msg.channelId to (it.mentionCounts[msg.channelId] ?: 0) + 1)) }
                }
                if (msg.author.id != myId &&
                    curState.soundEffectsEnabled &&
                    !curState.streamerMode &&
                    curState.presenceStatus != "dnd" &&
                    alerts
                ) {
                    SoundEffects.playNotification(getApplication())
                }
                if (msg.author.id != myId &&
                    curState.notificationsEnabled &&
                    !curState.streamerMode &&
                    curState.presenceStatus != "dnd" &&
                    alerts &&
                    (!isAppInForeground || curState.selectedChannel?.id != msg.channelId)
                ) {
                    val chLabel = curState.dmChannels.firstOrNull { it.id == msg.channelId }?.displayName
                        ?: curState.guildChannels.values.flatten().firstOrNull { it.id == msg.channelId }?.displayName
                        ?: msg.author.displayName
                    val notifGuildId = payload.optString("guild_id").takeIf { it.isNotBlank() }
                        ?: curState.guildChannels.entries
                            .firstOrNull { (_, list) -> list.any { it.id == msg.channelId } }?.key
                    NotificationHelper.showMessageNotification(
                        context = getApplication(),
                        channelId = msg.channelId,
                        title = if (isDm) msg.author.displayName else "${msg.author.displayName} in #$chLabel",
                        body = msg.content,
                        guildId = if (isDm) null else notifGuildId
                    )
                }
                val msgGuildId = payload.optString("guild_id").takeIf { it.isNotBlank() }
                    ?: curState.channelGuildId.takeIf { curState.selectedChannel?.id == msg.channelId }
                if (msgGuildId != null && msg.memberRoleIds.isNotEmpty()) {
                    _state.update { cur ->
                        val existingMap = cur.memberRoleIds[msgGuildId].orEmpty()
                        cur.copy(memberRoleIds = cur.memberRoleIds + (msgGuildId to (existingMap + (msg.author.id to msg.memberRoleIds))))
                    }
                }
                if (isAppInForeground && !_state.value.viewingHistory && _state.value.selectedChannel?.id == msg.channelId) markRead(msg.channelId, msg.id)
                if (msgGuildId != null && msgGuildId !in _state.value.guildChannels) {
                    unreadGuildIds.add(msgGuildId)
                    loadUnreadGuilds()
                }
                // Also update cached messages for background channels
                messageCache[msg.channelId]?.let { existing ->
                    if (existing.none { it.id == msg.id }) {
                        val next = existing + msg
                        // Never trim the open channel: that would discard older history the user loaded.
                        messageCache[msg.channelId] =
                            if (_state.value.selectedChannel?.id == msg.channelId) next else next.takeLast(120)
                    }
                }
                _state.update { cur ->
                    if (cur.selectedChannel?.id == msg.channelId) {
                        if (!cur.viewingHistory && cur.messages.none { it.id == msg.id }) {
                            cur.copy(
                                messages = cur.messages + msg,
                                typingUsers = cur.typingUsers - msg.author.displayName
                            )
                        } else {
                            cur
                        }
                    } else if (msg.author.id != cur.currentUser?.id &&
                        (pings || msgGuildId == null || msgGuildId !in cur.mutedGuildIds)
                    ) {
                        latestUnreadIds[msg.channelId] = msg.id
                        cur.copy(unreadChannelIds = cur.unreadChannelIds + msg.channelId)
                    } else {
                        cur
                    }
                }
            }
            "INTERACTION_MODAL_CREATE" -> {
                if (!payload.has("channel_id")) payload.put("channel_id", _state.value.selectedChannel?.id)
                app.rustcord.android.ui.BotModals.pending = payload
            }
            "USER_GUILD_SETTINGS_UPDATE" -> {
                val gid = payload.optString("guild_id")
                if (gid.isNotBlank() && gid != "null") {
                    val cur = _state.value.mutedGuildIds
                    val next = if (payload.optBoolean("muted")) cur + gid else cur - gid
                    storage.setMutedGuildIds(next)
                    _state.update { it.copy(mutedGuildIds = next) }
                }
            }
            "READY_SYNC" -> {
                fun ids(key: String): Set<String> =
                    payload.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()
                val muted = ids("muted_guilds")
                storage.setMutedGuildIds(muted)
                val edit = getApplication<android.app.Application>().getSharedPreferences("notify", 0).edit().clear()
                payload.optJSONArray("notify")?.let { a ->
                    for (i in 0 until a.length()) {
                        val g = a.getJSONObject(i)
                        edit.putInt("level_${g.optString("guild_id")}", g.optInt("message_notifications", 1))
                        edit.putBoolean("suppress_${g.optString("guild_id")}", g.optBoolean("suppress_everyone"))
                    }
                }
                edit.apply()
                val counts = payload.optJSONObject("mentions")
                _state.update { s -> s.copy(mentionCounts = counts?.keys()?.asSequence()?.associateWith { counts.getInt(it) }.orEmpty()) }
                _state.update {
                    it.copy(
                        mutedGuildIds = muted,
                        unreadChannelIds = ids("unread") - setOfNotNull(it.selectedChannel?.id)
                    )
                }
                unreadGuildIds.clear()
                unreadGuildIds.addAll(ids("unread_guilds"))
                loadUnreadGuilds()
            }
            "MESSAGE_ACK" -> {
                // Read on another device.
                val cid = payload.optString("channel_id")
                val readUpTo = payload.optString("message_id").toLongOrNull() ?: 0L
                val newer = (latestUnreadIds[cid]?.toLongOrNull() ?: 0L) > readUpTo
                // "Mark unread" elsewhere also arrives as an ack, flagged manual.
                if (cid.isNotBlank() && !newer && !payload.optBoolean("manual")) {
                    latestUnreadIds.remove(cid)
                    _state.update { s ->
                        s.copy(
                            unreadChannelIds = s.unreadChannelIds - cid,
                            mentionCounts = s.mentionCounts - cid,
                            mentionsInbox = s.mentionsInbox.filterNot { it.channelId == cid }
                        )
                    }
                }
            }
            "MESSAGE_UPDATE" -> {
                if (payload.has("content")) _state.update { cur ->
                    cur.copy(dmChannels = cur.dmChannels.map {
                        if (it.id == payload.optString("channel_id") && it.lastMessageId == payload.optString("id")) {
                            it.copy(preview = it.preview?.substringBefore(": ")?.let { who -> "$who: ${payload.optString("content")}" })
                        } else it
                    })
                }
                val id = payload.optString("id")
                val cid = payload.optString("channel_id")
                val hasContent = payload.has("content") && !payload.isNull("content")
                val hasEditedTs = payload.has("edited_timestamp")
                val hasPinned = payload.has("pinned") && !payload.isNull("pinned")
                val hasEmbeds = payload.has("embeds") && !payload.isNull("embeds")
                val hasAttachments = payload.has("attachments") && !payload.isNull("attachments")
                val newComponents = payload.optJSONArray("components")?.toString()
                if (hasContent || hasEditedTs || hasPinned || hasEmbeds || hasAttachments || newComponents != null) {
                    if (hasContent && RencordRegistry.MESSAGE_LOGGER in _state.value.enabledPlugins) {
                        val existingMsg = messageCache[cid]?.firstOrNull { it.id == id }
                            ?: _state.value.messages.firstOrNull { it.id == id }
                        val newContent = payload.optString("content")
                        if (existingMsg != null && existingMsg.content.isNotBlank() && existingMsg.content != newContent) {
                            _state.update { cur ->
                                val versions = cur.editHistory[id].orEmpty()
                                if (versions.lastOrNull() == existingMsg.content) cur
                                else cur.copy(
                                    editHistory = cur.editHistory +
                                        (id to (versions + existingMsg.content).takeLast(20))
                                )
                            }
                        }
                    }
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
                                attachments = if (hasAttachments) DiscordParsers.parseAttachments(payload.optJSONArray("attachments")) else m.attachments,
                                components = newComponents ?: m.components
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
                _state.update { cur ->
                    cur.copy(dmChannels = cur.dmChannels.map {
                        if (it.id == cid && it.lastMessageId == id) it.copy(preview = null) else it
                    })
                }
                if (RencordRegistry.MESSAGE_LOGGER in _state.value.enabledPlugins) {
                    _state.update { cur ->
                        cur.copy(deletedMessageIds = cur.deletedMessageIds + id)
                    }
                } else {
                    messageCache[cid]?.let { existing ->
                        messageCache[cid] = existing.filterNot { it.id == id }
                    }
                    if (_state.value.selectedChannel?.id == cid) {
                        _state.update { cur ->
                            cur.copy(messages = cur.messages.filterNot { it.id == id })
                        }
                    }
                }
            }
            "MESSAGE_DELETE_BULK" -> {
                val cid = payload.optString("channel_id")
                val idsArr = payload.optJSONArray("ids")
                val idSet = buildSet {
                    if (idsArr != null) {
                        for (i in 0 until idsArr.length()) {
                            idsArr.optString(i)?.takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                }
                if (cid.isNotBlank() && idSet.isNotEmpty()) {
                    if (RencordRegistry.MESSAGE_LOGGER in _state.value.enabledPlugins) {
                        _state.update { cur ->
                            cur.copy(deletedMessageIds = cur.deletedMessageIds + idSet)
                        }
                    } else {
                        messageCache[cid]?.let { existing ->
                            messageCache[cid] = existing.filterNot { it.id in idSet }
                        }
                        if (_state.value.selectedChannel?.id == cid) {
                            _state.update { cur ->
                                cur.copy(messages = cur.messages.filterNot { it.id in idSet })
                            }
                        }
                    }
                }
            }
            "CHANNEL_CREATE", "CHANNEL_UPDATE" -> {
                val ch = DiscordParsers.parseChannel(payload)
                if (ch.id.isNotBlank()) {
                    _state.update { cur ->
                        if (ch.type == 1 || ch.type == 3) {
                            val merged = mergeDm(cur.dmChannels.firstOrNull { it.id == ch.id }, ch)
                            val updatedDms = (listOf(merged) + cur.dmChannels.filterNot { it.id == ch.id })
                            cur.copy(
                                dmChannels = updatedDms,
                                selectedChannel = if (cur.selectedChannel?.id == ch.id) merged else cur.selectedChannel
                            )
                        } else if (!ch.guildId.isNullOrBlank()) {
                            val gid = ch.guildId
                            val existingList = cur.guildChannels[gid]
                            val nextMap = if (existingList != null) {
                                val updated = orderChannels(existingList.filterNot { it.id == ch.id } + ch)
                                cur.guildChannels + (gid to updated)
                            } else {
                                cur.guildChannels
                            }
                            cur.copy(
                                guildChannels = nextMap,
                                selectedChannel = if (cur.selectedChannel?.id == ch.id) ch else cur.selectedChannel
                            )
                        } else {
                            cur
                        }
                    }
                }
            }
            "CHANNEL_DELETE" -> {
                val cid = payload.optString("id")
                val gid = payload.optString("guild_id").takeIf { it.isNotBlank() }
                if (cid.isNotBlank()) {
                    messageCache.remove(cid)
                    _state.update { cur ->
                        val nextDms = cur.dmChannels.filterNot { it.id == cid }
                        val nextMap = if (gid != null && cur.guildChannels.containsKey(gid)) {
                            cur.guildChannels + (gid to cur.guildChannels[gid].orEmpty().filterNot { it.id == cid })
                        } else {
                            cur.guildChannels.mapValues { (_, list) -> list.filterNot { it.id == cid } }
                        }
                        cur.copy(
                            dmChannels = nextDms,
                            guildChannels = nextMap,
                            selectedChannel = if (cur.selectedChannel?.id == cid) null else cur.selectedChannel,
                            messages = if (cur.selectedChannel?.id == cid) emptyList() else cur.messages
                        )
                    }
                }
            }
            "GUILD_CREATE", "GUILD_UPDATE" -> {
                val gid = payload.optString("id")
                val gname = payload.optString("name")
                val gicon = payload.optString("icon").takeIf { it.isNotBlank() && !payload.isNull("icon") }
                if (gid.isNotBlank() && gname.isNotBlank()) {
                    val gObj = DiscordGuild(id = gid, name = gname, icon = gicon)
                    _state.update { cur ->
                        val exists = cur.guilds.any { it.id == gid }
                        val nextGuilds = if (exists) {
                            cur.guilds.map { if (it.id == gid) gObj else it }
                        } else {
                            cur.guilds + gObj
                        }
                        cur.copy(guilds = nextGuilds)
                    }
                }
            }
            "GUILD_DELETE" -> {
                val gid = payload.optString("id")
                if (gid.isNotBlank() && !payload.optBoolean("unavailable", false)) {
                    val lost = _state.value.guilds.firstOrNull { it.id == gid }
                    if (!selfLeftGuilds.remove(gid) && lost != null) showToast("You’re no longer in ${lost.name}")
                    _state.update { cur ->
                        val wasSelected = cur.selectedGuildId == gid
                        cur.copy(
                            guilds = cur.guilds.filterNot { it.id == gid },
                            guildChannels = cur.guildChannels - gid,
                            selectedGuildId = if (wasSelected) null else cur.selectedGuildId,
                            selectedChannel = if (wasSelected) null else cur.selectedChannel,
                            messages = if (wasSelected) emptyList() else cur.messages
                        )
                    }
                }
            }
            "EVENTS_DROPPED" -> {
                _state.value.selectedChannel?.let { openCh ->
                    refetchChannelSilently(openCh.id)
                }
            }
            "VOICE_STATUS" -> {
                val st = when (payload.optString("state")) {
                    "CONNECTED" -> VoiceStatus.CONNECTED
                    "SECURING" -> VoiceStatus.SECURING
                    "CONNECTING" -> VoiceStatus.CONNECTING
                    "ERROR" -> VoiceStatus.ERROR
                    else -> VoiceStatus.DISCONNECTED
                }
                val isE2ee = payload.optBoolean("dave_e2ee", false)
                if (st == VoiceStatus.CONNECTED) {
                    val cur = _state.value
                    if (cur.voiceConnectedAtMs == null) {
                        _state.update { it.copy(voiceConnectedAtMs = System.currentTimeMillis()) }
                    }
                    voiceAudioEngine.start(cur.voiceSelfMute, cur.voiceSelfDeaf)
                    cur.activeVoiceChannel?.let { ch ->
                        VoiceForegroundService.startOrUpdate(
                            context = getApplication(),
                            channelName = ch.displayName,
                            guildName = cur.activeVoiceGuildName,
                            muted = cur.voiceSelfMute,
                            mediaProjection = cur.voiceScreenShareEnabled,
                            camera = cur.voiceCameraEnabled
                        )
                    }
                } else if (st == VoiceStatus.DISCONNECTED || st == VoiceStatus.ERROR) {
                    voiceAudioEngine.stop()
                    videoStreamEngine.stop()
                    VoiceForegroundService.stop(getApplication())
                }
                _state.update {
                    val dropped = st == VoiceStatus.DISCONNECTED || st == VoiceStatus.ERROR
                    it.copy(
                        voiceStatus = st,
                        voiceDaveE2ee = if (st == VoiceStatus.CONNECTED) isE2ee else false,
                        voiceCameraEnabled = if (dropped) false else it.voiceCameraEnabled,
                        voiceScreenShareEnabled = if (dropped) false else it.voiceScreenShareEnabled,
                        voiceActiveStreamKey = if (dropped) null else it.voiceActiveStreamKey,
                        voiceVideoSsrcToUser = if (dropped) emptyMap() else it.voiceVideoSsrcToUser,
                        voiceActiveVideoSsrcs = if (dropped) emptyList() else it.voiceActiveVideoSsrcs,
                        voiceSpotlightTarget = if (dropped) null else it.voiceSpotlightTarget,
                        voiceFullscreenTarget = if (dropped) null else it.voiceFullscreenTarget,
                        errorMessage = if (st == VoiceStatus.ERROR) payload.optString("reason", "Voice connection failed") else it.errorMessage
                    )
                }
            }
            "CALL_CREATE", "CALL_UPDATE" -> {
                val cid = payload.optString("channel_id")
                val ringing = payload.optJSONArray("ringing")
                val myId = _state.value.currentUser?.id
                var isRingingMe = false
                if (ringing != null && myId != null) {
                    for (i in 0 until ringing.length()) {
                        if (ringing.optString(i) == myId) {
                            isRingingMe = true
                            break
                        }
                    }
                }
                if (cid.isNotBlank() && isRingingMe && _state.value.activeVoiceChannel?.id != cid) {
                    val dm = _state.value.dmChannels.firstOrNull { it.id == cid }
                    val caller = dm?.recipients?.firstOrNull()
                    val callerLabel = dm?.displayName ?: caller?.displayName ?: "Direct Call"
                    val wasAlreadyRinging = _state.value.incomingCall?.channelId == cid
                    _state.update { s ->
                        s.copy(
                            incomingCall = IncomingDmCall(
                                channelId = cid,
                                callerName = callerLabel,
                                callerAvatarUrl = caller?.avatarUrl
                            )
                        )
                    }
                    if (!wasAlreadyRinging) {
                        startIncomingRingtone()
                        if (!isAppInForeground && _state.value.notificationsEnabled) {
                            NotificationHelper.showIncomingCallNotification(getApplication(), cid, callerLabel)
                        }
                    }
                } else if (cid.isNotBlank() && !isRingingMe && _state.value.incomingCall?.channelId == cid) {
                    stopIncomingRingtone()
                    _state.update { it.copy(incomingCall = null) }
                }
            }
            "CALL_DELETE" -> {
                val cid = payload.optString("channel_id")
                if (cid.isNotBlank() && _state.value.incomingCall?.channelId == cid) {
                    stopIncomingRingtone()
                    _state.update { it.copy(incomingCall = null) }
                }
            }
            "VOICE_VIDEO_SSRC" -> {
                val uid = payload.optString("user_id")
                val ssrc = payload.optLong("ssrc", 0L).toInt()
                if (uid.isNotBlank()) {
                    _state.update { cur ->
                        val next = cur.voiceVideoSsrcToUser.toMutableMap()
                        if (ssrc == 0) {
                            next.entries.removeIf { it.value == uid }
                        } else {
                            next[ssrc] = uid
                        }
                        cur.copy(voiceVideoSsrcToUser = next)
                    }
                }
            }
            "VOICE_STATE_UPDATE" -> {
                val uid = payload.optString("user_id")
                val cid = if (payload.has("channel_id") && !payload.isNull("channel_id")) payload.optString("channel_id") else null
                val gid = if (payload.has("guild_id") && !payload.isNull("guild_id")) payload.optString("guild_id") else null
                val selfMute = payload.optBoolean("self_mute", false) || payload.optBoolean("mute", false)
                val selfDeaf = payload.optBoolean("self_deaf", false) || payload.optBoolean("deaf", false)
                val selfVideo = payload.optBoolean("self_video", false)
                val selfStream = payload.optBoolean("self_stream", false)
                val suppress = payload.optBoolean("suppress", false)
                val rtsTs = if (payload.has("request_to_speak_timestamp") && !payload.isNull("request_to_speak_timestamp")) {
                    payload.optString("request_to_speak_timestamp").takeIf { it.isNotBlank() }
                } else null
                val memberUser = payload.optJSONObject("member")?.optJSONObject("user")?.let { DiscordParsers.parseUser(it) }
                rememberUser(memberUser)
                val knownUser = memberUser
                    ?: (if (uid == _state.value.currentUser?.id) _state.value.currentUser else null)
                    ?: userCache[uid]

                _state.update { cur ->
                    val nextMap = cur.voiceParticipants.mapValues { (_, list) ->
                        list.filterNot { it.userId == uid }
                    }.filterValues { it.isNotEmpty() }.toMutableMap()

                    if (!cid.isNullOrBlank()) {
                        val participant = VoiceParticipant(
                            userId = uid,
                            channelId = cid,
                            guildId = gid,
                            displayName = knownUser?.displayName ?: "User ${uid.takeLast(4)}",
                            avatarUrl = knownUser?.avatarUrl,
                            selfMute = selfMute,
                            selfDeaf = selfDeaf,
                            selfVideo = selfVideo,
                            selfStream = selfStream,
                            suppress = suppress,
                            requestToSpeakTimestamp = rtsTs
                        )
                        val existing = nextMap[cid].orEmpty()
                        nextMap[cid] = existing + participant
                    }
                    val selfLeft = uid == cur.currentUser?.id && cid.isNullOrBlank()
                    if (selfLeft) {
                        voiceAudioEngine.stop()
                        VoiceForegroundService.stop(getApplication())
                        cur.copy(
                            voiceParticipants = nextMap,
                            activeVoiceChannel = null,
                            activeVoiceGuildName = null,
                            voiceStatus = VoiceStatus.DISCONNECTED,
                            voiceDaveE2ee = false,
                            voicePttPressed = false,
                            voicePingMs = -1,
                            voiceTxPackets = 0L,
                            voiceRxPackets = 0L,
                            showVoiceSheet = false
                        )
                    } else {
                        cur.copy(voiceParticipants = nextMap)
                    }
                }
            }
            "STREAM_CREATE" -> {
                val sk = payload.optString("stream_key")
                val myId = _state.value.currentUser?.id
                if (sk.isNotBlank() && myId != null && sk.endsWith(":$myId")) {
                    _state.update { it.copy(voiceActiveStreamKey = sk) }
                }
            }
            "VOICE_CHANNEL_EFFECT_SEND" -> {
                val cur = _state.value
                val soundId = payload.optString("sound_id")
                // Emoji-only reactions arrive on the same event without a sound_id.
                if (soundId.isNotBlank() &&
                    payload.optString("channel_id") == cur.activeVoiceChannel?.id &&
                    !cur.voiceSelfDeaf
                ) {
                    val volume = payload.optDouble("sound_volume", 1.0).toFloat().coerceIn(0f, 1f)
                    SoundboardPlayer.play(soundId, volume)
                }
            }
            "VOICE_SPEAKING" -> {
                val uid = payload.optString("user_id")
                val ssrc = payload.optInt("ssrc", 0)
                val speaking = payload.optInt("speaking", 0) != 0
                if (uid.isNotBlank()) {
                    if (ssrc != 0) {
                        voiceAudioEngine.registerSsrcUser(ssrc, uid)
                    }
                    _state.update { cur ->
                        val nextMap = cur.voiceParticipants.mapValues { (_, list) ->
                            list.map { p -> if (p.userId == uid) p.copy(speaking = speaking) else p }
                        }
                        cur.copy(voiceParticipants = nextMap)
                    }
                }
            }
            "VOICE_STATS" -> {
                val ping = payload.optInt("ping_ms", -1)
                val tx = payload.optLong("tx_packets", 0L)
                val rx = payload.optLong("rx_packets", 0L)
                _state.update { cur ->
                    cur.copy(
                        voicePingMs = if (ping >= 0) ping else cur.voicePingMs,
                        voiceTxPackets = tx,
                        voiceRxPackets = rx
                    )
                }
            }
            "TYPING_START" -> {
                val cid = payload.optString("channel_id")
                val uid = payload.optString("user_id")
                if (_state.value.selectedChannel?.id == cid && uid != _state.value.currentUser?.id) {
                    val memberUser = payload.optJSONObject("member")?.optJSONObject("user")?.let { DiscordParsers.parseUser(it) }
                    rememberUser(memberUser)
                    val resolved = memberUser
                        ?: userCache[uid]
                        ?: _state.value.selectedChannel?.recipients?.firstOrNull { it.id == uid }
                    val name = resolved?.displayName ?: "Someone"
                    val roles = payload.optJSONObject("member")?.optJSONArray("roles")
                    val roleIds = (0 until (roles?.length() ?: 0)).map { roles!!.optString(it) }.toSet()
                    _state.update { cur ->
                        cur.copy(
                            typingRoles = cur.typingRoles + (name to roleIds),
                            typingUsers = cur.typingUsers + (name to System.currentTimeMillis()),
                            typingAvatars = if (resolved != null) cur.typingAvatars + (name to resolved) else cur.typingAvatars - name
                        )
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

                fun applyReaction(src: List<DiscordMessage>): List<DiscordMessage> = src.map { m ->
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

                if (_state.value.selectedChannel?.id == cid) {
                    _state.update { cur ->
                        val updated = applyReaction(cur.messages)
                        messageCache[cid] = updated
                        cur.copy(messages = updated)
                    }
                } else {
                    messageCache[cid]?.let { cached ->
                        messageCache[cid] = applyReaction(cached)
                    }
                }
            }
        }
    }

    // Same layout as the initial load in rust-core get_guild_channels.
    private fun orderChannels(all: List<DiscordChannel>): List<DiscordChannel> {
        val byPosition = compareBy<DiscordChannel>({ it.isVoice }, { it.position })
        val categories = all.filter { it.isCategory }.sortedBy { it.position }
        val categoryIds = categories.mapTo(HashSet()) { it.id }
        val loose = all.filter { !it.isCategory && it.parentId !in categoryIds }.sortedWith(byPosition)
        return loose + categories.flatMap { cat ->
            listOf(cat) + all.filter { !it.isCategory && it.parentId == cat.id }.sortedWith(byPosition)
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
                        if (s.selectedChannel?.id == channelId && !s.viewingHistory) {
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
        videoStreamEngine.stop()
        voiceAudioEngine.stop()
        VoiceForegroundService.stop(getApplication())
        stopIncomingRingtone()
        RemoteVideoHub.onActiveSsrcsChanged = null
        VoiceForegroundService.unregisterCallbacks(this)
        scheduledJobs.values.forEach { it.cancel() }
        scheduledJobs.clear()
        pollJob?.cancel()
        channelLoadJob?.cancel()
        olderMessagesJob?.cancel()
    }
}
