package com.leyer.wfm

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject

/**
 * Read-only adapter for the WFM 2027 football database.
 * The database is supplied as app/src/main/assets/football_data_2027.db.gz and unpacked by Android's asset merger.
 * If the optional asset is absent, WFM keeps using its built-in fallback data.
 */
object FootballDataRepository {
    private const val DATABASE_NAME = "football_data_2027.db"
    private val lock = Any()
    @Volatile private var database: SQLiteDatabase? = null
    @Volatile private var verifiedSquadRoot: JSONObject? = null
    private val verifiedSquadCache = ConcurrentHashMap<String, List<CareerPlayer>>()
    private val verifiedSquadLock = Any()

    private fun loadVerifiedSquad(context: Context, clubId: String): List<CareerPlayer> {
        verifiedSquadCache[clubId]?.let { return it }
        val root = verifiedSquadRoot ?: synchronized(verifiedSquadLock) {
            verifiedSquadRoot ?: runCatching {
                context.assets.open("verified_squads_2026_27.json")
                    .bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
            }.getOrNull()?.also { verifiedSquadRoot = it }
        } ?: return emptyList()
        val club = root.optJSONObject("clubs")?.optJSONObject(clubId) ?: return emptyList()
        val rows = club.optJSONArray("players") ?: return emptyList()
        val clubName = club.optString("clubName", "")
        val players = ArrayList<CareerPlayer>(rows.length())
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val name = row.optString("name", "").trim()
            if (name.isBlank()) continue
            val age = row.optInt("age", 23).coerceIn(16, 45)
            val rating = row.optInt("rating", 65).coerceIn(35, 98)
            val sourceId = row.optString("id", name)
            players += CareerPlayer(
                id = "ofb_$sourceId",
                name = name,
                position = row.optString("position", "ЦП"),
                age = age,
                rating = rating,
                valueM = TransferEngine.valueFor(rating, age),
                wageK = (rating * 2).coerceAtLeast(8),
                contractYears = if (age <= 21) 3 else if (age <= 28) 2 else 1,
                sourceClubId = clubId,
                sourceClubName = clubName,
                nationality = row.optString("nationality", "")
            )
        }
        val result = players.distinctBy { it.id }
        if (result.isNotEmpty()) verifiedSquadCache[clubId] = result
        return result
    }

    private fun open(context: Context): SQLiteDatabase? {
        database?.let { if (it.isOpen) return it }
        synchronized(lock) {
            database?.let { if (it.isOpen) return it }
            val file = context.getDatabasePath(DATABASE_NAME)
            if (!file.exists() || file.length() < 1_000_000L) {
                val parent = file.parentFile ?: return null
                if (!parent.exists() && !parent.mkdirs()) return null
                val temporary = File(parent, DATABASE_NAME + ".tmp")
                runCatching {
                    context.assets.open("football_data_2027.db").use { input ->
                        FileOutputStream(temporary).use { output -> input.copyTo(output) }
                    }
                    if (temporary.length() < 1_000_000L) error("football database asset is incomplete")
                    if (file.exists()) file.delete()
                    if (!temporary.renameTo(file)) temporary.copyTo(file, overwrite = true)
                    temporary.delete()
                }.onFailure {
                    temporary.delete()
                    return null
                }
            }
            return runCatching {
                SQLiteDatabase.openDatabase(
                    file.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
                ).also { database = it }
            }.getOrNull()
        }
    }

    fun loadClubs(context: Context): List<Club> {
        val db = open(context) ?: return emptyList()
        // Competition membership is the source of truth for which clubs belong to each league.
        // Do not infer a league from the club's legacy division text: it can be stale or incomplete.
        val sql = """
            SELECT c.id, c.name, c.short_name, COALESCE(ct.name_ru, ''), c.country_code,
                   c.country_key, cp.division_id, cp.name, c.level, c.reputation,
                   c.strength, c.logo_url, c.stadium_name, c.stadium_capacity, c.coach
            FROM competition_clubs cc
            INNER JOIN competitions cp ON cp.id = cc.competition_id
            INNER JOIN clubs c ON c.id = cc.club_id
            LEFT JOIN countries ct ON ct.country_key = c.country_key
            WHERE cp.team_count > 1
              AND LOWER(cp.division_id) NOT LIKE '%semdiv%'
            ORDER BY COALESCE(ct.name_ru, c.country_code), cp.tier, cp.name, cc.ordinal
        """.trimIndent()
        val result = ArrayList<Club>(5000)
        db.rawQuery(sql, null).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0).orEmpty()
                val name = cursor.getString(1).orEmpty()
                val countryCode = cursor.getString(4).orEmpty()
                val country = cursor.getString(3).takeUnless { it.isNullOrBlank() } ?: countryCode
                val countryKey = cursor.getString(5).orEmpty()
                val divisionId = cursor.getString(6).orEmpty()
                val rawDivision = cursor.getString(7).orEmpty()
                val division = divisionLabel(countryKey, divisionId, rawDivision)
                val league = "$country • $division"
                val level = cursor.getInt(8)
                val reputation = cursor.getInt(9)
                // This is the source club-strength value (50–93), not a generated placeholder.
                val rating = cursor.getInt(10).coerceIn(40, 96)
                val budget = budgetFor(level, reputation)
                result += Club(
                    name = name,
                    country = country,
                    league = league,
                    rating = rating,
                    budget = budget,
                    id = id,
                    countryCode = countryCode,
                    divisionId = divisionId,
                    reputation = reputation,
                    logoUrl = cursor.getString(11).orEmpty(),
                    stadiumName = cursor.getString(12).orEmpty(),
                    stadiumCapacity = cursor.getInt(13),
                    coach = cursor.getString(14).orEmpty()
                )
            }
        }
        return result
    }

    fun loadSquad(context: Context, clubId: String): List<CareerPlayer> {
        // Prefer attested current-season rosters over the older game database's mixed club links.
        loadVerifiedSquad(context, clubId).takeIf { it.isNotEmpty() }?.let { return it }
        val db = open(context) ?: return emptyList()
        // Start with the curated club_roster order, then complete gaps from players.team_id.
        // Several clubs have fewer roster rows than their actual player records in the database.
        val sql = """
            WITH squad_ids AS (
                SELECT player_id, ordinal AS sort_order, 0 AS source_order, club_id AS source_club_id
                FROM club_roster
                WHERE club_id = ?
                UNION ALL
                SELECT p.id, 100000 - COALESCE(p.rating, 0) AS sort_order, 1 AS source_order, p.team_id AS source_club_id
                FROM players p
                WHERE p.team_id = ?
                  AND NOT EXISTS (
                      SELECT 1 FROM club_roster r
                      WHERE r.club_id = ? AND r.player_id = p.id
                  )
            )
            SELECT p.id, p.name, p.position, p.age, p.rating, s.source_club_id,
                   COALESCE(c.name, ''), p.nationality, p.photo_url, p.birth_date, p.foot, p.height_cm
            FROM squad_ids s
            INNER JOIN players p ON p.id = s.player_id
            LEFT JOIN clubs c ON c.id = s.source_club_id
            WHERE p.age > 18 OR p.age <= 0
            ORDER BY s.source_order, s.sort_order, p.rating DESC, p.name
            LIMIT 55
        """.trimIndent()
        val result = ArrayList<CareerPlayer>(55)
        db.rawQuery(sql, arrayOf(clubId, clubId, clubId)).use { cursor ->
            while (cursor.moveToNext()) result += cursor.toCareerPlayer()
        }
        return result
    }

    fun loadAcademy(context: Context, clubId: String, excludedIds: Set<String> = emptySet(), limit: Int = 40): List<AcademyPlayer> {
        val db = open(context) ?: return emptyList()
        val sql = """
            WITH youth_ids AS (
                SELECT player_id, ordinal AS sort_order, 0 AS source_order, club_id AS source_club_id
                FROM club_roster
                WHERE club_id = ?
                UNION ALL
                SELECT p.id, 100000 - COALESCE(p.rating, 0) AS sort_order, 1 AS source_order, p.team_id AS source_club_id
                FROM players p
                WHERE p.team_id = ? AND p.age BETWEEN 15 AND 18
                  AND NOT EXISTS (
                      SELECT 1 FROM club_roster r
                      WHERE r.club_id = ? AND r.player_id = p.id
                  )
            )
            SELECT p.id, p.name, p.position, p.age, p.rating, y.source_club_id,
                   COALESCE(c.name, ''), p.nationality, p.photo_url, p.birth_date, p.foot, p.height_cm
            FROM youth_ids y
            INNER JOIN players p ON p.id = y.player_id
            LEFT JOIN clubs c ON c.id = y.source_club_id
            WHERE p.age BETWEEN 15 AND 18
            ORDER BY y.source_order, y.sort_order, p.rating DESC, p.name
            LIMIT ?
        """.trimIndent()
        val result = ArrayList<AcademyPlayer>(limit.coerceIn(1, 80))
        db.rawQuery(sql, arrayOf(clubId, clubId, clubId, limit.coerceIn(1, 80).toString())).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0).orEmpty()
                if (id in excludedIds) continue
                val age = cursor.getInt(3).coerceIn(15, 18)
                val rating = cursor.getInt(4).coerceIn(30, 95)
                // Potential is a gameplay estimate, not a sourced scouting attribute.
                val estimatedPotential = (rating + (19 - age) * 2 + 5).coerceAtMost(96)
                result += AcademyPlayer(
                    id = id,
                    name = cursor.getString(1).orEmpty(),
                    position = cursor.getString(2).orEmpty(),
                    age = age,
                    rating = rating,
                    potential = estimatedPotential,
                    sourceClubId = cursor.getString(5).orEmpty(),
                    sourceClubName = cursor.getString(6).orEmpty(),
                    nationality = cursor.getString(7).orEmpty(),
                    photoUrl = cursor.getString(8).orEmpty(),
                    birthDate = cursor.getString(9).orEmpty(),
                    foot = cursor.getString(10).orEmpty(),
                    heightCm = cursor.getInt(11),
                    isDatabasePlayer = true
                )
            }
        }
        return result.distinctBy { it.id }
    }

    fun loadMarket(context: Context, clubId: String, limit: Int = 100): List<CareerPlayer> {
        val db = open(context) ?: return emptyList()
        val sql = """
            SELECT p.id, p.name, p.position, p.age, p.rating, p.team_id,
                   COALESCE(c.name, ''), p.nationality, p.photo_url, p.birth_date, p.foot, p.height_cm
            FROM players p
            LEFT JOIN clubs c ON c.id = p.team_id
            WHERE NOT EXISTS (
                SELECT 1 FROM club_roster r WHERE r.club_id = ? AND r.player_id = p.id
            )
            ORDER BY RANDOM()
            LIMIT ?
        """.trimIndent()
        val result = ArrayList<CareerPlayer>(limit)
        db.rawQuery(sql, arrayOf(clubId, limit.coerceIn(20, 200).toString())).use { cursor ->
            while (cursor.moveToNext()) result += cursor.toCareerPlayer()
        }
        return result
    }

    fun searchPlayers(context: Context, query: String, limit: Int = 700): List<ScoutPlayer> {
        val db = open(context) ?: return emptyList()
        val term = query.trim()
        val pattern = "%" + term + "%"
        val sql = """
            SELECT p.id, p.name, p.position, p.birth_date, p.age, p.height_cm,
                   p.nationality, p.rating, p.photo_url, COALESCE(c.name, ''),
                   COALESCE(n.name_ru, p.nationality)
            FROM players p
            LEFT JOIN clubs c ON c.id = p.team_id
            LEFT JOIN (
                SELECT country_code, MAX(name_ru) AS name_ru
                FROM countries GROUP BY country_code
            ) n ON n.country_code = p.nationality
            WHERE (? = '' OR p.name LIKE ? OR COALESCE(c.name, '') LIKE ?
                   OR p.nationality LIKE ? OR p.position LIKE ? OR COALESCE(n.name_ru, '') LIKE ?)
            ORDER BY p.rating DESC, p.name
            LIMIT ?
        """.trimIndent()
        val result = ArrayList<ScoutPlayer>(limit.coerceIn(1, 1000))
        val args = arrayOf(term, pattern, pattern, pattern, pattern, pattern, limit.coerceIn(1, 1000).toString())
        db.rawQuery(sql, args).use { cursor ->
            while (cursor.moveToNext()) {
                val birthDate = cursor.getString(3).orEmpty()
                val birthYear = birthDate.take(4).toIntOrNull() ?: 0
                result += ScoutPlayer(
                    id = cursor.getString(0).orEmpty(),
                    name = cursor.getString(1).orEmpty(),
                    position = cursor.getString(2).orEmpty(),
                    birthDate = birthDate,
                    birthYear = birthYear,
                    height = cursor.getInt(5).takeIf { it > 0 }?.toString() ?: "—",
                    country = cursor.getString(10).orEmpty(),
                    age = cursor.getInt(4),
                    teamName = cursor.getString(9).orEmpty(),
                    rating = cursor.getInt(7),
                    nationality = cursor.getString(6).orEmpty(),
                    photoUrl = cursor.getString(8).orEmpty()
                )
            }
        }
        return result
    }

    private fun Cursor.toCareerPlayer(): CareerPlayer {
        val id = getString(0).orEmpty()
        val name = getString(1).orEmpty()
        val position = getString(2).orEmpty()
        val age = getInt(3).takeIf { it > 0 } ?: 22
        val rating = getInt(4).coerceIn(35, 98)
        val sourceClubId = getString(5).orEmpty()
        val sourceClubName = getString(6).orEmpty()
        return CareerPlayer(
            id = id,
            name = name,
            position = position,
            age = age,
            rating = rating,
            valueM = TransferEngine.valueFor(rating, age),
            wageK = (rating * 2).coerceAtLeast(8),
            contractYears = if (age <= 21) 3 else if (age <= 28) 2 else 1,
            sourceClubId = sourceClubId,
            sourceClubName = sourceClubName,
            nationality = getString(7).orEmpty(),
            photoUrl = getString(8).orEmpty(),
            birthDate = getString(9).orEmpty(),
            foot = getString(10).orEmpty(),
            heightCm = getInt(11)
        )
    }

    private fun budgetFor(level: Int, reputation: Int): Int {
        val base = when {
            level <= 1 -> 100
            level <= 2 -> 80
            level <= 3 -> 60
            level <= 4 -> 45
            level <= 6 -> 32
            level <= 8 -> 24
            level <= 10 -> 17
            level <= 12 -> 12
            level <= 15 -> 8
            else -> 5
        }
        return (base + reputation.coerceAtLeast(0) / 50).coerceIn(3, 120)
    }

    private fun divisionLabel(country: String, division: String, fallback: String): String {
        return when (country + "/" + division) {
            "inglaterra/premierLeague" -> "Premier League"
            "inglaterra/championship" -> "Championship"
            "inglaterra/inglaterra3" -> "League One"
            "inglaterra/inglaterra4" -> "League Two"
            "espanha/laLiga" -> "La Liga"
            "espanha/laLiga2" -> "La Liga 2"
            "espanha/primeraFederacion" -> "Primera Federación"
            "alemanha/bundesliga" -> "Bundesliga"
            "alemanha/bundesliga2" -> "2. Bundesliga"
            "alemanha/alemanha3" -> "3. Liga"
            "italia/serieA" -> "Serie A"
            "italia/serieB" -> "Serie B"
            "franca/ligue1" -> "Ligue 1"
            "franca/ligue2" -> "Ligue 2"
            "brasil/brSerieA" -> "Brasileirão Série A"
            "brasil/brSerieB" -> "Brasileirão Série B"
            "brasil/brSerieC" -> "Brasileirão Série C"
            "brasil/brSerieD" -> "Brasileirão Série D"
            "holanda/eredivisie" -> "Eredivisie"
            "eua/mls" -> "MLS"
            "russia/russianPremierLeague" -> "РПЛ"
            "ucrania/ukrainianPremierLeague" -> "УПЛ"
            "argentina/ligaProfesional" -> "Liga Profesional"
            "argentina/primeraNacional" -> "Primera Nacional"
            "belgica/proLeague" -> "Jupiler Pro League"
            "belgica/challengerProLeague" -> "Challenger Pro League"
            "portugal/ligaPortugal" -> "Primeira Liga"
            "portugal/ligaPortugal2" -> "Liga Portugal 2"
            "turquia/superLig" -> "Süper Lig"
            "japao/jLeague" -> "J1 League"
            "coreiadosul/coreiadosul1" -> "K League 1"
            "eua/usl" -> "USL Championship"
            "australia/aLeague" -> "A-League"
            "dinamarca/danishSuperliga" -> "Superliga"
            "escocia/scottishPremiership" -> "Scottish Premiership"
            else -> prettyDivisionName(fallback, division)
        }
    }

    private fun prettyDivisionName(raw: String, division: String): String {
        val value = raw.takeIf { it.isNotBlank() } ?: division
        if (value.startsWith("Liga (") || value.contains("League") || value.contains("Division") ||
            value.contains("Divisão") || value.contains("Liga") || value.contains("Cup")) return value
        val spaced = value
            .replace(Regex("([a-z])([A-Z])"), "$1 $2")
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("([A-Za-zА-Яа-я])([0-9])"), "$1 $2")
            .trim()
        return spaced.split(Regex("\\s+")).joinToString(" ") { word ->
            word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
    }
}
