package com.charan.squeeze.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import com.charan.squeeze.Registry
import java.io.File

/** Opening backups and files in other apps (Files, Gallery, PDF viewer, WhatsApp…). */
object FileActions {

    const val BACKUP_LABEL = "Internal storage › Squeeze Backup"

    private fun mime(f: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"

    private fun uri(ctx: Context, f: File) = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)

    fun open(ctx: Context, path: String) {
        val f = File(path)
        if (!f.exists()) { Toast.makeText(ctx, "File not found", Toast.LENGTH_SHORT).show(); return }
        try {
            val i = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri(ctx, f), mime(f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(Intent.createChooser(i, "Open ${f.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(ctx, "No app can open this file", Toast.LENGTH_SHORT).show()
        }
    }

    fun share(ctx: Context, path: String) {
        val f = File(path)
        if (!f.exists()) return
        val i = Intent(Intent.ACTION_SEND)
            .setType(mime(f))
            .putExtra(Intent.EXTRA_STREAM, uri(ctx, f))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, "Share ${f.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Opens the "Squeeze Backup" folder in the phone's Files app. Falls back to the folder picker. */
    fun openBackupFolder(ctx: Context, sub: File? = null) {
        val root = Registry.backupRoot().apply { mkdirs() }
        val dir = sub?.takeIf { it.exists() } ?: root
        val rel = dir.absolutePath.removePrefix(android.os.Environment.getExternalStorageDirectory().absolutePath).trimStart('/')
        val docUri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$rel")
        val tries = listOf(
            Intent(Intent.ACTION_VIEW).setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR),
            Intent(Intent.ACTION_VIEW).setDataAndType(docUri, "vnd.android.document/root"),
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(DocumentsContract.EXTRA_INITIAL_URI, docUri),
        )
        for (i in tries) {
            try {
                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        Toast.makeText(ctx, "Open your Files app → $BACKUP_LABEL", Toast.LENGTH_LONG).show()
    }
}
