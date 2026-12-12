package se.formpoangen.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

class Repository(private val api: ApiClient, private val cache: Cache) {

    val dailyRemaining: Int? get() = api.dailyRemaining
    val dailyLimit: Int? get() = api.dailyLimit
    val perMinute: Int get() = api.perMinute

    /** Dagens matcher i alla ligor. Ett anrop, cachas i 30 min (eller tvingas om). */
    suspend fun fixtures(date: LocalDate, force: Boolean): List<Fixture> {
        val key = "fixtures_$date"
        val cached = if (force) null else cache.get(key, 30 * Cache.MINUTE)
        val body = cached ?: api.get(
            "/fixtures",
            mapOf("date" to date.toString(), "timezone" to ZoneId.systemDefault().id),
        ).also { cache.put(key, it) }
        return Parsers.fixtures(body)
    }

    /** Lagets 5 senaste matcher. Cachas i 24 h. */
    suspend fun form(teamId: Int): TeamForm {
        val key = "form_$teamId"
        val body = cache.get(key, 24 * Cache.HOUR)
            ?: api.get("/fixtures", mapOf("team" to "$teamId", "last" to "5"))
                .also { cache.put(key, it) }
        return Parsers.form(teamId, body)
    }

    /** 1X2-odds för en match. Cachas i 6 h. */
    suspend fun odds(fixtureId: Int): Odds? {
        val key = "odds_$fixtureId"
        cache.get(key, 6 * Cache.HOUR)?.let { return Parsers.odds(it) }
        val odds = Parsers.odds(api.get("/odds", mapOf("fixture" to "$fixtureId", "bet" to "1")))
        cache.put(key, Parsers.oddsBody(odds))
        return odds
    }

    /**
     * Alla 1X2-odds för ett datum, sida för sida (för större planer).
     * Varje match sparas i cachen som om den hämtats en och en.
     * Returnerar id:n på matcherna som fick odds.
     */
    suspend fun oddsForDate(date: LocalDate, onPage: (Map<Int, Odds>) -> Unit): Set<Int> {
        val doneKey = "odds_date_$date"
        val found = mutableSetOf<Int>()
        if (cache.get(doneKey, 6 * Cache.HOUR) != null) return found
        var page = 1
        var total = 1
        while (page <= total) {
            val body = api.get(
                "/odds",
                mapOf("date" to date.toString(), "bet" to "1", "page" to "$page", "timezone" to ZoneId.systemDefault().id),
            )
            val json = JSONObject(body)
            total = json.optJSONObject("paging")?.optInt("total", 1) ?: 1
            val arr = json.optJSONArray("response") ?: JSONArray()
            val result = mutableMapOf<Int, Odds>()
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                val id = item.optJSONObject("fixture")?.optInt("id") ?: continue
                val odds = Parsers.odds(JSONObject().put("response", JSONArray().put(item)).toString())
                cache.put("odds_$id", Parsers.oddsBody(odds))
                odds?.let { result[id] = it }
            }
            found += result.keys
            onPage(result)
            page++
        }
        cache.put(doneKey, "1")
        return found
    }

    fun cachedOdds(fixtureId: Int): Odds? =
        cache.get("odds_$fixtureId", 6 * Cache.HOUR)?.let { Parsers.odds(it) }

    fun hasCachedForm(teamId: Int) = cache.get("form_$teamId", 24 * Cache.HOUR) != null
    fun hasCachedOdds(fixtureId: Int) = cache.get("odds_$fixtureId", 6 * Cache.HOUR) != null

    fun clearCache() = cache.clear()
    fun prune() = cache.prune()
}
