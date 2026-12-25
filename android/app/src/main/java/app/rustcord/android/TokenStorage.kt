package app.rustcord.android

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class TokenStorage(context: Context) {
    private val securePrefs: SharedPreferences? = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "rustcord_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrNull()

    private val settingsPrefs: SharedPreferences =
        context.getSharedPreferences("rustcord_settings_prefs", Context.MODE_PRIVATE)

    @Volatile
    private var inMemoryToken: String? = null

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

    fun resetSettings() {
        settingsPrefs.edit().clear().apply()
    }
}
