package com.vaultspec.drive.ui

import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.vaultspec.drive.data.DeviceKind
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.vaultspec.drive.data.Files
import com.vaultspec.drive.data.Backup
import com.vaultspec.drive.data.DriveSession
import com.vaultspec.drive.data.Place
import com.vaultspec.drive.data.TransferState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.vaultspec.drive.core.Entry
import me.vaultspec.drive.core.Share
import java.io.File
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

// ─── The open drive ──────────────────────────────────────────────────────────

/** My files, folders and Trash for a signed-in drive. Names, thumbnails and files are decrypted here only. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesApp(live: DriveSession, incoming: List<Uri>, onIncomingHandled: () -> Unit, onSignOut: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val files = remember(live) { Files(live, context.applicationContext, scope) }
    DisposableEffect(files) { onDispose { files.close() } }
    BackHandler(enabled = files.search == null && (files.place == Place.Trash || files.path.isNotEmpty())) { files.up() }
    BackHandler(enabled = files.search != null) { files.closeSearch() }

    var grid by rememberSaveable { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Entry?>(null) }
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    var addOpen by remember { mutableStateOf(false) }
    var accountOpen by remember { mutableStateOf(false) }
    var backupOpen by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Entry?>(null) }
    var saving by remember { mutableStateOf<Entry?>(null) }
    /** The search match whose menu is open (its menu offers "Show in folder"). */
    var menuHit by remember { mutableStateOf<Files.Hit?>(null) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) files.upload(uris) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val e = saving; saving = null
        if (uri != null && e != null) files.saveTo(e, uri)
    }

    val layout = rememberLayout()
    // On a wide screen a file opens beside the list; back closes it first
    BackHandler(enabled = layout.twoPane && preview != null) { preview = null }
    // Going to another folder or place clears what's shown beside the list
    LaunchedEffect(files.place, files.path.size) { if (layout.twoPane) preview = null }
    val bar = layout.nav == Nav.Bar && files.place != Place.Trash
    val canAdd = files.target != null && files.search == null

    Row(Modifier.fillMaxSize().background(Palette.background)) {
        when (layout.nav) {
            Nav.Rail -> PlacesRail(files, canAdd, onNew = { addOpen = true })
            Nav.Sidebar -> PlacesSidebar(files, canAdd, onNew = { addOpen = true })
            Nav.Bar -> {}
        }
        val split = layout.split
        val shown = preview
        // The side pane: while a file is open, or always when a hinge splits the screen (so the list stays on one side)
        val pane = layout.twoPane && split != null && (shown != null || split.gap > 0f)
        Box(if (pane) Modifier.width(split!!.listWidth.dp).fillMaxHeight() else Modifier.weight(1f).fillMaxHeight()) {
            Column(Modifier.fillMaxSize()) {
                TopBar(files, grid, logo = layout.nav == Nav.Bar, onGrid = { grid = !grid }, onAccount = { accountOpen = true },
                       onEmptyTrash = { dialog = Dialog.EmptyTrash })
                if (!files.online) OfflineBanner { files.reconnect() }
                val target = files.target
                if (incoming.isNotEmpty() && target != null) {
                    IncomingBanner(incoming.size, if (target.id == files.live.root?.id) "My files" else target.name,
                        onUpload = { files.upload(incoming); onIncomingHandled() }, onDismiss = onIncomingHandled)
                }
                val selected = if (layout.twoPane) shown?.id else null
                if (files.search != null) Box(Modifier.weight(1f)) {
                    SearchResults(files, onOpen = { h -> if (h.entry.folder) files.openHit(h) else preview = h.entry },
                                  onMenu = { h -> menuHit = h; menuFor = h.entry })
                } else PullToRefreshBox(isRefreshing = files.loading && files.items.isNotEmpty(), onRefresh = { files.refresh() }, modifier = Modifier.weight(1f)) {
                    when {
                        files.items.isEmpty() && files.loading -> Loading()
                        files.items.isEmpty() && files.problem != null -> Problem(files.problem!!) { files.refresh() }
                        files.items.isEmpty() -> Empty(files.place, files.path.isNotEmpty())
                        grid -> Grid(files, selected, onOpen = { open(files, it) { preview = it } }, onMenu = { menuFor = it })
                        else -> ListOf(files, selected, onOpen = { open(files, it) { preview = it } }, onMenu = { menuFor = it })
                    }
                }
                Transfers(files, bottomBar = bar)
                if (bar) Places(files)
            }

            val bottom = transferInset(files) + if (bar) 80.dp else 0.dp
            if (layout.nav == Nav.Bar && canAdd) {
                Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = Space.lg, bottom = Space.lg + bottom)) {
                    PrimaryButton("New", Lucide.Plus, { addOpen = true }, tall = true)
                }
            }

            files.note?.let { n ->
                val lift = if (layout.nav == Nav.Bar) 88.dp else Space.lg
                Note(n, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = lift + bottom)) { files.note = null }
            }
        }
        if (pane) {
            // On a hinge the gap is the hinge itself; otherwise a hairline
            if (split!!.gap > 0f) Spacer(Modifier.width(split.gap.dp))
            else Box(Modifier.width(1.dp).fillMaxHeight().background(Palette.outline))
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (shown != null) PreviewBody(files, shown, inPane = true, tabletop = layout.tabletop, onDismiss = { preview = null },
                                               onOpenWith = { scope.launch { openWith(context, files, shown) } })
                else PaneHint()
            }
        }
    }

    if (addOpen) Sheet(onDismiss = { addOpen = false }) {
        SheetTitle("Add to ${files.target?.let { if (it.id == files.live.root?.id) "My files" else it.name } ?: ""}")
        SheetAction(Lucide.Upload, "Upload files") { addOpen = false; pick.launch(arrayOf("*/*")) }
        SheetAction(Lucide.FolderPlus, "New folder") { addOpen = false; dialog = Dialog.NewFolder }
    }

    menuFor?.let { e ->
        val hit = menuHit
        ItemMenu(files, e, inSearch = hit != null, onDismiss = { menuFor = null; menuHit = null }, onAction = { action ->
            menuFor = null; menuHit = null
            when (action) {
                ItemAction.ShowInFolder -> hit?.let { files.showInFolder(it) }
                ItemAction.Versions -> dialog = Dialog.Versions(e)
                ItemAction.Open -> if (hit != null && e.folder) files.openHit(hit) else open(files, e) { preview = it }
                ItemAction.OpenWith -> scope.launch { openWith(context, files, e) }
                ItemAction.Save -> { saving = e; save.launch(e.name) }
                ItemAction.Link -> dialog = Dialog.Link(e)
                ItemAction.ShareWith -> dialog = Dialog.ShareWith(e)
                ItemAction.Rename -> dialog = Dialog.Rename(e)
                ItemAction.Move -> dialog = Dialog.Move(e)
                ItemAction.Trash -> files.trash(e)
                ItemAction.Restore -> files.restore(e)
                ItemAction.Erase -> dialog = Dialog.Erase(e)
                ItemAction.KeepOffline -> files.makeOffline(e)
                ItemAction.RemoveOffline -> files.removeOffline(e)
                ItemAction.Leave -> dialog = Dialog.Leave(e)
            }
        })
    }

    when (val d = dialog) {
        Dialog.NewFolder -> NameDialog("New folder", "", "Make folder", onDismiss = { dialog = null }) { files.newFolder(it); dialog = null }
        is Dialog.Rename -> NameDialog("Rename", d.entry.name, "Rename", onDismiss = { dialog = null }) { files.rename(d.entry, it); dialog = null }
        is Dialog.Move -> MoveSheet(files, d.entry, onDismiss = { dialog = null }) { files.move(d.entry, it); dialog = null }
        is Dialog.Link -> LinkSheet(files, d.entry, onDismiss = { dialog = null })
        is Dialog.ShareWith -> ShareSheet(files, d.entry, onDismiss = { dialog = null })
        is Dialog.Versions -> VersionsSheet(files, d.entry, onDismiss = { dialog = null },
                                            onOpen = { v -> scope.launch { openVersionWith(context, files, d.entry, v) } })
        is Dialog.Leave -> AlertDialog(onDismissRequest = { dialog = null }, containerColor = Palette.raised,
            title = { Text("Leave ${d.entry.name}?") },
            text = { Text("It goes from Shared with me, and its copies on this ${DeviceKind.noun} are removed. ${files.sharedBy(d.entry) ?: "The owner"} keeps it, and can share it again.") },
            confirmButton = { TextButton(onClick = { files.leave(d.entry); dialog = null }) { Text("Leave", color = Palette.danger) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel", color = Palette.muted) } })
        is Dialog.Erase -> AlertDialog(onDismissRequest = { dialog = null }, containerColor = Palette.raised,
            title = { Text("Delete ${d.entry.name} forever?") },
            text = { Text(if (d.entry.folder) "The folder and everything in it are deleted, with every saved version. This can't be undone." else "The file and every saved version of it are deleted. This can't be undone.") },
            confirmButton = { TextButton(onClick = { files.erase(d.entry); dialog = null }) { Text("Delete forever", color = Palette.danger) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel", color = Palette.muted) } })
        Dialog.EmptyTrash -> AlertDialog(onDismissRequest = { dialog = null }, containerColor = Palette.raised,
            title = { Text("Empty Trash?") },
            text = { Text("Everything in Trash is deleted for good, with every saved version. This can't be undone.") },
            confirmButton = { TextButton(onClick = { files.emptyTrash(); dialog = null }) { Text("Empty Trash", color = Palette.danger) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel", color = Palette.muted) } })
        null -> {}
    }

    if (accountOpen) AccountSheet(files, onDismiss = { accountOpen = false }, onTrash = { accountOpen = false; files.show(Place.Trash) },
                                  onBackup = { accountOpen = false; backupOpen = true }, onSignOut = onSignOut)
    if (backupOpen) BackupSheet(files, onDismiss = { backupOpen = false })

    if (!layout.twoPane) preview?.let { e ->
        Preview(files, e, tabletop = layout.tabletop, onDismiss = { preview = null }, onOpenWith = { scope.launch { openWith(context, files, e) } })
    }
}

private sealed interface Dialog {
    data object NewFolder : Dialog
    class Rename(val entry: Entry) : Dialog
    class Move(val entry: Entry) : Dialog
    class Link(val entry: Entry) : Dialog
    class ShareWith(val entry: Entry) : Dialog
    class Leave(val entry: Entry) : Dialog
    class Versions(val entry: Entry) : Dialog
    class Erase(val entry: Entry) : Dialog
    data object EmptyTrash : Dialog
}

private enum class ItemAction { Open, OpenWith, Save, Link, ShareWith, Rename, Move, Trash, Restore, Erase, KeepOffline, RemoveOffline, Leave, Versions, ShowInFolder }

/** Folders open in place; images and text preview here; anything else goes to another app. */
private fun open(files: Files, e: Entry, preview: (Entry) -> Unit) {
    if (files.place == Place.Trash) return
    if (e.folder) files.open(e) else preview(e)
}

/** Decrypts into the app's private cache and hands another app a read-only content link to that copy. */
private suspend fun openWith(context: Context, files: Files, e: Entry) {
    val f = runCatching { files.decrypted(e) }.getOrElse { files.note = Files.Note(Files.say(it)); return }
    handOver(context, files, e, f)
}

/** The same for one saved version. */
private suspend fun openVersionWith(context: Context, files: Files, e: Entry, v: me.vaultspec.drive.core.FileVersion) {
    val f = runCatching { files.decryptedVersion(e, v) }.getOrElse { files.note = Files.Note(Files.say(it)); return }
    handOver(context, files, e, f)
}

private fun handOver(context: Context, files: Files, e: Entry, f: File) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, e.mediaType ?: "application/octet-stream").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(intent, "Open ${e.name}")) }
        .onFailure { files.note = Files.Note("No app on this ${DeviceKind.noun} opens this kind of file.") }
}

// ─── Top bar and breadcrumbs ─────────────────────────────────────────────────

@Composable
private fun TopBar(files: Files, grid: Boolean, logo: Boolean, onGrid: () -> Unit, onAccount: () -> Unit, onEmptyTrash: () -> Unit = {}) {
    val p = Palette
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = Space.lg).padding(top = Space.sm)) {
        if (files.search != null) { SearchBar(files); Spacer(Modifier.height(Space.sm)); return@Column }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val nested = files.place == Place.Trash || files.path.isNotEmpty()
            // With a rail or sidebar the logo is there instead
            if (nested) { IconAction(Lucide.ArrowLeft, "Back") { files.up() }; Spacer(Modifier.width(Space.sm)) }
            else if (logo) { Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { DriveLogo(30.dp) }; Spacer(Modifier.width(Space.sm)) }
            else Spacer(Modifier.width(Space.sm))
            Text(title(files), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                 modifier = Modifier.weight(1f).semantics { heading() })
            if (files.place != Place.Trash) IconAction(Lucide.Search, "Search ${files.searchScope ?: top(files.place)}") { files.openSearch() }
            else if (files.items.isNotEmpty() && files.online) TextButton(onClick = onEmptyTrash) { Text("Empty", color = Palette.danger) }
            IconAction(if (grid) Lucide.List else Lucide.Grid2x2, if (grid) "Show as list" else "Show as grid", onGrid)
            Spacer(Modifier.width(Space.xs))
            val name = files.live.account.username ?: files.live.account.active.firstOrNull() ?: ""
            Box(Modifier.size(40.dp).clip(Pill).background(avatarTone(name)).clickable(role = Role.Button, onClick = onAccount)
                    .semantics { contentDescription = "Account and storage" }, contentAlignment = Alignment.Center) {
                Text(initials(name, name), color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        }
        if (files.place != Place.Trash && files.path.size >= 2) {
            Row(Modifier.padding(top = Space.xs).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                Text(top(files.place), style = MaterialTheme.typography.labelMedium, color = p.muted, maxLines = 1,
                     modifier = Modifier.clip(Pill).clickable { files.jump(-1) }.padding(horizontal = 6.dp, vertical = 6.dp))
                files.path.forEachIndexed { i, f ->
                    Icon(Lucide.ChevronRight, null, Modifier.size(14.dp), tint = p.faint)
                    val last = i == files.path.lastIndex
                    Text(f.name, style = MaterialTheme.typography.labelMedium,
                         color = if (last) p.text else p.muted, maxLines = 1,
                         modifier = Modifier.clip(Pill).clickable(enabled = !last) { files.jump(i) }.padding(horizontal = 6.dp, vertical = 6.dp))
                }
            }
        }
        Spacer(Modifier.height(Space.sm))
    }
}

private fun title(files: Files) = when {
    files.place == Place.Trash -> "Trash"
    files.path.isEmpty() -> top(files.place)
    else -> files.path.last().name
}

private fun top(place: Place) = when (place) {
    Place.Files -> "My files"
    Place.Shared -> "Shared with me"
    Place.Offline -> "Offline"
    Place.Trash -> "Trash"
}

@Composable
internal fun IconAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(Pill).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = Palette.text)
    }
}

