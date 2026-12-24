package inc.`fun`.joyride.agent

import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** Finds an AI server on this phone or the same Wi-Fi. Only runs when the user asks for it. */
internal object LocalServers {
    class Found(val url: String, val name: String, val models: List<String>)

    // Ollama, LM Studio, and llama.cpp's own server.
    private val ports = linkedMapOf(11434 to "Ollama", 1234 to "LM Studio", 8080 to "llama.cpp")

    fun find(hosts: List<String> = nearby(), known: Map<Int, String> = ports, timeoutMs: Int = 500): List<Found> {
        val pool = Executors.newFixedThreadPool(64)
        try {
            val open = pool.invokeAll(hosts.flatMap { host -> known.keys.map { port -> Callable {
                val reached = runCatching { Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) } }.isSuccess
                if (reached) host to port else null
            } } }).mapNotNull { runCatching { it.get() }.getOrNull() }
            // An open port proves nothing. Keep only servers that list models.
            return pool.invokeAll(open.map { (host, port) -> Callable {
                val url = "http://$host:$port/v1"
                val config = LlmConfig(LlmProvider.CUSTOM, url, "", "")
                runCatching { LlmClient(config, UrlHttp(3_000, 5_000), retries = 0).models() }.getOrNull()
                    ?.takeIf { it.isNotEmpty() }?.let { list -> Found(url, known.getValue(port), list.map { it.id }) }
            } }).mapNotNull { runCatching { it.get() }.getOrNull() }
        } finally { pool.shutdownNow() }
    }

    /** This phone, then every address that shares its home network. Never a public range. */
    fun nearby(): List<String> {
        val own = runCatching {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
                .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }
        }.getOrDefault(emptyList())
        return listOf("127.0.0.1") + own.flatMap { neighbours(it.hostAddress.orEmpty()) }.distinct()
    }

    internal fun neighbours(address: String): List<String> {
        val prefix = address.substringBeforeLast('.', "")
        if (prefix.isEmpty() || !Endpoint.isLocal(address)) return emptyList()
        return (1..254).map { "$prefix.$it" } - address
    }
}
