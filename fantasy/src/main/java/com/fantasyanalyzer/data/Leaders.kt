package com.fantasyanalyzer.data

/** One player's season so far, for the stat leaders table. */
data class Leader(
    val player: Player,
    /** Fantasy points this season under the league's scoring. */
    val points: Double,
    /** Games played, when ESPN reports it. */
    val games: Int?,
    /** Season totals, ESPN stat id -> value (e.g. 42 -> receiving yards). */
    val stats: Map<Int, Double>,
    /** The league team that has him, or null for a free agent. */
    val fantasyTeamId: Int?,
    /** The same, summed over his last few games (see [Leader.RECENT_WEEKS]); null when he hasn't played. */
    val recent: Recent? = null,
    /** The same for the current week (in progress or done); null before he's played. */
    val thisWeek: Recent? = null,
) {
    data class Recent(val points: Double, val games: Int, val stats: Map<Int, Double>)

    val average: Double? get() = games?.takeIf { it > 0 }?.let { points / it }

    /** This leader as of the last few weeks only, for the "Last 3" view; null if he didn't play then. */
    fun recentOnly(): Leader? = recent?.let { r -> copy(points = r.points, games = r.games, stats = r.stats) }

    /** This leader as of the current week only; null if he hasn't played this week. */
    fun thisWeekOnly(): Leader? = thisWeek?.let { r -> copy(points = r.points, games = r.games, stats = r.stats) }

    companion object {
        /** Positions with a leaders table, and the lineup slot ESPN filters each by. */
        val POSITION_SLOTS = linkedMapOf("QB" to 0, "RB" to 2, "WR" to 4, "TE" to 6, "K" to 17, "D/ST" to 16)

        /** ESPN's games-played stat. */
        const val GAMES_PLAYED = 210

        /** How many of his latest games the "recent" view covers. */
        const val RECENT_WEEKS = 3
    }
}

/** The stat leaders as loaded so far: position -> leaders, best first. */
data class LeadersState(
    val byPosition: Map<String, List<Leader>> = emptyMap(),
    val loading: Boolean = false,
    val error: String? = null,
)
