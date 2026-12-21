package com.leyer.wfm

import kotlin.random.Random

data class CupState(
    val id: String,
    val name: String,
    val teams: List<String>,
    val round: Int = 1,
    val champion: String = "",
    val history: List<String> = emptyList()
)

object TournamentEngine {
    private val europeanCountries = setOf("Англия", "Испания", "Италия", "Германия", "Франция", "Нидерланды", "Россия", "Украина")

    fun initialFor(club: Club): List<CupState> {
        val all = ClubDatabase.clubs
        val domestic = all.filter { it.league == club.league }.map { it.name }
        val domesticTeams = selectTeams(domestic, club.name, "${club.name}_domestic")
        val cups = mutableListOf(
            CupState("domestic", domesticCupName(club.country), domesticTeams)
        )
        if (club.country in europeanCountries) {
            val european = all.filter { it.country in europeanCountries }.map { it.name }
            cups += CupState("continental", "Лига чемпионов", selectTeams(european, club.name, "ucl_${club.name}"))
        } else if (club.country == "Бразилия") {
            val brazil = all.filter { it.country == "Бразилия" }.map { it.name }
            cups += CupState("continental", "Кубок Либертадорес", selectTeams(brazil, club.name, "libertadores"))
        } else {
            cups += CupState("continental", "Межконтинентальный кубок", selectTeams(all.map { it.name }, club.name, "intercontinental"))
        }
        return cups
    }

    private fun selectTeams(source: List<String>, userClub: String, seedText: String): List<String> {
        val pool = source.distinct().filter { it != userClub }.shuffled(Random(seedText.hashCode()))
        val selected = (listOf(userClub) + pool.take(15)).distinct()
        return selected.take(16)
    }

    private fun domesticCupName(country: String): String = when (country) {
        "Англия" -> "Кубок Англии"
        "Испания" -> "Кубок Испании"
        "Италия" -> "Кубок Италии"
        "Германия" -> "Кубок Германии"
        "Франция" -> "Кубок Франции"
        "Нидерланды" -> "Кубок Нидерландов"
        "Бразилия" -> "Кубок Бразилии"
        "США" -> "Кубок США"
        "Россия" -> "Кубок России"
        "Украина" -> "Кубок Украины"
        else -> "Национальный кубок"
    }

    fun playRound(cup: CupState, season: Int): CupState {
        if (cup.champion.isNotBlank() || cup.teams.size < 2) return cup
        val random = Random(cup.id.hashCode().toLong() xor season.toLong() * 65537L xor cup.round.toLong() * 104729L)
        val winners = mutableListOf<String>()
        val results = mutableListOf<String>()
        cup.teams.chunked(2).forEachIndexed { index, pair ->
            if (pair.size == 2) {
                val homeGoals = random.nextInt(0, 4)
                val awayGoals = random.nextInt(0, 4)
                val winner = if (homeGoals == awayGoals) pair[random.nextInt(2)]
                    else if (homeGoals > awayGoals) pair[0] else pair[1]
                winners += winner
                results += "${pair[0]} $homeGoals:$awayGoals ${pair[1]} • победитель: $winner"
            }
        }
        val champion = winners.singleOrNull().orEmpty()
        val roundName = when (cup.teams.size) {
            in 9..16 -> "1/8 финала"
            in 5..8 -> "1/4 финала"
            in 3..4 -> "1/2 финала"
            else -> "Финал"
        }
        val history = cup.history + ("${roundName}: " + results.joinToString(" | "))
        return cup.copy(
            teams = winners,
            round = cup.round + 1,
            champion = champion,
            history = history
        )
    }

    fun serialize(cups: List<CupState>): String = cups.joinToString(";") { cup ->
        listOf(cup.id, cup.name, cup.round.toString(), cup.champion, cup.teams.joinToString("^"), cup.history.joinToString("^"))
            .joinToString("~")
    }

    fun deserialize(value: String?): List<CupState> {
        if (value.isNullOrBlank()) return emptyList()
        return value.split(";").mapNotNull { item ->
            val p = item.split("~")
            if (p.size != 6) null else CupState(
                id = p[0],
                name = p[1],
                round = p[2].toIntOrNull() ?: 1,
                champion = p[3],
                teams = p[4].split("^").filter { it.isNotBlank() },
                history = p[5].split("^").filter { it.isNotBlank() }
            )
        }
    }
}
