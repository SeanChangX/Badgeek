package io.github.seanchangx.badgeek.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.seanchangx.badgeek.R
import io.github.seanchangx.badgeek.ble.BadgeDevice
import io.github.seanchangx.badgeek.ble.LinkFailure
import io.github.seanchangx.badgeek.ble.LinkState
import io.github.seanchangx.badgeek.data.HistoryItem
import io.github.seanchangx.badgeek.protocol.BadgePolicy
import io.github.seanchangx.badgeek.protocol.DeviceInfo
import android.graphics.Bitmap

enum class CreateAction { Photo, Camera, Motion, Text }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    link: LinkState,
    remembered: Boolean,
    history: List<HistoryItem>,
    thumbnail: (HistoryItem) -> Bitmap?,
    snackbar: SnackbarHostState,
    onConnect: () -> Unit,
    onRetry: () -> Unit,
    nickname: String?,
    demo: Boolean,
    onRename: (String) -> Unit,
    onDisconnect: () -> Unit,
    onCreate: (CreateAction) -> Unit,
    onResend: (HistoryItem) -> Unit,
    onDelete: (List<HistoryItem>) -> Unit,
    onShare: (List<HistoryItem>) -> Unit,
    onSettings: () -> Unit,
    wide: Boolean,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    // Google Photos-style selection: long-press starts it, taps then add or remove items.
    var selectedIds by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val selected = history.filter { it.id in selectedIds }
    val selecting = selected.isNotEmpty()
    var confirmDelete by remember { mutableStateOf<List<HistoryItem>?>(null) }
    androidx.activity.compose.BackHandler(enabled = selecting) { selectedIds = emptyList() }
    fun toggle(item: HistoryItem) {
        selectedIds = if (item.id in selectedIds) selectedIds - item.id else selectedIds + item.id
    }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            if (selecting) {
                androidx.compose.material3.TopAppBar(
                    title = { Text(pluralStringResource(R.plurals.selection_count, selected.size, selected.size)) },
                    navigationIcon = { IconButton(onClick = { selectedIds = emptyList() }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_close)) } },
                    actions = {
                        if (selected.size < history.size) {
                            IconButton(onClick = { selectedIds = history.map { it.id } }) { Icon(Icons.Outlined.SelectAll, stringResource(R.string.selection_all)) }
                        }
                        IconButton(onClick = { onShare(selected) }) { Icon(Icons.Outlined.Share, stringResource(R.string.action_share)) }
                        IconButton(onClick = { confirmDelete = selected }) { Icon(Icons.Outlined.Delete, stringResource(R.string.history_delete)) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                )
            } else {
                LargeTopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    actions = {
                        IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings_title)) }
                    },
                    scrollBehavior = scroll,
                    // The bar keeps the page colour when content scrolls under it, so the badge
                    // card's rounded corners don't show a lighter band behind them.
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background,
                    ),
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val columns = if (wide) GridCells.Adaptive(132.dp) else GridCells.Adaptive(104.dp)
        LazyVerticalGrid(
            columns = columns,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        BadgeCard(link, remembered, if (demo) stringResource(R.string.connect_demo_name) else nickname, onConnect, onRetry, onRename, onDisconnect, Modifier.weight(1f))
                        CreateSection(link, onCreate, Modifier.weight(1f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        BadgeCard(link, remembered, if (demo) stringResource(R.string.connect_demo_name) else nickname, onConnect, onRetry, onRename, onDisconnect, Modifier.fillMaxWidth())
                        CreateSection(link, onCreate, Modifier.fillMaxWidth())
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle(stringResource(R.string.home_recent), Modifier.weight(1f))
                    if (history.isNotEmpty()) Text(
                        stringResource(R.string.home_recent_count, history.size, io.github.seanchangx.badgeek.data.HistoryRepository.MAX_ITEMS),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 4.dp, bottom = 2.dp),
                    )
                }
            }
            if (history.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(R.string.home_recent_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            items(history, key = { it.id }) { item ->
                val bmp = remember(item.id) { thumbnail(item) }
                val label = stringResource(if (item.frameCount > 1) R.string.history_item_animation else R.string.history_item_picture)
                var menu by remember { mutableStateOf(false) }
                val canSend = link is LinkState.Ready || remembered
                val isSelected = item.id in selectedIds
                // Selected items shrink a little and show a check, as in Google Photos.
                val inset by androidx.compose.animation.core.animateDpAsState(if (isSelected) 10.dp else 0.dp, label = "inset")
                Box(Modifier.aspectRatio(1f)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(inset)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .combinedClickable(
                                onClickLabel = label, role = Role.Button,
                                onLongClick = { toggle(item) },
                            ) { if (selecting) toggle(item) else menu = true },
                    ) {
                        bmp?.let { Image(it.asImageBitmap(), label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        if (item.frameCount > 1) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f),
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                            ) {
                                Text(
                                    pluralStringResource(R.plurals.frames, item.frameCount, item.frameCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = androidx.compose.ui.graphics.Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    if (selecting) {
                        Icon(
                            if (isSelected) Icons.Rounded.CheckCircle else Icons.Outlined.Circle, null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.TopStart).size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
                        )
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.history_send_again)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Send, null) },
                            enabled = canSend,
                            onClick = { menu = false; onResend(item) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_share)) },
                            leadingIcon = { Icon(Icons.Outlined.Share, null) },
                            onClick = { menu = false; onShare(listOf(item)) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.selection_select)) },
                            leadingIcon = { Icon(Icons.Outlined.CheckCircle, null) },
                            onClick = { menu = false; toggle(item) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.history_delete)) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                            onClick = { menu = false; onDelete(listOf(item)) },
                        )
                    }
                }
            }
        }
    }
    confirmDelete?.let { items ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(pluralStringResource(R.plurals.history_delete_title, items.size, items.size)) },
            text = { Text(stringResource(R.string.history_delete_body)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = null; selectedIds = emptyList(); onDelete(items) }) {
                    Text(stringResource(R.string.history_delete_action), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        )
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier.padding(start = 4.dp, bottom = 2.dp))
}

