package com.dragon.files

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Route {
    data object Home : Route
    data object Tools : Route
    data object Settings : Route
    data class Cat(val cat: Category) : Route
    data class Dir(val dir: File) : Route
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLogger.install(this)
        CrashLogger.mark(this, "activity onCreate")
        enableEdgeToEdge()
        Prefs.load(this)
        if (android.os.Build.VERSION.SDK_INT < 30) {
            androidx.core.app.ActivityCompat.requestPermissions(
                this,
                arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE, android.Manifest.permission.WRITE_EXTERNAL_STORAGE),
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
    val stack = remember { mutableStateListOf<Route>(Route.Home) }
    val top = stack.last()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var sort by remember { mutableStateOf(SortBy.NAME) }
    var view by remember { mutableStateOf(ViewMode.LIST) }
    var items by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var refresh by remember { mutableIntStateOf(0) }
    var menuFor by remember { mutableStateOf<FileItem?>(null) }
    var renameFor by remember { mutableStateOf<FileItem?>(null) }
    var detailsFor by remember { mutableStateOf<FileItem?>(null) }
    var deleteFor by remember { mutableStateOf<FileItem?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var busyAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    // Ask once for full storage access, which a file manager needs.
    LaunchedEffect(Unit) {
        CrashLogger.mark(ctx, "home composed")
        if (android.os.Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            runCatching {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    BackHandler(enabled = stack.size > 1) { stack.removeAt(stack.lastIndex) }
    fun push(r: Route) { stack.add(r) }
    fun tabTo(r: Route) { stack.clear(); stack.add(r) }
    fun say(msg: String) = scope.launch { snack.showSnackbar(msg) }

    // Load the list for the current folder or category.
    LaunchedEffect(top, sort, refresh) {
        items = when (val r = top) {
            is Route.Dir -> withContext(Dispatchers.IO) { FileOps.list(r.dir, sort) }
            is Route.Cat -> withContext(Dispatchers.IO) { FileOps.category(ctx, r.cat, sort) }
            else -> emptyList()
        }
    }

    val currentDir: File? = (top as? Route.Dir)?.dir
    val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    val pasteTarget = currentDir ?: downloads

    fun doPaste() {
        val target = pasteTarget
        val sources = Clipboard.paths
        val isMove = Clipboard.move
        busy = if (isMove) "Moving" else "Copying"
        busyAction = null
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                NativeEngine.copyPaths(sources.joinToString("\n") { it.absolutePath }, target.absolutePath)
            }
            if (ok && isMove) withContext(Dispatchers.IO) { sources.forEach { FileOps.delete(it) } }
            busy = null
            if (ok) { Clipboard.clear(); say("Done") } else say("Paste failed or cancelled")
            refresh++
        }
    }

    // Pickers for the Tools screen.
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busy = "Creating PDF"
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val files = uris.map { uriToCacheFile(ctx, it, displayName(ctx, it)) }
                PdfTools.imagesToPdf(files, File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "images_${System.currentTimeMillis()}.pdf"))
            }
            busy = null
            say(res.fold({ "Saved ${it.name} to Downloads" }, { "Failed: ${it.message}" }))
            refresh++
        }
    }
    val pickMerge = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.size < 2) { if (uris.isNotEmpty()) say("Pick at least two PDFs"); return@rememberLauncherForActivityResult }
        busy = "Merging PDFs"
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val files = uris.map { uriToCacheFile(ctx, it, displayName(ctx, it)) }
                PdfTools.merge(ctx, files, File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "merged_${System.currentTimeMillis()}.pdf"))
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
                PdfTools.split(ctx, f, File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "split_${f.nameWithoutExtension}"))
            }
            busy = null
            say(res.fold({ "Created ${it.size} pages in Downloads" }, { "Failed: ${it.message}" }))
            refresh++
        }
    }
    val pickArchive = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val f = uriToCacheFile(ctx, uri, displayName(ctx, uri))
        val dest = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), ArchiveTool.extractTo(f).name)
        busy = "Extracting"
        busyAction = null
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
            if (top is Route.Home || top is Route.Tools || top is Route.Settings) {
                NavigationBar(containerColor = c.surface) {
                    listOf(
                        Triple(Route.Home, "Home", Icons.Default.Home),
                        Triple(Route.Tools, "Tools", Icons.Default.Build),
                        Triple(Route.Settings, "Settings", Icons.Default.Settings),
                    ).forEach { (r, label, icon) ->
                        NavigationBarItem(
                            selected = top == r,
                            onClick = { tabTo(r) },
                            icon = { Icon(icon, label) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = Color.Black, indicatorColor = c.accent, unselectedIconColor = c.muted, selectedTextColor = c.text, unselectedTextColor = c.muted),
                        )
                    }
                }
            }
        },
        topBar = {
            if (top is Route.Cat || top is Route.Dir) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = c.bg, titleContentColor = c.text),
                    title = { Text(if (top is Route.Cat) top.cat.label else (top as Route.Dir).dir.name.ifEmpty { "Storage" }, fontWeight = FontWeight.Bold) },
                    navigationIcon = { IconButton(onClick = { stack.removeAt(stack.lastIndex) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.text) } },
                    actions = {
                        if (Clipboard.hasItems) IconButton(onClick = { doPaste() }) { Icon(Icons.Default.ContentPaste, "Paste", tint = c.accent) }
                        IconButton(onClick = { view = ViewMode.entries[(view.ordinal + 1) % ViewMode.entries.size] }) {
                            Icon(when (view) { ViewMode.LIST -> Icons.Default.ViewList; ViewMode.GRID -> Icons.Default.GridView; ViewMode.PREVIEW -> Icons.Default.Visibility }, "View", tint = c.text)
                        }
                        var sortOpen by remember { mutableStateOf(false) }
                        IconButton(onClick = { sortOpen = true }) { Icon(Icons.Default.Sort, "Sort", tint = c.text) }
                        DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                            SortBy.entries.forEach { s ->
                                DropdownMenuItem(text = { Text("Sort by ${s.label}") }, onClick = { sort = s; sortOpen = false },
                                    leadingIcon = { if (sort == s) Icon(Icons.Default.Check, null, tint = c.accent) })
                            }
                        }
                    },
                )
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
                    Route.Home -> HomeScreen(onCategory = { push(Route.Cat(it)) }, onBrowse = { push(Route.Dir(FileOps.root)) })
                    Route.Tools -> ToolsScreen(
                        onImageToPdf = { pickImages.launch("image/*") },
                        onMerge = { pickMerge.launch("application/pdf") },
                        onSplit = { pickSplit.launch("application/pdf") },
                        onExtract = { pickArchive.launch("*/*") },
                    )
                    Route.Settings -> SettingsScreen()
                    else -> FilesList(
                        items = items, view = view,
                        onOpen = { item ->
                            if (item.isDir) push(Route.Dir(item.file))
                            else if (item.ext in ArchiveTool.supported) menuFor = item
                            else FileOps.open(ctx, item.file)
                        },
                        onMenu = { menuFor = it },
                    )
                }
            }
        }
    }

    // Long-press or three-dot menu.
    menuFor?.let { item ->
        ActionSheet(item, isArchive = item.ext in ArchiveTool.supported, onDismiss = { menuFor = null }, onAction = { key ->
            menuFor = null
            when (key) {
                "open" -> if (item.isDir) push(Route.Dir(item.file)) else FileOps.open(ctx, item.file)
                "share" -> FileOps.share(ctx, item.file)
                "rename" -> renameFor = item
                "copy" -> { Clipboard.set(listOf(item.file), false); say("Copied. Open a folder and tap paste") }
                "move" -> { Clipboard.set(listOf(item.file), true); say("Cut. Open a folder and tap paste") }
                "details" -> detailsFor = item
                "delete" -> deleteFor = item
                "extract" -> {
                    busy = "Extracting"
                    scope.launch {
                        val dest = ArchiveTool.extractTo(item.file)
                        val err = withContext(Dispatchers.IO) { ArchiveTool.extract(item.file, dest) }
                        busy = null
                        say(if (err == null) "Extracted to ${dest.name}" else "Failed: $err")
                        refresh++
                    }
                }
            }
        })
    }

    renameFor?.let { item ->
        RenameDialog(item, onDismiss = { renameFor = null }, onRename = { newName ->
            val r = FileOps.rename(item.file, newName)
            renameFor = null
            if (r == null) say("Name already used or invalid") else refresh++
        })
    }
    detailsFor?.let { item -> DetailsDialog(item) { detailsFor = null } }
    deleteFor?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            containerColor = c.surface,
            title = { Text("Delete ${item.name}?", color = c.text) },
            text = { Text("This cannot be undone.", color = c.muted) },
            confirmButton = { TextButton(onClick = {
                val ok = FileOps.delete(item.file)
                deleteFor = null
                say(if (ok) "Deleted" else "Could not delete")
                refresh++
            }) { Text("Delete", color = Color(0xFFFF453A)) } },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text("Cancel", color = c.muted) } },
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

