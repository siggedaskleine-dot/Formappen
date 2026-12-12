package se.formpoangen.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class ApiException(message: String, val rateLimited: Boolean = false) : Exception(message)

/**
 * Tunn klient mot API-Football (api-sports v3).
 * Respekterar gratisnivåns gräns på 10 anrop per minut.
 */
class ApiClient(
    private val keyProvider: () -> String,
    initialDailyLimit: Int?,
    initialPerMinute: Int?,
) {

    /** Gränser och kvarvarande anrop enligt API:ts svarshuvuden (planen styr dem). */
    @Volatile var dailyRemaining: Int? = null
        private set
    @Volatile var dailyLimit: Int? = initialDailyLimit
        private set
    @Volatile var perMinute: Int = initialPerMinute ?: 10
        private set

    private val mutex = Mutex()
    private val recentCalls = ArrayDeque<Long>()

    suspend fun get(path: String, params: Map<String, String>): String {
        val key = keyProvider().trim()
        if (key.isEmpty()) throw ApiException("Ingen API-nyckel. Lägg in den under Inställningar.")
        var attempt = 0
        while (true) {
            awaitSlot()
            try {
                return request(path, params, key)
            } catch (e: ApiException) {
                if (e.rateLimited && attempt < 2) {
                    attempt++
                    delay(61_000)
                    continue
                }
                throw e
            }
        }
    }

    private suspend fun awaitSlot() {
        mutex.withLock {
            while (true) {
                val now = System.currentTimeMillis()
                while (recentCalls.isNotEmpty() && now - recentCalls.first() > 60_000) recentCalls.removeFirst()
                if (recentCalls.size < perMinute) {
                    recentCalls.addLast(now)
                    return
                }
                delay(60_000 - (now - recentCalls.first()) + 500)
            }
        }
    }

    private suspend fun request(path: String, params: Map<String, String>, key: String): String =
        withContext(Dispatchers.IO) {
            val query = params.entries.joinToString("&") {
                "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}"
            }
            val url = URL("$BASE$path?$query")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("x-apisports-key", key)
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = conn.responseCode
                conn.getHeaderField("x-ratelimit-requests-remaining")?.toIntOrNull()?.let { dailyRemaining = it }
                conn.getHeaderField("x-ratelimit-requests-limit")?.toIntOrNull()?.let { dailyLimit = it }
                conn.getHeaderField("X-RateLimit-Limit")?.toIntOrNull()?.takeIf { it > 0 }?.let { perMinute = it }
                if (code == 429) throw ApiException("För många anrop just nu.", rateLimited = true)
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.use { it.readText() } ?: ""
                if (code !in 200..299) throw ApiException("HTTP $code från API:t")
                checkErrors(body)
                body
            } catch (e: java.io.IOException) {
                throw ApiException("Nätverksfel: ${e.message ?: "okänt"}")
            } finally {
                conn.disconnect()
            }
        }

    /** API:t svarar 200 även vid fel; felen ligger i fältet "errors" (lista eller objekt). */
    private fun checkErrors(body: String) {
        val json = try { JSONObject(body) } catch (e: Exception) { throw ApiException("Ogiltigt svar från API:t") }
        val messages = mutableListOf<String>()
        when (val errors = json.opt("errors")) {
            is JSONObject -> errors.keys().forEach { k -> messages += errors.optString(k) }
            is JSONArray -> for (i in 0 until errors.length()) messages += errors.optString(i)
        }
        if (messages.isNotEmpty()) {
            val text = messages.joinToString(" ")
            val limited = text.contains("rate", ignoreCase = true) || text.contains("Too many", ignoreCase = true)
            throw ApiException(text, rateLimited = limited && !text.contains("request limit for the day", true))
        }
    }

    companion object {
        const val BASE = "https://v3.football.api-sports.io"
    }
}
