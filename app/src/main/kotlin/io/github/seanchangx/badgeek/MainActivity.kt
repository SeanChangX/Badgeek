package io.github.seanchangx.badgeek

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.seanchangx.badgeek.data.AppSettings
import io.github.seanchangx.badgeek.ui.screens.ConnectSheet
import io.github.seanchangx.badgeek.ui.screens.CreateAction
import io.github.seanchangx.badgeek.ui.screens.DiagnosticsScreen
import io.github.seanchangx.badgeek.ui.screens.EditorScreen
import io.github.seanchangx.badgeek.ui.screens.HomeScreen
import io.github.seanchangx.badgeek.ui.screens.SettingsScreen
import io.github.seanchangx.badgeek.ui.screens.AppearanceScreen
import io.github.seanchangx.badgeek.ui.screens.BatchScreen
import io.github.seanchangx.badgeek.ui.screens.TextScreen
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import io.github.seanchangx.badgeek.ui.screens.failureText
import io.github.seanchangx.badgeek.ui.theme.BadgeekTheme
import java.io.File

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.isNavigationBarContrastEnforced = false
        setContent {
            val vm: BadgeViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val s = settings ?: return@setContent
            val wide = calculateWindowSizeClass(this).widthSizeClass != WindowWidthSizeClass.Compact
            BadgeekTheme(mode = s.themeMode, color = s.baseColor, dynamic = s.dynamicColor) {
                App(vm, s, wide)
            }
        }
    }
}

private const val MAX_BATCH = 20
private val sheetRoutes = setOf("editor", "batch", "text")

private val BLE_PERMISSIONS = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

