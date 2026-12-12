package com.charan.squeeze.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.charan.squeeze.DupGroup
import com.charan.squeeze.MainViewModel
import com.charan.squeeze.MediaFile
import com.charan.squeeze.UiState
import com.charan.squeeze.formatSize

@Composable
fun DupesScreen(vm: MainViewModel, state: UiState) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                Column {
                    Text("Duplicates & look-alikes", style = MaterialTheme.typography.titleLarge)
                    Text(
                        when {
                            state.dupLoading -> "Comparing your photos…"
                            state.dupGroups.isEmpty() -> "No duplicates found"
                            else -> "${state.dupGroups.size} groups · ${formatSize(state.dupGroups.sumOf { it.extraBytes })} in extra copies"
                        },
                        color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            when {
                state.dupLoading -> Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val (d, t) = state.dupProgress
                    Text(if (t > 0) "$d of $t photos" else "Finding photos…", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { if (t > 0) d.toFloat() / t else 0f },
                        modifier = Modifier.fillMaxWidth().clip(CircleShape),
                        color = Palette.Violet, trackColor = Palette.Surface2,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Everything stays on your phone. Each photo gets a visual fingerprint, so copies are found even if they were re-saved or resized.",
                        color = Palette.Muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
                    )
                }
                state.dupGroups.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Your photos are tidy – no copies found 🎉", color = Palette.Muted)
                }
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Text(
                            "★ marks the best copy (sharpest, largest). Tap a picture to keep or remove it. Removed copies go to Squeeze Backup first, so nothing is lost by mistake.",
                            color = Palette.Muted, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    items(state.dupGroups, key = { g -> g.files.first().path }) { g -> GroupCard(g, state.dupRemove) { vm.toggleDup(it) } }
                }
            }
        }
        if (!state.dupLoading && state.dupRemove.isNotEmpty()) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                GradientButton(
                    "Remove ${state.dupRemove.size} copies · free ${formatSize(state.dupRemoveBytes)}",
                    Modifier.fillMaxWidth(), icon = Icons.Rounded.DeleteOutline,
                ) { vm.removeDuplicates() }
            }
        }
    }
}

@Composable
private fun GroupCard(g: DupGroup, remove: Set<String>, onToggle: (String) -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (g.exact) "${g.files.size} identical copies" else "${g.files.size} look-alikes",
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f),
                )
                Pill("−" + formatSize(g.files.filter { it.path in remove }.sumOf { it.size }))
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(g.files, key = { it.path }) { f -> DupThumb(f, best = f == g.keep, removing = f.path in remove) { onToggle(f.path) } }
            }
        }
    }
}

@Composable
private fun DupThumb(f: MediaFile, best: Boolean, removing: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(104.dp)) {
        Box(
            Modifier
                .size(104.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(2.5.dp, if (removing) Palette.Red else if (best) Palette.Green else Color.Transparent, RoundedCornerShape(14.dp))
                .bounceClick(onClick = onClick)
        ) {
            Thumb(f, Modifier.fillMaxSize())
            if (removing) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            Icon(
                if (removing) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                tint = if (removing) Palette.Red else Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp)
                    .clip(CircleShape).background(if (removing) Color.White else Color.Black.copy(alpha = 0.3f)),
            )
            if (best) Row(
                Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(8.dp))
                    .background(Palette.Green).padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Star, null, tint = Color.White, modifier = Modifier.size(11.dp))
                Spacer(Modifier.width(2.dp))
                Text("Best", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(
            "${formatSize(f.size)}${if (f.width > 0) " · ${f.width}×${f.height}" else ""}",
            color = Palette.Muted, fontSize = 10.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp),
        )
    }
}
