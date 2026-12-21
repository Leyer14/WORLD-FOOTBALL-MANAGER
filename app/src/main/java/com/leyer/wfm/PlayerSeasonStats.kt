package com.leyer.wfm

data class PlayerSeasonStat(
    val playerId: String,
    val name: String,
    val position: String,
    val appearances: Int = 0,
    val goals: Int = 0,
    val assists: Int = 0,
    val shots: Int = 0,
    val keyPasses: Int = 0,
    val ratingTotal: Int = 0
) {
    val averageRating: Double
        get() = if (appearances == 0) 0.0 else ratingTotal / 10.0 / appearances
}

object PlayerSeasonStats {
    fun record(current: List<PlayerSeasonStat>, match: List<MatchPlayerStat>): List<PlayerSeasonStat> {
        val byId = current.associateBy { it.playerId }.toMutableMap()
        match.forEach { row ->
            val old = byId[row.playerId] ?: PlayerSeasonStat(row.playerId, row.name, row.position)
            byId[row.playerId] = old.copy(
                name = row.name,
                position = row.position,
                appearances = old.appearances + 1,
                goals = old.goals + row.goals,
                assists = old.assists + row.assists,
                shots = old.shots + row.shots,
                keyPasses = old.keyPasses + row.keyPasses,
                ratingTotal = old.ratingTotal + (row.rating * 10).toInt()
            )
        }
        return byId.values.sortedWith(
            compareByDescending<PlayerSeasonStat> { it.goals + it.assists }
                .thenByDescending { it.averageRating }
                .thenBy { it.name }
        )
    }

    fun serialize(stats: List<PlayerSeasonStat>): String = stats.joinToString(";") { s ->
        listOf(s.playerId, s.name, s.position, s.appearances, s.goals, s.assists,
            s.shots, s.keyPasses, s.ratingTotal).joinToString("~")
    }

    fun deserialize(value: String?): List<PlayerSeasonStat> {
        if (value.isNullOrBlank()) return emptyList()
        return value.split(";").mapNotNull { item ->
            val p = item.split("~")
            if (p.size != 9) null else runCatching {
                PlayerSeasonStat(p[0], p[1], p[2], p[3].toInt(), p[4].toInt(),
                    p[5].toInt(), p[6].toInt(), p[7].toInt(), p[8].toInt())
            }.getOrNull()
        }
    }
}