@Composable
private fun App(vm: BadgeViewModel, settings: AppSettings, wide: Boolean) {
    val ctx = LocalContext.current
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val link by vm.linkState.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val editor by vm.editor.collectAsStateWithLifecycle()
    val found by vm.found.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val outcome by vm.outcome.collectAsStateWithLifecycle()
    var showConnect by rememberSaveable { mutableStateOf(false) }
    val remembered = vm.rememberedDevice() != null
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    fun hasBlePermission() = settings.demoBadge ||
        BLE_PERMISSIONS.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }

    val enableBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (vm.isBluetoothOn()) { showConnect = true; vm.startScan() }
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.all { it }) {
            if (vm.isBluetoothOn()) { showConnect = true; vm.startScan() }
            else enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }
    }

    fun beginConnect() {
        when {
            !hasBlePermission() -> askPermission.launch(BLE_PERMISSIONS)
            !vm.isBluetoothOn() -> enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            else -> { showConnect = true; vm.startScan() }
        }
    }

    fun openEditor(uri: Uri?) {
        uri ?: return
        vm.open(uri)
        nav.navigate("editor") { launchSingleTop = true }
    }

    // Several photos go to the batch screen; one goes straight to the editor.
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_BATCH)) { uris ->
        when {
            uris.size == 1 -> openEditor(uris.single())
            uris.size > 1 -> { vm.openBatch(uris); nav.navigate("batch") { launchSingleTop = true } }
        }
    }
    val pickMotion = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { openEditor(it) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) openEditor(cameraUri) }

    LaunchedEffect(settings.demoBadge, settings.lastDeviceAddress) {
        if (hasBlePermission() && vm.isBluetoothOn()) vm.reconnectLast()
    }

    // Backup of the recents to a file the user picks (Storage Access Framework), and back.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val res = androidx.compose.ui.platform.LocalResources.current
    fun toast(text: String) = android.widget.Toast.makeText(ctx, text, android.widget.Toast.LENGTH_SHORT).show()
    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val n = runCatching { ctx.contentResolver.openOutputStream(uri)?.use { vm.exportHistory(it) } }.getOrNull()
            toast(if (n != null) res.getQuantityString(R.plurals.backup_exported, n, n) else res.getString(R.string.backup_failed))
        }
    }
    val importBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val n = runCatching { ctx.contentResolver.openInputStream(uri)?.use { vm.importHistory(it) } }.getOrNull()
            toast(if (n != null) res.getQuantityString(R.plurals.backup_imported, n, n) else res.getString(R.string.backup_failed))
        }
    }

    val addFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch { if (!vm.importFont(uri)) toast(res.getString(R.string.text_font_invalid)) }
    }

    val sentText = stringResource(R.string.send_done)
    val batchSentText = (outcome as? SendOutcome.BatchSent)?.let { androidx.compose.ui.res.pluralStringResource(R.plurals.batch_sent, it.count, it.count) }
    val failText = (outcome as? SendOutcome.Failed)?.let { failureText(it.failure) }
    val cancelledText = stringResource(R.string.send_cancelled)
    LaunchedEffect(outcome) {
        when (outcome) {
            SendOutcome.Sent -> snackbar.showSnackbar(sentText)
            is SendOutcome.BatchSent -> snackbar.showSnackbar(batchSentText.orEmpty())
            is SendOutcome.Failed -> snackbar.showSnackbar(failText.orEmpty())
            SendOutcome.Cancelled -> snackbar.showSnackbar(cancelledText)
            null -> Unit
        }
        if (outcome != null) vm.consumeOutcome()
    }

    val batch by vm.batch.collectAsStateWithLifecycle()
    NavHost(
        nav, startDestination = "home",
        // Same motion as InkTag: Material shared-axis X for pushed screens, the editor rises from below.
        enterTransition = {
            if (targetState.destination.route in sheetRoutes) slideInVertically(tween(240)) { it / 10 } + fadeIn(tween(140))
            else slideInHorizontally(tween(240)) { it / 10 } + fadeIn(tween(140))
        },
        exitTransition = { fadeOut(tween(90)) },
        popEnterTransition = { fadeIn(tween(140)) },
        popExitTransition = {
            if (initialState.destination.route in sheetRoutes) slideOutVertically(tween(200)) { it / 10 } + fadeOut(tween(140))
            else slideOutHorizontally(tween(200)) { it / 10 } + fadeOut(tween(140))
        },
        // Back gesture: the page follows the finger off to the side (same as InkTag) instead of
        // the library's default shrinking card, which then vanished at the end.
        // The page follows the finger: swiped from the left edge it leaves to the right, from the
        // right edge to the left, and the screen below eases in from the other side.
        predictivePopEnterTransition = { edge -> slideInHorizontally { if (edge == androidx.activity.BackEventCompat.EDGE_RIGHT) it / 8 else -it / 8 } },
        predictivePopExitTransition = { edge -> slideOutHorizontally { if (edge == androidx.activity.BackEventCompat.EDGE_RIGHT) -it else it } },
    ) {
        composable("home") {
            HomeScreen(
                link = link,
                remembered = remembered,
                history = history,
                thumbnail = vm::thumbnail,
                snackbar = snackbar,
                onConnect = ::beginConnect,
                onRetry = { vm.reconnectLast() },
                nickname = settings.nickname,
                demo = settings.demoBadge,
                onRename = vm::renameCurrent,
                onDisconnect = vm::disconnect,
                onCreate = { action ->
                    when (action) {
                        CreateAction.Photo -> pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        CreateAction.Motion -> pickMotion.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                        CreateAction.Text -> nav.navigate("text") { launchSingleTop = true }
                        CreateAction.Camera -> {
                            val dir = File(ctx.cacheDir, "capture").apply { mkdirs() }
                            val file = File(dir, "photo.jpg")
                            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
                            cameraUri = uri
                            takePhoto.launch(uri)
                        }
                    }
                },
                onResend = vm::resend,
                onDelete = vm::deleteHistory,
                onShare = { shareHistory(ctx, it) },
                onSettings = { nav.navigate("settings") },
                wide = wide,
            )
        }
        composable("editor") {
            EditorScreen(
                state = editor,
                link = link,
                remembered = remembered,
                highQuality = settings.highQuality,
                wide = wide,
                onCrop = vm::updateCrop,
                onClip = vm::updateClip,
                onTimeline = vm::timeline,
                onHighQuality = { vm.setHighQuality(it) },
                onSend = vm::sendEditor,
                onCancelSend = vm::cancelSend,
                onConnect = ::beginConnect,
                onClose = { vm.closeEditor(); nav.popBackStack() },
            )
            LaunchedEffect(editor) {
                if (editor is EditorState.Empty && nav.currentDestination?.route == "editor") nav.popBackStack()
            }
        }
        composable("settings") {
            SettingsScreen(
                settings = settings,
                onHighQuality = { vm.setHighQuality(it) },
                onDemo = { vm.setDemoBadge(it) },
                onRename = vm::rename,
                onForget = vm::forget,
                onAppearance = { nav.navigate("appearance") },
                onDiagnostics = { nav.navigate("diagnostics") },
                recentCount = history.size,
                onExport = { exportBackup.launch("badgeek-recents-${java.time.LocalDate.now()}.zip") },
                onImport = { importBackup.launch(arrayOf("application/zip", "application/octet-stream")) },
                onBack = { nav.popBackStack() },
            )
        }
        composable("appearance") {
            AppearanceScreen(
                settings = settings,
                onTheme = { vm.setTheme(it) },
                onAccent = { vm.setAccent(it) },
                onCustom = { vm.setCustomColor(it) },
                onDynamic = { vm.setDynamicColor(it) },
                onIcon = { vm.setAppIcon(it) },
                onBack = { nav.popBackStack() },
            )
        }
        composable("text") {
            val spec by vm.text.collectAsStateWithLifecycle()
            val frames by vm.textFrames.collectAsStateWithLifecycle()
            val fonts by vm.fonts.collectAsStateWithLifecycle()
            TextScreen(
                spec = spec,
                frames = frames,
                link = link,
                remembered = remembered,
                onChange = vm::updateText,
                onSend = { vm.sendText { nav.popBackStack() } },
                onCancelSend = vm::cancelSend,
                onConnect = ::beginConnect,
                onClose = { nav.popBackStack() },
                fonts = fonts,
                onAddFont = { addFont.launch(arrayOf("font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf", "application/x-font-otf", "application/vnd.ms-opentype", "application/octet-stream")) },
                onRemoveFont = vm::removeFont,
            )
        }
        composable("batch") {
            BatchScreen(
                state = batch,
                link = link,
                remembered = remembered,
                onCrop = vm::updateBatchCrop,
                onRemove = vm::removeBatchItem,
                onMove = vm::moveBatchItem,
                onSlideshow = vm::setSlideshow,
                onInterval = vm::setSlideshowInterval,
                onSend = vm::sendBatch,
                onCancelSend = vm::cancelSend,
                onConnect = ::beginConnect,
                onClose = { vm.closeBatch(); nav.popBackStack() },
            )
            LaunchedEffect(batch) {
                if (batch is BatchState.Empty && nav.currentDestination?.route == "batch") nav.popBackStack()
            }
        }
        composable("diagnostics") { DiagnosticsScreen(onBack = { nav.popBackStack() }) }
    }

    if (showConnect) {
        ConnectSheet(
            scanning = scanning,
            found = found,
            nameOf = settings::nameOf,
            onPick = { showConnect = false; vm.connect(it) },
            onRescan = { vm.startScan() },
            onDismiss = { showConnect = false; vm.stopScan() },
        )
    }
}

/** Shares the pictures of [items] (for an animation, its middle frame) through the system share sheet. */
private fun shareHistory(ctx: android.content.Context, items: List<io.github.seanchangx.badgeek.data.HistoryItem>) {
    val uris = ArrayList(items.filter { it.thumbnail.isFile }.map { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", it.thumbnail) })
    if (uris.isEmpty()) return
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    }
    send.setType("image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, null))
}
