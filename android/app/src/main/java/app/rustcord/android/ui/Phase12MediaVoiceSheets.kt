package app.rustcord.android.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.DiscordSoundboardSound
import app.rustcord.android.IncomingDmCall
import coil.compose.AsyncImage
import java.io.ByteArrayOutputStream
import kotlin.math.max

@Composable
fun IncomingCallBanner(
    call: IncomingDmCall,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    Surface(
        color = Color(0xFF1F3B2C),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            if (call.callerAvatarUrl != null) {
                AsyncImage(
                    model = call.callerAvatarUrl,
                    contentDescription = call.callerName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(38.dp).clip(CircleShape)
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.blurple)
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    call.callerName,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text("Incoming Voice Call…", color = Color(0xFFA6F4C5), fontSize = 12.sp)
            }
            FilledIconButton(
                onClick = onDecline,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = palette.dnd, contentColor = Color.White),
                modifier = Modifier.size(38.dp)
            ) {
                Icon(Icons.Rounded.CallEnd, contentDescription = "Decline", modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = onAccept,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = palette.online, contentColor = Color.White),
                modifier = Modifier.size(38.dp)
            ) {
                Icon(Icons.Rounded.Call, contentDescription = "Accept", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundboardSheet(
    sounds: List<DiscordSoundboardSound>,
    onPlaySound: (DiscordSoundboardSound) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(sounds, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) sounds else sounds.filter { it.name.lowercase().contains(q) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 260.dp, max = 500.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("Voice Soundboard", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                placeholder = { Text("Search sounds...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(150.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No soundboard clips found in this server.",
                        color = palette.textMuted,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filtered, key = { it.soundId }) { sound ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.elevatedBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPlaySound(sound) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    sound.emojiName?.takeIf { it.isNotBlank() } ?: "🔊",
                                    fontSize = 20.sp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    sound.name,
                                    color = palette.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

data class PendingAttachmentDraft(
    val filename: String,
    val bytes: ByteArray,
    val mimeType: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentPreviewSheet(
    draft: PendingAttachmentDraft,
    initialCaption: String,
    onSend: (finalFilename: String, finalBytes: ByteArray, caption: String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    val isImage = remember(draft.mimeType, draft.filename) {
        draft.mimeType.startsWith("image/") ||
            draft.filename.lowercase().let { it.endsWith(".png") || it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".webp") }
    }
    var isSpoiler by remember(draft.filename) { mutableStateOf(draft.filename.startsWith("SPOILER_")) }
    var compressImage by remember { mutableStateOf(isImage && draft.bytes.size > 1_200_000) }
    var rotationDegrees by remember { mutableStateOf(0) }
    var caption by remember(initialCaption) { mutableStateOf(initialCaption) }

    val previewBitmap = remember(draft.bytes, rotationDegrees) {
        if (!isImage) null
        else runCatching {
            val opts = BitmapFactory.Options().apply { inSampleSize = if (draft.bytes.size > 3_000_000) 2 else 1 }
            val raw = BitmapFactory.decodeByteArray(draft.bytes, 0, draft.bytes.size, opts) ?: return@runCatching null
            if (rotationDegrees % 360 == 0) raw
            else {
                val m = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
            }
        }.getOrNull()
    }

    val sizeKb = draft.bytes.size / 1024

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.sidebarBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AttachFile, contentDescription = null, tint = palette.blurple, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isSpoiler && !draft.filename.startsWith("SPOILER_")) "SPOILER_${draft.filename}" else draft.filename,
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text("${sizeKb} KB • ${draft.mimeType}", color = palette.textMuted, fontSize = 11.5.sp)
                }
                if (isImage) {
                    IconButton(onClick = { rotationDegrees = (rotationDegrees + 90) % 360 }) {
                        Icon(Icons.Rounded.RotateRight, contentDescription = "Rotate 90°", tint = palette.textPrimary)
                    }
                }
            }

            if (previewBitmap != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.chatBg)
                ) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = draft.filename,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)
                    )
                    if (isSpoiler) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .matchParentSize()
                                .background(Color.Black.copy(alpha = 0.72f))
                        ) {
                            Surface(shape = RoundedCornerShape(16.dp), color = Color(0xCC1E1F22)) {
                                Text(
                                    "SPOILER",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Mark as Spoiler", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("Prefixes filename with SPOILER_ so Discord blurs it", color = palette.textMuted, fontSize = 11.5.sp)
                }
                Switch(checked = isSpoiler, onCheckedChange = { isSpoiler = it })
            }

            if (isImage) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Compress Image", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Resize to max 1600px JPEG (faster upload)", color = palette.textMuted, fontSize = 11.5.sp)
                    }
                    Switch(checked = compressImage, onCheckedChange = { compressImage = it })
                }
            }

            OutlinedTextField(
                value = caption,
                onValueChange = { caption = it },
                label = { Text("Optional caption") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    val outBytes = if (isImage && (compressImage || rotationDegrees % 360 != 0)) {
                        processImageBytes(draft.bytes, rotationDegrees, compressImage) ?: draft.bytes
                    } else {
                        draft.bytes
                    }
                    val baseName = if (isImage && compressImage && !draft.filename.lowercase().endsWith(".jpg")) {
                        draft.filename.substringBeforeLast('.') + ".jpg"
                    } else {
                        draft.filename
                    }
                    val finalName = if (isSpoiler && !baseName.startsWith("SPOILER_")) "SPOILER_$baseName" else baseName
                    onSend(finalName, outBytes, caption)
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.blurple),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Send Attachment", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

private fun processImageBytes(rawBytes: ByteArray, rotationDegrees: Int, compress: Boolean): ByteArray? {
    return runCatching {
        var bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@runCatching null
        if (rotationDegrees % 360 != 0) {
            val m = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (rotated != bmp) bmp.recycle()
            bmp = rotated
        }
        if (compress) {
            val maxDim = max(bmp.width, bmp.height)
            if (maxDim > 1600) {
                val scale = 1600f / maxDim.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled != bmp) bmp.recycle()
                bmp = scaled
            }
        }
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, if (compress) 82 else 94, baos)
        bmp.recycle()
        baos.toByteArray()
    }.getOrNull()
}
