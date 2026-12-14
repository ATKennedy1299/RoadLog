@file:OptIn(ExperimentalMaterial3Api::class)

package com.fantasyanalyzer.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fantasyanalyzer.analysis.fmt1
import com.fantasyanalyzer.data.Leader
import com.fantasyanalyzer.data.LeadersState

/** What the Leaders tab shows and how it asks for data. */
data class LeadersActions(
    val state: LeadersState,
    val onRequest: () -> Unit,
    /** NFL week -> that week's top scorers. */
    val weeks: Map<Int, LeadersState> = emptyMap(),
    val onRequestWeek: (Int) -> Unit = {},
)

/** One sortable stat column. [value] null sorts last and shows a dash. */
private class StatColumn(val label: String, val decimals: Boolean = false, val value: (Leader) -> Double?)

private fun stat(label: String, id: Int) = StatColumn(label) { it.stats[id] ?: 0.0 }

/** [num] / [den] from the stat line, times [scale]; a dash when there's nothing to divide by. */
private fun ratio(label: String, num: Int, den: Int, scale: Double = 1.0) = StatColumn(label, decimals = true) {
    val d = it.stats[den] ?: 0.0
    if (d > 0) scale * (it.stats[num] ?: 0.0) / d else null
}

private val GP = StatColumn("GP") { it.games?.toDouble() }

/** Fantasy view: points, how often they score, and how the fantasy world values them. */
private val FANTASY = listOf(
    StatColumn("FPTS", decimals = true) { it.points },
    StatColumn("AVG", decimals = true) { it.average },
    GP,
    StatColumn("ROST%") { it.player.percentOwned },
    StatColumn("START%") { it.player.percentStarted },
)

// ESPN stat ids (checked against ESPN's player data): 0 pass att, 1 completions, 3 pass yds, 4 pass TD,
// 20 INT, 64 times sacked, 23 carries, 24 rush yds, 25 rush TD, 58 targets, 53 receptions, 42 rec yds,
// 43 rec TD, 72 fumbles lost, 83/84 FG made/att, 80 FG 0-39, 77 FG 40-49, 74 FG 50+, 86/87 PAT made/att,
// 99 sacks, 95 INT, 96 fumble recoveries, 106 forced fumbles, 97 blocked kicks, 105 D/ST TDs,
// 120 points allowed, 127 yards allowed.
private fun statColumns(position: String, shares: Shares): List<StatColumn> {
    val tgtShare = StatColumn("TGT%") { shares.targets[it.player.id] }
    val carShare = StatColumn("CAR%") { shares.carries[it.player.id] }
    val receiving = listOf(stat("TGT", 58), stat("REC", 53), ratio("CATCH%", 53, 58, 100.0), stat("YDS", 42),
        ratio("Y/R", 42, 53), stat("TD", 43), tgtShare)
    return listOf(GP) + when (position) {
        "QB" -> listOf(stat("CMP", 1), stat("ATT", 0), ratio("CMP%", 1, 0, 100.0), stat("PYDS", 3), ratio("Y/A", 3, 0),
            stat("PTD", 4), stat("INT", 20), stat("SACKED", 64), stat("CAR", 23), stat("RYDS", 24), stat("RTD", 25),
            stat("FUML", 72))
        "RB" -> listOf(stat("CAR", 23), stat("RYDS", 24), ratio("YPC", 24, 23), stat("RTD", 25), carShare,
            stat("TGT", 58), stat("REC", 53), stat("RECYDS", 42), stat("RECTD", 43), tgtShare, stat("FUML", 72))
        "WR" -> receiving + listOf(stat("CAR", 23), stat("RYDS", 24), stat("FUML", 72))
        "TE" -> receiving + listOf(stat("FUML", 72))
        "K" -> listOf(stat("FGM", 83), stat("FGA", 84), ratio("FG%", 83, 84, 100.0), stat("0-39", 80), stat("40-49", 77),
            stat("50+", 74), stat("XPM", 86), stat("XPA", 87))
        "D/ST" -> listOf(stat("SACK", 99), stat("INT", 95), stat("FR", 96), stat("FF", 106), stat("TD", 105), stat("BLK", 97),
            stat("PA", 120), stat("YA", 127))
        else -> emptyList()
    }
}

/** What a stats table sorts by first: the position's headline number. */
private val STAT_DEFAULT = mapOf("QB" to "PYDS", "RB" to "RYDS", "WR" to "YDS", "TE" to "YDS", "K" to "FGM", "D/ST" to "SACK")

/**
 * Each player's share of his NFL team's targets and carries, in percent, among
 * the RBs, WRs and TEs loaded here (the top 50 at each, which covers nearly all
 * of a team's touches).
 */
