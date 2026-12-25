package app.rustcord.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * Keeps RustCord's voice capture/playback alive while the app is backgrounded
 * or the screen is off, with Mute and Disconnect controls in the notification shade.
 */
class VoiceForegroundService : Service() {
    companion object {
        private const val TAG = "VoiceForegroundService"
        private const val CHANNEL_ID = "rustcord_voice_channel"
        private const val NOTIF_ID = 4201
        private const val EXTRA_CHANNEL_NAME = "extra_channel_name"
        private const val EXTRA_GUILD_NAME = "extra_guild_name"
        private const val EXTRA_MUTED = "extra_muted"
        private const val EXTRA_MEDIA_PROJECTION = "extra_media_projection"
        private const val EXTRA_CAMERA = "extra_camera"

        const val ACTION_START = "app.rustcord.android.action.VOICE_START"
        const val ACTION_UPDATE = "app.rustcord.android.action.VOICE_UPDATE"
        const val ACTION_TOGGLE_MUTE = "app.rustcord.android.action.VOICE_TOGGLE_MUTE"
        const val ACTION_DISCONNECT = "app.rustcord.android.action.VOICE_DISCONNECT"

        private val callbackLock = Any()
        @Volatile private var callbackOwner: Any? = null
        @Volatile private var onToggleMuteCallback: (() -> Unit)? = null
        @Volatile private var onDisconnectCallback: (() -> Unit)? = null
        @Volatile private var onErrorCallback: ((String) -> Unit)? = null

        fun registerCallbacks(
            owner: Any,
            onToggleMute: () -> Unit,
            onDisconnect: () -> Unit,
            onError: (String) -> Unit
        ) {
            synchronized(callbackLock) {
                callbackOwner = owner
                onToggleMuteCallback = onToggleMute
                onDisconnectCallback = onDisconnect
                onErrorCallback = onError
            }
        }

        fun unregisterCallbacks(owner: Any) {
            synchronized(callbackLock) {
                if (callbackOwner === owner) {
                    callbackOwner = null
                    onToggleMuteCallback = null
                    onDisconnectCallback = null
                    onErrorCallback = null
                }
            }
        }

        fun startOrUpdate(
            context: Context,
            channelName: String,
            guildName: String?,
            muted: Boolean,
            mediaProjection: Boolean = false,
            camera: Boolean = false
        ) {
            runCatching {
                val intent = Intent(context, VoiceForegroundService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_CHANNEL_NAME, channelName)
                    putExtra(EXTRA_GUILD_NAME, guildName.orEmpty())
                    putExtra(EXTRA_MUTED, muted)
                    putExtra(EXTRA_MEDIA_PROJECTION, mediaProjection)
                    putExtra(EXTRA_CAMERA, camera)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }.onFailure { err ->
                Log.e(TAG, "Failed to start/update VoiceForegroundService", err)
                onErrorCallback?.invoke("Background voice notification could not start: ${err.message ?: "permission required"}")
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, VoiceForegroundService::class.java))
            }.onFailure { err ->
                Log.w(TAG, "Failed to stop VoiceForegroundService", err)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE_MUTE -> {
                onToggleMuteCallback?.invoke()
                return START_NOT_STICKY
            }
            ACTION_DISCONNECT -> {
                val cb = onDisconnectCallback
                if (cb != null) {
                    cb.invoke()
                } else {
                    runCatching { RustCordBridge.leaveVoice() }
                }
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val chName = intent?.getStringExtra(EXTRA_CHANNEL_NAME).orEmpty().ifBlank { "Voice" }
        val guildName = intent?.getStringExtra(EXTRA_GUILD_NAME).orEmpty()
        val muted = intent?.getBooleanExtra(EXTRA_MUTED, false) ?: false
        val wantsProjection = intent?.getBooleanExtra(EXTRA_MEDIA_PROJECTION, false) ?: false
        val wantsCamera = intent?.getBooleanExtra(EXTRA_CAMERA, false) ?: false

        ensureNotificationChannel()
        val notification = buildNotification(chName, guildName, muted)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                var fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }
                if (wantsProjection) {
                    fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                }
                if (wantsCamera && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                }
                ServiceCompat.startForeground(this, NOTIF_ID, notification, fgsType)
            } else {
                startForeground(NOTIF_ID, notification)
            }
        }.onFailure { err ->
            Log.e(TAG, "startForeground failed", err)
            onErrorCallback?.invoke("Background voice service failed to start (grant microphone permission).")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Voice Call",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active Discord voice channel connection"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(channelName: String, guildName: String, muted: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val mutePending = PendingIntent.getService(
            this,
            1,
            Intent(this, VoiceForegroundService::class.java).setAction(ACTION_TOGGLE_MUTE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val disconnectPending = PendingIntent.getService(
            this,
            2,
            Intent(this, VoiceForegroundService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val subtitle = buildString {
            append(if (muted) "Muted" else "Mic live")
            if (guildName.isNotBlank()) append(" • ").append(guildName)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Connected to $channelName")
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(openPending)
            .addAction(
                0,
                if (muted) "Unmute" else "Mute",
                mutePending
            )
            .addAction(
                0,
                "Disconnect",
                disconnectPending
            )
            .build()
    }
}
