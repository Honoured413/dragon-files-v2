@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.dragon.files

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun catColor(cat: Category): Color = when (cat) {
    Category.PHOTOS -> Color(0xFF7C6CFF)
    Category.VIDEOS -> Color(0xFFFF6B8B)
    Category.DOCUMENTS -> Color(0xFF4DA3FF)
    Category.AUDIO -> Color(0xFFFFC93C)
    Category.ARCHIVES -> Color(0xFF3DDC97)
    Category.DOWNLOADS -> Color(0xFFFF9F43)
    else -> Color(0xFF8A94B8)
}

fun folderColor(i: Int): Color = listOf(
    Color(0xFFFF7A8A), Color(0xFF3DDC97), Color(0xFF7C6CFF), Color(0xFFFFC93C),
)[i % 4]

fun categoryOf(item: FileItem): Category = when {
    item.isDir -> Category.DOWNLOADS
    item.ext in setOf("jpg", "jpeg", "png", "gif", "webp", "heic") -> Category.PHOTOS
    item.ext in setOf("mp4", "mkv", "avi", "mov", "webm") -> Category.VIDEOS
    item.ext in setOf("mp3", "m4a", "wav", "flac", "ogg", "aac") -> Category.AUDIO
    item.ext in Category.DOCUMENTS.exts -> Category.DOCUMENTS
    item.ext in Category.ARCHIVES.exts -> Category.ARCHIVES
    else -> Category.OTHER
}

fun loadThumb(ctx: android.content.Context, f: FileItem): android.graphics.Bitmap? {
    if (f.isDir) return null
    return try {
        when {
            f.ext in setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "bmp") -> {
                val o = BitmapFactory.Options().apply { inSampleSize = 8 }
                BitmapFactory.decodeFile(f.file.absolutePath, o)
            }
            f.ext in setOf("mp4", "mkv", "avi", "mov", "webm", "3gp") ->
                ThumbnailUtils.createVideoThumbnail(f.file.absolutePath, MediaStore.Video.Thumbnails.MINI_KIND)
            f.ext == "apk" -> {
                val pm = ctx.packageManager
                val info = pm.getPackageArchiveInfo(f.file.absolutePath, 0)
                info?.applicationInfo?.let { ai ->
                    ai.sourceDir = f.file.absolutePath
                    ai.publicSourceDir = f.file.absolutePath
                    ai.loadIcon(pm).toBitmap(128, 128)
                }
            }
            else -> null
        }
    } catch (e: Throwable) {
        null
    }
}

@Composable
fun Thumb(f: FileItem, size: Dp, background: Color) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(initialValue = null, f.file.path) {
        value = withContext(Dispatchers.IO) { loadThumb(ctx, f)?.asImageBitmap() }
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(background), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) {
            Image(bitmap = b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(iconFor(f), null, tint = Color.White)
        }
    }
}

fun fileDate(ms: Long): String = SimpleDateFormat("dd/MM/yy", Locale.US).format(Date(ms))

@Composable
fun HomeScreen(
    usage: StorageStats.Usage,
    sizes: Map<Category, Long>,
    recent: List<FileItem>,
    onCategory: (Category) -> Unit,
    onOverview: () -> Unit,
    onFile: (FileItem) -> Unit,
    onClean: () -> Unit,
    onStorage: () -> Unit,
) {
    val c = LocalDragon.current
    val used = usage.total - usage.free
    val progress = if (usage.total == 0L) 0f else used.toFloat() / usage.total
    val tiles = listOf(
        Category.PHOTOS to Icons.Default.Image,
        Category.VIDEOS to Icons.Default.VideoFile,
        Category.DOCUMENTS to Icons.Default.Description,
        Category.AUDIO to Icons.Default.MusicNote,
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Good Morning,", color = c.muted, fontSize = 14.sp)
                Text("Dragon Files", color = c.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onOverview) { Icon(Icons.Default.Search, "Search", tint = c.text) }
            IconButton(onClick = onOverview) { Icon(Icons.Default.MoreVert, "More", tint = c.text) }
        }
        Spacer(Modifier.height(18.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF6C7BFF), Color(0xFF9A6CFF))))
                .clickable(onClick = onStorage)
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Device Storage", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Box(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.2f))
                        .clickable(onClick = onClean).padding(horizontal = 10.dp, vertical = 4.dp),
                ) { Text("Clean up", color = Color.White, fontSize = 12.sp) }
            }
            Spacer(Modifier.height(10.dp))
            Text("${FileOps.fmtSize(used)} / ${FileOps.fmtSize(usage.total)}", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.3f),
            )
        }
        Spacer(Modifier.height(24.dp))
        Text("Category", color = c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Spacer(Modifier.height(10.dp))
        tiles.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { (cat, icon) ->
                    CategoryTile(cat, icon, sizes[cat], Modifier.weight(1f)) { onCategory(cat) }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text("Recent", color = c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Spacer(Modifier.height(8.dp))
        if (recent.isEmpty()) Text("No recent downloads", color = c.muted, fontSize = 13.sp)
        recent.forEach { item -> RecentRow(item) { onFile(item) } }
    }
}

@Composable
fun CategoryTile(cat: Category, icon: ImageVector, size: Long?, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalDragon.current
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(c.surface).clickable(onClick = onClick).padding(14.dp)) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(catColor(cat)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White)
        }
        Spacer(Modifier.height(12.dp))
        Text(cat.label, color = c.text, fontWeight = FontWeight.SemiBold)
        Text(size?.let { FileOps.fmtSize(it) } ?: "Calculating", color = c.muted, fontSize = 12.sp)
    }
}

