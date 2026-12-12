package com.charan.squeeze.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charan.squeeze.Category
import com.charan.squeeze.MainViewModel
import com.charan.squeeze.MediaFile
import com.charan.squeeze.Quality
import com.charan.squeeze.Screen
import com.charan.squeeze.SortBy
import com.charan.squeeze.UiState
import com.charan.squeeze.formatDuration
import com.charan.squeeze.formatSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.charan.squeeze.ComparePair
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun App(vm: MainViewModel, state: UiState) {
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let { snack.showSnackbar(it); vm.consumeMessage() }
    }
    BackHandler(enabled = state.screen is Screen.Browse || state.screen == Screen.Done || state.screen == Screen.Review || state.screen == Screen.Dupes) { vm.back() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.Bg)
    ) {
        if (!state.onboarded) {
            OnboardingScreen { vm.finishOnboarding() }
        } else if (!state.hasAccess) {
            PermissionScreen()
        } else {
            AnimatedContent(
                targetState = state.screen,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "screen",
            ) { screen ->
                when (screen) {
                    Screen.Home -> HomeScreen(vm, state)
                    is Screen.Browse -> BrowseScreen(vm, state, screen.category)
                    Screen.Running -> RunningScreen(vm, state)
                    Screen.Done -> DoneScreen(vm, state)
                    Screen.Dupes -> DupesScreen(vm, state)
                    Screen.Review -> {
                        // Search, type filters and sort survive opening and closing a compare.
                        val filter = remember { ReviewFilter() }
                        val shown = filter.apply(state.comparePairs)
                        val idx = state.compareIndex
                        if (idx != null && idx in shown.indices) {
                            CompareScreen(shown, idx, onIndex = { vm.openCompare(it) }, onClose = { vm.openCompare(null) }, onRestore = vm::restore, onDropBackup = vm::dropBackup)
                        } else {
                            ReviewScreen(state.comparePairs, shown, filter, state.reviewLoading, onOpen = { vm.openCompare(it) }, onBack = { vm.back() })
                        }
                    }
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp))
    }
}

// =================================================================== permission

