package com.charan.squeeze

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.TextView
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private val worker = Executors.newSingleThreadExecutor()
    private var engine: Engine? = null
    private var found: List<Candidate> = emptyList()
    private val logLines = ArrayDeque<String>()

    private lateinit var btnPermission: Button
    private lateinit var cbPhotos: CheckBox
    private lateinit var cbVideos: CheckBox
    private lateinit var cbOffice: CheckBox
    private lateinit var cbArchive: CheckBox
    private lateinit var rbStrict: RadioButton
    private lateinit var cbBackup: CheckBox
    private lateinit var btnScan: Button
    private lateinit var btnCompress: Button
    private lateinit var btnStop: Button
    private lateinit var progress: ProgressBar
    private lateinit var tvStatus: TextView
    private lateinit var btnDeleteBackup: Button
    private lateinit var tvLog: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnPermission = findViewById(R.id.btnPermission)
        cbPhotos = findViewById(R.id.cbPhotos)
        cbVideos = findViewById(R.id.cbVideos)
        cbOffice = findViewById(R.id.cbOffice)
        cbArchive = findViewById(R.id.cbArchive)
        rbStrict = findViewById(R.id.rbStrict)
        cbBackup = findViewById(R.id.cbBackup)
        btnScan = findViewById(R.id.btnScan)
        btnCompress = findViewById(R.id.btnCompress)
        btnStop = findViewById(R.id.btnStop)
        progress = findViewById(R.id.progress)
        tvStatus = findViewById(R.id.tvStatus)
        btnDeleteBackup = findViewById(R.id.btnDeleteBackup)
        tvLog = findViewById(R.id.tvLog)

        btnPermission.setOnClickListener { askForAccess() }
        btnScan.setOnClickListener { scan() }
        btnCompress.setOnClickListener { confirmAndCompress() }
        btnStop.setOnClickListener {
            engine?.cancelled = true
            tvStatus.text = "Stopping after the current file…"
        }
        btnDeleteBackup.setOnClickListener { confirmDeleteBackups() }

        // Changing what to compress means the previous scan is out of date
        listOf(cbPhotos, cbVideos, cbOffice, cbArchive).forEach { cb ->
            cb.setOnCheckedChangeListener { _, _ -> btnCompress.isEnabled = false }
        }
    }

    override fun onResume() {
        super.onResume()
        val ok = hasAccess()
        btnPermission.visibility = if (ok) View.GONE else View.VISIBLE
        btnScan.isEnabled = ok
        if (!ok) tvStatus.text = "Tap \"Allow file access\" so Squeeze can reach your files."
        refreshBackupButton()
    }

    override fun onDestroy() {
        engine?.cancelled = true
        worker.shutdown()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ permission

    private fun hasAccess() = Environment.isExternalStorageManager()

    private fun askForAccess() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName"),
                )
            )
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }

    // ------------------------------------------------------------------ actions

    private fun options() = Options(
        photos = cbPhotos.isChecked,
        videos = cbVideos.isChecked,
        office = cbOffice.isChecked,
        archive = cbArchive.isChecked,
        strictLossless = rbStrict.isChecked,
        keepBackup = cbBackup.isChecked,
    )

    private fun scan() {
        val opts = options()
        if (!opts.photos && !opts.videos && !opts.office && !opts.archive) {
            tvStatus.text = "Tick at least one kind of file."
            return
        }
        setBusy(true, indeterminate = true)
        tvStatus.text = "Looking through your phone…"
        worker.execute {
            val e = Engine(applicationContext, opts, ::log)
            engine = e
            val list = e.scan()
            runOnUiThread {
                found = list
                setBusy(false)
                tvStatus.text = summary(list)
                btnCompress.isEnabled = list.isNotEmpty()
            }
        }
    }

    private fun summary(list: List<Candidate>): String {
        if (list.isEmpty()) return "Nothing left to compress. 🎉"
        val sb = StringBuilder("Found:\n")
        Category.entries.forEach { cat ->
            val items = list.filter { it.category == cat }
            if (items.isNotEmpty()) {
                sb.append("• ${cat.label}: ${items.size} (${Engine.formatSize(items.sumOf { it.file.length() })})\n")
            }
        }
        sb.append("\nTap Compress to start. Only files that actually get smaller are replaced.")
        return sb.toString()
    }

    private fun confirmAndCompress() {
        val opts = options()
        val msg = buildString {
            append("${found.size} files will be processed.\n\n")
            if (opts.keepBackup) append("Originals will be moved to the \"Squeeze Backup\" folder. Check a few results, then delete the backup to actually free space.")
            else append("Backups are OFF – originals will be replaced permanently.")
            if (found.any { it.category == Category.VIDEO } && !opts.strictLossless)
                append("\n\nVideos take time. Keep the app open and the phone charging.")
        }
        AlertDialog.Builder(this)
            .setTitle("Start compressing?")
            .setMessage(msg)
            .setPositiveButton("Start") { _, _ -> compress(opts) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun compress(opts: Options) {
        val items = found
        setBusy(true, indeterminate = false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        worker.execute {
            val e = Engine(applicationContext, opts, ::log)
            engine = e
            val saved = e.run(items) { done, total, savedSoFar, name ->
                runOnUiThread {
                    progress.max = total
                    progress.progress = done
                    tvStatus.text = if (name.isEmpty()) "Finishing…" else
                        "$done / $total  •  saved ${Engine.formatSize(savedSoFar)}\nNow: $name"
                }
            }
            val stopped = e.cancelled
            runOnUiThread {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                setBusy(false)
                btnCompress.isEnabled = false
                found = emptyList()
                tvStatus.text = buildString {
                    append(if (stopped) "Stopped. " else "Done! ")
                    append("Saved ${Engine.formatSize(saved)}.")
                    if (opts.keepBackup && saved > 0)
                        append("\nOriginals are in \"Squeeze Backup\". Delete them below once you're happy.")
                }
                refreshBackupButton()
            }
        }
    }

    private fun refreshBackupButton() {
        worker.execute {
            val size = Engine.dirSize(Engine.backupRoot())
            runOnUiThread {
                if (size > 0) {
                    btnDeleteBackup.visibility = View.VISIBLE
                    btnDeleteBackup.text = "Delete backups (free ${Engine.formatSize(size)})"
                } else {
                    btnDeleteBackup.visibility = View.GONE
                }
            }
        }
    }

    private fun confirmDeleteBackups() {
        AlertDialog.Builder(this)
            .setTitle("Delete backups?")
            .setMessage("The original, uncompressed files will be permanently deleted. Your compressed files stay.")
            .setPositiveButton("Delete") { _, _ ->
                worker.execute {
                    Engine.backupRoot().deleteRecursively()
                    runOnUiThread {
                        tvStatus.text = "Backups deleted – space freed."
                        refreshBackupButton()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ------------------------------------------------------------------ ui helpers

    private fun setBusy(busy: Boolean, indeterminate: Boolean = false) {
        btnScan.isEnabled = !busy && hasAccess()
        btnCompress.visibility = if (busy) View.GONE else View.VISIBLE
        btnStop.visibility = if (busy) View.VISIBLE else View.GONE
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        progress.isIndeterminate = indeterminate
        listOf(cbPhotos, cbVideos, cbOffice, cbArchive, cbBackup, rbStrict, findViewById<RadioButton>(R.id.rbVisual))
            .forEach { it.isEnabled = !busy }
    }

    private fun log(line: String) {
        runOnUiThread {
            logLines.addLast(line)
            while (logLines.size > 150) logLines.removeFirst()
            tvLog.text = logLines.reversed().joinToString("\n")
        }
    }
}
