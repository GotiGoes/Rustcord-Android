package app.rustcord.android.ui

import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.rustcord.android.*
import coil.compose.AsyncImage

/**
 * Represents one video tile in the voice room stage (either local camera or a remote H.264 SSRC).
 */
data class VideoStageTile(
    val key: String, // "LOCAL" or "ssrc:<int>" or "peer:<userId>"
    val label: String,
    val isLocal: Boolean,
    val targetSsrc: Int? = null,
    val isSpeaking: Boolean = false
)

/**
 * Renders a single remote H.264 stream with exact aspect-ratio fitting (zero stretching).
 */
@Composable
fun RemoteVideoTileSurface(
    targetSsrc: Int?,
    label: String,
    isSpeaking: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onFullscreen: (() -> Unit)? = null
) {
    val palette = LocalRustCordPalette.current
    var hasFrame by remember(targetSsrc) { mutableStateOf(false) }
    var aspectRatio by remember(targetSsrc) { mutableStateOf(16f / 9f) }
    var decoderError by remember(targetSsrc) { mutableStateOf<String?>(null) }
    var decoderRef by remember(targetSsrc) { mutableStateOf<RemoteVideoDecoder?>(null) }

    DisposableEffect(targetSsrc) {
        onDispose {
            decoderRef?.stop()
            decoderRef = null
        }
    }

    val borderColor = if (isSpeaking) palette.online else Color.White.copy(alpha = 0.08f)

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0E1015))
            .border(if (isSpeaking) 2.dp else 1.dp, borderColor, RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
    ) {
        val stageAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 16f / 9f
        val safeAspect = aspectRatio.coerceIn(0.4f, 3.0f)
        val fitMod = if (safeAspect > stageAspect) {
            Modifier.width(maxWidth).height((maxWidth.value / safeAspect).dp)
        } else {
            Modifier.height(maxHeight).width((maxHeight.value * safeAspect).dp)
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
                                targetSsrc = targetSsrc,
                                onFirstFrame = {
                                    post {
                                        hasFrame = true
                                        decoderError = null
                                    }
                                },
                                onError = { err ->
                                    post { decoderError = err }
                                },
                                onVideoSizeChanged = { w, h ->
                                    if (w > 0 && h > 0) {
                                        val r = (w.toFloat() / h.toFloat()).coerceIn(0.4f, 3.0f)
                                        post { aspectRatio = r }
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
            modifier = fitMod
        )

        if (decoderError != null) {
            Text(
                text = decoderError ?: "Decoder error",
                color = palette.dnd,
                fontSize = 11.sp,
                modifier = Modifier.padding(8.dp)
            )
        } else if (!hasFrame) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(
                    color = palette.blurple,
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Connecting video…",
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 10.5.sp
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(6.dp),
            color = Color(0xBB000000),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
        ) {
            Text(
                text = label,
                color = Color.White,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        if (onFullscreen != null) {
            IconButton(
                onClick = onFullscreen,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(28.dp)
                    .background(Color(0xAA000000), CircleShape)
            ) {
                Icon(
                    Icons.Rounded.Fullscreen,
                    contentDescription = "Fullscreen",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Multi-peer 2x2 video grid + Tap-to-Spotlight stage for VoiceRoomSheet.
 */
@Composable
fun MultiPeerVideoStage(
    state: RustCordUiState,
    participants: List<VoiceParticipant>,
    onAttachCameraPreview: (Surface?) -> Unit,
    onFlipCamera: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onSelectSpotlight: (String?) -> Unit,
    onOpenFullscreen: (String) -> Unit
) {
    val palette = LocalRustCordPalette.current
    val remoteVideoPeers = participants.filter {
        it.userId != state.currentUser?.id && (it.selfStream || it.selfVideo)
    }

    // Build tile list from local camera + known remote SSRCs / video peers (up to 4 tiles in 2x2 grid)
    val tiles = remember(
        state.voiceCameraEnabled,
        state.voiceActiveVideoSsrcs,
        state.voiceVideoSsrcToUser,
        remoteVideoPeers,
        state.speakingUserIds
    ) {
        buildList {
            if (state.voiceCameraEnabled) {
                add(
                    VideoStageTile(
                        key = "LOCAL",
                        label = "You • ${state.voiceVideoQuality.label}",
                        isLocal = true,
                        targetSsrc = null,
                        isSpeaking = state.currentUser?.id in state.speakingUserIds
                    )
                )
            }
            val usedUserIds = mutableSetOf<String>()
            val knownSsrcs = (state.voiceActiveVideoSsrcs + state.voiceVideoSsrcToUser.keys).distinct()
            for (ssrc in knownSsrcs) {
                if (size >= 4) break
                val uid = state.voiceVideoSsrcToUser[ssrc]
                val peer = uid?.let { id -> participants.firstOrNull { it.userId == id } }
                if (uid != null) usedUserIds.add(uid)
                add(
                    VideoStageTile(
                        key = "ssrc:$ssrc",
                        label = peer?.displayName ?: "Stream #${ssrc and 0xFF}",
                        isLocal = false,
                        targetSsrc = ssrc,
                        isSpeaking = uid != null && uid in state.speakingUserIds
                    )
                )
            }
            // Fallback tile if remote peers have video/stream flag set before first RTP packet arrives
            if (knownSsrcs.isEmpty() && remoteVideoPeers.isNotEmpty() && size < 4) {
                val firstPeer = remoteVideoPeers.first()
                add(
                    VideoStageTile(
                        key = "peer:${firstPeer.userId}",
                        label = firstPeer.displayName,
                        isLocal = false,
                        targetSsrc = null,
                        isSpeaking = firstPeer.userId in state.speakingUserIds
                    )
                )
            }
        }
    }

    if (state.voiceScreenShareEnabled && tiles.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .background(Color(0xFF12141B))
        ) {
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
        return
    }

    if (tiles.isEmpty()) return

    val spotlightTile = state.voiceSpotlightTarget?.let { k -> tiles.firstOrNull { it.key == k } }
        ?: if (tiles.size == 1) tiles.first() else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF12141B))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (tiles.size > 1) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = if (spotlightTile != null) "Spotlight • ${spotlightTile.label}" else "Video Grid (${tiles.size})",
                    color = palette.textMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (spotlightTile != null) {
                    TextButton(
                        onClick = { onSelectSpotlight(null) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(26.dp)
                    ) {
                        Icon(Icons.Rounded.GridView, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("2×2 Grid", fontSize = 11.sp)
                    }
                }
            }
        }

        if (spotlightTile != null) {
            // Large Spotlight Tile
            VideoStageSingleTile(
                tile = spotlightTile,
                state = state,
                onAttachCameraPreview = onAttachCameraPreview,
                onFlipCamera = onFlipCamera,
                onClick = if (tiles.size > 1) ({ onSelectSpotlight(null) }) else null,
                onFullscreen = { onOpenFullscreen(spotlightTile.key) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
            )
            // Compact strip of other peers below spotlight
            val others = tiles.filter { it.key != spotlightTile.key }
            if (others.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(others, key = { it.key }) { other ->
                        VideoStageSingleTile(
                            tile = other,
                            state = state,
                            onAttachCameraPreview = onAttachCameraPreview,
                            onFlipCamera = onFlipCamera,
                            onClick = { onSelectSpotlight(other.key) },
                            onFullscreen = null,
                            modifier = Modifier
                                .width(116.dp)
                                .height(74.dp)
                        )
                    }
                }
            }
        } else {
            // 2x2 Grid Layout
            val rows = tiles.chunked(2)
            rows.forEach { rowTiles ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                ) {
                    rowTiles.forEach { tile ->
                        VideoStageSingleTile(
                            tile = tile,
                            state = state,
                            onAttachCameraPreview = onAttachCameraPreview,
                            onFlipCamera = onFlipCamera,
                            onClick = { onSelectSpotlight(tile.key) },
                            onFullscreen = { onOpenFullscreen(tile.key) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                    if (rowTiles.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoStageSingleTile(
    tile: VideoStageTile,
    state: RustCordUiState,
    onAttachCameraPreview: (Surface?) -> Unit,
    onFlipCamera: () -> Unit,
    onClick: (() -> Unit)?,
    onFullscreen: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val palette = LocalRustCordPalette.current
    if (tile.isLocal) {
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF0E1015))
                .border(
                    if (tile.isSpeaking) 2.dp else 1.dp,
                    if (tile.isSpeaking) palette.online else Color.White.copy(alpha = 0.08f),
                    RoundedCornerShape(10.dp)
                )
                .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
        ) {
            val stageAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 16f / 9f
            val safeAspect = state.voiceCameraAspectRatio.coerceIn(0.4f, 3.0f)
            val fitMod = if (safeAspect > stageAspect) {
                Modifier.width(maxWidth).height((maxWidth.value / safeAspect).dp)
            } else {
                Modifier.height(maxHeight).width((maxHeight.value * safeAspect).dp)
            }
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
                modifier = fitMod
            )
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color(0xBB000000),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
            ) {
                Text(
                    text = "CAM • ${state.voiceVideoQuality.label} • ${state.voiceVideoTxFrames}f",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
            ) {
                IconButton(
                    onClick = onFlipCamera,
                    modifier = Modifier
                        .size(28.dp)
                        .background(Color(0xAA000000), CircleShape)
                ) {
                    Icon(
                        Icons.Rounded.Cameraswitch,
                        contentDescription = "Flip camera",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (onFullscreen != null) {
                    IconButton(
                        onClick = onFullscreen,
                        modifier = Modifier
                            .size(28.dp)
                            .background(Color(0xAA000000), CircleShape)
                    ) {
                        Icon(
                            Icons.Rounded.Fullscreen,
                            contentDescription = "Fullscreen",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    } else {
        RemoteVideoTileSurface(
            targetSsrc = tile.targetSsrc,
            label = tile.label,
            isSpeaking = tile.isSpeaking,
            onClick = onClick,
            onFullscreen = onFullscreen,
            modifier = modifier
        )
    }
}

/**
 * Fullscreen Video / Screen-Share Viewer with pinch-to-zoom (1x..4x), pan, double-tap reset,
 * and a toggleable floating call HUD.
 */
@Composable
fun FullscreenVideoViewer(
    targetKey: String,
    state: RustCordUiState,
    onAttachCameraPreview: (Surface?) -> Unit,
    onToggleMute: () -> Unit,
    onFlipCamera: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val palette = LocalRustCordPalette.current
    var scale by remember(targetKey) { mutableStateOf(1f) }
    var offsetX by remember(targetKey) { mutableStateOf(0f) }
    var offsetY by remember(targetKey) { mutableStateOf(0f) }
    var showHud by remember { mutableStateOf(true) }

    val isLocal = targetKey == "LOCAL"
    val targetSsrc = if (targetKey.startsWith("ssrc:")) targetKey.removePrefix("ssrc:").toIntOrNull() else null
    val title = if (isLocal) {
        "Your Camera (${state.voiceVideoQuality.label})"
    } else {
        val uid = targetSsrc?.let { state.voiceVideoSsrcToUser[it] }
        val chId = state.activeVoiceChannel?.id
        val peer = uid?.let { id -> state.voiceParticipants[chId].orEmpty().firstOrNull { it.userId == id } }
        peer?.displayName ?: "Remote Video"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(targetKey) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 4f)
                    scale = nextScale
                    if (nextScale > 1.02f) {
                        offsetX = (offsetX + pan.x).coerceIn(-1200f, 1200f)
                        offsetY = (offsetY + pan.y).coerceIn(-1200f, 1200f)
                    } else {
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
            }
            .pointerInput(targetKey) {
                detectTapGestures(
                    onTap = { showHud = !showHud },
                    onDoubleTap = {
                        if (scale > 1.1f) {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        } else {
                            scale = 2.2f
                        }
                    }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY
                )
        ) {
            if (isLocal) {
                VideoStageSingleTile(
                    tile = VideoStageTile("LOCAL", title, isLocal = true),
                    state = state,
                    onAttachCameraPreview = onAttachCameraPreview,
                    onFlipCamera = onFlipCamera,
                    onClick = null,
                    onFullscreen = null,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                RemoteVideoTileSurface(
                    targetSsrc = targetSsrc,
                    label = title,
                    isSpeaking = false,
                    onClick = null,
                    onFullscreen = null,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (showHud) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color(0xAA000000))
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Column {
                    Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        text = if (scale > 1.05f) "${"%.1f".format(scale)}x zoom • Double-tap to reset" else "Pinch to zoom • Tap to hide controls",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 11.sp
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.FullscreenExit, contentDescription = "Exit fullscreen", tint = Color.White)
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 18.dp)
                    .background(Color(0xCC111318), RoundedCornerShape(28.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                IconButton(onClick = onToggleMute) {
                    Icon(
                        if (state.voiceSelfMute) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = "Mute",
                        tint = if (state.voiceSelfMute) palette.dnd else Color.White
                    )
                }
                if (isLocal) {
                    IconButton(onClick = onFlipCamera) {
                        Icon(Icons.Rounded.Cameraswitch, contentDescription = "Flip camera", tint = Color.White)
                    }
                }
                if (scale > 1.05f) {
                    IconButton(onClick = { scale = 1f; offsetX = 0f; offsetY = 0f }) {
                        Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Reset zoom", tint = Color.White)
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                }
            }
        }
    }
}

/**
 * Dedicated compact Picture-in-Picture (PiP) overlay showing ONLY active call video or
 * active speaker avatar/status when Android shrinks the activity into a floating PiP window.
 */
@Composable
fun PipCallOverlay(
    state: RustCordUiState,
    onAttachCameraPreview: (Surface?) -> Unit
) {
    val palette = LocalRustCordPalette.current
    val ch = state.activeVoiceChannel
    val participants = if (ch != null) state.voiceParticipants[ch.id].orEmpty() else emptyList()
    val remoteVideoPeers = participants.filter {
        it.userId != state.currentUser?.id && (it.selfStream || it.selfVideo)
    }
    val preferredSsrc = state.voiceActiveVideoSsrcs.firstOrNull()
        ?: state.voiceVideoSsrcToUser.keys.firstOrNull()

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E1015))
    ) {
        when {
            preferredSsrc != null || remoteVideoPeers.isNotEmpty() -> {
                val uid = preferredSsrc?.let { state.voiceVideoSsrcToUser[it] }
                val peerName = uid?.let { id -> participants.firstOrNull { it.userId == id }?.displayName }
                    ?: remoteVideoPeers.firstOrNull()?.displayName
                    ?: ch?.displayName
                    ?: "Video Call"
                RemoteVideoTileSurface(
                    targetSsrc = preferredSsrc,
                    label = peerName,
                    isSpeaking = uid != null && uid in state.speakingUserIds,
                    onClick = null,
                    onFullscreen = null,
                    modifier = Modifier.fillMaxSize()
                )
            }
            state.voiceCameraEnabled -> {
                VideoStageSingleTile(
                    tile = VideoStageTile("LOCAL", "You", isLocal = true),
                    state = state,
                    onAttachCameraPreview = onAttachCameraPreview,
                    onFlipCamera = {},
                    onClick = null,
                    onFullscreen = null,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                val activeSpeaker = participants.firstOrNull { it.userId in state.speakingUserIds }
                    ?: participants.firstOrNull { it.userId != state.currentUser?.id }
                    ?: participants.firstOrNull()
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(10.dp)
                ) {
                    val avatarUrl = activeSpeaker?.avatarUrl
                    if (avatarUrl != null) {
                        AsyncImage(
                            model = avatarUrl,
                            contentDescription = activeSpeaker.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .border(
                                    2.dp,
                                    if (activeSpeaker.userId in state.speakingUserIds) palette.online else palette.blurple,
                                    CircleShape
                                )
                        )
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = palette.blurple,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Color.White)
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = activeSpeaker?.displayName ?: ch?.displayName ?: "Voice Call",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (state.voiceSelfMute) "Muted • ${participants.size} in call" else "Live • ${participants.size} in call",
                        color = if (state.voiceSelfMute) palette.dnd else palette.online,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}
