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
        val order = Odds.bracketOrder(size) // seed at each bracket position
        val position = order.withIndex().associate { (i, seed) -> seed to i }
        val teamAt = seeds.entries.associate { (team, seed) -> seed to team }
        fun side(team: Int?, points: Double? = null, won: Boolean = false) = BracketSide(team, team?.let { seeds[it] }, points, won)
        // Where a game sits in its round: by the bracket position of its best seed (ESPN's own games
        // decide who plays whom, so reseeded leagues come out right too).
        fun rank(g: BracketGame) = listOfNotNull(g.top.seed, g.bottom.seed).minOrNull()?.let { position[it] } ?: Int.MAX_VALUE

        // ESPN's bracket games by round: one matchup period per round, in order.
        val bracketGames = league.matchups.filter { it.inWinnersBracket }
        val weeks = bracketGames.map { it.week }.distinct().sorted()

        fun fromMatchup(r: Int, m: Matchup): BracketGame {
            val away = m.awayId ?: return BracketGame(r, 0, side(m.homeId, m.homePoints.takeIf { it > 0 }, won = true), side(null),
                m.week, complete = true, bye = true)
            val home = side(m.homeId, m.homePoints.takeIf { it > 0 || m.complete }, m.winner == "HOME")
            val other = side(away, m.awayPoints.takeIf { it > 0 || m.complete }, m.winner == "AWAY")
            val (top, bottom) = if ((home.seed ?: 99) <= (other.seed ?: 99)) home to other else other to home
            return BracketGame(r, 0, top, bottom, m.week, m.complete)
        }

        fun winnerOf(g: BracketGame): BracketSide? = when {
            g.top.won -> g.top.copy(points = null, won = false)
            g.bottom.won -> g.bottom.copy(points = null, won = false)
            else -> null
        }

        val rounds = mutableListOf<List<BracketGame>>()
        for (r in 0 until roundCount) {
            val expected = size shr (r + 1)
            val scheduled = weeks.getOrNull(r)?.let { w -> bracketGames.filter { it.week == w } }.orEmpty()
            val games: List<BracketGame> = when {
                scheduled.isNotEmpty() -> {
                    val played = scheduled.map { fromMatchup(r, it) }
                    if (r == 0) {
                        // Seeds with no first-round game had a bye (ESPN may or may not list those).
                        val inRound = played.flatMap { listOfNotNull(it.top.teamId, it.bottom.teamId) }.toSet()
                        val byes = (1..spots).mapNotNull { teamAt[it] }.filter { it !in inRound }
                            .map { BracketGame(r, 0, side(it, won = true), side(null), weeks[0], complete = true, bye = true) }
                        played + byes
                    } else played
                }
                r == 0 -> (0 until expected).map { slot ->
                    // Not started: the seeded matchups, with byes for the top seeds.
                    val topSeed = order[2 * slot]
                    val bottomSeed = order[2 * slot + 1]
                    if (bottomSeed > spots) BracketGame(r, slot, side(teamAt[topSeed], won = true), side(null), complete = true, bye = true)
                    else BracketGame(r, slot, side(teamAt[topSeed]), side(teamAt[bottomSeed]))
                }
                else -> {
                    // Not scheduled yet: whoever has come through, paired as the bracket feeds them.
                    val prev = rounds[r - 1]
                    (0 until expected).map { slot ->
                        val a = prev.getOrNull(2 * slot)?.let { winnerOf(it) } ?: side(null)
                        val b = prev.getOrNull(2 * slot + 1)?.let { winnerOf(it) } ?: side(null)
                        val (top, bottom) = if ((a.seed ?: 99) <= (b.seed ?: 99)) a to b else b to a
                        BracketGame(r, slot, top, bottom)
                    }
                }
            }
            // Line the round up by seed, and pad with TBD games if ESPN has fewer than a full round.
            val sorted = games.sortedBy { rank(it) }
            val padded = sorted + List((expected - sorted.size).coerceAtLeast(0)) { BracketGame(r, 0, side(null), side(null)) }
            rounds += padded.withIndex().map { (i, g) -> g.copy(slot = i) }
        }
        val final = rounds.last().first()
        val champion = if (final.complete) winnerOf(final)?.teamId else null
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
