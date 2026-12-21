package com.leyer.wfm

import kotlin.random.Random

data class MatchEvent(val minute: Int, val description: String, val playerId: String? = null, val kind: String? = null)
data class MatchPlayerStat(
    val playerId: String,
    val name: String,
    val position: String,
    val rating: Double,
    val goals: Int = 0,
    val assists: Int = 0,
    val shots: Int = 0,
    val keyPasses: Int = 0
)
data class MatchReport(
    val homeGoals: Int,
    val awayGoals: Int,
    val opponent: String,
    val possession: Int,
    val shots: Int,
    val opponentShots: Int,
    val events: List<MatchEvent>,
    val playerStats: List<MatchPlayerStat> = emptyList(),
    val homeCorners: Int = 0,
    val awayCorners: Int = 0,
    val homeFouls: Int = 0,
    val awayFouls: Int = 0,
    val homeYellowCards: Int = 0,
    val awayYellowCards: Int = 0,
    val homeRedCards: Int = 0,
    val awayRedCards: Int = 0,
    val homeSaves: Int = 0,
    val awaySaves: Int = 0,
    val homeXg: Double = 0.0,
    val awayXg: Double = 0.0
)

object CareerEngine {

    private fun sampleGoals(expected: Double, random: Random): Int {
        val threshold = kotlin.math.exp(-expected.coerceIn(0.15, 3.4))
        var product = 1.0
        var count = 0
        do {
            count++
            product *= random.nextDouble().coerceAtLeast(0.000001)
        } while (product > threshold && count < 9)
        return (count - 1).coerceIn(0, 7)
    }

