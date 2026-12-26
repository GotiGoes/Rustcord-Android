package app.rustcord.android.ui

import app.rustcord.android.DiscordUser
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddReaction
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rustcord.android.DiscordReaction
import coil.compose.AsyncImage

/** Server rail entry: morphs from circle to squircle, with Discord's left pill and mention badge. */
@Composable
fun RailIcon(
    selected: Boolean,
    onClick: () -> Unit,
    unread: Boolean = false,
    mentions: Int = 0,
    content: @Composable () -> Unit
) {
    val palette = LocalRustCordPalette.current
    val pill by animateDpAsState(if (selected) 40.dp else if (unread) 8.dp else 0.dp, label = "pill")
    val corner by animateDpAsState(if (selected) 16.dp else 14.dp, label = "corner")
    val fill by animateColorAsState(if (selected) palette.blurple else palette.chatBg, label = "fill")
    Box(Modifier.fillMaxWidth().height(48.dp)) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = (-4).dp)
                .size(width = 8.dp, height = pill)
                .clip(RoundedCornerShape(4.dp))
                .background(palette.textPrimary)
        )
        Box(Modifier.align(Alignment.Center).size(48.dp)) {
            Surface(
                shape = RoundedCornerShape(corner),
                color = fill,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(corner)).clickable(onClick = onClick)
            ) {
                content()
            }
            if (mentions > 0) {
                MentionBadge(
                    mentions,
                    Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp),
                    ring = palette.railBg
                )
            }
        }
    }
}

