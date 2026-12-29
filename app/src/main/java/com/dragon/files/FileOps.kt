package com.dragon.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FileItem(
    val file: File,
    val isDir: Boolean,
    val size: Long,
    val modified: Long,
) {
    val name: String get() = file.name
    val ext: String get() = file.extension.lowercase(Locale.ROOT)
}

enum class Category(val label: String, val exts: Set<String> = emptySet()) {
    DOWNLOADS("Downloads"),
    VIDEOS("Videos"),
    PHOTOS("Photos"),
    DOCUMENTS("Documents", setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "odt", "csv", "rtf", "epub")),
    ARCHIVES("Archives", setOf("zip", "rar", "7z", "tar", "gz", "tgz")),
    AUDIO("Audio", setOf("mp3", "m4a", "wav", "flac", "ogg", "aac")),
    OTHER("Other"),
}

enum class SortBy(val label: String) { NAME("Name"), SIZE("Size"), DATE("Date") }
enum class ViewMode(val label: String) { LIST("List"), GRID("Icons"), PREVIEW("Preview") }

object FileOps {
    val root: File = Environment.getExternalStorageDirectory()
    private val hidden = setOf("Android")

    fun toItem(f: File) = FileItem(f, f.isDirectory, if (f.isDirectory) 0L else f.length(), f.lastModified())

    fun list(dir: File, sort: SortBy, showHidden: Boolean = false): List<FileItem> {
        val items = dir.listFiles()?.map(::toItem)?.filter { showHidden || !it.name.startsWith(".") } ?: emptyList()
        val cmp: Comparator<FileItem> = when (sort) {
            SortBy.NAME -> compareBy<FileItem> { !it.isDir }.thenBy { it.name.lowercase() }
            SortBy.SIZE -> compareBy<FileItem> { !it.isDir }.thenByDescending { it.size }
            SortBy.DATE -> compareBy<FileItem> { !it.isDir }.thenByDescending { it.modified }
        }
        return items.sortedWith(cmp)
    }

    /** Files that belong to a category. Videos and photos come from MediaStore for speed. */
    fun category(ctx: Context, cat: Category, sort: SortBy): List<FileItem> {
        return when (cat) {
            Category.DOWNLOADS -> list(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), sort)
            Category.VIDEOS -> mediaStore(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.DATA, sort)
            Category.PHOTOS -> mediaStore(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Images.Media.DATA, sort)
            else -> walk(root, cat, sort)
        }
    }

    private fun mediaStore(ctx: Context, uri: Uri, col: String, sort: SortBy): List<FileItem> {
        val out = mutableListOf<FileItem>()
        ctx.contentResolver.query(uri, arrayOf(col), null, null, null)?.use { c ->
            val idx = c.getColumnIndexOrThrow(col)
            while (c.moveToNext()) c.getString(idx)?.let { p -> val f = File(p); if (f.exists()) out += toItem(f) }
        }
        return sortItems(out, sort)
    }

    /** Depth-limited walk so Documents/Archives/Other lookups stay quick. */
    private fun walk(base: File, cat: Category, sort: SortBy, depth: Int = 5): List<FileItem> {
        val out = mutableListOf<FileItem>()
        fun rec(d: File, level: Int) {
            if (level > depth) return
            d.listFiles()?.forEach { f ->
                if (f.name.startsWith(".") || (level == 0 && f.name in hidden)) return@forEach
                if (f.isDirectory) { rec(f, level + 1); return@forEach }
                val match = when (cat) {
                    Category.OTHER -> cat.exts.isEmpty() && !isKnown(f.extension)
                    else -> f.extension.lowercase(Locale.ROOT) in cat.exts
                }
                if (match) out += toItem(f)
            }
        }
        rec(base, 0)
        return sortItems(out, sort)
    }

    private val knownExts = setOf("pdf","doc","docx","xls","xlsx","ppt","pptx","txt","md","odt","csv","rtf","epub",
        "zip","rar","7z","tar","gz","tgz","mp4","mkv","avi","mov","jpg","jpeg","png","gif","webp","heic","mp3","m4a","wav","flac","apk")
    private fun isKnown(ext: String) = ext.lowercase(Locale.ROOT) in knownExts

    fun sortItems(items: List<FileItem>, sort: SortBy): List<FileItem> = when (sort) {
        SortBy.NAME -> items.sortedBy { it.name.lowercase() }
        SortBy.SIZE -> items.sortedByDescending { it.size }
        SortBy.DATE -> items.sortedByDescending { it.modified }
    }

    fun dirSize(f: File): Long =
        if (!f.isDirectory) f.length()
        else f.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun categorySize(ctx: Context, cat: Category): Long = when (cat) {
        Category.PHOTOS -> mediaSize(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        Category.VIDEOS -> mediaSize(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        Category.AUDIO -> mediaSize(ctx, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
        else -> category(ctx, cat, SortBy.NAME).sumOf { it.size }
    }

    private fun mediaSize(ctx: Context, uri: Uri): Long {
        var total = 0L
        ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { c ->
            while (c.moveToNext()) total += c.getLong(0)
        }
        return total
    }

    fun delete(f: File): Boolean = if (f.isDirectory) f.deleteRecursively() else f.delete()

    fun rename(f: File, newName: String): File? {
        val target = File(f.parentFile, newName)
        return if (target.exists() || newName.isBlank()) null else if (f.renameTo(target)) target else null
    }

    fun share(ctx: Context, f: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeOf(f)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(intent, "Share ${f.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun open(ctx: Context, f: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeOf(f))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { ctx.startActivity(intent) }
    }

    fun mimeOf(f: File): String =
        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase(Locale.ROOT)) ?: "*/*"

    fun fmtSize(b: Long): String = when {
        b < 1024 -> "$b B"
        b < 1024L * 1024 -> "%.1f KB".format(b / 1024.0)
        b < 1024L * 1024 * 1024 -> "%.1f MB".format(b / 1048576.0)
        else -> "%.2f GB".format(b / 1073741824.0)
    }

    fun fmtDate(ms: Long): String = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(ms))
}

/** Clipboard for copy / cut-to-move / paste. */
object Clipboard {
    var paths: List<File> = emptyList(); private set
    var move: Boolean = false; private set
    fun set(files: List<File>, move: Boolean) { paths = files; this.move = move }
    fun clear() { paths = emptyList(); move = false }
    val hasItems get() = paths.isNotEmpty()
}

