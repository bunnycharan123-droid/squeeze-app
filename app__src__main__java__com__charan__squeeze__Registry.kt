package com.charan.squeeze

import android.content.Context
import android.os.Environment
import java.io.File
import java.util.ArrayDeque

/** Remembers files already processed so they are never re-compressed. Thread-safe. */
object Registry {
    private var loaded = false
    private val done = HashSet<String>()
    private lateinit var file: File

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        file = File(context.filesDir, "done.txt")
        if (file.exists()) done.addAll(file.readLines())
        loaded = true
    }

    @Synchronized
    fun isDone(context: Context, path: String, size: Long): Boolean {
        load(context)
        return done.contains("$path|$size")
    }

    @Synchronized
    fun remember(context: Context, f: File) {
        load(context)
        val k = "${f.absolutePath}|${f.length()}"
        if (done.add(k)) file.appendText(k + "\n")
    }

    fun backupRoot(): File = File(Environment.getExternalStorageDirectory(), "Squeeze Backup")

    /** Pairs every original in the backup folder with its compressed file, newest first. */
    fun backupPairs(): List<ComparePair> {
        val root = Environment.getExternalStorageDirectory()
        val dir = backupRoot()
        if (!dir.exists()) return emptyList()
        val out = ArrayList<Pair<Long, ComparePair>>()
        val stack = ArrayDeque<File>().apply { add(dir) }
        while (stack.isNotEmpty()) {
            stack.removeLast().listFiles()?.forEach { f ->
                if (f.isDirectory) { stack.add(f); return@forEach }
                if (f.name == ".nomedia") return@forEach
                val rel = f.absolutePath.removePrefix(dir.absolutePath).trimStart('/')
                val base = File(root, rel)
                val ext = f.extension.lowercase()
                val webp = File(base.parentFile, base.nameWithoutExtension + ".webp")
                val mp4 = File(base.parentFile, base.nameWithoutExtension + ".mp4")
                val heic = File(base.parentFile, base.nameWithoutExtension + ".heic")
                val zip = File(base.parentFile, base.name + ".zip")
                val after = when {
                    base.exists() -> base
                    (ext == "jpg" || ext == "jpeg" || ext == "png") && heic.exists() -> heic
                    ext == "png" && webp.exists() -> webp
                    categoryForName(f.name) == Category.VIDEOS && mp4.exists() -> mp4
                    zip.exists() -> zip
                    else -> null
                } ?: return@forEach
                val before = f.length()
                val now = after.length()
                out.add(
                    after.lastModified() to ComparePair(
                        f.name, f.absolutePath, after.absolutePath, (before - now).coerceAtLeast(0),
                        categoryForName(f.name), before, now, after.lastModified(),
                    )
                )
            }
        }
        return out.sortedByDescending { it.first }.map { it.second }
    }

    fun backupSize(): Long {
        val dir = backupRoot()
        if (!dir.exists()) return 0
        var total = 0L
        val stack = ArrayDeque<File>().apply { add(dir) }
        while (stack.isNotEmpty()) {
            stack.removeLast().listFiles()?.forEach { if (it.isDirectory) stack.add(it) else total += it.length() }
        }
        return total
    }
}
