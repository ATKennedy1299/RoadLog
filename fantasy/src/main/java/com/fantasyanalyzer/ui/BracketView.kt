package com.fantasyanalyzer.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fantasyanalyzer.analysis.BracketGame
import com.fantasyanalyzer.analysis.BracketSide
import com.fantasyanalyzer.analysis.Brackets
import com.fantasyanalyzer.analysis.fmt1

private val GAME_WIDTH = 176.dp
private val SLOT_HEIGHT = 124.dp

/** Whether the league is far enough along for a bracket: the playoffs have started or seeds are set. */
internal fun hasBracket(d: Dashboard): Boolean =
    d.league.matchups.any { it.isPlayoff } || d.league.teams.values.any { it.playoffSeed != null }

/**
 * The championship bracket, one column per round, games lined up with the two
 * that feed them; byes, live scores, winners in bold and your team highlighted.
 * Consolation games are listed underneath.
 */
@Composable
internal fun BracketView(d: Dashboard, myTeam: Int?) {
    val seeds = remember(d) { Brackets.seeds(d.league, d.standings.map { it.teamId }) }
    val bracket = remember(d, seeds) { Brackets.build(d.league, seeds) } ?: return
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SectionTitle("Playoff bracket", "Seeds from the regular season. Scores update as games are played; tap a team for its profile.")
    bracket.champion?.let { champ ->
        Panel(Modifier.padding(bottom = 8.dp)) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("🏆", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(end = 10.dp))
                TeamLogo(d.league.teams[champ]?.logo?.ifBlank { null }, d.league.teamName(champ), 36.dp,
                    Modifier.padding(end = 10.dp), CircleShape)
                Column {
                    PanelHeading("Champion")
                    Text(d.league.teamName(champ), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    val firstRound = bracket.rounds.first().size
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        bracket.rounds.forEachIndexed { r, games ->
            Column(Modifier.width(GAME_WIDTH)) {
                val week = games.firstNotNullOfOrNull { it.week }
                Text(bracket.roundNames[r].uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(week?.let { "Week $it" } ?: "TBD", style = MaterialTheme.typography.labelSmall, color = muted,
                    modifier = Modifier.padding(bottom = 6.dp))
                // Each game sits in the middle of the space its two feeder games take up, so the rounds line up.
                val slot = SLOT_HEIGHT * (firstRound / games.size)
                games.forEach { g ->
                    Box(Modifier.height(slot).fillMaxWidth(), contentAlignment = Alignment.Center) { GameCard(d, g, myTeam) }
                }
            }
        }
    }

    // For tracking down bracket problems: the playoff data as the app sees it, to paste into a bug report.
    val clipboard = LocalClipboardManager.current
    TextButton(onClick = { clipboard.setText(AnnotatedString(bracketDebugText(d, seeds))) }) {
        Text("Copy bracket data", style = MaterialTheme.typography.labelSmall)
    }

    // Consolation games, by week.
    val consolation = d.league.matchups.filter { it.isPlayoff && !it.inWinnersBracket && it.awayId != null }
    if (consolation.isNotEmpty()) {
        SectionTitle("Consolation")
        Panel {
            consolation.sortedWith(compareBy({ it.week }, { it.homeId })).forEachIndexed { i, m ->
                if (i > 0) PanelDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("WK ${m.week}", Modifier.width(44.dp), style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold, color = muted)
                    val away = m.awayId!!
                    Text(
                        "${d.league.teamName(m.homeId)} ${fmt1(m.homePoints)} – ${fmt1(m.awayPoints)} ${d.league.teamName(away)}",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun GameCard(d: Dashboard, g: BracketGame, myTeam: Int?) {
    val mine = g.top.teamId == myTeam || g.bottom.teamId == myTeam
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(if (mine) 2.dp else 1.dp,
                if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
    ) {
        SideRow(d, g.top, g)
        Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
        if (g.bye) {
            Text("BYE", Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            SideRow(d, g.bottom, g)
        }
    }
}

@Composable
private fun SideRow(d: Dashboard, side: BracketSide, g: BracketGame) {
    val open = LocalOpenTeam.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val lost = g.complete && !side.won && !g.bye
    val id = side.teamId
    Row(
        Modifier.fillMaxWidth().then(if (id != null) Modifier.clip(RoundedCornerShape(8.dp)).clickable { open(id) } else Modifier)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(side.seed?.toString() ?: "", Modifier.width(16.dp), style = MaterialTheme.typography.labelSmall, color = muted)
        if (id != null) {
            TeamLogo(d.league.teams[id]?.logo?.ifBlank { null }, d.league.teamName(id), 22.dp, Modifier.padding(end = 6.dp), CircleShape)
        }
        Text(
            id?.let { d.league.teamName(it) } ?: "TBD",
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (side.won) FontWeight.Bold else FontWeight.Normal,
            color = if (lost) muted else if (id == null) muted else Color.Unspecified,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        side.points?.let {
            Text(fmt1(it), Modifier.padding(start = 4.dp), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End,
                fontWeight = if (side.won) FontWeight.Bold else FontWeight.Normal, color = if (lost) muted else Color.Unspecified)
        }
    }
}

/** Seeds, playoff settings and every playoff game, as plain text. Nothing private beyond team names and scores. */
private fun bracketDebugText(d: Dashboard, seeds: Map<Int, Int>): String = buildString {
    val l = d.league
    appendLine("spots=${l.playoffTeamCount} regWeeks=${l.regularSeasonWeeks} week=${l.currentWeek} nflWeek=${l.currentScoringPeriod}")
    appendLine("periods=" + l.matchupPeriods.filterKeys { it > l.regularSeasonWeeks }.toSortedMap())
    appendLine("espnSeeds=" + l.teams.values.sortedBy { it.playoffSeed ?: 99 }.joinToString { "${it.id}:${it.playoffSeed}" })
    appendLine("seedsUsed=" + seeds.entries.sortedBy { it.value }.joinToString { "${it.key}:${it.value}" })
    l.matchups.filter { it.isPlayoff || it.tier != "NONE" }.sortedWith(compareBy({ it.week }, { it.tier })).forEach { m ->
        appendLine("wk${m.week} ${m.tier} ${m.homeId}(${m.homePoints}) v ${m.awayId}(${m.awayPoints}) ${m.winner}")
    }
}
