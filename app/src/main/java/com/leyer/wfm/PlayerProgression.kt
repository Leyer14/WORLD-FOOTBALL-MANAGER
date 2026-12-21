package com.leyer.wfm

import kotlin.random.Random

data class PlayerProgressReport(
    val players: List<CareerPlayer>,
    val events: List<String>
)

object PlayerProgression {
    fun afterMatch(
        players: List<CareerPlayer>,
        week: Int,
        trainer: Trainer,
        redCard: Boolean = false,
        selectedIds: Set<String> = emptySet(),
        highIntensity: Boolean = false,
        injuredIds: Set<String> = emptySet(),
        redCardPlayerId: String? = null,
        substituteIds: Set<String> = emptySet()
    ): PlayerProgressReport {
        val active = (if (selectedIds.isEmpty()) players else players.filter { it.id in selectedIds })
            .filter { it.injuryWeeks == 0 && it.suspensionWeeks == 0 }.take(11)
        val activeIds = active.map { it.id }.toSet() + substituteIds
        val redCardId = redCardPlayerId ?: if (redCard && active.isNotEmpty()) {
            active[Random(week.toLong() * 31337L).nextInt(active.size)].id
        } else null
        val events = mutableListOf<String>()
        val updated = players.map { player ->
            if (player.suspensionWeeks > 0) {
                val remaining = (player.suspensionWeeks - 1).coerceAtLeast(0)
                player.copy(suspensionWeeks = remaining, fitness = (player.fitness + 10).coerceAtMost(100))
                    .also { if (remaining == 0) events += "${player.name} отбыл дисквалификацию" }
            } else if (player.id == redCardId) {
                events += "Дисквалификация: ${player.name} пропустит 2 матча после удаления."
                player.copy(suspensionWeeks = 2, fitness = (player.fitness - 5).coerceAtLeast(45))
            } else if (player.injuryWeeks > 0) {
                val remaining = (player.injuryWeeks - 1).coerceAtLeast(0)
                player.copy(
                    injuryWeeks = remaining,
                    fitness = (player.fitness + 12).coerceAtMost(100)
                ).also {
                    if (remaining == 0) events += "${player.name} вернулся после травмы"
                }
            } else {
                val isActive = player.id in activeIds
                val isSubstitute = player.id in substituteIds
                val fatigueCost = if (highIntensity) 11 else 7
                val actualFatigue = if (isSubstitute) 3 else fatigueCost
                val fitness = if (isActive) (player.fitness - actualFatigue).coerceAtLeast(40)
                    else (player.fitness + 5).coerceAtMost(100)
                val random = Random(player.id.hashCode().toLong() xor week.toLong() * 65537L)
                val injuryChance = (if (fitness < 60) 8 else 3) + if (highIntensity && isActive) 2 else 0
                val injury = player.id in injuredIds || (isActive && random.nextInt(100) < injuryChance)
                val developmentInterval = if (trainer.specialty == "Развитие молодёжи") 7 else 10
                val development = player.age <= 22 && week % developmentInterval == 0
                val newRating = (player.rating + if (development) 1 else 0).coerceAtMost(95)
                if (injury) {
                    val weeks = if (player.id in injuredIds) random.nextInt(2, 7) else random.nextInt(1, 5)
                    events += "Травма: ${player.name} пропустит ${weeks} тур."
                    player.copy(fitness = fitness, injuryWeeks = weeks, rating = newRating,
                        experience = player.experience + if (isActive) 1 else 0)
                } else {
                    if (development && newRating > player.rating) events += "${player.name} улучшил рейтинг до $newRating"
                    player.copy(
                        fitness = fitness,
                        rating = newRating,
                        experience = player.experience + if (isActive) 1 else 0
                    )
                }
            }
        }
        return PlayerProgressReport(updated, events)
    }

    fun endSeason(players: List<CareerPlayer>): PlayerProgressReport {
        val events = mutableListOf<String>()
        val updated = players.map { player ->
            val remaining = (player.contractYears - 1).coerceAtLeast(0)
            if (player.contractYears == 1) events += "Контракт ${player.name} завершился — требуется новое соглашение."
            else if (player.contractYears == 2) events += "У ${player.name} остался 1 год контракта."
            player.copy(
                age = player.age + 1,
                contractYears = remaining,
                fitness = 100,
                injuryWeeks = 0,
                suspensionWeeks = 0
            )
        }
        return PlayerProgressReport(updated, events)
    }
}
