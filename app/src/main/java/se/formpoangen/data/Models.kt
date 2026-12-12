package se.formpoangen.data

data class Team(val id: Int, val name: String)

data class Fixture(
    val id: Int,
    val timestamp: Long,          // sekunder sedan epoch
    val statusShort: String,      // NS, 1H, HT, 2H, FT, PST ...
    val elapsed: Int?,
    val leagueId: Int,
    val leagueName: String,
    val country: String,
    val home: Team,
    val away: Team,
    val goalsHome: Int?,
    val goalsAway: Int?,
) {
    val isLive: Boolean get() = statusShort in LIVE
    val isFinished: Boolean get() = statusShort in FINISHED
    val isNotStarted: Boolean get() = statusShort == "NS" || statusShort == "TBD"

    companion object {
        val LIVE = setOf("1H", "HT", "2H", "ET", "BT", "P", "LIVE", "INT", "SUSP")
        val FINISHED = setOf("FT", "AET", "PEN")
    }
}

/** En av lagets senaste matcher, sett från lagets perspektiv. */
data class PastMatch(
    val timestamp: Long,
    val opponent: String,
    val atHome: Boolean,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val league: String,
) {
    val result: Char get() = when {
        goalsFor > goalsAgainst -> 'V'
        goalsFor < goalsAgainst -> 'F'
        else -> 'O'
    }
}

data class TeamForm(val teamId: Int, val matches: List<PastMatch>) {
    val goalsFor: Int get() = matches.sumOf { it.goalsFor }
    val goalsAgainst: Int get() = matches.sumOf { it.goalsAgainst }

    /** +0.1 per gjort mål, -0.1 per insläppt mål, de 5 senaste matcherna. */
    val score: Double get() = (goalsFor - goalsAgainst) / 10.0
}

data class Odds(val home: String, val draw: String, val away: String, val bookmaker: String)

/** Laddningsstatus för saker som hämtas en och en. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}
