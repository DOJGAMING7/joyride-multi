package inc.`fun`.joyride.agent

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** Why a request failed, in terms of what to try next. */
internal enum class Failure {
    /** This model's rate or daily limit. Another model may still work. */
    LIMIT,
    /** The whole account is out of credit. */
    CREDIT,
    /** The key itself was refused. */
    AUTH,
    /** This model does not exist here, or the account may not use it. */
    MISSING,
    SERVER, NETWORK,
    /** The model refused the request. Never shop around for one that agrees. */
    DECLINED,
    OTHER;

    companion object {
        fun of(status: Int, body: String): Failure {
            val text = body.lowercase()
            val broke = listOf("insufficient_quota", "insufficient balance", "insufficient credit", "credit balance").any { it in text }
            return when {
                "flagged" in text && status in listOf(400, 403) -> DECLINED
                status == 402 || (broke && status in listOf(400, 403, 429)) -> CREDIT
                status == 429 -> LIMIT
                status == 401 -> AUTH
                // Google reports a wrong key as a bad request.
                (status == 400 || status == 403) && ("api key not valid" in text || "api_key_invalid" in text) -> AUTH
                status == 403 || status == 404 || status == 410 -> MISSING
                status >= 500 -> SERVER
                else -> OTHER
            }
        }
    }
}

/** Works out when a limited model can be used again. All times are epoch milliseconds. */
internal object Limits {
    private const val MINUTE = 60_000L
    private const val LONGEST = 26 * 60 * MINUTE
    private val pacific = ZoneId.of("America/Los_Angeles")
    private val phrase = Regex("(?:retry|try again) in ((?:\\d+(?:\\.\\d+)?(?:ms|h|m|s))+)")
    private val part = Regex("(\\d+(?:\\.\\d+)?)(ms|h|m|s)")
    private val delay = Regex("\"retrydelay\"\\s*:\\s*\"(\\d+(?:\\.\\d+)?)s\"")
    private val reset = Regex("x-ratelimit-reset\"\\s*:\\s*\"?(\\d{13})")

    fun until(provider: LlmProvider, body: String, retryAfter: String?, now: Long): Long {
        val text = body.lowercase()
        val daily = listOf("perday", "per day", "per-day", "(rpd)", "(tpd)", "daily").any { it in text }
        // Gemini names a short delay even when the day's quota is gone. That one returns at midnight Pacific time.
        val at = if (provider == LlmProvider.GEMINI && daily) midnight(now, pacific)
            else reset.find(text)?.groupValues?.get(1)?.toLongOrNull()
                ?: retryAfter?.trim()?.toDoubleOrNull()?.let { now + (it * 1000).toLong() }
                ?: phrase.find(text)?.let { now + millis(it.groupValues[1]) }
                ?: delay.find(text)?.let { now + (it.groupValues[1].toDouble() * 1000).toLong() }
                ?: if (daily) midnight(now, ZoneOffset.UTC) else now + MINUTE
        return at.coerceIn(now + 1000, now + LONGEST)
    }

    private fun millis(value: String) = part.findAll(value).sumOf {
        val amount = it.groupValues[1].toDouble()
        when (it.groupValues[2]) {
            "h" -> amount * 60 * MINUTE
            "m" -> amount * MINUTE
            "s" -> amount * 1000
            else -> amount
        }
    }.toLong()

    private fun midnight(now: Long, zone: ZoneId) = Instant.ofEpochMilli(now).atZone(zone)
        .truncatedTo(ChronoUnit.DAYS).plusDays(1).toInstant().toEpochMilli()

    /** "3 h 5 min", "40 s". */
    fun spoken(ms: Long): String {
        val seconds = (ms + 999) / 1000
        val minutes = (seconds + 59) / 60
        return when {
            seconds < 90 -> "$seconds s"
            minutes < 60 -> "$minutes min"
            minutes % 60 == 0L -> "${minutes / 60} h"
            else -> "${minutes / 60} h ${minutes % 60} min"
        }
    }
}
