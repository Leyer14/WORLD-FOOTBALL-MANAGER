package com.leyer.wfm

import kotlin.random.Random

data class AcademyPlayer(
    val id: String,
    val name: String,
    val position: String,
    val age: Int,
    val rating: Int,
    val potential: Int,
    val trainingPoints: Int = 0
)

object AcademyEngine {
    private val firstNames = listOf("Алекс","Даниэль","Марк","Леон","Маттео","Лукас","Эмиль","Никита","Оскар","Рафаэль","Адриан","Илья","Давид","Феликс","Матеуш","Ян")
    private val lastNames = listOf("Волков","Морено","Шмидт","Коста","Попов","Бергер","Силва","Ковач","Ромеро","Новак","Фишер","Мартинес","Петров","Росси","Мюллер","Гарсия")
    private val positions = listOf("ВР","ПЗ","ЦЗ","ЛЗ","ОП","ЦП","АП","ПВ","НП","ЛВ")

    fun initial(club: Club): List<AcademyPlayer> {
        val random = Random(club.name.hashCode() xor 20261221)
        return (0 until 8).map { index ->
            val age = random.nextInt(15, 19)
            val rating = random.nextInt(42, 59)
            val potential = (rating + random.nextInt(18, 36)).coerceAtMost(92)
            AcademyPlayer(
                id = "y_${club.name.hashCode()}_$index",
                name = "${firstNames[random.nextInt(firstNames.size)]} ${lastNames[random.nextInt(lastNames.size)]}",
                position = positions[index % positions.size],
                age = age,
                rating = rating,
                potential = potential
            )
        }.distinctBy { it.name }
    }

    fun intake(club: Club, season: Int, existing: List<AcademyPlayer>): List<AcademyPlayer> {
        val random = Random(club.name.hashCode().toLong() xor season.toLong() * 99991L)
        val usedNames = existing.map { it.name }.toSet()
        return (0 until 3).map { index ->
            val age = random.nextInt(15, 18)
            val rating = random.nextInt(40, 56)
            val name = "${firstNames[random.nextInt(firstNames.size)]} ${lastNames[random.nextInt(lastNames.size)]}"
            AcademyPlayer(
                id = "intake_${club.name.hashCode()}_${season}_$index",
                name = name,
                position = positions[random.nextInt(positions.size)],
                age = age,
                rating = rating,
                potential = (rating + random.nextInt(20, 38)).coerceAtMost(93)
            )
        }.filter { it.name !in usedNames }
    }

    fun train(players: List<AcademyPlayer>, id: String): Pair<List<AcademyPlayer>, String> {
        var event = "Тренировка завершена."
        val updated = players.map { player ->
            if (player.id != id) player else {
                val points = player.trainingPoints + 1
                val improve = points >= 3 && player.rating < player.potential
                val rating = if (improve) (player.rating + 1).coerceAtMost(player.potential) else player.rating
                if (improve) event = "${player.name} повысил рейтинг до $rating."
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
        experience = 0
    )

    fun serialize(players: List<AcademyPlayer>): String = players.joinToString(";") {
        listOf(it.id, it.name, it.position, it.age, it.rating, it.potential, it.trainingPoints).joinToString("~")
    }

    fun deserialize(value: String?): List<AcademyPlayer> {
        if (value.isNullOrBlank()) return emptyList()
        return value.split(";").mapNotNull { item ->
            val p = item.split("~")
            if (p.size != 7) null else runCatching {
                AcademyPlayer(p[0], p[1], p[2], p[3].toInt(), p[4].toInt(), p[5].toInt(), p[6].toInt())
            }.getOrNull()
        }
    }
}