@Composable
private fun BadgeCard(
    link: LinkState,
    remembered: Boolean,
    nickname: String?,
    onConnect: () -> Unit,
    onRetry: () -> Unit,
    onRename: (String) -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_monochrome),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        // The glyph sits in a 108dp adaptive-icon canvas; draw it large so the dots fill the disc.
                        modifier = Modifier.requiredSize(96.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title(link, remembered, nickname), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        subtitle(link, remembered),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (link is LinkState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (link is LinkState.Ready || remembered) {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.badge_more)) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.badge_rename)) },
                                leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                                onClick = { menu = false; renaming = true },
                            )
                            if (link is LinkState.Ready) DropdownMenuItem(
                                text = { Text(stringResource(R.string.badge_disconnect)) },
                                leadingIcon = { Icon(Icons.Outlined.LinkOff, null) },
                                onClick = { menu = false; onDisconnect() },
                            )
                        }
                    }
                }
            }
            when (link) {
                is LinkState.Idle -> {
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.AutoMirrored.Rounded.BluetoothSearching, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.badge_connect))
                    }
                }
                is LinkState.Connecting -> {
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                is LinkState.Ready -> link.info?.let { StorageLine(it) }
                is LinkState.Sending -> {
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(progress = { link.progress }, modifier = Modifier.fillMaxWidth(), gapSize = 0.dp, drawStopIndicator = {})
                }
                is LinkState.Failed -> {
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = onRetry, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.badge_retry)) }
                        TextButton(onClick = onConnect, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.badge_choose_other)) }
                    }
                }
            }
        }
    }
    if (renaming) {
        RenameDialog(nickname.orEmpty(), onDismiss = { renaming = false }, onConfirm = { onRename(it); renaming = false })
    }
}

