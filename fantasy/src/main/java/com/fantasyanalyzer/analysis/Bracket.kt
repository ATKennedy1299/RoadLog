package com.fantasyanalyzer.analysis

import com.fantasyanalyzer.data.League
import com.fantasyanalyzer.data.Matchup

/** One side of a bracket game: who (null = to be decided), their seed, points so far, and whether they won. */
data class BracketSide(val teamId: Int?, val seed: Int?, val points: Double? = null, val won: Boolean = false)

/** A game in the championship bracket, placed by round and position so the rounds line up. */
data class BracketGame(
    val round: Int,
    val slot: Int,
    val top: BracketSide,
    val bottom: BracketSide,
    /** The matchup period it's played in, once ESPN has scheduled it. */
    val week: Int? = null,
    val complete: Boolean = false,
    /** The top seed skips this round. */
    val bye: Boolean = false,
)

data class Bracket(val rounds: List<List<BracketGame>>, val roundNames: List<String>, val champion: Int?)

object Brackets {
    /**
     * The championship bracket, laid out like ESPN's: standard seeding (1 v 8,
     * 4 v 5, ...; byes for the top seeds when the field isn't a power of two),
     * filled in with ESPN's playoff matchups and, for rounds ESPN hasn't
     * scheduled yet, whoever has already advanced. [seeds] is team id -> seed.
     */
    fun build(league: League, seeds: Map<Int, Int>): Bracket? {
        val spots = league.playoffTeamCount
        if (spots < 2 || seeds.isEmpty()) return null
        var size = 1
        while (size < spots) size *= 2
        val roundCount = Integer.numberOfTrailingZeros(size)
        val order = Odds.bracketOrder(size) // seed at each position
        val position = order.withIndex().associate { (i, seed) -> seed to i }
        val seedOf = seeds
        val teamAt = seeds.entries.associate { (team, seed) -> seed to team }

        // ESPN's bracket games by round: one matchup period per round, in order.
        val bracketGames = league.matchups.filter { it.inWinnersBracket }
        val weeks = bracketGames.map { it.week }.distinct().sorted()
        // When ESPN lists the bye weeks as their own (bye) games they count as round 1 too.
        val byRound = weeks.withIndex().associate { (i, w) -> i to bracketGames.filter { it.week == w } }

        fun slotOf(team: Int, round: Int): Int? = seedOf[team]?.let { position[it] }?.shr(round + 1)

        val rounds = mutableListOf<List<BracketGame>>()
        for (r in 0 until roundCount) {
            val games = (0 until (size shr (r + 1))).map { slot ->
                val m: Matchup? = byRound[r].orEmpty().firstOrNull { g ->
                    slotOf(g.homeId, r) == slot || g.awayId?.let { slotOf(it, r) } == slot
                }
                if (m != null && m.awayId != null) {
                    val home = BracketSide(m.homeId, seedOf[m.homeId], m.homePoints.takeIf { it > 0 || m.complete },
                        m.winner == "HOME")
                    val away = BracketSide(m.awayId, seedOf[m.awayId], m.awayPoints.takeIf { it > 0 || m.complete },
                        m.winner == "AWAY")
                    // Better seed on top.
                    val (top, bottom) = if ((home.seed ?: 99) <= (away.seed ?: 99)) home to away else away to home
                    BracketGame(r, slot, top, bottom, m.week, m.complete)
                } else if (r == 0) {
                    val topSeed = order[2 * slot]
                    val bottomSeed = order[2 * slot + 1]
                    if (bottomSeed > spots) {
                        BracketGame(r, slot, BracketSide(teamAt[topSeed], topSeed, won = true), BracketSide(null, null), bye = true,
                            complete = true)
                    } else {
                        BracketGame(r, slot, BracketSide(teamAt[topSeed], topSeed), BracketSide(teamAt[bottomSeed], bottomSeed),
                            week = weeks.firstOrNull())
                    }
                } else {
                    // Not scheduled yet: whoever has come through the two games feeding this one.
                    val prev = rounds[r - 1]
                    fun winner(g: BracketGame?): BracketSide = when {
                        g == null -> BracketSide(null, null)
                        g.top.won -> g.top.copy(points = null, won = false)
                        g.bottom.won -> g.bottom.copy(points = null, won = false)
                        else -> BracketSide(null, null)
                    }
                    val a = winner(prev.getOrNull(2 * slot))
                    val b = winner(prev.getOrNull(2 * slot + 1))
                    val (top, bottom) = if ((a.seed ?: 99) <= (b.seed ?: 99)) a to b else b to a
                    BracketGame(r, slot, top, bottom, weeks.getOrNull(r))
                }
            }
            rounds += games
        }
        val final = rounds.last().single()
        val champion = when {
            !final.complete -> null
            final.top.won -> final.top.teamId
            final.bottom.won -> final.bottom.teamId
            else -> null
        }
        val names = (0 until roundCount).map { r ->
            when (roundCount - 1 - r) {
                0 -> "Championship"
                1 -> "Semifinals"
                2 -> "Quarterfinals"
                else -> "Round ${r + 1}"
            }
        }
        return Bracket(rounds, names, champion)
    }

    /**
     * Seeds: ESPN's own once it has set them, otherwise the regular-season
     * standings order for the playoff spots.
     */
    fun seeds(league: League, standingsOrder: List<Int>): Map<Int, Int> {
        val espn = league.teams.values.mapNotNull { t -> t.playoffSeed?.let { t.id to it } }.toMap()
        if (espn.isNotEmpty()) return espn.filterValues { it <= league.playoffTeamCount }
        return standingsOrder.take(league.playoffTeamCount).withIndex().associate { (i, id) -> id to i + 1 }
    }
}
