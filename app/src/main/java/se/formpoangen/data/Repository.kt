package se.formpoangen.data

import java.time.LocalDate
import java.time.ZoneId

class Repository(private val api: ApiClient, private val cache: Cache) {

    val dailyRemaining: Int? get() = api.dailyRemaining
    val dailyLimit: Int? get() = api.dailyLimit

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
        val body = cache.get(key, 6 * Cache.HOUR)
            ?: api.get("/odds", mapOf("fixture" to "$fixtureId", "bet" to "1"))
                .also { cache.put(key, it) }
        return Parsers.odds(body)
    }

    fun hasCachedForm(teamId: Int) = cache.get("form_$teamId", 24 * Cache.HOUR) != null
    fun hasCachedOdds(fixtureId: Int) = cache.get("odds_$fixtureId", 6 * Cache.HOUR) != null

    fun clearCache() = cache.clear()
    fun prune() = cache.prune()
}
