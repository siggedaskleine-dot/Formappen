package se.formpoangen.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import se.formpoangen.BuildConfig
import se.formpoangen.data.ApiClient
import se.formpoangen.data.ApiException
import se.formpoangen.data.Cache
import se.formpoangen.data.Fixture
import se.formpoangen.data.Load
import se.formpoangen.data.Odds
import se.formpoangen.data.Repository
import se.formpoangen.data.TeamForm
import java.time.LocalDate
import kotlin.math.abs

enum class SortMode(val label: String) {
    TIME("Starttid"),
    DIFF("Poängskillnad"),
    BEST("Bästa lag"),
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var apiKey by mutableStateOf(prefs.getString("api_key", null) ?: BuildConfig.API_KEY)
        private set
    var autoFetch by mutableStateOf(prefs.getBoolean("auto_fetch", true))
        private set
    var fetchOdds by mutableStateOf(prefs.getBoolean("fetch_odds", true))
        private set

    private val repo = Repository(
        ApiClient(
            keyProvider = { apiKey },
            initialDailyLimit = prefs.getInt("daily_limit", 0).takeIf { it > 0 },
            initialPerMinute = prefs.getInt("per_minute", 0).takeIf { it > 0 },
        ),
        Cache(app),
    )

    /** Större plan (t.ex. Pro): hämta form för alla matcher och odds i klump. */
    val bigPlan: Boolean get() = (repo.dailyLimit ?: 0) >= BIG_PLAN_DAILY

    var date by mutableStateOf(LocalDate.now())
        private set
    var fixtures by mutableStateOf<List<Fixture>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var sort by mutableStateOf(SortMode.TIME)
    var query by mutableStateOf("")
    var hideFinished by mutableStateOf(false)
    var selected by mutableStateOf<Fixture?>(null)
    var quotaText by mutableStateOf<String?>(null)
        private set
    var planText by mutableStateOf(planDescription())
        private set

    val forms = mutableStateMapOf<Int, Load<TeamForm>>()
    val odds = mutableStateMapOf<Int, Load<Odds?>>()

    // ---- Kö för form/odds-anrop: prioriterad, en i taget, med 10/min-spärr i klienten ----
    private class Job(val key: String, val action: suspend () -> Unit) {
        val owners = mutableSetOf<Int>()   // fixture-id:n som vill ha jobbet; DETAIL = klickad match
        var priority = 0
        var seq = 0L
    }

    private val pending = LinkedHashMap<String, Job>()
    private val inFlight = mutableSetOf<String>()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var seqCounter = 0L

    init {
        repo.prune()
        repeat(WORKERS) { viewModelScope.launch { worker() } }
        updateQuota()
        load(force = false)
    }

    fun load(force: Boolean) {
        viewModelScope.launch {
            loading = true
            error = null
            try {
                fixtures = repo.fixtures(date, force)
                updateQuota()
                preloadAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Okänt fel"
            } finally {
                loading = false
                updateQuota()
            }
        }
    }

    fun changeDay(delta: Long) {
        date = date.plusDays(delta)
        fixtures = emptyList()
        synchronized(pending) { pending.clear() }
        load(force = false)
    }

    /** På en stor plan: köa form för alla lag och odds för hela dagen, med låg prioritet. */
    private fun preloadAll() {
        if (!bigPlan || !autoFetch) return
        val day = date
        val list = fixtures
        if (fetchOdds) enqueue("odds_date_$day", 0, BACKGROUND) { loadOddsForDate(day, list) }
        for (f in list) {
            for (team in listOf(f.home, f.away)) {
                if (forms[team.id] is Load.Ready) continue
                enqueue("form_${team.id}", 0, BACKGROUND) { loadForm(team.id) }
            }
        }
    }

