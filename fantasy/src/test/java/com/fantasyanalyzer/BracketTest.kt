package com.fantasyanalyzer

import com.fantasyanalyzer.analysis.Analysis
import com.fantasyanalyzer.analysis.Brackets
import com.fantasyanalyzer.data.EspnParser
import com.fantasyanalyzer.data.League
import com.fantasyanalyzer.data.Matchup
import com.fantasyanalyzer.data.Team
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test

class BracketTest {
    // Team id = 10 + seed, so seeds are easy to read.
    private val teams = (1..8).associate { s -> (10 + s) to Team(10 + s, "T$s", "T$s", "", playoffSeed = if (s <= 6) s else null) }
    private fun game(week: Int, home: Int, away: Int, hp: Double, ap: Double, winner: String, tier: String = "WINNERS_BRACKET") =
        Matchup(week, 10 + home, 10 + away, hp, ap, winner, true, tier)

    @Test
    fun sixTeamsWithByes() {
        val ms = listOf(
            game(15, 4, 5, 110.0, 100.0, "HOME"), game(15, 3, 6, 90.0, 120.0, "AWAY"),
            game(15, 7, 8, 80.0, 85.0, "AWAY", tier = "LOSERS_CONSOLATION_LADDER"),
            game(16, 1, 4, 50.0, 40.0, "UNDECIDED"), game(16, 2, 6, 0.0, 0.0, "UNDECIDED"),
        )
        val league = League(1, 2026, "L", teams, ms, 16, 14, mapOf(0 to 1), playoffTeamCount = 6)
        val seeds = Brackets.seeds(league, emptyList())
        assertEquals(6, seeds.size) // only the playoff teams
        val b = Brackets.build(league, seeds)!!
        assertEquals(listOf("Quarterfinals", "Semifinals", "Championship"), b.roundNames)

        val r1 = b.rounds[0]
        assertEquals(4, r1.size)
        assertTrue(r1[0].bye) // 1 seed's bye
        assertEquals(11, r1[0].top.teamId)
        assertEquals(listOf(14, 15), listOf(r1[1].top.teamId, r1[1].bottom.teamId)) // 4 v 5
        assertTrue(r1[1].top.won)
        assertTrue(r1[2].bye) // 2 seed
        assertEquals(16, r1[3].bottom.teamId) // 3 v 6, the 6 seed won
        assertTrue(r1[3].bottom.won)

        val semis = b.rounds[1]
        assertEquals(listOf(11, 14), listOf(semis[0].top.teamId, semis[0].bottom.teamId))
        assertEquals(50.0, semis[0].top.points!!, 1e-9) // live score
        assertEquals(listOf(12, 16), listOf(semis[1].top.teamId, semis[1].bottom.teamId))
        assertNull(semis[1].top.points) // not started

        val final = b.rounds[2].single()
        assertNull(final.top.teamId) // still to be decided
        assertNull(b.champion)
    }

    @Test
    fun afterTheByesRoundTwoComesFromEspn() {
        // Round 1 over; ESPN reseeded: the 1 seed plays the lowest seed left (6), the 2 seed plays the 4.
        val ms = listOf(
            game(15, 4, 5, 110.0, 100.0, "HOME"), game(15, 3, 6, 90.0, 120.0, "AWAY"),
            game(16, 1, 6, 0.0, 0.0, "UNDECIDED"), game(16, 2, 4, 0.0, 0.0, "UNDECIDED"),
        )
        val league = League(1, 2026, "L", teams, ms, 16, 14, mapOf(0 to 1), playoffTeamCount = 6)
        val b = Brackets.build(league, Brackets.seeds(league, emptyList()))!!
        val semis = b.rounds[1]
        assertEquals(listOf(11, 16), listOf(semis[0].top.teamId, semis[0].bottom.teamId))
        assertEquals(listOf(12, 14), listOf(semis[1].top.teamId, semis[1].bottom.teamId))
        assertTrue(semis.none { it.top.teamId == null || it.bottom.teamId == null }) // no TBD after the byes
    }