@Composable
private fun StorageLine(info: DeviceInfo) {
    val total = info.totalSpaceKb ?: return
    val free = info.freeSpaceKb ?: return
    if (total <= 0) return
    val used = ((total - free).toFloat() / total).coerceIn(0f, 1f)
    Spacer(Modifier.height(16.dp))
    LinearProgressIndicator(progress = { used }, modifier = Modifier.fillMaxWidth(), gapSize = 0.dp, drawStopIndicator = {})
    Spacer(Modifier.height(6.dp))
    Text(
        stringResource(R.string.badge_storage, (100 - used * 100).toInt()),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun title(link: LinkState, remembered: Boolean, nickname: String?): String {
    // The badge's own devname is an activation ID, not a name; show the nickname or "E-Badge".
    val known = nickname ?: BadgePolicy.ADVERTISED_NAME
    return when (link) {
        is LinkState.Idle -> if (remembered) known else stringResource(R.string.badge_none)
        is LinkState.Connecting, is LinkState.Ready, is LinkState.Sending -> known
        is LinkState.Failed -> if (link.device != null) known else stringResource(R.string.badge_none)
    }
}

@Composable
private fun subtitle(link: LinkState, remembered: Boolean): String = when (link) {
    is LinkState.Idle -> stringResource(if (remembered) R.string.badge_remembered_hint else R.string.badge_none_hint)
    is LinkState.Connecting -> stringResource(R.string.badge_connecting)
    is LinkState.Ready -> stringResource(R.string.badge_connected)
    is LinkState.Sending -> stringResource(R.string.badge_sending, (link.progress * 100).toInt())
    is LinkState.Failed -> failureText(link.failure)
}

@Composable
fun failureText(f: LinkFailure): String = stringResource(
    when (f) {
        LinkFailure.BluetoothOff -> R.string.fail_bluetooth_off
        LinkFailure.PermissionMissing -> R.string.fail_permission
        LinkFailure.NotFound -> R.string.fail_not_found
        LinkFailure.ConnectFailed, LinkFailure.Timeout -> R.string.fail_connect
        LinkFailure.ServiceMissing -> R.string.fail_not_badge
        LinkFailure.Disconnected -> R.string.fail_disconnected
        LinkFailure.WriteFailed -> R.string.fail_write
        LinkFailure.NoSpace -> R.string.fail_no_space
    },
)

@Composable
private fun CreateSection(link: LinkState, onCreate: (CreateAction) -> Unit, modifier: Modifier) {
    Column(modifier) {
        SectionTitle(stringResource(R.string.home_create))
        Spacer(Modifier.height(8.dp))
        // Two by two, icon beside the label, so four kinds fit any width without wrapping.
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CreateTile(Icons.Outlined.PhotoLibrary, stringResource(R.string.create_photo), Modifier.weight(1f)) { onCreate(CreateAction.Photo) }
                CreateTile(Icons.Outlined.PhotoCamera, stringResource(R.string.create_camera), Modifier.weight(1f)) { onCreate(CreateAction.Camera) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CreateTile(Icons.Outlined.Movie, stringResource(R.string.create_motion), Modifier.weight(1f)) { onCreate(CreateAction.Motion) }
                CreateTile(Icons.Outlined.TextFields, stringResource(R.string.create_text), Modifier.weight(1f)) { onCreate(CreateAction.Text) }
            }
        }
        if (link !is LinkState.Ready && link !is LinkState.Sending) {
            Text(
                stringResource(R.string.home_create_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
            )
        }
    }
}

@Composable
private fun CreateTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.width(12.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun RenameDialog(current: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit, title: String? = null, onForget: (() -> Unit)? = null) {
    var text by rememberSaveable { mutableStateOf(current) }
    val valid = text.length <= 24
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title ?: stringResource(R.string.badge_rename)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(24) },
                singleLine = true,
                label = { Text(stringResource(R.string.badge_name)) },
                placeholder = { Text(BadgePolicy.ADVERTISED_NAME) },
                supportingText = { Text(stringResource(R.string.badge_rename_hint)) },
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }, enabled = valid) { Text(stringResource(R.string.action_save)) } },
        dismissButton = {
            Row {
                if (onForget != null) TextButton(onClick = onForget) { Text(stringResource(R.string.settings_forget_action), color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
    )
}

/** Bottom sheet that lists badges found while scanning. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectSheet(
    scanning: Boolean,
    found: List<BadgeDevice>,
    nameOf: (String) -> String?,
    onPick: (BadgeDevice) -> Unit,
    onRescan: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.connect_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (scanning) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.connect_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            if (found.isEmpty() && !scanning) {
                Text(stringResource(R.string.connect_none), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
                Text(
                    stringResource(R.string.connect_none_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
            }
            // Every badge advertises "E-Badge", so tell them apart by the name given in the app,
            // else by the end of the Bluetooth address. Badges you know come first.
            found.sortedWith(compareBy<BadgeDevice>({ nameOf(it.address) == null }, { -(it.rssi ?: -127) })).forEach { d ->
                val known = nameOf(d.address)
                val label = when {
                    d.demo -> d.name
                    known != null -> known
                    else -> "${d.name} · ${d.address.takeLast(5).replace(":", "")}"
                }
                ListItem(
                    onClick = { onPick(d) },
                    supportingContent = { Text(if (d.demo) stringResource(R.string.connect_demo) else d.address) },
                    leadingContent = { Icon(Icons.Rounded.Bluetooth, null, tint = MaterialTheme.colorScheme.primary) },
                    trailingContent = { d.rssi?.let { Text(signalText(it), style = MaterialTheme.typography.labelMedium) } },
                    colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    modifier = Modifier.clip(MaterialTheme.shapes.medium),
                ) { Text(label) }
            }
            if (!scanning) {
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(onClick = onRescan, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.connect_rescan)) }
            }
        }
    }
}

@Composable
private fun signalText(rssi: Int): String = stringResource(
    when {
        rssi >= -60 -> R.string.signal_strong
        rssi >= -78 -> R.string.signal_ok
        else -> R.string.signal_weak
    },
)

