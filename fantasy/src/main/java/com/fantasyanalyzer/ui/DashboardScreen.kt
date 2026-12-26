@file:OptIn(ExperimentalMaterial3Api::class)

package com.fantasyanalyzer.ui

import androidx.compose.ui.draw.clipToBounds
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.TabRow
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBar
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import com.fantasyanalyzer.analysis.TeamStats
import com.fantasyanalyzer.analysis.WeeklyRecap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fantasyanalyzer.analysis.Analysis
import com.fantasyanalyzer.analysis.RECENT_WEEKS
import com.fantasyanalyzer.analysis.TeamGame
import com.fantasyanalyzer.analysis.fmt1
import com.fantasyanalyzer.data.Player
import com.fantasyanalyzer.data.Settings
import androidx.compose.foundation.background
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import com.fantasyanalyzer.data.slotName
import java.util.Locale

/** The bottom bar: game day up front, the analysis one tap deeper. */
private enum class Section(val label: String) { MATCHUP("Matchup"), MY_TEAM("My Team"), PLAYERS("Players"), LEAGUE("League") }

private val PLAYER_TABS = listOf("Waivers", "Leaders")
private val LEAGUE_TABS = listOf("Standings", "Playoffs", "Power", "Luck", "Lineups", "Scoring", "Breakdowns", "Head-to-Head", "Records")