@Composable
fun RecentRow(item: FileItem, onClick: () -> Unit) {
    val c = LocalDragon.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(18.dp)).background(c.surface)
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumb(item, 42.dp, catColor(categoryOf(item)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, color = c.text, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${FileOps.fmtSize(item.size)} · ${fileDate(item.modified)}", color = c.muted, fontSize = 12.sp)
        }
    }
}

@Composable
fun OverviewScreen(
    usage: StorageStats.Usage,
    sizes: Map<Category, Long>,
    recent: List<FileItem>,
    onBack: () -> Unit,
    onTools: () -> Unit,
    onCategory: (Category) -> Unit,
    onFile: (FileItem) -> Unit,
) {
    val c = LocalDragon.current
    val used = usage.total - usage.free
    val shown = listOf(Category.PHOTOS, Category.VIDEOS, Category.DOCUMENTS, Category.AUDIO)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.text) }
            Text("Overview", color = c.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = {}) { Icon(Icons.Default.Search, "Search", tint = c.text) }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF6C7BFF), Color(0xFF9A6CFF))))
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Upgrade Plan", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Account to see more features", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onTools,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF1B1F3B)),
                ) { Text("Open Tools") }
            }
            Icon(Icons.Default.Folder, null, tint = Color(0xFFFFC93C), modifier = Modifier.size(72.dp))
        }
        Spacer(Modifier.height(20.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface).padding(16.dp)) {
            Text("Storage", color = c.text, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Used Storage", color = c.muted, fontSize = 13.sp)
                Text("${FileOps.fmtSize(used)} / ${FileOps.fmtSize(usage.total)}", color = c.text, fontSize = 13.sp)
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(c.bg)) {
                shown.forEach { cat ->
                    val v = sizes[cat] ?: 0L
                    if (v > 0) Box(Modifier.weight(v.toFloat()).fillMaxHeight().background(catColor(cat)))
                }
            }
            Spacer(Modifier.height(12.dp))
            shown.forEach { cat ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onCategory(cat) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(catColor(cat)))
                    Spacer(Modifier.width(10.dp))
                    Text(cat.label, color = c.text, modifier = Modifier.weight(1f))
                    Text(sizes[cat]?.let { FileOps.fmtSize(it) } ?: "...", color = c.muted, fontSize = 13.sp)
                    Icon(Icons.Default.ChevronRight, null, tint = c.muted)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Text("Recent Downloads", color = c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Spacer(Modifier.height(8.dp))
        if (recent.isEmpty()) Text("No recent downloads", color = c.muted, fontSize = 13.sp)
        recent.forEach { item -> RecentRow(item) { onFile(item) } }
    }
}

