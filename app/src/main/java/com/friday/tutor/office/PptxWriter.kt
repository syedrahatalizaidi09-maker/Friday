package com.friday.tutor.office

import com.friday.tutor.office.Cells.esc
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min

/** Writes a designed 16:9 .pptx (themes, KPI cards, two columns, real tables, bar/line/share charts) without libraries. */
object PptxWriter {
    private const val W = 12192000L; private const val H = 6858000L; private const val IN = 914400L
    data class Theme(val bg: String, val surface: String, val text: String, val dim: String, val accent: String, val accent2: String, val accent3: String, val onAccent: String)
    val THEMES = mapOf(
        "dark" to Theme("0F172A", "1E293B", "F8FAFC", "94A3B8", "38BDF8", "F472B6", "FBBF24", "0F172A"),
        "light" to Theme("FFFFFF", "F1F5F9", "1E293B", "64748B", "2563EB", "F59E0B", "10B981", "FFFFFF"),
        "corporate" to Theme("F8FAFC", "E2E8F0", "0F172A", "475569", "0B3D91", "E11D48", "059669", "FFFFFF"),
        "green" to Theme("F7FBF7", "E3F1E6", "14321E", "4B6B55", "15803D", "CA8A04", "0E7490", "FFFFFF"),
        "royal" to Theme("1A1033", "2B1B5A", "F4F1FF", "ADA4D6", "FF7EB3", "9B7BFF", "33D69F", "1A1033"),
    )

    private class Sb { val s = StringBuilder(); var id = 2; fun next() = id++ }
    data class Para(val text: String, val size: Int, val color: String, val bold: Boolean = false, val bullet: Boolean = false, val align: String = "l", val italic: Boolean = false)

    private fun Sb.rect(x: Long, y: Long, w: Long, h: Long, fill: String, round: Boolean = false, geom: String? = null, alpha: Int = 100) {
        val i = next()
        s.append("<p:sp><p:nvSpPr><p:cNvPr id=\"$i\" name=\"Shape $i\"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x=\"$x\" y=\"$y\"/><a:ext cx=\"${max(w, 1)}\" cy=\"${max(h, 1)}\"/></a:xfrm>")
        s.append("<a:prstGeom prst=\"${geom ?: if (round) "roundRect" else "rect"}\"><a:avLst>${if (round) "<a:gd name=\"adj\" fmla=\"val 8000\"/>" else ""}</a:avLst></a:prstGeom>")
        s.append("<a:solidFill><a:srgbClr val=\"$fill\">${if (alpha < 100) "<a:alpha val=\"${alpha * 1000}\"/>" else ""}</a:srgbClr></a:solidFill><a:ln><a:noFill/></a:ln></p:spPr></p:sp>")
    }

    private fun run(p: Para) = "<a:r><a:rPr lang=\"en-US\" sz=\"${p.size * 100}\" b=\"${if (p.bold) 1 else 0}\" i=\"${if (p.italic) 1 else 0}\" dirty=\"0\"><a:solidFill><a:srgbClr val=\"${p.color}\"/></a:solidFill><a:latin typeface=\"Calibri\"/><a:cs typeface=\"Calibri\"/></a:rPr><a:t>${esc(p.text)}</a:t></a:r>"

