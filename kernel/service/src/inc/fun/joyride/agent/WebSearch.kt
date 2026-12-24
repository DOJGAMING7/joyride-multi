package inc.`fun`.joyride.agent

import inc.`fun`.joyride.Compat
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Small dependency-free web lookup for the text-only sub-agent bridge. */
internal object WebSearch {
    fun search(query: String): String {
        val q = query.trim().take(500)
        if (q.isEmpty()) return "Empty query."
        val conn = URL("https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(q, "UTF-8"))
            .openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) Joyride/1.0")
        return try {
            if (conn.responseCode != 200) return "Web search returned HTTP ${conn.responseCode}."
            val html = String(Compat.readUpTo(conn.inputStream, 700_000), Charsets.UTF_8)
            val stripped = html.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
                .replace(Regex("<[^>]+>"), " ")
                .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&nbsp;", " ").replace(Regex("\\s+"), " ").trim()
            stripped.take(4000).ifEmpty { "No results found." }
        } catch (_: IOException) {
            "Web search is unavailable right now."
        } catch (_: Exception) {
            "Web search failed."
        } finally {
            conn.disconnect()
        }
    }
}
