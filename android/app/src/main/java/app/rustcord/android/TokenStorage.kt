package app.rustcord.android

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class TokenStorage(context: Context) {
    private val securePrefs: SharedPreferences? = createSecurePrefs(context)

    val isSecureStorageAvailable: Boolean
        get() = securePrefs != null

    private fun createSecurePrefs(context: Context): SharedPreferences? {
        fun build(): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                "rustcord_secure_prefs",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
        return runCatching { build() }.getOrElse {
            // Recover once from corrupted Keystore / backup-restored encrypted prefs
            runCatching {
                context.deleteSharedPreferences("rustcord_secure_prefs")
                build()
            }.getOrNull()
        }
    }

    private val settingsPrefs: SharedPreferences =
        context.getSharedPreferences("rustcord_settings_prefs", Context.MODE_PRIVATE)

    init {
        // Immediately purge any legacy unencrypted offline message cache on startup.
        val legacyKeys = settingsPrefs.all.keys.filter { it.startsWith("offline_ch_") }
        if (legacyKeys.isNotEmpty()) {
            settingsPrefs.edit().apply { legacyKeys.forEach { remove(it) } }.apply()
        }
    }

    @Volatile
    private var inMemoryToken: String? = null

    @Volatile
    private var inMemoryAccounts: List<SavedAccount> = emptyList()

    fun saveToken(token: String) {
        inMemoryToken = token
        securePrefs?.edit()?.putString("discord_token", token)?.apply()
    }

    fun loadToken(): String? =
        securePrefs?.getString("discord_token", null)?.takeIf { it.isNotBlank() }
            ?: inMemoryToken?.takeIf { it.isNotBlank() }

    fun clearToken() {
        inMemoryToken = null
        securePrefs?.edit()?.remove("discord_token")?.apply()
    }

    fun isCompactMode(): Boolean = settingsPrefs.getBoolean("compact_mode", false)
    fun setCompactMode(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("compact_mode", enabled).apply()
    }

    fun getThemeMode(): String = settingsPrefs.getString("theme_mode", "dark") ?: "dark"
    fun setThemeMode(mode: String) {
        settingsPrefs.edit().putString("theme_mode", mode).apply()
    }

    fun getAccentColor(): String = settingsPrefs.getString("accent_color", "blurple") ?: "blurple"
    fun setAccentColor(accent: String) {
        settingsPrefs.edit().putString("accent_color", accent).apply()
    }

    fun getFontScale(): Float = settingsPrefs.getFloat("font_scale", 1.0f).coerceIn(0.85f, 1.25f)
    fun setFontScale(scale: Float) {
        settingsPrefs.edit().putFloat("font_scale", scale.coerceIn(0.85f, 1.25f)).apply()
    }

    fun getMessageDensity(): String = settingsPrefs.getString("message_density", "cozy") ?: "cozy"
    fun setMessageDensity(density: String) {
        settingsPrefs.edit().putString("message_density", density).apply()
    }

    fun getAvatarShape(): String = settingsPrefs.getString("avatar_shape", "circle") ?: "circle"
    fun setAvatarShape(shape: String) {
        settingsPrefs.edit().putString("avatar_shape", shape).apply()
    }

    fun isUse24HourTime(): Boolean = settingsPrefs.getBoolean("use_24h_time", true)
    fun setUse24HourTime(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("use_24h_time", enabled).apply()
    }

    fun isHighlightMentions(): Boolean = settingsPrefs.getBoolean("highlight_mentions", true)
    fun setHighlightMentions(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("highlight_mentions", enabled).apply()
    }

    fun isShowEmbeds(): Boolean = settingsPrefs.getBoolean("show_embeds", true)
    fun setShowEmbeds(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("show_embeds", enabled).apply()
    }

    fun isShowTypingIndicators(): Boolean = settingsPrefs.getBoolean("show_typing_indicators", true)
    fun setShowTypingIndicators(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("show_typing_indicators", enabled).apply()
    }

    fun isSendTypingIndicator(): Boolean = settingsPrefs.getBoolean("send_typing_indicator", true)
    fun setSendTypingIndicator(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("send_typing_indicator", enabled).apply()
    }

    fun isConfirmBeforeDelete(): Boolean = settingsPrefs.getBoolean("confirm_before_delete", true)
    fun setConfirmBeforeDelete(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("confirm_before_delete", enabled).apply()
    }

    fun isDeveloperMode(): Boolean = settingsPrefs.getBoolean("developer_mode", false)
    fun setDeveloperMode(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("developer_mode", enabled).apply()
    }

    fun isSoundEffectsEnabled(): Boolean = settingsPrefs.getBoolean("sound_effects", true)
    fun setSoundEffectsEnabled(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("sound_effects", enabled).apply()
    }

    fun isAutoPlayVideos(): Boolean = settingsPrefs.getBoolean("autoplay_videos", true)
    fun setAutoPlayVideos(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("autoplay_videos", enabled).apply()
    }

    fun isShowMediaPreviews(): Boolean = settingsPrefs.getBoolean("show_media_previews", true)
    fun setShowMediaPreviews(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("show_media_previews", enabled).apply()
    }

    fun getVoiceVadThreshold(): Float = settingsPrefs.getFloat("voice_vad_threshold", 220f).coerceIn(80f, 800f)
    fun setVoiceVadThreshold(value: Float) {
        settingsPrefs.edit().putFloat("voice_vad_threshold", value.coerceIn(80f, 800f)).apply()
    }

    fun getVoiceBitrateKbps(): Int = settingsPrefs.getInt("voice_bitrate_kbps", 64).coerceIn(32, 96)
    fun setVoiceBitrateKbps(kbps: Int) {
        settingsPrefs.edit().putInt("voice_bitrate_kbps", kbps.coerceIn(32, 96)).apply()
    }

    fun isAutoMuteOnVoiceJoin(): Boolean = settingsPrefs.getBoolean("auto_mute_voice_join", false)
    fun setAutoMuteOnVoiceJoin(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("auto_mute_voice_join", enabled).apply()
    }

    fun loadBookmarks(): List<BookmarkedMessage> {
        val raw = settingsPrefs.getString("bookmarks_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                BookmarkedMessage(
                    messageId = o.optString("messageId"),
                    channelId = o.optString("channelId"),
                    channelName = o.optString("channelName"),
                    guildId = o.optString("guildId").takeIf { it.isNotBlank() },
                    authorName = o.optString("authorName"),
                    authorAvatarUrl = o.optString("authorAvatarUrl").takeIf { it.isNotBlank() },
                    content = o.optString("content"),
                    timestamp = o.optString("timestamp")
                )
            }
        }.getOrElse { emptyList() }
    }

    fun saveBookmarks(list: List<BookmarkedMessage>) {
        val arr = JSONArray()
        list.take(100).forEach { b ->
            arr.put(
                JSONObject().apply {
                    put("messageId", b.messageId)
                    put("channelId", b.channelId)
                    put("channelName", b.channelName)
                    put("guildId", b.guildId ?: "")
                    put("authorName", b.authorName)
                    put("authorAvatarUrl", b.authorAvatarUrl ?: "")
                    put("content", b.content)
                    put("timestamp", b.timestamp)
                }
            )
        }
        settingsPrefs.edit().putString("bookmarks_json", arr.toString()).apply()
    }

    fun loadRecentEmojis(): List<String> {
        val raw = settingsPrefs.getString("recent_emojis", null)
        if (raw.isNullOrBlank()) {
            return listOf("😂", "🔥", "❤️", "👍", "😭", "💀", "✨", "🎉", "👀", "🤝", "🙏", "😎")
        }
        return raw.split(",").filter { it.isNotBlank() }.take(18)
    }

    fun saveRecentEmojis(list: List<String>) {
        settingsPrefs.edit().putString("recent_emojis", list.distinct().take(18).joinToString(",")).apply()
    }

    fun isRememberLastChannel(): Boolean = settingsPrefs.getBoolean("remember_last_channel", true)
    fun setRememberLastChannel(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("remember_last_channel", enabled).apply()
    }


    fun getGradientThemeId(): Int = settingsPrefs.getInt("gradient_theme_id", -1)
    fun setGradientThemeId(id: Int) {
        settingsPrefs.edit().putInt("gradient_theme_id", id).apply()
    }

    fun getUiTheme(): String = settingsPrefs.getString("ui_theme", "classic") ?: "classic"
    fun setUiTheme(theme: String) {
        settingsPrefs.edit().putString("ui_theme", theme).apply()
    }

    fun getSaturation(): Float = settingsPrefs.getFloat("saturation", 1.0f).coerceIn(0.0f, 1.0f)
    fun setSaturation(value: Float) {
        settingsPrefs.edit().putFloat("saturation", value.coerceIn(0.0f, 1.0f)).apply()
    }

    fun isHighContrast(): Boolean = settingsPrefs.getBoolean("high_contrast", false)
    fun setHighContrast(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("high_contrast", enabled).apply()
    }

    fun isReducedMotion(): Boolean = settingsPrefs.getBoolean("reduced_motion", false)
    fun setReducedMotion(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("reduced_motion", enabled).apply()
    }

    fun getRoleColorMode(): String = settingsPrefs.getString("role_color_mode", "name") ?: "name"
    fun setRoleColorMode(mode: String) {
        settingsPrefs.edit().putString("role_color_mode", mode).apply()
    }

    fun getEnabledRencordPlugins(): Set<String> {
        val raw = settingsPrefs.getString("rencord_plugins_csv", null)
            ?: return RencordRegistry.DEFAULT_ENABLED_IDS
        if (raw.isBlank()) return emptySet()
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun setEnabledRencordPlugins(ids: Set<String>) {
        settingsPrefs.edit().putString("rencord_plugins_csv", ids.sorted().joinToString(",")).apply()
    }

    fun getTextReplaceRules(): String = settingsPrefs.getString("text_replace_rules", "").orEmpty()
    fun setTextReplaceRules(raw: String) {
        settingsPrefs.edit().putString("text_replace_rules", raw).apply()
    }

    fun isStreamerMode(): Boolean = settingsPrefs.getBoolean("streamer_mode", false)
    fun setStreamerMode(enabled: Boolean) {
        settingsPrefs.edit().putBoolean("streamer_mode", enabled).apply()
    }

    fun exportSettingsJson(userId: String? = null): String {
        val root = JSONObject()
        root.put("app", "RustCord-Android")
        root.put("version", 1)
        val s = JSONObject().apply {
            put("themeMode", getThemeMode())
            put("accentColor", getAccentColor())
            put("compactMode", isCompactMode())
            put("fontScale", getFontScale().toDouble())
            put("messageDensity", getMessageDensity())
            put("avatarShape", getAvatarShape())
            put("use24HourTime", isUse24HourTime())
            put("highlightMentions", isHighlightMentions())
            put("showEmbeds", isShowEmbeds())
            put("showTypingIndicators", isShowTypingIndicators())
            put("sendTypingIndicator", isSendTypingIndicator())
            put("confirmBeforeDelete", isConfirmBeforeDelete())
            put("developerMode", isDeveloperMode())
            put("soundEffectsEnabled", isSoundEffectsEnabled())
            put("autoPlayVideos", isAutoPlayVideos())
            put("showMediaPreviews", isShowMediaPreviews())
            put("voiceVadThreshold", getVoiceVadThreshold().toDouble())
            put("voiceBitrateKbps", getVoiceBitrateKbps())
            put("autoMuteOnVoiceJoin", isAutoMuteOnVoiceJoin())
            put("rememberLastChannel", isRememberLastChannel())
            put("streamerMode", isStreamerMode())
            put("gradientThemeId", getGradientThemeId())
            put("uiTheme", getUiTheme())
            put("saturation", getSaturation().toDouble())
            put("highContrast", isHighContrast())
            put("reducedMotion", isReducedMotion())
            put("roleColorMode", getRoleColorMode())
            put("rencordPlugins", JSONArray(getEnabledRencordPlugins().sorted()))
            put("textReplaceRules", getTextReplaceRules())
        }
        root.put("settings", s)
        val emojisArr = JSONArray()
        loadRecentEmojis().forEach { emojisArr.put(it) }
        root.put("recentEmojis", emojisArr)
        val favsArr = JSONArray()
        loadFavoriteChannels(userId).forEach { f ->
            favsArr.put(
                JSONObject().apply {
                    put("channelId", f.channelId)
                    put("guildId", f.guildId ?: "")
                    put("name", f.name)
                    put("isDm", f.isDm)
                    put("isVoice", f.isVoice)
                    put("isForum", f.isForum)
                }
            )
        }
        root.put("favoriteChannels", favsArr)
        return root.toString(2)
    }

    fun importSettingsJson(rawJson: String, userId: String? = null): Result<Int> = runCatching {
        val root = JSONObject(rawJson.trim())
        val s = root.optJSONObject("settings") ?: root
        var applied = 0
        if (s.has("themeMode")) { setThemeMode(s.optString("themeMode", "dark")); applied++ }
        if (s.has("accentColor")) { setAccentColor(s.optString("accentColor", "blurple")); applied++ }
        if (s.has("compactMode")) { setCompactMode(s.optBoolean("compactMode", false)); applied++ }
        if (s.has("fontScale")) { setFontScale(s.optDouble("fontScale", 1.0).toFloat().coerceIn(0.85f, 1.35f)); applied++ }
        if (s.has("messageDensity")) { setMessageDensity(s.optString("messageDensity", "cozy")); applied++ }
        if (s.has("avatarShape")) { setAvatarShape(s.optString("avatarShape", "circle")); applied++ }
        if (s.has("use24HourTime")) { setUse24HourTime(s.optBoolean("use24HourTime", true)); applied++ }
        if (s.has("highlightMentions")) { setHighlightMentions(s.optBoolean("highlightMentions", true)); applied++ }
        if (s.has("showEmbeds")) { setShowEmbeds(s.optBoolean("showEmbeds", true)); applied++ }
        if (s.has("showTypingIndicators")) { setShowTypingIndicators(s.optBoolean("showTypingIndicators", true)); applied++ }
        if (s.has("sendTypingIndicator")) { setSendTypingIndicator(s.optBoolean("sendTypingIndicator", true)); applied++ }
        if (s.has("confirmBeforeDelete")) { setConfirmBeforeDelete(s.optBoolean("confirmBeforeDelete", true)); applied++ }
        if (s.has("developerMode")) { setDeveloperMode(s.optBoolean("developerMode", false)); applied++ }
        if (s.has("soundEffectsEnabled")) { setSoundEffectsEnabled(s.optBoolean("soundEffectsEnabled", true)); applied++ }
        if (s.has("autoPlayVideos")) { setAutoPlayVideos(s.optBoolean("autoPlayVideos", true)); applied++ }
        if (s.has("showMediaPreviews")) { setShowMediaPreviews(s.optBoolean("showMediaPreviews", true)); applied++ }
        if (s.has("voiceVadThreshold")) { setVoiceVadThreshold(s.optDouble("voiceVadThreshold", 220.0).toFloat().coerceIn(80f, 800f)); applied++ }
        if (s.has("voiceBitrateKbps")) { setVoiceBitrateKbps(s.optInt("voiceBitrateKbps", 64).coerceIn(32, 96)); applied++ }
        if (s.has("autoMuteOnVoiceJoin")) { setAutoMuteOnVoiceJoin(s.optBoolean("autoMuteOnVoiceJoin", false)); applied++ }
        if (s.has("rememberLastChannel")) { setRememberLastChannel(s.optBoolean("rememberLastChannel", true)); applied++ }
        if (s.has("streamerMode")) { setStreamerMode(s.optBoolean("streamerMode", false)); applied++ }
        if (s.has("gradientThemeId")) { setGradientThemeId(s.optInt("gradientThemeId", -1)); applied++ }
        if (s.has("uiTheme")) { setUiTheme(s.optString("uiTheme", "classic")); applied++ }
        if (s.has("saturation")) { setSaturation(s.optDouble("saturation", 1.0).toFloat()); applied++ }
        if (s.has("highContrast")) { setHighContrast(s.optBoolean("highContrast", false)); applied++ }
        if (s.has("reducedMotion")) { setReducedMotion(s.optBoolean("reducedMotion", false)); applied++ }
        if (s.has("roleColorMode")) { setRoleColorMode(s.optString("roleColorMode", "name")); applied++ }
        if (s.has("textReplaceRules")) { setTextReplaceRules(s.optString("textReplaceRules")); applied++ }
        s.optJSONArray("rencordPlugins")?.let { arr ->
            val set = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { id -> id.isNotBlank() } }.toSet()
            setEnabledRencordPlugins(set)
            applied++
        }

        root.optJSONArray("recentEmojis")?.let { arr ->
            val list = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { e -> e.isNotBlank() } }
            if (list.isNotEmpty()) {
                saveRecentEmojis(list)
                applied++
            }
        }
        root.optJSONArray("favoriteChannels")?.let { arr ->
            val list = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val cid = o.optString("channelId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                FavoriteChannel(
                    channelId = cid,
                    guildId = o.optString("guildId").takeIf { it.isNotBlank() },
                    name = o.optString("name", "channel"),
                    isDm = o.optBoolean("isDm", false),
                    isVoice = o.optBoolean("isVoice", false),
                    isForum = o.optBoolean("isForum", false)
                )
            }
            if (list.isNotEmpty()) {
                saveFavoriteChannels(list, userId)
                applied++
            }
        }
        if (applied == 0) error("No recognized RustCord settings found in JSON")
        applied
    }

    fun saveLastChannel(userId: String, guildId: String?, channelId: String) {
        settingsPrefs.edit()
            .putString("last_guild_$userId", guildId ?: "")
            .putString("last_channel_$userId", channelId)
            .apply()
    }

    fun loadLastChannel(userId: String): Pair<String?, String>? {
        val cid = settingsPrefs.getString("last_channel_$userId", null)?.takeIf { it.isNotBlank() }
            ?: return null
        val gid = settingsPrefs.getString("last_guild_$userId", null)?.takeIf { it.isNotBlank() }
        return gid to cid
    }

    fun loadFavoriteChannels(userId: String? = null): List<FavoriteChannel> {
        val key = if (!userId.isNullOrBlank()) "favorite_channels_$userId" else "favorite_channels_json"
        val raw = settingsPrefs.getString(key, null)
            ?: settingsPrefs.getString("favorite_channels_json", null)
            ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val cid = o.optString("channelId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                FavoriteChannel(
                    channelId = cid,
                    guildId = o.optString("guildId").takeIf { it.isNotBlank() },
                    name = o.optString("name", "channel"),
                    isDm = o.optBoolean("isDm", false),
                    isVoice = o.optBoolean("isVoice", false),
                    isForum = o.optBoolean("isForum", false)
                )
            }
        }.getOrElse { emptyList() }
    }

    fun saveFavoriteChannels(list: List<FavoriteChannel>, userId: String? = null) {
        val arr = JSONArray()
        list.take(50).forEach { f ->
            arr.put(
                JSONObject().apply {
                    put("channelId", f.channelId)
                    put("guildId", f.guildId ?: "")
                    put("name", f.name)
                    put("isDm", f.isDm)
                    put("isVoice", f.isVoice)
                    put("isForum", f.isForum)
                }
            )
        }
        val key = if (!userId.isNullOrBlank()) "favorite_channels_$userId" else "favorite_channels_json"
        settingsPrefs.edit().putString(key, arr.toString()).apply()
    }

    fun loadSavedAccounts(): List<SavedAccount> {
        val raw = securePrefs?.getString("saved_accounts_json", null)
            ?: return inMemoryAccounts
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val uid = o.optString("userId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val tok = o.optString("token").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                SavedAccount(
                    userId = uid,
                    username = o.optString("username"),
                    displayName = o.optString("displayName", o.optString("username")),
                    avatarUrl = o.optString("avatarUrl").takeIf { it.isNotBlank() },
                    token = tok
                )
            }
        }.getOrElse { emptyList() }
    }

    fun upsertSavedAccount(account: SavedAccount): List<SavedAccount> {
        val updated = (listOf(account) + loadSavedAccounts().filterNot { it.userId == account.userId }).take(10)
        saveSavedAccounts(updated)
        return updated
    }

    fun removeSavedAccount(userId: String): List<SavedAccount> {
        val updated = loadSavedAccounts().filterNot { it.userId == userId }
        saveSavedAccounts(updated)
        return updated
    }

    private fun saveSavedAccounts(list: List<SavedAccount>) {
        inMemoryAccounts = list
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject().apply {
                    put("userId", a.userId)
                    put("username", a.username)
                    put("displayName", a.displayName)
                    put("avatarUrl", a.avatarUrl ?: "")
                    put("token", a.token)
                }
            )
        }
        securePrefs?.edit()?.putString("saved_accounts_json", arr.toString())?.apply()
    }

    fun getPinnedDmIds(): Set<String> =
        settingsPrefs.getStringSet("pinned_dm_ids", emptySet())?.toSet() ?: emptySet()

    fun setPinnedDmIds(ids: Set<String>) {
        settingsPrefs.edit().putStringSet("pinned_dm_ids", ids).apply()
    }

    fun getMutedGuildIds(): Set<String> =
        settingsPrefs.getStringSet("muted_guild_ids", emptySet())?.toSet() ?: emptySet()

    fun setMutedGuildIds(ids: Set<String>) {
        settingsPrefs.edit().putStringSet("muted_guild_ids", ids).apply()
    }

    fun getFavoriteGifs(): List<GifSearchResult> {
        val raw = settingsPrefs.getString("favorite_gifs_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val url = o.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                GifSearchResult(
                    id = o.optString("id", url.hashCode().toString()),
                    title = o.optString("title", "GIF"),
                    url = url,
                    previewUrl = o.optString("previewUrl", url)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveFavoriteGifs(list: List<GifSearchResult>) {
        val arr = JSONArray()
        list.take(60).forEach { g ->
            arr.put(JSONObject().apply {
                put("id", g.id)
                put("title", g.title)
                put("url", g.url)
                put("previewUrl", g.previewUrl)
            })
        }
        settingsPrefs.edit().putString("favorite_gifs_json", arr.toString()).apply()
    }

    fun getFriendNicknames(): Map<String, String> {
        val raw = settingsPrefs.getString("friend_nicknames_json", null) ?: return emptyMap()
        return runCatching {
            val o = JSONObject(raw)
            val map = mutableMapOf<String, String>()
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = o.optString(k)
                if (v.isNotBlank()) map[k] = v
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun saveFriendNicknames(map: Map<String, String>) {
        val o = JSONObject()
        map.forEach { (k, v) -> if (v.isNotBlank()) o.put(k, v) }
        settingsPrefs.edit().putString("friend_nicknames_json", o.toString()).apply()
    }

    fun getServerFolders(): List<ServerFolder> {
        val raw = settingsPrefs.getString("server_folders_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val name = o.optString("name", "Folder")
                val color = o.optLong("colorHex", 0xFF5865F2L)
                val gArr = o.optJSONArray("guildIds") ?: JSONArray()
                val gids = (0 until gArr.length()).mapNotNull { j -> gArr.optString(j).takeIf { it.isNotBlank() } }
                ServerFolder(id = id, name = name, colorHex = color, guildIds = gids)
            }
        }.getOrDefault(emptyList())
    }

    fun saveServerFolders(folders: List<ServerFolder>) {
        val arr = JSONArray()
        folders.forEach { f ->
            arr.put(JSONObject().apply {
                put("id", f.id)
                put("name", f.name)
                put("colorHex", f.colorHex)
                put("guildIds", JSONArray(f.guildIds))
            })
        }
        settingsPrefs.edit().putString("server_folders_json", arr.toString()).apply()
    }

    fun getQuickSnippets(): List<QuickSnippet> {
        val raw = settingsPrefs.getString("quick_snippets_json", null)
        if (raw == null) {
            return listOf(
                QuickSnippet("def_shrug", "shrug", "¯\\_(ツ)_/¯"),
                QuickSnippet("def_flip", "tableflip", "(╯°□°)╯︵ ┻━┻"),
                QuickSnippet("def_unflip", "unflip", "┬─┬ノ( º _ ºノ)"),
                QuickSnippet("def_lenny", "lenny", "( ͡° ͜ʖ ͡°)")
            )
        }
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val trigger = o.optString("trigger").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val text = o.optString("text").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                QuickSnippet(id = id, trigger = trigger, text = text)
            }
        }.getOrDefault(emptyList())
    }

    fun saveQuickSnippets(snippets: List<QuickSnippet>) {
        val arr = JSONArray()
        snippets.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("trigger", s.trigger)
                put("text", s.text)
            })
        }
        settingsPrefs.edit().putString("quick_snippets_json", arr.toString()).apply()
    }

    fun isNoiseSuppressionEnabled(): Boolean = settingsPrefs.getBoolean("voice_ns", true)
    fun setNoiseSuppressionEnabled(enabled: Boolean) { settingsPrefs.edit().putBoolean("voice_ns", enabled).apply() }

    fun isEchoCancellationEnabled(): Boolean = settingsPrefs.getBoolean("voice_aec", true)
    fun setEchoCancellationEnabled(enabled: Boolean) { settingsPrefs.edit().putBoolean("voice_aec", enabled).apply() }

    fun isAutoGainControlEnabled(): Boolean = settingsPrefs.getBoolean("voice_agc", true)
    fun setAutoGainControlEnabled(enabled: Boolean) { settingsPrefs.edit().putBoolean("voice_agc", enabled).apply() }

    fun isNotificationsEnabled(): Boolean = settingsPrefs.getBoolean("notifications_enabled", true)
    fun setNotificationsEnabled(enabled: Boolean) { settingsPrefs.edit().putBoolean("notifications_enabled", enabled).apply() }

    fun saveChannelMessagesCache(userId: String?, channelId: String, messages: List<DiscordMessage>) {
        val uid = userId?.takeIf { it.isNotBlank() } ?: return
        val prefs = securePrefs ?: return
        val arr = JSONArray()
        messages.takeLast(25).forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id)
                put("channel_id", m.channelId)
                put("content", m.content)
                put("timestamp", m.timestamp)
                put("author_id", m.author.id)
                put("author_username", m.author.username)
                put("author_global", m.author.globalName ?: "")
                put("author_avatar", m.author.avatar ?: "")
                put("author_bot", m.author.bot)
            })
        }
        prefs.edit().putString("offline_ch_${uid}_$channelId", arr.toString()).apply()
    }

    fun loadChannelMessagesCache(userId: String?, channelId: String): List<DiscordMessage> {
        val uid = userId?.takeIf { it.isNotBlank() } ?: return emptyList()
        val raw = securePrefs?.getString("offline_ch_${uid}_$channelId", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                DiscordMessage(
                    id = id,
                    channelId = o.optString("channel_id", channelId),
                    author = DiscordUser(
                        id = o.optString("author_id"),
                        username = o.optString("author_username", "Unknown"),
                        globalName = o.optString("author_global").takeIf { it.isNotBlank() },
                        avatar = o.optString("author_avatar").takeIf { it.isNotBlank() },
                        bot = o.optBoolean("author_bot", false)
                    ),
                    content = o.optString("content", ""),
                    timestamp = o.optString("timestamp", ""),
                    editedTimestamp = null,
                    pinned = false,
                    attachments = emptyList(),
                    embeds = emptyList(),
                    reactions = emptyList(),
                    referencedMessage = null
                )
            }
        }.getOrDefault(emptyList())
    }

    fun clearChannelMessagesCache(userId: String? = null) {
        val legacyKeys = settingsPrefs.all.keys.filter { it.startsWith("offline_ch_") }
        if (legacyKeys.isNotEmpty()) {
            settingsPrefs.edit().apply { legacyKeys.forEach { remove(it) } }.apply()
        }
        val prefs = securePrefs ?: return
        val prefix = if (!userId.isNullOrBlank()) "offline_ch_${userId}_" else "offline_ch_"
        val keys = prefs.all.keys.filter { it.startsWith(prefix) }
        if (keys.isNotEmpty()) {
            prefs.edit().apply { keys.forEach { remove(it) } }.apply()
        }
    }

    fun saveScheduledMessages(userId: String?, list: List<ScheduledMessage>) {
        val uid = userId?.takeIf { it.isNotBlank() } ?: return
        val prefs = securePrefs ?: return
        val arr = JSONArray()
        list.take(50).forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("channelId", s.channelId)
                put("channelName", s.channelName)
                put("content", s.content)
                put("sendAtEpochMs", s.sendAtEpochMs)
                put("replyToId", s.replyToId ?: "")
                put("replyPing", s.replyPing)
            })
        }
        prefs.edit().putString("scheduled_msgs_$uid", arr.toString()).apply()
    }

    fun loadScheduledMessages(userId: String?): List<ScheduledMessage> {
        val uid = userId?.takeIf { it.isNotBlank() } ?: return emptyList()
        val raw = securePrefs?.getString("scheduled_msgs_$uid", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val cid = o.optString("channelId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val content = o.optString("content").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                ScheduledMessage(
                    id = id,
                    channelId = cid,
                    channelName = o.optString("channelName", "channel"),
                    content = content,
                    sendAtEpochMs = o.optLong("sendAtEpochMs", 0L),
                    replyToId = o.optString("replyToId").takeIf { it.isNotBlank() },
                    replyPing = o.optBoolean("replyPing", true)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveOutboxMessages(userId: String?, list: List<QueuedOutboxMessage>) {
        val uid = userId?.takeIf { it.isNotBlank() } ?: return
        val prefs = securePrefs ?: return
        val arr = JSONArray()
        list.take(50).forEach { q ->
            arr.put(JSONObject().apply {
                put("id", q.id)
                put("channelId", q.channelId)
                put("channelName", q.channelName)
                put("content", q.content)
                put("createdAtMs", q.createdAtMs)
                put("replyToId", q.replyToId ?: "")
                put("replyPing", q.replyPing)
            })
        }
        prefs.edit().putString("outbox_msgs_$uid", arr.toString()).apply()
    }

    fun loadOutboxMessages(userId: String?): List<QueuedOutboxMessage> {
        val uid = userId?.takeIf { it.isNotBlank() } ?: return emptyList()
        val raw = securePrefs?.getString("outbox_msgs_$uid", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val cid = o.optString("channelId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val content = o.optString("content").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                QueuedOutboxMessage(
                    id = id,
                    channelId = cid,
                    channelName = o.optString("channelName", "channel"),
                    content = content,
                    createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    replyToId = o.optString("replyToId").takeIf { it.isNotBlank() },
                    replyPing = o.optBoolean("replyPing", true)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun clearAccountTransientCaches(userId: String?) {
        clearChannelMessagesCache(userId)
        val uid = userId?.takeIf { it.isNotBlank() } ?: return
        securePrefs?.edit()
            ?.remove("scheduled_msgs_$uid")
            ?.remove("outbox_msgs_$uid")
            ?.apply()
    }

    fun resetSettings() {
        val savedBookmarks = settingsPrefs.getString("bookmarks_json", null)
        val savedEmojis = settingsPrefs.getString("recent_emojis", null)
        val savedFavs = settingsPrefs.getString("favorite_channels_json", null)
        settingsPrefs.edit().clear().apply()
        settingsPrefs.edit().apply {
            if (savedBookmarks != null) putString("bookmarks_json", savedBookmarks)
            if (savedEmojis != null) putString("recent_emojis", savedEmojis)
            if (savedFavs != null) putString("favorite_channels_json", savedFavs)
        }.apply()
    }
}
