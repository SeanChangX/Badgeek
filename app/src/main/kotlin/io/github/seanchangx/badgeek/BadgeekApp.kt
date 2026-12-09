package io.github.seanchangx.badgeek

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import io.github.seanchangx.badgeek.ble.AndroidBadgeLink
import io.github.seanchangx.badgeek.ble.BadgeScanner
import io.github.seanchangx.badgeek.ble.DemoBadgeLink
import io.github.seanchangx.badgeek.data.AppIcon
import io.github.seanchangx.badgeek.data.HistoryRepository
import io.github.seanchangx.badgeek.data.SettingsRepository
import io.github.seanchangx.badgeek.media.MediaPipeline

/** Owns the app-wide singletons. */
class BadgeekApp : Application() {
    val settings by lazy { SettingsRepository(this) }
    val history by lazy { HistoryRepository(this) }
    val media by lazy { MediaPipeline(this) }
    val scanner by lazy { BadgeScanner(this) }
    val realLink by lazy { AndroidBadgeLink(this) }
    val demoLink by lazy { DemoBadgeLink() }

    /** Enables exactly one launcher alias. */
    fun applyIcon(icon: AppIcon) {
        AppIcon.entries.forEach { candidate ->
            packageManager.setComponentEnabledSetting(
                ComponentName(this, packageName + candidate.alias),
                if (candidate == icon) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
