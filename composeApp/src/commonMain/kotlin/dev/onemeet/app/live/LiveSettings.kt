package dev.onemeet.app.live

/** Where live results go. */
enum class LiveDestination(val label: String) {
    /** A web server on this computer, for phones on the same network (the pool's Wi-Fi). */
    NETWORK("This computer's network"),

    /** A folder: a shared or synced folder, or a web host's folder. */
    FOLDER("A folder"),
}

/**
 * The last choices made in File → Go Live…, remembered on this computer (never in the meet file, so a
 * copied meet never starts publishing on another laptop).
 */
data class LiveSettings(
    val destination: LiveDestination = LiveDestination.NETWORK,
    val port: Int = DEFAULT_PORT,
    val folder: String? = null,
    val dqReasons: Boolean = false,
) {
    val options: LiveOptions get() = LiveOptions(dqReasons = dqReasons)

    companion object {
        const val DEFAULT_PORT = 8080
        val PORTS = 1024..65535
    }
}

/** The Go Live form as typed. */
data class LiveSettingsForm(
    val destination: LiveDestination,
    val port: String,
    val folder: String?,
    val dqReasons: Boolean,
) {
    /** The settings, or field → message. */
    fun validate(): Pair<LiveSettings?, Map<String, String>> {
        val errors = mutableMapOf<String, String>()
        val port = port.trim().toIntOrNull()
        if (destination == LiveDestination.NETWORK && (port == null || port !in LiveSettings.PORTS)) {
            errors[PORT_FIELD] = "Use a port from ${LiveSettings.PORTS.first} to ${LiveSettings.PORTS.last}"
        }
        if (destination == LiveDestination.FOLDER && folder.isNullOrBlank()) errors[FOLDER_FIELD] = "Choose a folder"
        if (errors.isNotEmpty()) return null to errors
        return LiveSettings(destination, port ?: LiveSettings.DEFAULT_PORT, folder?.takeIf { it.isNotBlank() }, dqReasons) to emptyMap()
    }

    companion object {
        const val PORT_FIELD = "Port"
        const val FOLDER_FIELD = "Folder"

        fun of(settings: LiveSettings) = LiveSettingsForm(settings.destination, "${settings.port}", settings.folder, settings.dqReasons)
    }
}

/** Where [LiveSettings] are kept between runs. */
interface LiveSettingsStore {
    fun load(): LiveSettings
    fun save(settings: LiveSettings)
}

class InMemoryLiveSettings(private var settings: LiveSettings = LiveSettings()) : LiveSettingsStore {
    override fun load() = settings
    override fun save(settings: LiveSettings) {
        this.settings = settings
    }
}

/** A meet being published: with what settings, where people find it, and how it's going. */
data class LiveState(
    val settings: LiveSettings,
    /** Web addresses (network) or the folder. */
    val where: List<String>,
    val status: PublishStatus,
)

/** "Up to date (sent 09:41:05)", "Can't publish: …". */
fun PublishStatus.describe(): String = when (this) {
    PublishStatus.Starting -> "Publishing…"
    is PublishStatus.UpToDate -> "Up to date (sent ${at.hour.pad()}:${at.minute.pad()}:${at.second.pad()})"
    is PublishStatus.Failing -> "Can't publish: $reason. " +
        (if (waiting == 1) "1 update is waiting" else "$waiting updates are waiting") + "; trying again in ${retryIn.inWholeSeconds} s."
}

private fun Int.pad() = toString().padStart(2, '0')
