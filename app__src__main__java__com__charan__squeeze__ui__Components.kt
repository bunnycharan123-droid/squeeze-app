package com.charan.squeeze.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charan.squeeze.Category
import com.charan.squeeze.MediaFile
import com.charan.squeeze.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

fun iconFor(c: Category?): ImageVector = when (c) {
    Category.PHOTOS -> Icons.Rounded.Photo
    Category.VIDEOS -> Icons.Rounded.Movie
    Category.PDFS -> Icons.Rounded.PictureAsPdf
    Category.DOCS -> Icons.Rounded.Description
    Category.OTHER, null -> Icons.Rounded.Archive
}

// ---------------------------------------------------------------- motion helpers

/** Springy press feedback used on every tappable card – the "feel" of premium apps. */
fun Modifier.bounceClick(enabled: Boolean = true, haptic: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.96f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    val h = LocalHapticFeedback.current
    this
        .scale(scale)
        .clickable(interactionSource = source, indication = null, enabled = enabled) {
            if (haptic) h.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

/** Slowly drifting gradient for hero surfaces. */
@Composable
fun rememberHeroBrush(): Brush {
    val t = rememberInfiniteTransition(label = "hero")
    val x by t.animateFloat(0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Reverse), label = "x")
    return Brush.linearGradient(
        Palette.HeroColors,
        start = Offset(-400f + 600f * x, 0f),
        end = Offset(900f + 600f * x, 1200f),
    )
}

/** Fades and slides children in with a small delay – for staggered entrance. */
@Composable
fun Appear(index: Int, content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(60L * index)
        a.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
    }
    Box(Modifier.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 40f }) { content() }
}

// ---------------------------------------------------------------- building blocks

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
    val disabled = Brush.linearGradient(listOf(Palette.Stroke, Palette.Stroke))
    Box(
        modifier
            .bounceClick(enabled = enabled, onClick = onClick)
            .clip(RoundedCornerShape(18.dp))
            .background(if (enabled) Palette.Primary else disabled)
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
        modifier = if (onClick != null) modifier.bounceClick(onClick = onClick) else modifier,
        shape = RoundedCornerShape(24.dp),
        color = Palette.Surface,
        border = BorderStroke(1.dp, Palette.Stroke),
        shadowElevation = if (Palette.isDark) 0.dp else 2.dp,
    ) { content() }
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

// ---------------------------------------------------------------- storage bar

@Composable
fun StorageBar(total: Long, free: Long, canSave: Long) {
    if (total <= 0) return
    val used = (total - free).coerceAtLeast(0)
    val usedF by animateFloatAsState(used.toFloat() / total, tween(900), label = "used")
    val saveF by animateFloatAsState((canSave.toFloat() / total).coerceAtMost(usedF), tween(1100), label = "save")
    val track = Palette.Surface2
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("Phone storage", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("${formatSize(free)} free of ${formatSize(total)}", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(12.dp))
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(CircleShape)
            ) {
                drawRect(track)
                drawRect(Brush.horizontalGradient(listOf(Palette.Violet, Palette.Cyan)), size = size.copy(width = size.width * (usedF - saveF)))
                drawRect(
                    Palette.Green,
                    topLeft = Offset(size.width * (usedF - saveF), 0f),
                    size = size.copy(width = size.width * saveF),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Legend(Palette.Violet, "Used")
                Legend(Palette.Green, "Squeeze can free ${formatSize(canSave)}")
            }
        }
    }
}

@Composable
private fun Legend(c: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
    }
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
    val x by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "x")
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

/** Loads a file as a screen-sized bitmap (for the before/after view). */
@Composable
fun rememberFileBitmap(path: String, maxSide: Int = 2048): Bitmap? {
    val bmp by produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, o)
                var sample = 1
                while (maxOf(o.outWidth, o.outHeight) / sample > maxSide) sample *= 2
                val raw = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                // respect EXIF rotation
                val rot = when (android.media.ExifInterface(path).getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL,
                )) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
                if (rot == 0f || raw == null) raw
                else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, android.graphics.Matrix().apply { postRotate(rot) }, true)
            }.getOrNull()
        }
    }
    return bmp
}

// ---------------------------------------------------------------- before / after slider

@Composable
fun CompareSlider(beforePath: String, afterPath: String, modifier: Modifier = Modifier) {
    BitmapCompare(rememberFileBitmap(beforePath), rememberFileBitmap(afterPath), modifier)
}

