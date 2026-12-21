package com.leyer.wfm

data class AcademyPlayer(
    val id: String,
    val name: String,
    val position: String,
    val age: Int,
    val rating: Int,
    val potential: Int,
    val trainingPoints: Int = 0,
    val sourceClubId: String = "",
    val sourceClubName: String = "",
    val nationality: String = "",
    val photoUrl: String = "",
    val birthDate: String = "",
    val foot: String = "",
    val heightCm: Int = 0,
    val isDatabasePlayer: Boolean = false
)

object AcademyEngine {
    // Youth players come from the embedded football database. We deliberately do not
    // invent names or pretend generated players are real prospects.
    fun initial(club: Club): List<AcademyPlayer> = emptyList()

    // Intake is populated by FootballDataRepository from the next database snapshot.
    // No synthetic youth intake is added when verified player records are unavailable.
    fun intake(club: Club, season: Int, existing: List<AcademyPlayer>): List<AcademyPlayer> = emptyList()

    fun applyWeeklyTraining(
        players: List<AcademyPlayer>,
        operations: ClubOperationsState,
        week: Int
    ): List<AcademyPlayer> {
        if (players.isEmpty()) return players
        val coaching = operations.staff
            .filter { it.role == "Тренер" || it.role == "Ассистент" }
            .map { it.quality }.average().takeIf { !it.isNaN() }?.toInt() ?: 40
        val intensityBonus = when (operations.trainingIntensity) {
            "Высокая" -> 2
            "Низкая" -> 0
            else -> 1
        }
        val interval = (7 - coaching / 22 - operations.facilityLevel / 2).coerceIn(2, 6)
        return players.map { player ->
            val focusMatches = when (operations.trainingFocus) {
                "Атака" -> player.position in setOf("НП", "ЛВ", "ПВ", "АП")
                "Оборона" -> player.position in setOf("ЦЗ", "ЛЗ", "ПЗ", "ВР", "ОП")
                "Контроль мяча" -> player.position in setOf("ЦП", "ОП", "АП")
                "Физика" -> true
                "Восстановление" -> false
                else -> true
            }
            if (!focusMatches || operations.trainingFocus == "Восстановление" ||
                operations.trainingIntensity == "Низкая" || week % interval != 0 ||
                coaching + operations.facilityLevel * 5 < 48 || player.rating >= player.potential
            ) player else {
                val points = player.trainingPoints + intensityBonus + 1
                val improved = points >= 3
                player.copy(
                    rating = if (improved) (player.rating + 1).coerceAtMost(player.potential) else player.rating,
                    trainingPoints = if (improved) points - 3 else points
                )
            }
        }
    }

    fun train(players: List<AcademyPlayer>, id: String): Pair<List<AcademyPlayer>, String> {
        var event = "Тренировка завершена."
        val updated = players.map { player ->
            if (player.id != id) player else {
                val points = player.trainingPoints + 1
                val improve = points >= 3 && player.rating < player.potential
                val rating = if (improve) (player.rating + 1).coerceAtMost(player.potential) else player.rating
                if (improve) event = "${player.name} повысил игровой рейтинг до $rating."
                player.copy(rating = rating, trainingPoints = if (improve) 0 else points)
            }
        }
        return updated to event
    }

    fun promote(player: AcademyPlayer): CareerPlayer = CareerPlayer(
        id = "academy_${player.id}",
        name = player.name,
        position = player.position,
        age = player.age,
        rating = player.rating,
        valueM = TransferEngine.valueFor(player.rating, player.age),
        wageK = (player.rating * 2).coerceAtLeast(8),
        contractYears = 3,
        fitness = 100,
        injuryWeeks = 0,
        experience = 0,
        sourceClubId = player.sourceClubId,
        sourceClubName = player.sourceClubName,
        nationality = player.nationality,
        photoUrl = player.photoUrl,
        birthDate = player.birthDate,
        foot = player.foot,
        heightCm = player.heightCm
    )

    fun serialize(players: List<AcademyPlayer>): String = players.joinToString(";") {
        listOf(
            it.id, it.name, it.position, it.age, it.rating, it.potential, it.trainingPoints,
            it.sourceClubId, it.sourceClubName, it.nationality, it.photoUrl, it.birthDate,
            it.foot, it.heightCm, it.isDatabasePlayer
        ).joinToString("~")
    }

    fun deserialize(value: String?): List<AcademyPlayer> {
        if (value.isNullOrBlank()) return emptyList()
        return value.split(";").mapNotNull { item ->
            val p = item.split("~")
            if (p.size != 7 && p.size != 15) null else runCatching {
                AcademyPlayer(
                    id = p[0], name = p[1], position = p[2],
                    age = p[3].toInt(), rating = p[4].toInt(), potential = p[5].toInt(),
                    trainingPoints = p[6].toInt(),
                    sourceClubId = if (p.size == 15) p[7] else "",
                    sourceClubName = if (p.size == 15) p[8] else "",
                    nationality = if (p.size == 15) p[9] else "",
                    photoUrl = if (p.size == 15) p[10] else "",
                    birthDate = if (p.size == 15) p[11] else "",
                    foot = if (p.size == 15) p[12] else "",
                    heightCm = if (p.size == 15) p[13].toIntOrNull() ?: 0 else 0,
                    isDatabasePlayer = p.size == 15 && p[14].toBoolean()
                )
            }.getOrNull()
        }
    }
}