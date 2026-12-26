package com.fantasyanalyzer.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fantasyanalyzer.analysis.TeamStats
import com.fantasyanalyzer.analysis.fmt1

/** One of the league-wide tables: every team's numbers in a set of columns. */
private class Breakdown(
    val title: String,
    val subtitle: String,
    val columns: List<String>,
    /** Team id -> column -> value (missing = dash). */
    val values: Map<Int, Map<String, Double>>,
    /** Whether a bigger number is the good end (green). */
    val higherIsBetter: Boolean = true,
    /** Shown as a whole number with a % sign. */
    val percentColumns: Set<String> = emptySet(),
)

private val BREAKDOWNS = listOf("Points by position", "Bench points", "Drafted vs. added", "Consistency by position",
    "Points against by position")

internal fun LazyListScope.breakdownsTab(d: Dashboard, myTeam: Int?) {
    item(key = "breakdowns") { BreakdownsScreen(d, myTeam) }
}

@Composable
private fun BreakdownsScreen(d: Dashboard, myTeam: Int?) {
    var which by rememberSavedInt("breakdown", 0)
    val box = d.data.boxScores
    val positions = TeamStats.POSITION_ORDER
    val b = remember(d, which) {
        when (which) {
            0 -> Breakdown("Points by position", "Starters' points at each position this season. Green leads the league.",
                positions + "TOTAL",
                TeamStats.pointsByPosition(box).mapValues { (_, p) -> p + ("TOTAL" to p.values.sum()) })
            1 -> Breakdown("Bench points", "Points scored on the bench: total, per week, and the best single bench game.",
                listOf("TOTAL", "PER WK", "BEST"), TeamStats.benchPoints(box), higherIsBetter = false)
            2 -> Breakdown("Drafted vs. added", "Starters' points from players the team drafted, and from players added since " +
                "(waivers, free agents, trades).", listOf("DRAFTED", "ADDED", "ADDED %"),
                TeamStats.draftedVsAdded(box, d.data.draft), percentColumns = setOf("ADDED %"))
            3 -> Breakdown("Consistency by position", "Week-to-week swing in each position's points (standard deviation). " +
                "Green is steadiest.", positions, TeamStats.consistencyByPosition(box), higherIsBetter = false)
            else -> Breakdown("Points against by position", "Points opponents' starters scored against each team, by position. " +
                "Green faced the least.", positions + "TOTAL",
                TeamStats.pointsAgainstByPosition(box, d.league).mapValues { (_, p) -> p + ("TOTAL" to p.values.sum()) },
                higherIsBetter = false)
        }
    }
    Column(Modifier.padding(top = 12.dp)) {
        Picker("View", BREAKDOWNS, which, { which = it }, Modifier.fillMaxWidth())
        SectionTitle(b.title, b.subtitle)
        if (which == 2 && d.data.draft.isEmpty()) {
            Text("ESPN didn't return this league's draft, so every player counts as added.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp))
        }
        if (b.values.isEmpty()) {
            Text("No lineups loaded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            BreakdownTable(d, b, myTeam)
        }
    }
}

private val TEAM_WIDTH = 120.dp
private val CELL_WIDTH = 60.dp

/** Teams down the side, columns across; tap a column to sort by it (again to flip). Cells shaded by rank. */
@Composable
private fun BreakdownTable(d: Dashboard, b: Breakdown, myTeam: Int?) {
    var sortBy by remember(b.title) { mutableStateOf(if ("TOTAL" in b.columns) "TOTAL" else b.columns.first()) }
    var flipped by remember(b.title) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val neutral = MaterialTheme.colorScheme.surfaceContainerHigh
    val teams = d.league.teams.keys.filter { it in b.values }
    // Best first, by the sorted column; tapping again flips it.
    val best: (Int) -> Double = { id -> b.values[id]?.get(sortBy) ?: if (b.higherIsBetter) Double.NEGATIVE_INFINITY else Double.POSITIVE_INFINITY }
    val ordered = teams.sortedWith(if (b.higherIsBetter != flipped) compareByDescending(best) else compareBy(best))
    // Each column's rank of each team (1 = best), for the shading.
    val ranks = b.columns.associateWith { col ->
        val vals = teams.mapNotNull { id -> b.values[id]?.get(col)?.let { id to it } }
        val sorted = if (b.higherIsBetter) vals.sortedByDescending { it.second } else vals.sortedBy { it.second }
        sorted.withIndex().associate { (i, p) -> p.first to i + 1 }
    }
    fun tint(rank: Int?, count: Int): Color {
        if (rank == null || count < 2) return Color.Transparent
        val f = (rank - 1).toFloat() / (count - 1)
        return if (f <= 0.5f) lerp(Good.copy(alpha = 0.55f), neutral, f * 2) else lerp(neutral, Bad.copy(alpha = 0.55f), (f - 0.5f) * 2)
    }

    Panel {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelHeading("Team", Modifier.width(TEAM_WIDTH).padding(start = 12.dp))
            Cells(scroll) {
                b.columns.forEach { col ->
                    val active = col == sortBy
                    Text(
                        col + if (active) (if (flipped) " ▲" else " ▼") else "",
                        Modifier.width(CELL_WIDTH).clickable { if (active) flipped = !flipped else { sortBy = col; flipped = false } }
                            .padding(vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1,
                        color = if (active) MaterialTheme.colorScheme.primary else muted, textAlign = TextAlign.Center,
                    )
                }
            }
        }
        PanelDivider()
        ordered.forEachIndexed { i, id ->
            if (i > 0) PanelDivider()
            val open = LocalOpenTeam.current
            Row(
                Modifier.fillMaxWidth()
                    .background(if (id == myTeam) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.width(TEAM_WIDTH).clickable { open(id) }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", Modifier.width(20.dp), style = MaterialTheme.typography.labelSmall, color = muted)
                    TeamLogo(d.league.teams[id]?.logo?.ifBlank { null }, d.league.teamName(id), 22.dp, Modifier.padding(end = 6.dp), CircleShape)
                    Text(d.league.teams[id]?.abbrev?.ifBlank { null } ?: d.league.teamName(id), style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (id == myTeam) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Cells(scroll) {
                    b.columns.forEach { col ->
                        val v = b.values[id]?.get(col)
                        Box(
                            Modifier.width(CELL_WIDTH).height(30.dp).padding(2.dp).clip(RoundedCornerShape(4.dp))
                                .background(tint(ranks[col]?.get(id), ranks[col]?.size ?: 0)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                when {
                                    v == null -> "–"
                                    col in b.percentColumns -> "${v.toInt()}%"
                                    else -> fmt1(v)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (col == sortBy) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
    Text("Includes playoff weeks. Tap a column to sort; tap a team for its profile.", Modifier.padding(top = 6.dp),
        style = MaterialTheme.typography.labelSmall, color = muted)
}

@Composable
private fun RowScope.Cells(scroll: ScrollState, content: @Composable () -> Unit) {
    Box(Modifier.weight(1f).horizontalScroll(scroll).padding(end = 8.dp)) { Row { content() } }
}
