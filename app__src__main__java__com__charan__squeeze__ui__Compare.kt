package com.charan.squeeze.ui

import android.graphics.Bitmap
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import android.graphics.pdf.PdfRenderer
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charan.squeeze.Category
import com.charan.squeeze.ComparePair
import com.charan.squeeze.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.zip.CRC32
import java.util.zip.ZipFile

// =================================================================== full-screen compare

/** Before/after view for any file type. Photos, video frames and PDF pages use the slider;
 *  Office files and zips are verified byte-for-byte. */
@Composable
fun CompareScreen(
    pairs: List<ComparePair>,
    index: Int,
    onIndex: (Int) -> Unit,
    onClose: () -> Unit,
    onRestore: ((ComparePair) -> Unit)? = null,
    onDropBackup: ((ComparePair) -> Unit)? = null,
) {
    val p = pairs[index]
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    confirm?.let { what ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (what == "restore") "Restore original?" else "Delete original?") },
            text = {
                Text(
                    if (what == "restore") "${p.name} goes back to its original size (${formatSize(p.beforeSize)}). The squeezed copy is removed."
                    else "The squeezed file stays. The original backup (${formatSize(p.beforeSize)}) is deleted to free space. This can't be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    if (what == "restore") onRestore?.invoke(p) else onDropBackup?.invoke(p)
                }) { Text(if (what == "restore") "Restore" else "Delete", color = if (what == "restore") Palette.Violet else Palette.Red) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF05070C))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }
            CategoryBadge(p.category, 34.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${index + 1} of ${pairs.size}", color = Color.White.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "File options", tint = Color.White) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Open original (backup)") },
                        leadingIcon = { Icon(Icons.Rounded.History, null) },
                        onClick = { menu = false; FileActions.open(ctx, p.before) },
                    )
                    DropdownMenuItem(
                        text = { Text("Open squeezed file") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                        onClick = { menu = false; FileActions.open(ctx, p.after) },
                    )
                    DropdownMenuItem(
                        text = { Text("Share squeezed file") },
                        leadingIcon = { Icon(Icons.Rounded.Share, null) },
                        onClick = { menu = false; FileActions.share(ctx, p.after) },
                    )
                    DropdownMenuItem(
                        text = { Text("Show in backup folder") },
                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                        onClick = { menu = false; FileActions.openBackupFolder(ctx, File(p.before).parentFile) },
                    )
                    if (onRestore != null) DropdownMenuItem(
                        text = { Text("Restore original") },
                        leadingIcon = { Icon(Icons.Rounded.Restore, null) },
                        onClick = { menu = false; confirm = "restore" },
                    )
                    if (onDropBackup != null) DropdownMenuItem(
                        text = { Text("Keep squeezed, delete original") },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                        onClick = { menu = false; confirm = "drop" },
                    )
                }
            }
        }
        Text(
            "Original saved in " + FileActions.BACKUP_LABEL,
            color = Color.White.copy(alpha = 0.45f),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(start = 48.dp),
        )
        Spacer(Modifier.height(12.dp))
        SizeStrip(p)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            key(p.before, p.after) {
                when (p.category) {
                    Category.PHOTOS -> PhotoCompare(p)
                    Category.VIDEOS -> VideoCompare(p)
                    Category.PDFS -> if (p.after.endsWith(".zip", true)) LosslessCompare(p) else PdfCompare(p)
                    Category.DOCS, Category.OTHER -> LosslessCompare(p)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { onIndex(index - 1) }, enabled = index > 0,
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp),
            ) { Text("Previous", color = Color.White) }
            OutlinedButton(
                onClick = { onIndex(index + 1) }, enabled = index < pairs.size - 1,
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp),
            ) { Text("Next", color = Color.White) }
        }
    }
}