    @Test
    fun roundTwoNotScheduledYetUsesWhoAdvanced() {
        val ms = listOf(game(15, 4, 5, 110.0, 100.0, "HOME"), game(15, 3, 6, 90.0, 120.0, "AWAY"))
        val league = League(1, 2026, "L", teams, ms, 16, 14, mapOf(0 to 1), playoffTeamCount = 6)
        val semis = Brackets.build(league, Brackets.seeds(league, emptyList()))!!.rounds[1]
        assertEquals(listOf(11, 14), listOf(semis[0].top.teamId, semis[0].bottom.teamId)) // bye team vs 4/5 winner
        assertEquals(listOf(12, 16), listOf(semis[1].top.teamId, semis[1].bottom.teamId))
    }

    @Test
    fun finishedButUndecidedPlayoffGamesCount() {
        // Week 15 is over (we're in 16) but ESPN still says UNDECIDED; week 16's game is in progress.
        val raw = JSONObject(
            """{"id": 1, "seasonId": 2026, "scoringPeriodId": 16,
              "status": {"currentMatchupPeriod": 16},
              "settings": {"scheduleSettings": {"matchupPeriodCount": 14, "playoffTeamCount": 4,
                "matchupPeriods": {"15": [15], "16": [16]}}},
              "teams": [{"id": 1, "playoffSeed": 1}, {"id": 2, "playoffSeed": 4}, {"id": 3, "playoffSeed": 2}, {"id": 4, "playoffSeed": 3}],
              "schedule": [
                {"matchupPeriodId": 15, "playoffTierType": "WINNERS_BRACKET", "winner": "UNDECIDED",
                 "home": {"teamId": 1, "totalPoints": 120.5}, "away": {"teamId": 2, "totalPoints": 98.0}},
                {"matchupPeriodId": 16, "playoffTierType": "WINNERS_BRACKET", "winner": "UNDECIDED",
                 "home": {"teamId": 1, "totalPoints": 40.0}, "away": {"teamId": 3, "totalPoints": 12.0}}]}"""
        )
        val league = EspnParser.parseLeague(raw)
        val w15 = league.matchups.first { it.week == 15 }
        assertEquals("HOME", w15.winner)
        assertTrue(w15.complete)
        assertEquals("UNDECIDED", league.matchups.first { it.week == 16 }.winner) // still being played
        // So the scoring views include it.
        assertTrue(Analysis.teamWeeks(league, includePlayoffs = true).any { it.week == 15 })
    }

    @Test
    fun byeScoresCountInScoringButNotRecords() {
        val raw = JSONObject(
            """{"id": 1, "seasonId": 2026, "scoringPeriodId": 16,
              "status": {"currentMatchupPeriod": 16},
              "settings": {"scheduleSettings": {"matchupPeriodCount": 14, "playoffTeamCount": 6,
                "matchupPeriods": {"15": [15], "16": [16]}}},
              "teams": [{"id": 1, "playoffSeed": 1}, {"id": 4, "playoffSeed": 4}, {"id": 5, "playoffSeed": 5}],
              "schedule": [
                {"matchupPeriodId": 15, "playoffTierType": "WINNERS_BRACKET", "winner": "UNDECIDED",
                 "home": {"teamId": 1, "totalPoints": 131.2}},
                {"matchupPeriodId": 15, "playoffTierType": "WINNERS_BRACKET", "winner": "HOME",
                 "home": {"teamId": 4, "totalPoints": 110.0}, "away": {"teamId": 5, "totalPoints": 100.0}},
                {"matchupPeriodId": 16, "playoffTierType": "WINNERS_BRACKET", "winner": "UNDECIDED",
                 "home": {"teamId": 1, "totalPoints": 20.0}}]}"""
        )
        val league = EspnParser.parseLeague(raw)
        val scores = Analysis.teamScores(league)
        val bye = scores.single { it.teamId == 1 }
        assertTrue(bye.bye)
        assertEquals(131.2, bye.points, 1e-9) // week 15's bye score; week 16 isn't over
        assertEquals('B', bye.result)
        assertTrue(Analysis.teamWeeks(league, includePlayoffs = true).none { it.bye }) // records never see byes
    }

