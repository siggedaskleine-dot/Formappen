package se.formpoangen.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import se.formpoangen.data.Fixture
import se.formpoangen.data.Load
import se.formpoangen.data.PastMatch
import se.formpoangen.data.TeamForm
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val shortDate = DateTimeFormatter.ofPattern("d/M")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(vm: MainViewModel, f: Fixture, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(f.leagueName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Tillbaka")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Header(vm, f)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TeamColumn(vm, f, f.home.id, f.home.name, Modifier.weight(1f))
                TeamColumn(vm, f, f.away.id, f.away.name, Modifier.weight(1f))
            }
            Text(
                "Poäng = 0,1 × gjorda mål − 0,1 × insläppta mål i lagets 5 senaste matcher.",
                style = MaterialTheme.typography.bodySmall,
                color = Neutral,
            )
        }
    }
}

@Composable
private fun Header(vm: MainViewModel, f: Fixture) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(f.country, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(f.home.name, Modifier.weight(1f), textAlign = TextAlign.End, fontWeight = FontWeight.Bold)
                Text(
                    if (f.isNotStarted || f.goalsHome == null) kickoff(f) else "${f.goalsHome} – ${f.goalsAway}",
                    Modifier.padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(f.away.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
            }
            Text(statusText(f), style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(12.dp))
            val diff = vm.diffOf(f)
            Text(
                if (diff == null) "Poängskillnad: –" else "Poängskillnad (hemma − borta): ${formatScore(diff)}",
                color = scoreColor(diff),
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            when (val o = vm.odds[f.id]) {
                is Load.Ready -> {
                    val odds = o.value
                    if (odds == null) {
                        Text("Inga odds hittades", color = Neutral)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OddBox("1", odds.home); OddBox("X", odds.draw); OddBox("2", odds.away)
                        }
                        Text(odds.bookmaker, style = MaterialTheme.typography.labelSmall, color = Neutral)
                    }
                }
                is Load.Loading -> Text("Hämtar odds…", color = Neutral)
                is Load.Failed -> Text("Odds: ${o.message}", color = Negative, style = MaterialTheme.typography.bodySmall)
                null -> if (!f.isNotStarted) Text("Odds visas bara före avspark", color = Neutral, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun OddBox(label: String, value: String) {
    Column(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall)
        Text(value.ifEmpty { "–" }, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TeamColumn(vm: MainViewModel, f: Fixture, teamId: Int, name: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(10.dp)) {
            Text(name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            when (val s = vm.forms[teamId]) {
                is Load.Ready -> FormContent(s.value)
                is Load.Failed -> {
                    Text(s.message, color = Negative, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { vm.fetchNow(f) }) { Text("Försök igen") }
                }
                else -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
private fun FormContent(form: TeamForm) {
    Text(
        formatScore(form.score),
        style = MaterialTheme.typography.headlineMedium,
        color = scoreColor(form.score),
        fontWeight = FontWeight.Bold,
    )
    Text("Gjorda ${form.goalsFor} · Insläppta ${form.goalsAgainst}", style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        form.matches.reversed().forEach { ResultBadge(it.result) }
    }
    Spacer(Modifier.height(6.dp))
    HorizontalDivider()
    if (form.matches.isEmpty()) Text("Inga spelade matcher hittades", color = Neutral, style = MaterialTheme.typography.bodySmall)
    form.matches.forEach { MatchLine(it) }
}

@Composable
private fun ResultBadge(r: Char) {
    val color = when (r) { 'V' -> Positive; 'F' -> Negative; else -> Neutral }
    Box(
        Modifier.size(20.dp).clip(RoundedCornerShape(4.dp)).background(color),
        contentAlignment = Alignment.Center,
    ) { Text(r.toString(), color = Color.White, style = MaterialTheme.typography.labelSmall) }
}

@Composable
private fun MatchLine(m: PastMatch) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                Instant.ofEpochSecond(m.timestamp).atZone(ZoneId.systemDefault()).format(shortDate),
                style = MaterialTheme.typography.labelSmall,
                color = Neutral,
                modifier = Modifier.width(32.dp),
            )
            Text(
                (if (m.atHome) "H " else "B ") + m.opponent,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val c = when (m.result) { 'V' -> Positive; 'F' -> Negative; else -> Neutral }
            Text("${m.goalsFor}–${m.goalsAgainst}", color = c, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
        }
    }
}