/** Drag-to-reveal comparison of two images of the same scene. Double-tap zooms both. */
@Composable
fun BitmapCompare(
    before: Bitmap?,
    after: Bitmap?,
    modifier: Modifier = Modifier,
    beforeLabel: String = "ORIGINAL",
    afterLabel: String = "SQUEEZED",
    background: Color = Color.Black,
) {
    var split by remember { mutableFloatStateOf(0.5f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    val zoomAnim by animateFloatAsState(zoom, spring(stiffness = Spring.StiffnessLow), label = "zoom")
    val haptic = LocalHapticFeedback.current

    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(background)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, drag ->
                    change.consume()
                    split = (split + drag / size.width).coerceIn(0f, 1f)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    zoom = if (zoom > 1f) 1f else 2.5f
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                })
            }
    ) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
        if (before == null || after == null) {
            Shimmer(Modifier.fillMaxSize())
        } else {
            Image(
                after.asImageBitmap(), afterLabel,
                Modifier.fillMaxSize().scale(zoomAnim), contentScale = ContentScale.Fit,
            )
            Image(
                before.asImageBitmap(), beforeLabel,
                Modifier
                    .fillMaxSize()
                    .drawWithContent { clipRect(right = size.width * split) { this@drawWithContent.drawContent() } }
                    .scale(zoomAnim),
                contentScale = ContentScale.Fit,
            )
            Box(
                Modifier
                    .offset { IntOffset((widthPx * split).roundToInt() - 1.dp.roundToPx(), 0) }
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(Color.White)
            )
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset((widthPx * split).roundToInt() - 22.dp.roundToPx(), 0) }
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.UnfoldMore, null, tint = Palette.Violet, modifier = Modifier.size(26.dp).rotate(90f))
            }
            Tag(beforeLabel, Modifier.align(Alignment.TopStart))
            Tag(afterLabel, Modifier.align(Alignment.TopEnd))
        }
    }
}

@Composable
private fun Tag(text: String, modifier: Modifier) {
    Box(
        modifier
            .padding(12.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) { Text(text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp) }
}

// ---------------------------------------------------------------- progress ring

@Composable
fun Ring(fraction: Float, modifier: Modifier = Modifier, stroke: Dp = 18.dp, content: @Composable BoxScope.() -> Unit) {
    val anim by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(700, easing = FastOutSlowInEasing), label = "ring")
    val spin = rememberInfiniteTransition(label = "spin")
    val glow by spin.animateFloat(0.4f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "glow")
    val rot by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "rot")
    val track = Palette.Surface2
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            drawArc(track, 0f, 360f, false, style = Stroke(w))
            drawArc(
                brush = Brush.sweepGradient(listOf(Palette.Violet, Palette.Cyan, Palette.Green, Palette.Violet)),
                startAngle = -90f,
                sweepAngle = 360f * anim,
                useCenter = false,
                style = Stroke(w, cap = StrokeCap.Round),
            )
            // orbiting spark at the head of the arc
            if (anim < 1f) {
                val r = (size.minDimension - w) / 2f
                val a = Math.toRadians((rot).toDouble())
                drawCircle(
                    Color.White.copy(alpha = glow * 0.9f), radius = w / 3,
                    center = Offset(center.x + r * cos(a).toFloat(), center.y + r * sin(a).toFloat()),
                )
            }
        }
        content()
    }
}

// ---------------------------------------------------------------- confetti

@Composable
fun Confetti(modifier: Modifier = Modifier) {
    val pieces = remember {
        List(70) {
            floatArrayOf(Random.nextFloat(), Random.nextFloat() * -0.6f, 0.4f + Random.nextFloat() * 0.8f, Random.nextFloat() * 360f, Random.nextInt(5).toFloat())
        }
    }
    val colors = listOf(Palette.Violet, Palette.Cyan, Palette.Green, Palette.Pink, Palette.Amber)
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(2600, easing = LinearEasing)) }
    if (t.value >= 1f) return
    Canvas(modifier) {
        pieces.forEach { p ->
            val y = (p[1] + t.value * p[2] * 1.6f) * size.height
            val x = p[0] * size.width + sin((t.value * 8 + p[3]).toDouble()).toFloat() * 30f
            drawRect(
                colors[p[4].toInt()].copy(alpha = 1f - t.value * 0.6f),
                topLeft = Offset(x, y),
                size = androidx.compose.ui.geometry.Size(14f, 8f),
            )
        }
    }
}

// ---------------------------------------------------------------- bottom selection bar

@Composable
fun SelectionBar(count: Int, bytes: Long, saving: Long, onClear: () -> Unit, onCompress: () -> Unit) {
    AnimatedVisibility(
        visible = count > 0,
        enter = slideInVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy)) { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        val countAnim by animateFloatAsState(count.toFloat(), tween(250), label = "count")
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(12.dp),
            shape = RoundedCornerShape(26.dp),
            color = Palette.Surface2,
            border = BorderStroke(1.dp, Palette.Stroke),
            shadowElevation = 16.dp,
        ) {
            Row(Modifier.padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(onClick = onClear)
                ) {
                    Text(
                        "${countAnim.roundToInt()} selected · ${formatSize(bytes)}",
                        style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(if (saving > 0) "≈ ${formatSize(saving)} to save · tap to clear" else "Already optimised – little to save · tap to clear", color = if (saving > 0) Palette.Green else Palette.Muted, style = MaterialTheme.typography.bodySmall)
                }
                GradientButton("Squeeze", onClick = onCompress)
            }
        }
    }
}
