package com.leyer.wfm

import kotlin.random.Random
import kotlin.math.exp

data class CupState(
    val id: String,
    val name: String,
    val teams: List<String>,
    val round: Int = 1,
    val champion: String = "",
    val history: List<String> = emptyList()
)

object TournamentEngine {
    private val europeanCountries = setOf(
        "Англия", "Испания", "Италия", "Германия", "Франция", "Нидерланды", "Россия", "Украина",
        "Португалия", "Бельгия", "Турция", "Дания", "Шотландия", "Австрия", "Швейцария", "Греция",
        "Польша", "Чехия", "Румыния", "Сербия", "Хорватия", "Норвегия", "Швеция", "Финляндия",
        "Ирландия", "Уэльс", "Северная Ирландия", "Венгрия", "Словакия", "Словения", "Болгария",
        "Кипр", "Исландия", "Армения", "Азербайджан", "Грузия", "Казахстан", "Албания",
        "Босния и Герцеговина", "Черногория", "Люксембург", "Мальта", "Литва", "Латвия",
        "Эстония", "Беларусь", "Молдова", "Косово", "Израиль"
    )

    fun initialFor(club: Club): List<CupState> {
        val all = ClubDatabase.clubs
        // Domestic cups draw from every division in the country, not just the user's league.
        val domestic = all.filter { it.country == club.country }.map { it.name }
        val cups = mutableListOf(
            CupState("domestic", domesticCupName(club.country), selectTeams(domestic, club.name, "${club.name}_domestic", 64))
        )
        if (club.country in europeanCountries) {
            val european = all.filter { it.country in europeanCountries }.map { it.name }
            cups += CupState("continental", "Лига чемпионов", selectTeams(european, club.name, "ucl_${club.name}", 64))
        } else if (club.country == "Бразилия") {
            val southAmerican = all.filter { it.country in setOf("Бразилия", "Аргентина", "Уругвай", "Чили", "Колумбия", "Парагвай", "Перу", "Эквадор", "Боливия") }.map { it.name }
            cups += CupState("continental", "Кубок Либертадорес", selectTeams(southAmerican, club.name, "libertadores_${club.name}", 64))
        } else {
            cups += CupState("continental", "Межконтинентальный кубок", selectTeams(all.map { it.name }, club.name, "intercontinental_${club.name}", 64))
        }
        return cups
    }

    private fun selectTeams(source: List<String>, userClub: String, seedText: String, limit: Int): List<String> {
        val clubByName = ClubDatabase.clubs.associateBy { it.name }
        val ranked = source.distinct().filter { it != userClub }.sortedByDescending { name ->
            val team = clubByName[name]
            (team?.rating ?: 50) * 2 + (team?.reputation ?: 0) / 10
        }
        val selected = (listOf(userClub) + ranked.take((limit - 1).coerceAtLeast(0))).distinct()
        return selected.shuffled(Random(seedText.hashCode()))
    }

    private fun sampleGoals(expected: Double, random: Random): Int {
        val threshold = exp(-expected.coerceIn(0.2, 3.2))
        var product = 1.0
        var count = 0
        do {
            count++
            product *= random.nextDouble().coerceAtLeast(0.000001)
        } while (product > threshold && count < 8)
        return (count - 1).coerceIn(0, 7)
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
        cup.teams.chunked(2).forEach { pair ->
            if (pair.size == 1) {
                winners += pair[0]
                results += "${pair[0]} проходит дальше без матча (свободный жребий)"
            } else if (pair.size == 2) {
                val home = ClubDatabase.clubs.firstOrNull { it.name == pair[0] }
                val away = ClubDatabase.clubs.firstOrNull { it.name == pair[1] }
                val gap = ((home?.rating ?: 60) - (away?.rating ?: 60)).coerceIn(-35, 35)
                val homeGoals = sampleGoals((1.35 + gap * 0.018).coerceIn(0.5, 2.4), random)
                val awayGoals = sampleGoals((1.05 - gap * 0.018).coerceIn(0.4, 2.1), random)
                val winner = if (homeGoals == awayGoals) {
                    val homeEdge = (home?.reputation ?: 50) + (home?.rating ?: 60)
                    val awayEdge = (away?.reputation ?: 50) + (away?.rating ?: 60)
                    val homeChance = (50 + (homeEdge - awayEdge) / 4).coerceIn(20, 80)
                    if (random.nextInt(100) < homeChance) pair[0] else pair[1]
                } else if (homeGoals > awayGoals) pair[0] else pair[1]
                winners += winner
                results += "${pair[0]} $homeGoals:$awayGoals ${pair[1]} • победитель: $winner"
            }
        }
        val champion = winners.singleOrNull().orEmpty()
        val roundName = when (cup.teams.size) {
            in 33..64 -> "1/32 финала"
            in 17..32 -> "1/16 финала"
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