// ─── Lists ───────────────────────────────────────────────────────────────────

@Composable
private fun ListOf(files: Files, selected: String?, onOpen: (Entry) -> Unit, onMenu: (Entry) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Space.sm, end = Space.sm, bottom = 120.dp)) {
        items(files.items, key = { it.id }) { e -> Row(files, e, e.id == selected, onOpen, onMenu) }
    }
}

@Composable
private fun Row(files: Files, e: Entry, selected: Boolean, onOpen: (Entry) -> Unit, onMenu: (Entry) -> Unit) {
    val p = Palette
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(Radius.small))
            .background(if (selected) p.accent.copy(alpha = 0.14f) else Color.Transparent)
            .semantics { this.selected = selected }
            .clickable { if (files.place == Place.Trash) onMenu(e) else onOpen(e) }.padding(horizontal = Space.sm),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(p.surface), contentAlignment = Alignment.Center) {
            val bmp = thumbnail(files, e)
            if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else { val l = look(e); Icon(l.icon, null, Modifier.size(22.dp), tint = l.tint()) }
        }
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(e.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (files.links.containsKey(e.id)) { Icon(Lucide.Link2, "Has a link", Modifier.size(13.dp), tint = p.accentText); Spacer(Modifier.width(4.dp)) }
                if (files.place != Place.Offline && files.isOffline(e)) { Icon(Lucide.CircleCheck, "Available offline", Modifier.size(13.dp), tint = p.accentText); Spacer(Modifier.width(4.dp)) }
                Text(rowDetail(files, e), style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconAction(Lucide.EllipsisVertical, "More for ${e.name}") { onMenu(e) }
    }
}

