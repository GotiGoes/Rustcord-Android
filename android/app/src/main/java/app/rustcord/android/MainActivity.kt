package app.rustcord.android

import coil.Coil
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import app.rustcord.android.ui.LoginScreen
import app.rustcord.android.ui.MainScreen
import app.rustcord.android.ui.RustCordTheme
import app.rustcord.android.ui.SettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

class MainActivity : ComponentActivity() {
    companion object {
        private const val MAX_SHARE_BYTES = 25 * 1024 * 1024
    }

    private val vm: RustCordViewModel by viewModels()
    private val inPipModeState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Coil shows only the first frame of GIFs unless a GIF decoder is registered.
        Coil.setImageLoader(
            ImageLoader.Builder(applicationContext)
                .components {
                    if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory())
                    else add(GifDecoder.Factory())
                }
                .build()
        )
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        val fromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (savedInstanceState == null && !fromHistory) {
            handleIncomingIntent(intent)
        }

        setContent {
            val uiState by vm.state.collectAsState()
            var showSettings by rememberSaveable { mutableStateOf(false) }

            RustCordTheme(
                themeMode = uiState.themeMode,
                accentColor = uiState.accentColor,
                gradientThemeId = uiState.gradientThemeId,
                uiTheme = uiState.uiTheme,
                saturation = uiState.saturation,
                highContrast = uiState.highContrast
            ) {
                app.rustcord.android.ui.LinkGuard(
                    alwaysTrust = RencordRegistry.ALWAYS_TRUST in uiState.enabledPlugins
                ) {
                    when {
                        !uiState.isLoggedIn -> {
                            showSettings = false
                            LoginScreen(
                                isConnecting = uiState.isConnecting,
                                hasSavedToken = uiState.hasSavedToken,
                                errorMessage = uiState.errorMessage,
                                onLogin = { vm.login(it) },
                                onRetrySavedLogin = { vm.retrySavedLogin() }
                            )
                        }
                        showSettings -> {
                            BackHandler { showSettings = false }
                            SettingsScreen(
                                state = uiState,
                                viewModel = vm,
                                onBack = { showSettings = false }
                            )
                        }
                        else -> {
                            app.rustcord.android.ui.MentionClicks.handler = vm::inspectUserId
                            app.rustcord.android.ui.BotModalHost()
                            app.rustcord.android.ui.MessageExtrasHost()
                            app.rustcord.android.ui.ServerFlowHost(onJoined = vm::reloadGuilds)
                            MainScreen(
                                state = uiState,
                                viewModel = vm,
                                isInPipMode = inPipModeState.value,
                                onOpenSettings = { showSettings = true }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.setAppInForeground(true)
    }

    override fun onStop() {
        vm.setAppInForeground(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val openChannelId = intent.getStringExtra("open_channel_id")
        if (!openChannelId.isNullOrBlank()) {
            val openGuildId = intent.getStringExtra("open_guild_id")
            intent.removeExtra("open_channel_id")
            intent.removeExtra("open_guild_id")
            val openMessageId = intent.getStringExtra("open_message_id")
            intent.removeExtra("open_message_id")
            vm.handleNotificationChannelTap(openChannelId, openGuildId, openMessageId)
            return
        }
        if (intent.action == Intent.ACTION_SEND) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            val fallbackType = intent.type
            intent.action = null
            intent.removeExtra(Intent.EXTRA_TEXT)
            intent.removeExtra(Intent.EXTRA_STREAM)

            if (streamUri != null) {
                lifecycleScope.launch(Dispatchers.IO) {
                    var tooLarge = false
                    val payload = runCatching {
                        val mime = contentResolver.getType(streamUri) ?: fallbackType ?: "application/octet-stream"
                        var fileName = "shared_file"
                        contentResolver.query(streamUri, null, null, null, null)?.use { c ->
                            val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                            if (c.moveToFirst()) {
                                if (nameIdx >= 0) {
                                    c.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { fileName = it }
                                }
                                if (sizeIdx >= 0 && !c.isNull(sizeIdx)) {
                                    val declaredSize = c.getLong(sizeIdx)
                                    if (declaredSize > MAX_SHARE_BYTES) {
                                        tooLarge = true
                                    }
                                }
                            }
                        }
                        if (tooLarge) return@runCatching null

                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(32 * 1024)
                        var total = 0
                        contentResolver.openInputStream(streamUri)?.use { input ->
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                total += read
                                if (total > MAX_SHARE_BYTES) {
                                    tooLarge = true
                                    return@runCatching null
                                }
                                out.write(buf, 0, read)
                            }
                        }
                        val bytes = out.toByteArray()
                        if (bytes.isNotEmpty()) {
                            SharedIncomingPayload(
                                text = sharedText,
                                filename = fileName,
                                bytes = bytes,
                                mimeType = mime
                            )
                        } else {
                            null
                        }
                    }.getOrNull()

                    withContext(Dispatchers.Main) {
                        if (tooLarge) {
                            Toast.makeText(
                                this@MainActivity,
                                "Shared file exceeds Discord's 25 MB upload limit.",
                                Toast.LENGTH_LONG
                            ).show()
                        } else if (payload != null) {
                            vm.handleIncomingShare(payload)
                        } else if (!sharedText.isNullOrBlank()) {
                            vm.handleIncomingShare(SharedIncomingPayload(text = sharedText))
                        }
                    }
                }
            } else if (!sharedText.isNullOrBlank()) {
                vm.handleIncomingShare(SharedIncomingPayload(text = sharedText))
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipModeState.value = isInPictureInPictureMode
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val s = vm.state.value
        if (s.activeVoiceChannel != null && s.voiceStatus == VoiceStatus.CONNECTED) {
            enterPipMode()
        }
    }

    fun enterPipMode(): Boolean {
        return runCatching {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }.getOrDefault(false)
    }
}
