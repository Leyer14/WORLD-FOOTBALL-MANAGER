package com.leyer.wfm

import android.content.Context

data class ScoutPlayer(
    val id: String,
    val name: String,
    val position: String,
    val birthDate: String,
    val birthYear: Int,
    val height: String,
    val country: String,
    val age: Int = 0,
    val teamName: String = "",
    val rating: Int = 0,
    val nationality: String = "",
    val photoUrl: String = ""
) {
    fun ageIn(year: Int): Int = if (age > 0) age else (year - birthYear).coerceAtLeast(0)
}

object PlayerDatabase {
    private val countries = mapOf(
        "england.txt" to "Англия",
        "germany.txt" to "Германия",
        "spain.txt" to "Испания",
        "italy.txt" to "Италия",
        "france.txt" to "Франция",
        "netherlands.txt" to "Нидерланды",
        "brazil.txt" to "Бразилия"
    )
    private val row = Regex("""^\s*(.+?),\s*([GDMF](?:\|[GDMF])?),\s*([^,]+),\s*b\.\s*(\d{1,2}\s+[A-Za-z]{3}\s+\d{4})""")

    fun load(context: Context): List<ScoutPlayer> =
        FootballDataRepository.searchPlayers(context, "", 700).ifEmpty { loadLegacy(context) }

    fun search(context: Context, query: String, limit: Int = 700): List<ScoutPlayer> {
        val result = FootballDataRepository.searchPlayers(context, query, limit)
        if (result.isNotEmpty()) return result
        val legacy = loadLegacy(context)
        return legacy.filter {
            query.isBlank() || it.name.contains(query, true) ||
                it.country.contains(query, true) || it.position.contains(query, true)
        }.take(limit)
    }

    private fun loadLegacy(context: Context): List<ScoutPlayer> {
        return countries.entries.flatMap { (file, country) ->
            runCatching {
                context.assets.open("players/" + file).bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.mapNotNull { line ->
                        val match = row.find(line) ?: return@mapNotNull null
                        val name = match.groupValues[1].trim()
                        val rawPosition = match.groupValues[2].trim()
                        val position = rawPosition.split("|").joinToString("/") { code ->
                            when (code) {
                                "G" -> "ВР"
                                "D" -> "ЗЩ"
                                "M" -> "ПЗ"
                                "F" -> "НП"
                                else -> code
                            }
                        }
                        val height = match.groupValues[3].trim().takeIf { it != "-" } ?: "—"
                        val birthDate = match.groupValues[4].trim()
                        val year = birthDate.takeLast(4).toIntOrNull() ?: return@mapNotNull null
                        ScoutPlayer("$country:" + name.lowercase(), name, position, birthDate, year, height, country,
                            age = (2027 - year).coerceAtLeast(0))
                    }.toList()
                }
            }.getOrDefault(emptyList())
        }.distinctBy { it.id }.sortedWith(compareBy<ScoutPlayer> { it.country }.thenBy { it.name })
    }
}