@Composable
private fun Grid(files: Files, selected: String?, onOpen: (Entry) -> Unit, onMenu: (Entry) -> Unit) {
    val p = Palette
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Space.lg, end = Space.lg, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(Space.md), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        items(files.items, key = { it.id }) { e ->
            val on = e.id == selected
            Column(Modifier.clip(RoundedCornerShape(Radius.small))
                    .border(if (on) 2.dp else 1.dp, if (on) p.accent else p.outline, RoundedCornerShape(Radius.small))
                    .semantics { this.selected = on }
                    .clickable { if (files.place == Place.Trash) onMenu(e) else onOpen(e) }) {
                Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(p.surface), contentAlignment = Alignment.Center) {
                    val bmp = thumbnail(files, e)
                    if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else { val l = look(e); Icon(l.icon, null, Modifier.size(36.dp), tint = l.tint()) }
                }
                Row(Modifier.padding(start = Space.md), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = Space.sm)) {
                        Text(e.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(rowDetail(files, e), style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconAction(Lucide.EllipsisVertical, "More for ${e.name}") { onMenu(e) }
                }
            }
        }
    }
}

@Composable
private fun thumbnail(files: Files, e: Entry): Bitmap? {
    if (e.folder || !e.hasThumbnail) return null
    val bmp by produceState(files.cachedThumbnail(e), e.revisionId) { if (value == null) value = files.thumbnail(e) }
    return bmp
}

/** The line under a name: who shared it, where a kept file sits, or size and date. */
private fun rowDetail(files: Files, e: Entry): String {
    if (files.place == Place.Shared && files.path.isEmpty()) files.sharedBy(e)?.let { return "From $it" }
    if (files.place == Place.Offline) {
        files.keptPath(e)?.let { return "${bytes(e.size)} · in $it" }
        if (e.folder) return "Folder · ${bytes(e.size)} on this ${DeviceKind.noun}"
        return bytes(e.size)
    }
    return detail(e)
}

private fun detail(e: Entry): String {
    val date = whenText(e.modifiedMs ?: e.updatedMs ?: 0)
    return if (e.folder) date else "${bytes(e.size)} · $date"
}

/** Sizes the way the web writes them. */
fun bytes(n: Long): String {
    if (n < 1024) return "$n B"
    val units = listOf("KB", "MB", "GB", "TB")
    var v = n.toDouble(); var i = -1
    do { v /= 1024; i++ } while (v >= 1024 && i < units.lastIndex)
    val s = if (v >= 10) Math.round(v).toString() else String.format(java.util.Locale.ROOT, "%.1f", v).removeSuffix(".0")
    return "$s ${units[i]}"
}

private fun whenText(ms: Long): String {
    if (ms <= 0) return ""
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    return when {
        day == today -> DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))
        day.year == today.year -> day.format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))
        else -> day.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy"))
    }
}

/** The type icon and colour, as on the web (bits.tsx). */
private class Look(val icon: ImageVector, val color: Color?) {
    @Composable fun tint() = color ?: Palette.muted
}

@Composable
private fun look(e: Entry): Look {
    if (e.folder) return Look(Lucide.FolderClosed, if (Palette.dark) Color(0xFF45C4B0) else Color(0xFF13998A))
    val t = e.mediaType ?: ""
    return when {
        t.startsWith("image/") -> Look(Lucide.FileImage, Color(0xFFE07B39))
        t.startsWith("video/") -> Look(Lucide.FileVideo, Color(0xFF9B6DFF))
        t.startsWith("audio/") -> Look(Lucide.Music, Color(0xFFE2445C))
        t == "application/pdf" -> Look(Lucide.FileText, Color(0xFFE5484D))
        "spreadsheet" in t || "csv" in t -> Look(Lucide.FileSpreadsheet, Color(0xFF30A46C))
        "zip" in t || "compressed" in t -> Look(Lucide.FileArchive, Color(0xFFA18072))
        t.startsWith("text/") || "word" in t -> Look(Lucide.FileText, Color(0xFF3E8BFF))
        else -> Look(Lucide.File, null)
    }
}

// ─── Empty, loading, problems ────────────────────────────────────────────────

@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("Opening…", style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
    }
}

@Composable
private fun Problem(text: String, onRetry: () -> Unit) {
    CenterNote(Lucide.CloudOff, "Couldn't load this folder", text) {
        SecondaryButton("Try again", Lucide.RotateCw, onRetry)
    }
}

@Composable
private fun Empty(place: Place, nested: Boolean) {
    when {
        place == Place.Trash -> CenterNote(Lucide.Trash2, "Trash is empty", "Things you remove wait here for 30 days, then they're deleted for good.")
        place == Place.Shared && !nested -> CenterNote(Lucide.Users, "Nothing shared with you yet", "When someone shares a file or folder with your VaultSpec address, it shows up here.")
        place == Place.Offline && !nested -> CenterNote(Lucide.CloudOff, "Nothing kept on this ${DeviceKind.noun}", "Open a file's or folder's menu and choose Available offline. It stays encrypted here and opens without a connection.")
        nested -> CenterNote(Lucide.FolderClosed, "This folder is empty", "Tap New to upload files or make a folder here.")
        else -> CenterNote(Lucide.Lock, "Nothing here yet", "Files you upload are encrypted on this ${DeviceKind.noun} first. Only your devices can open them.")
    }
}

@Composable
private fun CenterNote(icon: ImageVector, title: String, text: String, action: @Composable () -> Unit = {}) {
    // A LazyColumn so pull to refresh still works on an empty folder
    LazyColumn(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        item {
            Column(Modifier.padding(Space.xxl), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(56.dp).clip(Pill).background(Palette.surface), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(24.dp), tint = Palette.accentText)
                }
                Spacer(Modifier.height(Space.lg))
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Space.xs))
                Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(Space.lg))
                action()
            }
        }
    }
}

