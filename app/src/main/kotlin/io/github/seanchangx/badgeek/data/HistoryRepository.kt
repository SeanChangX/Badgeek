package io.github.seanchangx.badgeek.data

import android.content.Context
import android.graphics.Bitmap
import io.github.seanchangx.badgeek.protocol.BadgeCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One successful send, kept so it can be sent again without re-encoding. */
data class HistoryItem(
    val id: String,
    val command: BadgeCommand,
    val frameCount: Int,
    val bytes: Int,
    val sentAt: Long,
    val bin: File,
    val thumbnail: File,
)

/**
 * Local send history in `filesDir/history`. Each item is a directory holding the exact `.bin`
 * that was sent, a thumbnail and a one-line metadata file.
 */
class HistoryRepository(context: Context) {
    private val root = File(context.filesDir, "history").apply { mkdirs() }
    private val _items = MutableStateFlow<List<HistoryItem>>(emptyList())
    val items: StateFlow<List<HistoryItem>> = _items.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        _items.value = root.listFiles().orEmpty().mapNotNull(::read).sortedByDescending { it.sentAt }
    }

    suspend fun add(command: BadgeCommand, frameCount: Int, bin: ByteArray, thumbnail: Bitmap): HistoryItem =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val dir = File(root, now.toString(36)).apply { mkdirs() }
            File(dir, BIN).writeBytes(bin)
            File(dir, THUMB).outputStream().use { thumbnail.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            File(dir, META).writeText("${command.name}|$frameCount|${bin.size}|$now")
            val item = checkNotNull(read(dir))
            _items.value = listOf(item) + _items.value.take(MAX_ITEMS - 1)
            root.listFiles().orEmpty().sortedByDescending { it.name }.drop(MAX_ITEMS).forEach { it.deleteRecursively() }
            item
        }

    suspend fun delete(items: List<HistoryItem>) = withContext(Dispatchers.IO) {
        items.forEach { it.bin.parentFile?.deleteRecursively() }
        val ids = items.mapTo(HashSet()) { it.id }
        _items.value = _items.value.filterNot { it.id in ids }
    }

    /**
     * Writes [items] as a zip of their directories (`<id>/payload.bin`, `thumb.jpg`, `meta.txt`):
     * the exact bytes that were sent, so a restored item sends again without re-encoding.
     */
    suspend fun export(out: OutputStream, items: List<HistoryItem>): Int = withContext(Dispatchers.IO) {
        ZipOutputStream(out.buffered()).use { zip ->
            items.forEach { item ->
                val dir = item.bin.parentFile ?: return@forEach
                listOf(BIN, THUMB, META).map { File(dir, it) }.filter { it.isFile }.forEach { f ->
                    zip.putNextEntry(ZipEntry("${dir.name}/${f.name}"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        items.size
    }

    /**
     * Adds the items in a backup made by [export]. Only the three known file names under a plain
     * item id are read (anything else in the zip is ignored), each item must parse like a saved
     * one, and items already present are skipped. Returns how many were added.
     */
    suspend fun import(input: InputStream): Int = withContext(Dispatchers.IO) {
        val staging = File(root.parentFile, "history-import").apply { deleteRecursively(); mkdirs() }
        try {
            ZipInputStream(input.buffered()).use { zip ->
                var total = 0L
                while (true) {
                    val e = zip.nextEntry ?: break
                    val m = ENTRY.matchEntire(e.name) ?: continue
                    val f = File(File(staging, m.groupValues[1]).apply { mkdirs() }, m.groupValues[2])
                    f.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = zip.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_IMPORT_BYTES) throw java.io.IOException("backup larger than ${MAX_IMPORT_BYTES shr 20} MB")
                            o.write(buf, 0, n)
                        }
                    }
                }
            }
            val existing = root.list().orEmpty().toSet()
            val added = staging.listFiles().orEmpty()
                .filter { it.name !in existing && read(it) != null }
                .count { it.renameTo(File(root, it.name)) }
            load()
            // Keep the newest MAX_ITEMS, as after a send.
            _items.value.drop(MAX_ITEMS).let { if (it.isNotEmpty()) delete(it) }
            added
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun read(dir: File): HistoryItem? {
        val parts = runCatching { File(dir, META).readText().split('|') }.getOrNull() ?: return null
        if (parts.size != 4) return null
        val command = BadgeCommand.entries.firstOrNull { it.name == parts[0] } ?: return null
        val bin = File(dir, BIN).takeIf { it.isFile } ?: return null
        return HistoryItem(
            id = dir.name,
            command = command,
            frameCount = parts[1].toIntOrNull() ?: return null,
            bytes = parts[2].toIntOrNull() ?: return null,
            sentAt = parts[3].toLongOrNull() ?: return null,
            bin = bin,
            thumbnail = File(dir, THUMB),
        )
    }

    companion object {
        const val BIN = "payload.bin"
        const val THUMB = "thumb.jpg"
        const val META = "meta.txt"
        const val MAX_ITEMS = 60
        const val MAX_IMPORT_BYTES = 256L shl 20
        val ENTRY = Regex("([0-9a-z]{1,16})/(payload\\.bin|thumb\\.jpg|meta\\.txt)")
    }
}
