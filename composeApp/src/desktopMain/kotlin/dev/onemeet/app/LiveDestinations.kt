package dev.onemeet.app

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.onemeet.app.live.LiveSink
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** The live results web page (`index.html`), published with the documents. */
object LiveViewer {
    const val PATH = "index.html"

    val page: String by lazy {
        LiveViewer::class.java.getResourceAsStream("/live/index.html")?.use { it.readBytes().decodeToString() }
            ?: error("The live results page is missing from the app")
    }

    val files: Map<String, String> get() = mapOf(PATH to page)
}

/**
 * Publishes into a folder (a shared drive, a synced folder, a static web host's folder). The folder must
 * exist: like the second backup folder, a missing one (an unplugged drive) is an error, never created.
 */
class FolderSink(root: Path) : LiveSink {
    private val root: Path = root.toAbsolutePath().normalize()

    override fun write(path: String, text: String) {
        val target = resolve(path)
        Files.createDirectories(target.parent)
        // Write beside it, then move: a reader never sees half a document.
        val temp = Files.createTempFile(target.parent, ".${target.fileName}", ".tmp")
        try {
            Files.writeString(temp, text)
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    override fun delete(path: String) {
        Files.deleteIfExists(resolve(path))
    }

    private fun resolve(path: String): Path {
        if (!Files.isDirectory(root)) throw IOException("The folder $root isn't there. Is the drive connected?")
        val target = root.resolve(path).normalize()
        require(target.startsWith(root) && target != root) { "Not a document path: $path" }
        return target
    }
}

/**
 * A small web server on this computer that serves the live documents and the viewer page to phones on the
 * same network (the pool's Wi-Fi), with no internet needed. Uses the JDK's own server (`jdk.httpserver`).
 * Documents are kept in memory; [write]/[delete] change what it serves at once.
 */
class LiveServer private constructor(private val server: HttpServer) : LiveSink, AutoCloseable {
    private val docs = ConcurrentHashMap<String, String>()

    /** The port it listens on (the one asked for, or a free one when 0 was asked). */
    val port: Int get() = server.address.port

    override fun write(path: String, text: String) {
        docs[path] = text
    }

    override fun delete(path: String) {
        docs.remove(path)
    }

    /** Addresses phones can use: `http://192.168.1.20:8080/`, one per network this computer is on. */
    fun urls(): List<String> = localAddresses().map { "http://$it:$port/" }

    override fun close() = server.stop(0)

    private fun handle(exchange: HttpExchange) = exchange.use {
        val headers = exchange.responseHeaders
        headers["Access-Control-Allow-Origin"] = "*" // the apps and other pages may read the documents
        headers["Cache-Control"] = "no-cache" // always check: results change
        if (exchange.requestMethod != "GET" && exchange.requestMethod != "HEAD") {
            exchange.sendResponseHeaders(405, -1)
            return
        }
        val path = exchange.requestURI.path.removePrefix("/").ifEmpty { LiveViewer.PATH }
        val text = docs[path]
        if (text == null) {
            exchange.sendResponseHeaders(404, -1)
            return
        }
        val tag = "\"" + Integer.toHexString(text.hashCode()) + "-" + text.length + "\""
        headers["ETag"] = tag
        if (exchange.requestHeaders.getFirst("If-None-Match") == tag) {
            exchange.sendResponseHeaders(304, -1)
            return
        }
        headers["Content-Type"] = when {
            path.endsWith(".json") -> "application/json; charset=utf-8"
            path.endsWith(".html") -> "text/html; charset=utf-8"
            else -> "text/plain; charset=utf-8"
        }
        val body = text.encodeToByteArray()
        if (exchange.requestMethod == "HEAD") {
            exchange.sendResponseHeaders(200, -1)
        } else {
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.write(body)
        }
    }

    companion object {
        const val DEFAULT_PORT = 8080

        /** Starts serving on [port] (0 = any free port) on every network of this computer. Throws if the port is taken. */
        fun start(port: Int = DEFAULT_PORT): LiveServer {
            val http = HttpServer.create(InetSocketAddress(port), 0)
            val live = LiveServer(http)
            http.createContext("/") { live.handle(it) }
            http.executor = Executors.newFixedThreadPool(4) { r -> Thread(r, "live-results").apply { isDaemon = true } }
            http.start()
            return live
        }

        /** This computer's IPv4 addresses on networks that are up, loopback last (useful on this computer only). */
        fun localAddresses(): List<String> = runCatching {
            NetworkInterface.networkInterfaces().toList()
                .filter { it.isUp && !it.isVirtual }
                .flatMap { nic -> nic.inetAddresses().toList().filterIsInstance<Inet4Address>() }
                .sortedBy { it.isLoopbackAddress }
                .map { it.hostAddress }
                .distinct()
        }.getOrDefault(emptyList())
    }
}
