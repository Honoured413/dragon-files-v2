@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.dragon.files

import android.graphics.BitmapFactory
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import kotlinx.coroutines.delay
import java.io.File

/** Icon used for each file type. */
fun iconFor(item: FileItem) = when {
    item.isDir -> Icons.Default.Folder
    item.ext in setOf("mp4", "mkv", "avi", "mov", "webm") -> Icons.Default.VideoFile
    item.ext in setOf("jpg", "jpeg", "png", "gif", "webp", "heic") -> Icons.Default.Image
    item.ext in ArchiveTool.supported -> Icons.Default.Archive
    item.ext in setOf("pdf", "doc", "docx", "txt", "md", "csv", "xls", "xlsx", "ppt", "pptx") -> Icons.Default.Description
    item.ext in setOf("mp3", "m4a", "wav", "flac", "ogg") -> Icons.Default.MusicNote
    else -> Icons.Default.InsertDriveFile
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(item: FileItem, selected: Boolean, onOpen: () -> Unit, onMenu: () -> Unit, grid: Boolean, preview: Boolean) {
    val c = LocalDragon.current
    val bg = if (selected) c.accent.copy(alpha = 0.18f) else Color.Transparent
    if (grid || preview) {
        Column(
            Modifier.padding(6.dp).clip(RoundedCornerShape(14.dp)).background(bg)
                .combinedClickable(onClick = onOpen, onLongClick = onMenu).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(if (grid) 64.dp else 110.dp).clip(RoundedCornerShape(10.dp)).background(c.surface), contentAlignment = Alignment.Center) {
                if (preview && !item.isDir && item.ext in setOf("jpg", "jpeg", "png", "gif", "webp")) {
                    val bmp = remember(item.file.path) {
                        val o = BitmapFactory.Options().apply { inSampleSize = 4 }
                        BitmapFactory.decodeFile(item.file.absolutePath, o)?.asImageBitmap()
                    }
                    if (bmp != null) Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(iconFor(item), null, tint = c.accent, modifier = Modifier.size(36.dp))
                } else {
                    Icon(iconFor(item), null, tint = if (item.isDir) c.accent else c.text, modifier = Modifier.size(36.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(item.name, maxLines = 2, fontSize = 12.sp, color = c.text, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    } else {
        Row(
            Modifier.fillMaxWidth().background(bg).combinedClickable(onClick = onOpen, onLongClick = onMenu)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(iconFor(item), null, tint = if (item.isDir) c.accent else c.text, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(item.name, color = c.text, fontWeight = FontWeight.Medium, maxLines = 1)
                Text(
                    if (item.isDir) FileOps.fmtDate(item.modified) else "${FileOps.fmtSize(item.size)}  ·  ${FileOps.fmtDate(item.modified)}",
                    color = c.muted, fontSize = 12.sp, maxLines = 1,
                )
            }
            IconButton(onClick = onMenu) { Icon(Icons.Default.MoreVert, "More", tint = c.muted) }
        }
    }
}

/** Speed bar shown while the Rust engine copies or extracts. Polls progress every 250 ms. */
@Composable
fun ProgressDialog(title: String, onCancel: () -> Unit) {
    val c = LocalDragon.current
    var done by remember { mutableLongStateOf(0L) }
    var total by remember { mutableLongStateOf(1L) }
    var speed by remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(Unit) {
        var last = 0L; var lastT = System.nanoTime()
        while (true) {
            done = NativeEngine.progress(); total = maxOf(1L, NativeEngine.total())
            val now = System.nanoTime()
            val dt = (now - lastT) / 1e9
            if (dt > 0) speed = (done - last) / dt / 1048576.0
            last = done; lastT = now
            delay(250)
        }
    }
    AlertDialog(
        onDismissRequest = {},
        title = { Text(title, color = c.text) },
        text = {
            Column {
                val p = (done.toFloat() / total).coerceIn(0f, 1f)
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)), color = c.accent)
                Spacer(Modifier.height(10.dp))
                Text("${(p * 100).toInt()}%  ·  ${FileOps.fmtSize(done)} of ${FileOps.fmtSize(total)}", color = c.muted, fontSize = 13.sp)
                Text("Speed: %.1f MB/s".format(speed), color = c.accent, fontWeight = FontWeight.Bold)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel", color = c.accent) } },
        containerColor = c.surface,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(item: FileItem, isArchive: Boolean = false, onDismiss: () -> Unit, onAction: (String) -> Unit) {
    val c = LocalDragon.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surface) {
        Text(item.name, color = c.text, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp), maxLines = 1)
        val actions = listOfNotNull(
            Triple("open", "Open", Icons.Default.OpenInNew),
            if (isArchive) Triple("extract", "Extract here", Icons.Default.Unarchive) else null,
            Triple("share", "Share", Icons.Default.Share),
            Triple("rename", "Rename", Icons.Default.Edit),
            Triple("copy", "Copy", Icons.Default.ContentCopy),
            Triple("move", "Move (cut)", Icons.Default.ContentCut),
            Triple("details", "Details", Icons.Default.Info),
            Triple("delete", "Delete", Icons.Default.Delete),
        )
        actions.forEach { (key, label, icon) ->
            ListItem(
                headlineContent = { Text(label, color = if (key == "delete") Color(0xFFFF453A) else c.text) },
                leadingContent = { Icon(icon, null, tint = if (key == "delete") Color(0xFFFF453A) else c.accent) },
                modifier = Modifier.combinedClickable(onClick = { onAction(key) }),
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun DetailsDialog(item: FileItem, onDismiss: () -> Unit) {
    val c = LocalDragon.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text("Details", color = c.text) },
        text = {
            Column {
                DetailLine("Name", item.name)
                DetailLine("Type", if (item.isDir) "Folder" else (FileOps.mimeOf(item.file)))
                DetailLine("Size", if (item.isDir) "${FileOps.fmtSize(FileOps.dirSize(item.file))}" else FileOps.fmtSize(item.size))
                DetailLine("Modified", FileOps.fmtDate(item.modified))
                DetailLine("Path", item.file.absolutePath)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = c.accent) } },
    )
}

@Composable
private fun DetailLine(k: String, v: String) {
    val c = LocalDragon.current
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(k, color = c.muted, fontSize = 12.sp)
        Text(v, color = c.text, fontSize = 14.sp)
    }
}

@Composable
fun RenameDialog(item: FileItem, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    val c = LocalDragon.current
    var name by remember { mutableStateOf(item.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        title = { Text("Rename", color = c.text) },
        text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onRename(name) }) { Text("Rename", color = c.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = c.muted) } },
    )
}

/** Theme and animation settings. */
@Composable
fun ThemeChooser(
    theme: String, accent: String, animations: Boolean,
    onChange: (String, String, Boolean) -> Unit,
) {
    val c = LocalDragon.current
    Column(Modifier.padding(16.dp)) {
        Text("Theme", color = c.text, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        ThemeKind.entries.forEach { k ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .combinedClickable(onClick = { onChange(k.name, accent, animations) })
                    .padding(vertical = 10.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = theme == k.name, onClick = { onChange(k.name, accent, animations) })
                Text(k.label, color = c.text)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Accent colour (for Black + Accent)", color = c.text, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(GridCells.Fixed(4), modifier = Modifier.height(110.dp)) {
            items(AccentChoices.entries.toList()) { (name, col) ->
                Box(
                    Modifier.padding(8.dp).size(44.dp).clip(RoundedCornerShape(22.dp)).background(col)
                        .combinedClickable(onClick = { onChange(theme, name, animations) }),
                    contentAlignment = Alignment.Center,
                ) {
                    if (accent == name) Icon(Icons.Default.Check, null, tint = Color.Black)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Animations", color = c.text, fontWeight = FontWeight.Bold)
                Text("Turn off for instant screens", color = c.muted, fontSize = 12.sp)
            }
            Switch(checked = animations, onCheckedChange = { onChange(theme, accent, it) })
        }
    }
}
