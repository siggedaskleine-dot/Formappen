package se.formpoangen.data

import org.json.JSONArray
import org.json.JSONObject

object Parsers {

    private val PLAYED = setOf("FT", "AET", "PEN", "AWD", "WO")

    fun fixtures(body: String): List<Fixture> {
        val arr = JSONObject(body).optJSONArray("response") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val fx = o.getJSONObject("fixture")
            val league = o.getJSONObject("league")
            val teams = o.getJSONObject("teams")
            val goals = o.optJSONObject("goals")
            val status = fx.optJSONObject("status")
            Fixture(
                id = fx.getInt("id"),
                timestamp = fx.optLong("timestamp"),
                statusShort = status?.optString("short") ?: "NS",
                elapsed = status?.optIntOrNull("elapsed"),
                leagueId = league.optInt("id"),
                leagueName = league.optString("name"),
                country = league.optString("country"),
                home = team(teams.getJSONObject("home")),
                away = team(teams.getJSONObject("away")),
                goalsHome = goals?.optIntOrNull("home"),
                goalsAway = goals?.optIntOrNull("away"),
            )
        }
    }

    fun form(teamId: Int, body: String): TeamForm {
        val matches = fixtures(body)
            .filter { it.statusShort in PLAYED && it.goalsHome != null && it.goalsAway != null }
            .sortedByDescending { it.timestamp }
            .take(5)
            .map { f ->
                val atHome = f.home.id == teamId
                PastMatch(
                    timestamp = f.timestamp,
                    opponent = if (atHome) f.away.name else f.home.name,
                    atHome = atHome,
                    goalsFor = if (atHome) f.goalsHome!! else f.goalsAway!!,
                    goalsAgainst = if (atHome) f.goalsAway!! else f.goalsHome!!,
                    league = f.leagueName,
                )
            }
        return TeamForm(teamId, matches)
    }

    /** Plockar 1X2-oddset ("Match Winner", bet id 1) från första spelbolaget som har det. */
    fun odds(body: String): Odds? {
        val arr = JSONObject(body).optJSONArray("response") ?: return null
        if (arr.length() == 0) return null
        val bookmakers = arr.getJSONObject(0).optJSONArray("bookmakers") ?: return null
        for (b in 0 until bookmakers.length()) {
            val bm = bookmakers.getJSONObject(b)
            val bets = bm.optJSONArray("bets") ?: continue
            for (j in 0 until bets.length()) {
                val bet = bets.getJSONObject(j)
                if (bet.optInt("id") != 1) continue
                val values = bet.optJSONArray("values") ?: continue
                var h = ""; var d = ""; var a = ""
                for (k in 0 until values.length()) {
                    val v = values.getJSONObject(k)
                    when (v.optString("value")) {
                        "Home" -> h = v.optString("odd")
                        "Draw" -> d = v.optString("odd")
                        "Away" -> a = v.optString("odd")
                    }
                }
                if (h.isNotEmpty() && a.isNotEmpty()) return Odds(h, d, a, bm.optString("name"))
            }
        }
        return null
    }

    /** Minimal JSON i samma format som /odds-svaret, så att cachen hålls liten. */
    fun oddsBody(o: Odds?): String {
        val response = JSONArray()
        if (o != null) {
            val values = JSONArray()
                .put(JSONObject().put("value", "Home").put("odd", o.home))
                .put(JSONObject().put("value", "Draw").put("odd", o.draw))
                .put(JSONObject().put("value", "Away").put("odd", o.away))
            val bet = JSONObject().put("id", 1).put("values", values)
            val bm = JSONObject().put("name", o.bookmaker).put("bets", JSONArray().put(bet))
            response.put(JSONObject().put("bookmakers", JSONArray().put(bm)))
        }
        return JSONObject().put("response", response).toString()
    }

    private fun team(o: JSONObject) = Team(o.optInt("id"), o.optString("name"))

    private fun JSONObject.optIntOrNull(name: String): Int? =
        if (isNull(name) || !has(name)) null else optInt(name)
}
