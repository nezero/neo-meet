package dev.onemeet.server

import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer

/**
 * Runs the server. Settings come from the environment:
 * `PORT` (8080), `ONEMEET_DB` (the SQLite file, `onemeet-live.db`), `ONEMEET_PUBLIC_URL`, `ONEMEET_CREATE_KEY`,
 * `ONEMEET_KEEP_DAYS` (30).
 */
fun main() {
    val env = System.getenv()
    val store = LiveStore("jdbc:sqlite:" + (env["ONEMEET_DB"] ?: "onemeet-live.db"))
    val config = ServerConfig(
        publicUrl = env["ONEMEET_PUBLIC_URL"]?.ifBlank { null },
        createKey = env["ONEMEET_CREATE_KEY"]?.ifBlank { null },
        keepDays = env["ONEMEET_KEEP_DAYS"]?.toLongOrNull() ?: 30,
    )
    embeddedServer(CIO, port = env["PORT"]?.toIntOrNull() ?: 8080) { resultsServer(store, config) }.start(wait = true)
}

