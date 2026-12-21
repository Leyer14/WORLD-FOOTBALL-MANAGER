package com.leyer.wfm

import kotlin.math.ceil
import kotlin.math.log2
import kotlin.math.pow

data class CalendarMatchday(
    val round: Int,
    val fixtures: List<LeagueFixture>,
    val cupEvents: List<String>
)

object SeasonCalendarEngine {
    fun scheduledCupRound(cup: CupState, seasonRounds: Int): Int {
        val totalRounds = seasonRounds.coerceAtLeast(1)
        val originalEntrants = (cup.teams.size.toDouble() *
            2.0.pow((cup.round - 1).coerceIn(0, 20))).coerceAtLeast(2.0)
        val cupRounds = ceil(log2(originalEntrants)).toInt().coerceAtLeast(1)
        return ceil(cup.round.toDouble() * totalRounds / cupRounds).toInt().coerceIn(1, totalRounds)
    }

    fun cupRoundDue(cup: CupState, leagueRound: Int, seasonRounds: Int): Boolean {
        if (cup.champion.isNotBlank() || cup.teams.size < 2 || leagueRound !in 1..seasonRounds) return false
        return leagueRound >= scheduledCupRound(cup, seasonRounds)
    }

    fun matchday(club: Club, round: Int, seasonRounds: Int, cups: List<CupState>): CalendarMatchday {
        val teams = ClubDatabase.clubs.filter { it.league == club.league }.map { it.name }
        val fixtures = LeagueEngine.fixturesForRound(teams, round)
        val cupEvents = cups.filter { it.champion.isBlank() && it.teams.size > 1 }.mapNotNull { cup ->
            if (round == scheduledCupRound(cup, seasonRounds)) {
                "${cup.name}: ${cup.teams.size} команд • следующий раунд"
            } else null
        }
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