    private suspend fun loadOddsForDate(day: java.time.LocalDate, list: List<Fixture>) {
        try {
            val found = repo.oddsForDate(day) { page ->
                page.forEach { (id, o) -> odds[id] = Load.Ready(o) }
            }
            if (found.isNotEmpty()) {
                // Matcher som saknades i dagens oddslista: läs från cache eller markera "inga odds".
                for (f in list) {
                    if (f.id in found || odds[f.id] is Load.Ready || !f.isNotStarted) continue
                    odds[f.id] = Load.Ready(repo.cachedOdds(f.id))
                }
            } else {
                // Redan hämtat tidigare: fyll från cache.
                for (f in list) {
                    if (odds[f.id] is Load.Ready || !f.isNotStarted) continue
                    repo.cachedOdds(f.id)?.let { odds[f.id] = Load.Ready(it) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Faller tillbaka på odds per match när raderna syns.
        }
    }

    /** Raden syns på skärmen: hämta om automatisk hämtning är på eller om datan redan finns i cache. */
    fun onRowVisible(f: Fixture) {
        val cachedOnly = !autoFetch
        enqueueFor(f, priority = 1, owner = f.id, cachedOnly = cachedOnly)
    }

    fun onRowHidden(f: Fixture) {
        synchronized(pending) {
            val it = pending.values.iterator()
            while (it.hasNext()) {
                val job = it.next()
                job.owners.remove(f.id)
                if (job.owners.isEmpty()) it.remove()
            }
        }
    }

    /** Användaren ber uttryckligen om data för en match (klick eller knapp). */
    fun fetchNow(f: Fixture) = enqueueFor(f, priority = 10, owner = DETAIL, cachedOnly = false)

    fun open(f: Fixture) {
        selected = f
        fetchNow(f)
    }

    private fun enqueueFor(f: Fixture, priority: Int, owner: Int, cachedOnly: Boolean) {
        for (team in listOf(f.home, f.away)) {
            if (forms[team.id] is Load.Ready) continue
            if (cachedOnly && !repo.hasCachedForm(team.id)) continue
            enqueue("form_${team.id}", priority, owner) { loadForm(team.id) }
        }
        if (fetchOdds && odds[f.id] !is Load.Ready && f.isNotStarted) {
            val skipForBulk = bigPlan && owner != DETAIL && !repo.hasCachedOdds(f.id)
            if (!skipForBulk && !(cachedOnly && !repo.hasCachedOdds(f.id))) {
                enqueue("odds_${f.id}", priority - 1, owner) { loadOdds(f.id) }
            }
        }
    }

    private fun enqueue(key: String, priority: Int, owner: Int, action: suspend () -> Unit) {
        synchronized(pending) {
            if (key in inFlight) return
            val job = pending.getOrPut(key) { Job(key, action) }
            job.owners += owner
            if (priority >= job.priority) {
                job.priority = priority
                job.seq = ++seqCounter   // senast begärda först inom samma prioritet
            }
        }
        wake.trySend(Unit)
    }

    private suspend fun worker() {
        while (true) {
            val job = synchronized(pending) {
                pending.values.maxWithOrNull(compareBy<Job>({ it.priority }, { it.seq }))
                    ?.also { pending.remove(it.key); inFlight += it.key }
            }
            if (job == null) {
                wake.receive()
                continue
            }
            if (job.owners == setOf(BACKGROUND) && (repo.dailyRemaining ?: Int.MAX_VALUE) < RESERVE) {
                // Spara de sista anropen till matcher du faktiskt tittar på.
                synchronized(pending) { inFlight -= job.key }
                continue
            }
            try {
                job.action()
            } finally {
                synchronized(pending) { inFlight -= job.key }
                updateQuota()
            }
        }
    }

    private suspend fun loadForm(teamId: Int) {
        if (forms[teamId] !is Load.Ready) forms[teamId] = Load.Loading
        forms[teamId] = try {
            Load.Ready(repo.form(teamId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Load.Failed(e.message ?: "Fel")
        }
    }

    private suspend fun loadOdds(fixtureId: Int) {
        odds[fixtureId] = Load.Loading
        odds[fixtureId] = try {
            Load.Ready(repo.odds(fixtureId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Load.Failed(e.message ?: "Fel")
        }
    }

    private fun updateQuota() {
        val lim = repo.dailyLimit
        val wasBig = (prefs.getInt("daily_limit", 0)) >= BIG_PLAN_DAILY
        if (lim != null && (lim != prefs.getInt("daily_limit", 0) || repo.perMinute != prefs.getInt("per_minute", 0))) {
            prefs.edit().putInt("daily_limit", lim).putInt("per_minute", repo.perMinute).apply()
            // Första gången vi ser att planen är stor: börja hämta allt.
            if (!wasBig && bigPlan) preloadAll()
        }
        planText = planDescription()
        val rem = repo.dailyRemaining ?: return
        quotaText = if (lim != null) "$rem av $lim anrop kvar idag" else "$rem anrop kvar idag"
    }

    private fun planDescription(): String {
        val lim = repo.dailyLimit
        return if (lim == null) {
            "Din plans gränser visas efter första anropet."
        } else {
            "Din plan: $lim anrop per dag, ${repo.perMinute} per minut. Form sparas i 24 h, odds i 6 h." +
                if (lim >= BIG_PLAN_DAILY) " Formen hämtas för alla dagens matcher." else ""
        }
    }

    // ---- Poäng och sortering ----

    /** "Form hämtad för X av Y lag" för dagens lista. */
    fun formProgress(): Pair<Int, Int> {
        val teams = fixtures.flatMap { listOf(it.home.id, it.away.id) }.toSet()
        return teams.count { forms[it] is Load.Ready } to teams.size
    }

    fun scoreOf(teamId: Int): Double? = (forms[teamId] as? Load.Ready)?.value?.score

    fun visibleFixtures(): List<Fixture> {
        val q = query.trim()
        val filtered = fixtures.filter { f ->
            (!hideFinished || !f.isFinished) &&
                (q.isEmpty() || listOf(f.home.name, f.away.name, f.leagueName, f.country)
                    .any { it.contains(q, ignoreCase = true) })
        }
        val byTime = compareBy<Fixture>({ it.timestamp }, { it.country }, { it.leagueName })
        return when (sort) {
            SortMode.TIME -> filtered.sortedWith(byTime)
            SortMode.DIFF -> filtered.sortedWith(
                compareByDescending<Fixture> { diffOf(it)?.let(::abs) ?: Double.NEGATIVE_INFINITY }.then(byTime)
            )
            SortMode.BEST -> filtered.sortedWith(
                compareByDescending<Fixture> { bestOf(it) ?: Double.NEGATIVE_INFINITY }.then(byTime)
            )
        }
    }

    fun diffOf(f: Fixture): Double? {
        val h = scoreOf(f.home.id) ?: return null
        val a = scoreOf(f.away.id) ?: return null
        return h - a
    }

    private fun bestOf(f: Fixture): Double? =
        listOfNotNull(scoreOf(f.home.id), scoreOf(f.away.id)).maxOrNull()

    // ---- Inställningar ----

    fun saveSettings(key: String, auto: Boolean, withOdds: Boolean) {
        val keyChanged = key.trim() != apiKey
        apiKey = key.trim()
        autoFetch = auto
        fetchOdds = withOdds
        prefs.edit()
            .putString("api_key", apiKey)
            .putBoolean("auto_fetch", auto)
            .putBoolean("fetch_odds", withOdds)
            .apply()
        if (keyChanged || fixtures.isEmpty()) load(force = keyChanged) else preloadAll()
    }

    fun clearCache() {
        repo.clearCache()
        forms.clear()
        odds.clear()
    }

    companion object {
        const val DETAIL = -1
        const val BACKGROUND = -2
        const val BIG_PLAN_DAILY = 1000
        const val WORKERS = 4
        const val RESERVE = 150
    }
}