@Composable
fun MentionBadge(count: Int, modifier: Modifier = Modifier, ring: Color = Color.Transparent) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(CircleShape)
            .background(ring)
            .padding(2.dp)
            .clip(CircleShape)
            .background(LocalRustCordPalette.current.dnd)
            .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
            .padding(horizontal = 4.dp)
    ) {
        Text(
            when { count >= 1000 -> "${count / 1000}K"; count > 99 -> "99+"; else -> "$count" },
            color = Color.White,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/** Discord's status shapes: dot, crescent moon, do-not-disturb bar, hollow ring. */
@Composable
fun StatusBadge(status: String, ring: Color, size: Dp = 14.dp, modifier: Modifier = Modifier) {
    val palette = LocalRustCordPalette.current
    val color = when (status) {
        "online" -> palette.online
        "idle" -> palette.idle
        "dnd" -> palette.dnd
        else -> palette.offline
    }
    Canvas(modifier.size(size)) {
        val outer = this.size.minDimension / 2f
        val r = outer * 0.68f
        drawCircle(ring, outer)
        drawCircle(color, r)
        when (status) {
            "idle" -> drawCircle(ring, r * 0.7f, Offset(center.x - r * 0.45f, center.y - r * 0.45f))
            "dnd" -> drawRoundRect(
                ring,
                topLeft = Offset(center.x - r * 0.65f, center.y - r * 0.2f),
                size = Size(r * 1.3f, r * 0.4f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(r * 0.2f)
            )
            "online" -> Unit
            else -> drawCircle(ring, r * 0.5f)
        }
    }
}

/** The curved line joining a reply preview to the reply's avatar. */
@Composable
fun ReplySpine(modifier: Modifier = Modifier) {
    val color = LocalRustCordPalette.current.textMuted.copy(alpha = 0.55f)
    Canvas(modifier.size(width = 32.dp, height = 14.dp)) {
        val stroke = 2.dp.toPx()
        val x = 4.dp.toPx()
        val y = size.height / 2f
        val path = Path().apply {
            moveTo(x, size.height)
            quadraticBezierTo(x, y, x + 8.dp.toPx(), y)
            lineTo(size.width - 3.dp.toPx(), y)
        }
        drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

/** Reaction pills that wrap onto new lines, with rolling counts and an add button. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun ReactionBar(
    reactions: List<DiscordReaction>,
    onToggle: (DiscordReaction) -> Unit,
    onShowUsers: (DiscordReaction) -> Unit,
    onAdd: () -> Unit
) {
    val palette = LocalRustCordPalette.current
    val shape = RoundedCornerShape(9.dp)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        reactions.forEach { r ->
            val fill by animateColorAsState(
                if (r.me) palette.blurple.copy(alpha = 0.24f) else palette.elevatedBg,
                label = "reaction"
            )
            Surface(
                shape = shape,
                color = fill,
                border = BorderStroke(1.dp, if (r.me) palette.blurple else palette.divider),
                modifier = Modifier
                    .clip(shape)
                    .combinedClickable(onClick = { onToggle(r) }, onLongClick = { onShowUsers(r) })
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.height(30.dp).padding(horizontal = 9.dp)
                ) {
                    if (r.emojiId.isNullOrBlank()) {
                        Text(r.emojiName, fontSize = 15.sp)
                    } else {
                        AsyncImage(
                            model = "https://cdn.discordapp.com/emojis/${r.emojiId}.png?size=48",
                            contentDescription = r.emojiName,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    AnimatedContent(
                        targetState = r.count,
                        transitionSpec = {
                            val up = targetState > initialState
                            slideInVertically { if (up) it else -it } togetherWith
                                slideOutVertically { if (up) -it else it }
                        },
                        label = "count"
                    ) { count ->
                        Text(
                            "$count",
                            color = if (r.me) palette.textPrimary else palette.textSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        Surface(
            shape = shape,
            color = palette.elevatedBg,
            modifier = Modifier.clip(shape).clickable(onClick = onAdd)
        ) {
            Box(Modifier.size(width = 36.dp, height = 30.dp), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.AddReaction,
                    contentDescription = "Add reaction",
                    tint = palette.textMuted,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
fun TypingRow(names: List<String>, users: Map<String, DiscordUser> = emptyMap(), colors: Map<String, Color> = emptyMap()) {
    val palette = LocalRustCordPalette.current
    val phase by rememberInfiniteTransition(label = "typing").animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    val text = when (names.size) {
        1 -> "${names[0]} is typing…"
        2 -> "${names[0]} and ${names[1]} are typing…"
        3 -> "${names[0]}, ${names[1]} and ${names[2]} are typing…"
        else -> "Several people are typing…"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp)
    ) {
        Canvas(Modifier.size(width = 26.dp, height = 8.dp)) {
            val radius = 3.dp.toPx()
            repeat(3) { i ->
                val distance = kotlin.math.abs(((phase - i + 3f) % 3f) - 0.5f)
                val lift = (1f - distance).coerceIn(0f, 1f)
                drawCircle(
                    palette.textSecondary.copy(alpha = 0.35f + 0.65f * lift),
                    radius * (0.8f + 0.2f * lift),
                    Offset(radius + i * 9.dp.toPx(), size.height / 2f)
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        val typers = names.take(3).mapNotNull { users[it] }
        if (typers.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                typers.forEach { UserAvatar(it, size = 18) }
            }
            Spacer(Modifier.width(6.dp))
        }
        val styled = androidx.compose.ui.text.buildAnnotatedString {
            append(text)
            var from = 0
            if (names.size <= 3) names.forEach { n ->
                val at = text.indexOf(n, from)
                if (at >= 0) {
                    from = at + n.length
                    colors[n]?.let { addStyle(androidx.compose.ui.text.SpanStyle(color = it), at, from) }
                }
            }
        }
        Text(styled, color = palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** Pulsing placeholder messages shown while a channel loads. */
@Composable
fun MessageSkeleton(modifier: Modifier = Modifier) {
    val block = LocalRustCordPalette.current.textMuted.copy(alpha = 0.22f)
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
        label = "pulse"
    )
    val rows = listOf(0.82f to 0.55f, 0.6f to 0f, 0.9f to 0.7f, 0.45f to 0f, 0.75f to 0.4f, 0.65f to 0f, 0.88f to 0.5f)
    Column(
        verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.Bottom),
        modifier = modifier.alpha(pulse).padding(14.dp)
    ) {
        rows.forEach { (first, second) ->
            Row {
                Box(Modifier.size(40.dp).clip(CircleShape).background(block))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.width(96.dp).height(12.dp).clip(CircleShape).background(block))
                    Box(Modifier.fillMaxWidth(first).height(12.dp).clip(CircleShape).background(block))
                    if (second > 0f) {
                        Box(Modifier.fillMaxWidth(second).height(12.dp).clip(CircleShape).background(block))
                    }
                }
            }
        }
    }
}
