package com.leyer.wfm

import kotlin.math.ceil
import kotlin.math.ln

data class CalendarMatchday(
    val round: Int,
    val fixtures: List<LeagueFixture>,
    val cupEvents: List<String>
)

object SeasonCalendarEngine {
    private fun totalCupRounds(teamCount: Int): Int {
        if (teamCount < 2) return 0
        return ceil(ln(teamCount.toDouble()) / ln(2.0)).toInt().coerceAtLeast(1)
    }

    private fun scheduledCupRound(cup: CupState, seasonRounds: Int): Int {
        val remainingRounds = totalCupRounds(cup.teams.size)
        if (remainingRounds == 0) return Int.MAX_VALUE
        val completedRounds = (cup.round - 1).coerceAtLeast(0)
        val totalRounds = completedRounds + remainingRounds
        return ceil((completedRounds + 1).toDouble() * seasonRounds.coerceAtLeast(totalRounds) / totalRounds)
            .toInt().coerceIn(1, seasonRounds.coerceAtLeast(1))
    }

    fun cupRoundDue(cup: CupState, leagueRound: Int, seasonRounds: Int): Boolean {
        if (cup.champion.isNotBlank() || cup.teams.size < 2 || leagueRound !in 1..seasonRounds) return false
        return leagueRound >= scheduledCupRound(cup, seasonRounds)
    }

    fun matchday(club: Club, round: Int, seasonRounds: Int, cups: List<CupState>): CalendarMatchday {
        val teams = ClubDatabase.clubs.filter { it.league == club.league }.map { it.name }
        val fixtures = LeagueEngine.fixturesForRound(teams, round)
        val cupEvents = cups.filter { it.champion.isBlank() && it.teams.size > 1 }
            .filter { round >= scheduledCupRound(it, seasonRounds) }
            .map { "${it.name}: ${it.teams.size} команд • следующий раунд" }
        return CalendarMatchday(round, fixtures, cupEvents)
    }

    fun nextCupRoundLabel(cup: CupState): String {
        if (cup.champion.isNotBlank()) return "Турнир завершён"
        return when (cup.teams.size) {
            in 33..64 -> "1/32 финала"
            in 17..32 -> "1/16 финала"
            in 9..16 -> "1/8 финала"
            in 5..8 -> "1/4 финала"
            in 3..4 -> "1/2 финала"
            2 -> "Финал"
            else -> "Ожидание"
        }
    }
}
