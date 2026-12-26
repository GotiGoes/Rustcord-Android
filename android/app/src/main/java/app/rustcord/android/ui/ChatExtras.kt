package app.rustcord.android.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.offset
import app.rustcord.android.DiscordAttachment
import app.rustcord.android.MessageTransforms
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

/** Asks before opening links that leave Discord, like desktop RustCord's leaving.rs. */
@Composable
fun LinkGuard(alwaysTrust: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<String?>(null) }
    val open: (String) -> Unit = { url ->
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
    val handler = remember(alwaysTrust, context) {
        object : UriHandler {
            override fun openUri(uri: String) {
                if (alwaysTrust || MessageTransforms.isTrustedLink(uri)) open(uri) else pending = uri
            }
        }
    }
    CompositionLocalProvider(LocalUriHandler provides handler) { content() }
    pending?.let { url ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Leaving RustCord") },
            text = {
                Column {
                    Text("This link goes to ${MessageTransforms.hostOf(url).ifBlank { "another site" }}:")
                    Spacer(Modifier.height(8.dp))
                    Text(url, maxLines = 6, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { pending = null; open(url) }) { Text("Visit site") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Go back") } }
        )
    }
}

/** Swipe a message left to reply. Rightward drags stay with the navigation drawer. */
fun Modifier.swipeToReply(onReply: () -> Unit): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    val trigger = with(LocalDensity.current) { 64.dp.toPx() }
    val reply by rememberUpdatedState(onReply)
    var dragged by remember { mutableFloatStateOf(0f) }
    this
        .offset { IntOffset(dragged.roundToInt(), 0) }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var armed = false
                fun move(delta: Float) {
                    dragged = (dragged + delta).coerceIn(-trigger * 1.4f, 0f)
                    val past = dragged <= -trigger
                    if (past && !armed) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    armed = past
                }
                val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                    if (over < 0f) {
                        change.consume()
                        move(over)
                    }
                }
                if (start != null) {
                    val finished = horizontalDrag(start.id) { change ->
                        move(change.positionChange().x)
                        change.consume()
                    }
                    if (finished && armed) reply()
                }
                dragged = 0f
            }
        }
}

/** Covers a SPOILER_ attachment until it is tapped. */
@Composable
fun SpoilerCover(key: String, spoiler: Boolean, content: @Composable () -> Unit) {
    var revealed by remember(key) { mutableStateOf(!spoiler) }
    if (revealed) {
        content()
    } else {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color(0xFF1E1F22),
            modifier = Modifier.fillMaxWidth(0.84f).height(120.dp).clickable { revealed = true }
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.VisibilityOff, contentDescription = null, tint = Color(0xFFB5BAC1))
                Text("SPOILER · tap to show", color = Color(0xFFF2F3F5), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Discord-style grid for several images in one message. */
@Composable
fun ImageMosaic(images: List<DiscordAttachment>, onImageClick: (String) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(0.92f).clip(RoundedCornerShape(8.dp))
    ) {
        // An odd count gets one wide picture first, then pairs.
        val rows = if (images.size % 2 == 1) listOf(images.take(1)) + images.drop(1).chunked(2) else images.chunked(2)
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { att ->
                    Box(Modifier.weight(1f).height(if (row.size == 1) 180.dp else 130.dp)) {
                        SpoilerTile(att, onImageClick)
                    }
                }
            }
        }
    }
}

@Composable
private fun SpoilerTile(att: DiscordAttachment, onImageClick: (String) -> Unit) {
    var revealed by remember(att.id) { mutableStateOf(!MessageTransforms.isSpoilerFile(att.filename)) }
    if (revealed) {
        AsyncImage(
            model = att.url,
            contentDescription = att.filename,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clickable { onImageClick(att.url) }
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize().background(Color(0xFF1E1F22)).clickable { revealed = true }
        ) {
            Text("SPOILER", color = Color(0xFFF2F3F5), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private const val PREVIEW_LIMIT = 50 * 1024

private fun fetchTextPreview(url: String): String {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 15_000
    connection.readTimeout = 15_000
    try {
        check(connection.responseCode == 200) { "HTTP ${connection.responseCode}" }
        return connection.inputStream.use { stream ->
            val buffer = ByteArray(PREVIEW_LIMIT)
            var total = 0
            while (total < buffer.size) {
                val n = stream.read(buffer, total, buffer.size - total)
                if (n < 0) break
                total += n
            }
            String(buffer, 0, total, Charsets.UTF_8)
        }
    } finally {
        connection.disconnect()
    }
}

/** Text and source attachments: tap to preview with highlighting, then copy (CopyFileContents). */
@Composable
fun TextFilePreview(att: DiscordAttachment, language: String) {
    val palette = LocalRustCordPalette.current
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    var expanded by remember(att.id) { mutableStateOf(false) }
    var body by remember(att.id) { mutableStateOf<String?>(null) }
    var error by remember(att.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(att.id, expanded) {
        if (expanded && body == null) {
            error = null
            withContext(Dispatchers.IO) { runCatching { fetchTextPreview(att.url) } }
                .onSuccess { body = it }
                .onFailure { error = it.message ?: "Couldn't load the file" }
        }
    }

    Surface(shape = RoundedCornerShape(8.dp), color = palette.sidebarBg, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp)) {
            Text(att.filename, color = palette.textPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(att.formattedSize, color = palette.textMuted, fontSize = 11.sp)
            if (expanded) {
                val text = body
                when {
                    text != null -> {
                        val shown = remember(text) {
                            buildAnnotatedString { appendCodeBlock(text.take(8000), language) }
                        }
                        Box(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
                            Text(shown, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                        if (text.length > 8000 || att.size > PREVIEW_LIMIT) {
                            Text("Preview cut short", color = palette.textMuted, fontSize = 11.sp)
                        }
                    }
                    error != null -> Text(error.orEmpty(), color = palette.dnd, fontSize = 12.sp)
                    else -> Text("Loading…", color = palette.textMuted, fontSize = 12.sp)
                }
            }
            Row {
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide" else "Preview") }
                if (expanded && body != null) {
                    TextButton(onClick = { clipboard.setText(AnnotatedString(body.orEmpty())) }) { Text("Copy") }
                }
                TextButton(onClick = { uriHandler.openUri(att.url) }) { Text("Open") }
            }
        }
    }
}
