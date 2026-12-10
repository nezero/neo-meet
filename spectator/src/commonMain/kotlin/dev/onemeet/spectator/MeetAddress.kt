package dev.onemeet.spectator

/**
 * Where a live meet's documents are: [base] is the folder `meet.json` sits in, ending in "/".
 * `https://live.example.org/meets/K7WQ3P/` on a results server, `http://192.168.1.20:8080/` on a laptop at
 * the pool, or any web folder One Meet publishes into.
 */
data class MeetAddress(val base: String) {
    /** The meet code on a results server, or `null` elsewhere. */
    val code: String? get() = Regex("/meets/([A-Z0-9]{6})/$").find(base)?.groupValues?.get(1)

    /** For lists: the host plus the code, or the address without its scheme. */
    val short: String get() = base.substringAfter("://").removeSuffix("/")

    companion object {
        private val CODE = Regex("[A-HJKMNP-Za-hjkmnp-z2-9]{6}")
        private val HOST = Regex("[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?(\\.[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?)*(:[0-9]{1,5})?")

        /**
         * Reads what someone typed or scanned: a meet's link (with or without `https://`, `index.html` or
         * `#/event/…`), a laptop's address (`192.168.1.20:8080`), or a six-letter meet code on [server].
         * Returns `null` for anything else, or a code without a server.
         */
        fun parse(text: String, server: String? = null): MeetAddress? {
            val typed = text.trim()
            if (typed.isEmpty() || typed.any { it.isWhitespace() }) return null
            if (CODE.matches(typed)) {
                val home = server?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return null
                return MeetAddress("$home/meets/${typed.uppercase()}/")
            }
            val withScheme = when {
                typed.startsWith("http://", ignoreCase = true) || typed.startsWith("https://", ignoreCase = true) -> typed
                '.' !in typed && ':' !in typed && !typed.startsWith("localhost") -> return null
                isLocal(typed.substringBefore('/')) -> "http://$typed"
                else -> "https://$typed"
            }
            val scheme = withScheme.substringBefore("://").lowercase()
            val rest = withScheme.substringAfter("://").substringBefore('#').substringBefore('?')
            val host = rest.substringBefore('/')
            // A real host: a name with a dot (or localhost), or an IP address, and maybe a port.
            val name = host.substringBefore(':')
            if (!HOST.matches(host) || (name != "localhost" && '.' !in name)) return null
            var path = rest.removePrefix(host).removeSuffix("index.html").removeSuffix("meet.json")
            if (!path.endsWith("/")) path += "/"
            // A results server's meet: keep the code in capitals so the same meet is always the same address.
            path = path.replace(Regex("/meets/([A-Za-z0-9]{6})/$")) { "/meets/${it.groupValues[1].uppercase()}/" }
            return MeetAddress("$scheme://${host.lowercase()}$path")
        }

        /** Addresses on a local network, where there's no HTTPS: IP addresses, `localhost`, `*.local`. */
        private fun isLocal(hostAndPort: String): Boolean {
            val host = hostAndPort.substringBefore(':').lowercase()
            return host == "localhost" || host.endsWith(".local") || Regex("\\d{1,3}(\\.\\d{1,3}){3}").matches(host)
        }
    }
}
