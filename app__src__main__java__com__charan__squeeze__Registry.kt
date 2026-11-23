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