@Composable
fun FilesScreen(
    title: String,
    crumb: String,
    list: List<FileItem>,
    sort: SortBy,
    selected: List<File>,
    selectMode: Boolean,
    canPaste: Boolean,
    onBack: () -> Unit,
    onSort: (SortBy) -> Unit,
    onOpen: (FileItem) -> Unit,
    onLong: (FileItem) -> Unit,
    onMore: (FileItem) -> Unit,
    onSelectAll: () -> Unit,
    onPaste: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
) {
    val c = LocalDragon.current
    val folders = list.filter { it.isDir }
    val files = list.filter { !it.isDir }
    var sortOpen by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = if (selectMode) 110.dp else 24.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(if (selectMode) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.text)
                    }
                    Text(
                        if (selectMode) "${selected.size} Selected" else title,
                        color = c.text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    if (canPaste) IconButton(onClick = onPaste) { Icon(Icons.Default.ContentPaste, "Paste", tint = c.accent) }
                    IconButton(onClick = onSelectAll) {
                        Icon(
                            if (list.isNotEmpty() && selected.size == list.size) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                            "Select all", tint = c.text,
                        )
                    }
                }
                Text(crumb, color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    Row(
                        Modifier.clip(RoundedCornerShape(12.dp)).background(c.surface).clickable { sortOpen = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(sort.label, color = c.text, fontSize = 13.sp)
                        Icon(Icons.Default.ArrowDropDown, null, tint = c.muted)
                    }
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                        SortBy.entries.forEach { s ->
                            DropdownMenuItem(text = { Text(s.label) }, onClick = { onSort(s); sortOpen = false })
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (folders.isNotEmpty()) {
                item { Text("Folders", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp)) }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        folders.chunked(2).forEachIndexed { row, pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                pair.forEachIndexed { i, f ->
                                    FolderCard(
                                        f, folderColor(row * 2 + i), selected.contains(f.file), selectMode, Modifier.weight(1f),
                                        onClick = { onOpen(f) }, onLong = { onLong(f) }, onMore = { onMore(f) },
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
            if (files.isNotEmpty()) {
                item { Text("Files", color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 4.dp)) }
            }
            items(files, key = { it.file.path }) { f ->
                FileCard(
                    f, selected.contains(f.file), selectMode,
                    onClick = { onOpen(f) }, onLong = { onLong(f) }, onMore = { onMore(f) },
                )
            }
            if (list.isEmpty()) {
                item { Text("Nothing here", color = c.muted, modifier = Modifier.padding(top = 40.dp)) }
            }
        }
        if (selectMode) {
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(c.surface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                BarAction(Icons.Default.ContentCopy, "Copy", onCopy)
                BarAction(Icons.Default.DriveFileMove, "Move", onMove)
                BarAction(Icons.Default.Delete, "Delete", onDelete)
                if (selected.size == 1) BarAction(Icons.Default.Edit, "Edit", onRename)
                BarAction(Icons.Default.MoreHoriz, "More", onShare)
            }
        }
    }
}

@Composable
fun FolderCard(
    f: FileItem, color: Color, selected: Boolean, selectMode: Boolean,
    modifier: Modifier, onClick: () -> Unit, onLong: () -> Unit, onMore: () -> Unit,
) {
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(color)
            .combinedClickable(onClick = onClick, onLongClick = onLong).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Folder, null, tint = Color.White, modifier = Modifier.size(32.dp))
            Spacer(Modifier.weight(1f))
            if (selectMode) {
                Icon(if (selected) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank, null, tint = Color.White)
            } else {
                IconButton(onClick = onMore, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.MoreVert, "More", tint = Color.White) }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(f.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(fileDate(f.modified), color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
    }
}

@Composable
fun FileCard(
    f: FileItem, selected: Boolean, selectMode: Boolean,
    onClick: () -> Unit, onLong: () -> Unit, onMore: () -> Unit,
) {
    val c = LocalDragon.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(18.dp)).background(c.surface)
            .then(if (selected) Modifier.border(1.5.dp, c.accent, RoundedCornerShape(18.dp)) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLong).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumb(f, 52.dp, catColor(categoryOf(f)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name, color = c.text, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${FileOps.fmtSize(f.size)} · ${fileDate(f.modified)}", color = c.muted, fontSize = 12.sp)
        }
        if (selectMode) {
            Icon(
                if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                null, tint = if (selected) c.accent else c.muted,
            )
        } else {
            IconButton(onClick = onMore) { Icon(Icons.Default.MoreVert, "More", tint = c.muted) }
        }
    }
}

@Composable
fun BarAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    val c = LocalDragon.current
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = c.accent)
        Text(label, color = c.text, fontSize = 11.sp)
    }
}

private class ToolItem(val title: String, val sub: String, val icon: ImageVector, val action: () -> Unit)

@Composable
fun ToolsScreen(
    onImageToPdf: () -> Unit,
    onMerge: () -> Unit,
    onSplit: () -> Unit,
    onExtract: () -> Unit,
    onSettings: () -> Unit,
) {
    val c = LocalDragon.current
    val tools = listOf(
        ToolItem("Image to PDF", "Pick photos, get one PDF", Icons.Default.Image, onImageToPdf),
        ToolItem("Merge PDFs", "Join two or more PDFs", Icons.Default.CallMerge, onMerge),
        ToolItem("Split PDF", "One PDF per page", Icons.Default.CallSplit, onSplit),
        ToolItem("Extract archive", "zip, rar, 7z, tar, tar.gz", Icons.Default.Unarchive, onExtract),
    )
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tools", color = c.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings", tint = c.text) }
        }
        Spacer(Modifier.height(12.dp))
        tools.forEach { t ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(18.dp)).background(c.surface)
                    .clickable { t.action() }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(46.dp).clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF6C7BFF), Color(0xFF9A6CFF)))),
                    contentAlignment = Alignment.Center,
                ) { Icon(t.icon, null, tint = Color.White) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = c.text, fontWeight = FontWeight.SemiBold)
                    Text(t.sub, color = c.muted, fontSize = 12.sp)
                }
                Icon(Icons.Default.ChevronRight, null, tint = c.muted)
            }
        }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val c = LocalDragon.current
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.text) }
            Text("Settings", color = c.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        ThemeChooser(
            theme = Prefs.themeName, accent = Prefs.accentName, animations = Prefs.animations,
            onChange = { t, a, anim -> Prefs.save(ctx, t, a, anim) },
        )
        Spacer(Modifier.weight(1f))
        Text("Dragon Files 1.0.0 · Rust engine", color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
    }
}