@Composable
private fun IncomingBanner(count: Int, folder: String, onUpload: () -> Unit, onDismiss: () -> Unit) {
    val p = Palette
    Row(Modifier.padding(horizontal = Space.lg, vertical = Space.xs).fillMaxWidth().clip(RoundedCornerShape(Radius.small))
            .background(p.surface).border(1.dp, p.outline, RoundedCornerShape(Radius.small)).padding(start = Space.lg, end = Space.xs, top = Space.xs, bottom = Space.xs),
        verticalAlignment = Alignment.CenterVertically) {
        Text(if (count == 1) "1 shared file ready" else "$count shared files ready", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = onDismiss) { Text("Not now", color = p.muted) }
        TextButton(onClick = onUpload) { Text("Upload to $folder", color = p.accentText, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

// ─── Places ──────────────────────────────────────────────────────────────────

/** The three places, in the bottom bar, the rail and the sidebar. */
private val places = listOf(Triple(Place.Files, Lucide.FolderClosed, "My files"), Triple(Place.Shared, Lucide.Users, "Shared"),
                            Triple(Place.Offline, Lucide.CloudOff, "Offline"))

private fun go(files: Files, place: Place) { if (files.place == place) files.jump(-1) else files.show(place) }

/** My files, Shared with me and Offline, as on the web's sidebar: along the bottom on a phone. */
@Composable
private fun Places(files: Files) {
    val p = Palette
    Row(Modifier.fillMaxWidth().background(p.side).navigationBarsPadding().height(72.dp).padding(horizontal = Space.sm),
        verticalAlignment = Alignment.CenterVertically) {
        places.forEach { (place, icon, label) -> PlaceTab(files, place, icon, label, Modifier.weight(1f)) }
    }
}

/** One place as an icon over its label: the bottom bar and the rail. */
@Composable
private fun PlaceTab(files: Files, place: Place, icon: ImageVector, label: String, modifier: Modifier) {
    val p = Palette
    val on = files.place == place
    Column(modifier.clip(RoundedCornerShape(Radius.small))
            .clickable(role = Role.Tab) { go(files, place) }.padding(vertical = Space.sm)
            .semantics { contentDescription = label + if (on) ", selected" else "" },
        horizontalAlignment = Alignment.CenterHorizontally) {
        // The selected place is its icon and label in the accent colour, with no pill behind it
        Box(Modifier.padding(vertical = 4.dp)) {
            Icon(icon, null, Modifier.size(24.dp), tint = if (on) p.accentText else p.muted)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (on) p.accentText else p.muted,
             fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** Tablets and unfolded foldables: the places down the left, with New at the top where the thumb rests. */
@Composable
private fun PlacesRail(files: Files, canAdd: Boolean, onNew: () -> Unit) {
    val p = Palette
    // Scrolls when the window is short (a phone on its side in split screen)
    Column(Modifier.width(RAIL_WIDTH.dp).fillMaxHeight().background(p.side).statusBarsPadding().navigationBarsPadding()
               .verticalScroll(rememberScrollState()).padding(vertical = Space.md),
        horizontalAlignment = Alignment.CenterHorizontally) {
        DriveLogo(32.dp, label = "VaultSpec Drive")
        Spacer(Modifier.height(Space.lg))
        // New keeps its place when a folder can't take files (Shared, Offline), so the places below don't jump
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            if (canAdd) Box(Modifier.size(56.dp).clip(RoundedCornerShape(Radius.small)).background(ActionGradient)
                    .clickable(role = Role.Button, onClick = onNew).semantics { contentDescription = "New" },
                contentAlignment = Alignment.Center) { Icon(Lucide.Plus, null, Modifier.size(24.dp), tint = Color.White) }
        }
        Spacer(Modifier.height(Space.xl))
        places.forEach { (place, icon, label) ->
            PlaceTab(files, place, icon, label, Modifier.fillMaxWidth().padding(horizontal = Space.xs))
            Spacer(Modifier.height(Space.xs))
        }
    }
}

/** Wide screens: the web's sidebar, with labels, Trash and storage. */
@Composable
private fun PlacesSidebar(files: Files, canAdd: Boolean, onNew: () -> Unit) {
    val p = Palette
    Column(Modifier.width(SIDEBAR_WIDTH.dp).fillMaxHeight().background(p.side).statusBarsPadding().navigationBarsPadding()
               .padding(horizontal = Space.md, vertical = Space.md)) {
        Row(Modifier.padding(horizontal = Space.sm).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            DriveLogo(32.dp)
            Spacer(Modifier.width(Space.md))
            Text("VaultSpec Drive", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(Space.xl))
        Box(Modifier.fillMaxWidth().height(56.dp)) {
            if (canAdd) PrimaryButton("New", Lucide.Plus, onNew, Modifier.fillMaxWidth(), tall = true)
        }
        Spacer(Modifier.height(Space.lg))
        val rows = places.map { (place, icon, label) -> Triple(place, icon, if (place == Place.Shared) "Shared with me" else label) } +
                   Triple(Place.Trash, Lucide.Trash2, "Trash")
        rows.forEach { (place, icon, label) ->
            val on = files.place == place
            // As in the bottom bar: the selected place in the accent colour, no fill behind it
            Row(Modifier.fillMaxWidth().height(48.dp).clip(Pill)
                    .clickable(role = Role.Tab) { go(files, place) }.padding(horizontal = Space.lg)
                    .semantics { contentDescription = label + if (on) ", selected" else "" },
                verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(20.dp), tint = if (on) p.accentText else p.muted)
                Spacer(Modifier.width(Space.md))
                Text(label, style = MaterialTheme.typography.bodyLarge, color = if (on) p.accentText else p.body,
                     fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
            Spacer(Modifier.height(2.dp))
        }
        Spacer(Modifier.weight(1f))
        files.storage?.let { st ->
            Column(Modifier.padding(horizontal = Space.sm, vertical = Space.sm)) {
                val frac = if (st.limit > 0) (st.used.toFloat() / st.limit).coerceIn(0f, 1f) else 0f
                LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(Pill),
                                        color = if (frac > 0.9f) p.danger else p.accent, trackColor = p.outline, drawStopIndicator = {})
                Spacer(Modifier.height(Space.sm))
                Text("${bytes(st.used)} of ${bytes(st.limit)} used", style = MaterialTheme.typography.bodySmall, color = p.muted)
            }
        }
    }
}

/** The side pane before a file is picked, when it's held open by a hinge. */
@Composable
private fun PaneHint() {
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), contentAlignment = Alignment.Center) {
        CenterNote(Lucide.Eye, "Pick a file to see it here", "Photos and text open on this side; the list stays on the other.")
    }
}

@Composable
private fun OfflineBanner(onRetry: () -> Unit) {
    val p = Palette
    Row(Modifier.padding(horizontal = Space.lg, vertical = Space.xs).fillMaxWidth().clip(RoundedCornerShape(Radius.small))
            .background(p.surface).padding(start = Space.lg, end = Space.xs, top = Space.xs, bottom = Space.xs),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Lucide.CloudOff, null, Modifier.size(16.dp), tint = p.muted)
        Spacer(Modifier.width(Space.sm))
        Text("Offline. Files kept on this ${DeviceKind.noun} still open.", style = MaterialTheme.typography.bodySmall, color = p.muted, modifier = Modifier.weight(1f))
        TextButton(onClick = onRetry) { Text("Try again", color = p.accentText) }
    }
}

// ─── Transfers and notes ─────────────────────────────────────────────────────

private fun transferInset(files: Files) = (files.transfers.size.coerceAtMost(3) * 56).dp

@Composable
private fun Transfers(files: Files, bottomBar: Boolean) {
    if (files.transfers.isEmpty()) return
    val p = Palette
    Column(Modifier.fillMaxWidth().background(p.surface).then(if (bottomBar) Modifier else Modifier.navigationBarsPadding()).padding(vertical = Space.xs)) {
        files.transfers.take(3).forEach { t -> TransferRow(t) { files.dismiss(t) } }
        if (files.transfers.size > 3) Text("and ${files.transfers.size - 3} more", style = MaterialTheme.typography.bodySmall, color = p.muted,
                                           modifier = Modifier.padding(horizontal = Space.lg))
    }
}

@Composable
private fun TransferRow(t: TransferState, onCancel: () -> Unit) {
    val p = Palette
    Row(Modifier.fillMaxWidth().height(56.dp).padding(start = Space.lg, end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (t.upload) Lucide.Upload else Lucide.Download, null, Modifier.size(18.dp), tint = if (t.failed != null) p.danger else p.accentText)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (t.failed != null) Text(t.failed!!, style = MaterialTheme.typography.bodySmall, color = p.danger, maxLines = 1, overflow = TextOverflow.Ellipsis)
            else {
                Spacer(Modifier.height(6.dp))
                val frac = if (t.total > 0) (t.done.toFloat() / t.total).coerceIn(0f, 1f) else 0f
                LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(Pill), color = p.accent, trackColor = p.outline,
                                        drawStopIndicator = {})
            }
        }
        IconAction(Lucide.X, if (t.failed != null) "Dismiss" else "Cancel ${if (t.upload) "upload" else "download"}", onCancel)
    }
}

@Composable
private fun Note(note: Files.Note, modifier: Modifier, onDone: () -> Unit) {
    LaunchedEffect(note) { delay(if (note.undo != null) 6000 else 3500); onDone() }
    val p = Palette
    Row(modifier.padding(horizontal = Space.lg).clip(Pill).background(if (p.dark) p.raised else Color(0xFF1B1D24))
            .padding(start = Space.lg, end = Space.xs).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(note.text, color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
             modifier = Modifier.weight(1f, fill = false).padding(end = Space.sm))
        if (note.undo != null) TextButton(onClick = { note.undo.invoke(); onDone() }) { Text("Undo", color = Color(0xFF45D7BD)) }
        else Spacer(Modifier.width(Space.sm))
    }
}

// ─── Sheets ──────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(onDismiss: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.raised) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = Space.lg), content = content)
    }
}

