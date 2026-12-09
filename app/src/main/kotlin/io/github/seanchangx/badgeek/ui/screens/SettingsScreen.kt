package io.github.seanchangx.badgeek.ui.screens

import android.app.LocaleManager
import android.content.Intent
import android.os.LocaleList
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.withStyle
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.seanchangx.badgeek.BuildConfig
import io.github.seanchangx.badgeek.R
import io.github.seanchangx.badgeek.ble.Diagnostics
import io.github.seanchangx.badgeek.data.Accent
import io.github.seanchangx.badgeek.data.AppIcon
import io.github.seanchangx.badgeek.data.AppSettings
import io.github.seanchangx.badgeek.data.ThemeMode
import io.github.seanchangx.badgeek.ui.components.ColorPickerDialog
import io.github.seanchangx.badgeek.ui.components.CustomSwatchFill
import io.github.seanchangx.badgeek.ui.components.hexOf
import io.github.seanchangx.badgeek.ui.theme.onColorFor

private const val SOURCE_URL = "https://github.com/SeanChangX/Badgeek"

/** Languages offered in-app (BCP 47); "" follows the system. Same list and dialog as InkTag. */
private val Languages = listOf("" to R.string.lang_system, "en" to R.string.lang_en, "zh-TW" to R.string.lang_zh_tw, "zh-CN" to R.string.lang_zh_cn)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onHighQuality: (Boolean) -> Unit,
    onDemo: (Boolean) -> Unit,
    onRename: (String, String) -> Unit,
    onForget: (String) -> Unit,
    onAppearance: () -> Unit,
    onDiagnostics: () -> Unit,
    recentCount: Int,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    var showLanguage by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<io.github.seanchangx.badgeek.data.KnownBadge?>(null) }
    var confirmForget by remember { mutableStateOf<io.github.seanchangx.badgeek.data.KnownBadge?>(null) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back)) } },
                scrollBehavior = scroll,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp),
        ) {
            SectionHeader(stringResource(R.string.settings_badge))
            Group {
                SwitchRow(Icons.Outlined.Science, stringResource(R.string.settings_demo), stringResource(R.string.settings_demo_hint), settings.demoBadge, onDemo)
                // Every badge that has connected, like Android's list of paired devices.
                settings.knownBadges.forEach { b ->
                    val current = b.address == settings.lastDeviceAddress
                    Row(
                        Icons.Outlined.Bluetooth,
                        b.name ?: io.github.seanchangx.badgeek.protocol.BadgePolicy.ADVERTISED_NAME,
                        if (current) stringResource(R.string.settings_badge_current, b.address) else b.address,
                    ) { editing = b }
                }
                Row(Icons.Outlined.BugReport, stringResource(R.string.settings_diagnostics), stringResource(R.string.settings_diagnostics_hint), onClick = onDiagnostics)
            }

            SectionHeader(stringResource(R.string.settings_sending))
            Group {
                SwitchRow(Icons.Outlined.HighQuality, stringResource(R.string.settings_high_quality), stringResource(R.string.settings_high_quality_hint), settings.highQuality, onHighQuality)
            }

            SectionHeader(stringResource(R.string.settings_backup))
            Group {
                // Nothing to export yet: shown greyed out with the reason, like a disabled setting.
                val canExport = recentCount > 0
                Row(
                    Icons.Outlined.FileUpload, stringResource(R.string.backup_export),
                    if (canExport) androidx.compose.ui.res.pluralStringResource(R.plurals.backup_export_hint, recentCount, recentCount, io.github.seanchangx.badgeek.data.HistoryRepository.MAX_ITEMS)
                    else stringResource(R.string.backup_export_empty),
                    onClick = if (canExport) onExport else null,
                    enabled = canExport,
                )
                Row(Icons.Outlined.FileDownload, stringResource(R.string.backup_import), stringResource(R.string.backup_import_hint), onClick = onImport)
            }

            SectionHeader(stringResource(R.string.settings_app))
            Group {
                Row(Icons.Outlined.Language, stringResource(R.string.settings_language), stringResource(currentLanguageLabel(ctx))) { showLanguage = true }
                Row(Icons.Outlined.Palette, stringResource(R.string.settings_appearance), stringResource(R.string.settings_appearance_hint), onClick = onAppearance)
            }

            SectionHeader(stringResource(R.string.settings_about))
            Group {
                Row(Icons.Outlined.Info, stringResource(R.string.app_name), stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)) {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, SOURCE_URL.toUri()))
                }
            }
            Text(
                stringResource(R.string.settings_about_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }
    }

    if (showLanguage) {
        AlertDialog(
            onDismissRequest = { showLanguage = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                Column(Modifier.selectableGroup()) {
                    val lm = ctx.getSystemService(LocaleManager::class.java)
                    val current = lm.applicationLocales.toLanguageTags()
                    Languages.forEach { (tag, label) ->
                        val selected = if (tag.isEmpty()) current.isEmpty() else current.startsWith(tag)
                        ListItem(
                            headlineContent = { Text(stringResource(label)) },
                            leadingContent = { Icon(if (selected) Icons.Outlined.RadioButtonChecked else Icons.Outlined.RadioButtonUnchecked, null) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.selectable(selected, role = Role.RadioButton) {
                                showLanguage = false
                                lm.applicationLocales = if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
                            },
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showLanguage = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    editing?.let { b ->
        RenameDialog(
            current = b.name.orEmpty(),
            title = stringResource(R.string.settings_badge_title),
            onDismiss = { editing = null },
            onConfirm = { onRename(b.address, it); editing = null },
            onForget = { editing = null; confirmForget = b },
        )
    }
    confirmForget?.let { b ->
        AlertDialog(
            onDismissRequest = { confirmForget = null },
            title = { Text(stringResource(R.string.settings_forget)) },
            text = { Text(stringResource(R.string.settings_forget_body)) },
            confirmButton = { TextButton(onClick = { confirmForget = null; onForget(b.address) }) { Text(stringResource(R.string.settings_forget_action), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmForget = null }) { Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        )
    }
}

private fun currentLanguageLabel(ctx: android.content.Context): Int {
    val tags = ctx.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags()
    return when {
        tags.isEmpty() -> R.string.lang_system
        tags.startsWith("zh-TW") || tags.startsWith("zh-Hant") || tags.startsWith("zh-HK") -> R.string.lang_zh_tw
        tags.startsWith("zh") -> R.string.lang_zh_cn
        tags.startsWith("en") -> R.string.lang_en
        else -> R.string.lang_system
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    settings: AppSettings,
    onTheme: (ThemeMode) -> Unit,
    onAccent: (Accent) -> Unit,
    onCustom: (Long) -> Unit,
    onDynamic: (Boolean) -> Unit,
    onIcon: (AppIcon) -> Unit,
    onBack: () -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_appearance)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 720.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp),
        ) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Text(stringResource(R.string.appearance_preview_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.appearance_preview_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = {}, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(52.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.editor_send), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }

            SectionHeader(stringResource(R.string.appearance_mode))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                val modes = listOf(ThemeMode.System to R.string.theme_system, ThemeMode.Light to R.string.theme_light, ThemeMode.Dark to R.string.theme_dark)
                modes.forEachIndexed { i, (m, label) ->
                    SegmentedButton(selected = settings.themeMode == m, onClick = { onTheme(m) }, shape = SegmentedButtonDefaults.itemShape(i, modes.size), icon = {}) {
                        Text(stringResource(label))
                    }
                }
            }

            SectionHeader(stringResource(R.string.settings_accent))
            Text(
                when {
                    settings.dynamicColor -> stringResource(R.string.settings_dynamic)
                    settings.useCustom -> "${stringResource(R.string.accent_custom)} · ${hexOf(settings.baseColor)}"
                    else -> "${stringResource(accentName(settings.accent))} · ${hexOf(settings.accent.argb)}"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            )
            // Nine presets plus "custom": two full rows of five.
            val choices: List<Accent?> = Accent.entries + null
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.chunked(5).forEach { row ->
                    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        row.forEach { a ->
                            if (a != null) {
                                Swatch(
                                    selected = settings.accent == a && !settings.useCustom && !settings.dynamicColor,
                                    label = stringResource(accentName(a)),
                                    onClick = { onAccent(a) },
                                    fill = { Box(it.clip(CircleShape).background(Color(a.argb)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)) },
                                    checkTint = onColorFor(Color(a.argb)),
                                )
                            } else {
                                Swatch(
                                    selected = settings.useCustom && !settings.dynamicColor,
                                    label = stringResource(R.string.accent_custom),
                                    onClick = { picking = true },
                                    fill = { CustomSwatchFill(settings.customColor, it) },
                                    checkTint = settings.customColor?.let { onColorFor(Color(it)) } ?: Color.White,
                                    idleIcon = Icons.Outlined.Edit,
                                )
                            }
                        }
                    }
                }
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_dynamic)) },
                supportingContent = { Text(stringResource(R.string.settings_dynamic_hint)) },
                trailingContent = { Switch(settings.dynamicColor, onCheckedChange = onDynamic) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.padding(top = 12.dp),
            )

            SectionHeader(stringResource(R.string.settings_app_icon))
            // Telegram-style: a horizontally scrolling row of fixed-width tiles, so labels never wrap.
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AppIcon.entries.forEach { icon -> IconChoice(icon, settings.appIcon == icon) { onIcon(icon) } }
            }
            Text(
                stringResource(R.string.appearance_icon_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }
    }
    if (picking) ColorPickerDialog(initial = settings.baseColor, onDismiss = { picking = false }, onPick = { onCustom(it); picking = false })
}

@Composable
private fun Swatch(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    fill: @Composable (Modifier) -> Unit,
    checkTint: Color,
    idleIcon: ImageVector? = null,
    dot: Dp = 40.dp,
) {
    Box(
        Modifier.size(dot + 12.dp).clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(dot + 10.dp).border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape))
        fill(Modifier.size(dot))
        when {
            selected -> Icon(Icons.Outlined.Check, null, tint = checkTint, modifier = Modifier.size(dot * 0.5f))
            idleIcon != null -> Icon(idleIcon, null, tint = checkTint, modifier = Modifier.size(dot * 0.42f))
        }
    }
}