@Composable
private fun PermissionScreen() {
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(rememberHeroBrush()),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Shield, null, tint = Color.White, modifier = Modifier.size(60.dp)) }
        Spacer(Modifier.height(28.dp))
        Text("Let Squeeze reach your files", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(
            "Squeeze replaces each file with a smaller copy in the same place. Everything stays on your phone – nothing is uploaded.",
            color = Palette.Muted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        GradientButton("Allow file access", Modifier.fillMaxWidth(), icon = Icons.Rounded.Lock) {
            try {
                context.startActivity(
                    Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
                )
            } catch (_: Exception) {
                context.startActivity(Intent(AndroidSettings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }
}

// =================================================================== home

@Composable
private fun HomeScreen(vm: MainViewModel, state: UiState) {
    var showSettings by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.onPicked(it) }
    val total = state.files.values.sumOf { list -> list.sumOf { it.saving(state.settings.quality, state.settings.heic) } }
    val count = state.files.values.sumOf { list -> list.count { it.saving(state.settings.quality, state.settings.heic) > 0 } }
    val heroValue by animateFloatAsState(total.toFloat(), tween(900), label = "hero")

    Scaffold(
        containerColor = Palette.Bg,
        bottomBar = {
            SelectionBar(state.selected.size, state.selectedBytes, state.selectedSaving, vm::clearSelection, vm::start)
        },
    ) { pad ->
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = pad.calculateTopPadding() + 8.dp, bottom = pad.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Squeeze", style = MaterialTheme.typography.headlineLarge)
                        Text("Smaller files. Same quality.", color = Palette.Muted)
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Rounded.Tune, "Settings", tint = Palette.Text)
                    }
                }
            }

            // ---------------- hero
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(rememberHeroBrush())
                        .padding(24.dp)
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("You could free up", color = Color.White.copy(alpha = 0.85f))
                        }
                        Spacer(Modifier.height(6.dp))
                        if (state.scanning && !state.scanned) {
                            Text("Scanning…", color = Color.White, style = MaterialTheme.typography.displayMedium)
                            Spacer(Modifier.height(12.dp))
                            LinearProgressIndicator(Modifier.fillMaxWidth().clip(CircleShape), color = Color.White, trackColor = Color.White.copy(alpha = 0.25f))
                        } else {
                            Text("≈ " + formatSize(heroValue.toLong()), color = Color.White, style = MaterialTheme.typography.displayMedium)
                            Text("across $count files that can shrink", color = Color.White.copy(alpha = 0.8f))
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Every photo tuned & quality-checked · 100% on your phone",
                                color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .bounceClick(enabled = count > 0) { vm.selectEverything() }
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White)
                                    .padding(horizontal = 18.dp, vertical = 12.dp)
                            ) { Text("Select everything", color = Palette.Violet, fontWeight = FontWeight.Bold) }
                            Box(
                                Modifier
                                    .bounceClick { vm.scan() }
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White.copy(alpha = 0.18f))
                                    .padding(12.dp)
                            ) {
                                if (state.scanning) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                                else Icon(Icons.Rounded.Refresh, "Rescan", tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }

            item {
                Appear(1) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Squeeze level", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 4.dp))
                        Box(Modifier.padding(horizontal = 0.dp)) {
                            QualityChips(state.settings.quality) { vm.updateSettings(state.settings.copy(quality = it)) }
                        }
                        Text(
                            state.settings.quality.description,
                            color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }

            item { Appear(1) { StorageBar(state.storageTotal, state.storageFree, total) } }

            // ---------------- categories
            item { Appear(2) { SectionTitle("Choose what to shrink") } }
            val cats = listOf(Category.PHOTOS, Category.VIDEOS, Category.PDFS, Category.DOCS)
            items(cats.chunked(2).withIndex().toList()) { (ri, row) ->
                Appear(3 + ri) { Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { c ->
                        val list = state.files[c].orEmpty()
                        val sel = list.count { it.path in state.selected }
                        CategoryTile(
                            c, list.size, list.sumOf { it.size }, sel, state.scanning && !state.scanned,
                            Modifier.weight(1f),
                        ) { vm.open(Screen.Browse(c)) }
                    }
                } }
            }

            // ---------------- pick specific files
            item { Appear(5) {
                GlassCard(Modifier.fillMaxWidth(), onClick = { picker.launch(arrayOf("*/*")) }) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        CategoryBadge(null)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Pick specific files", style = MaterialTheme.typography.titleMedium)
                            Text("Any photo, video, PDF or file – from any folder", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Rounded.FolderOpen, null, tint = Palette.Cyan)
                    }
                }
            } }

            // ---------------- duplicates
            item {
                Appear(5) {
                    GlassCard(Modifier.fillMaxWidth(), onClick = { vm.openDuplicates() }) {
                        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.FilterNone, null, tint = Palette.Pink, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Duplicates & look-alikes", style = MaterialTheme.typography.titleMedium)
                                Text("Find copies, burst shots and re-saved forwards. Keep the best one.", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = Palette.Muted)
                        }
                    }
                }
            }

            // ---------------- backups
            if (state.backupBytes > 0) item {
                GlassCard(Modifier.fillMaxWidth()) { Column {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CleaningServices, null, tint = Palette.Amber, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${formatSize(state.backupBytes)} in backups", style = MaterialTheme.typography.titleMedium)
                            Text("Originals kept for safety in ${FileActions.BACKUP_LABEL}. Clear them to actually free the space.", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                        val ctx = LocalContext.current
                        TextButton(onClick = { FileActions.openBackupFolder(ctx) }) {
                            Icon(Icons.Rounded.FolderOpen, null, tint = Palette.Cyan, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open folder", color = Palette.Cyan)
                        }
                        TextButton(onClick = { vm.openReview() }) { Text("View files", color = Palette.Violet) }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { confirmDelete = true }) { Text("Free it", color = Palette.Amber) }
                    }
                } }
            }
            if (state.backupBytes > 0) item {
                GlassCard(Modifier.fillMaxWidth(), onClick = { vm.openReview() }) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Visibility, null, tint = Palette.Cyan, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Compare before & after", style = MaterialTheme.typography.titleMedium)
                            Text("See every squeezed photo, video, PDF and document side by side", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = Palette.Muted)
                    }
                }
            }

            item { Appear(6) { SpeedTip(state.settings.fast) { vm.updateSettings(state.settings.copy(fast = !state.settings.fast)) } } }
        }
    }

    if (showSettings) SettingsSheet(vm, state) { showSettings = false }
    if (confirmDelete) ConfirmDeleteDialog(state.backupBytes, onDismiss = { confirmDelete = false }) {
        confirmDelete = false
        vm.deleteBackups()
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun CategoryTile(
    c: Category, count: Int, bytes: Long, selected: Int, loading: Boolean,
    modifier: Modifier, onClick: () -> Unit,
) {
    GlassCard(modifier, onClick = onClick) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryBadge(c)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Rounded.ChevronRight, null, tint = Palette.Muted)
            }
            Spacer(Modifier.height(14.dp))
            Text(c.title, style = MaterialTheme.typography.titleMedium)
            Text(c.subtitle, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            if (loading) {
                Shimmer(Modifier.fillMaxWidth(0.7f).height(16.dp).clip(CircleShape))
            } else {
                Text("$count · ${formatSize(bytes)}", fontWeight = FontWeight.SemiBold)
            }
            if (selected > 0) {
                Spacer(Modifier.height(8.dp))
                Pill("$selected selected")
            }
        }
    }
}

