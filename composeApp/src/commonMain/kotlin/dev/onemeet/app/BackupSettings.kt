package dev.onemeet.app

/**
 * How automatic backups are made on this computer (not per meet).
 *
 * @param intervalMinutes how often an open meet is backed up while it's changing.
 * @param keep how many backups of each meet are kept in each backup folder.
 * @param secondFolder another folder (a USB stick, a network drive) that also gets every backup, or `null`.
 */
data class BackupSettings(
    val intervalMinutes: Int = DEFAULT_INTERVAL_MINUTES,
    val keep: Int = DEFAULT_KEEP,
    val secondFolder: String? = null,
) {
    init {
        require(intervalMinutes in INTERVAL_RANGE) { "Backup interval must be $INTERVAL_RANGE minutes" }
        require(keep in KEEP_RANGE) { "Backups kept must be $KEEP_RANGE" }
    }

    val intervalMillis: Long get() = intervalMinutes * 60_000L

    companion object {
        const val DEFAULT_INTERVAL_MINUTES = 5
        const val DEFAULT_KEEP = 20
        val INTERVAL_RANGE = 1..60
        val KEEP_RANGE = 1..200

        /** The folder created inside [secondFolder] to hold the backups. */
        const val SECOND_FOLDER_NAME = "OneMeet Backups"
    }
}
