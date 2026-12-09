package io.github.seanchangx.badgeek

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.seanchangx.badgeek.ble.BadgeDevice
import io.github.seanchangx.badgeek.ble.BadgeLink
import io.github.seanchangx.badgeek.ble.DemoBadgeLink
import io.github.seanchangx.badgeek.ble.Diagnostics
import io.github.seanchangx.badgeek.ble.LinkException
import io.github.seanchangx.badgeek.ble.LinkFailure
import io.github.seanchangx.badgeek.ble.LinkState
import io.github.seanchangx.badgeek.data.AppSettings
import io.github.seanchangx.badgeek.data.HistoryItem
import io.github.seanchangx.badgeek.media.Crop
import io.github.seanchangx.badgeek.media.EncodedMedia
import io.github.seanchangx.badgeek.media.SourceMedia
import io.github.seanchangx.badgeek.protocol.BadgePolicy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Editor session for one picked file. */
sealed interface EditorState {
    data object Empty : EditorState
    data object Loading : EditorState
    data class Editing(val source: SourceMedia, val crop: Crop = Crop(), val estimate: Estimate? = null, val busy: Boolean = false) : EditorState
    data class Failed(val reason: String) : EditorState
}

data class Estimate(val bytes: Int, val millis: Long, val frames: Int)

/** Several photos picked at once, each with its own crop, sent one after another. */
data class BatchItem(val id: Int, val source: SourceMedia.Still, val crop: Crop = Crop())

sealed interface BatchState {
    data object Empty : BatchState
    data class Loading(val total: Int) : BatchState
    /** [sending] is the 1-based item being sent, or 0 while idle. */
    data class Ready(
        val items: List<BatchItem>,
        val sending: Int = 0,
        val sent: Int = 0,
        /** Send as one slideshow animation instead of one picture after another. */
        val slideshow: Boolean = false,
        val intervalSec: Int = 2,
    ) : BatchState {
        val canSlideshow: Boolean get() = items.size in 2..io.github.seanchangx.badgeek.media.MediaPipeline.SLIDESHOW_MAX
    }
}

/** One-shot outcome of a send, shown as a snackbar. */
sealed interface SendOutcome {
    data object Sent : SendOutcome
    data class BatchSent(val count: Int) : SendOutcome
    data class Failed(val failure: LinkFailure) : SendOutcome
    /** Stopped by the user; the badge keeps what it showed before. */
    data object Cancelled : SendOutcome
}