@Composable
fun HomeScreen(onCategory: (Category) -> Unit, onBrowse: () -> Unit) {
    val c = LocalDragon.current
    val usage = remember { StorageStats.usage() }
    val tiles = listOf(
        Triple(Category.DOWNLOADS, "Downloads", Icons.Default.Download),
        Triple(Category.VIDEOS, "Videos", Icons.Default.VideoLibrary),
        Triple(Category.PHOTOS, "Photos", Icons.Default.PhotoLibrary),
        Triple(Category.DOCUMENTS, "Documents", Icons.Default.Description),
        Triple(Category.ARCHIVES, "Archives", Icons.Default.Archive),
        Triple(Category.OTHER, "Other", Icons.Default.MoreHoriz),
    )
    LazyVerticalGrid(columns = GridCells.Fixed(2), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DragonLogo(64.dp, c.text)
                    Spacer(Modifier.width(12.dp))
                    Text("Dragon Files", color = c.text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(Modifier.height(14.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface).padding(16.dp)) {
                    val used = usage.total - usage.free
                    Text("Storage  ${FileOps.fmtSize(used)} used of ${FileOps.fmtSize(usage.total)}", color = c.muted, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { if (usage.total == 0L) 0f else used.toFloat() / usage.total },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), color = c.accent,
                    )
                }
            }
        }
        items(tiles) { (cat, label, icon) ->
            Column(
                Modifier.clip(RoundedCornerShape(20.dp)).background(c.surface)
                    .clickable { onCategory(cat) }.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(icon, label, tint = c.accent, modifier = Modifier.size(40.dp))
                Spacer(Modifier.height(10.dp))
                Text(label, color = c.text, fontWeight = FontWeight.SemiBold)
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.accent)
                    .clickable { onBrowse() }.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Folder, null, tint = Color.Black, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Text("Browse all storage", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun FilesList(items: List<FileItem>, view: ViewMode, onOpen: (FileItem) -> Unit, onMenu: (FileItem) -> Unit) {
    val c = LocalDragon.current
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Nothing here", color = c.muted) }
        return
    }
    if (view == ViewMode.LIST) {
        LazyColumn { items(items, key = { it.file.path }) { FileRow(it, false, { onOpen(it) }, { onMenu(it) }, grid = false, preview = false) } }
    } else {
        val cells = if (view == ViewMode.GRID) GridCells.Adaptive(96.dp) else GridCells.Adaptive(140.dp)
        LazyVerticalGrid(columns = cells, contentPadding = PaddingValues(8.dp)) {
            items(items, key = { it.file.path }) { FileRow(it, false, { onOpen(it) }, { onMenu(it) }, grid = view == ViewMode.GRID, preview = view == ViewMode.PREVIEW) }
        }
    }
}

@Composable
fun ToolsScreen(onImageToPdf: () -> Unit, onMerge: () -> Unit, onSplit: () -> Unit, onExtract: () -> Unit) {
    val c = LocalDragon.current
    val tools = listOf(
        Triple("Image to PDF", "Pick photos, get one PDF", Icons.Default.Image) to onImageToPdf,
        Triple("Merge PDFs", "Join two or more PDFs", Icons.Default.CallMerge) to onMerge,
        Triple("Split PDF", "One PDF per page", Icons.Default.CallSplit) to onSplit,
        Triple("Extract archive", "zip, rar, 7z, tar, tar.gz", Icons.Default.Unarchive) to onExtract,
    )
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Utilities", color = c.text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(bottom = 6.dp)) }
        items(tools) { (info, action) ->
            val (title, sub, icon) = info
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.surface)
                    .clickable { action() }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = c.accent, modifier = Modifier.size(34.dp))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(title, color = c.text, fontWeight = FontWeight.SemiBold)
                    Text(sub, color = c.muted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun SettingsScreen() {
    val c = LocalDragon.current
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        ThemeChooser(
            theme = Prefs.themeName, accent = Prefs.accentName, animations = Prefs.animations,
            onChange = { t, a, anim -> Prefs.save(ctx, t, a, anim) },
        )
        Spacer(Modifier.weight(1f))
        Text("Dragon Files 1.0.0  ·  Rust engine", color = c.muted, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
    }
}