    private fun Sb.text(x: Long, y: Long, w: Long, h: Long, paras: List<Para>, anchor: String = "t", fit: Boolean = true) {
        val i = next()
        s.append("<p:sp><p:nvSpPr><p:cNvPr id=\"$i\" name=\"Text $i\"/><p:cNvSpPr txBox=\"1\"/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x=\"$x\" y=\"$y\"/><a:ext cx=\"$w\" cy=\"$h\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom><a:noFill/></p:spPr>")
        s.append("<p:txBody><a:bodyPr wrap=\"square\" lIns=\"45720\" tIns=\"45720\" rIns=\"45720\" bIns=\"45720\" anchor=\"$anchor\">${if (fit) "<a:normAutofit/>" else "<a:noAutofit/>"}</a:bodyPr><a:lstStyle/>")
        for (p in paras.ifEmpty { listOf(Para("", 12, "000000")) }) {
            if (p.bullet) s.append("<a:p><a:pPr marL=\"342900\" indent=\"-285750\" algn=\"${p.align}\"><a:spcBef><a:spcPts val=\"700\"/></a:spcBef><a:buClr><a:srgbClr val=\"${p.color}\"/></a:buClr><a:buFont typeface=\"Arial\"/><a:buChar char=\"•\"/></a:pPr>${run(p)}</a:p>")
            else s.append("<a:p><a:pPr algn=\"${p.align}\"><a:spcBef><a:spcPts val=\"300\"/></a:spcBef><a:buNone/></a:pPr>${run(p)}</a:p>")
        }
        s.append("</p:txBody></p:sp>")
    }

