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

/** Talks to a One Meet results server (`:server`) at [server], e.g. `https://live.example.org`. */
class ResultsServerClient(
    server: String,
    private val accessKey: String? = null,
    private val http: java.net.http.HttpClient = defaultHttp,
) {
    private val base = server.trimEnd('/')

    /** Registers a new live meet; throws [IOException] with a message for the user if it can't. */
    fun create(name: String, startDate: String, endDate: String): dev.onemeet.app.live.LiveRegistration {
        val request = java.net.http.HttpRequest.newBuilder(java.net.URI("$base/meets"))
            .timeout(TIMEOUT)
            .header("Content-Type", "application/json")
            .apply { accessKey?.let { header(dev.onemeet.live.LiveApi.KEY_HEADER, it) } }
            .POST(java.net.http.HttpRequest.BodyPublishers.ofString(dev.onemeet.live.LiveApi.encode(dev.onemeet.live.CreateMeetRequest(name, startDate, endDate))))
            .build()
        val response = send(http, request)
        when (response.statusCode()) {
            201 -> return dev.onemeet.live.LiveApi.created(response.body()).let { dev.onemeet.app.live.LiveRegistration(it.code, it.token, it.url, it.publishTo) }
            403 -> throw IOException(if (accessKey == null) "The results server needs an access key. Ask whoever runs it." else "The results server didn't accept the access key.")
            else -> throw IOException("The results server answered ${response.statusCode()}. Is $base a One Meet results server?")
        }
    }

    companion object {
        val TIMEOUT: java.time.Duration = java.time.Duration.ofSeconds(15)
        val defaultHttp: java.net.http.HttpClient by lazy {
            java.net.http.HttpClient.newBuilder().connectTimeout(TIMEOUT).followRedirects(java.net.http.HttpClient.Redirect.NORMAL).build()
        }

        /** Sends [request], turning network failures into messages people understand. */
        internal fun send(http: java.net.http.HttpClient, request: java.net.http.HttpRequest): java.net.http.HttpResponse<String> = try {
            http.send(request, java.net.http.HttpResponse.BodyHandlers.ofString())
        } catch (e: java.net.http.HttpTimeoutException) {
            throw IOException("The results server at ${request.uri().host} didn't answer in time", e)
        } catch (e: java.net.ConnectException) {
            throw IOException("Can't reach the results server at ${request.uri().host}. Is this computer on the internet?", e)
        } catch (e: java.nio.channels.UnresolvedAddressException) {
            throw IOException("Can't find the results server ${request.uri().host}. Is this computer on the internet?", e)
        } catch (e: IOException) {
            throw IOException("Can't reach the results server at ${request.uri().host}: ${e.message ?: e::class.simpleName}", e)
        }
    }
}

/**
 * Publishes to a meet on a results server ([registration]) at [server] (one of its `publishTo` copies), or at
 * the meet's own address when `null`. Each write carries a version that only goes up, so a slow, retried
 * upload can never replace a newer one on the server.
 */
class HttpSink(
    private val registration: dev.onemeet.app.live.LiveRegistration,
    server: String? = null,
    private val http: java.net.http.HttpClient = ResultsServerClient.defaultHttp,
    private val clock: () -> Long = System::currentTimeMillis,
) : LiveSink {
    private val base = java.net.URI(server?.let { "${it.trimEnd('/')}/meets/${registration.code}/" } ?: registration.url.let { if (it.endsWith("/")) it else "$it/" })
    private var last = 0L

    /** Whether this server has had the meet's meet.json from us; if it then says it has none, it lost the meet. */
    private var meetSent = false

    /** The server's host, for messages. */
    val host: String get() = base.host

    @Synchronized
    private fun nextVersion(): Long = maxOf(clock(), last + 1).also { last = it }

    override fun write(path: String, text: String) {
        val type = if (path.endsWith(".html")) "text/html; charset=utf-8" else "application/json; charset=utf-8"
        val response = check(request(path).header("Content-Type", type).PUT(java.net.http.HttpRequest.BodyPublishers.ofString(text)).build())
        if (response.headers().firstValue(dev.onemeet.live.LiveApi.NEW_MEET_HEADER).orElse(null) == "true" && meetSent) {
            meetSent = false
            throw dev.onemeet.app.live.DestinationEmptied("The results server at ${base.host} lost this meet; sending it again")
        }
        if (path == dev.onemeet.live.LivePaths.MEET) meetSent = true
    }

    override fun delete(path: String) {
        check(request(path).DELETE().build())
    }

    private fun request(path: String) = java.net.http.HttpRequest.newBuilder(base.resolve(path))
        .timeout(ResultsServerClient.TIMEOUT)
        .header("Authorization", "Bearer ${registration.token}")
        .header(dev.onemeet.live.LiveApi.VERSION_HEADER, "${nextVersion()}")

    private fun check(request: java.net.http.HttpRequest): java.net.http.HttpResponse<String> {
        val response = ResultsServerClient.send(http, request)
        val status = response.statusCode()
        when {
            status in 200..299 -> Unit
            status == 409 -> Unit // a newer version is already there: nothing to do
            status == 401 -> throw IOException("The results server at ${base.host} doesn't accept this computer's uploads for this meet. Choose New address")
            status == 404 -> throw IOException("The results server at ${base.host} doesn't know this meet. Choose New address")
            else -> throw IOException("The results server at ${base.host} answered $status")
        }
        return response
    }
}
