package com.charan.squeeze

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

sealed interface Screen {
    data object Home : Screen
    data class Browse(val category: Category?) : Screen   // null = files picked from the system picker
    data object Running : Screen
    data object Done : Screen
    data object Review : Screen
    data object Dupes : Screen
}

enum class SortBy { LARGEST, NEWEST, OLDEST }

data class UiState(
    val hasAccess: Boolean = false,
    val scanning: Boolean = false,
    val scanned: Boolean = false,
    val files: Map<Category, List<MediaFile>> = emptyMap(),
    val picked: List<MediaFile> = emptyList(),
    val selected: Set<String> = emptySet(),
    val screen: Screen = Screen.Home,
    val sort: SortBy = SortBy.LARGEST,
    val settings: Settings = Settings(),
    val progress: Progress? = null,
    val result: RunResult? = null,
    val backupBytes: Long = 0,
    val message: String? = null,
    val onboarded: Boolean = true,
    val storageTotal: Long = 0,
    val storageFree: Long = 0,
    val compareIndex: Int? = null,
    val comparePairs: List<ComparePair> = emptyList(),
    val reviewLoading: Boolean = false,
    val dupGroups: List<DupGroup> = emptyList(),
    val dupLoading: Boolean = false,
    val dupProgress: Pair<Int, Int> = 0 to 0,
    /** Paths the person chose to remove (by default every copy except the best one). */
    val dupRemove: Set<String> = emptySet(),
) {
    val allFiles: List<MediaFile> get() = (files.values.flatten() + picked).distinctBy { it.path }
    val selectedFiles: List<MediaFile> get() = allFiles.filter { it.path in selected }
    val selectedBytes: Long get() = selectedFiles.sumOf { it.size }
    val selectedSaving: Long get() = selectedFiles.sumOf { it.saving(settings.quality, settings.heic) }
    val dupRemoveBytes: Long get() = dupGroups.flatMap { it.files }.filter { it.path in dupRemove }.sumOf { it.size }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("squeeze", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        UiState(settings = loadSettings(), onboarded = prefs.getBoolean("onboarded", false))
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var engine: Engine? = null
    private val stop = AtomicBoolean(false)

    // ------------------------------------------------------------------ access & scanning

    fun finishOnboarding() {
        prefs.edit().putBoolean("onboarded", true).apply()
        _state.update { it.copy(onboarded = true) }
    }

    fun openCompare(i: Int?) = _state.update { it.copy(compareIndex = i) }

    fun openCompare(list: List<ComparePair>, i: Int) = _state.update { it.copy(comparePairs = list, compareIndex = i) }

    /** Lists every compressed file that still has its original in the backup folder. */
    fun openReview() {
        _state.update { it.copy(screen = Screen.Review, reviewLoading = true, compareIndex = null) }
        viewModelScope.launch {
            val pairs = withContext(Dispatchers.IO) { Registry.backupPairs() }
            _state.update { it.copy(comparePairs = pairs, reviewLoading = false) }
        }
    }

    private fun refreshStorage() {
        try {
            val fs = android.os.StatFs(Environment.getExternalStorageDirectory().path)
            _state.update { it.copy(storageTotal = fs.totalBytes, storageFree = fs.availableBytes) }
        } catch (_: Exception) {
        }
    }

    fun refreshAccess() {
        val ok = Environment.isExternalStorageManager()
        _state.update { it.copy(hasAccess = ok) }
        refreshStorage()
        if (ok) {
            refreshBackup()
            val s = _state.value
            if (!s.scanned && !s.scanning) scan()
        }
    }

    fun scan() {
        if (_state.value.scanning) return
        _state.update { it.copy(scanning = true) }
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) { Scanner(getApplication()).scanAll() }
            _state.update { st ->
                val valid = files.values.flatten().map { it.path }.toSet() + st.picked.map { it.path }
                st.copy(scanning = false, scanned = true, files = files, selected = st.selected.filter { it in valid }.toSet())
            }
        }
    }

    fun refreshBackup() {
        viewModelScope.launch {
            val size = withContext(Dispatchers.IO) { Registry.backupSize() }
            _state.update { it.copy(backupBytes = size) }
        }
    }

    fun deleteBackups() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { Registry.backupRoot().deleteRecursively() }
            _state.update { it.copy(backupBytes = 0, message = "Backups deleted – space freed", result = it.result?.copy(compare = emptyList()), comparePairs = emptyList(), compareIndex = null) }
            refreshStorage()
        }
    }

    /** Puts the original back where it was and removes the compressed copy. */
    fun restore(p: ComparePair) = backupAction(p, restore = true)

    /** Keeps the compressed file and deletes just this original from the backup. */
    fun dropBackup(p: ComparePair) = backupAction(p, restore = false)

    private fun backupAction(p: ComparePair, restore: Boolean) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val backup = java.io.File(p.before)
                    if (!backup.exists()) return@runCatching false
                    if (restore) {
                        val rel = backup.absolutePath.removePrefix(Registry.backupRoot().absolutePath).trimStart('/')
                        val original = java.io.File(android.os.Environment.getExternalStorageDirectory(), rel)
                        val compressed = java.io.File(p.after)
                        if (compressed.absolutePath != original.absolutePath) compressed.delete()
                        original.parentFile?.mkdirs()
                        if (!backup.renameTo(original)) {
                            backup.copyTo(original, overwrite = true)
                            backup.delete()
                        }
                        android.media.MediaScannerConnection.scanFile(
                            getApplication(), arrayOf(original.absolutePath, compressed.absolutePath), null, null,
                        )
                    } else {
                        backup.delete()
                    }
                    true
                }.getOrDefault(false)
            }
            val bytes = withContext(Dispatchers.IO) { Registry.backupSize() }
            _state.update {
                it.copy(
                    comparePairs = it.comparePairs.filterNot { x -> x.before == p.before },
                    result = it.result?.let { r -> r.copy(compare = r.compare.filterNot { x -> x.before == p.before }) },
                    compareIndex = null,
                    backupBytes = bytes,
                    message = when {
                        !ok -> "Couldn't change that file"
                        restore -> "Original restored: ${p.name}"
                        else -> "Original deleted – ${formatSize(p.beforeSize)} freed"
                    },
                )
            }
            refreshStorage()
        }
    }

    // ------------------------------------------------------------------ duplicates

    fun openDuplicates() {
        _state.update { it.copy(screen = Screen.Dupes, dupLoading = true, dupGroups = emptyList(), dupRemove = emptySet(), dupProgress = 0 to 0) }
        viewModelScope.launch {
            val groups = withContext(Dispatchers.Default) {
                Duplicates.find(getApplication()) { d, t -> _state.update { s -> s.copy(dupProgress = d to t) } }
            }
            _state.update { s ->
                s.copy(
                    dupGroups = groups,
                    dupLoading = false,
                    dupRemove = groups.flatMap { g -> g.files.drop(1).map { it.path } }.toSet(),
                )
            }
        }
    }

    fun toggleDup(path: String) = _state.update { s ->
        s.copy(dupRemove = if (path in s.dupRemove) s.dupRemove - path else s.dupRemove + path)
    }

    fun removeDuplicates() {
        val st = _state.value
        val chosen = st.dupGroups.flatMap { it.files }.filter { it.path in st.dupRemove }
        if (chosen.isEmpty()) return
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) { Duplicates.moveToBackup(getApplication(), chosen) }
            val gone = chosen.map { it.path }.toSet()
            val bytes = withContext(Dispatchers.IO) { Registry.backupSize() }
            _state.update { s ->
                s.copy(
                    dupGroups = s.dupGroups.map { g -> g.copy(files = g.files.filterNot { it.path in gone }) }.filter { it.files.size > 1 },
                    dupRemove = emptySet(),
                    files = s.files.mapValues { (_, l) -> l.filterNot { it.path in gone } },
                    backupBytes = bytes,
                    message = "${chosen.size} copies moved to Squeeze Backup › Duplicates. Use “Free it” to delete them for good.",
                )
            }
            refreshStorage()
        }
    }

    // ------------------------------------------------------------------ navigation & selection

    fun open(screen: Screen) = _state.update { it.copy(screen = screen) }

    fun back() = _state.update {
        when (it.screen) {
            is Screen.Browse -> it.copy(screen = Screen.Home)
            Screen.Dupes -> it.copy(screen = Screen.Home)
            Screen.Done, Screen.Review ->
                if (it.compareIndex != null) it.copy(compareIndex = null) else it.copy(screen = Screen.Home)
            else -> it
        }
    }

    fun setSort(sort: SortBy) = _state.update { it.copy(sort = sort) }

    fun toggle(path: String) = _state.update {
        it.copy(selected = if (path in it.selected) it.selected - path else it.selected + path)
    }

    fun setSelected(paths: Collection<String>, on: Boolean) = _state.update {
        it.copy(selected = if (on) it.selected + paths else it.selected - paths.toSet())
    }

    fun selectEverything() = _state.update { st -> st.copy(selected = st.allFiles.filter { it.saving(st.settings.quality) > 0 }.map { it.path }.toSet()) }

    fun clearSelection() = _state.update { it.copy(selected = emptySet()) }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun onPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val scanner = Scanner(getApplication())
            val files = withContext(Dispatchers.IO) { uris.mapNotNull { scanner.fromPickedUri(it) } }
            if (files.isEmpty()) {
                _state.update { it.copy(message = "Those files can't be compressed in place (cloud or app storage).") }
                return@launch
            }
            _state.update { st ->
                st.copy(
                    picked = (st.picked + files).distinctBy { it.path },
                    selected = st.selected + files.map { it.path },
                    screen = Screen.Browse(null),
                    message = if (files.size < uris.size) "${uris.size - files.size} file(s) skipped – not on phone storage" else null,
                )
            }
        }
    }

    // ------------------------------------------------------------------ settings

    fun updateSettings(s: Settings) {
        val old = _state.value.settings
        _state.update { it.copy(settings = s) }
        writeSettings(prefs, s)
        if (s.auto != old.auto) AutoSqueeze.schedule(getApplication(), s.auto)
    }

    private fun loadSettings() = readSettings(prefs)

    // ------------------------------------------------------------------ compression run

    fun start() {
        val st = _state.value
        val items = st.selectedFiles.sortedByDescending { it.size }
        if (items.isEmpty()) return
        stop.set(false)
        val e = Engine(getApplication(), st.settings)
        engine = e
        val t0 = SystemClock.elapsedRealtime()
        _state.update { it.copy(screen = Screen.Running, progress = Progress(total = items.size, startedAt = t0), result = null) }

        viewModelScope.launch {
            val saved = AtomicLong()
            val done = AtomicInteger()
            val ok = AtomicInteger()
            val current = java.util.Collections.synchronizedSet(LinkedHashSet<String>())
            val pairs = java.util.Collections.synchronizedList(ArrayList<ComparePair>())
            val reasons = java.util.concurrent.ConcurrentHashMap<String, Int>()

            fun push(line: LogLine?) {
                _state.update { s ->
                    val p = s.progress ?: return@update s
                    s.copy(
                        progress = p.copy(
                            done = done.get(),
                            saved = saved.get(),
                            current = synchronized(current) { current.toList() },
                            lines = if (line != null) (listOf(line) + p.lines).take(40) else p.lines,
                        )
                    )
                }
            }

            fun work(f: MediaFile) {
                if (stop.get()) return
                current.add(f.name)
                push(null)
                val out = e.process(f.file)
                current.remove(f.name)
                if (out.saved > 0) {
                    saved.addAndGet(out.saved)
                    ok.incrementAndGet()
                    if (out.before != null && out.after != null) {
                        pairs.add(
                            ComparePair(
                                f.name, out.before, out.after, out.saved, f.category,
                                f.size, java.io.File(out.after).length(), System.currentTimeMillis(),
                            )
                        )
                    }
                }
                if (out.saved <= 0) reasons.merge(friendlyReason(out.note), 1) { a, b -> a + b }
                done.incrementAndGet()
                push(LogLine(f.name, out.saved, out.note))
            }

            val (videos, others) = items.partition { it.isVideo }
            // Photos/PDFs/docs use several CPU cores; videos use the hardware encoder at the same time.
            val workers = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 4)
            val gate = Semaphore(workers)
            withContext(Dispatchers.Default) {
                coroutineScope {
                    launch(Dispatchers.IO) { for (v in videos) work(v) }
                    for (f in others) launch { gate.withPermit { work(f) } }
                }
            }

            val processed = items.map { it.path }.toSet()
            val result = RunResult(
                saved = saved.get(),
                compressed = ok.get(),
                skipped = done.get() - ok.get(),
                millis = SystemClock.elapsedRealtime() - t0,
                stopped = stop.get(),
                compare = synchronized(pairs) { pairs.sortedByDescending { it.saved }.take(30) },
                beforeBytes = items.sumOf { it.size },
                reasons = reasons.entries.sortedByDescending { it.value }.map { it.key to it.value },
            )
            _state.update { s ->
                s.copy(
                    screen = Screen.Done,
                    result = result,
                    selected = emptySet(),
                    files = s.files.mapValues { (_, list) -> list.filter { it.path !in processed } },
                    picked = emptyList(),
                    compareIndex = null,
                )
            }
            refreshBackup()
            refreshStorage()
            if (stop.get()) scan()
        }
    }

    fun stopRun() {
        stop.set(true)
        engine?.cancelled = true
        _state.update { s -> s.copy(progress = s.progress?.copy(stopping = true)) }
    }
}