@Composable
private fun SpeedTip(fast: Boolean, onToggle: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Bolt, null, tint = Palette.Amber, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Turbo mode", style = MaterialTheme.typography.titleMedium)
                Text(
                    "2–3× faster: 4K videos → 1080p, huge photos → 12 MP, quicker encoder settings.",
                    color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(
                checked = fast, onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(checkedTrackColor = Palette.Violet),
            )
        }
    }
}

// =================================================================== browse

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrowseScreen(vm: MainViewModel, state: UiState, category: Category?) {
    val raw = if (category == null) state.picked else state.files[category].orEmpty()
    val list = when (state.sort) {
        SortBy.LARGEST -> raw.sortedByDescending { it.size }
        SortBy.NEWEST -> raw.sortedByDescending { it.modified }
        SortBy.OLDEST -> raw.sortedBy { it.modified }
    }
    val paths = list.map { it.path }
    val allOn = paths.isNotEmpty() && paths.all { it in state.selected }
    val visual = category == Category.PHOTOS || category == Category.VIDEOS

    Scaffold(
        containerColor = Palette.Bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.Bg),
                navigationIcon = {
                    IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                },
                title = {
                    Column {
                        Text(category?.title ?: "Picked files", style = MaterialTheme.typography.titleLarge)
                        Text("${list.size} files · ${formatSize(list.sumOf { it.size })}", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                },
                actions = {
                    TextButton(onClick = { vm.setSelected(paths, !allOn) }) {
                        Text(if (allOn) "Clear" else "Select all", color = Palette.Cyan)
                    }
                },
            )
        },
        bottomBar = { SelectionBar(state.selected.size, state.selectedBytes, state.selectedSaving, vm::clearSelection, vm::start) },
    ) { pad ->
        Column(Modifier.padding(top = pad.calculateTopPadding())) {
            QualityChips(state.settings.quality) { vm.updateSettings(state.settings.copy(quality = it)) }
            Text(
                "${state.settings.quality.tagline} · ${state.settings.quality.description}",
                color = Palette.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(SortBy.entries.toList()) { s ->
                    FilterChip(
                        selected = state.sort == s,
                        onClick = { vm.setSort(s) },
                        label = { Text(s.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Palette.Violet.copy(alpha = 0.25f),
                            selectedLabelColor = Palette.Text,
                        ),
                    )
                }
            }
            if (list.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Nothing here to shrink 🎉", color = Palette.Muted)
                }
            } else if (visual) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = pad.calculateBottomPadding() + 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text("Tap to select. Biggest files save the most.", color = Palette.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(4.dp))
                    }
                    items(list, key = { it.path }) { f -> GridCell(f, f.path in state.selected, state.settings.quality, state.settings.heic) { vm.toggle(f.path) } }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = pad.calculateBottomPadding() + 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(list, key = { it.path }) { f -> FileRow(f, f.path in state.selected, state.settings.quality, state.settings.heic) { vm.toggle(f.path) } }
                }
            }
        }
    }
}

