package com.dragon.files

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Route {
    data object Home : Route
    data object Overview : Route
    data object Tools : Route
    data object Settings : Route
    data class Cat(val cat: Category) : Route
    data class Dir(val dir: File) : Route
}

fun titleOf(r: Route): String = when (r) {
    is Route.Cat -> r.cat.label
    is Route.Dir -> r.dir.name.ifEmpty { "Device" }
    else -> ""
}

fun crumbOf(r: Route): String = when (r) {
    is Route.Cat -> "Device > ${r.cat.label}"
    is Route.Dir -> {
        val rel = runCatching { r.dir.relativeTo(FileOps.root).path }.getOrDefault("")
        if (rel.isEmpty()) "Device" else "Device > " + rel.split("/").joinToString(" > ")
    }
    else -> ""
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLogger.install(this)
        CrashLogger.mark(this, "activity onCreate")
        enableEdgeToEdge()
        Prefs.load(this)
        if (android.os.Build.VERSION.SDK_INT < 30) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                1,
            )
        }
        setContent { DragonTheme { App() } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App() {
    val ctx = LocalContext.current
    val c = LocalDragon.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val stack = remember { mutableStateListOf<Route>(Route.Home) }
    val selection = remember { mutableStateListOf<File>() }
    val top = stack.last()
    val downloads: File = remember { Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) }
    val currentDir: File? = (top as? Route.Dir)?.dir
    val pasteTarget: File = currentDir ?: downloads

    var sort by remember { mutableStateOf(SortBy.NAME) }
    var items by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var sizes by remember { mutableStateOf<Map<Category, Long>>(emptyMap()) }
    var recent by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var refresh by remember { mutableIntStateOf(0) }
    var menuFor by remember { mutableStateOf<FileItem?>(null) }
    var renameFor by remember { mutableStateOf<FileItem?>(null) }
    var detailsFor by remember { mutableStateOf<FileItem?>(null) }
    var deleteFor by remember { mutableStateOf<List<File>>(emptyList()) }
    var busy by remember { mutableStateOf<String?>(null) }
    val usage = remember(refresh) { StorageStats.usage() }

    fun push(r: Route) { selection.clear(); stack.add(r) }
    fun pop() { selection.clear(); if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun tabTo(r: Route) { selection.clear(); stack.clear(); stack.add(r) }
    fun say(msg: String) { scope.launch { snack.showSnackbar(msg) } }
    fun toggle(f: File) { if (selection.contains(f)) selection.remove(f) else selection.add(f) }
    fun openItem(f: FileItem) { if (f.isDir) push(Route.Dir(f.file)) else FileOps.open(ctx, f.file) }

    fun doPaste() {
        val target = pasteTarget
        val sources = Clipboard.paths
        val move = Clipboard.move
        busy = if (move) "Moving" else "Copying"
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                NativeEngine.copyPaths(sources.joinToString("\n") { it.absolutePath }, target.absolutePath)
            }
            if (ok && move) withContext(Dispatchers.IO) { sources.forEach { FileOps.delete(it) } }
            busy = null
            if (ok) { Clipboard.clear(); say("Done") } else say("Paste failed or cancelled")
            refresh++
        }
    }

    fun deleteFiles(files: List<File>) {
        scope.launch {
            withContext(Dispatchers.IO) { files.forEach { FileOps.delete(it) } }
            selection.clear()
            say("Deleted ${files.size}")
            refresh++
        }
    }

    fun extractFile(file: File) {
        busy = "Extracting"
        scope.launch {
            val dest = ArchiveTool.extractTo(file)
            val err = withContext(Dispatchers.IO) { ArchiveTool.extract(file, dest) }
            busy = null
            say(if (err == null) "Extracted to ${dest.name}" else "Failed: $err")
            refresh++
        }
    }

    fun handleMenu(item: FileItem, key: String) {
        when (key) {
            "open" -> openItem(item)
            "share" -> FileOps.share(ctx, item.file)
            "rename" -> renameFor = item
            "copy" -> { Clipboard.set(listOf(item.file), false); say("Copied. Open a folder and tap paste") }
            "move" -> { Clipboard.set(listOf(item.file), true); say("Cut. Open a folder and tap paste") }
            "details" -> detailsFor = item
            "delete" -> deleteFor = listOf(item.file)
            "extract" -> extractFile(item.file)
            "paste" -> doPaste()
        }
    }

    BackHandler(enabled = selection.isNotEmpty() || stack.size > 1) {
        if (selection.isNotEmpty()) selection.clear() else pop()
    }

    LaunchedEffect(Unit) {
        CrashLogger.mark(ctx, "home composed")
        if (android.os.Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            runCatching {
                ctx.startActivity(
                    Intent(
                        android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:${ctx.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    LaunchedEffect(top, sort, refresh) {
        items = when (val r = top) {
            is Route.Dir -> withContext(Dispatchers.IO) { FileOps.list(r.dir, sort) }
            is Route.Cat -> withContext(Dispatchers.IO) { FileOps.category(ctx, r.cat, sort) }
            else -> emptyList()
        }
    }

    LaunchedEffect(refresh) {
        val result = withContext(Dispatchers.IO) {
            val s = listOf(Category.PHOTOS, Category.VIDEOS, Category.DOCUMENTS, Category.AUDIO)
                .associateWith { FileOps.categorySize(ctx, it) }
            val r = FileOps.list(downloads, SortBy.DATE).filter { !it.isDir }.take(4)
            s to r
        }
        sizes = result.first
        recent = result.second
    }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = "Creating PDF"
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val files = uris.map { uriToCacheFile(ctx, it, displayName(ctx, it)) }
                PdfTools.imagesToPdf(files, File(downloads, "images_${System.currentTimeMillis()}.pdf"))
            }
            busy = null
            say(res.fold({ "Saved ${it.name} to Downloads" }, { "Failed: ${it.message}" }))
            refresh++
        }
    }
    val pickMerge = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.size < 2) {
            if (uris.isNotEmpty()) say("Pick at least two PDFs")
            return@rememberLauncherForActivityResult
        }
        busy = "Merging PDFs"
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val files = uris.map { uriToCacheFile(ctx, it, displayName(ctx, it)) }
                PdfTools.merge(ctx, files, File(downloads, "merged_${System.currentTimeMillis()}.pdf"))
            }
            busy = null
            say(res.fold({ "Merged into ${it.name} in Downloads" }, { "Failed: ${it.message}" }))
            refresh++
        }
    }
    val pickSplit = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = "Splitting PDF"
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val f = uriToCacheFile(ctx, uri, displayName(ctx, uri))
                PdfTools.split(ctx, f, File(downloads, "split_${f.nameWithoutExtension}"))
            }
            busy = null
            say(res.fold({ "Created ${it.size} pages in Downloads" }, { "Failed: ${it.message}" }))
            refresh++
        }
    }
    val pickArchive = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val f = uriToCacheFile(ctx, uri, displayName(ctx, uri))
        val dest = File(downloads, ArchiveTool.extractTo(f).name)
        busy = "Extracting"
        scope.launch {
            val err = withContext(Dispatchers.IO) { ArchiveTool.extract(f, dest) }
            busy = null
            say(if (err == null) "Extracted to ${dest.name}" else "Failed: $err")
            refresh++
        }
    }

    Scaffold(
        containerColor = c.bg,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            val tab = when (top) {
                Route.Home -> 0
                Route.Tools -> 2
                is Route.Dir -> if (top.dir == FileOps.root) 1 else -1
                else -> -1
            }
            if (tab >= 0 && selection.isEmpty()) {
                NavigationBar(containerColor = c.surface) {
                    listOf(
                        Triple(0, "Home", Icons.Default.Home),
                        Triple(1, "Files", Icons.Default.Folder),
                        Triple(2, "Tools", Icons.Default.Build),
                    ).forEach { (idx, label, icon) ->
                        NavigationBarItem(
                            selected = tab == idx,
                            onClick = {
                                tabTo(
                                    when (idx) {
                                        0 -> Route.Home
                                        1 -> Route.Dir(FileOps.root)
                                        else -> Route.Tools
                                    },
                                )
                            },
                            icon = { Icon(icon, label) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.Black,
                                indicatorColor = c.accent,
                                unselectedIconColor = c.muted,
                                selectedTextColor = c.text,
                                unselectedTextColor = c.muted,
                            ),
                        )
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            AnimatedContent(
                targetState = top,
                transitionSpec = {
                    (fadeIn(tween(motionMs(260))) + slideInHorizontally(tween(motionMs(260))) { it / 8 }) togetherWith
                        (fadeOut(tween(motionMs(180))) + slideOutHorizontally(tween(motionMs(180))) { -it / 8 })
                },
                label = "screen",
            ) { screen ->
                when (screen) {
                    Route.Home -> HomeScreen(
                        usage = usage,
                        sizes = sizes,
                        recent = recent,
                        onCategory = { push(Route.Cat(it)) },
                        onOverview = { push(Route.Overview) },
                        onFile = { openItem(it) },
                        onClean = { push(Route.Dir(downloads)) },
                        onStorage = { push(Route.Dir(FileOps.root)) },
                    )
                    Route.Overview -> OverviewScreen(
                        usage = usage,
                        sizes = sizes,
                        recent = recent,
                        onBack = { pop() },
                        onTools = { tabTo(Route.Tools) },
                        onCategory = { push(Route.Cat(it)) },
                        onFile = { openItem(it) },
                    )
                    Route.Tools -> ToolsScreen(
                        onImageToPdf = { pickImages.launch("image/*") },
                        onMerge = { pickMerge.launch("application/pdf") },
                        onSplit = { pickSplit.launch("application/pdf") },
                        onExtract = { pickArchive.launch("*/*") },
                        onSettings = { push(Route.Settings) },
                    )
                    Route.Settings -> SettingsScreen(onBack = { pop() })
                    is Route.Cat, is Route.Dir -> FilesScreen(
                        title = titleOf(screen),
                        crumb = crumbOf(screen),
                        list = items,
                        sort = sort,
                        selected = selection.toList(),
                        selectMode = selection.isNotEmpty(),
                        canPaste = Clipboard.hasItems,
                        onBack = { if (selection.isNotEmpty()) selection.clear() else pop() },
                        onSort = { sort = it },
                        onOpen = { f -> if (selection.isNotEmpty()) toggle(f.file) else openItem(f) },
                        onLong = { f -> toggle(f.file) },
                        onMore = { f -> menuFor = f },
                        onSelectAll = {
                            if (items.isNotEmpty() && selection.size == items.size) {
                                selection.clear()
                            } else {
                                selection.clear()
                                selection.addAll(items.map { it.file })
                            }
                        },
                        onPaste = { doPaste() },
                        onCopy = {
                            Clipboard.set(selection.toList(), false)
                            selection.clear()
                            say("Copied. Open a folder and tap paste")
                        },
                        onMove = {
                            Clipboard.set(selection.toList(), true)
                            selection.clear()
                            say("Cut. Open a folder and tap paste")
                        },
                        onDelete = { deleteFor = selection.toList() },
                        onRename = { renameFor = items.firstOrNull { it.file == selection.firstOrNull() } },
                        onShare = {
                            val f = selection.singleOrNull()
                            if (f != null) FileOps.share(ctx, f) else say("Select one item to share")
                        },
                    )
                }
            }
        }
    }

    menuFor?.let { item ->
        ActionSheet(item, isArchive = item.ext in ArchiveTool.supported, canPaste = Clipboard.hasItems, onDismiss = { menuFor = null }, onAction = { key ->
            menuFor = null
            handleMenu(item, key)
        })
    }
    renameFor?.let { item ->
        RenameDialog(item, onDismiss = { renameFor = null }, onRename = { newName ->
            val r = FileOps.rename(item.file, newName)
            renameFor = null
            if (r == null) say("Name already used or invalid") else { selection.clear(); refresh++ }
        })
    }
    detailsFor?.let { item -> DetailsDialog(item) { detailsFor = null } }
    if (deleteFor.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { deleteFor = emptyList() },
            containerColor = c.surface,
            title = { Text("Delete ${deleteFor.size} item(s)?", color = c.text) },
            text = { Text("This cannot be undone.", color = c.muted) },
            confirmButton = {
                TextButton(onClick = {
                    val files = deleteFor
                    deleteFor = emptyList()
                    deleteFiles(files)
                }) { Text("Delete", color = Color(0xFFFF453A)) }
            },
            dismissButton = { TextButton(onClick = { deleteFor = emptyList() }) { Text("Cancel", color = c.muted) } },
        )
    }

    busy?.let { title ->
        if (title == "Copying" || title == "Moving") {
            ProgressDialog(title, onCancel = { NativeEngine.cancel(); busy = null })
        } else if (title == "Extracting") {
            ProgressDialog(title, onCancel = { busy = null })
        } else {
            AlertDialog(
                onDismissRequest = {}, containerColor = c.surface,
                title = { Text(title, color = c.text) },
                text = { LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.accent) },
                confirmButton = {},
            )
        }
    }
}