@OptIn(ExperimentalCoroutinesApi::class)
class BadgeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BadgeekApp

    val settings: StateFlow<AppSettings?> = app.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val history: StateFlow<List<HistoryItem>> = app.history.items

    private val link: BadgeLink get() = if (settings.value?.demoBadge == true) app.demoLink else app.realLink

    private val linkFlow = app.settings.settings.map { it.demoBadge }
    val linkState: StateFlow<LinkState> = linkFlow
        .flatMapLatest { demo -> if (demo) app.demoLink.state else app.realLink.state }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LinkState.Idle)

    private val _found = MutableStateFlow<List<BadgeDevice>>(emptyList())
    val found: StateFlow<List<BadgeDevice>> = _found.asStateFlow()
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()
    private var scanJob: Job? = null

    private val _editor = MutableStateFlow<EditorState>(EditorState.Empty)
    val editor: StateFlow<EditorState> = _editor.asStateFlow()
    private var estimateJob: Job? = null

    private val _outcome = MutableStateFlow<SendOutcome?>(null)
    val outcome: StateFlow<SendOutcome?> = _outcome.asStateFlow()

    init {
        viewModelScope.launch { app.history.load() }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { loadFonts() }
    }

    fun isBluetoothOn() = settings.value?.demoBadge == true || app.scanner.isBluetoothOn()

    fun startScan() {
        if (settings.value?.demoBadge == true) {
            _found.value = listOf(DemoBadgeLink.DEVICE)
            return
        }
        scanJob?.cancel()
        _found.value = emptyList()
        _scanning.value = true
        scanJob = viewModelScope.launch {
            app.scanner.scan()
                .catch { Diagnostics.log("scan", "stopped: ${it.message}", Diagnostics.Level.Warn) }
                .collect { _found.value = it }
        }
        viewModelScope.launch {
            kotlinx.coroutines.delay(SCAN_WINDOW_MS)
            stopScan()
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        _scanning.value = false
    }

    fun connect(device: BadgeDevice) {
        stopScan()
        viewModelScope.launch {
            try {
                link.connect(device)
                if (!device.demo) app.settings.remember(device.address)
            } catch (_: LinkException) {
                // The link state already carries the failure for the UI.
            }
        }
    }

    /** Reconnects to the badge used last time, if any. */
    fun reconnectLast() {
        if (linkState.value !is LinkState.Idle && linkState.value !is LinkState.Failed) return
        rememberedDevice()?.let(::connect)
    }

    /** The badge to reconnect to: the demo badge, or the last real badge that connected. */
    fun rememberedDevice(): BadgeDevice? {
        val s = settings.value ?: return null
        if (s.demoBadge) return DemoBadgeLink.DEVICE
        val address = s.lastDeviceAddress ?: return null
        return BadgeDevice(address, BadgePolicy.ADVERTISED_NAME, null)
    }

    fun disconnect() = link.disconnect()

    fun forget(address: String) {
        if (address == settings.value?.lastDeviceAddress) link.disconnect()
        viewModelScope.launch { app.settings.forget(address) }
    }

    /** A name for this badge shown only in the app, like renaming a Bluetooth device in Android settings. */
    fun rename(address: String, name: String) {
        viewModelScope.launch { app.settings.setName(address, name.trim().ifEmpty { null }) }
    }

    /** Renames the badge used last (the one on the home card). */
    fun renameCurrent(name: String) {
        settings.value?.lastDeviceAddress?.let { rename(it, name) }
    }

    fun open(uri: Uri) {
        _editor.value = EditorState.Loading
        viewModelScope.launch {
            _editor.value = runCatching { app.media.load(uri) }
                .fold({ EditorState.Editing(it) }, { EditorState.Failed(it.message ?: it.javaClass.simpleName) })
            refreshEstimate()
        }
    }

    private var clipJob: Job? = null

    /** Frames for the visible part of a zoomed trim bar. */
    suspend fun timeline(start: Long, end: Long): List<android.graphics.Bitmap> {
        val motion = (_editor.value as? EditorState.Editing)?.source as? SourceMedia.Motion ?: return emptyList()
        return runCatching { app.media.timeline(motion, start, end) }
            .onFailure { if (it !is kotlinx.coroutines.CancellationException) Diagnostics.log("editor", "timeline failed: $it", Diagnostics.Level.Warn) }
            .getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else emptyList() }
            .also { Diagnostics.log("editor", "timeline ${start}-${end} ms: ${it.size} thumbs", Diagnostics.Level.Debug) }
    }

    /** New trim or speed for a GIF or video; samples the frames again after a short pause. */
    fun updateClip(clip: io.github.seanchangx.badgeek.media.Clip) {
        val s = _editor.value as? EditorState.Editing ?: return
        val motion = s.source as? SourceMedia.Motion ?: return
        _editor.value = s.copy(busy = true, estimate = null)
        clipJob?.cancel()
        clipJob = viewModelScope.launch {
            // The trimmer reports once per gesture, so only a quick double change is coalesced.
            kotlinx.coroutines.delay(50)
            val next = runCatching { app.media.reclip(motion, clip) }.getOrNull() ?: motion
            val current = _editor.value as? EditorState.Editing ?: return@launch
            _editor.value = current.copy(source = next, busy = false)
            refreshEstimate()
        }
    }

    fun updateCrop(crop: Crop) {
        val s = _editor.value as? EditorState.Editing ?: return
        _editor.value = s.copy(crop = crop)
        refreshEstimate()
    }

    fun closeEditor() {
        estimateJob?.cancel()
        _editor.value = EditorState.Empty
    }

    private fun refreshEstimate() {
        val s = _editor.value as? EditorState.Editing ?: return
        estimateJob?.cancel()
        estimateJob = viewModelScope.launch {
            kotlinx.coroutines.delay(250)
            val encoded = app.media.encode(s.source, s.crop, settings.value?.highQuality == true)
            val current = _editor.value as? EditorState.Editing ?: return@launch
            if (current.source === s.source) _editor.value = current.copy(estimate = estimateOf(encoded))
        }
    }

    private fun estimateOf(e: EncodedMedia): Estimate {
        val mtu = (linkState.value as? LinkState.Ready)?.mtu ?: BadgePolicy.REQUESTED_MTU
        return Estimate(e.bin.size, BadgePolicy.estimatedMillis(e.bin.size, mtu), e.frameCount)
    }

    /** Encodes the editor content and sends it. */
    fun sendEditor() {
        val s = _editor.value as? EditorState.Editing ?: return
        launchSend {
            val encoded = app.media.encode(s.source, s.crop, settings.value?.highQuality == true)
            if (deliver(encoded.command, encoded.bin)) {
                app.history.add(encoded.command, encoded.frameCount, encoded.bin, encoded.thumbnail)
                closeEditor()
            }
        }
    }

    // ---- Scrolling text ----

    private val _text = MutableStateFlow(io.github.seanchangx.badgeek.media.TextSpec())
    val text: StateFlow<io.github.seanchangx.badgeek.media.TextSpec> = _text.asStateFlow()
    private val _textFrames = MutableStateFlow<Pair<List<android.graphics.Bitmap>, Int>?>(null)
    val textFrames: StateFlow<Pair<List<android.graphics.Bitmap>, Int>?> = _textFrames.asStateFlow()
    private var textJob: Job? = null

    fun updateText(spec: io.github.seanchangx.badgeek.media.TextSpec) {
        _text.value = spec
        textJob?.cancel()
        textJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            kotlinx.coroutines.delay(120)
            _textFrames.value = io.github.seanchangx.badgeek.media.TextMarquee.render(spec)
        }
    }

    fun sendText(onSent: () -> Unit) {
        val (frames, frameTime) = _textFrames.value ?: return
        val spec = _text.value
        launchSend {
            // Recents and sharing show the whole text, not a frame caught mid-scroll.
            val poster = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { io.github.seanchangx.badgeek.media.TextMarquee.poster(spec) }
            val encoded = app.media.encodeFrames(frames, frameTime, settings.value?.highQuality == true, poster)
            if (deliver(encoded.command, encoded.bin)) {
                app.history.add(encoded.command, encoded.frameCount, encoded.bin, encoded.thumbnail)
                onSent()
            }
        }
    }

    // ---- Fonts the user added for scrolling text ----

    private val fontDir: java.io.File get() = java.io.File(app.filesDir, "fonts").apply { mkdirs() }
    private val _fonts = MutableStateFlow<List<java.io.File>>(emptyList())
    val fonts: StateFlow<List<java.io.File>> = _fonts.asStateFlow()

    private fun loadFonts() {
        _fonts.value = fontDir.listFiles().orEmpty()
            .filter { it.extension.lowercase() in FONT_TYPES }
            .sortedBy { it.name.lowercase() }
    }

    /** Copies a .ttf / .otf the user picked into app storage; false when it isn't a usable font. */
    suspend fun importFont(uri: Uri): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val resolver = app.contentResolver
        val name = resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "font.ttf"
        val base = name.substringBeforeLast('.').replace(Regex("[^\\p{L}\\p{N} ._-]"), "_").take(60).ifBlank { "font" }
        val ext = name.substringAfterLast('.', "ttf").lowercase().takeIf { it in FONT_TYPES } ?: "ttf"
        var target = java.io.File(fontDir, "$base.$ext")
        var n = 2
        while (target.exists()) target = java.io.File(fontDir, "$base ($n).$ext").also { n++ }
        val ok = runCatching {
            resolver.openInputStream(uri)!!.use { input ->
                target.outputStream().use { out ->
                    val copied = input.copyTo(out)
                    require(copied in 1..MAX_FONT_BYTES)
                }
            }
            // Throws for files that aren't fonts.
            android.graphics.fonts.Font.Builder(target).build()
        }.isSuccess
        if (!ok) target.delete()
        Diagnostics.log("text", if (ok) "font added: ${target.name}" else "font rejected: $name", if (ok) Diagnostics.Level.Info else Diagnostics.Level.Warn)
        loadFonts()
        ok
    }

    fun removeFont(file: java.io.File) {
        if (_text.value.fontFile == file.path) updateText(_text.value.copy(fontFile = null))
        file.delete()
        loadFonts()
    }

    // ---- Batch ----

    private val _batch = MutableStateFlow<BatchState>(BatchState.Empty)
    val batch: StateFlow<BatchState> = _batch.asStateFlow()

    fun openBatch(uris: List<Uri>) {
        _batch.value = BatchState.Loading(uris.size)
        viewModelScope.launch {
            val items = uris.mapIndexedNotNull { i, uri ->
                (runCatching { app.media.load(uri) }.getOrNull() as? SourceMedia.Still)?.let { BatchItem(i, it) }
            }
            _batch.value = if (items.isEmpty()) BatchState.Empty else BatchState.Ready(items)
        }
    }

    fun updateBatchCrop(id: Int, crop: Crop) {
        val b = _batch.value as? BatchState.Ready ?: return
        _batch.value = b.copy(items = b.items.map { if (it.id == id) it.copy(crop = crop) else it })
    }

    fun removeBatchItem(id: Int) {
        val b = _batch.value as? BatchState.Ready ?: return
        val left = b.items.filterNot { it.id == id }
        _batch.value = if (left.isEmpty()) BatchState.Empty else b.copy(items = left)
    }

    fun closeBatch() { _batch.value = BatchState.Empty }

    /** Moves a photo earlier (-1) or later (+1); the order is the slideshow's order. */
    fun moveBatchItem(id: Int, delta: Int) {
        val b = _batch.value as? BatchState.Ready ?: return
        val i = b.items.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in b.items.indices) return
        val list = b.items.toMutableList(); list.add(j, list.removeAt(i))
        _batch.value = b.copy(items = list)
    }

    fun setSlideshow(on: Boolean) {
        val b = _batch.value as? BatchState.Ready ?: return
        _batch.value = b.copy(slideshow = on && b.canSlideshow)
    }

    fun setSlideshowInterval(seconds: Int) {
        val b = _batch.value as? BatchState.Ready ?: return
        _batch.value = b.copy(intervalSec = seconds)
    }

    /** Sends every photo in turn; the badge drops the link after each, and [deliver] reconnects. */
    fun sendBatch() {
        val b = _batch.value as? BatchState.Ready ?: return
        if (b.sending != 0) return
        launchSend {
            try {
                sendBatchItems(b)
            } finally {
                // Stopped or failed part-way: keep the photos so the user can send again.
                (_batch.value as? BatchState.Ready)?.takeIf { it.sending != 0 }?.let { _batch.value = it.copy(sending = 0) }
            }
        }
    }

    private suspend fun sendBatchItems(b: BatchState.Ready) {
        val high = settings.value?.highQuality == true
        if (b.slideshow && b.canSlideshow) {
            _batch.value = b.copy(sending = 1)
            val encoded = app.media.encodeSlideshow(b.items.map { it.source to it.crop }, b.intervalSec * 1000, high)
            if (!deliver(encoded.command, encoded.bin)) return
            app.history.add(encoded.command, encoded.frameCount, encoded.bin, encoded.thumbnail)
            _batch.value = BatchState.Empty
            return
        }
        for ((i, item) in b.items.withIndex()) {
            _batch.value = (_batch.value as? BatchState.Ready ?: return).copy(sending = i + 1)
            val encoded = app.media.encode(item.source, item.crop, high)
            if (!deliver(encoded.command, encoded.bin, announce = false)) {
                _batch.value = (_batch.value as? BatchState.Ready ?: return).copy(sending = 0, sent = i)
                return
            }
            app.history.add(encoded.command, encoded.frameCount, encoded.bin, encoded.thumbnail)
        }
        _outcome.value = SendOutcome.BatchSent(b.items.size)
        _batch.value = BatchState.Empty
    }

    fun resend(item: HistoryItem) {
        launchSend { deliver(item.command, item.bin.readBytes()) }
    }

    fun deleteHistory(items: List<HistoryItem>) {
        viewModelScope.launch { app.history.delete(items) }
    }

    /** Writes the chosen recents to a backup file the user picked; returns how many. */
    suspend fun exportHistory(out: java.io.OutputStream, items: List<HistoryItem> = history.value): Int =
        app.history.export(out, items).also { Diagnostics.log("backup", "exported $it items") }

    /** Adds the items in a backup file to the recents; returns how many were new, or null if unreadable. */
    suspend fun importHistory(input: java.io.InputStream): Int? =
        runCatching { app.history.import(input) }
            .onFailure { Diagnostics.log("backup", "import failed: ${it.message}", Diagnostics.Level.Error) }
            .getOrNull()?.also { Diagnostics.log("backup", "imported $it items") }

    // ---- Sending ----

    private var sendJob: Job? = null

    /** Runs one send at a time, so [cancelSend] has exactly one thing to stop. */
    private fun launchSend(block: suspend () -> Unit) {
        if (sendJob?.isActive == true) return
        sendJob = viewModelScope.launch { block() }
    }

    /**
     * Stops the send in progress. The link is dropped, which is also how the badge ends every
     * transfer, so an unfinished file is never shown and the badge keeps its current picture.
     */
    fun cancelSend() {
        sendJob?.cancel()
    }

    private suspend fun deliver(command: io.github.seanchangx.badgeek.protocol.BadgeCommand, bin: ByteArray, announce: Boolean = true): Boolean =
        try {
            deliverOnce(command, bin, announce)
        } catch (e: kotlinx.coroutines.CancellationException) {
            link.disconnect()
            Diagnostics.log("send", "cancelled by the user", Diagnostics.Level.Warn)
            _outcome.value = SendOutcome.Cancelled
            throw e
        }

    private suspend fun deliverOnce(command: io.github.seanchangx.badgeek.protocol.BadgeCommand, bin: ByteArray, announce: Boolean): Boolean {
        // The badge disconnects after each file, so reconnect to the remembered badge first.
        if (linkState.value !is LinkState.Ready) {
            val device = rememberedDevice() ?: run {
                _outcome.value = SendOutcome.Failed(LinkFailure.Disconnected)
                return false
            }
            try {
                link.connect(device)
            } catch (e: LinkException) {
                _outcome.value = SendOutcome.Failed(e.failure)
                return false
            }
        }
        val free = when (val s = linkState.value) {
            is LinkState.Ready -> s.info?.freeSpaceKb
            is LinkState.Sending -> s.info?.freeSpaceKb
            else -> null
        }
        if (free != null && (bin.size + 1023) / 1024 > free) {
            _outcome.value = SendOutcome.Failed(LinkFailure.NoSpace)
            return false
        }
        val started = System.currentTimeMillis()
        Diagnostics.log("send", "${command.name} · ${(bin.size + 1023) / 1024} KB")
        return try {
            link.send(command, bin)
            Diagnostics.log("send", "done in ${(System.currentTimeMillis() - started) / 100 / 10f} s")
            if (announce) _outcome.value = SendOutcome.Sent
            true
        } catch (e: LinkException) {
            Diagnostics.log("send", "failed after ${(System.currentTimeMillis() - started) / 100 / 10f} s: ${e.failure}", Diagnostics.Level.Error)
            _outcome.value = SendOutcome.Failed(e.failure)
            false
        }
    }

    fun consumeOutcome() { _outcome.value = null }

    fun thumbnail(item: HistoryItem) = BitmapFactory.decodeFile(item.thumbnail.path)

    // Settings
    fun setTheme(v: io.github.seanchangx.badgeek.data.ThemeMode) = viewModelScope.launch { app.settings.setTheme(v) }
    fun setAccent(v: io.github.seanchangx.badgeek.data.Accent) = viewModelScope.launch { app.settings.setAccent(v) }
    fun setCustomColor(argb: Long) = viewModelScope.launch { app.settings.setCustomColor(argb) }
    fun setDynamicColor(v: Boolean) = viewModelScope.launch { app.settings.setDynamicColor(v) }
    fun setHighQuality(v: Boolean) = viewModelScope.launch { app.settings.setHighQuality(v); refreshEstimate() }
    fun setDemoBadge(v: Boolean) = viewModelScope.launch {
        link.disconnect()
        app.settings.setDemoBadge(v)
    }
    fun setAppIcon(v: io.github.seanchangx.badgeek.data.AppIcon) = viewModelScope.launch {
        app.settings.setAppIcon(v)
        app.applyIcon(v)
    }

    private companion object {
        const val SCAN_WINDOW_MS = 12_000L
        val FONT_TYPES = setOf("ttf", "otf")
        const val MAX_FONT_BYTES = 40L shl 20
    }
}
