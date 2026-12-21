package com.leyer.wfm

import kotlin.math.max
import kotlin.random.Random

data class ClubStaffMember(
    val id: String,
    val name: String,
    val role: String,
    val quality: Int,
    val wageK: Int
)

data class BoardObjective(
    val id: String,
    val title: String,
    val progress: Int,
    val target: Int,
    val rewardM: Int
)

data class ClubOperationsState(
    val cashM: Int,
    val boardConfidence: Int,
    val trainingFocus: String,
    val trainingIntensity: String,
    val facilityLevel: Int,
    val weeklyIncomeM: Int,
    val weeklyCostsM: Int,
    val staff: List<ClubStaffMember>,
    val objectives: List<BoardObjective>,
    val news: List<String> = emptyList()
)

object ClubOperationsEngine {
    private val names = listOf(
        "Martin Keller", "Daniel Fischer", "Thomas Berger", "Alex Morgan",
        "Marco Silva", "David Wilson", "Lucas Moreau", "Andreas Weber"
    )
    private val roles = mapOf(
        "Ассистент" to 3..7,
        "Скаут" to 2..6,
        "Тренер" to 3..8,
        "Физиотерапевт" to 2..5,
        "Тренер вратарей" to 2..5
    )

    fun empty() = ClubOperationsState(
        cashM = 0, boardConfidence = 50, trainingFocus = "Баланс",
        trainingIntensity = "Средняя", facilityLevel = 1,
        weeklyIncomeM = 0, weeklyCostsM = 0, staff = emptyList(),
        objectives = emptyList()
    )

    fun initial(club: Club): ClubOperationsState {
        val seed = club.id.hashCode().toLong()
        val random = Random(seed)
        val staff = listOf("Ассистент", "Скаут", "Физиотерапевт").mapIndexed { index, role ->
            val quality = random.nextInt(48, 73)
            ClubStaffMember(
                id = "staff_${club.id}_$index",
                name = names[(index + random.nextInt(names.size)) % names.size],
                role = role,
                quality = quality,
                wageK = (quality * 2).coerceAtLeast(70)
            )
        }
        return ClubOperationsState(
            cashM = (club.budget * 3 + 12).coerceAtLeast(20),
            boardConfidence = (club.reputation + 25).coerceIn(35, 85),
            trainingFocus = "Баланс",
            trainingIntensity = "Средняя",
            facilityLevel = 1,
            weeklyIncomeM = 0,
            weeklyCostsM = 0,
            staff = staff,
            objectives = listOf(
                BoardObjective("points", "Набрать очки в чемпионате", 0, 60, 12),
                BoardObjective("wins", "Одержать победы", 0, 15, 10),
                BoardObjective("youth", "Развить молодых игроков", 0, 5, 8)
            ),
            news = listOf("Совет директоров утвердил бюджет сезона.")
        )
    }

    fun hire(state: ClubOperationsState, role: String): ClubOperationsState {
        if (state.staff.size >= 8 || role !in roles) return state
        val index = state.staff.size
        val quality = roles.getValue(role).let { Random(state.cashM.toLong() * 31 + index).nextInt(it.first, it.last + 1) * 10 }
        val wage = (quality * 2).coerceAtLeast(80)
        val name = names[(index * 3 + state.staff.size) % names.size]
        return state.copy(
            cashM = (state.cashM - 2).coerceAtLeast(0),
            staff = state.staff + ClubStaffMember("staff_${role}_$index", name, role, quality, wage),
            news = (listOf("В штаб принят специалист: $name ($role).") + state.news).take(8)
        )
    }

    fun dismiss(state: ClubOperationsState, staffId: String): ClubOperationsState {
        val member = state.staff.firstOrNull { it.id == staffId } ?: return state
        return state.copy(
            staff = state.staff.filterNot { it.id == staffId },
            boardConfidence = (state.boardConfidence - 1).coerceAtLeast(0),
            news = (listOf("Контракт специалиста ${member.name} расторгнут.") + state.news).take(8)
        )
    }

    fun upgradeFacility(state: ClubOperationsState): ClubOperationsState {
        if (state.facilityLevel >= 5 || state.cashM < 15 * state.facilityLevel) return state
        val cost = 15 * state.facilityLevel
        val next = state.facilityLevel + 1
        return state.copy(
            cashM = state.cashM - cost,
            facilityLevel = next,
            news = (listOf("Инфраструктура клуба улучшена до уровня $next.") + state.news).take(8)
        )
    }