    fun play(
        club: Club, formation: String, trainer: Trainer, morale: Int, week: Int,
        squad: List<CareerPlayer> = emptyList(), season: Int = 1, startingIds: Set<String> = emptySet(),
        mentality: String = "Сбалансированная", pressing: String = "Средний", tempo: String = "Стандартный",
        positionAssignments: Map<String, String> = emptyMap()
    ): MatchReport {
        val seed = (club.name.hashCode().toLong() shl 32) xor week.toLong() * 7919L xor season.toLong() * 104729L
        val random = Random(seed)
        val fixture = LeagueEngine.fixtureFor(club, week)
        val opponent = fixture?.let { if (it.home == club.name) it.away else it.home }
            ?: LeagueEngine.opponentFor(club, week)
        val opponentClub = ClubDatabase.clubs.firstOrNull { it.name == opponent }
        val opponentBaseStrength = opponentClub?.rating ?: club.rating
        val userHomeAdvantage = if (fixture?.home == club.name) 3 else -2
        val opponentStrength = (opponentBaseStrength + random.nextInt(-6, 7) - userHomeAdvantage)
            .coerceIn(45, 100)
        val tacticalBonus = when (formation) {
            "4-3-3" -> 2
            "4-2-3-1" -> 3
            "3-5-2" -> 1
            "5-3-2" -> -1
            else -> 0
        }
        val coachBonus = when (trainer.specialty) {
            "Тактика" -> 2
            "Мотивация" -> if (morale >= 70) 2 else 0
            "Физическая подготовка" -> 1
            else -> 0
        }
        val reputationBonus = ((trainer.reputation - 50) / 20).coerceIn(-2, 2)
        val styleBonus = when (trainer.style) {
            "Контроль мяча" -> if (formation == "4-3-3" || formation == "4-2-3-1") 1 else 0
            "Высокий прессинг" -> if (formation == "4-3-3" || formation == "3-5-2") 1 else 0
            "Контратаки" -> if (formation == "5-3-2" || formation == "4-2-3-1") 1 else 0
            "Оборонительный футбол" -> if (formation == "5-3-2") 2 else 0
            "Прямой футбол" -> if (formation == "3-5-2") 1 else 0
            else -> 0
        }
        val mentalityBonus = when (mentality) { "Атакующий" -> 2; "Оборонительный" -> -1; else -> 0 }
        val pressingBonus = when (pressing) { "Высокий" -> 2; "Низкий" -> -1; else -> 0 }
        val tempoBonus = when (tempo) { "Высокий" -> 1; "Медленный" -> -1; else -> 0 }
        val strength = (club.rating + tacticalBonus + coachBonus + reputationBonus + styleBonus +
            mentalityBonus + pressingBonus + tempoBonus + (morale - 70) / 10).coerceIn(45, 100)
        val available = (if (startingIds.isEmpty()) squad else squad.filter { it.id in startingIds })
            .filter { it.injuryWeeks == 0 && it.suspensionWeeks == 0 }.take(11)
        val averageRating = available.takeIf { it.isNotEmpty() }?.map { it.rating }?.average()?.toInt() ?: club.rating
        val averageFitness = available.takeIf { it.isNotEmpty() }?.map { it.fitness }?.average()?.toInt() ?: 85
        val squadBonus = ((averageRating - club.rating) / 4) + ((averageFitness - 80) / 10) -
            ((11 - available.size).coerceAtLeast(0) * 2)
        val positionBonus = if (positionAssignments.isEmpty()) 0 else FormationEngine.positionalFit(squad, positionAssignments, formation)
        val strengthWithSquad = (strength + squadBonus + positionBonus).coerceIn(45, 100)
        val diff = strengthWithSquad - opponentStrength
        val attackingStyle = when (mentality) { "Атакующий" -> 0.24; "Оборонительный" -> -0.22; else -> 0.0 }
        val tempoRisk = when (tempo) { "Высокий" -> 0.16; "Медленный" -> -0.10; else -> 0.0 }
        val pressRisk = when (pressing) { "Высокий" -> 0.10; "Низкий" -> -0.08; else -> 0.0 }
        val homeExpectedGoals = (1.38 + diff * 0.032 + attackingStyle + tempoRisk + pressRisk).coerceIn(0.25, 3.25)
        val awayExpectedGoals = (1.18 - diff * 0.029 - attackingStyle * 0.35 - tempoRisk * 0.25).coerceIn(0.20, 2.85)
        val homeGoals = sampleGoals(homeExpectedGoals, random)
        val awayGoals = sampleGoals(awayExpectedGoals, random)
        val possessionBase = when (mentality) { "Оборонительный" -> -4; "Атакующий" -> 3; else -> 0 } +
            when (tempo) { "Медленный" -> 3; "Высокий" -> -2; else -> 0 }
        val possession = (50 + diff + possessionBase + random.nextInt(-12, 13)).coerceIn(25, 75)
        val pressingRisk = if (pressing == "Высокий") 2 else if (pressing == "Низкий") -1 else 0
        val shots = (7 + diff / 4 +
            (if (mentality == "Атакующий") 2 else 0) +
            (if (tempo == "Высокий") 2 else 0) + random.nextInt(0, 8)).coerceIn(2, 26)
        val awayShots = (7 - diff / 4 + pressingRisk +
            (if (mentality == "Оборонительный") -1 else 0) + random.nextInt(0, 8)).coerceIn(2, 26)
        val events = mutableListOf<MatchEvent>()
        events += MatchEvent(1, "Свисток к началу матча")
        val starters = available
        val statGoals = mutableMapOf<String, Int>()
        val statAssists = mutableMapOf<String, Int>()
        val statShots = mutableMapOf<String, Int>()
        val statKeyPasses = mutableMapOf<String, Int>()
        val ratings = starters.associate { player ->
            player.id to (6.0 + (player.fitness - 80) / 100.0 + random.nextDouble(-0.25, 0.36))
        }.toMutableMap()
        fun chooseScorer(): CareerPlayer? {
            if (starters.isEmpty()) return null
            val attacking = starters.filter { it.position in setOf("НП", "АП", "ЛВ", "ПВ") }
            val midfield = starters.filter { it.position in setOf("ЦП", "ОП") }
            val pool = attacking.ifEmpty { midfield.ifEmpty { starters } }
            return pool[random.nextInt(pool.size)]
        }
        fun recordGoal(minute: Int, sideHome: Boolean, ordinal: Int) {
            if (!sideHome) {
                events += MatchEvent(minute, "⚽ Гол $ordinal — $opponent")
                return
            }
            val scorer = chooseScorer()
            if (scorer == null) {
                events += MatchEvent(minute, "⚽ Гол $ordinal — ${club.name}")
                return
            }
            statGoals[scorer.id] = (statGoals[scorer.id] ?: 0) + 1
            ratings[scorer.id] = (ratings[scorer.id] ?: 6.0) + 1.0
            val assistPool = starters.filter { it.id != scorer.id && it.position in setOf("АП", "ЦП", "ЛВ", "ПВ", "НП") }
            val assister = if (assistPool.isNotEmpty() && random.nextInt(100) < 72) assistPool[random.nextInt(assistPool.size)] else null
            if (assister != null) {
                statAssists[assister.id] = (statAssists[assister.id] ?: 0) + 1
                statKeyPasses[assister.id] = (statKeyPasses[assister.id] ?: 0) + 1
                ratings[assister.id] = (ratings[assister.id] ?: 6.0) + 0.45
            }
            events += MatchEvent(minute, "⚽ Гол $ordinal — ${scorer.name}${assister?.let { " (пас: ${it.name})" } ?: ""}")
        }
        starters.forEach { player ->
            val baseShots = if (player.position in setOf("НП", "ЛВ", "ПВ", "АП")) 1 else 0
            if (baseShots > 0) {
                statShots[player.id] = baseShots + if (random.nextInt(100) < 28) 1 else 0
                statKeyPasses[player.id] = random.nextInt(0, 2)
            }
        }
        val goalMinutes = (1..(homeGoals + awayGoals)).map { random.nextInt(4, 89) }.sorted()
        var homeScored = 0
        var awayScored = 0
        goalMinutes.forEach { minute ->
            val home = if (homeScored == homeGoals) false else if (awayScored == awayGoals) true else random.nextBoolean()
            if (home) { homeScored++; recordGoal(minute, true, homeScored) }
            else { awayScored++; recordGoal(minute, false, awayScored) }
        }
        if (pressing == "Высокий" && random.nextInt(100) < 20) events += MatchEvent(random.nextInt(12, 78), "⚡ Высокий прессинг вынудил соперника ошибиться")
        if (tempo == "Высокий" && random.nextInt(100) < 18) events += MatchEvent(random.nextInt(20, 82), "💨 Быстрая атака")

        val homeCorners = random.nextInt(2, 12)
        val awayCorners = random.nextInt(1, 10)
        val homeFouls = random.nextInt(7, 19)
        val awayFouls = random.nextInt(7, 19)
        val homeYellowCards = random.nextInt(0, 4)
        val awayYellowCards = random.nextInt(0, 4)
        val homeRedCards = if (starters.isNotEmpty() && random.nextInt(100) < 6) 1 else 0
        val awayRedCards = if (random.nextInt(100) < 4) 1 else 0
        repeat(homeYellowCards) {
            val player = starters.randomOrNull()
            if (player != null) events += MatchEvent(random.nextInt(8, 88), "🟨 Жёлтая карточка: ${player.name}")
        }
        repeat(awayYellowCards) { events += MatchEvent(random.nextInt(8, 88), "🟨 Жёлтая карточка у соперника") }
        if (homeRedCards > 0) {
            val player = starters.randomOrNull()
            if (player != null) events += MatchEvent(random.nextInt(20, 84), "🔴 Удаление: ${player.name}", player.id, "red_card")
        }
        if (awayRedCards > 0) events += MatchEvent(random.nextInt(20, 84), "🟥 Удаление у соперника")
        if (starters.isNotEmpty() && random.nextInt(100) < 9) {
            val injured = starters[random.nextInt(starters.size)]
            events += MatchEvent(random.nextInt(18, 82), "🚑 Травма: ${injured.name} покинул поле", injured.id, "injury")
        }
        val bench = squad.filter { player -> player.id !in starters.map { it.id }.toSet() && player.injuryWeeks == 0 && player.suspensionWeeks == 0 }
        val substitutions = minOf(random.nextInt(1, 4), bench.size, starters.size)
        repeat(substitutions) { index ->
            val incoming = bench[index]
            events += MatchEvent(random.nextInt(55, 88),
                "🔄 Замена: ${incoming.name} вместо ${starters[index].name}", incoming.id, "substitution_in")
        }
        if (random.nextInt(100) < 13) events += MatchEvent(random.nextInt(24, 86), "🚩 Опасный стандарт у ворот ${club.name}")
        if (random.nextInt(100) < 10) events += MatchEvent(random.nextInt(18, 84), "Положение вне игры у ${opponent}")
        events += MatchEvent(45, "Перерыв • Тренер может скорректировать план на следующий матч")
        events += MatchEvent(46, "Начало второго тайма")
        val homeSaves = (awayShots - awayGoals).coerceAtLeast(0)
        val awaySaves = (shots - homeGoals).coerceAtLeast(0)
        val homeXg = (shots * 0.085 + homeGoals * 0.18).coerceAtMost(6.0)
        val awayXg = (awayShots * 0.085 + awayGoals * 0.18).coerceAtMost(6.0)
        events += MatchEvent(90, "Матч завершён • Владение $possession% • Удары $shots:$awayShots • xG ${"%.2f".format(java.util.Locale.US, homeXg)}:${"%.2f".format(java.util.Locale.US, awayXg)}")
        val playerStats = (starters.map { player ->
            val ratingValue = ((ratings[player.id] ?: 6.0) +
                (if (player.position == "ВР" && awayGoals == 0) 0.8 else 0.0) +
                (if (player.position in setOf("ЦЗ", "ЛЗ", "ПЗ") && awayGoals <= 1) 0.35 else 0.0) -
                (if (player.position == "ВР" && awayGoals >= 3) 0.7 else 0.0)).coerceIn(4.0, 10.0)
            MatchPlayerStat(player.id, player.name, player.position,
                kotlin.math.round(ratingValue * 10.0) / 10.0,
                statGoals[player.id] ?: 0, statAssists[player.id] ?: 0,
                statShots[player.id] ?: 0, statKeyPasses[player.id] ?: 0)
        } + bench.take(substitutions).map { player ->
            MatchPlayerStat(player.id, player.name, player.position,
                kotlin.math.round((6.2 + random.nextDouble(-0.2, 0.5)) * 10.0) / 10.0)
        }).sortedByDescending { it.rating }
        return MatchReport(
            homeGoals, awayGoals, opponent, possession, shots, awayShots,
            events.sortedBy { it.minute }, playerStats,
            homeCorners, awayCorners, homeFouls, awayFouls,
            homeYellowCards, awayYellowCards, homeRedCards, awayRedCards,
            homeSaves, awaySaves, homeXg, awayXg
        )
    }
}
