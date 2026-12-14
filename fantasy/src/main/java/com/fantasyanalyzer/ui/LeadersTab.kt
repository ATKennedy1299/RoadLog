@file:OptIn(ExperimentalMaterial3Api::class)

package com.fantasyanalyzer.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.runtime.Stable
import androidx.compose.runtime.MutableState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.ExperimentalFoundationApi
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
internal class StatColumn(val label: String, val decimals: Boolean = false, val value: (Leader) -> Double?)

private fun stat(label: String, id: Int) = StatColumn(label) { it.stats[id] ?: 0.0 }

/** [num] / [den] from the stat line, times [scale]; a dash when there's nothing to divide by. */
private fun ratio(label: String, num: Int, den: Int, scale: Double = 1.0) = StatColumn(label, decimals = true) {
    val d = it.stats[den] ?: 0.0
    if (d > 0) scale * (it.stats[num] ?: 0.0) / d else null
}

private val GP = StatColumn("GP") { it.games?.toDouble() }

/** Fantasy view: points, how often they score, and how the fantasy world values them. */
internal val FANTASY = listOf(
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
internal fun statColumns(position: String, shares: Shares): List<StatColumn> {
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
internal val STAT_DEFAULT = mapOf("QB" to "PYDS", "RB" to "RYDS", "WR" to "YDS", "TE" to "YDS", "K" to "FGM", "D/ST" to "SACK")

/**
 * Each player's share of his NFL team's targets and carries, in percent, among
 * the RBs, WRs and TEs loaded here (the top 50 at each, which covers nearly all
 * of a team's touches).
 */
internal class Shares(val targets: Map<Long, Double> = emptyMap(), val carries: Map<Long, Double> = emptyMap()) {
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

internal const val ALL = "All"
private val CELL = 56.dp

/** Leaders' choices (view, period, position, owner, sort), kept across restarts; the week is always the latest. */
@Stable
internal class LeadersUi(
    statsView: MutableState<Boolean>,
    weekly: MutableState<Boolean>,
    position: MutableState<String>,
    owner: MutableState<Int>,
    sortBy: MutableState<String>,
    ascending: MutableState<Boolean>,
    week: MutableState<Int>,
    /** Shared by the header and every row, so the stat columns scroll sideways together. */
    val scroll: ScrollState,
) {
    var statsView by statsView
    var weekly by weekly
    var position by position
    /** -1 everyone, 0 free agents, otherwise a league team id. */
    var owner by owner
    var sortBy by sortBy
    var ascending by ascending
    var week by week

    fun columns(shares: Shares = Shares()) = if (statsView) statColumns(position, shares) else FANTASY

    /** Keep the sort when the current view has that column; otherwise its natural default. */
    fun resetSort() {
        val labels = columns().map { it.label }
        if (sortBy !in labels) {
            sortBy = if (statsView) STAT_DEFAULT[position] ?: labels.first() else "FPTS"
            ascending = false
        }
    }

    fun sort(label: String) {
        if (label == sortBy) ascending = !ascending else { sortBy = label; ascending = false }
    }
}

@Composable
internal fun rememberLeadersUi(lastWeek: Int) = LeadersUi(
    rememberSavedBoolean("leaders_stats", false),
    rememberSavedBoolean("leaders_weekly", false),
    rememberSavedString("leaders_position", ALL),
    rememberSavedInt("leaders_owner", -1),
    rememberSavedString("leaders_sort", "FPTS"),
    rememberSavedBoolean("leaders_ascending", false),
    remember(lastWeek) { mutableStateOf(lastWeek) },
    rememberScrollState(),
)

private fun ownerIds(d: Dashboard, myTeam: Int?): List<Int> =
    listOf(-1, 0) + listOfNotNull(myTeam) + d.league.teams.keys.filter { it != myTeam }.sortedBy { d.league.teamName(it) }

private fun ownerName(d: Dashboard, myTeam: Int?, id: Int) = when (id) {
    -1 -> "Everyone"
    0 -> "Free agents"
    myTeam -> "My team"
    else -> d.league.teamName(id)
}

/**
 * The Leaders screen as list items: controls, then a header that sticks to the
 * top while the rows (only those on screen are drawn) scroll under it.
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.leadersTab(d: Dashboard, myTeam: Int?, actions: LeadersActions, ui: LeadersUi) {
    item(key = "leaders-controls") { LeadersControls(d, myTeam, actions, ui) }
    // Weekly: that week's real top scorers; Season: the season's.
    val state = if (ui.weekly) actions.weeks[ui.week] ?: LeadersState(loading = true) else actions.state
    when {
        state.loading || (state.byPosition.isEmpty() && state.error == null) ->
            item(key = "leaders-loading") { PlaceholderRows(8) }
        state.error != null -> item(key = "leaders-error") {
            Text(state.error, Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        else -> {
            val shares = Shares.of(state.byPosition.values.flatten())
            val cols = ui.columns(shares)
            val sortColumn = cols.firstOrNull { it.label == ui.sortBy } ?: cols.first()
            val pool = (if (ui.position == ALL) state.byPosition.values.flatten() else state.byPosition[ui.position].orEmpty())
                .filter {
                    when (ui.owner) {
                        -1 -> true
                        0 -> it.fantasyTeamId == null
                        else -> it.fantasyTeamId == ui.owner
                    }
                }
            val (known, unknown) = pool.partition { sortColumn.value(it) != null }
            val sorted = known.sortedBy { sortColumn.value(it)!! }
            val rows = (if (ui.ascending) sorted else sorted.reversed()) + unknown
            val showPosition = ui.position == ALL

            stickyHeader(key = "leaders-head") { LeaderHeader(cols, sortColumn.label, ui.ascending, ui.scroll, ui::sort) }
            itemsIndexed(rows, key = { _, l -> "lp-${l.player.position}-${l.player.id}" }) { i, l ->
                LeaderRow(d, i, l, cols, sortColumn.label, showPosition, myTeam, ui.scroll, last = i == rows.lastIndex)
            }
            item(key = "leaders-foot") {
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                val lastWeek = d.league.currentScoringPeriod.coerceAtLeast(1)
                Column {
                    if (rows.isEmpty()) {
                        Text(if (ui.weekly && ui.week == lastWeek) "Nobody here has played yet this week." else "Nobody here matches.",
                            Modifier.padding(vertical = 12.dp), color = muted)
                    }
                    Text(
                        (if (ui.weekly) "Week ${ui.week}'s top 50 scorers at each position" + (if (ui.week == lastWeek) ", so far" else "")
                        else "Season totals for the season's top 50 at each position") + " from ESPN." +
                            (if (ui.statsView) " TGT% / CAR%: share of his NFL team's targets / carries among those players." else "") +
                            " Tap a column to sort; tap again to flip.",
                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelSmall, color = muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun LeadersControls(d: Dashboard, myTeam: Int?, actions: LeadersActions, ui: LeadersUi) {
    LaunchedEffect(Unit) { actions.onRequest() }
    if (ui.weekly) LaunchedEffect(ui.week) { actions.onRequestWeek(ui.week) }
    val lastWeek = d.league.currentScoringPeriod.coerceAtLeast(1)
    val ownerIds = remember(d, myTeam) { ownerIds(d, myTeam) }
    var showFilters by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 12.dp)) {
        // One row of controls: the view, and a Filters chip for period and owner.
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = !ui.statsView, onClick = { ui.statsView = false; ui.resetSort() }, label = { Text("Fantasy") })
            FilterChip(selected = ui.statsView, onClick = {
                ui.statsView = true
                // Stat lines differ by position, so the stats view has no All.
                if (ui.position == ALL) ui.position = "QB"
                ui.resetSort()
            }, label = { Text("Stats") })
            Spacer(Modifier.weight(1f))
            val summary = listOfNotNull(
                if (ui.weekly) "Weekly" else "Season",
                ownerName(d, myTeam, ui.owner).takeIf { ui.owner != -1 },
            ).joinToString(" · ")
            AssistChip(onClick = { showFilters = true }, label = { Text(summary, maxLines = 1) },
                trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = "Filters") })
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ((if (ui.statsView) emptyList() else listOf(ALL)) + Leader.POSITION_SLOTS.keys).forEach { p ->
                FilterChip(selected = ui.position == p, onClick = { ui.position = p; ui.resetSort() }, label = { Text(p) })
            }
        }
        if (ui.weekly) {
            Panel(Modifier.padding(bottom = 6.dp)) {
                WeekBar(ui.week, (1..lastWeek).toList(), if (ui.week == lastWeek) WeekBadge.LIVE else WeekBadge.PAST) { ui.week = it }
            }
        }
    }
    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                PanelHeading("Period")
                Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !ui.weekly, onClick = { ui.weekly = false }, label = { Text("Season") })
                    FilterChip(selected = ui.weekly, onClick = { ui.weekly = true }, label = { Text("Weekly") })
                }
                PanelHeading("Owner", Modifier.padding(top = 10.dp))
                ownerIds.forEach { id ->
                    Row(
                        Modifier.fillMaxWidth().clickable { ui.owner = id; showFilters = false }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(ownerName(d, myTeam, id), Modifier.weight(1f),
                            fontWeight = if (ui.owner == id) FontWeight.Bold else FontWeight.Normal)
                        if (ui.owner == id) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

private val TOP = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
private val BOTTOM = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)

/** Column headings; tap one to sort by it, again to flip. Stays at the top while rows scroll. */
@Composable
private fun LeaderHeader(columns: List<StatColumn>, sortedBy: String, ascending: Boolean, scroll: ScrollState, onSort: (String) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().clip(TOP).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
    }
}

@Composable
private fun LeaderRow(
    d: Dashboard,
    index: Int,
    l: Leader,
    columns: List<StatColumn>,
    sortedBy: String,
    showPosition: Boolean,
    myTeam: Int?,
    scroll: ScrollState,
    last: Boolean,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val open = LocalOpenPlayer.current
    Column(Modifier.fillMaxWidth().then(if (last) Modifier.clip(BOTTOM) else Modifier).background(MaterialTheme.colorScheme.surfaceContainer)) {
        if (index > 0) PanelDivider()
        Row(Modifier.fillMaxWidth().clickable { open(l.player) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.width(PLAYER_WIDTH).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${index + 1}", Modifier.width(24.dp), style = MaterialTheme.typography.labelSmall, color = muted)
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

private val PLAYER_WIDTH = 168.dp

@Composable
private fun RowScope.StatRow(scroll: ScrollState, content: @Composable () -> Unit) {
    Box(Modifier.weight(1f).horizontalScroll(scroll).padding(end = 12.dp)) {
        Row { content() }
    }
}
