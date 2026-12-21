package com.leyer.wfm

import kotlin.random.Random
import kotlin.math.exp

data class StandingRow(
    val team: String,
    val played: Int = 0,
    val wins: Int = 0,
    val draws: Int = 0,
    val losses: Int = 0,
    val goalsFor: Int = 0,
    val goalsAgainst: Int = 0,
    val points: Int = 0
) {
    val goalDifference: Int get() = goalsFor - goalsAgainst
}

data class LeagueFixture(val home: String, val away: String)

object LeagueEngine {
    fun initial(teams: List<String>): List<StandingRow> =
        teams.distinct().sorted().map { StandingRow(it) }

    fun fixturesForRound(teamsInput: List<String>, round: Int): List<LeagueFixture> {
        val teams = teamsInput.distinct().sorted().toMutableList()
        if (teams.size < 2) return emptyList()
        if (teams.size % 2 != 0) teams.add("BYE")
        val n = teams.size
        val rounds = n - 1
        val normalizedRound = (round - 1).coerceAtLeast(0)
        val r = normalizedRound % rounds
        val secondLeg = normalizedRound >= rounds
        repeat(r) {
            val last = teams.removeAt(teams.lastIndex)
            teams.add(1, last)
        }
        return (0 until n / 2).mapNotNull { i ->
            val a = teams[i]
            val b = teams[n - 1 - i]
            if (a == "BYE" || b == "BYE") null
            else {
                val firstLeg = if ((r + i) % 2 == 0) LeagueFixture(a, b) else LeagueFixture(b, a)
                if (secondLeg) LeagueFixture(firstLeg.away, firstLeg.home) else firstLeg
            }
        }
    }

    fun fixtureFor(club: Club, round: Int): LeagueFixture? {
        val teams = ClubDatabase.clubs.filter { it.league == club.league }.map { it.name }
        return fixturesForRound(teams, round).firstOrNull {
            it.home == club.name || it.away == club.name
        }
    }

    fun opponentFor(club: Club, round: Int): String {
        val fixture = fixtureFor(club, round)
        return fixture?.let { if (it.home == club.name) it.away else it.home }
            ?: ClubDatabase.clubs.firstOrNull { it.league == club.league && it.id != club.id }?.name
            ?: "Соперник лиги"
    }

    private fun sampleGoals(expectedGoals: Double, random: Random): Int {
        // Poisson sampling gives stronger teams a higher scoring expectation without
        // making every background fixture an equally likely 0–3 scoreline.
        val threshold = exp(-expectedGoals.coerceIn(0.2, 3.2))
        var product = 1.0
        var count = 0
        do {
            count++
            product *= random.nextDouble().coerceAtLeast(0.000001)
        } while (product > threshold && count < 8)
        return (count - 1).coerceIn(0, 7)
    }

    fun applyRound(
        current: List<StandingRow>,
        teams: List<String>,
        round: Int,
        userClub: String,
        userGoals: Int,
        opponentGoals: Int,
        season: Int = 1
    ): List<StandingRow> {
        val rows = (if (current.isEmpty()) initial(teams) else current).associateBy { it.team }.toMutableMap()
        fixturesForRound(teams, round).forEach { fixture ->
            val seed = (fixture.home.hashCode().toLong() shl 32) xor
                fixture.away.hashCode().toLong() xor round.toLong() * 104729L xor season.toLong() * 65537L
            val random = Random(seed)
            val userMatch = fixture.home == userClub || fixture.away == userClub
            val homeGoals: Int
            val awayGoals: Int
            if (userMatch) {
                if (fixture.home == userClub) {
                    homeGoals = userGoals
                    awayGoals = opponentGoals
                } else {
                    homeGoals = opponentGoals
                    awayGoals = userGoals
                }
            } else {
                val homeRating = ClubDatabase.clubs.firstOrNull { it.name == fixture.home }?.rating ?: 68
                val awayRating = ClubDatabase.clubs.firstOrNull { it.name == fixture.away }?.rating ?: 68
                val strengthGap = (homeRating - awayRating).coerceIn(-35, 35)
                val homeExpected = (1.42 + strengthGap * 0.018).coerceIn(0.55, 2.25)
                val awayExpected = (1.12 - strengthGap * 0.018).coerceIn(0.45, 2.05)
                homeGoals = sampleGoals(homeExpected, random)
                awayGoals = sampleGoals(awayExpected, random)
            }
            fun update(team: String, scored: Int, conceded: Int) {
                val old = rows[team] ?: StandingRow(team)
                val win = scored > conceded
                val draw = scored == conceded
                rows[team] = old.copy(
                    played = old.played + 1,
                    wins = old.wins + if (win) 1 else 0,
                    draws = old.draws + if (draw) 1 else 0,
                    losses = old.losses + if (!win && !draw) 1 else 0,
                    goalsFor = old.goalsFor + scored,
                    goalsAgainst = old.goalsAgainst + conceded,
                    points = old.points + if (win) 3 else if (draw) 1 else 0
                )
            }
            update(fixture.home, homeGoals, awayGoals)
            update(fixture.away, awayGoals, homeGoals)
        }
        return rows.values.sortedWith(
            compareByDescending<StandingRow> { it.points }
                .thenByDescending { it.goalDifference }
                .thenByDescending { it.goalsFor }
                .thenBy { it.team }
        )
    }

    fun serialize(rows: List<StandingRow>): String = rows.joinToString(";") {
        listOf(it.team, it.played, it.wins, it.draws, it.losses, it.goalsFor, it.goalsAgainst, it.points)
            .joinToString("|")
    }

    fun deserialize(value: String?): List<StandingRow> {
        if (value.isNullOrBlank()) return emptyList()
        return value.split(";").mapNotNull { item ->
            val p = item.split("|")
            if (p.size != 8) null else runCatching {
                StandingRow(p[0], p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4].toInt(),
                    p[5].toInt(), p[6].toInt(), p[7].toInt())
            }.getOrNull()
        }
    }
}
