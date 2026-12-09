package io.github.seanchangx.badgeek.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { System, Light, Dark }

/** Accent palettes offered in Settings. [Red] is the brand default. */
enum class Accent(val argb: Long) {
    Red(0xFFDE272C), Orange(0xFFF2711C), Amber(0xFFE0A100), Green(0xFF2FA84F),
    Teal(0xFF0F9D9A), Blue(0xFF1E6FD9), Violet(0xFF7C4DFF), Pink(0xFFE0457B), Graphite(0xFF3F3F46),
}

/** Launcher icons; each maps to an activity-alias in the manifest. */
enum class AppIcon(val alias: String) {
    Ember(".LauncherEmber"), Ice(".LauncherIce"), Matrix(".LauncherMatrix"), Silver(".LauncherSilver"),
}

/**
 * A badge this phone has connected to. Every badge advertises the same name ("E-Badge") and has
 * no name of its own to show, so the app names it, like renaming a Bluetooth device in Android.
 * The key is the Bluetooth address, which these badges keep fixed (a public address).
 */
data class KnownBadge(val address: String, val name: String?)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val accent: Accent = Accent.Red,
    /** A colour entered by the user, used instead of [accent] while [useCustom] is on. */
    val customColor: Long? = null,
    val useCustom: Boolean = false,
    val dynamicColor: Boolean = false,
    val appIcon: AppIcon = AppIcon.Ember,
    val highQuality: Boolean = false,
    val demoBadge: Boolean = false,
    val lastDeviceAddress: String? = null,
    /** Badges that have connected before, by Bluetooth address, with an optional name. */
    val knownBadges: List<KnownBadge> = emptyList(),
) {
    /** Name of the badge used last; kept on the phone only. */
    val nickname: String? get() = knownBadges.firstOrNull { it.address == lastDeviceAddress }?.name

    fun nameOf(address: String): String? = knownBadges.firstOrNull { it.address == address }?.name
    val baseColor: Long get() = customColor?.takeIf { useCustom } ?: accent.argb
}

private val Context.dataStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object Keys {
        val theme = stringPreferencesKey("theme")
        val accent = stringPreferencesKey("accent")
        val dynamic = booleanPreferencesKey("dynamic_color")
        val icon = stringPreferencesKey("app_icon")
        val high = booleanPreferencesKey("high_quality")
        val demo = booleanPreferencesKey("demo_badge")
        val device = stringPreferencesKey("last_device")
        val custom = androidx.datastore.preferences.core.longPreferencesKey("custom_color")
        val useCustom = booleanPreferencesKey("use_custom_color")
        val nickname = stringPreferencesKey("badge_nickname")
        val known = androidx.datastore.preferences.core.stringSetPreferencesKey("known_badges")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            themeMode = p.enum(Keys.theme, ThemeMode.System),
            accent = p.enum(Keys.accent, Accent.Red),
            dynamicColor = p[Keys.dynamic] ?: false,
            appIcon = p.enum(Keys.icon, AppIcon.Ember),
            highQuality = p[Keys.high] ?: false,
            demoBadge = p[Keys.demo] ?: false,
            lastDeviceAddress = p[Keys.device],
            customColor = p[Keys.custom],
            useCustom = (p[Keys.useCustom] ?: false) && p[Keys.custom] != null,
            knownBadges = readKnown(p),
        )
    }

    suspend fun setTheme(v: ThemeMode) = put(Keys.theme, v.name)
    suspend fun setAccent(v: Accent) = context.dataStore.edit { it[Keys.accent] = v.name; it[Keys.useCustom] = false; it[Keys.dynamic] = false }
    suspend fun setCustomColor(argb: Long) = context.dataStore.edit { it[Keys.custom] = argb; it[Keys.useCustom] = true; it[Keys.dynamic] = false }
    /** Names (or, with null, un-names) the badge at [address]. */
    suspend fun setName(address: String, name: String?) = context.dataStore.edit { p ->
        p[Keys.known] = writeKnown(readKnown(p).map { if (it.address == address) it.copy(name = name) else it })
    }

    /** Adds a badge after it connects; existing entries keep their names. */
    suspend fun remember(address: String) = context.dataStore.edit { p ->
        val list = readKnown(p)
        if (list.none { it.address == address }) p[Keys.known] = writeKnown(list + KnownBadge(address, null))
        p[Keys.device] = address
    }

    /** Forgets one badge; if it was the last one used, nothing is reconnected automatically. */
    suspend fun forget(address: String) = context.dataStore.edit { p ->
        p[Keys.known] = writeKnown(readKnown(p).filterNot { it.address == address })
        if (p[Keys.device] == address) p.remove(Keys.device)
    }

    // One "address\tname" string per badge. Migrates the single nickname kept by 0.2.0.
    private fun readKnown(p: Preferences): List<KnownBadge> {
        val stored = p[Keys.known]?.map { s -> s.split('\t', limit = 2).let { KnownBadge(it[0], it.getOrNull(1)?.ifEmpty { null }) } }
        if (stored != null) return stored.sortedBy { it.address }
        val last = p[Keys.device] ?: return emptyList()
        return listOf(KnownBadge(last, p[Keys.nickname]))
    }

    private fun writeKnown(list: List<KnownBadge>): Set<String> = list.map { "${it.address}\t${it.name.orEmpty()}" }.toSet()
    suspend fun setDynamicColor(v: Boolean) = context.dataStore.edit { it[Keys.dynamic] = v }
    suspend fun setAppIcon(v: AppIcon) = put(Keys.icon, v.name)
    suspend fun setHighQuality(v: Boolean) = context.dataStore.edit { it[Keys.high] = v }
    suspend fun setDemoBadge(v: Boolean) = context.dataStore.edit { it[Keys.demo] = v }
    suspend fun setLastDevice(address: String?) = context.dataStore.edit {
        if (address == null) it.remove(Keys.device) else it[Keys.device] = address
    }

    private suspend fun put(key: Preferences.Key<String>, value: String) = context.dataStore.edit { it[key] = value }

    private inline fun <reified E : Enum<E>> Preferences.enum(key: Preferences.Key<String>, default: E): E =
        this[key]?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default
}