@Composable
private fun SheetTitle(text: String, sub: String? = null) {
    Column(Modifier.padding(horizontal = Space.xl).padding(bottom = Space.sm)) {
        Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = Palette.muted)
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, danger: Boolean = false, trailing: String? = null, onClick: () -> Unit) {
    val ink = if (danger) Palette.danger else Palette.text
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = Space.xl),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = ink)
        Spacer(Modifier.width(Space.lg))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = ink, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
    }
}

@Composable
private fun ItemMenu(files: Files, e: Entry, inSearch: Boolean = false, onDismiss: () -> Unit, onAction: (ItemAction) -> Unit) {
    Sheet(onDismiss) {
        SheetTitle(e.name, if (inSearch) detail(e) else rowDetail(files, e))
        if (inSearch && files.place != Place.Offline) SheetAction(Lucide.FolderInput, "Show in folder") { onAction(ItemAction.ShowInFolder) }
        if (files.place == Place.Trash) {
            SheetAction(Lucide.RotateCcw, "Restore") { onAction(ItemAction.Restore) }
            SheetAction(Lucide.Trash2, "Delete forever", danger = true) { onAction(ItemAction.Erase) }
            return@Sheet
        }
        if (e.folder) SheetAction(Lucide.FolderClosed, "Open") { onAction(ItemAction.Open) }
        else {
            SheetAction(Lucide.Eye, "Preview") { onAction(ItemAction.Open) }
            SheetAction(Lucide.Share2, "Open in another app") { onAction(ItemAction.OpenWith) }
            SheetAction(Lucide.Download, "Save a copy") { onAction(ItemAction.Save) }
            if (files.online && (files.place == Place.Files || files.place == Place.Shared)) SheetAction(Lucide.History, "Versions") { onAction(ItemAction.Versions) }
        }
        val insidePin = files.place == Place.Offline && files.path.isNotEmpty()
        when {
            files.isPinned(e) -> SheetAction(Lucide.CloudOff, "Remove from this ${DeviceKind.noun}") { onAction(ItemAction.RemoveOffline) }
            !insidePin && files.online && !(files.place != Place.Offline && files.isOffline(e)) ->
                SheetAction(Lucide.CircleCheck, "Available offline") { onAction(ItemAction.KeepOffline) }
        }
        if (files.place == Place.Shared) {
            if (files.role == "edit") SheetAction(Lucide.Pencil, "Rename") { onAction(ItemAction.Rename) }
            if (files.path.isEmpty()) SheetAction(Lucide.LogOut, "Leave", danger = true) { onAction(ItemAction.Leave) }
            return@Sheet
        }
        if (files.place != Place.Files) return@Sheet
        SheetAction(Lucide.Link2, if (files.links.containsKey(e.id)) "Link" else "Get a link") { onAction(ItemAction.Link) }
        SheetAction(Lucide.Users, "Share with a VaultSpec address") { onAction(ItemAction.ShareWith) }
        SheetAction(Lucide.Pencil, "Rename") { onAction(ItemAction.Rename) }
        SheetAction(Lucide.FolderInput, "Move to…") { onAction(ItemAction.Move) }
        SheetAction(Lucide.Trash2, "Move to Trash", danger = true) { onAction(ItemAction.Trash) }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, action: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val ok = name.isNotBlank() && '/' !in name && name.trim() != initial
    AlertDialog(onDismissRequest = onDismiss, containerColor = Palette.raised,
        title = { Text(title) },
        text = { Input(name, { name = it.take(255) }, placeholder = "Name", label = "Name") },
        confirmButton = { TextButton(onClick = { if (ok) onDone(name) }, enabled = ok) { Text(action, color = if (ok) Palette.accentText else Palette.faint) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Palette.muted) } })
}

/** Picks a folder, starting at My files; the item itself and folders inside it can't be chosen. */
@Composable
private fun MoveSheet(files: Files, e: Entry, onDismiss: () -> Unit, onMove: (Entry) -> Unit) {
    val trail = remember { androidx.compose.runtime.mutableStateListOf(files.live.root!!) }
    val here = trail.last()
    val folders by produceState<List<Entry>?>(null, here.id) { value = runCatching { files.foldersIn(here.id) }.getOrDefault(emptyList()) }
    Sheet(onDismiss) {
        SheetTitle("Move ${e.name}", if (trail.size == 1) "My files" else trail.drop(1).joinToString(" / ") { it.name })
        if (trail.size > 1) SheetAction(Lucide.FolderUp, "Up one folder") { trail.removeAt(trail.lastIndex) }
        LazyColumn(Modifier.heightIn(max = 360.dp)) {
            items(folders.orEmpty().filter { it.id != e.id }, key = { it.id }) { f ->
                SheetAction(Lucide.FolderClosed, f.name) { trail.add(f) }
            }
        }
        if (folders?.isEmpty() == true) Text("No folders here", style = MaterialTheme.typography.bodyMedium, color = Palette.muted,
                                              modifier = Modifier.padding(horizontal = Space.xl, vertical = Space.md))
        Spacer(Modifier.height(Space.md))
        val same = here.id == e.parentId
        PrimaryButton(if (same) "Already here" else "Move here", null, { if (!same) onMove(here) },
                      Modifier.padding(horizontal = Space.xl).fillMaxWidth(), enabled = !same)
    }
}

