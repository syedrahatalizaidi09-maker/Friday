package com.friday.tutor.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Export ALL Friday data to one .zip (for backup / future app upgrades) and import it back. */
object Backup {
    private val skip = setOf(".syncbase", "office_out")

    fun export(ctx: Context, includeFiles: Boolean = true): File {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, "Friday data ${SimpleDateFormat("yyyy-MM-dd HHmm", Locale.ENGLISH).format(Date())}.zip")
        ZipOutputStream(f.outputStream()).use { z ->
            val root = ctx.filesDir
            root.walkTopDown().filter { it.isFile }.forEach { file ->
                val rel = file.relativeTo(root).path
                if (skip.any { rel.startsWith(it) }) return@forEach
                if (!includeFiles && rel.startsWith("docs_raw")) return@forEach
                z.putNextEntry(ZipEntry("files/$rel")); file.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
            // settings (without the API key)
            val p = Prefs(ctx)
            z.putNextEntry(ZipEntry("settings.json"))
            z.write(org.json.JSONObject().put("language", p.language).put("coaching", p.coaching).put("voice", p.voice).put("speed", p.speed)
                .put("liveModel", p.liveModel).put("textModel", p.textModel).put("exportedAt", System.currentTimeMillis()).toString(2).toByteArray())
            z.closeEntry()
            z.putNextEntry(ZipEntry("README.txt"))
            z.write("Friday app data export. files/ = memory, notes, tasks, inbox, reports, office work, uploaded documents. The Gemini key is NOT included.".toByteArray())
            z.closeEntry()
        }
        return f
    }

    fun share(ctx: Context, f: File) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "Friday data").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Restores a previous export (existing files with the same name are replaced). Returns the number of files. */
    fun import(ctx: Context, uri: Uri): Int {
        var n = 0
        val root = ctx.filesDir.canonicalFile
        ctx.contentResolver.openInputStream(uri)?.use { ins ->
            ZipInputStream(ins).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    if (!e.isDirectory && e.name.startsWith("files/")) {
                        val out = File(root, e.name.removePrefix("files/")).canonicalFile
                        if (out.path.startsWith(root.path)) { out.parentFile?.mkdirs(); out.outputStream().use { z.copyTo(it) }; n++ }
                    }
                    e = z.nextEntry
                }
            }
        }
        return n
    }
}
