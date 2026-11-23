package com.charan.squeeze.ui

import android.graphics.Bitmap
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.charan.squeeze.Category
import com.charan.squeeze.MediaFile
import com.charan.squeeze.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun iconFor(c: Category?): ImageVector = when (c) {
    Category.PHOTOS -> Icons.Rounded.Photo
    Category.VIDEOS -> Icons.Rounded.Movie
    Category.PDFS -> Icons.Rounded.PictureAsPdf
    Category.DOCS -> Icons.Rounded.Description
    Category.OTHER, null -> Icons.Rounded.Archive
}

@Composable
fun CategoryBadge(c: Category?, size: Dp = 44.dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size / 3))
            .background(Brush.linearGradient(Palette.accent(c))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(iconFor(c), null, tint = Color.White, modifier = Modifier.size(size * 0.52f))
    }
}

@Composable
fun GradientButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (enabled) Palette.Primary else Brush.linearGradient(listOf(Palette.Stroke, Palette.Stroke)))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.then(if (onClick != null) Modifier.clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(24.dp),
        color = Palette.Surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, Palette.Stroke),
    ) { content() }
}

// ---------------------------------------------------------------- thumbnails

private val thumbCache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

@Composable
fun Thumb(file: MediaFile, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(thumbCache.get(file.path), file.path) {
        if (value == null && file.uri != null) {
            value = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.loadThumbnail(file.uri, Size(320, 320), null) }
                    .getOrNull()?.also { thumbCache.put(file.path, it) }
            }
        }
    }
    val b = bmp
    if (b != null) {
        Image(b.asImageBitmap(), null, modifier = modifier, contentScale = ContentScale.Crop)
    } else {
        Shimmer(modifier)
    }
}

@Composable
fun Shimmer(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "x",
    )
    Box(
        modifier.background(
            Brush.linearGradient(
                listOf(Palette.Surface2, Palette.Stroke, Palette.Surface2),
                start = Offset(x * 600f - 300f, 0f),
                end = Offset(x * 600f, 300f),
            )
        )
    )
}

// ---------------------------------------------------------------- progress ring

@Composable
fun Ring(fraction: Float, modifier: Modifier = Modifier, stroke: Dp = 16.dp, content: @Composable BoxScope.() -> Unit) {
    val anim by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(600, easing = FastOutSlowInEasing), label = "ring")
    val spin = rememberInfiniteTransition(label = "spin")
    val glow by spin.animateFloat(0.35f, 0.8f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "glow")
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            drawArc(Palette.Surface2, 0f, 360f, false, style = Stroke(w))
            drawArc(
                brush = Brush.sweepGradient(listOf(Palette.Violet, Palette.Cyan, Palette.Green, Palette.Violet)),
                startAngle = -90f,
                sweepAngle = 360f * anim,
                useCenter = false,
                style = Stroke(w, cap = StrokeCap.Round),
                alpha = 0.6f + glow * 0.4f,
            )
        }
        content()
    }
}

// ---------------------------------------------------------------- bottom selection bar

@Composable
fun SelectionBar(count: Int, bytes: Long, saving: Long, onClear: () -> Unit, onCompress: () -> Unit) {
    AnimatedVisibility(
        visible = count > 0,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(12.dp),
            shape = RoundedCornerShape(26.dp),
            color = Palette.Surface2,
            border = androidx.compose.foundation.BorderStroke(1.dp, Palette.Stroke),
            shadowElevation = 12.dp,
        ) {
            Row(Modifier.padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(onClick = onClear)
                ) {
                    Text("$count selected · ${formatSize(bytes)}", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("≈ ${formatSize(saving)} to save · tap to clear", color = Palette.Green, style = MaterialTheme.typography.bodySmall)
                }
                GradientButton("Compress", onClick = onCompress)
            }
        }
    }
}

@Composable
fun Pill(text: String, color: Color = Palette.Green) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) { Text(text, color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold) }
}
