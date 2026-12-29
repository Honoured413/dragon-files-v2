package com.dragon.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.multipdf.Splitter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.io.File
import java.io.FileOutputStream

/** Copies a content:// Uri into the app cache so Rust/PDFBox can read it as a path. */
fun uriToCacheFile(ctx: Context, uri: Uri, name: String): File {
    val out = File(ctx.cacheDir, "in_${System.currentTimeMillis()}_$name")
    ctx.contentResolver.openInputStream(uri)?.use { i -> FileOutputStream(out).use { o -> i.copyTo(o) } }
    return out
}

fun displayName(ctx: Context, uri: Uri): String {
    ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val idx = c.getColumnIndex("_display_name")
        if (idx >= 0 && c.moveToFirst()) return c.getString(idx) ?: "file"
    }
    return uri.lastPathSegment ?: "file"
}

object PdfTools {
    private var inited = false
    fun init(ctx: Context) { if (!inited) { PDFBoxResourceLoader.init(ctx.applicationContext); inited = true } }

    /** Image(s) to one PDF, each image on an A4-sized page, scaled to fit. */
    fun imagesToPdf(images: List<File>, out: File): Result<File> = runCatching {
        val doc = PdfDocument()
        val a4w = 595; val a4h = 842
        images.forEachIndexed { i, f ->
            val bmp: Bitmap = BitmapFactory.decodeFile(f.absolutePath) ?: error("Cannot read ${f.name}")
            val info = PdfDocument.PageInfo.Builder(a4w, a4h, i + 1).create()
            val page = doc.startPage(info)
            val scale = minOf(a4w / bmp.width.toFloat(), a4h / bmp.height.toFloat())
            val w = (bmp.width * scale).toInt(); val h = (bmp.height * scale).toInt()
            val left = (a4w - w) / 2; val top = (a4h - h) / 2
            page.canvas.drawBitmap(bmp, null, android.graphics.Rect(left, top, left + w, top + h), null)
            doc.finishPage(page)
            bmp.recycle()
        }
        FileOutputStream(out).use { doc.writeTo(it) }
        doc.close()
        out
    }

    fun merge(ctx: Context, inputs: List<File>, out: File): Result<File> = runCatching {
        init(ctx)
        val merger = PDFMergerUtility()
        inputs.forEach { merger.addSource(it) }
        merger.destinationFileName = out.absolutePath
        merger.mergeDocuments(MemoryUsageSetting.setupMainMemoryOnly())
        out
    }

    /** Splits every page into its own PDF inside outDir. */
    fun split(ctx: Context, input: File, outDir: File): Result<List<File>> = runCatching {
        init(ctx)
        outDir.mkdirs()
        PDDocument.load(input).use { doc ->
            val pages = Splitter().split(doc)
            pages.mapIndexed { i, p ->
                val f = File(outDir, "${input.nameWithoutExtension}_page${i + 1}.pdf")
                p.save(f); p.close(); f
            }
        }
    }
}

/** Archive helpers that call the Rust engine and poll its progress for the speed bar. */
object ArchiveTool {
    val supported = setOf("zip", "rar", "7z", "tar", "gz", "tgz")

    fun extractTo(archive: File): File {
        val base = archive.nameWithoutExtension.removeSuffix(".tar")
        return File(archive.parentFile, base)
    }

    /** Runs on a background thread. Returns null on success, or an error message. */
    fun extract(archive: File, dest: File): String? {
        val result = NativeEngine.extractArchive(archive.absolutePath, dest.absolutePath)
        return if (result.startsWith("ERR:")) result.removePrefix("ERR:") else null
    }
}

/** Storage stats for the Utilities screen. */
object StorageStats {
    data class Usage(val total: Long, val free: Long)
    fun usage(): Usage {
        val s = android.os.StatFs(FileOps.root.absolutePath)
        return Usage(s.totalBytes, s.availableBytes)
    }
}
