package com.friday.tutor.export

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import java.io.File

enum class ExportFormat(val ext: String, val mime: String, val label: String) {
    PDF("pdf", "application/pdf", "PDF"),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "Word"),
    TXT("txt", "text/plain", "Text"),
}

/** Creates PDF / Word / TXT files from markdown and opens the Android share sheet (save to Files, WhatsApp, email…). */
object Exporter {

    private fun safeName(s: String) = s.replace(Regex("[^\\p{L}\\p{N} _.-]"), " ").replace(Regex("\\s+"), " ").trim().take(60).ifBlank { "Friday" }

    fun createFile(ctx: Context, title: String, md: String, format: ExportFormat): File {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, "${safeName(title)}.${format.ext}")
        when (format) {
            ExportFormat.TXT -> f.writeText(title + "\n\n" + Markdown.plain(md))
            ExportFormat.DOCX -> f.writeBytes(DocxWriter.build(title, md))
            ExportFormat.PDF -> writePdf(f, title, md)
        }
        return f
    }

    fun share(ctx: Context, title: String, md: String, format: ExportFormat) {
        val f = createFile(ctx, title, md, format)
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = format.mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "Save or share ${format.label}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun writePdf(f: File, title: String, md: String) {
        val pw = 595; val ph = 842; val margin = 48f
        val width = (pw - 2 * margin).toInt()
        val doc = PdfDocument()
        var pageNo = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, pageNo).create())
        var y = margin

        fun paint(size: Float, bold: Boolean, color: Int = Color.rgb(30, 30, 30)) = TextPaint().apply {
            isAntiAlias = true; textSize = size; this.color = color
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

        fun draw(text: String, p: TextPaint, indent: Float = 0f, after: Float = 6f) {
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, p, width - indent.toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1f).build()
            for (i in 0 until layout.lineCount) {
                val top = layout.getLineTop(i).toFloat()
                val bottom = layout.getLineBottom(i).toFloat()
                if (y + (bottom - top) > ph - margin) {
                    doc.finishPage(page)
                    pageNo++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, pageNo).create())
                    y = margin
                }
                val c = page.canvas
                c.save()
                c.translate(margin + indent, y - top)
                c.clipRect(0f, top, width.toFloat(), bottom)
                layout.draw(c)
                c.restore()
                y += bottom - top
            }
            y += after
        }

        draw(title, paint(20f, true, Color.rgb(91, 42, 134)), after = 12f)
        for (b in Markdown.body(title, md)) {
            when (b) {
                is Block.Heading -> draw(b.text, paint(when (b.level) { 1 -> 16f; 2 -> 14f; else -> 12.5f }, true), after = 6f)
                is Block.Bullet -> draw("•  " + b.text, paint(11f, false), indent = 10f, after = 3f)
                is Block.Para -> draw(b.text, paint(11f, false), after = 5f)
                is Block.Table -> b.rows.forEachIndexed { ri, r -> draw(r.joinToString("   |   "), paint(10f, ri == 0), after = 3f) }
                Block.Space -> y += 6f
            }
        }
        doc.finishPage(page)
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
    }
}
