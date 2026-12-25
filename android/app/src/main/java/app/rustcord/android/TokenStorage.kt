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

    fun getFontScale(): Float = settingsPrefs.getFloat("font_scale", 1.0f).coerceIn(0.85f, 1.25f)
    fun setFontScale(scale: Float) {
        settingsPrefs.edit().putFloat("font_scale", scale.coerceIn(0.85f, 1.25f)).apply()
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
}
