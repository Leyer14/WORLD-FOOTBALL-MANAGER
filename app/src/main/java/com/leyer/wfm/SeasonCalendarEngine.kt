package com.leyer.wfm

data class CalendarMatchday(
    val round: Int,
    val fixtures: List<LeagueFixture>,
    val cupEvents: List<String>
)

object SeasonCalendarEngine {
    fun cupRoundDue(cup: CupState, leagueRound: Int, seasonRounds: Int): Boolean {
        if (cup.champion.isNotBlank() || cup.teams.size < 2 || leagueRound !in 1..seasonRounds) return false
        val firstRound = if (cup.id == "domestic") 4 else 6
        val interval = if (cup.id == "domestic") 5 else 6
        val scheduledRound = firstRound + (cup.round - 1) * interval
        return leagueRound >= scheduledRound || leagueRound == seasonRounds
    }

    fun matchday(club: Club, round: Int, seasonRounds: Int, cups: List<CupState>): CalendarMatchday {
        val teams = ClubDatabase.clubs.filter { it.league == club.league }.map { it.name }
        val fixtures = LeagueEngine.fixturesForRound(teams, round)
        val cupEvents = cups.filter { it.champion.isBlank() && it.teams.size > 1 }.mapNotNull { cup ->
            val first = if (cup.id == "domestic") 4 else 6
            val interval = if (cup.id == "domestic") 5 else 6
            val scheduled = first + (cup.round - 1) * interval
            if (round == scheduled || round == seasonRounds && scheduled > seasonRounds) {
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