private class Shares(val targets: Map<Long, Double> = emptyMap(), val carries: Map<Long, Double> = emptyMap()) {
    companion object {
        fun of(leaders: List<Leader>): Shares {
            val skill = leaders.filter { it.player.position in setOf("RB", "WR", "TE") }.distinctBy { it.player.id }
            fun share(stat: Int): Map<Long, Double> {
                val team = skill.groupBy { it.player.proTeam }.mapValues { (_, l) -> l.sumOf { it.stats[stat] ?: 0.0 } }
                return skill.mapNotNull { l ->
                    val total = team[l.player.proTeam] ?: 0.0
                    if (total <= 0.0) null else l.player.id to 100.0 * (l.stats[stat] ?: 0.0) / total
                }.toMap()
            }
            return Shares(share(58), share(23))
        }
    }
}

private const val ALL = "All"
private val CELL = 56.dp

@Composable
internal fun LeadersScreen(d: Dashboard, myTeam: Int?, actions: LeadersActions) {
    LaunchedEffect(Unit) { actions.onRequest() }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var position by rememberSaveable { mutableStateOf(ALL) }
    var sortBy by rememberSaveable { mutableStateOf("FPTS") }
    var ascending by rememberSaveable { mutableStateOf(false) }
    var weekly by rememberSaveable { mutableStateOf(false) }
    val lastWeek = d.league.currentScoringPeriod.coerceAtLeast(1)
    var week by rememberSaveable(lastWeek) { mutableIntStateOf(lastWeek) }
    if (weekly) LaunchedEffect(week) { actions.onRequestWeek(week) }
    // Weekly: that week's real top scorers; Cumulative: the season's.
    val state = if (weekly) actions.weeks[week] ?: LeadersState(loading = true) else actions.state
    var statsView by rememberSaveable { mutableStateOf(false) }
    // -1 everyone, 0 free agents, otherwise a league team id.
    var owner by rememberSaveable { mutableIntStateOf(-1) }
    val open = LocalOpenPlayer.current
    val ownerIds = remember(d, myTeam) {
        listOf(-1, 0) + listOfNotNull(myTeam) + d.league.teams.keys.filter { it != myTeam }.sortedBy { d.league.teamName(it) }
    }
    val ownerNames = ownerIds.map { id ->
        when (id) {
            -1 -> "Everyone"
            0 -> "Free agents"
            myTeam -> "My team"
            else -> d.league.teamName(id)
        }
    }
    fun columns(pos: String, shares: Shares) = if (statsView) statColumns(pos, shares) else FANTASY
    // Keep the sort when the new view has that column; otherwise its natural default.
    fun resetSort(pos: String, stats: Boolean) {
        val labels = if (stats) statColumns(pos, Shares()).map { it.label } else FANTASY.map { it.label }
        if (sortBy !in labels) {
            sortBy = if (stats) STAT_DEFAULT[pos] ?: labels.first() else "FPTS"
            ascending = false
        }
    }

    Column(Modifier.padding(top = 12.dp)) {
        // One row of controls: the view, and a Filters button for period and owner.
        var showFilters by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = !statsView, onClick = { statsView = false; resetSort(position, false) }, label = { Text("Fantasy") })
            FilterChip(selected = statsView, onClick = {
                statsView = true
                // Stat lines differ by position, so the stats view has no All.
                if (position == ALL) position = "QB"
                resetSort(position, true)
            }, label = { Text("Stats") })
            Spacer(Modifier.weight(1f))
            val summary = listOfNotNull(
                if (weekly) "Weekly" else "Season",
                ownerNames.getOrNull(ownerIds.indexOf(owner))?.takeIf { owner != -1 },
            ).joinToString(" · ")
            AssistChip(onClick = { showFilters = true }, label = { Text(summary, maxLines = 1) },
                trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = "Filters") })
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ((if (statsView) emptyList() else listOf(ALL)) + Leader.POSITION_SLOTS.keys).forEach { p ->
                FilterChip(
                    selected = position == p,
                    onClick = { position = p; resetSort(p, statsView) },
                    label = { Text(p) },
                )
            }
        }
        if (weekly) {
            Panel(Modifier.padding(bottom = 6.dp)) {
                WeekBar(week, (1..lastWeek).toList(), if (week == lastWeek) WeekBadge.LIVE else WeekBadge.PAST) { week = it }
            }
        }
        if (showFilters) {
            ModalBottomSheet(onDismissRequest = { showFilters = false }) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                    PanelHeading("Period")
                    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = !weekly, onClick = { weekly = false }, label = { Text("Season") })
                        FilterChip(selected = weekly, onClick = { weekly = true }, label = { Text("Weekly") })
                    }
                    PanelHeading("Owner", Modifier.padding(top = 10.dp))
                    ownerIds.forEachIndexed { i, id ->
                        Row(
                            Modifier.fillMaxWidth().clickable { owner = id; showFilters = false }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(ownerNames[i], Modifier.weight(1f), fontWeight = if (owner == id) FontWeight.Bold else FontWeight.Normal)
                            if (owner == id) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        when {
            state.loading || (state.byPosition.isEmpty() && state.error == null) -> Row(
                Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center,
            ) { CircularProgressIndicator() }
            state.error != null -> Text(state.error, Modifier.padding(vertical = 16.dp), color = muted)
            else -> {
                val shares = remember(state) { Shares.of(state.byPosition.values.flatten()) }
                val cols = columns(position, shares)
                val sortColumn = cols.firstOrNull { it.label == sortBy } ?: cols.first()
                val rows = remember(state, position, sortBy, ascending, owner, statsView) {
                    val pool = (if (position == ALL) state.byPosition.values.flatten() else state.byPosition[position].orEmpty())
                        .filter {
                            when (owner) {
                                -1 -> true
                                0 -> it.fantasyTeamId == null
                                else -> it.fantasyTeamId == owner
                            }
                        }
                    val (known, unknown) = pool.partition { sortColumn.value(it) != null }
                    val sorted = known.sortedBy { sortColumn.value(it)!! }
                    (if (ascending) sorted else sorted.reversed()) + unknown
                }
                LeadersTable(d, rows, cols, sortColumn.label, ascending, showPosition = position == ALL, myTeam = myTeam,
                    onSort = { label ->
                        if (label == sortBy) ascending = !ascending else { sortBy = label; ascending = false }
                    },
                    onOpen = { open(it.player) },
                )
                if (rows.isEmpty()) {
                    Text(if (weekly && week == lastWeek) "Nobody here has played yet this week." else "Nobody here matches.",
                        Modifier.padding(vertical = 12.dp), color = muted)
                }
                Text(
                    (if (weekly) "Week $week's top 50 scorers at each position" + (if (week == lastWeek) ", so far" else "")
                    else "Season totals for the season's top 50 at each position") + " from ESPN." +
                        (if (statsView) " TGT% / CAR%: share of his NFL team's targets / carries among those players." else "") +
                        " Tap a column to sort; tap again to flip.",
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelSmall, color = muted,
                )
            }
        }
    }
}

