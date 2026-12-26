package app.rustcord.android.ui

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Environment
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import app.rustcord.android.DiscordAttachment
import app.rustcord.android.DiscordMessage
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlin.math.abs

object SoundEffects {
    private var lastPlayedMs: Long = 0L

    fun playNotification(context: Context) {
        val now = System.currentTimeMillis()
        if (now - lastPlayedMs < 1_500L) return
        lastPlayedMs = now
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val ringtone = RingtoneManager.getRingtone(context, uri)
            ringtone?.play()
        }
    }
}

internal fun enqueueMediaDownload(context: Context, url: String, filename: String) {
    runCatching {
        val cleanName = filename.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "rustcord_media" }
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle(cleanName)
            .setDescription("Downloading from RustCord")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, cleanName)
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
        dm?.enqueue(req)
        Toast.makeText(context, "Saving $cleanName to Downloads", Toast.LENGTH_SHORT).show()
    }.onFailure {
        Toast.makeText(context, "Download failed: ${it.message ?: "unknown error"}", Toast.LENGTH_SHORT).show()
    }
}

private fun shareMediaUrl(context: Context, url: String, title: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, url)
        }
        context.startActivity(Intent.createChooser(intent, "Share media"))
    }
}

private fun decodeWaveformBars(waveformB64: String?, barCount: Int = 36): List<Float> {
    if (!waveformB64.isNullOrBlank()) {
        val decoded = runCatching { Base64.decode(waveformB64, Base64.DEFAULT) }.getOrNull()
        if (decoded != null && decoded.isNotEmpty()) {
            return List(barCount) { idx ->
                val srcIdx = (idx * decoded.size) / barCount
                val raw = decoded[srcIdx.coerceIn(0, decoded.lastIndex)].toInt() and 0xFF
                (raw / 255f).coerceIn(0.14f, 1.0f)
            }
        }
    }
    return List(barCount) { idx ->
        val wave = 0.35f + 0.45f * kotlin.math.sin(idx * 0.55f).let { abs(it) }
        wave.coerceIn(0.18f, 0.92f)
    }
}

fun extractStreamUrls(text: String): List<String> {
    if (text.isBlank()) return emptyList()
    val regex = Regex("https?://[^\\s<>\"']+\\.(?:m3u8|mpd|mp4|webm|mov)(?:\\?[^\\s<>\"']*)?", RegexOption.IGNORE_CASE)
    return regex.findAll(text).map { it.value }.distinct().take(2).toList()
}

private fun detectStreamBadge(url: String, filename: String, width: Int? = null, height: Int? = null): String {
    val lower = "$url $filename".lowercase()
    val proto = when {
        ".m3u8" in lower -> "HLS STREAM"
        ".mpd" in lower -> "DASH STREAM"
        ".webm" in lower -> "WEBM"
        ".mov" in lower -> "MOV"
        ".mkv" in lower -> "MKV"
        else -> "MP4"
    }
    val res = if (width != null && height != null && height > 0) "${height}p" else null
    return if (res != null) "$proto • $res" else proto
}