@Composable
private fun LinkSheet(files: Files, e: Entry, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(files.links[e.id]?.url) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    Sheet(onDismiss) {
        SheetTitle(if (url == null) "Get a link" else "Link to ${e.name}")
        Column(Modifier.padding(horizontal = Space.xl)) {
            Text("Anyone with the link can open ${if (e.folder) "this folder" else "this file"}. The key is in the part of the link after #, which never reaches VaultSpec's servers.",
                 style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
            Spacer(Modifier.height(Space.lg))
            if (url == null) {
                Input(password, { password = it }, placeholder = "Password (optional)", secret = true, label = "Link password")
                Spacer(Modifier.height(Space.md))
                PrimaryButton(if (busy) "Making the link…" else "Make link", Lucide.Link2, {
                    if (busy) return@PrimaryButton
                    busy = true; error = null
                    scope.launch {
                        runCatching { files.linkFor(e, password.ifEmpty { null }) }.onSuccess { url = it }.onFailure { error = Files.say(it) }
                        busy = false
                    }
                }, Modifier.fillMaxWidth())
            } else {
                Text(url!!, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                     modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.small)).background(Palette.surface).padding(Space.md))
                Spacer(Modifier.height(Space.md))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    SecondaryButton("Copy", Lucide.Copy, { copy(context, url!!); files.note = Files.Note("Link copied") }, Modifier.weight(1f))
                    SecondaryButton("Share", Lucide.Share2, {
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), null))
                    }, Modifier.weight(1f))
                }
                Spacer(Modifier.height(Space.sm))
                SecondaryButton("Remove link", Lucide.X, {
                    scope.launch { runCatching { files.removeLink(e) }.onSuccess { onDismiss(); files.note = Files.Note("Link removed") }.onFailure { error = Files.say(it) } }
                }, Modifier.fillMaxWidth(), danger = true)
            }
            error?.let { Spacer(Modifier.height(Space.sm)); Text(it, color = Palette.danger, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun ShareSheet(files: Files, e: Entry, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var edit by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val ok = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(address.trim())
    Sheet(onDismiss) {
        SheetTitle("Share ${e.name}")
        Column(Modifier.padding(horizontal = Space.xl)) {
            Text("The key is sealed to their VaultSpec address on this ${DeviceKind.noun}. They see it under Shared with me.",
                 style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
            Spacer(Modifier.height(Space.lg))
            Input(address, { address = it.trim() }, placeholder = "name@vaultspec.me", type = androidx.compose.ui.text.input.KeyboardType.Email, label = "VaultSpec address")
            Spacer(Modifier.height(Space.md))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Can edit", style = MaterialTheme.typography.bodyLarge)
                    Text(if (edit) "They can add, rename and replace files" else "They can view and download", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
                }
                Switch(edit, { edit = it }, colors = SwitchDefaults.colors(checkedTrackColor = Palette.accent))
            }
            Spacer(Modifier.height(Space.lg))
            PeopleList(files, e)
            PrimaryButton(if (busy) "Sharing…" else "Share", Lucide.Users, {
                if (!ok || busy) return@PrimaryButton
                busy = true; error = null
                scope.launch {
                    runCatching { files.shareWith(e, address.trim().lowercase(), edit) }
                        .onSuccess { onDismiss(); files.note = Files.Note("Shared with ${address.trim()}") }
                        .onFailure { error = Files.say(it) }
                    busy = false
                }
            }, Modifier.fillMaxWidth(), enabled = ok)
            error?.let { Spacer(Modifier.height(Space.sm)); Text(it, color = Palette.danger, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** Who it's shared with now: change what each can do, or remove them (which gives it new keys). */
@Composable
private fun PeopleList(files: Files, e: Entry) {
    val scope = rememberCoroutineScope()
    var people by remember(e.id) { mutableStateOf<List<Share>?>(null) }
    var working by remember(e.id) { mutableStateOf<String?>(null) }
    var error by remember(e.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(e.id) { people = runCatching { files.people(e) }.getOrDefault(emptyList()) }
    val list = people ?: return
    if (list.isEmpty()) return
    Text("Shared with", style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(Space.xs))
    list.forEach { s ->
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.address, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (working == s.id) "Giving it new keys…" else if (s.role == "edit") "Can edit" else "Can view",
                     style = MaterialTheme.typography.bodySmall, color = Palette.muted)
            }
            Switch(s.role == "edit", { on ->
                if (working != null) return@Switch
                working = s.id; error = null
                scope.launch {
                    runCatching { files.setRole(s, on) }.onSuccess { people = list.map { if (it.id == s.id) it.copy(role = if (on) "edit" else "view") else it } }
                        .onFailure { error = Files.say(it) }
                    working = null
                }
            }, enabled = working == null, colors = SwitchDefaults.colors(checkedTrackColor = Palette.accent),
               modifier = Modifier.semantics { contentDescription = "${s.address} can edit" })
            IconButton(onClick = {
                if (working != null) return@IconButton
                working = s.id; error = null
                scope.launch {
                    runCatching { files.unshare(s) }.onSuccess { people = list - s; files.note = Files.Note("Stopped sharing with ${s.address}") }
                        .onFailure { error = Files.say(it) }
                    working = null
                }
            }, enabled = working == null, modifier = Modifier.semantics { contentDescription = "Stop sharing with ${s.address}" }) {
                Icon(Lucide.X, null, Modifier.size(18.dp), tint = Palette.muted)
            }
        }
    }
    error?.let { Text(it, color = Palette.danger, style = MaterialTheme.typography.bodySmall) }
    Spacer(Modifier.height(Space.lg))
}

@Composable
private fun AccountSheet(files: Files, onDismiss: () -> Unit, onTrash: () -> Unit, onBackup: () -> Unit, onSignOut: () -> Unit) {
    val p = Palette
    var confirm by remember { mutableStateOf(false) }
    Sheet(onDismiss) {
        val a = files.live.account
        SheetTitle(a.username ?: a.active.firstOrNull() ?: "", a.active.firstOrNull()?.takeIf { a.username != null })
        files.storage?.let { s ->
            Column(Modifier.padding(horizontal = Space.xl, vertical = Space.sm)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Storage", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Text("${bytes(s.used)} of ${bytes(s.limit)}", style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
                Spacer(Modifier.height(Space.sm))
                val frac = if (s.limit > 0) (s.used.toFloat() / s.limit).coerceIn(0f, 1f) else 0f
                LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(Pill),
                                        color = if (frac > 0.9f) p.danger else p.accent, trackColor = p.outline, drawStopIndicator = {})
                Spacer(Modifier.height(Space.xs))
                Text("Shared with Mail. Trash and older versions count too.", style = MaterialTheme.typography.bodySmall, color = p.muted)
            }
            Spacer(Modifier.height(Space.sm))
        }
        SheetAction(Lucide.ImageUp, "Photo backup", trailing = if (files.backupOn) "On" else "Off", onClick = onBackup)
        SheetAction(Lucide.Trash2, "Trash", onClick = onTrash)
        ThemeRow()
        val context = LocalContext.current
        SheetAction(Lucide.Info, "Privacy policy") { openPage(context, "https://vaultspec.me/privacy/") }
        // Deleting the account (Drive, Mail, Pass and Authenticator together) happens on VaultSpec's own page, signed in
        SheetAction(Lucide.User, "Delete your VaultSpec account") { openPage(context, "https://api.vaultspec.in/v1/account/delete") }
        SheetAction(Lucide.LogOut, "Sign out of this ${DeviceKind.noun}", danger = true) { confirm = true }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, containerColor = p.raised,
        title = { Text("Sign out?") },
        text = { Text("Your keys and the copies kept on this ${DeviceKind.noun} are erased. Your files stay in your drive.") },
        confirmButton = { TextButton(onClick = { confirm = false; onDismiss(); onSignOut() }) { Text("Sign out", color = p.danger) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel", color = p.muted) } })
}

/** Photo backup: on or off, its two conditions, and what it's doing. */
@Composable
private fun BackupSheet(files: Files, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val device = files.live.device
    var mobileData by remember { mutableStateOf(device.backupMobileData) }
    var charging by remember { mutableStateOf(device.backupCharging) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val runs by androidx.work.WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(Backup.RUN)
        .collectAsState(initial = emptyList())
    val count = remember(runs) { Backup.count(context) }

    val permissions = if (android.os.Build.VERSION.SDK_INT >= 33)
        arrayOf(android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_VIDEO, android.Manifest.permission.POST_NOTIFICATIONS)
    else arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val photos = if (android.os.Build.VERSION.SDK_INT >= 33) granted[android.Manifest.permission.READ_MEDIA_IMAGES] == true
                     else granted[android.Manifest.permission.READ_EXTERNAL_STORAGE] == true
        if (!photos) { busy = false; error = "Photo backup needs access to all photos and videos. You can allow it in the ${DeviceKind.noun}'s settings."; return@rememberLauncherForActivityResult }
        scope.launch { error = files.turnOnBackup(); busy = false }
    }

    Sheet(onDismiss) {
        SheetTitle("Photo backup")
        Column(Modifier.padding(horizontal = Space.xl)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Back up photos and videos", style = MaterialTheme.typography.bodyLarge)
                    Text(backupStatus(files.backupOn, runs.firstOrNull(), count, device.backupProblem, mobileData, charging),
                         style = MaterialTheme.typography.bodySmall, color = Palette.muted)
                }
                Switch(files.backupOn || busy, enabled = !busy, onCheckedChange = { on ->
                    error = null
                    if (on) { busy = true; ask.launch(permissions) } else files.turnOffBackup()
                }, colors = SwitchDefaults.colors(checkedTrackColor = Palette.accent))
            }
            Spacer(Modifier.height(Space.md))
            Text("Photos and videos from the camera go into ${Backup.FOLDER} in My files, encrypted on this ${DeviceKind.noun} first, at full quality.",
                 style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
            Spacer(Modifier.height(Space.sm))
            Text("So backup can run while Drive is locked, this ${DeviceKind.noun} keeps the ${Backup.FOLDER} key and your signing key in its secure hardware. They open only ${Backup.FOLDER}, not the rest of your drive or your mail. Turning backup off deletes them.",
                 style = MaterialTheme.typography.bodySmall, color = Palette.muted)
            error?.let { Spacer(Modifier.height(Space.sm)); Text(it, color = Palette.danger, style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(Space.lg))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Use mobile data", style = MaterialTheme.typography.bodyLarge)
                    Text(if (mobileData) "Backs up on any connection" else "Waits for Wi-Fi", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
                }
                Switch(mobileData, { mobileData = it; files.backupSettings(mobileData = it) }, colors = SwitchDefaults.colors(checkedTrackColor = Palette.accent))
            }
            Spacer(Modifier.height(Space.md))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Only while charging", style = MaterialTheme.typography.bodyLarge)
                    Text(if (charging) "Waits until the ${DeviceKind.noun} is charging" else "Backs up on battery too", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
                }
                Switch(charging, { charging = it; files.backupSettings(charging = it) }, colors = SwitchDefaults.colors(checkedTrackColor = Palette.accent))
            }
        }
    }
}

private fun backupStatus(on: Boolean, run: androidx.work.WorkInfo?, count: Int, problem: String?, mobileData: Boolean, charging: Boolean): String {
    if (!on) return if (count > 0) "Off · $count backed up from this ${DeviceKind.noun}" else "Off"
    if (problem != null) return problem
    val backedUp = if (count == 1) "1 photo or video backed up" else "$count photos and videos backed up"
    return when (run?.state) {
        androidx.work.WorkInfo.State.RUNNING -> {
            val total = run.progress.getInt("total", 0)
            if (total > 0) "Backing up ${minOf(run.progress.getInt("done", 0) + 1, total)} of $total" else "Checking for new photos…"
        }
        androidx.work.WorkInfo.State.ENQUEUED, androidx.work.WorkInfo.State.BLOCKED -> when {
            charging && !mobileData -> "Waiting for Wi-Fi and charging"
            charging -> "Waiting to charge"
            !mobileData -> "Waiting for Wi-Fi"
            else -> "Waiting for a connection"
        }
        else -> "Up to date · $backedUp"
    }
}

@Composable
private fun ThemeRow() {
    val context = LocalContext.current
    val choice = Appearance.mode(context).value
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = Space.xl), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (Palette.dark) Lucide.Moon else Lucide.Sun, null, Modifier.size(20.dp), tint = Palette.text)
        Spacer(Modifier.width(Space.lg))
        Text("Theme", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        listOf(Appearance.SYSTEM to "Auto", Appearance.LIGHT to "Light", Appearance.DARK to "Dark").forEach { (v, label) ->
            val on = choice == v
            Text(label, style = MaterialTheme.typography.labelMedium, color = if (on) Palette.onAccent else Palette.muted,
                 modifier = Modifier.padding(start = 4.dp).clip(Pill).background(if (on) Palette.accent else Color.Transparent)
                     .clickable(role = Role.RadioButton) { Appearance.set(context, v) }.padding(horizontal = 10.dp, vertical = 6.dp))
        }
    }
}

// ─── Preview ─────────────────────────────────────────────────────────────────

/** Images and short text files show here, decrypted into memory; anything else offers another app. Full screen on a phone. */
@Composable
private fun Preview(files: Files, e: Entry, tabletop: Hinge?, onDismiss: () -> Unit, onOpenWith: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // The dialog's window otherwise starts below the status bar, which pushes the photo off centre: make it cover
        // the whole screen, behind the bars, as the activity does
        val window = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        androidx.compose.runtime.SideEffect {
            window?.let { w ->
                w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false)
                w.attributes = w.attributes.apply {
                    layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    // From Android 11 a dialog window keeps clear of the status bar on its own; the content pads instead
                    if (android.os.Build.VERSION.SDK_INT >= 30) { fitInsetsTypes = 0; fitInsetsSides = 0 }
                }
            }
        }
        PreviewBody(files, e, inPane = false, tabletop = tabletop, onDismiss = onDismiss, onOpenWith = onOpenWith)
    }
}

/**
 * The preview itself: full screen ([inPane] false, photos on black) or beside the list. Half open on a table, a photo
 * stays above the fold with its name and the open button below it.
 */
@Composable
private fun PreviewBody(files: Files, e: Entry, inPane: Boolean, tabletop: Hinge?, onDismiss: () -> Unit, onOpenWith: () -> Unit) {
    val t = e.mediaType ?: ""
    val image = t.startsWith("image/") && t != "image/svg+xml"
    val text = t.startsWith("text/") || t == "application/json"
    val dark = image && !inPane
    class Failed(val text: String)
    val content by produceState<Any?>(null, e.id) {
        value = runCatching {
            val f = files.decrypted(e)
            withContext(Dispatchers.IO) {
                when {
                    image -> decodeScaled(f)
                    text -> f.inputStream().use { String(it.readNBytes(256 * 1024)) }
                    else -> f
                }
            }
        }.getOrElse { Failed(Files.say(it)) }
    }
    val quiet = if (dark) Color.White.copy(alpha = 0.7f) else Palette.muted
    Column(Modifier.fillMaxSize().background(if (dark) Color.Black else Palette.background).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.runtime.CompositionLocalProvider(LocalDriveColors provides if (dark) DarkColors else Palette) {
                IconAction(Lucide.X, "Close", onDismiss)
                Text(e.name, style = MaterialTheme.typography.titleMedium, color = if (dark) Color.White else Palette.text,
                     maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = Space.sm))
                IconAction(Lucide.Share2, "Open in another app", onOpenWith)
            }
        }
        var areaTop by remember { mutableStateOf(0f) }
        var areaHeight by remember { mutableStateOf(0f) }
        val density = androidx.compose.ui.platform.LocalDensity.current
        Box(Modifier.fillMaxSize().onGloballyPositioned { areaTop = it.positionInWindow().y; areaHeight = it.size.height.toFloat() },
            contentAlignment = Alignment.Center) {
            val fold = if (content is Bitmap) tabletopSplit(tabletop, areaTop, areaHeight) else null
            when (val c = content) {
                null -> Text("Decrypting…", color = quiet)
                is Bitmap -> if (fold != null) Column(Modifier.fillMaxSize()) {
                    with(density) {
                        Image(c.asImageBitmap(), e.name, Modifier.fillMaxWidth().height(fold.first.toDp()), contentScale = ContentScale.Fit)
                        Spacer(Modifier.height(fold.second.toDp()))
                    }
                    Column(Modifier.fillMaxWidth().weight(1f).padding(Space.xl), horizontalAlignment = Alignment.CenterHorizontally,
                           verticalArrangement = Arrangement.Center) {
                        Text(e.name, style = MaterialTheme.typography.titleMedium, color = if (dark) Color.White else Palette.text,
                             maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${bytes(e.size)} · ${c.width} × ${c.height}", style = MaterialTheme.typography.bodySmall, color = quiet)
                        Spacer(Modifier.height(Space.lg))
                        PrimaryButton("Open in another app", Lucide.Share2, onOpenWith)
                    }
                } else Image(c.asImageBitmap(), e.name, Modifier.fillMaxSize().padding(if (inPane) Space.lg else 0.dp), contentScale = ContentScale.Fit)
                is Failed -> Text(c.text, color = quiet, modifier = Modifier.padding(Space.xl))
                is String -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = Space.lg)) {
                    item { Text(c, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)) }
                }
                is File -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(Space.xl)) {
                    val l = look(e)
                    Icon(l.icon, null, Modifier.size(56.dp), tint = l.tint())
                    Spacer(Modifier.height(Space.lg))
                    Text(e.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(bytes(e.size), style = MaterialTheme.typography.bodySmall, color = Palette.muted)
                    Spacer(Modifier.height(Space.xl))
                    PrimaryButton("Open in another app", Lucide.Share2, onOpenWith)
                }
            }
        }
    }
}

