package app.rustcord.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.rustcord.android.*
import kotlinx.coroutines.delay
import coil.compose.AsyncImage

@Composable
fun VoiceConnectedBanner(
    state: RustCordUiState,
    onOpenVoiceRoom: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleDeaf: () -> Unit,
    onDisconnect: () -> Unit,
    onPttPressedChange: ((Boolean) -> Unit)? = null
) {
    val ch = state.activeVoiceChannel ?: return
    val palette = LocalRustCordPalette.current
    val statusColor = when (state.voiceStatus) {
        VoiceStatus.CONNECTED -> palette.online
        VoiceStatus.SECURING -> palette.idle
        VoiceStatus.CONNECTING -> palette.idle
        VoiceStatus.ERROR -> palette.dnd
        VoiceStatus.DISCONNECTED -> palette.offline
    }
    var callTimerTick by remember(state.voiceConnectedAtMs) { mutableStateOf(System.currentTimeMillis()) }
    val showTimer = state.voiceStatus == VoiceStatus.CONNECTED &&
        state.voiceConnectedAtMs != null &&
        RencordRegistry.CALL_TIMER in state.enabledPlugins
    LaunchedEffect(showTimer, state.voiceConnectedAtMs) {
        while (showTimer) {
            callTimerTick = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val pingSuffix = if (state.voiceStatus == VoiceStatus.CONNECTED && state.voicePingMs >= 0) {
        " • ${state.voicePingMs} ms"
    } else ""
    val timerSuffix = if (showTimer && state.voiceConnectedAtMs != null) {
        " • ${RencordEngine.formatCallDuration(state.voiceConnectedAtMs, callTimerTick)}"
    } else ""
    val statusLabel = when (state.voiceStatus) {
        VoiceStatus.CONNECTED -> (if (state.voiceDaveE2ee) "Voice Connected (DAVE)" else "Voice Connected") + pingSuffix + timerSuffix
        VoiceStatus.SECURING -> "Securing Voice (DAVE E2EE)…"
        VoiceStatus.CONNECTING -> "Connecting to Voice…"
        VoiceStatus.ERROR -> "Voice Error"
        VoiceStatus.DISCONNECTED -> "Voice Disconnected"
    }

    Surface(
        color = palette.elevatedBg,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenVoiceRoom)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusLabel,
                        color = statusColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${ch.displayName}${state.activeVoiceGuildName?.let { " / $it" }.orEmpty()}",
                        color = palette.textSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onToggleMute, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = if (state.voiceSelfMute) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = "Mute",
                        tint = if (state.voiceSelfMute) palette.dnd else palette.textPrimary
                    )
                }
                IconButton(onClick = onToggleDeaf, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = if (state.voiceSelfDeaf) Icons.Rounded.HeadsetOff else Icons.Rounded.Headset,
                        contentDescription = "Deafen",
                        tint = if (state.voiceSelfDeaf) palette.dnd else palette.textPrimary
                    )
                }
                IconButton(onClick = onDisconnect, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.CallEnd,
                        contentDescription = "Disconnect",
                        tint = palette.dnd
                    )
                }
            }

            if (state.voicePushToTalk && onPttPressedChange != null && state.voiceStatus == VoiceStatus.CONNECTED) {
                val pttBg = if (state.voicePttPressed) palette.online else palette.blurple
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(pttBg)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                onPttPressedChange(true)
                                try {
                                    waitForUpOrCancellation()
                                } finally {
                                    onPttPressedChange(false)
                                }
                            }
                        }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (state.voicePttPressed) Icons.Rounded.Mic else Icons.Rounded.TouchApp,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (state.voicePttPressed) "TRANSMITTING…" else "HOLD TO TALK",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioRouteChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalRustCordPalette.current
    Surface(
        color = if (selected) palette.blurple else palette.chatBg,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (selected) Color.White else palette.textSecondary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                color = if (selected) Color.White else palette.textSecondary,
                fontSize = 11.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceRoomSheet(
    state: RustCordUiState,
    onDismiss: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleDeaf: () -> Unit,
    onDisconnect: () -> Unit,
    onSelectOutputRoute: (AudioOutputRoute) -> Unit = {},
    onTogglePushToTalk: (Boolean) -> Unit = {},
    onPttPressedChange: (Boolean) -> Unit = {},
    onSetUserVolume: (String, Float) -> Unit = { _, _ -> },
    onToggleUserLocalMute: (String) -> Unit = {},
    onToggleCamera: () -> Unit = {},
    onFlipCamera: () -> Unit = {},
    onToggleScreenShare: () -> Unit = {},
    onSelectVideoQuality: (VideoQualityPreset) -> Unit = {},
    onAttachCameraPreview: (Surface?) -> Unit = {},
    onOpenSoundboard: () -> Unit = {},
    onEnterPip: () -> Unit = {},
    onToggleNoiseSuppression: (Boolean) -> Unit = {},
    onToggleEchoCancellation: (Boolean) -> Unit = {},
    onToggleAutoGain: (Boolean) -> Unit = {}
) {
    val ch = state.activeVoiceChannel ?: return
    val palette = LocalRustCordPalette.current
    val participants = state.voiceParticipants[ch.id].orEmpty()
    var expandedUserId by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.VolumeUp, contentDescription = null, tint = palette.online)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ch.displayName,
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when (state.voiceStatus) {
                            VoiceStatus.CONNECTED -> {
                                val enc = if (state.voiceDaveE2ee) "DAVE E2EE + AEAD" else "AEAD Transport"
                                "$enc • ${participants.size.coerceAtLeast(1)} in room"
                            }
                            VoiceStatus.SECURING -> "Negotiating DAVE E2EE group keys…"
                            VoiceStatus.CONNECTING -> "Establishing Voice Gateway v8…"
                            VoiceStatus.ERROR -> "Voice connection failed"
                            VoiceStatus.DISCONNECTED -> "Disconnected"
                        },
                        color = palette.textMuted,
                        fontSize = 12.sp
                    )
                }
            }

            // Live connection quality & packet stats overlay
            if (state.voiceStatus == VoiceStatus.CONNECTED) {
                Spacer(Modifier.height(10.dp))
                val pingColor = when {
                    state.voicePingMs < 0 -> palette.textMuted
                    state.voicePingMs < 100 -> palette.online
                    state.voicePingMs < 220 -> palette.idle
                    else -> palette.dnd
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.chatBg)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        Icons.Rounded.SignalCellularAlt,
                        contentDescription = "Voice Ping",
                        tint = pingColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (state.voicePingMs >= 0) "${state.voicePingMs} ms" else "Measuring…",
                        color = pingColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "${state.voiceBitrateKbps} kbps • TX ${state.voiceTxPackets} / RX ${state.voiceRxPackets}",
                        color = palette.textMuted,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Audio output route switcher (Speaker / Earpiece / Bluetooth)
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AudioRouteChip(
                    label = "Speaker",
                    icon = Icons.Rounded.VolumeUp,
                    selected = state.voiceOutputRoute == AudioOutputRoute.SPEAKER,
                    onClick = { onSelectOutputRoute(AudioOutputRoute.SPEAKER) },
                    modifier = Modifier.weight(1f)
                )
                AudioRouteChip(
                    label = "Earpiece",
                    icon = Icons.Rounded.PhoneInTalk,
                    selected = state.voiceOutputRoute == AudioOutputRoute.EARPIECE,
                    onClick = { onSelectOutputRoute(AudioOutputRoute.EARPIECE) },
                    modifier = Modifier.weight(1f)
                )
                AudioRouteChip(
                    label = "Bluetooth",
                    icon = Icons.Rounded.BluetoothAudio,
                    selected = state.voiceOutputRoute == AudioOutputRoute.BLUETOOTH,
                    onClick = { onSelectOutputRoute(AudioOutputRoute.BLUETOOTH) },
                    modifier = Modifier.weight(1f)
                )
            }

            // Push-to-Talk mode toggle
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.chatBg)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Icon(
                    Icons.Rounded.TouchApp,
                    contentDescription = null,
                    tint = if (state.voicePushToTalk) palette.blurple else palette.textMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Push-to-Talk",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (state.voicePushToTalk) "Hold button below to transmit" else "Voice activity detection active",
                        color = palette.textMuted,
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = state.voicePushToTalk,
                    onCheckedChange = onTogglePushToTalk
                )
            }

            Spacer(Modifier.height(8.dp))
            // Phase 12: Hardware Audio FX chips + Soundboard & PiP quick actions
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = state.voiceNoiseSuppression,
                    onClick = { onToggleNoiseSuppression(!state.voiceNoiseSuppression) },
                    label = { Text("NS", fontSize = 11.5.sp) }
                )
                FilterChip(
                    selected = state.voiceEchoCancellation,
                    onClick = { onToggleEchoCancellation(!state.voiceEchoCancellation) },
                    label = { Text("AEC", fontSize = 11.5.sp) }
                )
                FilterChip(
                    selected = state.voiceAutoGainControl,
                    onClick = { onToggleAutoGain(!state.voiceAutoGainControl) },
                    label = { Text("AGC", fontSize = 11.5.sp) }
                )
                Spacer(Modifier.weight(1f))
                FilledTonalIconButton(
                    onClick = onOpenSoundboard,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Rounded.MusicNote, contentDescription = "Soundboard", modifier = Modifier.size(18.dp))
                }
                FilledTonalIconButton(
                    onClick = onEnterPip,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Picture-in-Picture", modifier = Modifier.size(18.dp))
                }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = palette.divider)
            Spacer(Modifier.height(10.dp))

            val liveStreamers = participants.filter { it.selfStream }
            val remoteVideoPeers = participants.filter {
                it.userId != state.currentUser?.id && (it.selfStream || it.selfVideo)
            }

            // Live Video / Screen Share Stage (H.264 Hardware Codec)
            if (state.voiceCameraEnabled || state.voiceScreenShareEnabled || remoteVideoPeers.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF0E1015),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        BoxWithConstraints(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .background(Color(0xFF12141B))
                        ) {
                            val stageAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 16f / 9f
                            fun fitSurfaceModifier(videoAspect: Float): Modifier {
                                val safeAspect = videoAspect.coerceIn(0.4f, 3.0f)
                                return if (safeAspect > stageAspect) {
                                    Modifier.width(maxWidth).height((maxWidth.value / safeAspect).dp)
                                } else {
                                    Modifier.height(maxHeight).width((maxHeight.value * safeAspect).dp)
                                }
                            }
                            when {
                                state.voiceCameraEnabled -> {
                                    AndroidView(
                                        factory = { ctx ->
                                            SurfaceView(ctx).apply {
                                                holder.addCallback(object : SurfaceHolder.Callback {
                                                    override fun surfaceCreated(holder: SurfaceHolder) {
                                                        onAttachCameraPreview(holder.surface)
                                                    }
                                                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
                                                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                                                        onAttachCameraPreview(null)
                                                    }
                                                })
                                            }
                                        },
                                        modifier = fitSurfaceModifier(state.voiceCameraAspectRatio)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color(0xBB000000),
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(8.dp)
                                    ) {
                                        Text(
                                            text = "CAM • H.264 ${state.voiceVideoQuality.label} • ${state.voiceVideoTxFrames}f",
                                            color = Color.White,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                    FilledIconButton(
                                        onClick = onFlipCamera,
                                        colors = IconButtonDefaults.filledIconButtonColors(
                                            containerColor = Color(0xBB000000),
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp)
                                            .size(34.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Cameraswitch,
                                            contentDescription = "Flip camera",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                state.voiceScreenShareEnabled -> {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(16.dp)
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = palette.dnd.copy(alpha = 0.2f),
                                            modifier = Modifier.size(54.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Rounded.ScreenShare,
                                                    contentDescription = null,
                                                    tint = palette.dnd,
                                                    modifier = Modifier.size(28.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = "Sharing Your Screen (H.264 ${state.voiceVideoQuality.label})",
                                            color = Color.White,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${state.voiceVideoTxFrames} frames streamed • DAVE E2EE",
                                            color = palette.textMuted,
                                            fontSize = 11.5.sp
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        Button(
                                            onClick = onToggleScreenShare,
                                            colors = ButtonDefaults.buttonColors(containerColor = palette.dnd),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                                        ) {
                                            Text("Stop Sharing", fontSize = 12.sp)
                                        }
                                    }
                                }
                                remoteVideoPeers.isNotEmpty() -> {
                                    var hasRemoteFrame by remember { mutableStateOf(false) }
                                    var remoteAspectRatio by remember { mutableStateOf(16f / 9f) }
                                    var decoderError by remember { mutableStateOf<String?>(null) }
                                    var decoderRef by remember { mutableStateOf<RemoteVideoDecoder?>(null) }
                                    DisposableEffect(Unit) {
                                        onDispose {
                                            decoderRef?.stop()
                                            decoderRef = null
                                        }
                                    }
                                    AndroidView(
                                        factory = { ctx ->
                                            SurfaceView(ctx).apply {
                                                holder.addCallback(object : SurfaceHolder.Callback {
                                                    override fun surfaceCreated(holder: SurfaceHolder) {
                                                        decoderRef?.stop()
                                                        decoderError = null
                                                        val dec = RemoteVideoDecoder(
                                                            outputSurface = holder.surface,
                                                            onFirstFrame = {
                                                                post {
                                                                    hasRemoteFrame = true
                                                                    decoderError = null
                                                                }
                                                            },
                                                            onError = { err ->
                                                                post { decoderError = err }
                                                            },
                                                            onVideoSizeChanged = { w, h ->
                                                                if (w > 0 && h > 0) {
                                                                    val ratio = (w.toFloat() / h.toFloat()).coerceIn(0.4f, 3.0f)
                                                                    post { remoteAspectRatio = ratio }
                                                                }
                                                            }
                                                        )
                                                        decoderRef = dec
                                                        dec.start()
                                                    }
                                                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
                                                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                                                        decoderRef?.stop()
                                                        decoderRef = null
                                                    }
                                                })
                                            }
                                        },
                                        modifier = fitSurfaceModifier(remoteAspectRatio)
                                    )
                                    if (decoderError != null) {
                                        Text(
                                            decoderError ?: "Video decoder error",
                                            color = palette.dnd,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(16.dp)
                                        )
                                    } else if (!hasRemoteFrame) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            CircularProgressIndicator(
                                                color = palette.blurple,
                                                modifier = Modifier.size(24.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(Modifier.height(8.dp))
                                            Text(
                                                text = "Waiting for H.264 stream from ${remoteVideoPeers.first().displayName}…",
                                                color = Color.White.copy(alpha = 0.85f),
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (state.voiceCameraEnabled || state.voiceScreenShareEnabled) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(palette.chatBg)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("Quality:", color = palette.textMuted, fontSize = 11.sp)
                                VideoQualityPreset.entries.forEach { preset ->
                                    val selected = state.voiceVideoQuality == preset
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (selected) palette.blurple else palette.inputBg,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onSelectVideoQuality(preset) }
                                    ) {
                                        Text(
                                            text = "${preset.label} ${preset.fps}fps",
                                            color = if (selected) Color.White else palette.textSecondary,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (liveStreamers.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.dnd.copy(alpha = 0.16f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = palette.dnd
                        ) {
                            Text(
                                text = "LIVE",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${liveStreamers.joinToString(", ") { it.displayName }} streaming in channel",
                            color = palette.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (participants.isEmpty()) {
                Text(
                    "Connected to voice channel. Participants will appear here as voice states sync.",
                    color = palette.textMuted,
                    fontSize = 13.sp
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 220.dp)
                ) {
                    items(participants, key = { it.userId }) { p ->
                        val isSelf = p.userId == state.currentUser?.id
                        val isLocalMuted = p.userId in state.voiceLocallyMutedUsers
                        val userGain = state.voiceUserVolumes[p.userId] ?: 1.0f
                        val isExpanded = expandedUserId == p.userId && !isSelf

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.chatBg)
                                .then(
                                    if (!isSelf) {
                                        Modifier.clickable {
                                            expandedUserId = if (expandedUserId == p.userId) null else p.userId
                                        }
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .then(
                                            if (p.speaking) Modifier.border(2.dp, palette.online, CircleShape)
                                            else Modifier
                                        )
                                        .background(palette.blurple),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (p.avatarUrl != null) {
                                        AsyncImage(
                                            model = p.avatarUrl,
                                            contentDescription = p.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            p.displayName.firstOrNull()?.uppercase() ?: "?",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isSelf) "${p.displayName} (You)" else p.displayName,
                                        color = palette.textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!isSelf && (isLocalMuted || (userGain * 100).toInt() != 100)) {
                                        Text(
                                            text = if (isLocalMuted) "Muted locally" else "Volume ${(userGain * 100).toInt()}%",
                                            color = if (isLocalMuted) palette.dnd else palette.textMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                                if (p.selfStream) {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = palette.dnd
                                    ) {
                                        Text(
                                            text = "LIVE",
                                            color = Color.White,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                }
                                if (p.selfVideo) {
                                    Icon(
                                        Icons.Rounded.Videocam,
                                        contentDescription = "Camera on",
                                        tint = palette.online,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                if (isLocalMuted) {
                                    Icon(
                                        Icons.Rounded.VolumeOff,
                                        contentDescription = "Locally muted",
                                        tint = palette.dnd,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                if (p.selfMute) {
                                    Icon(
                                        Icons.Rounded.MicOff,
                                        contentDescription = "Muted",
                                        tint = palette.dnd,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (p.selfDeaf) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.Rounded.HeadsetOff,
                                        contentDescription = "Deafened",
                                        tint = palette.dnd,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (!isSelf) {
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.Tune,
                                        contentDescription = "User volume",
                                        tint = palette.textMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            if (isExpanded) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    IconButton(
                                        onClick = { onToggleUserLocalMute(p.userId) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            if (isLocalMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                            contentDescription = if (isLocalMuted) "Unmute user" else "Local mute user",
                                            tint = if (isLocalMuted) palette.dnd else palette.textPrimary
                                        )
                                    }
                                    Slider(
                                        value = userGain,
                                        onValueChange = { onSetUserVolume(p.userId, it) },
                                        valueRange = 0f..2f,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "${(userGain * 100).toInt()}%",
                                        color = palette.textSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.width(38.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Tactile Hold-to-Talk button when Push-to-Talk is enabled
            if (state.voicePushToTalk) {
                Spacer(Modifier.height(14.dp))
                val pttBg = if (state.voicePttPressed) palette.online else palette.blurple
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(pttBg)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                onPttPressedChange(true)
                                try {
                                    waitForUpOrCancellation()
                                } finally {
                                    onPttPressedChange(false)
                                }
                            }
                        }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (state.voicePttPressed) Icons.Rounded.Mic else Icons.Rounded.TouchApp,
                            contentDescription = null,
                            tint = Color.White
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (state.voicePttPressed) "TRANSMITTING…" else "HOLD TO TALK",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // 5-button Discord-style Voice & Video control dock
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            ) {
                FilledIconButton(
                    onClick = onToggleMute,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (state.voiceSelfMute) Color.White else palette.inputBg,
                        contentColor = if (state.voiceSelfMute) Color.Black else Color.White
                    ),
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        if (state.voiceSelfMute) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = "Toggle mute"
                    )
                }

                FilledIconButton(
                    onClick = onToggleCamera,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (state.voiceCameraEnabled) palette.online else palette.inputBg,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        if (state.voiceCameraEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                        contentDescription = "Toggle camera"
                    )
                }

                FilledIconButton(
                    onClick = onToggleScreenShare,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (state.voiceScreenShareEnabled) palette.blurple else palette.inputBg,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        if (state.voiceScreenShareEnabled) Icons.Rounded.StopScreenShare else Icons.Rounded.ScreenShare,
                        contentDescription = "Toggle screen share"
                    )
                }

                FilledIconButton(
                    onClick = onToggleDeaf,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (state.voiceSelfDeaf) Color.White else palette.inputBg,
                        contentColor = if (state.voiceSelfDeaf) Color.Black else Color.White
                    ),
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        if (state.voiceSelfDeaf) Icons.Rounded.HeadsetOff else Icons.Rounded.Headset,
                        contentDescription = "Toggle deafen"
                    )
                }

                FilledIconButton(
                    onClick = onDisconnect,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = palette.dnd,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(Icons.Rounded.CallEnd, contentDescription = "Leave voice")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UserProfileSheet(
    user: DiscordUser,
    isSelf: Boolean,
    onDismiss: () -> Unit,
    onMessageUser: (DiscordUser) -> Unit,
    onMentionUser: (DiscordUser) -> Unit = {},
    profile: DiscordUserProfile? = null,
    isLoadingProfile: Boolean = false,
    guildRoles: List<DiscordRole> = emptyList(),
    guildId: String? = null,
    currentUserId: String? = null,
    localFriendNick: String = "",
    onSaveFriendNick: (String) -> Unit = {},
    onSetServerNick: (String, String, String) -> Unit = { _, _, _ -> },
    onTimeoutMember: (String, String, Int?) -> Unit = { _, _, _ -> },
    onKickMember: (String, String) -> Unit = { _, _ -> },
    onBanMember: (String, String) -> Unit = { _, _ -> },
    streamerMode: Boolean = false,
    onToggleMemberRole: (guildId: String, userId: String, roleId: String, assigned: Boolean) -> Unit = { _, _, _, _ -> }
) {
    val palette = LocalRustCordPalette.current
    val clipboard = LocalClipboardManager.current
    val bannerColor = profile?.accentColor?.takeIf { it != 0 }?.let { Color(0xFF000000L or it.toLong()) }
        ?: palette.blurple
    val displayTitle = profile?.guildNick?.takeIf { it.isNotBlank() } ?: user.displayName
    val matchedRoles = remember(guildRoles, profile) {
        val roleIds = profile?.guildRoleIds.orEmpty().toSet()
        if (roleIds.isEmpty()) emptyList()
        else guildRoles.filter { it.id in roleIds }
    }
    val allBadges = remember(profile) {
        buildList {
            profile?.badges?.let { addAll(it) }
            if (!profile?.premiumSince.isNullOrBlank() && "Nitro" !in this) {
                add("Nitro")
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp)
        ) {
            // Banner + overlapping avatar (Discord mobile style)
            Box(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .background(bannerColor)
                ) {
                    val bUrl = profile?.bannerUrl
                    if (bUrl != null) {
                        AsyncImage(
                            model = bUrl,
                            contentDescription = "Profile banner",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (isLoadingProfile) {
                        LinearProgressIndicator(
                            color = Color.White,
                            trackColor = Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .align(Alignment.BottomCenter)
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = palette.blurple,
                    modifier = Modifier
                        .padding(start = 20.dp, top = 74.dp)
                        .size(72.dp)
                        .border(4.dp, palette.sidebarBg, CircleShape)
                ) {
                    if (user.avatarUrl != null) {
                        AsyncImage(
                            model = user.avatarUrl,
                            contentDescription = user.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                user.displayName.firstOrNull()?.uppercase() ?: "?",
                                color = Color.White,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = displayTitle,
                                color = palette.textPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (user.bot) {
                                Spacer(Modifier.width(6.dp))
                                Surface(shape = RoundedCornerShape(4.dp), color = palette.blurple) {
                                    Text(
                                        "APP",
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (streamerMode) "@••••••" else "@${user.username}",
                                color = palette.textMuted,
                                fontSize = 13.sp
                            )
                            profile?.pronouns?.takeIf { it.isNotBlank() }?.let { pr ->
                                Text(
                                    text = " • $pr",
                                    color = palette.textSecondary,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Badges
                if (allBadges.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        allBadges.forEach { badge ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = palette.chatBg
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Verified,
                                        contentDescription = null,
                                        tint = palette.blurple,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = badge,
                                        color = palette.textSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                // Bio / About Me
                profile?.bio?.takeIf { it.isNotBlank() }?.let { bioText ->
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.chatBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "ABOUT ME",
                                color = palette.textMuted,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = bioText,
                                color = palette.textPrimary,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp
                            )
                        }
                    }
                }

                // Server Roles
                if (matchedRoles.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.chatBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "ROLES (${matchedRoles.size})",
                                color = palette.textMuted,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                matchedRoles.forEach { role ->
                                    val dotColor = if (role.color != 0) {
                                        Color(0xFF000000L or role.color.toLong())
                                    } else {
                                        palette.textMuted
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = palette.sidebarBg
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(dotColor)
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = role.name,
                                                color = palette.textPrimary,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                if (guildId != null && guildRoles.isNotEmpty()) {
                    MemberRoleAssignmentRow(
                        guildRoles = guildRoles,
                        assignedRoleIds = profile?.guildRoleIds.orEmpty().toSet(),
                        onToggleRole = { rid, assigned -> onToggleMemberRole(guildId, user.id, rid, assigned) }
                    )
                    Spacer(Modifier.height(10.dp))
                }
                MemberModerationSection(
                    user = user,
                    guildId = guildId,
                    currentUserId = currentUserId,
                    localFriendNick = localFriendNick,
                    onSaveFriendNick = onSaveFriendNick,
                    onSetServerNick = onSetServerNick,
                    onTimeout = onTimeoutMember,
                    onKick = onKickMember,
                    onBan = onBanMember
                )

                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    if (!isSelf) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.blurple,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onMessageUser(user) }
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)
                            ) {
                                Icon(Icons.Rounded.ChatBubble, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.height(4.dp))
                                Text("Message", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.chatBg,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onMentionUser(user)
                                onDismiss()
                            }
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)
                        ) {
                            Icon(Icons.Rounded.AlternateEmail, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.height(4.dp))
                            Text("Mention", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                        }
                    }
                    if (!streamerMode) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.chatBg,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    clipboard.setText(AnnotatedString(user.id))
                                    onDismiss()
                                }
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.height(4.dp))
                                Text("Copy ID", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelMembersSheet(
    channel: DiscordChannel,
    members: List<DiscordUser>,
    onDismiss: () -> Unit,
    onSelectUser: (DiscordUser) -> Unit,
    onMentionUser: (DiscordUser) -> Unit = {}
) {
    val palette = LocalRustCordPalette.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 220.dp, max = 520.dp)
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Text(
                text = "# ${channel.displayName}",
                color = palette.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            channel.topic?.takeIf { it.isNotBlank() }?.let { topic ->
                Text(
                    text = topic,
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "ACTIVE MEMBERS (${members.size})",
                color = palette.textMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(members, key = { it.id }) { user ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectUser(user) }
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = palette.blurple,
                            modifier = Modifier.size(34.dp)
                        ) {
                            if (user.avatarUrl != null) {
                                AsyncImage(
                                    model = user.avatarUrl,
                                    contentDescription = user.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(user.displayName.firstOrNull()?.uppercase() ?: "?", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(user.displayName, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("@${user.username}", color = palette.textMuted, fontSize = 11.5.sp)
                        }
                        IconButton(
                            onClick = {
                                onMentionUser(user)
                                onDismiss()
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Rounded.AlternateEmail,
                                contentDescription = "Mention ${user.displayName}",
                                tint = palette.blurple,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