@Composable
private fun LeadersTable(
    d: Dashboard,
    rows: List<Leader>,
    columns: List<StatColumn>,
    sortedBy: String,
    ascending: Boolean,
    showPosition: Boolean,
    myTeam: Int?,
    onSort: (String) -> Unit,
    onOpen: (Leader) -> Unit,
) {
    // One scroll state for the header and every row, so the stat columns stay lined up.
    val scroll = rememberScrollState()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Panel {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelHeading("Player", Modifier.width(PLAYER_WIDTH).padding(start = 12.dp))
            StatRow(scroll) {
                columns.forEach { c ->
                    val active = c.label == sortedBy
                    Text(
                        c.label + if (active) (if (ascending) " ▲" else " ▼") else "",
                        Modifier.width(CELL).clickable { onSort(c.label) }.padding(vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (active) MaterialTheme.colorScheme.primary else muted,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                    )
                }
            }
        }
        PanelDivider()
        rows.forEachIndexed { i, l ->
            if (i > 0) PanelDivider()
            Row(Modifier.fillMaxWidth().clickable { onOpen(l) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.width(PLAYER_WIDTH).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", Modifier.width(24.dp), style = MaterialTheme.typography.labelSmall, color = muted)
                    PlayerPhoto(l.player, 32.dp, Modifier.padding(end = 8.dp))
                    Column {
                        Text(shortName(l.player.name), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val owner = l.fantasyTeamId?.let { id ->
                            d.league.teams[id]?.abbrev?.ifBlank { null } ?: d.league.teamName(id).take(4)
                        } ?: "FA"
                        Text(
                            listOfNotNull(l.player.proTeam, l.player.position.takeIf { showPosition }, owner).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (l.fantasyTeamId != null && l.fantasyTeamId == myTeam) MaterialTheme.colorScheme.primary
                            else if (l.fantasyTeamId == null) Good else muted,
                            maxLines = 1,
                        )
                    }
                }
                StatRow(scroll) {
                    columns.forEach { c ->
                        val v = c.value(l)
                        Text(
                            when {
                                v == null -> "–"
                                c.decimals -> fmt1(v)
                                else -> v.toInt().toString()
                            },
                            Modifier.width(CELL),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (c.label == sortedBy) FontWeight.Bold else FontWeight.Normal,
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }
        }
    }
}

private val PLAYER_WIDTH = 168.dp

@Composable
private fun RowScope.StatRow(scroll: ScrollState, content: @Composable () -> Unit) {
    Box(Modifier.weight(1f).horizontalScroll(scroll).padding(end = 12.dp)) {
        Row { content() }
    }
}