@Composable
private fun GridCell(f: MediaFile, selected: Boolean, level: Quality, heic: Boolean, onClick: () -> Unit) {
    val est = f.saving(level, heic)
    val scale by animateFloatAsState(if (selected) 0.9f else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "s")
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(14.dp))
            .bounceClick(onClick = onClick)
            .background(Palette.Surface)
    ) {
        Thumb(
            f,
            Modifier
                .fillMaxSize()
                .scale(scale)
                .clip(RoundedCornerShape(12.dp))
        )
        if (selected) Box(Modifier.fillMaxSize().border(BorderStroke(3.dp, Palette.Primary), RoundedCornerShape(14.dp)))
        if (f.isVideo) Icon(
            Icons.Rounded.PlayCircle, null, tint = Color.White,
            modifier = Modifier.align(Alignment.Center).size(30.dp),
        )
        Icon(
            if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
            tint = if (selected) Palette.Cyan else Color.White.copy(alpha = 0.85f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(if (selected) Color.White else Color.Black.copy(alpha = 0.25f)),
        )
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                if (est == 0L) "${formatSize(f.size)} · optimised" else "${formatSize(f.size)} · −${formatSize(est)}",
                color = if (est == 0L) Color.White.copy(alpha = 0.7f) else Color(0xFF7CF5C4),
                fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            )
        }
    }
}

private val dateFmt = SimpleDateFormat("d MMM yyyy", Locale.getDefault())

@Composable
private fun FileRow(f: MediaFile, selected: Boolean, level: Quality, heic: Boolean, onClick: () -> Unit) {
    val est = f.saving(level, heic)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) Palette.Violet.copy(alpha = 0.14f) else Palette.Surface)
            .border(1.dp, if (selected) Palette.Violet else Palette.Stroke, RoundedCornerShape(18.dp))
            .bounceClick(onClick = onClick)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryBadge(f.category, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${formatSize(f.size)} · ${dateFmt.format(Date(f.modified))} · ${f.path.substringBeforeLast('/').substringAfterLast('/')}",
                    color = Palette.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (est == 0L) "Already optimised – try Balanced or Max for more" else "Saves about ${formatSize(est)}",
                    color = if (est == 0L) Palette.Muted else Palette.Green,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                tint = if (selected) Palette.Cyan else Palette.Muted,
            )
        }
    }
}

// =================================================================== running