    @Test
    fun noTiersFromEspnBracketIsWorkedOut() {
        // A real league's data (reported from the app): ESPN sent playoffTierType NONE for every game.
        fun g(week: Int, home: Int, away: Int?, hp: Double, ap: Double, winner: String) =
            """{"matchupPeriodId": $week, "playoffTierType": "NONE", "winner": "$winner",
               "home": {"teamId": $home, "totalPoints": $hp}""" +
                (if (away != null) ""","away": {"teamId": $away, "totalPoints": $ap}}""" else "}")
        val seeds = listOf(18 to 1, 7 to 2, 15 to 3, 14 to 4, 1 to 5, 11 to 6, 13 to 7, 12 to 8, 17 to 9, 16 to 10)
        val raw = JSONObject(
            """{"id": 1, "seasonId": 2026, "scoringPeriodId": 16, "status": {"currentMatchupPeriod": 16},
              "settings": {"scheduleSettings": {"matchupPeriodCount": 14, "playoffTeamCount": 6,
                "matchupPeriods": {"15": [15], "16": [16], "17": [17]}}},
              "teams": [${seeds.joinToString { (id, s) -> """{"id": $id, "playoffSeed": $s}""" }}],
              "schedule": [${listOf(
                g(15, 18, null, 122.2, 0.0, "UNDECIDED"), g(15, 14, 1, 113.5, 138.84, "AWAY"),
                g(15, 15, 11, 98.86, 102.08, "AWAY"), g(15, 7, null, 132.78, 0.0, "UNDECIDED"),
                g(15, 13, 12, 93.88, 131.56, "AWAY"), g(15, 17, 16, 105.54, 91.94, "HOME"),
                g(16, 18, 1, 0.0, 0.0, "UNDECIDED"), g(16, 7, 11, 0.0, 0.0, "UNDECIDED"),
                g(16, 15, 14, 0.0, 0.0, "UNDECIDED"), g(16, 12, 17, 0.0, 0.0, "UNDECIDED"),
                g(16, 13, 16, 0.0, 0.0, "UNDECIDED"),
              ).joinToString()}]}"""
        )
        val league = EspnParser.parseLeague(raw)
        val bracketPairs = league.matchups.filter { it.inWinnersBracket }.map { it.week to setOfNotNull(it.homeId, it.awayId) }
        assertEquals(
            listOf(15 to setOf(18), 15 to setOf(14, 1), 15 to setOf(15, 11), 15 to setOf(7), 16 to setOf(18, 1), 16 to setOf(7, 11)),
            bracketPairs,
        )
        assertEquals("CONSOLATION", league.matchups.first { it.week == 16 && it.homeId == 15 }.tier)

        val b = Brackets.build(league, Brackets.seeds(league, emptyList()))!!
        val r1 = b.rounds[0]
        assertEquals(listOf(18, 14, 7, 15), r1.map { it.top.teamId }) // 1 bye, 4 v 5, 2 bye, 3 v 6
        assertEquals(122.2, r1[0].top.points!!, 1e-9) // the bye team's score
        assertTrue(r1[1].bottom.won && r1[1].bottom.teamId == 1) // 5 seed beat the 4
        val semis = b.rounds[1]
        assertEquals(listOf(18, 1), listOf(semis[0].top.teamId, semis[0].bottom.teamId))
        assertEquals(listOf(7, 11), listOf(semis[1].top.teamId, semis[1].bottom.teamId))
        val final = b.rounds[2].single()
        assertNull(final.top.teamId) // decided by the semis, still to be played
    }

    @Test
    fun seedsFallBackToStandings() {
        val noSeeds = teams.mapValues { (_, t) -> t.copy(playoffSeed = null) }
        val league = League(1, 2026, "L", noSeeds, emptyList(), 10, 14, mapOf(0 to 1), playoffTeamCount = 4)
        assertEquals(mapOf(13 to 1, 11 to 2, 18 to 3, 12 to 4), Brackets.seeds(league, listOf(13, 11, 18, 12, 14)))
        val b = Brackets.build(league, Brackets.seeds(league, listOf(13, 11, 18, 12, 14)))!!
        assertEquals(listOf("Semifinals", "Championship"), b.roundNames)
        assertEquals(listOf(13, 12), listOf(b.rounds[0][0].top.teamId, b.rounds[0][0].bottom.teamId)) // 1 v 4
    }
}
