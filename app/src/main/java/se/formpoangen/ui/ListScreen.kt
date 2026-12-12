package se.formpoangen.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import se.formpoangen.data.Fixture
import se.formpoangen.data.Load
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale("sv", "SE"))

fun kickoff(f: Fixture): String =
    Instant.ofEpochSecond(f.timestamp).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFmt)

fun statusText(f: Fixture): String = when {
    f.isLive -> if (f.statusShort == "HT") "Paus" else "${f.elapsed ?: ""}'"
    f.isFinished -> "Slut"
    f.statusShort == "PST" -> "Uppskj."
    f.statusShort == "CANC" -> "Inställd"
    else -> kickoff(f)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(vm: MainViewModel) {
    var showSettings by remember { mutableStateOf(vm.apiKey.isBlank()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("FormPoängen", fontWeight = FontWeight.Bold)
                        vm.quotaText?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { vm.load(force = true) }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Uppdatera")
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Inställningar")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            DayBar(vm)
            SearchField(vm)
            SortBar(vm)
            if (vm.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            HorizontalDivider()

            val list = vm.visibleFixtures()
            when {
                vm.error != null && vm.fixtures.isEmpty() -> Message("Kunde inte hämta matcher:\n${vm.error}")
                !vm.loading && vm.fixtures.isEmpty() -> Message("Inga matcher hittades för dagen.")
                else -> {
                    val (done, teams) = vm.formProgress()
                    Text(
                        "${list.size} matcher" + (if (list.size != vm.fixtures.size) " (av ${vm.fixtures.size})" else "") +
                            " · form för $done av $teams lag",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(list, key = { it.id }) { f ->
                            // Hämta form/odds först när raden har synts en kort stund.
                            LaunchedEffect(f.id, vm.autoFetch) {
                                delay(700)
                                vm.onRowVisible(f)
                            }
                            DisposableEffect(f.id) { onDispose { vm.onRowHidden(f) } }
                            FixtureRow(vm, f)
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    if (showSettings) SettingsDialog(vm) { showSettings = false }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center)
    }
}

@Composable
private fun DayBar(vm: MainViewModel) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TextButton(onClick = { vm.changeDay(-1) }) { Text("‹ Föregående") }
        val label = when (vm.date) {
            LocalDate.now() -> "Idag"
            LocalDate.now().plusDays(1) -> "Imorgon"
            LocalDate.now().minusDays(1) -> "Igår"
            else -> vm.date.format(dayFmt)
        }
        Text(label, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = { vm.changeDay(1) }) { Text("Nästa ›") }
    }
}

@Composable
private fun SearchField(vm: MainViewModel) {
    OutlinedTextField(
        value = vm.query,
        onValueChange = { vm.query = it },
        placeholder = { Text("Sök lag, liga eller land") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            if (vm.query.isNotEmpty()) {
                IconButton(onClick = { vm.query = "" }) { Icon(Icons.Filled.Clear, contentDescription = "Rensa") }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
    )
}

@Composable
private fun SortBar(vm: MainViewModel) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SortMode.entries.forEach { mode ->
            FilterChip(
                selected = vm.sort == mode,
                onClick = { vm.sort = mode },
                label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) },
            )
        }
        FilterChip(
            selected = vm.hideFinished,
            onClick = { vm.hideFinished = !vm.hideFinished },
            label = { Text("Dölj spelade", style = MaterialTheme.typography.labelMedium) },
        )
    }
}

@Composable
private fun FixtureRow(vm: MainViewModel, f: Fixture) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { vm.open(f) }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(52.dp)) {
            Text(
                statusText(f),
                fontWeight = FontWeight.SemiBold,
                color = if (f.isLive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (f.goalsHome != null && !f.isNotStarted) {
                Text("${f.goalsHome}–${f.goalsAway}", style = MaterialTheme.typography.bodySmall)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                "${f.country} · ${f.leagueName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TeamLine(vm, f.home.id, f.home.name)
            TeamLine(vm, f.away.id, f.away.name)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(min = 64.dp)) {
            val diff = vm.diffOf(f)
            Text(
                if (diff == null) "" else "Diff ${formatScore(diff)}",
                style = MaterialTheme.typography.labelMedium,
                color = scoreColor(diff),
                fontWeight = FontWeight.SemiBold,
            )
            OddsText(vm, f)
        }
    }
}

@Composable
private fun TeamLine(vm: MainViewModel, teamId: Int, name: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(6.dp))
        when (val s = vm.forms[teamId]) {
            is Load.Ready -> Text(
                formatScore(s.value.score),
                color = scoreColor(s.value.score),
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium,
            )
            is Load.Loading -> CircularProgressIndicator(Modifier.width(12.dp), strokeWidth = 2.dp)
            is Load.Failed -> Text("!", color = Negative)
            null -> {}
        }
    }
}

@Composable
private fun OddsText(vm: MainViewModel, f: Fixture) {
    when (val o = vm.odds[f.id]) {
        is Load.Ready -> o.value?.let {
            Text(
                "${it.home}  ${it.draw}  ${it.away}",
                style = MaterialTheme.typography.labelSmall,
            )
        } ?: Text("inga odds", style = MaterialTheme.typography.labelSmall, color = Neutral)
        is Load.Loading -> Text("odds…", style = MaterialTheme.typography.labelSmall, color = Neutral)
        else -> {}
    }
}

@Composable
private fun SettingsDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    var key by remember { mutableStateOf(vm.apiKey) }
    var auto by remember { mutableStateOf(vm.autoFetch) }
    var withOdds by remember { mutableStateOf(vm.fetchOdds) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Inställningar") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("API-Football-nyckel") },
                    singleLine = true,
                )
                SettingSwitch(
                    if (vm.bigPlan) "Hämta form automatiskt för alla matcher" else "Hämta form automatiskt för matcher som syns",
                    "Av: formen hämtas bara när du öppnar en match.",
                    auto,
                ) { auto = it }
                SettingSwitch(
                    "Hämta odds",
                    if (vm.bigPlan) "Hämtas för hela dagen på en gång." else "Kostar ett anrop per match som inte startat.",
                    withOdds,
                ) { withOdds = it }
                Text(vm.planText, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { vm.clearCache() }) { Text("Töm cache") }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.saveSettings(key, auto, withOdds); onDismiss() }) { Text("Spara") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Avbryt") } },
    )
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Neutral)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