@Composable
private fun IconChoice(icon: AppIcon, chosen: Boolean, onClick: () -> Unit) {
    val (bg, fg) = when (icon) {
        AppIcon.Ember -> R.drawable.ic_launcher_ember_background to R.drawable.ic_launcher_ember_foreground
        AppIcon.Ice -> R.drawable.ic_launcher_ice_background to R.drawable.ic_launcher_ice_foreground
        AppIcon.Matrix -> R.drawable.ic_launcher_matrix_background to R.drawable.ic_launcher_matrix_foreground
        AppIcon.Silver -> R.drawable.ic_launcher_silver_background to R.drawable.ic_launcher_silver_foreground
    }
    val name = stringResource(
        when (icon) {
            AppIcon.Ember -> R.string.icon_ember
            AppIcon.Ice -> R.string.icon_ice
            AppIcon.Matrix -> R.string.icon_matrix
            AppIcon.Silver -> R.string.icon_silver
        },
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(84.dp).clip(RoundedCornerShape(16.dp))
            .selectable(selected = chosen, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        Box(
            Modifier.size(68.dp)
                .border(2.5.dp, if (chosen) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(20.dp))
                .padding(5.dp)
                .clip(RoundedCornerShape(16.dp)),
        ) {
            // Adaptive icon layers are 108dp with the visible 72dp in the middle, hence the 1.5x scale.
            listOf(bg, fg).forEach { id -> Image(painterResource(id), null, Modifier.fillMaxSize().graphicsLayer(scaleX = 1.5f, scaleY = 1.5f)) }
        }
        Text(
            name, style = MaterialTheme.typography.labelMedium, maxLines = 1,
            color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/**
 * Connection log in logcat's layout (time, level, tag, message), monospaced, newest at the
 * bottom. "Details" adds the radio's debug lines. Same screen as InkTag's.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val all by Diagnostics.entries.collectAsStateWithLifecycle()
    var details by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val entries = if (details) all else all.filter { it.level >= Diagnostics.Level.Info }
    val list = rememberLazyListState()
    LaunchedEffect(entries.size) { if (entries.isNotEmpty()) list.scrollToItem(entries.size) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_diagnostics)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back)) } },
                actions = {
                    IconButton(onClick = {
                        val header = "Badgeek ${BuildConfig.VERSION_NAME} · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}"
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Diagnostics.export(header)), null))
                    }, enabled = all.isNotEmpty()) { Icon(Icons.Outlined.Share, stringResource(R.string.action_share)) }
                    IconButton(onClick = { Diagnostics.clear() }, enabled = all.isNotEmpty()) { Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.action_clear)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            item {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.diagnostics_explain), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                }
                androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.End) {
                    androidx.compose.material3.FilterChip(selected = details, onClick = { details = !details }, label = { Text(stringResource(R.string.diagnostics_details)) })
                }
            }
            if (entries.isEmpty()) item {
                Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.diagnostics_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(entries) { e -> LogLine(e) }
        }
    }
}

@Composable
private fun LogLine(e: Diagnostics.Entry) {
    val scheme = MaterialTheme.colorScheme
    val levelColor = when (e.level) {
        Diagnostics.Level.Error -> scheme.error
        Diagnostics.Level.Warn -> Color(0xFFE0A100)
        Diagnostics.Level.Info -> scheme.primary
        else -> scheme.onSurfaceVariant
    }
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            withStyle(androidx.compose.ui.text.SpanStyle(color = scheme.onSurfaceVariant)) { append(Diagnostics.time(e.at).substring(6)) }
            append(' ')
            withStyle(androidx.compose.ui.text.SpanStyle(color = levelColor, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) { append(e.level.letter) }
            append(' ')
            withStyle(androidx.compose.ui.text.SpanStyle(color = levelColor)) { append(e.tag) }
            append(": ")
            withStyle(androidx.compose.ui.text.SpanStyle(color = if (e.level == Diagnostics.Level.Error) scheme.error else scheme.onSurface)) { append(e.text) }
        },
        fontFamily = FontFamily.Monospace,
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
    )
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    ) { Column { content() } } // no inner padding: pressed rows fill the card edge to edge
}

@Composable
private fun Row(icon: ImageVector, title: String, subtitle: String?, enabled: Boolean = true, onClick: (() -> Unit)?) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { Icon(icon, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = (if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).alpha(if (enabled) 1f else 0.38f),
    )
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(icon, null) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.selectable(selected = checked, role = Role.Switch) { onChange(!checked) },
    )
}

private fun accentName(a: Accent) = when (a) {
    Accent.Red -> R.string.accent_red
    Accent.Orange -> R.string.accent_orange
    Accent.Amber -> R.string.accent_amber
    Accent.Green -> R.string.accent_green
    Accent.Teal -> R.string.accent_teal
    Accent.Blue -> R.string.accent_blue
    Accent.Violet -> R.string.accent_violet
    Accent.Pink -> R.string.accent_pink
    Accent.Graphite -> R.string.accent_graphite
}