@Composable
private fun RunningScreen(vm: MainViewModel, state: UiState) {
    val p = state.progress ?: return
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val savedAnim by animateFloatAsState(p.saved.toFloat(), tween(500), label = "saved")
    val frac = if (p.total == 0) 0f else p.done.toFloat() / p.total

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Text(if (p.stopping) "Stopping…" else "Squeezing", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(24.dp))
        Ring(frac, Modifier.size(230.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${(frac * 100).toInt()}%", style = MaterialTheme.typography.displayMedium)
                Text("${p.done} of ${p.total}", color = Palette.Muted)
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("saved so far", color = Palette.Muted)
        Text(formatSize(savedAnim.toLong()), color = Palette.Green, style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            if (p.current.isEmpty()) " " else "Working on: " + p.current.joinToString(", "),
            color = Palette.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(p.lines) { l ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Palette.Surface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(l.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(8.dp))
                    if (l.saved > 0) Text("−" + formatSize(l.saved), color = Palette.Green, style = MaterialTheme.typography.labelMedium)
                    else Text(l.note.ifEmpty { "skipped" }, color = Palette.Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        OutlinedButton(
            onClick = { vm.stopRun() }, enabled = !p.stopping,
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            shape = RoundedCornerShape(18.dp),
        ) { Text("Stop") }
    }
}

// =================================================================== done

@Composable
private fun DoneScreen(vm: MainViewModel, state: UiState) {
    val r = state.result ?: return
    var confirmDelete by remember { mutableStateOf(false) }
    var appeared by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        appeared = true
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    val pop by animateFloatAsState(if (appeared) 1f else 0.3f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow), label = "pop")
    val savedAnim by animateFloatAsState(if (appeared) r.saved.toFloat() else 0f, tween(1400), label = "saved")
    val pct = if (r.beforeBytes > 0) (100 * r.saved / r.beforeBytes).toInt() else 0

    val idx = state.compareIndex
    if (idx != null && idx in state.comparePairs.indices) {
        CompareScreen(state.comparePairs, idx, onIndex = { vm.openCompare(it) }, onClose = { vm.openCompare(null) }, onRestore = vm::restore, onDropBackup = vm::dropBackup)
        return
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            item { Spacer(Modifier.height(24.dp)) }
            item {
                Box(
                    Modifier
                        .size(120.dp)
                        .scale(pop)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Palette.Green, Palette.Cyan))),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.CheckCircle, null, tint = Color.White, modifier = Modifier.size(72.dp)) }
            }
            item { Spacer(Modifier.height(24.dp)) }
            item { Text(if (r.stopped) "Stopped – you saved" else "All done! You saved", color = Palette.Muted) }
            item { Text(formatSize(savedAnim.toLong()), style = MaterialTheme.typography.displayLarge, color = Palette.Text) }
            if (pct > 0) item { Pill("$pct% smaller") }
            item { Spacer(Modifier.height(18.dp)) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Stat("${r.compressed}", "shrunk")
                    Stat("${r.skipped}", "skipped")
                    Stat(formatDuration(r.millis), "time")
                }
            }
            if (r.reasons.isNotEmpty()) {
                item { Spacer(Modifier.height(20.dp)) }
                item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                if (r.compressed == 0) "Why nothing was saved" else "Why ${r.skipped} file${if (r.skipped == 1) "" else "s"} were left as they are",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Spacer(Modifier.height(8.dp))
                            r.reasons.forEach { (why, n) ->
                                Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                                    Text("$n", color = Palette.Amber, fontWeight = FontWeight.Bold, modifier = Modifier.width(36.dp))
                                    Text(why, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            if (r.reasons.any { it.first.startsWith("Already optimised") }) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "These were already saved at low quality (e.g. WhatsApp or downloaded pictures). In Smart mode Squeeze never makes a file look worse. Switch to Balanced or Max saving to shrink these too.",
                                    color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
            if (state.backupBytes > 0) {
                item { Spacer(Modifier.height(16.dp)) }
                item {
                    GradientButton("Compare before & after", Modifier.fillMaxWidth(), icon = Icons.Rounded.Visibility) { vm.openReview() }
                }
            } else if (r.compressed > 0 && r.compare.isEmpty()) {
                item { Spacer(Modifier.height(16.dp)) }
                item {
                    Text(
                        "Compare needs the originals. Turn on “Keep backups” in Settings to compare next time.",
                        color = Palette.Muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (r.compare.isNotEmpty()) {
                item { Spacer(Modifier.height(28.dp)) }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("See the difference", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text("tap to compare", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                item { Spacer(Modifier.height(10.dp)) }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(r.compare.withIndex().toList()) { (i, p) ->
                            Box(
                                Modifier
                                    .size(110.dp)
                                    .bounceClick { vm.openCompare(r.compare, i) }
                                    .clip(RoundedCornerShape(18.dp))
                            ) {
                                if (p.category == Category.PHOTOS) {
                                    val bmp = rememberFileBitmap(p.after, 360)
                                    if (bmp != null) androidx.compose.foundation.Image(
                                        bmp.asImageBitmap(), null, Modifier.fillMaxSize(),
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    ) else Shimmer(Modifier.fillMaxSize())
                                } else {
                                    Box(Modifier.fillMaxSize().background(Palette.Surface2), contentAlignment = Alignment.Center) {
                                        CategoryBadge(p.category, 48.dp)
                                    }
                                }
                                Box(
                                    Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(6.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.Black.copy(alpha = 0.55f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) { Text("−" + formatSize(p.saved), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(28.dp)) }
            if (state.backupBytes > 0) {
                item {
                    Text(
                        "Originals (${formatSize(state.backupBytes)}) are in “Squeeze Backup”. Check a few files, then free the space.",
                        color = Palette.Muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
                    )
                }
                item { Spacer(Modifier.height(14.dp)) }
                item {
                    GradientButton("Free ${formatSize(state.backupBytes)} now", Modifier.fillMaxWidth(), icon = Icons.Rounded.CleaningServices) { confirmDelete = true }
                }
                item { Spacer(Modifier.height(8.dp)) }
                item {
                    val ctx = LocalContext.current
                    TextButton(onClick = { FileActions.openBackupFolder(ctx) }) {
                        Icon(Icons.Rounded.FolderOpen, null, tint = Palette.Cyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open backup folder", color = Palette.Cyan)
                    }
                }
            }
            item { TextButton(onClick = { vm.open(Screen.Home) }) { Text("Back to home", color = Palette.Cyan) } }
        }
        if (!r.stopped && r.saved > 0) Confetti(Modifier.fillMaxSize())
    }
    if (confirmDelete) ConfirmDeleteDialog(state.backupBytes, onDismiss = { confirmDelete = false }) {
        confirmDelete = false
        vm.deleteBackups()
    }
}

// =================================================================== onboarding

private data class Slide(val icon: ImageVector, val colors: List<Color>, val title: String, val body: String)

@Composable
private fun OnboardingScreen(onDone: () -> Unit) {
    val slides = listOf(
        Slide(
            Icons.Rounded.AutoAwesome, listOf(Palette.Violet, Palette.Cyan),
            "Free up gigabytes", "Squeeze shrinks photos, videos and PDFs on your phone – often by half.",
        ),
        Slide(
            Icons.Rounded.Visibility, listOf(Palette.Pink, Palette.Amber),
            "Same quality you love", "Smart encoding keeps every memory looking the same. Compare before and after yourself.",
        ),
        Slide(
            Icons.Rounded.Shield, listOf(Palette.Green, Palette.Cyan),
            "Private by design", "Everything happens on your phone. Nothing is uploaded – ever. Originals stay safe until you say so.",
        ),
    )
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone) { Text("Skip", color = Palette.Muted) }
        }
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            val s = slides[page]
            val t = rememberInfiniteTransition(label = "float")
            val float by t.animateFloat(-10f, 10f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "f")
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(240.dp)
                            .clip(CircleShape)
                            .background(Brush.radialGradient(listOf(s.colors[0].copy(alpha = 0.35f), Color.Transparent)))
                    )
                    Box(
                        Modifier
                            .offset(y = float.dp)
                            .size(140.dp)
                            .clip(RoundedCornerShape(44.dp))
                            .background(Brush.linearGradient(s.colors)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(s.icon, null, tint = Color.White, modifier = Modifier.size(72.dp)) }
                }
                Spacer(Modifier.height(40.dp))
                Text(s.title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(s.body, color = Palette.Muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.Center) {
            repeat(slides.size) { i ->
                val w by animateFloatAsState(if (pager.currentPage == i) 28f else 8f, spring(), label = "dot")
                Box(
                    Modifier
                        .padding(horizontal = 4.dp)
                        .height(8.dp)
                        .width(w.dp)
                        .clip(CircleShape)
                        .background(if (pager.currentPage == i) Palette.Violet else Palette.Stroke)
                )
            }
        }
        val last = pager.currentPage == slides.size - 1
        GradientButton(if (last) "Get started" else "Next", Modifier.fillMaxWidth()) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.Surface)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ConfirmDeleteDialog(bytes: Long, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.Surface2,
        title = { Text("Delete backups?") },
        text = { Text("This permanently deletes the original files (${formatSize(bytes)}). Your compressed files stay.") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Delete", color = Palette.Red) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// =================================================================== settings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheet(vm: MainViewModel, state: UiState, onDismiss: () -> Unit) {
    val s = state.settings
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(), containerColor = Palette.Surface) {
        Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text("Settings", style = MaterialTheme.typography.titleLarge)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("How hard to squeeze", style = MaterialTheme.typography.titleMedium)
                Quality.entries.forEach { q ->
                    QualityOption(q, s.quality == q) { vm.updateSettings(s.copy(quality = q)) }
                }
                Text(
                    "Originals stay in the backup at every level, so you can compare and restore.",
                    color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
                )
            }

            SettingSwitch(
                "Turbo mode",
                "2–3× faster. 4K videos become 1080p, photos above 16 MP become half size, quicker encoder settings.",
                s.fast,
            ) { vm.updateSettings(s.copy(fast = it)) }

            SettingSwitch(
                "Save photos as HEIC",
                "About half the size of JPEG for the same look – also shrinks WhatsApp and downloaded photos. Opens in Gallery, Google Photos and on iPhone; a few old apps may not open it.",
                s.heic,
            ) { vm.updateSettings(s.copy(heic = it)) }

            val notifyAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
            SettingSwitch(
                "Auto-squeeze overnight",
                "Every night while charging, new camera photos, videos and WhatsApp media are squeezed at your chosen level. You get one summary notification.",
                s.auto,
            ) {
                if (it && android.os.Build.VERSION.SDK_INT >= 33) notifyAsk.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                vm.updateSettings(s.copy(auto = it))
            }

            SettingSwitch(
                "Keep backups",
                "Move originals to “Squeeze Backup” until you check the results. Turn off to free space immediately.",
                s.keepBackup,
            ) { vm.updateSettings(s.copy(keepBackup = it)) }
        }
    }
}

private fun qualityColor(q: Quality) = when (q) {
    Quality.STRICT -> Palette.Cyan
    Quality.VISUAL -> Palette.Green
    Quality.BALANCED -> Palette.Amber
    Quality.MAX -> Palette.Pink
}

@Composable
private fun QualityOption(q: Quality, selected: Boolean, onClick: () -> Unit) {
    val c = qualityColor(q)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) c.copy(alpha = 0.14f) else Palette.Surface2)
            .border(1.5.dp, if (selected) c else Palette.Stroke, RoundedCornerShape(18.dp))
            .bounceClick(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(q.title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.width(8.dp))
                Text(q.tagline, color = c, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                if (q == Quality.VISUAL) {
                    Spacer(Modifier.width(6.dp))
                    Text("Recommended", color = Palette.Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(q.description, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Icon(
            if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
            tint = if (selected) c else Palette.Muted,
        )
    }
}

/** Compact level switcher shown above file lists – estimates update live. */
@Composable
fun QualityChips(current: Quality, onPick: (Quality) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(Quality.entries.toList()) { q ->
            val c = qualityColor(q)
            FilterChip(
                selected = current == q,
                onClick = { onPick(q) },
                label = { Text(q.title) },
                leadingIcon = { Box(Modifier.size(9.dp).clip(CircleShape).background(c)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = c.copy(alpha = 0.22f),
                    selectedLabelColor = Palette.Text,
                ),
            )
        }
    }
}

@Composable
private fun SettingSwitch(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = Palette.Violet))
    }
}