    private fun Sb.line(x1: Long, y1: Long, x2: Long, y2: Long, color: String, wEmu: Long = 28575) {
        val i = next()
        val flipH = x2 < x1; val flipV = y2 < y1
        s.append("<p:cxnSp><p:nvCxnSpPr><p:cNvPr id=\"$i\" name=\"Line $i\"/><p:cNvCxnSpPr/><p:nvPr/></p:nvCxnSpPr><p:spPr><a:xfrm${if (flipH) " flipH=\"1\"" else ""}${if (flipV) " flipV=\"1\"" else ""}><a:off x=\"${min(x1, x2)}\" y=\"${min(y1, y2)}\"/><a:ext cx=\"${max(1, kotlin.math.abs(x2 - x1))}\" cy=\"${max(1, kotlin.math.abs(y2 - y1))}\"/></a:xfrm>")
        s.append("<a:prstGeom prst=\"line\"><a:avLst/></a:prstGeom><a:ln w=\"$wEmu\"><a:solidFill><a:srgbClr val=\"$color\"/></a:solidFill><a:round/></a:ln></p:spPr></p:cxnSp>")
    }

    private fun Sb.table(x: Long, y: Long, w: Long, rows: List<List<String>>, t: Theme) {
        val ncol = rows.maxOf { it.size }.coerceAtLeast(1)
        val shown = rows.take(13)
        val size = when { shown.size > 10 || ncol > 6 -> 11; shown.size > 7 -> 12; else -> 14 }
        val rh = ((H - y - IN * 6 / 10) / shown.size.coerceAtLeast(1)).coerceAtMost(IN / 2)
        val cw = w / ncol
        val i = next()
        s.append("<p:graphicFrame><p:nvGraphicFramePr><p:cNvPr id=\"$i\" name=\"Table $i\"/><p:cNvGraphicFramePr><a:graphicFrameLocks noGrp=\"1\"/></p:cNvGraphicFramePr><p:nvPr/></p:nvGraphicFramePr>")
        s.append("<p:xfrm><a:off x=\"$x\" y=\"$y\"/><a:ext cx=\"${cw * ncol}\" cy=\"${rh * shown.size}\"/></p:xfrm><a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/table\"><a:tbl><a:tblPr firstRow=\"1\" bandRow=\"1\"/><a:tblGrid>")
        repeat(ncol) { s.append("<a:gridCol w=\"$cw\"/>") }
        s.append("</a:tblGrid>")
        shown.forEachIndexed { ri, r ->
            s.append("<a:tr h=\"$rh\">")
            for (c in 0 until ncol) {
                val head = ri == 0
                val fill = if (head) t.accent else if (ri % 2 == 0) t.surface else t.bg
                val col = if (head) t.onAccent else t.text
                val txt = r.getOrNull(c) ?: ""
                val num = txt.replace(Regex("[,%Rs$ +\\-]"), "").toDoubleOrNull() != null
                s.append("<a:tc><a:txBody><a:bodyPr/><a:lstStyle/><a:p><a:pPr algn=\"${if (num && !head) "r" else "l"}\"/>${run(Para(txt, size, col, head))}</a:p></a:txBody>")
                s.append("<a:tcPr marL=\"68580\" marR=\"68580\" marT=\"34290\" marB=\"34290\" anchor=\"ctr\"><a:lnB w=\"6350\"><a:solidFill><a:srgbClr val=\"${t.dim}\"><a:alpha val=\"40000\"/></a:srgbClr></a:solidFill></a:lnB><a:solidFill><a:srgbClr val=\"$fill\"/></a:solidFill></a:tcPr></a:tc>")
            }
            s.append("</a:tr>")
        }
        s.append("</a:tbl></a:graphicData></a:graphic></p:graphicFrame>")
    }

    private fun fmt(v: Double, unit: String): String {
        val a = kotlin.math.abs(v)
        val s = when { a >= 1e9 -> String.format("%.1fB", v / 1e9); a >= 1e6 -> String.format("%.1fM", v / 1e6); a >= 1e4 -> String.format("%.0fK", v / 1e3); v == Math.floor(v) -> String.format("%,.0f", v); else -> String.format("%,.1f", v) }
        return if (unit == "%") "$s%" else if (unit.isNotBlank()) "$unit $s" else s
    }

    private fun Sb.chart(x: Long, y: Long, w: Long, h: Long, c: PChart, t: Theme) {
        val colors = listOf(t.accent, t.accent2, t.accent3, t.dim)
        val labels = c.labels.take(12)
        val series = c.series.take(4).map { (n, v) -> n to v.take(labels.size) }
        if (labels.isEmpty() || series.isEmpty()) return
        // legend
        if (series.size > 1 || c.type == "pie") {
            var lx = x
            val items = if (c.type == "pie") labels.mapIndexed { i, l -> l to colors[i % colors.size] }.take(6) else series.mapIndexed { i, s -> s.first to colors[i % colors.size] }
            for ((n, col) in items) { rect(lx, y, IN / 8, IN / 8, col, geom = "ellipse"); text(lx + IN / 6, y - IN / 20, IN * 18 / 10, IN / 4, listOf(Para(n, 11, t.dim)), fit = false); lx += IN * 2 }
        }
        val top = y + IN * 4 / 10; val ch = h - IN * 4 / 10 - IN / 2
        if (c.type == "pie") {   // share bar (100%) – clean and readable on every device
            val vals = series[0].second.map { max(0.0, it) }; val tot = vals.sum().takeIf { it > 0 } ?: return
            var cx = x; val bh = IN * 7 / 10
            vals.forEachIndexed { i, v -> val bw = (w * (v / tot)).toLong(); rect(cx, top + ch / 3, bw, bh, colors[i % colors.size]); if (v / tot > 0.07) text(cx, top + ch / 3, bw, bh, listOf(Para(String.format("%.0f%%", v / tot * 100), 14, t.onAccent, true, align = "ctr")), anchor = "ctr", fit = false); cx += bw }
            labels.forEachIndexed { i, l -> if (i < vals.size) text(x + (i % 3) * (w / 3), top + ch / 3 + bh + IN / 5 + (i / 3) * IN * 35 / 100, w / 3, IN * 35 / 100, listOf(Para("$l: ${fmt(vals[i], c.unit)}", 12, t.text)), fit = false) }
            return
        }
        val all = series.flatMap { it.second }
        val hi = max(all.maxOrNull() ?: 1.0, 0.0); val lo = min(all.minOrNull() ?: 0.0, 0.0)
        val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        fun yOf(v: Double) = top + ((hi - v) / span * ch).toLong()
        line(x, yOf(0.0), x + w, yOf(0.0), t.dim, 9525)
        for (k in 1..3) { val gv = lo + span * k / 4; line(x, yOf(gv), x + w, yOf(gv), t.surface, 6350); text(x - IN * 9 / 10, yOf(gv) - IN / 8, IN * 85 / 100, IN / 4, listOf(Para(fmt(gv, c.unit), 9, t.dim, align = "r")), fit = false) }
        val slot = w / labels.size
        labels.forEachIndexed { i, l -> text(x + i * slot, top + ch + IN / 20, slot, IN * 4 / 10, listOf(Para(l, if (labels.size > 8) 9 else 11, t.dim, align = "ctr")), fit = false) }
        if (c.type == "line") {
            series.forEachIndexed { si, (_, v) ->
                val col = colors[si % colors.size]
                for (i in 1 until v.size) line(x + (i - 1) * slot + slot / 2, yOf(v[i - 1]), x + i * slot + slot / 2, yOf(v[i]), col, 38100)
                v.forEachIndexed { i, value ->
                    rect(x + i * slot + slot / 2 - IN / 18, yOf(value) - IN / 18, IN / 9, IN / 9, col, geom = "ellipse")
                    if (series.size == 1) text(x + i * slot, yOf(value) - IN * 38 / 100, slot, IN / 4, listOf(Para(fmt(value, c.unit), 10, t.text, true, align = "ctr")), fit = false)
                }
            }
        } else {
            val groupW = slot * 7 / 10; val bw = groupW / series.size
            series.forEachIndexed { si, (_, v) ->
                v.forEachIndexed { i, value ->
                    val bx = x + i * slot + (slot - groupW) / 2 + si * bw
                    val y0 = yOf(max(value, 0.0)); val y1 = yOf(min(value, 0.0))
                    rect(bx, y0, bw - IN / 40, max(y1 - y0, 9525L), colors[si % colors.size], round = false)
                    if (series.size <= 2 && labels.size <= 10) text(bx - IN / 4, y0 - IN * 3 / 10, bw + IN / 2, IN / 4, listOf(Para(fmt(value, c.unit), if (labels.size > 6) 9 else 11, t.text, true, align = "ctr")), fit = false)
                }
            }
        }
    }

    private fun bulletParas(items: List<String>, t: Theme, base: Int): List<Para> {
        val size = when { items.size > 8 -> base - 6; items.size > 6 -> base - 4; items.sumOf { it.length } > 520 -> base - 4; else -> base }
        return items.map { Para(it, size, t.text, bullet = true) }
    }

    private fun slideXml(sl: PSlide, t: Theme, no: Int, total: Int, deck: PDeck): String {
        val b = Sb()
        val M = IN * 6 / 10
        b.rect(0, 0, W, H, t.bg)
        fun header(title: String) {
            b.rect(M, IN * 55 / 100, IN / 12, IN * 6 / 10, t.accent)
            b.text(M + IN / 5, IN * 4 / 10, W - 2 * M - IN / 5, IN * 9 / 10, listOf(Para(title, if (title.length > 60) 24 else 30, t.text, true)), anchor = "ctr")
        }
        fun footer() {
            b.text(M, H - IN * 45 / 100, W / 2, IN * 3 / 10, listOf(Para(deck.footer.ifBlank { deck.title }, 10, t.dim)), fit = false)
            b.text(W - M - IN, H - IN * 45 / 100, IN, IN * 3 / 10, listOf(Para("$no / $total", 10, t.dim, align = "r")), fit = false)
        }
        val bodyTop = IN * 165 / 100; val bodyH = H - bodyTop - IN * 7 / 10
        when (sl.layout) {
            "title", "closing" -> {
                b.rect(0, 0, IN * 35 / 100, H, t.accent)
                b.rect(W - IN * 3, H - IN * 3, IN * 4, IN * 4, t.accent2, geom = "ellipse", alpha = 18)
                b.rect(W - IN * 2, -IN, IN * 3, IN * 3, t.accent, geom = "ellipse", alpha = 14)
                b.text(IN, H / 2 - IN * 15 / 10, W - IN * 3, IN * 18 / 10, listOf(Para(sl.title, if (sl.title.length > 50) 36 else 44, t.text, true)), anchor = "b")
                b.rect(IN, H / 2 + IN * 45 / 100, IN * 15 / 10, IN / 18, t.accent2)
                b.text(IN, H / 2 + IN * 6 / 10, W - IN * 3, IN * 12 / 10, listOf(Para(sl.subtitle, 20, t.dim)) + sl.bullets.map { Para(it, 16, t.dim) })
            }
            "section" -> {
                b.rect(0, 0, W, H, t.accent)
                b.text(IN, H / 2 - IN, W - 2 * IN, IN * 13 / 10, listOf(Para(sl.title, 40, t.onAccent, true)), anchor = "b")
                b.text(IN, H / 2 + IN * 4 / 10, W - 2 * IN, IN, listOf(Para(sl.subtitle, 20, t.onAccent)))
            }
            "quote" -> {
                b.text(IN * 15 / 10, IN * 12 / 10, IN, IN, listOf(Para("“", 96, t.accent, true)), fit = false)
                b.text(IN * 2, IN * 2, W - IN * 4, IN * 25 / 10, listOf(Para(sl.title, 30, t.text, italic = true)), anchor = "ctr")
                b.text(IN * 2, IN * 47 / 10, W - IN * 4, IN * 6 / 10, listOf(Para(sl.subtitle, 16, t.dim)))
                footer()
            }
            "two" -> {
                header(sl.title)
                val cw = (W - 2 * M - IN * 3 / 10) / 2
                listOf(Triple(sl.leftTitle, sl.left, t.accent), Triple(sl.rightTitle, sl.right, t.accent2)).forEachIndexed { i, (tt, items, col) ->
                    val x = M + i * (cw + IN * 3 / 10)
                    b.rect(x, bodyTop, cw, bodyH, t.surface, round = true)
                    b.rect(x, bodyTop, cw, IN / 14, col)
                    b.text(x + IN / 5, bodyTop + IN / 6, cw - IN * 4 / 10, IN / 2, listOf(Para(tt, 18, col, true)))
                    b.text(x + IN / 5, bodyTop + IN * 7 / 10, cw - IN * 4 / 10, bodyH - IN * 8 / 10, bulletParas(items, t, 18))
                }
                footer()
            }
            "kpi" -> {
                header(sl.title)
                val ks = sl.kpis.take(4); val n = ks.size.coerceAtLeast(1)
                val gap = IN * 25 / 100; val kw = (W - 2 * M - gap * (n - 1)) / n; val kh = if (sl.bullets.isEmpty()) bodyH * 6 / 10 else IN * 18 / 10
                val colors = listOf(t.accent, t.accent2, t.accent3, t.accent)
                ks.forEachIndexed { i, k ->
                    val x = M + i * (kw + gap)
                    b.rect(x, bodyTop, kw, kh, t.surface, round = true)
                    b.rect(x, bodyTop, IN / 14, kh, colors[i])
                    b.text(x + IN / 5, bodyTop + IN / 10, kw - IN * 3 / 10, IN * 8 / 10, listOf(Para(k.value, if (k.value.length > 9) 26 else 34, colors[i], true)), anchor = "ctr")
                    b.text(x + IN / 5, bodyTop + IN * 9 / 10, kw - IN * 3 / 10, IN * 4 / 10, listOf(Para(k.label, 14, t.text, true)), fit = false)
                    if (k.note.isNotBlank()) b.text(x + IN / 5, bodyTop + IN * 13 / 10, kw - IN * 3 / 10, kh - IN * 14 / 10, listOf(Para(k.note, 11, t.dim)))
                }
                if (sl.bullets.isNotEmpty()) b.text(M, bodyTop + kh + IN / 4, W - 2 * M, bodyH - kh - IN / 4, bulletParas(sl.bullets, t, 17))
                footer()
            }
            "table" -> {
                header(sl.title)
                if (sl.table.isNotEmpty()) b.table(M, bodyTop, W - 2 * M, sl.table, t)
                if (sl.note.isNotBlank()) b.text(M, H - IN * 9 / 10, W - 2 * M, IN * 4 / 10, listOf(Para(sl.note, 12, t.dim, italic = true)), fit = false)
                footer()
            }
            "chart" -> {
                header(sl.title)
                val side = sl.bullets.isNotEmpty()
                val cwid = if (side) (W - 2 * M) * 62 / 100 else W - 2 * M - IN
                sl.chart?.let { b.chart(M + IN, bodyTop, cwid - IN, bodyH, it, t) }
                if (side) {
                    val x = M + cwid + IN / 5; val w = W - M - x
                    b.rect(x, bodyTop, w, bodyH, t.surface, round = true)
                    b.text(x + IN / 6, bodyTop + IN / 8, w - IN / 3, IN / 2, listOf(Para("Key points", 16, t.accent, true)))
                    b.text(x + IN / 6, bodyTop + IN * 6 / 10, w - IN / 3, bodyH - IN * 7 / 10, bulletParas(sl.bullets, t, 15))
                }
                footer()
            }
            else -> { // bullets
                header(sl.title)
                val hasNote = sl.note.isNotBlank()
                b.text(M + IN / 5, bodyTop, W - 2 * M - IN / 5, bodyH - if (hasNote) IN else 0, bulletParas(sl.bullets, t, 22))
                if (hasNote) {
                    b.rect(M, H - IN * 17 / 10, W - 2 * M, IN * 8 / 10, t.surface, round = true)
                    b.rect(M, H - IN * 17 / 10, IN / 14, IN * 8 / 10, t.accent3)
                    b.text(M + IN / 4, H - IN * 17 / 10, W - 2 * M - IN / 2, IN * 8 / 10, listOf(Para(sl.note, 15, t.text, true)), anchor = "ctr")
                }
                footer()
            }
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>""" +
            b.s + "</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>"
    }

    private fun theme(t: Theme) = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="Friday"><a:themeElements><a:clrScheme name="Friday"><a:dk1><a:srgbClr val="${t.text}"/></a:dk1><a:lt1><a:srgbClr val="${t.bg}"/></a:lt1><a:dk2><a:srgbClr val="${t.dim}"/></a:dk2><a:lt2><a:srgbClr val="${t.surface}"/></a:lt2><a:accent1><a:srgbClr val="${t.accent}"/></a:accent1><a:accent2><a:srgbClr val="${t.accent2}"/></a:accent2><a:accent3><a:srgbClr val="${t.accent3}"/></a:accent3><a:accent4><a:srgbClr val="${t.dim}"/></a:accent4><a:accent5><a:srgbClr val="${t.accent}"/></a:accent5><a:accent6><a:srgbClr val="${t.accent2}"/></a:accent6><a:hlink><a:srgbClr val="${t.accent}"/></a:hlink><a:folHlink><a:srgbClr val="${t.accent2}"/></a:folHlink></a:clrScheme><a:fontScheme name="Friday"><a:majorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:majorFont><a:minorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:minorFont></a:fontScheme><a:fmtScheme name="Friday"><a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst><a:lnStyleLst><a:ln w="6350"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="12700"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="19050"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst><a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst><a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst></a:fmtScheme></a:themeElements><a:objectDefaults/><a:extraClrSchemeLst/></a:theme>"""

    private const val NS = "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\""
    private const val GRP = "<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/><a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>"
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

    fun build(deck: PDeck): ByteArray {
        val t = THEMES[deck.theme] ?: THEMES["dark"]!!
        val slides = deck.slides.ifEmpty { listOf(PSlide("title", deck.title)) }
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            fun put(n: String, c: String) { z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray(Charsets.UTF_8)); z.closeEntry() }
            val x = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
            put("[Content_Types].xml", x + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>" +
                "<Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>" +
                "<Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>" +
                "<Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>" +
                "<Override PartName=\"/ppt/presProps.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presProps+xml\"/>" +
                "<Override PartName=\"/ppt/viewProps.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.viewProps+xml\"/>" +
                "<Override PartName=\"/ppt/tableStyles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.tableStyles+xml\"/>" +
                slides.indices.joinToString("") { "<Override PartName=\"/ppt/slides/slide${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>" } +
                "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/><Override PartName=\"/docProps/app.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.extended-properties+xml\"/></Types>")
            put("_rels/.rels", x + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$REL/officeDocument\" Target=\"ppt/presentation.xml\"/><Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/><Relationship Id=\"rId3\" Type=\"$REL/extended-properties\" Target=\"docProps/app.xml\"/></Relationships>")
            put("docProps/core.xml", x + "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:dcterms=\"http://purl.org/dc/terms/\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"><dc:title>${esc(deck.title)}</dc:title><dc:creator>Friday</dc:creator></cp:coreProperties>")
            put("docProps/app.xml", x + "<Properties xmlns=\"http://schemas.openxmlformats.org/officeDocument/2006/extended-properties\"><Application>Friday</Application><Slides>${slides.size}</Slides></Properties>")
            put("ppt/presentation.xml", x + "<p:presentation $NS saveSubsetFonts=\"1\"><p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst><p:sldIdLst>" +
                slides.indices.joinToString("") { "<p:sldId id=\"${256 + it}\" r:id=\"rId${it + 10}\"/>" } +
                "</p:sldIdLst><p:sldSz cx=\"$W\" cy=\"$H\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>")
            put("ppt/_rels/presentation.xml.rels", x + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$REL/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/><Relationship Id=\"rId2\" Type=\"$REL/theme\" Target=\"theme/theme1.xml\"/><Relationship Id=\"rId3\" Type=\"$REL/presProps\" Target=\"presProps.xml\"/><Relationship Id=\"rId4\" Type=\"$REL/viewProps\" Target=\"viewProps.xml\"/><Relationship Id=\"rId5\" Type=\"$REL/tableStyles\" Target=\"tableStyles.xml\"/>" +
                slides.indices.joinToString("") { "<Relationship Id=\"rId${it + 10}\" Type=\"$REL/slide\" Target=\"slides/slide${it + 1}.xml\"/>" } + "</Relationships>")
            put("ppt/presProps.xml", x + "<p:presentationPr $NS/>")
            put("ppt/viewProps.xml", x + "<p:viewPr $NS><p:normalViewPr><p:restoredLeft sz=\"15620\"/><p:restoredTop sz=\"94660\"/></p:normalViewPr><p:gridSpacing cx=\"76200\" cy=\"76200\"/></p:viewPr>")
            put("ppt/tableStyles.xml", x + "<a:tblStyleLst xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" def=\"{5C22544A-7EE6-4342-B048-85BDC9FD1C3A}\"/>")
            put("ppt/theme/theme1.xml", theme(t))
            put("ppt/slideMasters/slideMaster1.xml", x + "<p:sldMaster $NS><p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val=\"${t.bg}\"/></a:solidFill><a:effectLst/></p:bgPr></p:bg><p:spTree>$GRP</p:spTree></p:cSld>" +
                "<p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/>" +
                "<p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst><p:txStyles><p:titleStyle><a:lvl1pPr><a:defRPr sz=\"4000\"/></a:lvl1pPr></p:titleStyle><p:bodyStyle><a:lvl1pPr><a:defRPr sz=\"2000\"/></a:lvl1pPr></p:bodyStyle><p:otherStyle><a:lvl1pPr><a:defRPr sz=\"1800\"/></a:lvl1pPr></p:otherStyle></p:txStyles></p:sldMaster>")
            put("ppt/slideMasters/_rels/slideMaster1.xml.rels", x + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$REL/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/><Relationship Id=\"rId2\" Type=\"$REL/theme\" Target=\"../theme/theme1.xml\"/></Relationships>")
            put("ppt/slideLayouts/slideLayout1.xml", x + "<p:sldLayout $NS type=\"blank\" preserve=\"1\"><p:cSld name=\"Blank\"><p:spTree>$GRP</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>")
            put("ppt/slideLayouts/_rels/slideLayout1.xml.rels", x + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$REL/slideMaster\" Target=\"../slideMasters/slideMaster1.xml\"/></Relationships>")
            slides.forEachIndexed { i, s ->
                put("ppt/slides/slide${i + 1}.xml", slideXml(s, t, i + 1, slides.size, deck))
                put("ppt/slides/_rels/slide${i + 1}.xml.rels", x + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"$REL/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/></Relationships>")
            }
        }
        return bos.toByteArray()
    }
}