@Composable
fun InlineAudioPlayer(
    url: String,
    filename: String,
    sizeLabel: String,
    waveformB64: String? = null,
    durationSecsHint: Double? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalRustCordPalette.current
    var exoPlayer by remember(url) { mutableStateOf<ExoPlayer?>(null) }
    var isPlaying by remember(url) { mutableStateOf(false) }
    var progress by remember(url) { mutableFloatStateOf(0f) }
    var durationMs by remember(url) { mutableLongStateOf(((durationSecsHint ?: 0.0) * 1000.0).toLong()) }
    var positionMs by remember(url) { mutableLongStateOf(0L) }
    var speedIdx by remember(url) { mutableIntStateOf(0) }
    val speeds = listOf(1.0f, 1.5f, 2.0f)
    val bars = remember(waveformB64, url) { decodeWaveformBars(waveformB64, 34) }
    val isVoiceNote = !waveformB64.isNullOrBlank() || (durationSecsHint != null && durationSecsHint > 0.0)

    DisposableEffect(url, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                exoPlayer?.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer?.release()
            exoPlayer = null
        }
    }

    LaunchedEffect(exoPlayer, isPlaying) {
        val player = exoPlayer ?: return@LaunchedEffect
        while (isPlaying) {
            val dur = player.duration.coerceAtLeast(1L)
            val pos = player.currentPosition.coerceAtLeast(0L)
            if (player.duration > 0L) durationMs = dur
            positionMs = pos
            progress = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            delay(120L)
        }
    }

    fun ensurePlayerAndPlay(seekFraction: Float? = null) {
        val existing = exoPlayer
        if (existing == null) {
            // The initial seek runs once; STATE_READY fires again after every seek and rebuffer.
            var pendingSeek = seekFraction
            val created = ExoPlayer.Builder(context).build().apply {
                playbackParameters = PlaybackParameters(speeds[speedIdx])
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_READY && duration > 0L) {
                            durationMs = duration
                            pendingSeek?.let {
                                pendingSeek = null
                                seekTo((duration * it).toLong())
                            }
                        }
                        if (playbackState == Player.STATE_ENDED) {
                            seekTo(0)
                            pause()
                            isPlaying = false
                            progress = 0f
                            positionMs = 0L
                        }
                    }
                })
                setMediaItem(MediaItem.fromUri(url))
                playWhenReady = true
                prepare()
            }
            exoPlayer = created
        } else {
            if (seekFraction != null && existing.duration > 0L) {
                val target = (existing.duration * seekFraction).toLong()
                existing.seekTo(target)
                positionMs = target
                progress = seekFraction
                if (!existing.isPlaying) existing.play()
            } else if (existing.isPlaying) {
                existing.pause()
            } else {
                existing.play()
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.sidebarBg,
        modifier = Modifier.fillMaxWidth(0.92f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            FilledIconButton(
                onClick = { ensurePlayerAndPlay() },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = palette.blurple,
                    contentColor = Color.White
                ),
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause audio" else "Play audio"
                )
            }

            Spacer(Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                if (!isVoiceNote) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = palette.blurple,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = filename,
                            color = palette.textPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }

                // Interactive tap-to-seek waveform bars
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .pointerInput(url) {
                            detectTapGestures { offset ->
                                val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                ensurePlayerAndPlay(seekFraction = frac)
                            }
                        }
                ) {
                    val activeCount = (progress * bars.size).toInt()
                    bars.forEachIndexed { idx, amp ->
                        val active = idx <= activeCount && (isPlaying || progress > 0f)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(amp)
                                .clip(CircleShape)
                                .background(
                                    if (active) palette.blurple
                                    else palette.textMuted.copy(alpha = 0.42f)
                                )
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val timeText = when {
                        durationMs > 0L && (isPlaying || positionMs > 0L) ->
                            "${formatMediaTime(positionMs)} / ${formatMediaTime(durationMs)}"
                        durationMs > 0L -> formatMediaTime(durationMs)
                        else -> sizeLabel
                    }
                    Text(
                        text = if (isVoiceNote) "Voice Message • $timeText" else timeText,
                        color = palette.textMuted,
                        fontSize = 11.sp
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = palette.inputBg,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                speedIdx = (speedIdx + 1) % speeds.size
                                exoPlayer?.playbackParameters = PlaybackParameters(speeds[speedIdx])
                            }
                    ) {
                        Text(
                            text = "${speeds[speedIdx]}x",
                            color = palette.textPrimary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun InlineVideoPreviewCard(
    url: String,
    filename: String,
    sizeLabel: String,
    thumbnailUrl: String? = null,
    width: Int? = null,
    height: Int? = null,
    onOpenFullscreen: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalRustCordPalette.current
    var streamInline by remember(url) { mutableStateOf(false) }
    var inlineMuted by remember(url) { mutableStateOf(false) }
    val badge = remember(url, filename, width, height) { detectStreamBadge(url, filename, width, height) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF111318),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .clip(RoundedCornerShape(12.dp))
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF1E222D), Color(0xFF101218))
                        )
                    )
                    .clickable {
                        if (!streamInline) onOpenFullscreen()
                    },
                contentAlignment = Alignment.Center
            ) {
                if (streamInline) {
                    val inlinePlayer = remember(url) {
                        ExoPlayer.Builder(context).build().apply {
                            setMediaItem(MediaItem.fromUri(url))
                            playWhenReady = true
                            prepare()
                        }
                    }
                    DisposableEffect(inlinePlayer, lifecycleOwner) {
                        val obs = LifecycleEventObserver { _, ev ->
                            if (ev == Lifecycle.Event.ON_STOP) inlinePlayer.pause()
                        }
                        lifecycleOwner.lifecycle.addObserver(obs)
                        onDispose {
                            lifecycleOwner.lifecycle.removeObserver(obs)
                            inlinePlayer.release()
                        }
                    }
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                player = inlinePlayer
                                useController = true
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xAA000000),
                            modifier = Modifier
                                .size(30.dp)
                                .clickable {
                                    inlineMuted = !inlineMuted
                                    inlinePlayer.volume = if (inlineMuted) 0f else 1f
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    if (inlineMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                    contentDescription = "Mute",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = Color(0xAA000000),
                            modifier = Modifier
                                .size(30.dp)
                                .clickable {
                                    streamInline = false
                                    onOpenFullscreen()
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Fullscreen,
                                    contentDescription = "Fullscreen",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                } else {
                    if (!thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = thumbnailUrl,
                            contentDescription = filename,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.32f))
                        )
                    }

                    // Format / resolution pill
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xB8000000),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = badge,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }

                    // Center play button
                    Surface(
                        shape = CircleShape,
                        color = palette.blurple.copy(alpha = 0.92f),
                        modifier = Modifier
                            .size(52.dp)
                            .clickable { onOpenFullscreen() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = "Stream video",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    // Quick inline stream chip
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xCC1A1C23),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { streamInline = true }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.PlayCircle,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Stream inline",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.sidebarBg)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(
                    Icons.Rounded.OndemandVideo,
                    contentDescription = null,
                    tint = palette.blurple,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = filename,
                        color = palette.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (sizeLabel.isNotBlank()) {
                        Text(
                            text = sizeLabel,
                            color = palette.textMuted,
                            fontSize = 11.sp
                        )
                    }
                }
                IconButton(
                    onClick = { enqueueMediaDownload(context, url, filename) },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = "Save video",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun VideoPlayerDialog(
    url: String,
    filename: String,
    autoPlay: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val speeds = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
    var speedIndex by remember(url) { mutableIntStateOf(1) }
    var isLooping by remember(url) { mutableStateOf(false) }
    var isMuted by remember(url) { mutableStateOf(false) }
    var isBuffering by remember(url) { mutableStateOf(true) }
    var isLive by remember(url) { mutableStateOf(false) }
    var errorText by remember(url) { mutableStateOf<String?>(null) }

    val exoPlayer = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    isBuffering = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_READY) {
                        errorText = null
                        isLive = isCurrentMediaItemLive
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    isBuffering = false
                    errorText = error.message ?: "Unable to stream this video."
                }
            })
            setMediaItem(MediaItem.fromUri(url))
            playWhenReady = autoPlay
            prepare()
        }
    }

    DisposableEffect(exoPlayer, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .systemBarsPadding()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xDD111215))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                if (isLive) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color(0xFFED4245),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text(
                            text = "LIVE",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = filename,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                // Playback speed pill
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xFF2B2D36),
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            speedIndex = (speedIndex + 1) % speeds.size
                            exoPlayer.playbackParameters = PlaybackParameters(speeds[speedIndex])
                        }
                ) {
                    Text(
                        text = "${speeds[speedIndex]}x",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }
                IconButton(
                    onClick = {
                        isLooping = !isLooping
                        exoPlayer.repeatMode = if (isLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Rounded.RepeatOne,
                        contentDescription = "Loop",
                        tint = if (isLooping) Color(0xFF5865F2) else Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = {
                        isMuted = !isMuted
                        exoPlayer.volume = if (isMuted) 0f else 1f
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        contentDescription = "Mute",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = { enqueueMediaDownload(context, url, filename) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = "Download",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = { shareMediaUrl(context, url, filename) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = "Share",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close video", tint = Color.White)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = true
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                if (isBuffering && errorText == null) {
                    CircularProgressIndicator(color = Color(0xFF5865F2))
                }

                errorText?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xE61A1C22),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(20.dp)
                        ) {
                            Icon(
                                Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = Color(0xFFED4245),
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(err, color = Color.White, fontSize = 13.sp)
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = {
                                    errorText = null
                                    isBuffering = true
                                    exoPlayer.prepare()
                                    exoPlayer.playWhenReady = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5865F2))
                            ) {
                                Text("Retry Stream")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ZoomableImageLightbox(
    url: String,
    onDismiss: () -> Unit,
    reverseSearch: Boolean = false
) {
    val context = LocalContext.current
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    var searchMenu by remember { mutableStateOf(false) }
    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }
    val guessedName = remember(url) {
        url.substringBefore('?').substringAfterLast('/').ifBlank { "rustcord_image.png" }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
                .systemBarsPadding()
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(url) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .pointerInput(url) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 4.5f)
                            scale = newScale
                            offset = if (newScale > 1f) {
                                Offset(offset.x + pan.x, offset.y + pan.y)
                            } else {
                                Offset.Zero
                            }
                        }
                    }
            ) {
                AsyncImage(
                    model = url,
                    contentDescription = "Full image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color(0xBB0D0E12))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = guessedName,
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (reverseSearch) {
                    Box {
                        IconButton(onClick = { searchMenu = true }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Reverse image search", tint = Color.White)
                        }
                        androidx.compose.material3.DropdownMenu(expanded = searchMenu, onDismissRequest = { searchMenu = false }) {
                            app.rustcord.android.MessageTransforms.reverseImageSearch(url).forEach { (name, link) ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(name) },
                                    onClick = { searchMenu = false; uriHandler.openUri(link) }
                                )
                            }
                        }
                    }
                }
                IconButton(onClick = { enqueueMediaDownload(context, url, guessedName) }) {
                    Icon(Icons.Rounded.Download, contentDescription = "Save image", tint = Color.White)
                }
                IconButton(onClick = { shareMediaUrl(context, url, guessedName) }) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share image", tint = Color.White)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                }
            }
        }
    }
}

