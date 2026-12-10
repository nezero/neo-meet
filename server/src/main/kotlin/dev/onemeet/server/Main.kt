package dev.onemeet.server

import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import kotlin.system.exitProcess

/** Runs the server with settings from the environment (docs/results-server.md lists them). */
fun main() {
    val env = System.getenv()
    val setup = try {
        Setup.from(env)
    } catch (e: IllegalArgumentException) {
        System.err.println("onemeet-server: ${e.message}")
        exitProcess(2)
    }
    embeddedServer(CIO, port = env["PORT"]?.toIntOrNull() ?: 8080) { resultsServer(setup.store, setup.config) }.start(wait = true)
}

/** The store and settings the environment asks for. */
class Setup(val store: DocumentStore, val config: ServerConfig) {
    companion object {
        /**
         * Object storage when `ONEMEET_S3_BUCKET` is set (then `ONEMEET_SECRET` is required, as every instance
         * needs the same one), else a SQLite file that keeps its own secret unless one is given.
         */
        fun from(env: Map<String, String>): Setup {
            fun value(name: String) = env[name]?.trim()?.ifEmpty { null }
            fun required(name: String) = requireNotNull(value(name)) { "$name is needed with ONEMEET_S3_BUCKET" }
            val bucket = value("ONEMEET_S3_BUCKET")
            val store: DocumentStore
            val secret: String
            if (bucket != null) {
                secret = value("ONEMEET_SECRET") ?: throw IllegalArgumentException("ONEMEET_SECRET is needed with ONEMEET_S3_BUCKET (the same on every instance)")
                val s3 = S3Client(
                    endpoint = required("ONEMEET_S3_ENDPOINT"),
                    bucket = bucket,
                    region = value("ONEMEET_S3_REGION") ?: "auto",
                    accessKey = required("ONEMEET_S3_ACCESS_KEY"),
                    secretKey = required("ONEMEET_S3_SECRET_KEY"),
                )
                store = S3Store(s3)
            } else {
                val sqlite = SqliteStore("jdbc:sqlite:" + (value("ONEMEET_DB") ?: "onemeet-live.db"))
                secret = value("ONEMEET_SECRET") ?: sqlite.storedSecret()
                store = sqlite
            }
            require(secret.length >= 16) { "ONEMEET_SECRET must be at least 16 characters" }
            val config = ServerConfig(
                secret = secret,
                publicUrl = value("ONEMEET_PUBLIC_URL"),
                createKey = value("ONEMEET_CREATE_KEY"),
                keepDays = value("ONEMEET_KEEP_DAYS")?.toLongOrNull() ?: 30,
                publishTo = value("ONEMEET_PUBLISH_TO")?.split(',')?.map { it.trim().trimEnd('/') }?.filter { it.isNotEmpty() }.orEmpty(),
            )
            config.publishTo.forEach { require(Regex("https?://[^\\s/]+(/\\S*)?").matches(it)) { "ONEMEET_PUBLISH_TO: $it isn't a web address" } }
            return Setup(CachedStore(store), config)
        }
    }
}
