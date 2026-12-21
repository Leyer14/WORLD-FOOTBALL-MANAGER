package com.leyer.wfm

import kotlin.random.Random

data class MatchEvent(val minute: Int, val description: String)
data class MatchReport(
    val homeGoals: Int,
    val awayGoals: Int,
    val opponent: String,
    val possession: Int,
    val shots: Int,
    val opponentShots: Int,
    val events: List<MatchEvent>
)

object CareerEngine {


    fun play(
        club: Club, formation: String, trainer: Trainer, morale: Int, week: Int,
        squad: List<CareerPlayer> = emptyList(), season: Int = 1, startingIds: Set<String> = emptySet(),
        mentality: String = "Сбалансированная", pressing: String = "Средний", tempo: String = "Стандартный",
        positionAssignments: Map<String, String> = emptyMap()
    ): MatchReport {
        val seed = (club.name.hashCode().toLong() shl 32) xor week.toLong() * 7919L xor season.toLong() * 104729L
        val random = Random(seed)
        val opponent = LeagueEngine.opponentFor(club, week)
        val opponentStrength = (club.rating + random.nextInt(-9, 10)).coerceIn(55, 96)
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
        val homeGoals = (random.nextInt(0, 3) + if (diff > 8) 1 else 0).coerceAtMost(5)
        val awayGoals = (random.nextInt(0, 3) + if (diff < -8) 1 else 0).coerceAtMost(5)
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
        val goalMinutes = (1..(homeGoals + awayGoals)).map { random.nextInt(4, 89) }.sorted()
        var homeScored = 0
        var awayScored = 0
        goalMinutes.forEachIndexed { index, minute ->
            val home = if (homeScored == homeGoals) false else if (awayScored == awayGoals) true else random.nextBoolean()
            if (home) { homeScored++; events += MatchEvent(minute, "⚽ Гол $homeScored — ${club.name}") }
            else { awayScored++; events += MatchEvent(minute, "⚽ Гол $awayScored — $opponent") }
        }
        if (pressing == "Высокий" && random.nextInt(100) < 20) events += MatchEvent(random.nextInt(12, 78), "⚡ Высокий прессинг вынудил соперника ошибиться")
        if (tempo == "Высокий" && random.nextInt(100) < 18) events += MatchEvent(random.nextInt(20, 82), "💨 Быстрая атака")
        if (random.nextInt(100) < 24) events += MatchEvent(random.nextInt(15, 86), "🟨 Жёлтая карточка")
        if (random.nextInt(100) < 7) events += MatchEvent(random.nextInt(20, 84), "🔴 Удаление")
        events += MatchEvent(90, "Матч завершён • Владение $possession% • Удары $shots:$awayShots")
        return MatchReport(homeGoals, awayGoals, opponent, possession, shots, awayShots, events.sortedBy { it.minute })
    }
}
