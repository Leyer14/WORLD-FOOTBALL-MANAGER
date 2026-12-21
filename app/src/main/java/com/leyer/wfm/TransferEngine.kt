package com.leyer.wfm

import kotlin.random.Random

data class CareerPlayer(
    val id: String,
    val name: String,
    val position: String,
    val age: Int,
    val rating: Int,
    val valueM: Int,
    val wageK: Int,
    val contractYears: Int,
    val fitness: Int = 100,
    val injuryWeeks: Int = 0,
    val experience: Int = 0,
    val suspensionWeeks: Int = 0,
    val sourceClubId: String = "",
    val sourceClubName: String = "",
    val nationality: String = "",
    val photoUrl: String = "",
    val birthDate: String = "",
    val foot: String = "",
    val heightCm: Int = 0
)

data class TransferNegotiationResult(
    val status: String,
    val counterFeeM: Int,
    val counterWageK: Int,
    val message: String
)

object TransferEngine {
    private val firstNames = listOf(
        "Oliver","Liam","Noah","Ethan","Lucas","Mason","Leo","Oscar","Theo","James",
        "Alexander","Daniel","Mateo","Gabriel","Felix","Hugo","Arthur","Henry","Benjamin","Samuel",
        "David","Adam","Ryan","Nathan","Max","Elias","Adrian","Julian","Finn","Sebastian"
    )
    private val lastNames = listOf(
        "Smith","Brown","Wilson","Taylor","Davies","Miller","Anderson","Martin","Thompson","White",
        "Walker","Harris","Clark","Lewis","Robinson","Young","King","Wright","Scott","Green",
        "Baker","Adams","Nelson","Carter","Mitchell","Turner","Phillips","Campbell","Parker","Evans"
    )
    private val positions = listOf("ВР","ПЗ","ЦЗ","ЦЗ","ЛЗ","ОП","ЦП","ЦП","АП","ПВ","НП","ЛВ","ВР","ЦЗ","ЦП","НП","ПЗ","ЛВ")

    fun initialSquad(club: Club, realPlayers: List<CareerPlayer> = emptyList()): List<CareerPlayer> {
        if (realPlayers.isNotEmpty()) return realPlayers.distinctBy { it.id }.take(55)
        val random = Random(club.name.hashCode())
        return (0 until 18).map { index ->
            val age = random.nextInt(19, 34)
            val rating = (club.rating - 7 + random.nextInt(0, 15)).coerceIn(48, 90)
            val name = "${firstNames[(index + random.nextInt(firstNames.size)) % firstNames.size]} ${lastNames[(index * 7 + random.nextInt(lastNames.size)) % lastNames.size]}"
            CareerPlayer(
                id = "s_${club.name.hashCode()}_$index",
                name = name,
                position = positions[index % positions.size],
                age = age,
                rating = rating,
                valueM = valueFor(rating, age),
                wageK = (rating * 2 + random.nextInt(4, 20)).coerceAtLeast(8),
                contractYears = random.nextInt(1, 5)
            )
        }
    }

    fun initialMarket(realPlayers: List<CareerPlayer> = emptyList()): List<CareerPlayer> {
        if (realPlayers.isNotEmpty()) return realPlayers.distinctBy { it.id }.take(120)
        val random = Random(20261221)
        return (0 until 36).map { index ->
            val age = random.nextInt(17, 33)
            val rating = random.nextInt(55, 84)
            val name = "${firstNames[(index * 3 + 4) % firstNames.size]} ${lastNames[(index * 11 + 2) % lastNames.size]}"
            CareerPlayer(
                id = "m_$index",
                name = name,
                position = positions[(index * 5) % positions.size],
                age = age,
                rating = rating,
                valueM = valueFor(rating, age),
                wageK = (rating * 2 + random.nextInt(2, 14)).coerceAtLeast(8),
                contractYears = 0
            )
        }.distinctBy { it.name }
    }

    fun isTransferWindowOpen(round: Int, seasonRounds: Int): Boolean {
        val total = seasonRounds.coerceAtLeast(1)
        val summerEnd = minOf(4, total)
        val winterStart = (total / 2 - 1).coerceAtLeast(1)
        val winterEnd = (total / 2 + 3).coerceAtMost(total)
        return round in 1..summerEnd || round in winterStart..winterEnd
    }

    fun negotiate(player: CareerPlayer, feeM: Int, wageK: Int, years: Int): TransferNegotiationResult {
        val fee = feeM.coerceAtLeast(0)
        val wage = wageK.coerceAtLeast(0)
        val freeAgent = player.sourceClubId.isBlank() && player.sourceClubName.isBlank()
        val minimumFee = if (freeAgent) 0 else (player.valueM * 0.92).toInt().coerceAtLeast(1)
        val minimumWage = (player.wageK * if (player.rating >= 85) 1.02 else 0.94).toInt().coerceAtLeast(1)
        val feeFloor = if (freeAgent) 0 else (player.valueM * 0.72).toInt().coerceAtLeast(1)
        val wageFloor = (player.wageK * 0.72).toInt().coerceAtLeast(1)
        return when {
            fee >= minimumFee && wage >= minimumWage ->
                TransferNegotiationResult("ACCEPTED", fee, wage, "Клуб и футболист приняли условия. Контракт на $years года согласован.")
            fee < feeFloor || wage < wageFloor ->
                TransferNegotiationResult("REJECTED", minimumFee, minimumWage, "Предложение слишком далеко от ожиданий. Переговоры сорваны.")
            else ->
                TransferNegotiationResult("COUNTER", maxOf(minimumFee, fee), maxOf(minimumWage, wage),
                    "Клуб выдвинул встречные условия. Пересмотри сумму и зарплату.")
        }
    }

    fun valueFor(rating: Int, age: Int): Int {
        val ageFactor = when {
            age <= 21 -> 1.45
            age <= 25 -> 1.25
            age <= 29 -> 1.0
            age <= 32 -> 0.72
            else -> 0.48
        }
        return ((rating * rating * ageFactor) / 650.0).toInt().coerceAtLeast(1)
    }

    fun serialize(players: List<CareerPlayer>): String = players.joinToString(";") { p ->
        listOf(p.id,p.name,p.position,p.age,p.rating,p.valueM,p.wageK,p.contractYears,p.fitness,p.injuryWeeks,p.experience,p.suspensionWeeks,
            p.sourceClubId,p.sourceClubName,p.nationality,p.photoUrl,p.birthDate,p.foot,p.heightCm).joinToString("~")
    }

    fun deserialize(value: String?): List<CareerPlayer> {
        if (value.isNullOrBlank()) return emptyList()
        return value.split(";").mapNotNull { item ->
            val p = item.split("~")
            if (p.size != 8 && p.size != 11 && p.size != 12 && p.size != 19) null else runCatching {
                CareerPlayer(
                    p[0],p[1],p[2],p[3].toInt(),p[4].toInt(),p[5].toInt(),p[6].toInt(),p[7].toInt(),
                    if (p.size >= 11) p[8].toInt() else 100,
                    if (p.size >= 11) p[9].toInt() else 0,
                    if (p.size >= 11) p[10].toInt() else 0,
                    if (p.size >= 12) p[11].toInt() else 0,
                    if (p.size == 19) p[12] else "",
                    if (p.size == 19) p[13] else "",
                    if (p.size == 19) p[14] else "",
                    if (p.size == 19) p[15] else "",
                    if (p.size == 19) p[16] else "",
                    if (p.size == 19) p[17] else "",
                    if (p.size == 19) p[18].toIntOrNull() ?: 0 else 0
                )
            }.getOrNull()
        }
    }
}