@Composable
private fun SizeStrip(p: ComparePair) {
    val before = if (p.beforeSize > 0) p.beforeSize else File(p.before).length()
    val after = if (p.afterSize > 0) p.afterSize else File(p.after).length()
    val pct = if (before > 0) ((before - after) * 100 / before).toInt() else 0
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Before", color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp)
            Text(formatSize(before), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.4f))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("After", color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp)
            Text(formatSize(after), color = Palette.Green, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        Box(
            Modifier
                .clip(CircleShape)
                .background(Palette.Green.copy(alpha = 0.18f))
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) { Text("−$pct%", color = Palette.Green, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text, color = Color.White.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
    )
}

// =================================================================== photos

@Composable
private fun PhotoCompare(p: ComparePair) {
    Column(Modifier.fillMaxSize()) {
        CompareSlider(p.before, p.after, Modifier.weight(1f).fillMaxWidth())
        Hint("Drag the handle to compare · double-tap to zoom")
    }
}

// =================================================================== videos

private data class VideoInfo(val durationMs: Long, val width: Int, val height: Int, val bitrate: Long, val codec: String)

private fun videoInfo(path: String): VideoInfo {
    val r = MediaMetadataRetriever()
    return try {
        r.setDataSource(path)
        val codec = try {
            val ex = MediaExtractor()
            ex.setDataSource(path)
            val m = (0 until ex.trackCount).mapNotNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
                .firstOrNull { it.startsWith("video/") }
            ex.release()
            when (m) {
                MediaFormat.MIMETYPE_VIDEO_HEVC -> "HEVC"
                MediaFormat.MIMETYPE_VIDEO_AVC -> "H.264"
                MediaFormat.MIMETYPE_VIDEO_AV1 -> "AV1"
                MediaFormat.MIMETYPE_VIDEO_VP9 -> "VP9"
                else -> m?.removePrefix("video/")?.uppercase() ?: "?"
            }
        } catch (_: Exception) { "?" }
        val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        VideoInfo(
            durationMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0,
            width = if (rot == 90 || rot == 270) h else w,
            height = if (rot == 90 || rot == 270) w else h,
            bitrate = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0,
            codec = codec,
        )
    } catch (_: Exception) {
        VideoInfo(0, 0, 0, 0, "?")
    } finally {
        r.release()
    }
}

private fun frameAt(path: String, ms: Long): Bitmap? {
    val r = MediaMetadataRetriever()
    return try {
        r.setDataSource(path)
        r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 1600, 1600)
    } catch (_: Exception) {
        null
    } finally {
        r.release()
    }
}

private fun mbps(b: Long) = if (b <= 0) "?" else String.format("%.1f Mbps", b / 1_000_000.0)