@Composable
fun DashboardScreen(
    state: UiState,
    settings: Settings,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onTryDemo: () -> Unit,
    onSetMyTeam: (Int) -> Unit,
    weekLineups: Map<Int, WeekLineups>,
    onRequestWeek: (Int) -> Unit,
    lineupActions: LineupActions,
    liveMode: Boolean,
    onLiveMode: (Boolean) -> Unit,
    onLiveTick: () -> Unit,
    playerWeeks: Map<Long, Map<Int, com.fantasyanalyzer.data.WeekLine>>,
    onRequestPlayer: (Long) -> Unit,
    waiverActions: WaiverActions,
    leadersActions: LeadersActions,
) {
    val dashboard = (state as? UiState.Loaded)?.dashboard
    // Opens where you left off (Matchup the first time).
    var sectionName by rememberSavedString("section", Section.MATCHUP.name)
    val section = Section.entries.firstOrNull { it.name == sectionName } ?: Section.MATCHUP

    // Live mode: refresh the current week every minute while games are on (every 5 otherwise),
    // only while the app is on screen.
    if (liveMode && dashboard != null) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val inProgress by rememberUpdatedState(dashboard.gamesInProgress)
        val tick by rememberUpdatedState(onLiveTick)
        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    tick()
                    delay(if (inProgress) 60_000L else 300_000L)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(dashboard?.league?.name ?: "Fantasy Analyzer", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (dashboard != null) {
                            val loadedState = state as UiState.Loaded
                            Text(
                                when {
                                    loadedState.refreshing -> "Updating…"
                                    else -> freshness(dashboard.data.fetchedAt)
                                },
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                },
                actions = {
                    if (dashboard != null && !settings.useDemo) {
                        TextButton(onClick = { onLiveMode(!liveMode) }) {
                            Text(
                                if (liveMode) "● LIVE" else "LIVE",
                                fontWeight = FontWeight.Bold,
                                color = if (liveMode) Bad else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, "League setup") }
                },
            )
        },
        bottomBar = {
            if (dashboard != null && dashboard.standings.isNotEmpty()) {
                NavigationBar {
                    Section.entries.forEach { sec ->
                        NavigationBarItem(
                            selected = section == sec,
                            onClick = { sectionName = sec.name },
                            icon = {
                                Icon(
                                    when (sec) {
                                        Section.MATCHUP -> Icons.Default.Home
                                        Section.MY_TEAM -> Icons.Default.Person
                                        Section.PLAYERS -> Icons.AutoMirrored.Filled.List
                                        Section.LEAGUE -> Icons.Default.Star
                                    },
                                    contentDescription = null,
                                )
                            },
                            label = { Text(sec.label) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (state) {
                is UiState.Loading -> Centered {
                    CircularProgressIndicator()
                    Text(state.message, Modifier.padding(top = 16.dp))
                }
                is UiState.Error -> Centered {
                    Text("Couldn't load your league", style = MaterialTheme.typography.titleMedium)
                    Text(state.message, Modifier.padding(16.dp), textAlign = TextAlign.Center)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onOpenSettings) { Text(if (state.authProblem) "Sign in again" else "League setup") }
                        Button(onClick = onRefresh) { Text("Try again") }
                    }
                }
                UiState.NeedsSetup -> Centered {
                    Text("🏈", style = MaterialTheme.typography.displayMedium)
                    Text("Analyze your ESPN league", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Power rankings, luck, lineup efficiency, schedule what-ifs and more.",
                        Modifier.padding(16.dp), textAlign = TextAlign.Center,
                    )
                    Button(onClick = onOpenSettings) { Text("Connect my league") }
                    OutlinedButton(onClick = onTryDemo, Modifier.padding(top = 8.dp)) { Text("Try a demo league") }
                }
                is UiState.Loaded -> Column {
                    state.refreshError?.let {
                        Text(
                            "Showing saved data: $it",
                            Modifier.fillMaxWidth().background(Bad.copy(alpha = 0.12f)).padding(horizontal = 16.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (state.dashboard.standings.isEmpty()) {
                        Centered { Text("No completed games yet this season.") }
                    } else {
                        Tabs(section, state.dashboard, state.dashboard.myTeamId(settings), onSetMyTeam, weekLineups, onRequestWeek,
                            lineupActions, playerWeeks, onRequestPlayer, waiverActions, leadersActions,
                            refreshing = state.refreshing, onRefresh = onRefresh)
                    }
                }
            }
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun Tabs(
    section: Section,
    d: Dashboard,
    myTeam: Int?,
    onSetMyTeam: (Int) -> Unit,
    weekLineups: Map<Int, WeekLineups>,
    onRequestWeek: (Int) -> Unit,
    lineupActions: LineupActions,
    playerWeeks: Map<Long, Map<Int, com.fantasyanalyzer.data.WeekLine>>,
    onRequestPlayer: (Long) -> Unit,
    waiverActions: WaiverActions,
    leadersActions: LeadersActions,
    refreshing: Boolean,
    onRefresh: () -> Unit,
) {
    var playersTab by rememberSavedInt("players_tab", 0)
    var leagueTab by rememberSavedInt("league_tab", 0)
    val leadersUi = rememberLeadersUi(d.league.currentScoringPeriod.coerceAtLeast(1))
    // Pull down anywhere to refresh.
    val pull = rememberPullToRefreshState()
    val stillRefreshing by rememberUpdatedState(refreshing)
    if (pull.isRefreshing) LaunchedEffect(Unit) {
        onRefresh()
        // Wait for the reload to start (it may already have), then to finish, with time limits
        // so the spinner can never stay up.
        withTimeoutOrNull(1_500) { snapshotFlow { stillRefreshing }.first { it } }
        withTimeoutOrNull(30_000) { snapshotFlow { stillRefreshing }.first { !it } }
        pull.endRefresh()
    }
    var sheetPlayer by remember { mutableStateOf<Player?>(null) }
    sheetPlayer?.let { p ->
        LaunchedEffect(p.id) { onRequestPlayer(p.id) }
        PlayerSheet(p, d, playerWeeks[p.id]) { sheetPlayer = null }
    }
    var profileTeam by remember { mutableStateOf<Int?>(null) }
    profileTeam?.let { id -> TeamProfileSheet(d, id) { profileTeam = null } }
    var scorePlayer by remember { mutableStateOf<Player?>(null) }
    scorePlayer?.let { p -> ScoreBreakdownDialog(p, d.league.scoring) { scorePlayer = null } }
    CompositionLocalProvider(
        LocalOpenPlayer provides { p: Player -> sheetPlayer = p },
        LocalOpenScore provides { p: Player -> scorePlayer = p },
        LocalOpenTeam provides { id: Int -> profileTeam = id },
    ) {
        Column {
            // Sub-tabs only where a section has more than one screen.
            when (section) {
                Section.PLAYERS -> TabRow(selectedTabIndex = playersTab) {
                    PLAYER_TABS.forEachIndexed { i, title ->
                        Tab(selected = playersTab == i, onClick = { playersTab = i }, text = { Text(title) })
                    }
                }
                Section.LEAGUE -> ScrollableTabRow(selectedTabIndex = leagueTab, edgePadding = 8.dp) {
                    LEAGUE_TABS.forEachIndexed { i, title ->
                        Tab(selected = leagueTab == i, onClick = { leagueTab = i }, text = { Text(title) })
                    }
                }
                else -> {}
            }
            // Clipped: the idle indicator parks just above the content and would otherwise show over the sub-tabs.
            Box(Modifier.fillMaxSize().clipToBounds().nestedScroll(pull.nestedScrollConnection)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
                when (section) {
                    Section.MATCHUP -> item(key = "matchup") { MatchupTab(d, myTeam, weekLineups, onRequestWeek) }
                    Section.MY_TEAM -> item(key = "myteam") {
                        MyTeamScreen(d, myTeam, onSetMyTeam, lineupActions, weekLineups, onRequestWeek)
                    }
                    Section.PLAYERS -> when (playersTab) {
                        0 -> item(key = "waivers") { WaiversScreen(d, myTeam, onSetMyTeam, waiverActions) }
                        else -> leadersTab(d, myTeam, leadersActions, leadersUi)
                    }
                    Section.LEAGUE -> when (LEAGUE_TABS[leagueTab]) {
                        "Standings" -> standingsTab(d)
                        "Playoffs" -> playoffsTab(d, myTeam)
                        "Power" -> powerTab(d)
                        "Luck" -> luckTab(d, myTeam)
                        "Lineups" -> lineupsTab(d)
                        "Scoring" -> scoringTab(d)
                        "Breakdowns" -> breakdownsTab(d, myTeam)
                        "Head-to-Head" -> headToHeadTab(d)
                        else -> recordsTab(d)
                    }
                }
            }
            // Only while pulling or refreshing, so a finished refresh never leaves a spinner behind.
            if (pull.isRefreshing || pull.progress > 0f) PullToRefreshContainer(pull, Modifier.align(Alignment.TopCenter))
            }
        }
    }
}

/** "Updated just now" / "Updated 12 min ago" / "Updated 3 h ago". */
private fun freshness(fetchedAt: Long): String {
    if (fetchedAt <= 0) return "Saved data"
    val mins = (System.currentTimeMillis() - fetchedAt) / 60_000
    return when {
        mins < 1 -> "Updated just now"
        mins < 60 -> "Updated $mins min ago"
        mins < 48 * 60 -> "Updated ${mins / 60} h ago"
        else -> "Updated ${mins / (24 * 60)} days ago"
    }
}

private fun signed(d: Double) = String.format(Locale.US, "%+.1f", d)

// --- Shared -----------------------------------------------------------------------

private fun Dashboard.logo(teamId: Int): String? = league.teams[teamId]?.logo?.ifBlank { null }

private fun Dashboard.logoByName(name: String): String? =
    league.teams.values.firstOrNull { it.name == name }?.logo?.ifBlank { null }

private fun Dashboard.abbrev(teamId: Int): String =
    league.teams[teamId]?.abbrev?.ifBlank { null } ?: league.teamName(teamId).take(4)

/** Opens a manager's profile (tap a team anywhere in the league tabs). */
val LocalOpenTeam = staticCompositionLocalOf<(Int) -> Unit> { {} }

/** [TeamCell] for a known team: shows its logo and opens its profile when tapped. */
@Composable
private fun TeamCell(d: Dashboard, teamId: Int, name: String, sub: String? = null, modifier: Modifier = Modifier, bold: Boolean = true) {
    val open = LocalOpenTeam.current
    TeamCell(name, d.logo(teamId), sub, modifier.clip(RoundedCornerShape(8.dp)).clickable { open(teamId) }, bold)
}

/** Team logo, name and an optional second line, the way every team row starts. */
@Composable
private fun TeamCell(name: String, logo: String?, sub: String? = null, modifier: Modifier = Modifier, bold: Boolean = true) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        TeamLogo(logo, name, 32.dp, Modifier.padding(end = 10.dp), CircleShape)
        Column {
            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!sub.isNullOrBlank()) {
                Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Abbreviation key under a team-by-team grid. */
@Composable
private fun AbbrevKey(names: List<String>, abbrevs: List<String>) {
    Text(
        names.zip(abbrevs).joinToString(" · ") { (n, a) -> "$a = $n" },
        Modifier.padding(12.dp),
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// --- Standings -------------------------------------------------------------------

private fun LazyListScope.standingsTab(d: Dashboard) {
    val st = d.standings
    item {
        val power = st.minBy { it.powerRank }
        val pf = st.maxBy { it.pointsFor }
        val lucky = st.maxBy { it.luck }
        val unlucky = st.minBy { it.luck }
        Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard("Power #1", power.team, "${fmt1(power.power)} power", d.logo(power.teamId), Modifier.weight(1f))
                StatCard("Most points", pf.team, "${fmt1(pf.pointsFor)} PF", d.logo(pf.teamId), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard("Luckiest", lucky.team, "${signed(lucky.luck)} wins", d.logo(lucky.teamId), Modifier.weight(1f), Good)
                StatCard("Unluckiest", unlucky.team, "${signed(unlucky.luck)} wins", d.logo(unlucky.teamId), Modifier.weight(1f), Bad)
            }
        }
        SectionTitle("Standings", "All-play: record if you'd played every team every week. Luck: wins above that expectation.")
        Panel {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                PanelHeading("Team", Modifier.weight(1f).padding(start = 28.dp))
                PanelHeading("Record", align = TextAlign.End)
            }
            PanelDivider()
            st.forEachIndexed { i, r ->
                if (i > 0) PanelDivider()
                // A heavier line under the last playoff spot.
                if (i == d.league.playoffTeamCount && i < st.size) {
                    HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                }
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${r.rank}", Modifier.width(28.dp), style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TeamCell(d, r.teamId, r.team, r.owner, Modifier.weight(1f))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(r.record.toString(), fontWeight = FontWeight.Bold)
                            Text("${fmt1(r.pointsFor)} PF · ${fmt1(r.pointsAgainst)} PA", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(Modifier.padding(start = 70.dp, top = 4.dp)) {
                        Text(
                            "All-play ${r.allPlay} · xW ${fmt1(r.expectedWins)} · Luck ",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(signed(r.luck), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                            color = if (r.luck >= 0) Good else Bad)
                    }
                }
            }
        }
        if (d.league.playoffTeamCount < st.size) {
            Text("Line marks the playoff cut.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    detail: String,
    logo: String?,
    modifier: Modifier = Modifier,
    detailColor: Color? = null,
) {
    Panel(modifier) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TeamLogo(logo, value, 36.dp, Modifier.padding(end = 10.dp), CircleShape)
            Column {
                PanelHeading(label)
                Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                    color = detailColor ?: MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// --- Power -------------------------------------------------------------------------

private fun LazyListScope.powerTab(d: Dashboard) {
    val rows = d.standings.sortedBy { it.powerRank }
    item {
        SectionTitle(
            "Power rankings",
            "50% all-play win rate · 30% season scoring average · 20% last $RECENT_WEEKS weeks. " +
                "Arrows compare with the standings.",
        )
        Panel(Modifier.padding(bottom = 4.dp)) {
            Spacer(Modifier.height(6.dp))
            rows.forEach { r ->
                val move = r.rank - r.powerRank
                BarRow(
                    label = r.team + when { move > 0 -> " ▲$move"; move < 0 -> " ▼${-move}"; else -> "" },
                    fraction = (r.power / 100).toFloat(),
                    valueText = fmt1(r.power),
                    leading = "#${r.powerRank}",
                    logo = d.logo(r.teamId),
                )
            }
            Spacer(Modifier.height(6.dp))
        }
        SectionTitle("Form", "Season average → last $RECENT_WEEKS weeks")
        Panel {
            rows.sortedByDescending { it.recentAvg - it.avg }.forEachIndexed { i, r ->
                if (i > 0) PanelDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TeamCell(d, r.teamId, r.team, modifier = Modifier.weight(1f), bold = false)
                    Text("${fmt1(r.avg)} → ${fmt1(r.recentAvg)}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        signed(r.recentAvg - r.avg), Modifier.width(56.dp), textAlign = TextAlign.End, fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodySmall, color = if (r.recentAvg >= r.avg) Good else Bad,
                    )
                }
            }
        }
    }
}

// --- Luck ---------------------------------------------------------------------------

private fun LazyListScope.luckTab(d: Dashboard, myTeam: Int?) {
    val rows = d.standings.sortedByDescending { it.luck }
    val maxAbs = rows.maxOf { kotlin.math.abs(it.luck) }
    item {
        SectionTitle("Points for vs. against", "Right scores more, lower gives up less. Dashed lines are league averages. Tap a team.")
        Panel { PointsChart(d, myTeam) }
        BeatsEspn(d, myTeam)

        SectionTitle("Wins above expected", "Actual wins minus the wins your weekly scores would earn on average.")
        Panel {
            Spacer(Modifier.height(6.dp))
            rows.forEach { r -> DivergingBarRow(r.team, r.luck, maxAbs, signed(r.luck), d.logo(r.teamId)) }
            Spacer(Modifier.height(6.dp))
        }
        SectionTitle(
            "Schedule swap",
            "Wins each team (row) would have with another team's (column) schedule. " +
                "The diagonal is the real record. Scroll sideways.",
        )
        val m = d.scheduleSwap
        val abbrevs = m.teamIds.map { d.abbrev(it) }
        Panel {
            Box(Modifier.padding(8.dp)) {
                MatrixTable(
                    matrix = m,
                    abbrevs = abbrevs,
                    cellText = { v -> if (v % 1.0 == 0.0) v.toInt().toString() else fmt1(v) },
                    cellColor = { r, c, v ->
                        val real = m.cells[r][r]
                        when {
                            r == c -> MaterialTheme.colorScheme.surfaceVariant
                            v > real -> Good.copy(alpha = 0.18f)
                            v < real -> Bad.copy(alpha = 0.18f)
                            else -> Color.Transparent
                        }
                    },
                )
            }
            PanelDivider()
            AbbrevKey(m.names, abbrevs)
        }
    }
}

// --- Lineups ------------------------------------------------------------------------

private fun LazyListScope.lineupsTab(d: Dashboard) {
    if (d.efficiency.isEmpty()) {
        item { Text("No lineup data available.", Modifier.padding(top = 24.dp)) }
        return
    }
    item {
        SectionTitle("Manager efficiency", "Points scored as a share of the best lineup each team could have set.")
        Panel {
            d.efficiencySummary.forEachIndexed { i, s ->
                if (i > 0) PanelDivider()
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TeamCell(s.team, d.logoByName(s.team), "${fmt1(s.leftOnBench)} pts left on bench", Modifier.weight(1f))
                        Text(String.format(Locale.US, "%.1f%%", s.efficiency * 100), fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(
                        progress = { s.efficiency.toFloat() },
                        modifier = Modifier.fillMaxWidth().padding(start = 42.dp, top = 6.dp).clip(RoundedCornerShape(4.dp)),
                        color = when { s.efficiency >= 0.9 -> Good; s.efficiency >= 0.8 -> Warn; else -> Bad },
                    )
                }
            }
        }
        SectionTitle("Record with perfect lineups", "If both teams had started their best players every week.")
        Panel {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                PanelHeading("Team", Modifier.weight(1f))
                PanelHeading("Wins", Modifier.width(80.dp), TextAlign.End)
                PanelHeading("+/-", Modifier.width(40.dp), TextAlign.End)
            }
            PanelDivider()
            d.optimalRecord.forEachIndexed { i, r ->
                if (i > 0) PanelDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TeamCell(r.team, d.logoByName(r.team), modifier = Modifier.weight(1f), bold = false)
                    Text("${r.actualWins} → ${r.optimalWins}", Modifier.width(80.dp), textAlign = TextAlign.End,
                        style = MaterialTheme.typography.bodyMedium)
                    Text(
                        if (r.diff > 0) "+${r.diff}" else r.diff.toString(), Modifier.width(40.dp), textAlign = TextAlign.End,
                        fontWeight = FontWeight.SemiBold,
                        color = when { r.diff > 0 -> Bad; r.diff < 0 -> Good; else -> MaterialTheme.colorScheme.onSurfaceVariant },
                    )
                }
            }
        }
        SectionTitle("Worst lineup decisions")
        Panel {
            d.efficiency.sortedByDescending { it.leftOnBench }.take(10).forEachIndexed { i, e ->
                if (i > 0) PanelDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("WK ${e.week}", Modifier.width(44.dp), style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TeamCell(
                        d, e.teamId, e.team,
                        "Scored ${fmt1(e.actual)} of ${fmt1(e.optimal)}" + if (e.topBenched.isNotBlank()) " · benched ${e.topBenched}" else "",
                        Modifier.weight(1f),
                    )
                    Text("−${fmt1(e.leftOnBench)}", color = Bad, fontWeight = FontWeight.Bold)
                }
            }
        }
        SectionTitle("Inspect a week")
        Panel { Column(Modifier.padding(12.dp)) { LineupInspector(d) } }
    }
}

@Composable
private fun LineupInspector(d: Dashboard) {
    val weeks = d.data.boxScores.keys.sorted()
    var weekIdx by remember { mutableIntStateOf(weeks.lastIndex.coerceAtLeast(0)) }
    var teamId by remember { mutableStateOf(d.standings.first().teamId) }
    val week = weeks.getOrNull(weekIdx) ?: return
    val rosters = d.data.boxScores.getValue(week)
    val teamIds = rosters.keys.sortedBy { d.league.teamName(it) }
    val tid = if (teamId in rosters) teamId else teamIds.first()

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Picker("Week", weeks.map { it.toString() }, weekIdx, { weekIdx = it }, Modifier.weight(0.8f))
        Picker("Team", teamIds.map { d.league.teamName(it) }, teamIds.indexOf(tid), { teamId = teamIds[it] }, Modifier.weight(1.2f))
    }
    val roster = rosters.getValue(tid)
    val opt = remember(week, tid) { Analysis.optimalLineup(roster, d.league.lineupSlotCounts) }
    val optSlot = opt.picks.associate { (slot, p) -> p to slot }
    val actual = roster.filter { it.started }.sumOf { it.points }

    Text(
        "Scored ${fmt1(actual)} · best possible ${fmt1(maxOf(opt.total, actual))}",
        Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
    )
    Row(Modifier.padding(vertical = 4.dp)) {
        listOf("Player" to 1f, "Pos" to 0.35f, "Yours" to 0.45f, "Best" to 0.45f, "Pts" to 0.4f).forEach { (h, w) ->
            PanelHeading(h, Modifier.weight(w))
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    roster.sortedByDescending { it.points }.forEach { p ->
        val best = optSlot[p] ?: "BE"
        val mine = slotName(p.slotId)
        val wrong = (best == "BE") != (mine == "BE" || mine == "IR")
        Row(Modifier.padding(vertical = 4.dp)) {
            Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(p.position, Modifier.weight(0.35f), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(mine, Modifier.weight(0.45f), style = MaterialTheme.typography.bodySmall,
                fontWeight = if (wrong) FontWeight.Bold else FontWeight.Normal,
                color = if (wrong) Bad else MaterialTheme.colorScheme.onSurface)
            Text(best, Modifier.weight(0.45f), style = MaterialTheme.typography.bodySmall)
            Text(fmt1(p.points), Modifier.weight(0.4f), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

// --- Scoring ------------------------------------------------------------------------

private fun LazyListScope.scoringTab(d: Dashboard) {
    item {
        // 0 = weekly lines, 1 = cumulative lines, 2 = one week's scores as a ranked table, 3 = heat map.
        var mode by rememberSavedInt("scoring_mode", 0)
        val cumulative = mode == 1
        // Running totals all climb together, so cumulative mode plots each team's
        // total minus the league's average total: the gaps are what matter.
        val totals = remember(d) {
            // Every week for every team: a week without a game (a playoff bye, or knocked out) carries the
            // total forward, so those teams keep their line and still count toward the average.
            val allWeeks = d.games.map { it.week }.distinct().sorted()
            d.games.groupBy { it.team }.mapValues { (_, g) ->
                val byWeek = g.groupBy { it.week }.mapValues { (_, gs) -> gs.sumOf { it.points } }
                val first = byWeek.keys.min()
                var total = 0.0
                allWeeks.filter { it >= first }.map { w -> total += byWeek[w] ?: 0.0; w to total }
            }
        }
        val avgTotal = remember(totals) {
            totals.values.flatten().groupBy { it.first }.mapValues { (_, v) -> v.map { it.second }.average() }
        }
        val byTeam = remember(d, cumulative) {
            if (!cumulative) d.games.groupBy { it.team }.mapValues { (_, g) -> g.sortedBy { it.week }.map { it.week to it.points } }
            else totals.mapValues { (_, pts) -> pts.map { (w, t) -> w to t - avgTotal.getValue(w) } }
        }
        var selected by rememberSaveable { mutableStateOf(d.standings.first().team) }
        SectionTitle(
            when (mode) { 1 -> "Season points vs. average"; 2 -> "Week by week"; 3 -> "Heat map"; else -> "Weekly scores" },
            when (mode) {
                1 -> "Running total of points, above or below the league average. Tap a team to highlight it."
                2 -> "Every manager's score for one week, highest first. All-play: their record that week against everyone."
                3 -> "Each week's scores colored by where they ranked that week: green near the top, red near the bottom."
                else -> "Tap a team to highlight it."
            },
        )
        Picker("View", listOf("Weekly scores", "Cumulative", "Week by week", "Heat map"), mode, { mode = it },
            Modifier.fillMaxWidth().padding(bottom = 6.dp))
        if (mode == 2) {
            WeekTable(d)
        } else if (mode == 3) {
            HeatMap(d)
        } else {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            d.standings.forEach { r ->
                FilterChip(
                    selected = selected == r.team, onClick = { selected = r.team }, label = { Text(r.team) },
                    leadingIcon = { TeamLogo(d.logo(r.teamId), r.team, 18.dp, shape = CircleShape) },
                )
            }
        }
        Panel(Modifier.padding(top = 8.dp)) {
            LineChart(
                byTeam, selected, Modifier.padding(12.dp),
                height = if (cumulative) 280.dp else 200.dp,
                averageLabel = if (cumulative) "League average (0)" else "League average",
            )
            if (cumulative) {
                totals[selected]?.lastOrNull()?.let { (w, total) ->
                    val diff = total - avgTotal.getValue(w)
                    Text(
                        buildAnnotatedString {
                            append("$selected: ${fmt1(total)} pts through week $w · ")
                            withStyle(SpanStyle(color = if (diff >= 0) Good else Bad, fontWeight = FontWeight.Bold)) {
                                append("${signed(diff)} vs. average")
                            }
                        },
                        Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        val games = d.games.filter { it.team == selected }.sortedBy { it.week }
        if (games.isNotEmpty()) {
            SectionTitle("$selected by week")
            Panel {
                games.forEachIndexed { i, g ->
                    if (i > 0) PanelDivider()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("WK ${g.week}", Modifier.width(44.dp), style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ResultBadge(g.result)
                        Text(if (g.bye) fmt1(g.points) else "${fmt1(g.points)}–${fmt1(g.oppPoints)}",
                            Modifier.width(104.dp).padding(start = 8.dp),
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        if (g.bye) {
                            Text("Playoff bye", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            TeamLogo(d.logo(g.oppId), g.opponent, 20.dp, Modifier.padding(end = 6.dp), CircleShape)
                            Text(g.opponent, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        }
        SectionTitle("Consistency", "Average score ± week-to-week standard deviation. Low spread means fewer duds.")
        val maxAvg = d.standings.maxOf { it.avg }
        Panel {
            Spacer(Modifier.height(6.dp))
            d.standings.sortedByDescending { it.avg }.forEach { r ->
                BarRow(r.team, (r.avg / maxAvg).toFloat(), "${r.avg.toInt()}±${r.stdDev.toInt()}", logo = d.logo(r.teamId))
            }
            Spacer(Modifier.height(6.dp))
        }
        PointsByPosition(d)
    }
}

/**
 * Managers down the side, weeks across: each score tinted by its rank that
 * week (green best, red worst), so streaks show at a glance. The last column
 * is the average weekly rank.
 */
@Composable
private fun HeatMap(d: Dashboard) {
    val weeks = remember(d) { d.games.map { it.week }.distinct().sorted() }
    if (weeks.isEmpty()) {
        Text("No finished weeks yet.", Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    // (team, week) -> (points, rank within the week, 1 = best)
    val cells = remember(d) {
        d.games.groupBy { it.week }.flatMap { (w, games) ->
            games.sortedByDescending { it.points }.mapIndexed { i, g -> (g.teamId to w) to (g.points to i + 1) }
        }.toMap()
    }
    val teams = remember(d) { d.standings.map { it.teamId to it.team } }
    val n = teams.size
    val avgRank = remember(cells) {
        teams.associate { (id, _) -> id to weeks.mapNotNull { cells[id to it]?.second }.average() }
    }
    val scroll = rememberScrollState()
    val neutral = MaterialTheme.colorScheme.surfaceContainerHigh
    fun tint(rank: Int): Color {
        val f = if (n > 1) (rank - 1).toFloat() / (n - 1) else 0.5f // 0 best .. 1 worst
        return if (f <= 0.5f) androidx.compose.ui.graphics.lerp(Good, neutral, f * 2) else androidx.compose.ui.graphics.lerp(neutral, Bad, (f - 0.5f) * 2)
    }
    val cellW = 44.dp
    Panel {
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelHeading("Manager", Modifier.width(120.dp).padding(start = 12.dp))
            Row(Modifier.weight(1f).horizontalScroll(scroll)) {
                weeks.forEach { w -> PanelHeading("$w", Modifier.width(cellW), TextAlign.Center) }
                PanelHeading("Avg #", Modifier.width(52.dp), TextAlign.Center)
            }
        }
        PanelDivider()
        teams.forEach { (id, name) ->
            Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.width(120.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TeamLogo(d.logo(id), name, 22.dp, Modifier.padding(end = 6.dp), CircleShape)
                    Text(d.abbrev(id), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                Row(Modifier.weight(1f).horizontalScroll(scroll)) {
                    weeks.forEach { w ->
                        val cell = cells[id to w]
                        Box(
                            Modifier.width(cellW).height(30.dp).padding(1.dp).clip(RoundedCornerShape(4.dp))
                                .background(cell?.let { tint(it.second) } ?: Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(cell?.first?.toInt()?.toString() ?: "–", style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (cell?.second == 1) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                    Text(
                        avgRank[id]?.takeIf { !it.isNaN() }?.let { fmt1(it) } ?: "–",
                        Modifier.width(52.dp).align(Alignment.CenterVertically), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Best", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            (1..n).forEach { r ->
                Box(Modifier.padding(horizontal = 1.dp).size(width = 14.dp, height = 10.dp).clip(RoundedCornerShape(2.dp)).background(tint(r)))
            }
            Text("Worst", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One week's scores, every manager ranked highest to lowest, with a week picker. */
@Composable
private fun WeekTable(d: Dashboard) {
    val weeks = remember(d) { d.games.map { it.week }.distinct().sorted() }
    if (weeks.isEmpty()) {
        Text("No finished weeks yet.", Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    var week by rememberSaveable(weeks.last()) { mutableIntStateOf(weeks.last()) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Panel(Modifier.padding(bottom = 8.dp)) { WeekBar(week, weeks, WeekBadge.PAST) { week = it } }
    val rows = d.games.filter { it.week == week }.sortedByDescending { it.points }
    RecapCard(d, week, rows)
    val avg = rows.map { it.points }.average()
    Panel {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            PanelHeading("#", Modifier.width(28.dp))
            PanelHeading("Manager", Modifier.weight(1f))
            PanelHeading("All-play", Modifier.width(64.dp), TextAlign.End)
            PanelHeading("Score", Modifier.width(84.dp), TextAlign.End)
        }
        PanelDivider()
        rows.forEachIndexed { i, g ->
            if (i > 0) PanelDivider()
            // Their record that week if they'd played every other team.
            val beat = rows.count { it.teamId != g.teamId && it.points < g.points }
            val tied = rows.count { it.teamId != g.teamId && it.points == g.points }
            val lost = rows.size - 1 - beat - tied
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", Modifier.width(28.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = muted)
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    // In the playoffs, say which bracket the game was in.
                    val tier = d.league.matchups.firstOrNull { m -> m.week == g.week && (m.homeId == g.teamId || m.awayId == g.teamId) }
                        ?.takeIf { it.isPlayoff }?.let { if (it.inWinnersBracket) " · Playoffs" else " · Consolation" } ?: ""
                    TeamCell(d, g.teamId, g.team, if (g.bye) "Playoff bye" else "vs ${g.opponent} ${fmt1(g.oppPoints)}$tier")
                }
                Text(if (tied > 0) "$beat-$lost-$tied" else "$beat-$lost", Modifier.width(64.dp), textAlign = TextAlign.End,
                    style = MaterialTheme.typography.bodySmall, color = muted)
                Row(Modifier.width(84.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    ResultBadge(g.result)
                    Text(fmt1(g.points), Modifier.padding(start = 6.dp), fontWeight = FontWeight.Bold,
                        color = when (i) { 0 -> Good; rows.lastIndex -> Bad; else -> MaterialTheme.colorScheme.onSurface })
                }
            }
        }
        PanelDivider()
        Text("League average ${fmt1(avg)} · high ${fmt1(rows.first().points)} · low ${fmt1(rows.last().points)}",
            Modifier.padding(12.dp), style = MaterialTheme.typography.labelSmall, color = muted)
    }
}

/** The week's headlines (high, low, blowout, nail-biter, top player, bench blunder) with a Share button. */
@Composable
private fun RecapCard(d: Dashboard, week: Int, games: List<TeamGame>) {
    val lines = remember(d, week) {
        WeeklyRecap.lines(games, d.data.boxScores[week], { d.league.teamName(it) }, d.efficiency.filter { it.week == week })
    }
    if (lines.isEmpty()) return
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Panel(Modifier.padding(bottom = 8.dp)) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelHeading("Week $week recap", Modifier.weight(1f))
            TextButton(onClick = {
                RecapShare.share(context, "Week $week recap", d.league.name, lines)
            }) { Text("Share") }
        }
        lines.forEach { l ->
            PanelDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(l.label, Modifier.width(112.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                    color = muted)
                Column(Modifier.weight(1f)) {
                    Text(l.headline, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(l.detail, style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** W / L / T in a small colored square. */
@Composable
private fun ResultBadge(result: Char) {
    val color = when (result) { 'W' -> Good; 'L' -> Bad; else -> MaterialTheme.colorScheme.onSurfaceVariant }
    Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
        Text(result.toString(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = color)
    }
}

// --- Head to head -------------------------------------------------------------------

private fun LazyListScope.headToHeadTab(d: Dashboard) {
    item {
        SectionTitle("Head-to-head", "Row team's record against the column team this season (playoffs included). Scroll sideways.")
        val m = d.headToHead
        val abbrevs = m.teamIds.map { d.abbrev(it) }
        Panel {
            Box(Modifier.padding(8.dp)) {
                MatrixTable(
                    matrix = m,
                    abbrevs = abbrevs,
                    cellText = { r -> r?.let { if (it.w + it.l + it.t == 0) "" else it.toString() } ?: "—" },
                    cellColor = { _, _, r ->
                        when {
                            r == null -> MaterialTheme.colorScheme.surfaceVariant
                            r.w > r.l -> Good.copy(alpha = 0.18f)
                            r.l > r.w -> Bad.copy(alpha = 0.18f)
                            else -> Color.Transparent
                        }
                    },
                )
            }
            PanelDivider()
            AbbrevKey(m.names, abbrevs)
        }
    }
}

// --- Records ------------------------------------------------------------------------

private fun LazyListScope.recordsTab(d: Dashboard) {
    d.notable.forEach { (title, games) ->
        item(key = "t$title") {
            SectionTitle(title)
            val margin = "game" in title.lowercase() || "blowout" in title.lowercase() || "loss" in title.lowercase()
            Panel {
                games.forEachIndexed { i, g ->
                    if (i > 0) PanelDivider()
                    GameRow(d, g, margin)
                }
            }
        }
    }
}

@Composable
private fun GameRow(d: Dashboard, g: TeamGame, showMargin: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("WK ${g.week}", Modifier.width(44.dp), style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TeamCell(d, g.teamId, "${g.team} ${fmt1(g.points)}", "vs ${g.opponent} ${fmt1(g.oppPoints)}", Modifier.weight(1f))
        if (showMargin) {
            Text("by ${fmt1(kotlin.math.abs(g.margin))}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        } else {
            ResultBadge(g.result)
        }
    }
}

/**
 * Every team as its logo: points scored across, points allowed up. The average
 * lines split it into good/bad (scoring) and lucky/unlucky (what opponents scored).
 */
@Composable
private fun PointsChart(d: Dashboard, myTeam: Int?) {
    val rows = d.standings
    var selected by remember(myTeam) { mutableStateOf(myTeam ?: rows.first().teamId) }
    val pfLo = rows.minOf { it.pointsFor }
    val pfHi = rows.maxOf { it.pointsFor }
    val paLo = rows.minOf { it.pointsAgainst }
    val paHi = rows.maxOf { it.pointsAgainst }
    val pfAvg = rows.map { it.pointsFor }.average()
    val paAvg = rows.map { it.pointsAgainst }.average()
    // 0..1 within the league's range, padded so logos don't sit on the edges.
    fun x(v: Double) = if (pfHi > pfLo) (0.08 + 0.84 * (v - pfLo) / (pfHi - pfLo)).toFloat() else 0.5f
    fun y(v: Double) = if (paHi > paLo) (0.92 - 0.84 * (v - paLo) / (paHi - paLo)).toFloat() else 0.5f
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val line = MaterialTheme.colorScheme.outline
    val logo = 30.dp

    Column(Modifier.padding(12.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(300.dp)) {
            val w = maxWidth
            val h = maxHeight
            Canvas(Modifier.matchParentSize()) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                val ax = size.width * x(pfAvg)
                val ay = size.height * y(paAvg)
                drawLine(line, Offset(ax, 0f), Offset(ax, size.height), 1.5.dp.toPx(), pathEffect = dash)
                drawLine(line, Offset(0f, ay), Offset(size.width, ay), 1.5.dp.toPx(), pathEffect = dash)
            }
            // Quadrant names in the corners.
            val label = MaterialTheme.typography.labelSmall
            Text("Bad & unlucky", Modifier.align(Alignment.TopStart), style = label, color = Bad.copy(alpha = 0.8f))
            Text("Good & unlucky", Modifier.align(Alignment.TopEnd), style = label, color = Warn)
            Text("Bad & lucky", Modifier.align(Alignment.BottomStart), style = label, color = Warn)
            Text("Good & lucky", Modifier.align(Alignment.BottomEnd), style = label, color = Good)
            rows.forEach { r ->
                val mine = r.teamId == myTeam
                val chosen = r.teamId == selected
                val dot = if (chosen) logo + 8.dp else logo
                Box(
                    Modifier
                        .offset(
                            x = (w * x(r.pointsFor) - dot / 2).coerceIn(0.dp, w - dot),
                            y = (h * y(r.pointsAgainst) - dot / 2).coerceIn(0.dp, h - dot),
                        )
                        .size(dot)
                        .clip(CircleShape)
                        .border(
                            if (chosen || mine) 2.dp else 0.dp,
                            if (mine) MaterialTheme.colorScheme.primary else if (chosen) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                            CircleShape,
                        )
                        .clickable { selected = r.teamId },
                ) {
                    TeamLogo(d.logo(r.teamId), d.abbrev(r.teamId), dot, shape = CircleShape)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("← fewer points scored", style = MaterialTheme.typography.labelSmall, color = muted)
            Text("more →", style = MaterialTheme.typography.labelSmall, color = muted)
        }
        rows.firstOrNull { it.teamId == selected }?.let { r ->
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            val good = r.pointsFor >= pfAvg
            val lucky = r.pointsAgainst <= paAvg
            Row(verticalAlignment = Alignment.CenterVertically) {
                TeamCell(d, r.teamId, r.team, "${r.record} · ${if (good) "Good" else "Bad"} & ${if (lucky) "lucky" else "unlucky"}",
                    Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text("${fmt1(r.pointsFor)} PF", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium,
                        color = if (good) Good else Bad)
                    Text("${fmt1(r.pointsAgainst)} PA", style = MaterialTheme.typography.bodySmall, color = if (lucky) Good else Bad)
                }
            }
            Text(
                "League average ${fmt1(pfAvg)} PF · ${fmt1(paAvg)} PA",
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = muted,
            )
        }
    }
}

// --- Beats ESPN, points by position ---------------------------------------------------

/** Each team's starters against ESPN's projections: who gets more than expected out of their lineup. */
@Composable
private fun BeatsEspn(d: Dashboard, myTeam: Int?) {
    val rows = remember(d) { TeamStats.vsProjection(d.data.boxScores) { d.league.teamName(it) } }
    if (rows.isEmpty()) return
    SectionTitle("Beats ESPN", "Starters' points against ESPN's projections for them. Per week, and weeks the lineup beat its projection.")
    Panel {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            PanelHeading("Team", Modifier.weight(1f))
            PanelHeading("Per wk", Modifier.width(64.dp), TextAlign.End)
            PanelHeading("Beat", Modifier.width(52.dp), TextAlign.End)
        }
        PanelDivider()
        rows.forEachIndexed { i, r ->
            if (i > 0) PanelDivider()
            Row(
                Modifier.fillMaxWidth()
                    .background(if (r.teamId == myTeam) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TeamCell(d, r.teamId, r.team, "${fmt1(r.actual)} scored · ${fmt1(r.projected)} projected", Modifier.weight(1f))
                Text(signed(r.perWeek), Modifier.width(64.dp), textAlign = TextAlign.End, fontWeight = FontWeight.Bold,
                    color = if (r.perWeek >= 0) Good else Bad)
                Text("${r.weeksBeat}/${r.weeks}", Modifier.width(52.dp), textAlign = TextAlign.End,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private val POSITION_COLORS = mapOf(
    "QB" to Color(0xFF6EA8FE), "RB" to Color(0xFF63D297), "WR" to Color(0xFFFFB648),
    "TE" to Color(0xFFF25C9C), "K" to Color(0xFFB39DDB), "D/ST" to Color(0xFF90A4AE),
)

/** A stacked bar of [byPos] (position -> points), with each position's share as its width. */
@Composable
private fun PositionBar(byPos: Map<String, Double>, modifier: Modifier = Modifier, height: Dp = 16.dp) {
    val total = byPos.values.sum().takeIf { it > 0 } ?: return
    Row(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(4.dp))) {
        (TeamStats.POSITION_ORDER + byPos.keys.filter { it !in TeamStats.POSITION_ORDER }).forEach { pos ->
            val v = byPos[pos] ?: 0.0
            if (v > 0) Box(Modifier.weight((v / total).toFloat()).fillMaxHeight().background(POSITION_COLORS[pos] ?: Color.Gray))
        }
    }
}

@Composable
private fun PositionLegend() {
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        TeamStats.POSITION_ORDER.forEach { pos ->
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(POSITION_COLORS.getValue(pos)))
            Text(" $pos  ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Where each team's points come from: starters' points by position, as a share of the team's total. */
@Composable
private fun PointsByPosition(d: Dashboard) {
    val byTeam = remember(d) { TeamStats.pointsByPosition(d.data.boxScores) }
    if (byTeam.isEmpty()) return
    var selected by remember { mutableStateOf<Int?>(null) }
    SectionTitle("Where the points come from", "Starters' points by position this season. Tap a team for the numbers.")
    Panel {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PositionLegend()
            d.standings.forEach { r ->
                val pos = byTeam[r.teamId] ?: return@forEach
                Column(Modifier.clip(RoundedCornerShape(6.dp)).clickable { selected = if (selected == r.teamId) null else r.teamId }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TeamLogo(d.logo(r.teamId), r.team, 20.dp, Modifier.padding(end = 6.dp), CircleShape)
                        Text(r.team, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    PositionBar(pos, Modifier.padding(top = 4.dp))
                    if (selected == r.teamId) {
                        val total = pos.values.sum()
                        Text(
                            TeamStats.POSITION_ORDER.filter { (pos[it] ?: 0.0) > 0 }
                                .joinToString(" · ") { "$it ${fmt1(pos.getValue(it))} (${(100 * pos.getValue(it) / total).toInt()}%)" },
                            Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

// --- Manager profile -----------------------------------------------------------------

/** One manager's season in one place: record, scoring, streaks, head-to-head and the players they lean on. */
@Composable
private fun TeamProfileSheet(d: Dashboard, teamId: Int, onDismiss: () -> Unit) {
    val r = d.standings.firstOrNull { it.teamId == teamId } ?: return
    val games = remember(d, teamId) { d.games.filter { it.teamId == teamId }.sortedBy { it.week } }
    val streaks = remember(games) { TeamStats.streaks(games) }
    val byPos = remember(d, teamId) { TeamStats.pointsByPosition(d.data.boxScores)[teamId].orEmpty() }
    val vsEspn = remember(d, teamId) { TeamStats.vsProjection(d.data.boxScores) { d.league.teamName(it) }.firstOrNull { it.teamId == teamId } }
    val usage = remember(d, teamId) { TeamStats.mostStarted(d.data.boxScores, teamId) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TeamLogo(d.logo(teamId), r.team, 64.dp, Modifier.padding(end = 14.dp), CircleShape)
                Column(Modifier.weight(1f)) {
                    Text(r.team, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (r.owner.isNotBlank()) Text(r.owner, color = muted)
                    Text("${r.record} · ${ordinal(r.rank)} in standings · #${r.powerRank} power",
                        style = MaterialTheme.typography.bodySmall, color = muted)
                }
            }
            Row(Modifier.padding(top = 8.dp)) {
                listOf(
                    "PF" to fmt1(r.pointsFor), "PA" to fmt1(r.pointsAgainst), "Avg" to fmt1(r.avg),
                    "Streak" to (streaks.currentText ?: "–"),
                ).forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = muted)
                        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text("Longest win streak ${streaks.longestWin} · longest losing streak ${streaks.longestLoss}" +
                " · all-play ${r.allPlay} · luck ${signed(r.luck)}",
                style = MaterialTheme.typography.bodySmall, color = muted)
            val best = games.maxByOrNull { it.points }
            val worst = games.minByOrNull { it.points }
            if (best != null && worst != null) {
                Text("Best week: ${fmt1(best.points)} (wk ${best.week} vs ${best.opponent}) · worst: ${fmt1(worst.points)} (wk ${worst.week})",
                    style = MaterialTheme.typography.bodySmall)
            }
            vsEspn?.let {
                Text(
                    "Starters vs ESPN: ${signed(it.perWeek)} pts a week · beat the projection ${it.weeksBeat} of ${it.weeks} weeks",
                    style = MaterialTheme.typography.bodySmall, color = if (it.perWeek >= 0) Good else Bad,
                )
            }

            if (games.isNotEmpty()) {
                SectionTitle("Scoring")
                LineChart(
                    d.games.groupBy { it.team }.mapValues { (_, g) -> g.sortedBy { it.week }.map { it.week to it.points } },
                    r.team, height = 140.dp,
                )
            }
            if (byPos.isNotEmpty()) {
                SectionTitle("Points by position")
                PositionLegend()
                PositionBar(byPos, Modifier.padding(top = 4.dp))
            }

            val h2h = games.filter { !it.bye }.groupBy { it.oppId }
            if (h2h.isNotEmpty()) {
                SectionTitle("Head-to-head")
                h2h.entries.sortedBy { d.league.teamName(it.key) }.forEach { (opp, gs) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TeamLogo(d.logo(opp), d.league.teamName(opp), 22.dp, Modifier.padding(end = 8.dp), CircleShape)
                        Text(d.league.teamName(opp), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        gs.forEach { g -> Box(Modifier.padding(start = 4.dp)) { ResultBadge(g.result) } }
                        Text(gs.joinToString(", ") { "${fmt1(it.points)}–${fmt1(it.oppPoints)}" }, Modifier.padding(start = 8.dp),
                            style = MaterialTheme.typography.labelSmall, color = muted)
                    }
                }
            }
            if (usage.isNotEmpty()) {
                SectionTitle("Most started")
                usage.forEach { u ->
                    Row {
                        Text("${u.name} (${u.position})", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${u.starts} starts · ${fmt1(u.points)} pts", style = MaterialTheme.typography.labelSmall, color = muted)
                    }
                }
            }
        }
    }
}