private data class ChannelMediaItem(
    val url: String,
    val title: String,
    val author: String,
    val kind: String, // "IMAGE", "VIDEO", "AUDIO"
    val thumbnailUrl: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelMediaGallerySheet(
    channelName: String,
    messages: List<DiscordMessage>,
    onDismiss: () -> Unit,
    onOpenImage: (String) -> Unit,
    onOpenVideo: (String, String) -> Unit
) {
    val palette = LocalRustCordPalette.current
    var filter by remember { mutableStateOf("ALL") }

    val allMedia = remember(messages) {
        buildList {
            for (msg in messages.asReversed()) {
                val author = msg.author.displayName
                for (att in msg.attachments) {
                    when {
                        att.isImage -> add(ChannelMediaItem(att.url, att.filename, author, "IMAGE", att.proxyUrl ?: att.url))
                        att.isVideo -> add(ChannelMediaItem(att.url, att.filename, author, "VIDEO", att.proxyUrl))
                        att.isAudio -> add(ChannelMediaItem(att.url, att.filename, author, "AUDIO"))
                    }
                }
                for (emb in msg.embeds) {
                    if (!emb.videoUrl.isNullOrBlank()) {
                        add(ChannelMediaItem(emb.videoUrl, emb.title ?: "Embedded Video", author, "VIDEO", emb.imageUrl))
                    } else if (!emb.imageUrl.isNullOrBlank()) {
                        add(ChannelMediaItem(emb.imageUrl, emb.title ?: "Image", author, "IMAGE", emb.imageUrl))
                    }
                }
                for (streamUrl in extractStreamUrls(msg.content)) {
                    add(ChannelMediaItem(streamUrl, streamUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Video Stream" }, author, "VIDEO"))
                }
            }
        }
    }

    val filtered = remember(allMedia, filter) {
        if (filter == "ALL") allMedia else allMedia.filter { it.kind == filter }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 560.dp)
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PermMedia, contentDescription = null, tint = palette.blurple)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Media in #$channelName",
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${filtered.size} items",
                    color = palette.textMuted,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL" to "All", "IMAGE" to "Images", "VIDEO" to "Videos", "AUDIO" to "Audio").forEach { (key, label) ->
                    FilterChip(
                        selected = filter == key,
                        onClick = { filter = key },
                        label = { Text(label, fontSize = 12.sp) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            if (filtered.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                ) {
                    Text(
                        text = "No media loaded in this channel yet.",
                        color = palette.textMuted,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    items(filtered) { item ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.inputBg)
                                .clickable {
                                    onDismiss()
                                    when (item.kind) {
                                        "IMAGE" -> onOpenImage(item.url)
                                        "VIDEO", "AUDIO" -> onOpenVideo(item.url, item.title)
                                    }
                                }
                        ) {
                            if (!item.thumbnailUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = item.thumbnailUrl,
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    when (item.kind) {
                                        "VIDEO" -> Icons.Rounded.OndemandVideo
                                        "AUDIO" -> Icons.Rounded.GraphicEq
                                        else -> Icons.Rounded.Image
                                    },
                                    contentDescription = null,
                                    tint = palette.blurple,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            if (item.kind == "VIDEO") {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xBB000000),
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.PlayArrow,
                                            contentDescription = "Play",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun formatMediaTime(ms: Long): String {
    val totalSecs = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSecs / 60L
    val secs = totalSecs % 60L
    return String.format("%d:%02d", mins, secs)
}
