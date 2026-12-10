package dev.onemeet.app.live

/** Where live results go. */
enum class LiveDestination(val label: String) {
    /** A web server on this computer, for phones on the same network (the pool's Wi-Fi). */
    NETWORK("This computer's network"),

    /** A folder: a shared or synced folder, or a web host's folder. */
    FOLDER("A folder"),

    /** A One Meet results server on the internet (`:server`), for spectators anywhere. */
    INTERNET("The internet"),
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
    /** The results server, e.g. `https://live.example.org`. */
    val server: String? = null,
    /** The key the results server asks for to publish a new meet, if it has one. */
    val accessKey: String? = null,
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
    val server: String = "",
    val accessKey: String = "",
) {
    /** The settings, or field → message. */
    fun validate(): Pair<LiveSettings?, Map<String, String>> {
        val errors = mutableMapOf<String, String>()
        val port = port.trim().toIntOrNull()
        if (destination == LiveDestination.NETWORK && (port == null || port !in LiveSettings.PORTS)) {
            errors[PORT_FIELD] = "Use a port from ${LiveSettings.PORTS.first} to ${LiveSettings.PORTS.last}"
        }
        if (destination == LiveDestination.FOLDER && folder.isNullOrBlank()) errors[FOLDER_FIELD] = "Choose a folder"
        val server = server.trim().trimEnd('/')
        if (destination == LiveDestination.INTERNET && !Regex("""https?://[^\s/]+(/\S*)?""").matches(server)) {
            errors[SERVER_FIELD] = "Type the results server's address, like https://live.example.org"
        }
        if (errors.isNotEmpty()) return null to errors
        return LiveSettings(
            destination, port?.takeIf { it in LiveSettings.PORTS } ?: LiveSettings.DEFAULT_PORT, folder?.takeIf { it.isNotBlank() }, dqReasons,
            server.ifBlank { null }, accessKey.trim().ifBlank { null },
        ) to emptyMap()
    }

    companion object {
        const val PORT_FIELD = "Port"
        const val FOLDER_FIELD = "Folder"
        const val SERVER_FIELD = "Results server"
        const val KEY_FIELD = "Access key"

        fun of(settings: LiveSettings) =
            LiveSettingsForm(settings.destination, "${settings.port}", settings.folder, settings.dqReasons, settings.server.orEmpty(), settings.accessKey.orEmpty())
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

/**
 * A meet registered with a results server: [url] is the spectators' address, [token] lets this computer publish
 * to it. Kept on this computer per meet file and server, so the address stays the same each time it goes live.
 */
data class LiveRegistration(
    val code: String,
    val token: String,
    val url: String,
    /** The servers to upload to (e.g. one per hosting provider); empty = the one it was registered with. */
    val publishTo: List<String> = emptyList(),
)

/** Where [LiveRegistration]s are kept between runs. [meet] names the meet file (its path). */
interface LiveRegistrations {
    fun get(meet: String, server: String): LiveRegistration?
    fun save(meet: String, server: String, registration: LiveRegistration)
    fun forget(meet: String, server: String)
}

class InMemoryLiveRegistrations : LiveRegistrations {
    private val map = mutableMapOf<Pair<String, String>, LiveRegistration>()
    override fun get(meet: String, server: String) = map[meet to server]
    override fun save(meet: String, server: String, registration: LiveRegistration) {
        map[meet to server] = registration
    }
    override fun forget(meet: String, server: String) {
        map.remove(meet to server)
    }
}

/** A meet being published: with what settings, where people find it, and how it's going. */
data class LiveState(
    val settings: LiveSettings,
    /** Web addresses (network) or the folder. */
    val where: List<String>,
    /** How it's going overall: failing only when every destination is ([combined]). */
    val status: PublishStatus,
    /** Each results server and how it's going, when the meet goes to more than one. */
    val servers: List<Pair<String, PublishStatus>> = emptyList(),
)

/**
 * The status of publishing to several copies of a results server: up to date (the latest time) when any copy
 * is, since spectators read whichever one the address points at; failing only when every copy fails.
 */
fun combined(statuses: List<PublishStatus>): PublishStatus {
    val upToDate = statuses.filterIsInstance<PublishStatus.UpToDate>()
    return when {
        upToDate.isNotEmpty() -> upToDate.maxBy { it.at }
        statuses.isNotEmpty() && statuses.all { it is PublishStatus.Failing } -> statuses.first()
        else -> PublishStatus.Starting
    }
}

/** "Up to date (sent 09:41:05)", "Can't publish: …". */
fun PublishStatus.describe(): String = when (this) {
    PublishStatus.Starting -> "Publishing…"
    is PublishStatus.UpToDate -> "Up to date (sent ${at.hour.pad()}:${at.minute.pad()}:${at.second.pad()})"
    is PublishStatus.Failing -> "Can't publish: $reason. " +
        (if (waiting == 1) "1 update is waiting" else "$waiting updates are waiting") + "; trying again in ${retryIn.inWholeSeconds} s."
}

private fun Int.pad() = toString().padStart(2, '0')