@Composable
private fun VideoCompare(p: ComparePair) {
    val infos by produceState<Pair<VideoInfo, VideoInfo>?>(null, p.before) {
        value = withContext(Dispatchers.IO) { videoInfo(p.before) to videoInfo(p.after) }
    }
    var pos by remember { mutableFloatStateOf(0.3f) }
    var settled by remember { mutableFloatStateOf(0.3f) }
    LaunchedEffect(pos) { delay(180); settled = pos }   // don't decode on every pixel of the drag
    val duration = infos?.first?.durationMs ?: 0L
    val frames by produceState<Pair<Bitmap?, Bitmap?>?>(null, settled, duration) {
        if (duration > 0) {
            val ms = (duration * settled).toLong()
            value = withContext(Dispatchers.IO) { frameAt(p.before, ms) to frameAt(p.after, ms) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BitmapCompare(frames?.first, frames?.second, Modifier.weight(1f).fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Slider(
            value = pos, onValueChange = { pos = it },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Palette.Violet),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(timeLabel((duration * pos).toLong()), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text(timeLabel(duration), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
        }
        infos?.let { (a, b) ->
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SpecCard("Original", "${a.width}×${a.height}", "${a.codec} · ${mbps(a.bitrate)}", Modifier.weight(1f))
                SpecCard("Squeezed", "${b.width}×${b.height}", "${b.codec} · ${mbps(b.bitrate)}", Modifier.weight(1f))
            }
        }
        Hint("Scrub the timeline to compare any moment, frame for frame")
    }
}

private fun timeLabel(ms: Long): String {
    val s = ms / 1000
    return String.format("%d:%02d", s / 60, s % 60)
}

@Composable
private fun SpecCard(title: String, line1: String, line2: String, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(12.dp)
    ) {
        Text(title, color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
        Text(line1, color = Color.White, fontWeight = FontWeight.SemiBold)
        Text(line2, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
    }
}

// =================================================================== PDFs

private fun pdfPageCount(path: String): Int = try {
    ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { it.pageCount }
    }
} catch (_: Exception) {
    0
}

private fun renderPage(path: String, index: Int, width: Int = 1400): Bitmap? = try {
    ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { r ->
            if (index >= r.pageCount) return@use null
            r.openPage(index).use { page ->
                val h = (width.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            }
        }
    }
} catch (_: Exception) {
    null
}

@Composable
private fun PdfCompare(p: ComparePair) {
    val pages by produceState(0, p.before) { value = withContext(Dispatchers.IO) { pdfPageCount(p.before) } }
    var page by remember { mutableIntStateOf(0) }
    val bitmaps by produceState<Pair<Bitmap?, Bitmap?>?>(null, page) {
        value = null
        value = withContext(Dispatchers.IO) { renderPage(p.before, page) to renderPage(p.after, page) }
    }
    Column(Modifier.fillMaxSize()) {
        BitmapCompare(
            bitmaps?.first, bitmaps?.second, Modifier.weight(1f).fillMaxWidth(),
            background = Color(0xFF2A2F3A),
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            IconButton(onClick = { if (page > 0) page-- }, enabled = page > 0) {
                Icon(Icons.Rounded.ChevronLeft, "Previous page", tint = Color.White)
            }
            Text(if (pages > 0) "Page ${page + 1} of $pages" else "Loading…", color = Color.White)
            IconButton(onClick = { if (page < pages - 1) page++ }, enabled = page < pages - 1) {
                Icon(Icons.Rounded.ChevronRight, "Next page", tint = Color.White)
            }
        }
        Hint("Drag the handle across text and images · double-tap to zoom in on small print")
    }
}

// =================================================================== lossless types

private data class Verify(val ok: Boolean, val parts: Int, val detail: String)

private fun crcOf(f: File): Pair<Long, Long> {
    val crc = CRC32()
    var n = 0L
    FileInputStream(f).use { inp ->
        val buf = ByteArray(64 * 1024)
        while (true) {
            val r = inp.read(buf)
            if (r < 0) break
            crc.update(buf, 0, r)
            n += r
        }
    }
    return crc.value to n
}

private fun zipCrcs(f: File): Map<String, Pair<Long, Long>> = ZipFile(f).use { z ->
    z.entries().asSequence().filter { !it.isDirectory }.associate { it.name to (it.crc to it.size) }
}

private fun verifyLossless(p: ComparePair): Verify = try {
    val before = File(p.before)
    val after = File(p.after)
    if (after.name.endsWith(".zip", true) && !before.name.endsWith(".zip", true)) {
        // single file zipped losslessly
        val (crc, size) = crcOf(before)
        val inside = zipCrcs(after).values.firstOrNull()
        val ok = inside != null && inside.first == crc && inside.second == size
        Verify(ok, 1, if (ok) "Unzipping gives back the exact original file." else "Contents differ from the original.")
    } else {
        // Office file: compare every part inside the package
        val a = zipCrcs(before)
        val b = zipCrcs(after)
        val ok = a == b
        Verify(ok, a.size, if (ok) "All ${a.size} parts are byte-for-byte identical – only the packing is tighter." else "Some parts differ.")
    }
} catch (e: Exception) {
    Verify(false, 0, "Could not verify: ${e.javaClass.simpleName}")
}

@Composable
private fun LosslessCompare(p: ComparePair) {
    val v by produceState<Verify?>(null, p.before) { value = withContext(Dispatchers.IO) { verifyLossless(p) } }
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val result = v
        if (result == null) {
            CircularProgressIndicator(color = Palette.Violet)
            Spacer(Modifier.height(14.dp))
            Text("Checking every byte…", color = Color.White.copy(alpha = 0.7f))
        } else {
            Box(
                Modifier
                    .size(110.dp)
                    .clip(CircleShape)
                    .background((if (result.ok) Palette.Green else Palette.Red).copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (result.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, null,
                    tint = if (result.ok) Palette.Green else Palette.Red, modifier = Modifier.size(64.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                if (result.ok) "Zero quality loss" else "Check this file",
                color = Color.White, style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                result.detail, color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(18.dp))
            Text(
                "Verified with CRC-32 checksums of the original and the squeezed file.",
                color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp, textAlign = TextAlign.Center,
            )
        }
    }
}

// =================================================================== review list

// =================================================================== review list: search, filter, sort

enum class ReviewSort(val label: String) {
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    MOST_SAVED("Most space saved"),
    LEAST_SAVED("Least space saved"),
    BEST_PERCENT("Biggest % reduction"),
    LEAST_PERCENT("Smallest % reduction"),
    LARGEST_BEFORE("Largest original"),
    SMALLEST_BEFORE("Smallest original"),
    LARGEST_AFTER("Largest now"),
    SMALLEST_AFTER("Smallest now"),
    NAME_AZ("Name A → Z"),
    NAME_ZA("Name Z → A"),
    TYPE("File type"),
    FOLDER("Folder"),
}

enum class DateRange(val label: String, val days: Int) {
    ANY("Any time", 0), TODAY("Today", 1), WEEK("Last 7 days", 7), MONTH("Last 30 days", 30), YEAR("Last year", 365),
}

enum class MinSaved(val label: String, val bytes: Long) {
    ANY("Any", 0), KB500("500 KB+", 500L * 1024), MB1("1 MB+", 1L shl 20), MB10("10 MB+", 10L shl 20), MB100("100 MB+", 100L shl 20),
}

enum class MinSize(val label: String, val bytes: Long) {
    ANY("Any", 0), MB1("1 MB+", 1L shl 20), MB10("10 MB+", 10L shl 20), MB100("100 MB+", 100L shl 20), GB1("1 GB+", 1L shl 30),
}

fun formatOf(p: ComparePair): String = p.name.substringAfterLast('.', "").uppercase().ifEmpty { "—" }
fun folderOf(p: ComparePair): String = File(p.after).parentFile?.name ?: ""
fun percentOf(p: ComparePair): Int = if (p.beforeSize > 0) ((p.saved * 100) / p.beforeSize).toInt() else 0

/** Search + filter + sort state for the compare list. Lives above the list so it is kept while a file is open. */
class ReviewFilter {
    var query by mutableStateOf("")
    var type by mutableStateOf<Category?>(null)
    var format by mutableStateOf<String?>(null)
    var date by mutableStateOf(DateRange.ANY)
    var minSaved by mutableStateOf(MinSaved.ANY)
    var minSize by mutableStateOf(MinSize.ANY)
    var sort by mutableStateOf(ReviewSort.NEWEST)

    val extraCount: Int
        get() = listOf(date != DateRange.ANY, minSaved != MinSaved.ANY, minSize != MinSize.ANY).count { it }
    val active: Boolean
        get() = query.isNotBlank() || type != null || format != null || extraCount > 0

    fun clear() {
        query = ""; type = null; format = null; date = DateRange.ANY; minSaved = MinSaved.ANY; minSize = MinSize.ANY
    }

    /** Everything except the type and format filters – used for the chip counts. */
    fun base(all: List<ComparePair>): List<ComparePair> {
        val q = query.trim().lowercase().removePrefix(".")
        val cutoff = when (date) {
            DateRange.ANY -> 0L
            DateRange.TODAY -> Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            else -> System.currentTimeMillis() - date.days * 86_400_000L
        }
        return all.filter { p ->
            (cutoff == 0L || p.modified >= cutoff) &&
                p.saved >= minSaved.bytes &&
                p.beforeSize >= minSize.bytes &&
                (q.isEmpty() || p.name.lowercase().contains(q) || p.after.lowercase().contains(q) ||
                    formatOf(p).lowercase() == q || p.category.title.lowercase().contains(q))
        }
    }

    fun apply(all: List<ComparePair>): List<ComparePair> {
        val list = base(all).filter { (type == null || it.category == type) && (format == null || formatOf(it) == format) }
        return when (sort) {
            ReviewSort.NEWEST -> list.sortedByDescending { it.modified }
            ReviewSort.OLDEST -> list.sortedBy { it.modified }
            ReviewSort.MOST_SAVED -> list.sortedByDescending { it.saved }
            ReviewSort.LEAST_SAVED -> list.sortedBy { it.saved }
            ReviewSort.BEST_PERCENT -> list.sortedByDescending { percentOf(it) }
            ReviewSort.LEAST_PERCENT -> list.sortedBy { percentOf(it) }
            ReviewSort.LARGEST_BEFORE -> list.sortedByDescending { it.beforeSize }
            ReviewSort.SMALLEST_BEFORE -> list.sortedBy { it.beforeSize }
            ReviewSort.LARGEST_AFTER -> list.sortedByDescending { it.afterSize }
            ReviewSort.SMALLEST_AFTER -> list.sortedBy { it.afterSize }
            ReviewSort.NAME_AZ -> list.sortedBy { it.name.lowercase() }
            ReviewSort.NAME_ZA -> list.sortedByDescending { it.name.lowercase() }
            ReviewSort.TYPE -> list.sortedWith(compareBy<ComparePair> { it.category.ordinal }.thenBy { formatOf(it) }.thenByDescending { it.saved })
            ReviewSort.FOLDER -> list.sortedWith(compareBy<ComparePair> { folderOf(it).lowercase() }.thenBy { it.name.lowercase() })
        }
    }
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = Palette.Violet.copy(alpha = 0.25f),
    selectedLabelColor = Palette.Text,
    labelColor = Palette.Muted,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    all: List<ComparePair>,
    shown: List<ComparePair>,
    f: ReviewFilter,
    loading: Boolean,
    onOpen: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    var sortOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    val base = f.base(all)
    val typeCounts = base.groupingBy { it.category }.eachCount()
    val formats = base.filter { f.type == null || it.category == f.type }.groupingBy { formatOf(it) }.eachCount()
        .entries.sortedByDescending { it.value }
    val dateFmt = remember { SimpleDateFormat("d MMM", Locale.getDefault()) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Palette.Text) }
            Column(Modifier.weight(1f)) {
                Text("Compare results", style = MaterialTheme.typography.titleLarge)
                Text(
                    when {
                        loading -> "Finding your files…"
                        f.active -> "${shown.size} of ${all.size} files · ${formatSize(shown.sumOf { it.saved })} saved"
                        else -> "${all.size} files · ${formatSize(all.sumOf { it.saved })} saved · originals in backup"
                    },
                    color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
                )
            }
            val ctx = LocalContext.current
            IconButton(onClick = { FileActions.openBackupFolder(ctx) }) {
                Icon(Icons.Rounded.FolderOpen, "Open backup folder", tint = Palette.Violet)
            }
        }

        if (!loading && all.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Nothing to compare yet.\nKeep backups on and squeeze some files.",
                    color = Palette.Muted, textAlign = TextAlign.Center,
                )
            }
            return@Column
        }

        // ---- search
        OutlinedTextField(
            value = f.query,
            onValueChange = { f.query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            placeholder = { Text("Search name, folder or type (e.g. pdf, WhatsApp)", color = Palette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Palette.Muted) },
            trailingIcon = {
                if (f.query.isNotEmpty()) IconButton(onClick = { f.query = "" }) { Icon(Icons.Rounded.Close, "Clear search", tint = Palette.Muted) }
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Palette.Violet,
                unfocusedBorderColor = Palette.Stroke,
                focusedContainerColor = Palette.Surface,
                unfocusedContainerColor = Palette.Surface,
                cursorColor = Palette.Violet,
            ),
        )
        Spacer(Modifier.height(10.dp))

        // ---- file types
        ChipRow {
            FilterChip(
                selected = f.type == null,
                onClick = { f.type = null; f.format = null },
                label = { Text("All ${base.size}") },
                colors = chipColors(),
            )
            Category.entries.forEach { c ->
                val n = typeCounts[c] ?: 0
                if (n > 0 || f.type == c) FilterChip(
                    selected = f.type == c,
                    onClick = { f.type = if (f.type == c) null else c; f.format = null },
                    label = { Text("${c.title} $n") },
                    leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(Palette.accent(c).first())) },
                    colors = chipColors(),
                )
            }
        }

        // ---- formats (JPG, PNG, MP4 …)
        if (formats.size > 1 || f.format != null) {
            ChipRow {
                FilterChip(selected = f.format == null, onClick = { f.format = null }, label = { Text("All formats") }, colors = chipColors())
                formats.forEach { (fmt, n) ->
                    FilterChip(
                        selected = f.format == fmt,
                        onClick = { f.format = if (f.format == fmt) null else fmt },
                        label = { Text("$fmt $n") },
                        colors = chipColors(),
                    )
                }
            }
        }

        // ---- sort + more filters
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                TextButton(onClick = { sortOpen = true }) {
                    Icon(Icons.Rounded.SwapVert, null, tint = Palette.Violet)
                    Spacer(Modifier.width(6.dp))
                    Text(f.sort.label, color = Palette.Text)
                }
                DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                    ReviewSort.entries.forEach { s ->
                        DropdownMenuItem(
                            text = { Text(s.label) },
                            onClick = { f.sort = s; sortOpen = false },
                            trailingIcon = { if (f.sort == s) Icon(Icons.Rounded.Check, null, tint = Palette.Violet) },
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (f.active) TextButton(onClick = { f.clear() }) { Text("Clear all", color = Palette.Pink) }
            TextButton(onClick = { moreOpen = !moreOpen }) {
                Icon(Icons.Rounded.Tune, null, tint = if (f.extraCount > 0) Palette.Violet else Palette.Muted)
                Spacer(Modifier.width(6.dp))
                Text(if (f.extraCount > 0) "Filters · ${f.extraCount}" else "Filters", color = Palette.Text)
            }
        }

        AnimatedVisibility(visible = moreOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterLabel("Squeezed")
                ChipRow {
                    DateRange.entries.forEach { d ->
                        FilterChip(selected = f.date == d, onClick = { f.date = d }, label = { Text(d.label) }, colors = chipColors())
                    }
                }
                FilterLabel("Space saved")
                ChipRow {
                    MinSaved.entries.forEach { m ->
                        FilterChip(selected = f.minSaved == m, onClick = { f.minSaved = m }, label = { Text(m.label) }, colors = chipColors())
                    }
                }
                FilterLabel("Original size")
                ChipRow {
                    MinSize.entries.forEach { m ->
                        FilterChip(selected = f.minSize == m, onClick = { f.minSize = m }, label = { Text(m.label) }, colors = chipColors())
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }

        if (!loading && shown.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No files match", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text("Try another word or fewer filters.", color = Palette.Muted)
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = { f.clear() }) { Text("Clear filters") }
                }
            }
            return@Column
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(shown, key = { _, p -> p.after + p.before }) { i, p ->
                GlassCard(Modifier.fillMaxWidth(), onClick = { keyboard?.hide(); onOpen(i) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (p.category == Category.PHOTOS) {
                            val bmp = rememberFileBitmap(p.after, 200)
                            Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))) {
                                if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else Shimmer(Modifier.fillMaxSize())
                            }
                        } else {
                            CategoryBadge(p.category, 52.dp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${formatSize(p.beforeSize)} → ${formatSize(p.afterSize)}",
                                color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                listOf(formatOf(p), folderOf(p), if (p.modified > 0) dateFmt.format(Date(p.modified)) else "")
                                    .filter { it.isNotEmpty() }.joinToString(" · "),
                                color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Pill("−" + formatSize(p.saved))
                            Spacer(Modifier.height(4.dp))
                            Text("${percentOf(p)}% smaller", color = Palette.Green, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterLabel(text: String) {
    Text(
        text.uppercase(),
        color = Palette.Muted,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 20.dp, top = 4.dp),
    )
}
