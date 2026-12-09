package io.github.seanchangx.badgeek.ble

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory record of what happened on the radio, in logcat's layout and always in English,
 * shown in Settings › Diagnostics so a test at
 * home can be checked without a computer. Status notifications are logged decoded; anything
 * the app does not understand is kept in hex.
 */
object Diagnostics {
    /** logcat's levels; the screen hides Debug and Verbose unless "Details" is on. */
    enum class Level(val letter: Char) { Verbose('V'), Debug('D'), Info('I'), Warn('W'), Error('E') }

    data class Entry(val at: Long, val level: Level, val tag: String, val text: String)

    private const val LIMIT = 400
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    fun log(tag: String, text: String, level: Level = Level.Info) {
        _entries.update { (it + Entry(System.currentTimeMillis(), level, tag, text)).takeLast(LIMIT) }
    }

    fun clear() = _entries.update { emptyList() }

    private val timeFormat = ThreadLocal.withInitial { java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.ROOT) }
    fun time(at: Long): String = timeFormat.get()!!.format(java.util.Date(at))

    /** logcat's layout: `MM-dd HH:mm:ss.SSS L tag: message`. */
    fun line(e: Entry): String = "${time(e.at)} ${e.level.letter} ${e.tag}: ${e.text}"

    fun export(header: String): String = buildString {
        appendLine(header)
        appendLine()
        _entries.value.forEach { appendLine(line(it)) }
    }

    fun hex(bytes: ByteArray, max: Int = 256): String {
        val shown = bytes.take(max).joinToString("") { "%02x".format(it) }
        return if (bytes.size > max) "$shown… (${bytes.size} bytes)" else shown
    }

    /** One readable line for a badge status notification. */
    fun summary(info: io.github.seanchangx.badgeek.protocol.DeviceInfo): String = buildString {
        append("free ").append(info.freeSpaceKb ?: "?").append(" of ").append(info.totalSpaceKb ?: "?").append(" KB")
        info.storedItems?.let { append(" · ").append(it).append(" stored") }
        append(" · devname ").append(if (info.name.isEmpty()) "(empty)" else "\"${info.name}\"")
    }
}