/** Decodes a photo no bigger than the screen needs, turned the way the camera meant. */
private fun decodeScaled(f: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2048) sample *= 2
    val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val rotation = runCatching { androidx.exifinterface.media.ExifInterface(f.path).rotationDegrees }.getOrDefault(0)
    if (rotation == 0) return bmp
    return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(rotation.toFloat()) }, true)
}

private fun openPage(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
}

private fun copy(context: Context, text: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Link", text))
}

// ─── Search ──────────────────────────────────────────────────────────────────

/** Replaces the top bar while searching: back, the field, and clear. */
@Composable
private fun SearchBar(files: Files) {
    val p = Palette
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val q = files.search.orEmpty()
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconAction(Lucide.ArrowLeft, "Close search") { files.closeSearch() }
        Spacer(Modifier.width(Space.xs))
        val shape = Pill
        Row(Modifier.weight(1f).heightIn(min = 44.dp).clip(shape).background(p.surface).border(1.dp, p.outline, shape).padding(start = Space.lg),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Lucide.Search, null, Modifier.size(16.dp), tint = p.muted)
            Spacer(Modifier.width(Space.sm))
            Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                val style = MaterialTheme.typography.bodyLarge.copy(color = p.text)
                if (q.isEmpty()) Text("Search ${files.searchScope ?: top(files.place)}", style = style.copy(color = p.faint), maxLines = 1)
                androidx.compose.foundation.text.BasicTextField(q, { files.searchFor(it.take(200)) }, singleLine = true, textStyle = style,
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(p.accentText),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { keyboard?.hide() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Search ${files.searchScope ?: top(files.place)}" })
            }
            if (q.isNotEmpty()) IconAction(Lucide.X, "Clear search") { files.searchFor("") } else Spacer(Modifier.width(Space.sm))
        }
    }
}

