package dev.neomeet.app

import java.util.prefs.Preferences

/** Where [BackupSettings] are kept between runs. */
interface BackupSettingsStore {
    fun load(): BackupSettings
    fun save(settings: BackupSettings)
}

/** Stores backup settings in the per-user OS preferences, next to the recent-meets list. */
class PreferencesBackupSettings(
    private val node: Preferences = Preferences.userRoot().node("dev/neomeet/backups"),
) : BackupSettingsStore {
    override fun load(): BackupSettings {
        val defaults = BackupSettings()
        return BackupSettings(
            intervalMinutes = node.getInt(INTERVAL, defaults.intervalMinutes).coerceIn(BackupSettings.INTERVAL_RANGE),
            keep = node.getInt(KEEP, defaults.keep).coerceIn(BackupSettings.KEEP_RANGE),
            secondFolder = node.get(SECOND_FOLDER, "").ifBlank { null },
        )
    }

    override fun save(settings: BackupSettings) {
        node.putInt(INTERVAL, settings.intervalMinutes)
        node.putInt(KEEP, settings.keep)
        node.put(SECOND_FOLDER, settings.secondFolder ?: "")
        node.flush()
    }

    private companion object {
        const val INTERVAL = "intervalMinutes"
        const val KEEP = "keep"
        const val SECOND_FOLDER = "secondFolder"
    }
}

class InMemoryBackupSettings(private var settings: BackupSettings = BackupSettings()) : BackupSettingsStore {
    override fun load() = settings
    override fun save(settings: BackupSettings) {
        this.settings = settings
    }
}