    fun applyTraining(players: List<CareerPlayer>, state: ClubOperationsState, week: Int): List<CareerPlayer> {
        val intensityCost = when (state.trainingIntensity) {
            "Высокая" -> 11
            "Низкая" -> 3
            else -> 6
        }
        val coachingQuality = state.staff.filter { it.role == "Тренер" || it.role == "Ассистент" }
            .map { it.quality }.average().takeIf { !it.isNaN() }?.toInt() ?: 45
        val physioQuality = state.staff.filter { it.role == "Физиотерапевт" }
            .map { it.quality }.average().takeIf { !it.isNaN() }?.toInt() ?: 45
        val trainingInterval = (5 - coachingQuality / 30 - state.facilityLevel / 3).coerceIn(2, 5)
        val recoveryBonus = (physioQuality / 20).coerceAtLeast(1)
        return players.map { player ->
            val focusMatches = when (state.trainingFocus) {
                "Атака" -> player.position in setOf("НП", "ЛВ", "ПВ", "АП")
                "Оборона" -> player.position in setOf("ЦЗ", "ЛЗ", "ПЗ", "ВР", "ОП")
                "Контроль мяча" -> player.position in setOf("ЦП", "ОП", "АП")
                "Физика" -> true
                "Восстановление" -> false
                else -> true
            }
            val restBonus = if (state.trainingFocus == "Восстановление") 9 else 0
            val trainingGain = focusMatches && player.age <= 25 && week % trainingInterval == 0 &&
                state.trainingIntensity != "Низкая" && coachingQuality + state.facilityLevel * 4 >= 55 && player.rating < 95
            player.copy(
                rating = if (trainingGain) (player.rating + 1).coerceAtMost(95) else player.rating,
                fitness = when {
                    state.trainingFocus == "Восстановление" -> (player.fitness + 12 + recoveryBonus).coerceAtMost(100)
                    state.trainingFocus == "Физика" -> (player.fitness - max(1, intensityCost / 2) + recoveryBonus).coerceIn(45, 100)
                    else -> (player.fitness - intensityCost + restBonus + recoveryBonus).coerceIn(40, 100)
                }
            )
        }
    }

    fun advanceWeek(
        state: ClubOperationsState,
        club: Club,
        goalsFor: Int,
        goalsAgainst: Int,
        squad: List<CareerPlayer>,
        week: Int
    ): ClubOperationsState {
        val resultPoints = when {
            goalsFor > goalsAgainst -> 3
            goalsFor == goalsAgainst -> 1
            else -> 0
        }
        val wageCost = (squad.sumOf { it.wageK } + state.staff.sumOf { it.wageK }) / 1000
        val income = (2 + club.stadiumCapacity / 90000 + club.reputation / 35 + state.facilityLevel / 2).coerceAtLeast(2)
        val costs = (wageCost + state.facilityLevel).coerceAtLeast(1)
        val nextCash = (state.cashM + income - costs).coerceAtLeast(0)
        val confidenceDelta = when (resultPoints) { 3 -> 2; 1 -> 0; else -> -3 }
        val objectives = state.objectives.map { objective ->
            when (objective.id) {
                "points" -> objective.copy(progress = (objective.progress + resultPoints).coerceAtMost(objective.target))
                "wins" -> objective.copy(progress = (objective.progress + if (resultPoints == 3) 1 else 0).coerceAtMost(objective.target))
                "youth" -> objective.copy(progress = (objective.progress + if (squad.any { it.age <= 21 && it.experience > 0 }) 1 else 0).coerceAtMost(objective.target))
                else -> objective
            }
        }
        val newlyCompleted = objectives.filter { updated ->
            updated.progress >= updated.target && state.objectives.firstOrNull { it.id == updated.id }?.progress?.let { it < updated.target } == true
        }
        val reward = newlyCompleted.sumOf { it.rewardM }
        val news = buildList {
            add(if (resultPoints == 3) "Победа укрепила доверие совета директоров." else if (resultPoints == 0) "После поражения совет ждёт реакции команды." else "Команда добавила одно очко в копилку.")
            if (newlyCompleted.isNotEmpty()) add("Выполнена цель совета: ${newlyCompleted.joinToString { it.title }}. Премия €$reward млн.")
            addAll(state.news)
        }.take(8)
        return state.copy(
            cashM = nextCash + reward,
            boardConfidence = (state.boardConfidence + confidenceDelta + if (newlyCompleted.isNotEmpty()) 5 else 0).coerceIn(0, 100),
            weeklyIncomeM = income,
            weeklyCostsM = costs,
            objectives = objectives,
            news = news
        )
    }

    fun serialize(state: ClubOperationsState): String {
        val staff = state.staff.joinToString(";") {
            listOf(it.id, it.name, it.role, it.quality, it.wageK).joinToString("~")
        }
        val objectives = state.objectives.joinToString(";") {
            listOf(it.id, it.title, it.progress, it.target, it.rewardM).joinToString("~")
        }
        val news = state.news.joinToString("~")
        return listOf(
            state.cashM, state.boardConfidence, state.trainingFocus, state.trainingIntensity,
            state.facilityLevel, state.weeklyIncomeM, state.weeklyCostsM, staff, objectives, news
        ).joinToString("§")
    }

    fun deserialize(value: String?, fallback: ClubOperationsState): ClubOperationsState {
        if (value.isNullOrBlank()) return fallback
        return runCatching {
            val p = value.split("§", limit = 10)
            val staff = p.getOrNull(7).orEmpty().split(";").filter { it.isNotBlank() }.mapNotNull { row ->
                val x = row.split("~")
                if (x.size != 5) null else ClubStaffMember(x[0], x[1], x[2], x[3].toInt(), x[4].toInt())
            }
            val objectives = p.getOrNull(8).orEmpty().split(";").filter { it.isNotBlank() }.mapNotNull { row ->
                val x = row.split("~")
                if (x.size != 5) null else BoardObjective(x[0], x[1], x[2].toInt(), x[3].toInt(), x[4].toInt())
            }
            ClubOperationsState(
                p[0].toInt(), p[1].toInt(), p[2], p[3], p[4].toInt(),
                p[5].toInt(), p[6].toInt(), staff, objectives,
                p.getOrNull(9).orEmpty().split("~").filter { it.isNotBlank() }
            )
        }.getOrDefault(fallback)
    }
}