@Composable
private fun SearchResults(files: Files, onOpen: (Files.Hit) -> Unit, onMenu: (Files.Hit) -> Unit) {
    val p = Palette
    val q = files.search.orEmpty().trim()
    Column(Modifier.fillMaxSize()) {
        // What the search is doing: names are matched here, after decrypting them, so the phone reads each folder
        if (q.isNotEmpty() && files.place != Place.Offline) {
            val status = when {
                files.searching -> "Looking through folders on this ${DeviceKind.noun}… ${files.foldersRead} read"
                files.searchCapped -> "Stopped after ${files.foldersRead} folders. Open a folder and search from there to go deeper."
                files.foldersRead == 0 -> null
                else -> "Searched ${files.foldersRead} ${if (files.foldersRead == 1) "folder" else "folders"}"
            }
            if (status != null) Row(Modifier.padding(horizontal = Space.xl, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                Text(status, style = MaterialTheme.typography.bodySmall, color = p.muted, modifier = Modifier.weight(1f))
            }
            if (files.searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = Space.xl).height(2.dp),
                                                         color = p.accent, trackColor = p.surface)
        }
        when {
            q.isEmpty() -> CenterNote(Lucide.Search, "Search by name",
                "Names are encrypted, so they're matched on this ${DeviceKind.noun} after it decrypts them. Nothing you type is sent to VaultSpec.")
            files.hits.isEmpty() && !files.searching -> CenterNote(Lucide.Search, "No names match",
                if (!files.online && files.place != Place.Offline) "You're offline. Search Offline for files kept on this ${DeviceKind.noun}." else "Try fewer letters, or another place.")
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Space.sm, end = Space.sm, bottom = 120.dp)) {
                items(files.hits, key = { it.entry.id }) { h -> HitRow(files, h, onOpen, onMenu) }
            }
        }
    }
}

@Composable
private fun HitRow(files: Files, h: Files.Hit, onOpen: (Files.Hit) -> Unit, onMenu: (Files.Hit) -> Unit) {
    val p = Palette
    val e = h.entry
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(Radius.small)).clickable { onOpen(h) }.padding(horizontal = Space.sm),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(p.surface), contentAlignment = Alignment.Center) {
            val bmp = thumbnail(files, e)
            if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else { val l = look(e); Icon(l.icon, null, Modifier.size(22.dp), tint = l.tint()) }
        }
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(highlighted(e.name, files.search.orEmpty().trim()), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val where = when {
                files.place == Place.Offline -> files.live.offline.files.find { it.id == e.id }?.path?.joinToString(" / ")?.takeIf { it.isNotEmpty() }
                else -> h.where.takeIf { it.isNotEmpty() }
            } ?: top(files.place)
            Text("in $where", style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconAction(Lucide.EllipsisVertical, "More for ${e.name}") { onMenu(h) }
    }
}

/** The name with the matched part in the accent colour (matching ignores case and accents, like the search). */
@Composable
private fun highlighted(name: String, q: String): androidx.compose.ui.text.AnnotatedString {
    val accent = Palette.accentText
    return androidx.compose.ui.text.buildAnnotatedString {
        append(name)
        if (q.isEmpty()) return@buildAnnotatedString
        // Fold each character on its own so positions line up with the name as shown
        val folded = name.map { Files.fold(it.toString()).ifEmpty { it.toString() }.first() }.joinToString("")
        val at = folded.indexOf(Files.fold(q))
        if (at >= 0 && at + q.length <= name.length) addStyle(androidx.compose.ui.text.SpanStyle(color = accent, fontWeight = FontWeight.SemiBold), at, at + q.length)
    }
}

// ─── Versions ────────────────────────────────────────────────────────────────

/** A file's saved versions: open one, make an older one current, delete one, or upload a new version. */
@Composable
private fun VersionsSheet(files: Files, e: Entry, onDismiss: () -> Unit, onOpen: (me.vaultspec.drive.core.FileVersion) -> Unit) {
    val p = Palette
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<me.vaultspec.drive.core.FileVersion>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<me.vaultspec.drive.core.FileVersion?>(null) }
    val load: () -> Unit = {
        scope.launch {
            runCatching { files.versions(e) }.onSuccess { list = it; error = null }.onFailure { error = Files.say(it) }
        }
    }
    LaunchedEffect(e.id) { load() }
    val pickVersion = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) files.uploadVersion(e, uri) { load() }
    }
    val canEdit = files.canEdit(e)
    Sheet(onDismiss) {
        SheetTitle("Versions of ${e.name}", "Each upload with the same name, or a new version from here, is kept. The 25 newest stay.")
        when {
            error != null -> Text(error!!, style = MaterialTheme.typography.bodyMedium, color = p.danger,
                                  modifier = Modifier.padding(horizontal = Space.xl, vertical = Space.md))
            list == null -> Box(Modifier.fillMaxWidth().padding(Space.xl), contentAlignment = Alignment.Center) { Loading() }
            else -> LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(list!!, key = { it.id }) { v ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(role = Role.Button) { onOpen(v) }.padding(start = Space.xl, end = Space.sm),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (v.current) Lucide.CircleCheck else Lucide.History, null, Modifier.size(20.dp), tint = if (v.current) p.accentText else p.muted)
                        Spacer(Modifier.width(Space.lg))
                        Column(Modifier.weight(1f)) {
                            Text(Files.shortWhen(v.committedAt) + if (v.current) " · current" else "", style = MaterialTheme.typography.bodyLarge,
                                 fontWeight = if (v.current) FontWeight.SemiBold else null)
                            val by = v.author?.let { if (it in files.live.account.active) "you" else it }
                            Text(listOfNotNull("${bytes(v.size)} encrypted", by?.let { "by $it" }).joinToString(" · "),
                                 style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconAction(Lucide.Eye, "Open the version from ${Files.shortWhen(v.committedAt)}") { onOpen(v) }
                        if (!v.current && canEdit) IconAction(Lucide.RotateCcw, "Make the version from ${Files.shortWhen(v.committedAt)} current") {
                            files.restoreVersion(e, v) { load() }
                        }
                        if (!v.current && files.canDeleteVersions(e)) IconAction(Lucide.Trash2, "Delete the version from ${Files.shortWhen(v.committedAt)}") { deleting = v }
                    }
                }
            }
        }
        if (canEdit) {
            Spacer(Modifier.height(Space.md))
            PrimaryButton("Upload a new version", Lucide.Upload, { pickVersion.launch(arrayOf("*/*")) },
                          Modifier.padding(horizontal = Space.xl).fillMaxWidth())
        }
    }
    deleting?.let { v ->
        AlertDialog(onDismissRequest = { deleting = null }, containerColor = Palette.raised,
            title = { Text("Delete this version?") },
            text = { Text("The version of ${e.name} from ${Files.shortWhen(v.committedAt)} is deleted for good, and its storage is freed. The current version stays.") },
            confirmButton = { TextButton(onClick = { files.deleteVersion(e, v) { load() }; deleting = null }) { Text("Delete", color = Palette.danger) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel", color = Palette.muted) } })
    }
}
