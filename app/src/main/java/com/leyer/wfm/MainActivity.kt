package com.leyer.wfm

import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Bg = Color(0xFF0A1017)
private val Panel = Color(0xFF151F29)
private val Green = Color(0xFFB7F36B)
private val Muted = Color(0xFF9AA8B8)

data class Club(
    val name: String, val country: String, val league: String, val rating: Int, val budget: Int,
    val id: String = name, val countryCode: String = "", val divisionId: String = "",
    val reputation: Int = 50, val logoUrl: String = "", val stadiumName: String = "",
    val stadiumCapacity: Int = 0, val coach: String = ""
)
data class Trainer(
    val firstName: String, val lastName: String, val age: Int, val nationality: String,
    val specialty: String, val style: String, val archetype: String, val reputation: Int = 50
)

private fun loadTrainer(context: Context): Trainer? {
    val p = context.getSharedPreferences("wfm_career", Context.MODE_PRIVATE)
    val first = p.getString("trainer_first", null) ?: return null
    return Trainer(first, p.getString("trainer_last", "") ?: "", p.getInt("trainer_age", 38),
        p.getString("trainer_nationality", "Германия") ?: "Германия",
        p.getString("trainer_specialty", "Тактика") ?: "Тактика",
        p.getString("trainer_style", "Контроль мяча") ?: "Контроль мяча",
        p.getString("trainer_archetype", "Современный") ?: "Современный", p.getInt("trainer_reputation", 50))
}

private fun saveTrainer(context: Context, t: Trainer) {
    context.getSharedPreferences("wfm_career", Context.MODE_PRIVATE).edit()
        .putString("trainer_first", t.firstName).putString("trainer_last", t.lastName)
        .putInt("trainer_age", t.age).putString("trainer_nationality", t.nationality)
        .putString("trainer_specialty", t.specialty).putString("trainer_style", t.style)
        .putString("trainer_archetype", t.archetype).putInt("trainer_reputation", t.reputation).apply()
}

private val clubs: List<Club> get() = ClubDatabase.clubs

private fun mergeRealSquad(existing: List<CareerPlayer>, databasePlayers: List<CareerPlayer>, excludedIds: Set<String> = emptySet()): List<CareerPlayer> {
    val filteredDatabase = databasePlayers.filterNot { it.id in excludedIds }
    if (filteredDatabase.isEmpty()) return existing.distinctBy { it.id }.take(55)
    // Replace the previous database snapshot completely; preserve only genuine incoming signings.
    val currentClubId = filteredDatabase.firstOrNull()?.sourceClubId.orEmpty()
    val incomingPlayers = existing.filter {
        it.id.startsWith("academy_") ||
            (!it.id.startsWith("s_") && it.sourceClubId.isNotBlank() &&
                currentClubId.isNotBlank() && it.sourceClubId != currentClubId)
    }
    return (filteredDatabase + incomingPlayers).distinctBy { it.id }.take(55)
}

private fun simulateBackgroundLeagues(clubList: List<Club>, active: Set<String>, season: Int): String {
    return clubList.groupBy { it.league }
        .filter { (league, teams) -> league.isNotBlank() && league !in active && teams.size > 1 }
        .map { (league, teams) ->
            val random = Random(league.hashCode().toLong() xor (season.toLong() * 104729L))
            val ranked = teams.map { team -> team to (team.rating + random.nextInt(-8, 9)) }
                .sortedByDescending { it.second }
            "$league=" + ranked.take(3).joinToString("|") { it.first.name }
        }.joinToString("||")
}

private fun resolveSavedClub(savedName: String?): Club? {
    if (savedName.isNullOrBlank()) return null
    val aliases = mapOf(
        "Manchester City" to "manchester-city", "Manchester City FC" to "manchester-city",
        "Liverpool" to "liverpool", "Liverpool FC" to "liverpool",
        "Arsenal" to "arsenal", "Arsenal FC" to "arsenal",
        "Real Madrid" to "real-madrid", "Real Madrid CF" to "real-madrid",
        "Barcelona" to "barcelona", "FC Barcelona" to "barcelona",
        "Atlético Madrid" to "atletico-de-madrid", "Club Atlético de Madrid" to "atletico-de-madrid",
        "Inter" to "inter-it", "FC Internazionale Milano" to "inter-it",
        "Juventus" to "juventus", "Juventus FC" to "juventus",
        "Bayern München" to "bayern-ale", "FC Bayern München" to "bayern-ale", "Bayern Munich" to "bayern-ale",
        "Paris Saint-Germain" to "paris-saint-germain", "Paris Saint-Germain FC" to "paris-saint-germain", "PSG" to "paris-saint-germain",
        "Ajax" to "ajax", "AFC Ajax" to "ajax",
        "Inter Miami" to "inter-miami", "Inter Miami CF" to "inter-miami",
        "LA Galaxy" to "los-angeles-galaxy",
        "Zenit" to "zenit-st-petersburg", "Краснодар" to "krasnodar",
        "Шахтёр" to "shakhtar-donetsk", "Шахтёр Донецк" to "shakhtar-donetsk",
        "Динамо Киев" to "dinamokiev-ucr", "Dynamo Kyiv" to "dinamokiev-ucr"
    )
    val target = aliases[savedName] ?: savedName
    val legacyNames = mapOf(
        "Manchester City" to "Manchester City FC", "Liverpool" to "Liverpool FC",
        "Arsenal" to "Arsenal FC", "Real Madrid" to "Real Madrid CF",
        "Barcelona" to "FC Barcelona", "Atlético Madrid" to "Club Atlético de Madrid",
        "Inter" to "FC Internazionale Milano", "Juventus" to "Juventus FC",
        "Bayern München" to "FC Bayern München", "Paris Saint-Germain" to "Paris Saint-Germain FC",
        "Ajax" to "AFC Ajax", "Inter Miami" to "Inter Miami CF"
    )
    return clubs.firstOrNull { it.id.equals(target, ignoreCase = true) }
        ?: clubs.firstOrNull { it.name.equals(savedName, ignoreCase = true) }
        ?: clubs.firstOrNull { it.name.equals(target, ignoreCase = true) }
        ?: clubs.firstOrNull { it.name.equals(legacyNames[savedName], ignoreCase = true) }
}



class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WfmApp() }
    }
}

@Composable
fun WfmApp() {
    val context = LocalContext.current
    var trainer by remember { mutableStateOf(loadTrainer(context)) }
    var creatingCareer by remember { mutableStateOf(false) }
    val prefs = remember { context.getSharedPreferences("wfm_career", Context.MODE_PRIVATE) }
    var selectedClub by remember { mutableStateOf(resolveSavedClub(prefs.getString("club_id", null) ?: prefs.getString("club_name", null))) }
    var activeLeagues by remember {
        mutableStateOf(prefs.getString("active_leagues", "").orEmpty().split("||").filter { it.isNotBlank() }.toSet())
    }
    var configuringLeagues by remember {
        mutableStateOf(trainer != null && selectedClub == null && !prefs.getBoolean("league_setup_done", false))
    }
    var tab by remember { mutableStateOf("Клуб") }
    var moreTabsExpanded by remember { mutableStateOf(false) }
    var week by remember { mutableIntStateOf(prefs.getInt("week", 1)) }
    var season by remember { mutableIntStateOf(prefs.getInt("season", 1)) }
    var seasonHistory by remember {
        mutableStateOf(prefs.getString("season_history", "").orEmpty().split("||").filter { it.isNotBlank() })
    }
    var wins by remember { mutableIntStateOf(prefs.getInt("wins", 0)) }
    var draws by remember { mutableIntStateOf(prefs.getInt("draws", 0)) }
    var losses by remember { mutableIntStateOf(prefs.getInt("losses", 0)) }
    var points by remember { mutableIntStateOf(prefs.getInt("points", 0)) }
    var lastResult by remember { mutableStateOf(prefs.getString("last_result", "Сезон ещё не начат") ?: "Сезон ещё не начат") }
    var lastMatchEvents by remember { mutableStateOf(prefs.getString("last_match_events", "").orEmpty().split("||").filter { it.isNotBlank() }) }
    var playerSeasonStats by remember(selectedClub?.name, season) { mutableStateOf(PlayerSeasonStats.deserialize(prefs.getString("player_stats_${selectedClub?.name?.hashCode()}_$season", null))) }
    var formation by remember { mutableStateOf(prefs.getString("formation", "4-3-3") ?: "4-3-3") }
    var mentality by remember { mutableStateOf(prefs.getString("mentality", "Сбалансированная") ?: "Сбалансированная") }
    var pressing by remember { mutableStateOf(prefs.getString("pressing", "Средний") ?: "Средний") }
    var tempo by remember { mutableStateOf(prefs.getString("tempo", "Стандартный") ?: "Стандартный") }
    var morale by remember { mutableIntStateOf(prefs.getInt("morale", 82)) }
    var standings by remember {
        mutableStateOf(LeagueEngine.deserialize(prefs.getString("standings", null)).ifEmpty {
            selectedClub?.let { LeagueEngine.initial(clubs.filter { c -> c.league == it.league }.map { c -> c.name }) } ?: emptyList()
        })
    }

    var squad by remember(selectedClub?.id) {
        val club = selectedClub
        val oldClubId = resolveSavedClub(prefs.getString("club_id", null) ?: prefs.getString("club_name", null))?.id
        val saved = club?.let { prefs.getString("squad_" + it.id, null) }
            ?: if (club != null && oldClubId == club.id) prefs.getString("squad", null) else null
        val restored = TransferEngine.deserialize(saved)
        mutableStateOf(restored.ifEmpty { club?.let { TransferEngine.initialSquad(it) } ?: emptyList() })
    }
    var slotAssignments by remember(selectedClub?.id, formation) {
        mutableStateOf(run {
            val saved = FormationEngine.deserialize(prefs.getString("slot_assignments", null))
            val validIds = squad.map { it.id }.toSet()
            val filtered = saved.filterValues { it in validIds }
            if (filtered.size == 11 && FormationEngine.slots(formation).all { it.key in filtered }) filtered
            else FormationEngine.defaultAssignments(squad, formation)
        })
    }
    var startingEleven by remember(selectedClub?.id) {
        mutableStateOf(prefs.getString("starting_eleven", "").orEmpty().split(";").filter { it.isNotBlank() }.toSet()
            .ifEmpty { squad.take(11).map { it.id }.toSet() })
    }
    var transferMarket by remember(selectedClub?.id) {
        val club = selectedClub
        val oldClubId = resolveSavedClub(prefs.getString("club_id", null) ?: prefs.getString("club_name", null))?.id
        val saved = club?.let { prefs.getString("transfer_market_" + it.id, null) }
            ?: if (club != null && oldClubId == club.id) prefs.getString("transfer_market", null) else null
        val restored = TransferEngine.deserialize(saved)
        mutableStateOf(restored.ifEmpty { TransferEngine.initialMarket() })
    }
    var transferBudgetM by remember(selectedClub?.id) {
        mutableIntStateOf(selectedClub?.let { prefs.getInt("transfer_budget_" + it.id, it.budget) } ?: 25)
    }
    var operations by remember(selectedClub?.id) {
        mutableStateOf(selectedClub?.let { club ->
            ClubOperationsEngine.deserialize(prefs.getString("club_operations_${club.id}", null), ClubOperationsEngine.initial(club))
        } ?: ClubOperationsEngine.empty())
    }
    val wageBillK = squad.sumOf { it.wageK }
    val wageLimitK = 4000
    var scoutPlayers by remember { mutableStateOf(emptyList<ScoutPlayer>()) }
    var databaseReady by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var watchlist by remember {
        mutableStateOf(prefs.getString("scout_watchlist", "").orEmpty().split(";").filter { it.isNotBlank() }.toSet())
    }
    var academy by remember(selectedClub?.name) {
        mutableStateOf(selectedClub?.let { club ->
            AcademyEngine.deserialize(prefs.getString("academy_${club.name.hashCode()}", null))
                .ifEmpty { AcademyEngine.initial(club) }
        } ?: emptyList())
    }
    var academyMessage by remember { mutableStateOf("") }
    var cups by remember(selectedClub?.name) {
        mutableStateOf(selectedClub?.let { club ->
            TournamentEngine.deserialize(prefs.getString("cups_${club.name.hashCode()}", null))
                .ifEmpty { TournamentEngine.initialFor(club) }
        } ?: emptyList())
    }

    LaunchedEffect(context) {
        val importedClubs = withContext(Dispatchers.IO) {
            runCatching { FootballDataRepository.loadClubs(context) }.getOrDefault(emptyList())
        }
        if (importedClubs.isNotEmpty()) {
            val divisionOverrides = importedClubs.map { club ->
                val savedLeague = prefs.getString("division_override_league_${club.id}", null)
                val savedDivision = prefs.getString("division_override_id_${club.id}", null)
                if (!savedLeague.isNullOrBlank() && !savedDivision.isNullOrBlank())
                    club.copy(league = savedLeague, divisionId = savedDivision) else club
            }
            ClubDatabase.install(divisionOverrides)
            val restoredClub = resolveSavedClub(prefs.getString("club_id", null) ?: prefs.getString("club_name", null))
            if (restoredClub != null) selectedClub = restoredClub
        }
        val club = selectedClub
        if (club != null) {
            val oldClubId = resolveSavedClub(prefs.getString("club_id", null) ?: prefs.getString("club_name", null))?.id
            val savedSquad = prefs.getString("squad_" + club.id, null)
                ?: if (oldClubId == club.id) prefs.getString("squad", null) else null
            val savedPlayers = TransferEngine.deserialize(savedSquad)
            // Build 90 and earlier could save a generated "s_" squad because the old
            // club loader failed and selected fallback clubs. Replace only that untouched
            // synthetic starting squad; keep careers containing real/transferred players.
            val realSquad = withContext(Dispatchers.IO) { FootballDataRepository.loadSquad(context, club.id) }
            val promotedYouth = prefs.getString("academy_promoted_${club.id}", "").orEmpty()
                .split(";").filter { it.isNotBlank() }.toSet()
            val databaseAcademy = withContext(Dispatchers.IO) {
                FootballDataRepository.loadAcademy(context, club.id, promotedYouth)
            }
            val savedAcademy = AcademyEngine.deserialize(prefs.getString("academy_${club.name.hashCode()}", null))
                .filter { it.isDatabasePlayer }.associateBy { it.id }
            academy = databaseAcademy.map { youth ->
                savedAcademy[youth.id]?.copy(
                    age = youth.age, position = youth.position, sourceClubId = youth.sourceClubId,
                    sourceClubName = youth.sourceClubName, nationality = youth.nationality,
                    photoUrl = youth.photoUrl, birthDate = youth.birthDate, foot = youth.foot,
                    heightCm = youth.heightCm, isDatabasePlayer = true
                ) ?: youth
            }
            prefs.edit().putString("academy_${club.name.hashCode()}", AcademyEngine.serialize(academy)).apply()
            val releasedPlayers = prefs.getString("released_players_${club.id}", "").orEmpty()
                .split(";").filter { it.isNotBlank() }.toSet()
            val completedSquad = mergeRealSquad(savedPlayers, realSquad, releasedPlayers)
            if (realSquad.isNotEmpty() && completedSquad.map { it.id } != savedPlayers.map { it.id }) {
                squad = completedSquad
                val validIds = squad.map { it.id }.toSet()
                startingEleven = startingEleven.filter { it in validIds }.toSet()
                if (startingEleven.size < 11) {
                    startingEleven = (startingEleven + squad.map { it.id }).take(11).toSet()
                }
                slotAssignments = FormationEngine.defaultAssignments(squad, formation)
                val migrated = TransferEngine.serialize(squad)
                prefs.edit().putString("squad_" + club.id, migrated).putString("squad", migrated)
                    .putString("starting_eleven", startingEleven.joinToString(";")).apply()
            }
            if (activeLeagues.isEmpty()) {
                activeLeagues = setOf(club.league)
                prefs.edit().putString("active_leagues", activeLeagues.joinToString("||")).apply()
            }
            val savedMarket = prefs.getString("transfer_market_" + club.id, null)
                ?: if (oldClubId == club.id) prefs.getString("transfer_market", null) else null
            if (savedMarket.isNullOrBlank() || TransferEngine.deserialize(savedMarket).isEmpty()) {
                val realMarket = withContext(Dispatchers.IO) { FootballDataRepository.loadMarket(context, club.id) }
                transferMarket = TransferEngine.initialMarket(realMarket)
            }
            val leagueTeams = clubs.filter { it.league == club.league }.map { it.name }
            val savedStandings = LeagueEngine.deserialize(prefs.getString("standings", null))
            if (savedStandings.isEmpty() || savedStandings.map { it.team }.toSet() != leagueTeams.toSet()) {
                // Refresh a table created from the old incomplete fallback league list.
                standings = LeagueEngine.initial(leagueTeams)
                prefs.edit().putString("standings", LeagueEngine.serialize(standings)).apply()
            }
        }
        scoutPlayers = withContext(Dispatchers.IO) { PlayerDatabase.load(context) }
        databaseReady = true
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Bg, surface = Panel, primary = Green,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
            if (!databaseReady) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Подготовка базы клубов и футболистов...", color = Green, fontWeight = FontWeight.Bold)
                }
            } else when {
                trainer == null && !creatingCareer -> MainMenu(onNewCareer = { creatingCareer = true })
                trainer == null -> TrainerCreator { created ->
                    saveTrainer(context, created)
                    trainer = created
                    configuringLeagues = true
                }
                configuringLeagues && selectedClub == null -> LeagueSimulationPicker(
                    selected = activeLeagues,
                    onContinue = { chosen ->
                        activeLeagues = chosen
                        prefs.edit().putString("active_leagues", chosen.joinToString("||"))
                            .putBoolean("league_setup_done", true).apply()
                        configuringLeagues = false
                    }
                )
                selectedClub == null -> ClubPicker(onSelect = { chosenClub ->
                    selectedClub = chosenClub
                    operations = ClubOperationsEngine.deserialize(prefs.getString("club_operations_${chosenClub.id}", null), ClubOperationsEngine.initial(chosenClub))
                    activeLeagues = activeLeagues + chosenClub.league
                    prefs.edit().putString("active_leagues", activeLeagues.joinToString("||")).apply()
                    standings = LeagueEngine.initial(clubs.filter { c -> c.league == chosenClub.league }.map { c -> c.name })
                    transferBudgetM = chosenClub.budget
                    academy = AcademyEngine.deserialize(prefs.getString("academy_${chosenClub.name.hashCode()}", null))
                        .ifEmpty { AcademyEngine.initial(chosenClub) }
                    cups = TournamentEngine.deserialize(prefs.getString("cups_${chosenClub.name.hashCode()}", null))
                        .ifEmpty { TournamentEngine.initialFor(chosenClub) }
                    scope.launch {
                        val realSquad = withContext(Dispatchers.IO) { FootballDataRepository.loadSquad(context, chosenClub.id) }
                        val realMarket = withContext(Dispatchers.IO) { FootballDataRepository.loadMarket(context, chosenClub.id) }
                        if (selectedClub?.id != chosenClub.id) return@launch
                        val releasedPlayers = prefs.getString("released_players_${chosenClub.id}", "").orEmpty()
                            .split(";").filter { it.isNotBlank() }.toSet()
                        squad = mergeRealSquad(emptyList(), realSquad, releasedPlayers).ifEmpty { TransferEngine.initialSquad(chosenClub) }
                        val promotedYouth = prefs.getString("academy_promoted_${chosenClub.id}", "").orEmpty()
                            .split(";").filter { it.isNotBlank() }.toSet()
                        val databaseAcademy = withContext(Dispatchers.IO) {
                            FootballDataRepository.loadAcademy(context, chosenClub.id, promotedYouth)
                        }
                        val savedAcademy = AcademyEngine.deserialize(
                            prefs.getString("academy_${chosenClub.name.hashCode()}", null)
                        ).filter { it.isDatabasePlayer }.associateBy { it.id }
                        academy = databaseAcademy.map { youth ->
                            savedAcademy[youth.id]?.copy(
                                age = youth.age, position = youth.position, sourceClubId = youth.sourceClubId,
                                sourceClubName = youth.sourceClubName, nationality = youth.nationality,
                                photoUrl = youth.photoUrl, birthDate = youth.birthDate, foot = youth.foot,
                                heightCm = youth.heightCm, isDatabasePlayer = true
                            ) ?: youth
                        }
                        startingEleven = squad.take(11).map { player -> player.id }.toSet()
                        slotAssignments = FormationEngine.defaultAssignments(squad, formation)
                        transferMarket = TransferEngine.initialMarket(realMarket)
                        prefs.edit().putString("club_name", chosenClub.name).putString("club_id", chosenClub.id)
                            .putString("squad", TransferEngine.serialize(squad))
                            .putString("squad_" + chosenClub.id, TransferEngine.serialize(squad))
                            .putString("starting_eleven", startingEleven.joinToString(";"))
                            .putString("transfer_market", TransferEngine.serialize(transferMarket))
                            .putString("transfer_market_" + chosenClub.id, TransferEngine.serialize(transferMarket))
                            .putInt("transfer_budget_m", transferBudgetM)
                            .putInt("transfer_budget_" + chosenClub.id, transferBudgetM)
                            .putString("academy_${chosenClub.name.hashCode()}", AcademyEngine.serialize(academy))
                            .putString("cups_${chosenClub.name.hashCode()}", TournamentEngine.serialize(cups))
                            .putString("standings", LeagueEngine.serialize(standings)).apply()
                    }
                })
                else -> Column(Modifier.fillMaxSize()) {
                    Header(selectedClub!!, week, trainer!!)
                    Box(Modifier.weight(1f)) {
                        when (tab) {
                            "Клуб" -> ClubHome(selectedClub!!, points, wins, draws, losses, lastResult, morale, lastMatchEvents,
                                trainer!!.firstName + " " + trainer!!.lastName, week, season,
                                onPlay = {
                                    val report = CareerEngine.play(selectedClub!!, formation, trainer!!, morale, week, squad, season, startingEleven, mentality, pressing, tempo, slotAssignments)
                                    playerSeasonStats = PlayerSeasonStats.record(playerSeasonStats, report.playerStats)
                                    lastMatchEvents = report.events.sortedBy { it.minute }.map { event -> "${event.minute}' • ${event.description}" } +
                                        listOf(
                                            "СТАТИСТИКА МАТЧА",
                                            "Угловые: ${report.homeCorners}:${report.awayCorners}",
                                            "Фолы: ${report.homeFouls}:${report.awayFouls}",
                                            "Жёлтые карточки: ${report.homeYellowCards}:${report.awayYellowCards}",
                                            "Красные карточки: ${report.homeRedCards}:${report.awayRedCards}",
                                            "Сейвы: ${report.homeSaves}:${report.awaySaves}",
                                            "xG: ${"%.2f".format(java.util.Locale.US, report.homeXg)}:${"%.2f".format(java.util.Locale.US, report.awayXg)}",
                                            "ОЦЕНКИ ИГРОКОВ"
                                        ) + report.playerStats.map { stat ->
                                            "${stat.rating} • ${stat.name} (${stat.position}) • Г: ${stat.goals} • П: ${stat.assists} • У: ${stat.shots}"
                                        }
                                    val progression = PlayerProgression.afterMatch(
                                        squad, week, trainer!!,
                                        redCard = report.events.any { it.description.contains("🔴") },
                                        selectedIds = startingEleven,
                                        highIntensity = pressing == "Высокий" || tempo == "Высокий",
                                        injuredIds = report.events.filter { it.kind == "injury" }.mapNotNull { it.playerId }.toSet(),
                                        redCardPlayerId = report.events.firstOrNull { it.kind == "red_card" }?.playerId,
                                        substituteIds = report.events.filter { it.kind == "substitution_in" }.mapNotNull { it.playerId }.toSet()
                                    )
                                    squad = ClubOperationsEngine.applyTraining(progression.players, operations, week)
                                    standings = LeagueEngine.applyRound(
                                        standings,
                                        clubs.filter { it.league == selectedClub!!.league }.map { it.name },
                                        week,
                                        selectedClub!!.name,
                                        report.homeGoals,
                                        report.awayGoals,
                                        season
                                    )
                                    // Selected world leagues receive a compact matchday simulation.
                                    activeLeagues.filter { it != selectedClub!!.league }.forEach { league ->
                                        val teams = clubs.filter { it.league == league }.map { it.name }
                                        if (teams.size > 1) {
                                            val key = league.hashCode().toString()
                                            val savedTable = LeagueEngine.deserialize(prefs.getString("active_standings_$key", null))
                                            val round = prefs.getInt("active_round_$key", 1)
                                            val nextTable = LeagueEngine.applyRound(savedTable, teams, round, "", 0, 0, season)
                                            prefs.edit().putString("active_standings_$key", LeagueEngine.serialize(nextTable))
                                                .putInt("active_round_$key", round + 1).apply()
                                        }
                                    }
                                    val a = report.homeGoals
                                    val b = report.awayGoals
                                    lastResult = selectedClub!!.name + " " + a + ":" + b + " " + report.opponent +
                                        " • Владение " + report.possession + "% • Удары " + report.shots + ":" + report.opponentShots
                                    if (progression.events.isNotEmpty()) {
                                        lastResult += " • " + progression.events.take(2).joinToString("; ")
                                    }
                                    if (a > b) { wins++; points += 3; morale = (morale + 2).coerceAtMost(100) }
                                    else if (a == b) { draws++; points++; morale = (morale + 1).coerceAtMost(100) }
                                    else { losses++; morale = (morale - 3).coerceAtLeast(30) }
                                    operations = ClubOperationsEngine.advanceWeek(operations, selectedClub!!, a, b, squad, week)
                                    academy = AcademyEngine.applyWeeklyTraining(academy, operations, week)
                                    prefs.edit().putString(
                                        "academy_${selectedClub!!.name.hashCode()}",
                                        AcademyEngine.serialize(academy)
                                    ).putString(
                                        "club_operations_${selectedClub!!.id}",
                                        ClubOperationsEngine.serialize(operations)
                                    ).apply()
                                    val reputationChange = when { a > b -> 2; a == b -> 0; else -> -2 }
                                    trainer = trainer!!.copy(reputation = (trainer!!.reputation + reputationChange).coerceIn(0, 100))
                                    saveTrainer(context, trainer!!)
                                    val seasonRounds = (clubs.count { it.league == selectedClub!!.league } - 1).coerceAtLeast(1) * 2
                                    val playedRound = week
                                    val dueCups = cups.filter { SeasonCalendarEngine.cupRoundDue(it, playedRound, seasonRounds) }
                                    if (dueCups.isNotEmpty()) {
                                        cups = cups.map { cup ->
                                            var advanced = cup
                                            var safety = 0
                                            while (safety < 8 && SeasonCalendarEngine.cupRoundDue(advanced, playedRound, seasonRounds)) {
                                                val next = TournamentEngine.playRound(advanced, season)
                                                if (next == advanced) break
                                                advanced = next
                                                safety++
                                            }
                                            advanced
                                        }
                                        lastResult += " • Кубковые раунды обновлены: " + dueCups.joinToString(", ") { it.name }
                                    }
                                    week++
                                    if (week > seasonRounds) {
                                        val completedSeason = season
                                        val seasonPoints = points
                                        val seasonRecord = "$wins В • $draws Н • $losses П"
                                        val historyEntry = "Сезон $completedSeason • ${selectedClub!!.name} • $seasonPoints очков • $seasonRecord"
                                        seasonHistory = (seasonHistory + historyEntry).takeLast(30)
                                        academy = academy + AcademyEngine.intake(selectedClub!!, completedSeason, academy)
                                        val seasonEnd = PlayerProgression.endSeason(squad)
                                        val expiredContracts = seasonEnd.players.filter { it.contractYears <= 0 }
                                        squad = seasonEnd.players.filter { it.contractYears > 0 }
                                        if (expiredContracts.isNotEmpty()) {
                                            val freeAgents = expiredContracts.map { it.copy(sourceClubId = "", sourceClubName = "", contractYears = 0) }
                                            transferMarket = (transferMarket + freeAgents).distinctBy { it.id }
                                            val releasedKey = "released_players_${selectedClub!!.id}"
                                            val releasedIds = prefs.getString(releasedKey, "").orEmpty().split(";")
                                                .filter { it.isNotBlank() }.toMutableSet().apply { addAll(expiredContracts.map { it.id }) }
                                            prefs.edit().putString(releasedKey, releasedIds.joinToString(";")).apply()
                                            val validIds = squad.map { it.id }.toSet()
                                            startingEleven = (startingEleven.intersect(validIds) +
                                                squad.filter { it.injuryWeeks == 0 && it.suspensionWeeks == 0 }.map { it.id })
                                                .take(11).toSet()
                                            slotAssignments = FormationEngine.defaultAssignments(squad, formation)
                                        }
                                        lastResult = "Сезон $completedSeason завершён • $seasonPoints очков • $seasonRecord"
                                        if (seasonEnd.events.isNotEmpty()) {
                                            lastResult += " • " + seasonEnd.events.take(2).joinToString("; ")
                                        }
                                        if (expiredContracts.isNotEmpty()) {
                                            lastResult += " • Контракты завершились: " + expiredContracts.take(3).joinToString(", ") { it.name } +
                                                if (expiredContracts.size > 3) " и ещё ${expiredContracts.size - 3}" else ""
                                        }
                                        val movement = PromotionEngine.resolve(selectedClub!!, standings, clubs)
                                        if (movement != null) {
                                            ClubDatabase.install(movement.clubs)
                                            selectedClub = movement.userClub
                                            movement.changedClubs.forEach { moved ->
                                                prefs.edit()
                                                    .putString("division_override_league_${moved.id}", moved.league)
                                                    .putString("division_override_id_${moved.id}", moved.divisionId)
                                                    .apply()
                                            }
                                            activeLeagues = activeLeagues + movement.userClub.league
                                            prefs.edit().putString("active_leagues", activeLeagues.joinToString("||")).apply()
                                            lastResult += " • " + movement.message
                                        }
                                        season++
                                        week = 1
                                        wins = 0
                                        draws = 0
                                        losses = 0
                                        points = 0
                                        morale = (morale + 5).coerceAtMost(100)
                                        standings = LeagueEngine.initial(clubs.filter { it.league == selectedClub!!.league }.map { it.name })
                                        activeLeagues.filter { it != selectedClub!!.league }.forEach { league ->
                                            val key = league.hashCode().toString()
                                            val teams = clubs.filter { it.league == league }.map { it.name }
                                            if (teams.size > 1) {
                                                prefs.edit().putString("active_standings_$key", LeagueEngine.serialize(LeagueEngine.initial(teams)))
                                                    .putInt("active_round_$key", 1).apply()
                                            }
                                        }
                                        val backgroundResults = simulateBackgroundLeagues(clubs, activeLeagues, completedSeason)
                                        prefs.edit().putString("world_results_$completedSeason", backgroundResults).apply()
                                        cups = TournamentEngine.initialFor(selectedClub!!)
                                    }
                                    prefs.edit().putInt("week", week).putInt("season", season).putInt("wins", wins).putInt("draws", draws)
                                        .putInt("losses", losses).putInt("points", points).putInt("morale", morale)
                                        .putString("last_result", lastResult).putString("last_match_events", lastMatchEvents.joinToString("||")).putString("formation", formation)
                                        .putString("slot_assignments", FormationEngine.serialize(slotAssignments))
                                        .putString("starting_eleven", startingEleven.joinToString(";"))
                                        .putString("mentality", mentality).putString("pressing", pressing).putString("tempo", tempo)
                                        .putString("standings", LeagueEngine.serialize(standings))
                                        .putString("squad", TransferEngine.serialize(squad))
                                        .putString("squad_" + selectedClub!!.id, TransferEngine.serialize(squad))
                                        .putString("transfer_market_" + selectedClub!!.id, TransferEngine.serialize(transferMarket))
                                        .putInt("transfer_budget_" + selectedClub!!.id, transferBudgetM)
                                        .putString("club_id", selectedClub!!.id)
                                        .putString("club_name", selectedClub!!.name)
                                        .putString("cups_${selectedClub!!.name.hashCode()}", TournamentEngine.serialize(cups))
                                        .putString("academy_${selectedClub!!.name.hashCode()}", AcademyEngine.serialize(academy))
                                        .putString("season_history", seasonHistory.joinToString("||"))
                                        .putString("club_operations_${selectedClub!!.id}", ClubOperationsEngine.serialize(operations))
                                        .putString("player_stats_${selectedClub!!.name.hashCode()}_$season", PlayerSeasonStats.serialize(playerSeasonStats)).apply()
                                })
                            "Состав" -> SquadScreen(
                                players = squad,
                                selectedIds = startingEleven,
                                onToggleStarting = { player ->
                                    startingEleven = if (player.id in startingEleven) startingEleven - player.id
                                    else if (startingEleven.size < 11 && player.injuryWeeks == 0 && player.suspensionWeeks == 0) startingEleven + player.id
                                    else startingEleven
                                    prefs.edit().putString("starting_eleven", startingEleven.joinToString(";")).apply()
                                },
                                onRenew = { player ->
                                val newWage = (player.wageK * 1.15).toInt().coerceAtLeast(player.wageK + 1)
                                if (wageBillK - player.wageK + newWage <= wageLimitK) {
                                    squad = squad.map { current ->
                                        if (current.id == player.id) current.copy(contractYears = 3, wageK = newWage) else current
                                    }
                                    prefs.edit().putString("squad", TransferEngine.serialize(squad))
                                        .putString("squad_" + selectedClub!!.id, TransferEngine.serialize(squad)).apply()
                                    true
                                } else false
                            })
                            "История" -> HistoryScreen(seasonHistory, season, selectedClub!!.name)
                            "Кубки" -> CupScreen(
                                cups = cups,
                                season = season,
                                onPlayRound = { cupId ->
                                    cups = cups.map { cup ->
                                        if (cup.id == cupId) TournamentEngine.playRound(cup, season) else cup
                                    }
                                    prefs.edit().putString("cups_${selectedClub!!.name.hashCode()}", TournamentEngine.serialize(cups)).apply()
                                }
                            )
                            "Академия" -> AcademyScreen(
                                players = academy,
                                firstTeamSize = squad.size,
                                message = academyMessage,
                                onTrain = { player ->
                                    val result = AcademyEngine.train(academy, player.id)
                                    academy = result.first
                                    academyMessage = result.second
                                    prefs.edit().putString("academy_${selectedClub!!.name.hashCode()}", AcademyEngine.serialize(academy)).apply()
                                },
                                onPromote = { player ->
                                    if (squad.size < 30) {
                                        squad = squad + AcademyEngine.promote(player)
                                        academy = academy.filterNot { it.id == player.id }
                                        val promotedKey = "academy_promoted_${selectedClub!!.id}"
                                        val promotedIds = prefs.getString(promotedKey, "").orEmpty()
                                            .split(";").filter { it.isNotBlank() }.toMutableSet().apply { add(player.id) }
                                        prefs.edit().putString(promotedKey, promotedIds.joinToString(";")).apply()
                                        academyMessage = "${player.name} переведён в первую команду."
                                        prefs.edit()
                                            .putString("squad", TransferEngine.serialize(squad))
                                            .putString("squad_" + selectedClub!!.id, TransferEngine.serialize(squad))
                                            .putString("academy_${selectedClub!!.name.hashCode()}", AcademyEngine.serialize(academy))
                                            .apply()
                                    } else {
                                        academyMessage = "В первой команде достигнут лимит 30 игроков."
                                    }
                                }
                            )
                            "Трансферы" -> TransferScreen(
                                squad = squad,
                                week = week,
                                seasonRounds = (clubs.count { it.league == selectedClub!!.league } - 1).coerceAtLeast(1) * 2,
                                market = transferMarket,
                                budgetM = transferBudgetM,
                                wageBillK = wageBillK,
                                wageLimitK = wageLimitK,
                                onBuy = { player, agreedFeeM ->
                                    val canSign = transferBudgetM >= agreedFeeM && squad.size < 30 &&
                                        wageBillK + player.wageK <= wageLimitK
                                    if (canSign) {
                                        val signedPlayer = player.copy(
                                            sourceClubId = player.sourceClubId.ifBlank { "free_agent" },
                                            sourceClubName = player.sourceClubName.ifBlank { "Свободный агент" }
                                        )
                                        squad = squad + signedPlayer
                                        val releasedKey = "released_players_${selectedClub!!.id}"
                                        val releasedIds = prefs.getString(releasedKey, "").orEmpty().split(";")
                                            .filter { it.isNotBlank() }.toMutableSet().apply { remove(player.id) }
                                        prefs.edit().putString(releasedKey, releasedIds.joinToString(";")).apply()
                                        transferMarket = transferMarket.filterNot { it.id == player.id }
                                        transferBudgetM -= agreedFeeM
                                        prefs.edit().putString("squad", TransferEngine.serialize(squad))
                                            .putString("squad_" + selectedClub!!.id, TransferEngine.serialize(squad))
                                            .putString("transfer_market", TransferEngine.serialize(transferMarket))
                                            .putString("transfer_market_" + selectedClub!!.id, TransferEngine.serialize(transferMarket))
                                            .putInt("transfer_budget_m", transferBudgetM)
                                            .putInt("transfer_budget_" + selectedClub!!.id, transferBudgetM).apply()
                                    }
                                    canSign
                                },
                                onSell = { player ->
                                    squad = squad.filterNot { it.id == player.id }
                                    startingEleven = startingEleven - player.id
                                    prefs.edit().putString("starting_eleven", startingEleven.joinToString(";")).apply()
                                    transferBudgetM += (player.valueM * 0.7).toInt().coerceAtLeast(1)
                                    prefs.edit().putString("squad", TransferEngine.serialize(squad))
                                        .putString("squad_" + selectedClub!!.id, TransferEngine.serialize(squad))
                                        .putInt("transfer_budget_m", transferBudgetM)
                                        .putInt("transfer_budget_" + selectedClub!!.id, transferBudgetM).apply()
                                }
                                ,
                                scoutPlayers = scoutPlayers,
                                onScoutSearch = { query ->
                                    scope.launch {
                                        scoutPlayers = withContext(Dispatchers.IO) { PlayerDatabase.search(context, query) }
                                    }
                                },
                                watchlist = watchlist,
                                onWatch = { player ->
                                    watchlist = if (player.id in watchlist) watchlist - player.id else watchlist + player.id
                                    prefs.edit().putString("scout_watchlist", watchlist.joinToString(";")).apply()
                                }
                            )
                            "Календарь" -> CalendarScreen(selectedClub!!, week, season,
                                (clubs.count { it.league == selectedClub!!.league } - 1).coerceAtLeast(1) * 2, cups)
                            "Таблица" -> LeagueScreen(selectedClub!!, standings, week)
                            "Тактика" -> TacticsScreen(
                                formation = formation,
                                squad = squad,
                                assignments = slotAssignments,
                                onAssignment = { next ->
                                    slotAssignments = next
                                    startingEleven = next.values.toSet()
                                    prefs.edit().putString("slot_assignments", FormationEngine.serialize(next))
                                        .putString("starting_eleven", startingEleven.joinToString(";")).apply()
                                },
                                mentality = mentality,
                                pressing = pressing,
                                tempo = tempo,
                                onFormation = { formation = it; prefs.edit().putString("formation", it).apply() },
                                onMentality = { mentality = it; prefs.edit().putString("mentality", it).apply() },
                                onPressing = { pressing = it; prefs.edit().putString("pressing", it).apply() },
                                onTempo = { tempo = it; prefs.edit().putString("tempo", it).apply() }
                            )
                            "Финансы" -> FinanceScreen(selectedClub!!, transferBudgetM, wageBillK, wageLimitK, squad.size)
                            "Управление" -> ClubOperationsScreen(
                                state = operations,
                                onStateChange = { next ->
                                    operations = next
                                    prefs.edit().putString("club_operations_${selectedClub!!.id}", ClubOperationsEngine.serialize(next)).apply()
                                },
                                onHire = { role ->
                                    operations = ClubOperationsEngine.hire(operations, role)
                                    prefs.edit().putString("club_operations_${selectedClub!!.id}", ClubOperationsEngine.serialize(operations)).apply()
                                },
                                onDismiss = { staffId ->
                                    operations = ClubOperationsEngine.dismiss(operations, staffId)
                                    prefs.edit().putString("club_operations_${selectedClub!!.id}", ClubOperationsEngine.serialize(operations)).apply()
                                },
                                onUpgrade = {
                                    operations = ClubOperationsEngine.upgradeFacility(operations)
                                    prefs.edit().putString("club_operations_${selectedClub!!.id}", ClubOperationsEngine.serialize(operations)).apply()
                                }
                            )
                            "Статистика" -> PlayerSeasonStatsScreen(playerSeasonStats, season)
                            "Тренер" -> TrainerProfileScreen(trainer!!, onChange = {
                                context.getSharedPreferences("wfm_career", Context.MODE_PRIVATE).edit().clear().apply()
                                trainer = null
                                selectedClub = null
                            })
                            else -> ClubHome(selectedClub!!, points, wins, draws, losses, lastResult, morale, lastMatchEvents,
                                trainer!!.firstName + " " + trainer!!.lastName, week, season, onPlay = { week++ })
                        }
                    }
                    val primaryTabs = listOf("Клуб", "Состав", "Тактика", "Трансферы")
                    val secondaryTabs = listOf("Календарь", "Академия", "Кубки", "История", "Таблица", "Статистика", "Финансы", "Управление", "Тренер")
                    NavigationBar(containerColor = Panel, contentColor = Green) {
                        primaryTabs.forEach { item ->
                            NavigationBarItem(
                                selected = tab == item,
                                onClick = { tab = item },
                                icon = { Icon(when(item) {
                                    "Клуб" -> Icons.Default.Home
                                    "Состав" -> Icons.Default.Groups
                                    "Тактика" -> Icons.Default.Tune
                                    else -> Icons.Default.SwapHoriz
                                }, contentDescription = item) },
                                label = { Text(item, fontSize = 9.sp, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(selectedIconColor = Green,
                                    selectedTextColor = Green, indicatorColor = Color(0xFF2A3D2B),
                                    unselectedIconColor = Muted, unselectedTextColor = Muted)
                            )
                        }
                        NavigationBarItem(
                            selected = tab in secondaryTabs,
                            onClick = { moreTabsExpanded = true },
                            icon = { Icon(Icons.Default.MoreHoriz, contentDescription = "Ещё") },
                            label = { Text("Ещё", fontSize = 9.sp) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = Green,
                                selectedTextColor = Green, indicatorColor = Color(0xFF2A3D2B),
                                unselectedIconColor = Muted, unselectedTextColor = Muted)
                        )
                    }
                    DropdownMenu(expanded = moreTabsExpanded, onDismissRequest = { moreTabsExpanded = false },
                        modifier = Modifier.background(Panel)) {
                        secondaryTabs.forEach { item ->
                            DropdownMenuItem(
                                text = { Text(item, color = if (tab == item) Green else Color.White) },
                                leadingIcon = { Icon(when(item) {
                                    "Академия" -> Icons.Default.School
                                    "Кубки" -> Icons.Default.EmojiEvents
                                    "История" -> Icons.Default.History
                                    "Таблица" -> Icons.Default.Leaderboard
                                    "Статистика" -> Icons.Default.BarChart
                                    "Финансы" -> Icons.Default.AccountBalanceWallet
                                    else -> Icons.Default.Person
                                }, null, tint = if (tab == item) Green else Muted) },
                                onClick = { tab = item; moreTabsExpanded = false }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LeagueSimulationPicker(selected: Set<String>, onContinue: (Set<String>) -> Unit) {
    val leagueTeams = remember(clubs) { clubs.filter { it.league.isNotBlank() }.groupBy { it.league }.toSortedMap() }
    val recommended = remember(leagueTeams) {
        leagueTeams.keys.filter { name ->
            listOf("Premier League", "La Liga", "Bundesliga", "Serie A", "Ligue 1").any { name.contains(it, true) }
        }.take(12).toSet().ifEmpty { leagueTeams.keys.take(5).toSet() }
    }
    val maxActiveLeagues = 20
    var chosen by remember(selected, recommended) { mutableStateOf(selected.take(maxActiveLeagues).toSet().ifEmpty { recommended.take(maxActiveLeagues).toSet() }) }
    var query by remember { mutableStateOf("") }
    val visible = remember(leagueTeams, query) {
        leagueTeams.filterKeys { it.contains(query, true) || itTeamsCountryMatches(it, query, leagueTeams[it].orEmpty()) }
    }
    Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 16.dp, vertical = 18.dp)) {
        Text("WFM  /  WORLD SIMULATION", color = Green, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
        Text("Выбери активные\nчемпионаты", color = Color.White, fontSize = 29.sp, fontWeight = FontWeight.Black, lineHeight = 33.sp)
        Text("Выбранные лиги будут получать результаты каждого игрового тура. Остальной мир обновляется облегчённо в конце сезона. Для стабильной работы можно выбрать до 20 активных чемпионатов.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF14251D)), shape = RoundedCornerShape(14.dp)) {
            Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Public, null, tint = Green)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("${chosen.size} АКТИВНЫХ ЛИГ", color = Green, fontWeight = FontWeight.Black, fontSize = 13.sp)
                    Text("${leagueTeams.size} доступно • ${leagueTeams.values.sumOf { it.size }} клубов", color = Muted, fontSize = 10.sp)
                }
                TextButton(onClick = { chosen = recommended }) { Text("РЕКОМЕНД.", color = Green, fontSize = 9.sp) }
            }
        }
        Spacer(Modifier.height(9.dp))
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Поиск чемпионата") }, leadingIcon = { Icon(Icons.Default.Search, null) },
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Green, cursorColor = Green))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { chosen = leagueTeams.keys.take(maxActiveLeagues).toSet() }) { Text("ВЫБРАТЬ 20", color = Green, fontSize = 10.sp) }
            TextButton(onClick = { chosen = emptySet() }) { Text("СБРОСИТЬ", color = Muted, fontSize = 10.sp) }
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 10.dp)) {
            items(visible.keys.toList(), key = { it }) { league ->
                val teams = visible[league].orEmpty()
                val isSelected = league in chosen
                Card(colors = CardDefaults.cardColors(containerColor = if (isSelected) Color(0xFF1D3027) else Panel),
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().clickable {
                        if (isSelected) chosen = chosen - league
                        else if (chosen.size < maxActiveLeagues) chosen = chosen + league
                    }) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isSelected, onCheckedChange = { checked ->
                            if (checked && chosen.size < maxActiveLeagues) chosen = chosen + league
                            else if (!checked) chosen = chosen - league
                        }, enabled = isSelected || chosen.size < maxActiveLeagues,
                            colors = CheckboxDefaults.colors(checkedColor = Green, uncheckedColor = Muted))
                        Column(Modifier.weight(1f)) {
                            Text(league, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text("${teams.firstOrNull()?.country.orEmpty()} • ${teams.size} клубов", color = Muted, fontSize = 10.sp)
                        }
                        if (isSelected) Icon(Icons.Default.CheckCircle, null, tint = Green)
                    }
                }
            }
        }
        Button(onClick = { onContinue(chosen) }, enabled = chosen.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(54.dp), colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg),
            shape = RoundedCornerShape(14.dp)) {
            Text("ПРОДОЛЖИТЬ К ВЫБОРУ КЛУБА", fontWeight = FontWeight.Black)
            Spacer(Modifier.width(8.dp)); Icon(Icons.Default.ArrowForward, null)
        }
    }
}

private fun itTeamsCountryMatches(league: String, query: String, teams: List<Club>): Boolean =
    query.isNotBlank() && teams.any { it.country.contains(query, true) }

@Composable
fun MainMenu(onNewCareer: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF183B2D), Color(0xFF0D1713), Color(0xFF080D0B))))) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).background(Green, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.SportsSoccer, null, tint = Bg, modifier = Modifier.size(25.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("WORLD FOOTBALL", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                        Text("MANAGER", color = Green, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                    }
                }
                Spacer(Modifier.height(42.dp))
                Text("ТВОЯ ИГРА.\nТВОЯ ЭПОХА.", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Black, lineHeight = 42.sp)
                Text("Построй клуб. Создай легенду.\nНапиши историю футбола.", color = Muted, fontSize = 14.sp, lineHeight = 21.sp,
                    modifier = Modifier.padding(top = 12.dp))
                Spacer(Modifier.height(28.dp))
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF14251D)), shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("CAREER MODE", color = Green, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                            Spacer(Modifier.weight(1f)); Icon(Icons.Default.AutoAwesome, null, tint = Green)
                        }
                        Spacer(Modifier.height(16.dp))
                        Box(Modifier.fillMaxWidth().height(150.dp).background(
                            Brush.verticalGradient(listOf(Color(0xFF245A3D), Color(0xFF10251B))), RoundedCornerShape(17.dp)),
                            contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.Stadium, null, tint = Color(0xFFB7F5CB), modifier = Modifier.size(54.dp))
                                Spacer(Modifier.height(8.dp))
                                Text("THE WORLD IS YOURS", color = Color.White, fontWeight = FontWeight.Black, fontSize = 13.sp, letterSpacing = 2.sp)
                                Text("2027  •  GLOBAL FOOTBALL", color = Color(0xFFB7D9C4), fontSize = 9.sp, letterSpacing = 1.sp)
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("Начни с чистого листа", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("Выбери возраст и стиль тренера, затем лигу и клуб. Твой путь начинается здесь.",
                            color = Muted, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 5.dp))
                        Spacer(Modifier.height(18.dp))
                        Button(onClick = onNewCareer, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(15.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg)) {
                            Text("СОЗДАТЬ НОВУЮ КАРЬЕРУ", fontWeight = FontWeight.Black, letterSpacing = 0.6.sp)
                            Spacer(Modifier.width(8.dp)); Icon(Icons.Default.ArrowForward, null)
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(top = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("WFM  •  FOOTBALL MANAGEMENT SIMULATOR", color = Muted, fontSize = 9.sp, letterSpacing = 1.2.sp)
                Text("BUILD YOUR LEGACY", color = Green, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            }
        }
    }
}

@Composable
fun TrainerCreator(onSave: (Trainer) -> Unit) {
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var age by remember { mutableIntStateOf(28) }
    var nationality by remember { mutableStateOf("Германия") }
    var specialty by remember { mutableStateOf("Тактика") }
    var style by remember { mutableStateOf("Контроль мяча") }
    var archetype by remember { mutableStateOf("Современный") }
    var reputation by remember { mutableIntStateOf(50) }
    val specialties = listOf("Тактика", "Мотивация", "Развитие молодёжи", "Трансферы", "Физическая подготовка")
    val styles = listOf("Контроль мяча", "Высокий прессинг", "Контратаки", "Оборонительный футбол", "Прямой футбол")
    val looks = listOf("Современный", "Классический", "Молодой специалист", "Опытный ветеран")
    Column(Modifier.fillMaxSize().background(Bg).padding(20.dp)) {
        Spacer(Modifier.height(18.dp))
        Text("WFM  /  MANAGER PROFILE", color = Green, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
        Text("Создай своего\nглавного тренера", color = Color.White, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Black)
        Text("Выбери свою идентичность и стиль управления.", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(18.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(76.dp).background(Color(0xFF263B31), RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                            Text(((first.firstOrNull()?.toString() ?: "Т") + (last.firstOrNull()?.toString() ?: "Р")).uppercase(),
                                color = Green, fontSize = 25.sp, fontWeight = FontWeight.Black)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(archetype, color = Green, fontWeight = FontWeight.Bold)
                        Text("Предпросмотр тренера", color = Muted, fontSize = 11.sp)
                    }
                }
            }
            item {
                OutlinedTextField(first, { first = it }, Modifier.fillMaxWidth(), label = { Text("Имя") },
                    singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Green, cursorColor = Green))
            }
            item {
                OutlinedTextField(last, { last = it }, Modifier.fillMaxWidth(), label = { Text("Фамилия") },
                    singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Green, cursorColor = Green))
            }
            item {
                OutlinedTextField(nationality, { nationality = it }, Modifier.fillMaxWidth(), label = { Text("Национальность") },
                    singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Green, cursorColor = Green))
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("ВОЗРАСТ ТРЕНЕРА", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("$age ЛЕТ", color = Green, fontWeight = FontWeight.Black, fontSize = 18.sp)
                }
                Text("Начать карьеру можно уже в 18 лет.", color = Muted, fontSize = 10.sp)
                Slider(value = age.toFloat(), onValueChange = { age = it.toInt().coerceIn(18, 75) }, valueRange = 18f..75f,
                    steps = 56, colors = SliderDefaults.colors(thumbColor = Green, activeTrackColor = Green))
            }
            item { Text("ТРЕНЕРСКАЯ СПЕЦИАЛИЗАЦИЯ", color = Green, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            item {
                specialties.forEach { option ->
                    Row(Modifier.fillMaxWidth().clickable { specialty = option }.padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = specialty == option, onClick = { specialty = option },
                            colors = RadioButtonDefaults.colors(selectedColor = Green))
                        Text(option, color = Color.White, fontSize = 14.sp)
                    }
                }
            }
            item { Text("ФИРМЕННЫЙ СТИЛЬ ИГРЫ", color = Green, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            item {
                styles.forEach { option ->
                    Row(Modifier.fillMaxWidth().clickable { style = option }.padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = style == option, onClick = { style = option },
                            colors = RadioButtonDefaults.colors(selectedColor = Green))
                        Text(option, color = Color.White, fontSize = 14.sp)
                    }
                }
            }
            item { Text("СТАРТОВАЯ РЕПУТАЦИЯ", color = Green, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            item {
                Text("$reputation / 100", color = Color.White, fontWeight = FontWeight.Bold)
                Slider(value = reputation.toFloat(), onValueChange = { reputation = it.toInt() }, valueRange = 0f..100f,
                    steps = 9, colors = SliderDefaults.colors(thumbColor = Green, activeTrackColor = Green))
                Text(when { reputation < 30 -> "Неизвестный специалист"; reputation < 60 -> "Перспективный тренер"; reputation < 85 -> "Уважаемый тренер"; else -> "Мировая звезда" }, color = Muted, fontSize = 11.sp)
            }
            item { Text("ОБРАЗ ТРЕНЕРА", color = Green, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            item {
                looks.forEach { option ->
                    FilterChip(selected = archetype == option, onClick = { archetype = option },
                        label = { Text(option) }, colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF263B31), selectedLabelColor = Green))
                }
            }
        }
        Button(onClick = { onSave(Trainer(first.trim(), last.trim(), age, nationality.trim(), specialty, style, archetype, reputation)) },
            enabled = first.isNotBlank() && last.isNotBlank() && nationality.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg),
            shape = RoundedCornerShape(14.dp)) {
            Text("СОЗДАТЬ ТРЕНЕРА И НАЧАТЬ КАРЬЕРУ", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun TrainerProfileScreen(trainer: Trainer, onChange: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        SectionTitle("ПРОФИЛЬ ГЛАВНОГО ТРЕНЕРА")
        Spacer(Modifier.height(16.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(88.dp).background(Color(0xFF263B31), RoundedCornerShape(26.dp)), contentAlignment = Alignment.Center) {
                    Text((trainer.firstName.first().toString() + trainer.lastName.first().toString()).uppercase(),
                        color = Green, fontSize = 28.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.height(12.dp))
                Text("${trainer.firstName} ${trainer.lastName}", fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("${trainer.nationality} • ${trainer.age} лет", color = Muted)
                Divider(Modifier.padding(vertical = 16.dp), color = Color(0xFF2A3933))
                ProfileLine("Специализация", trainer.specialty)
                ProfileLine("Стиль игры", trainer.style)
                ProfileLine("Образ", trainer.archetype)
                ProfileLine("Репутация", "${trainer.reputation} / 100")
                LinearProgressIndicator(progress = { trainer.reputation / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), color = Green, trackColor = Color(0xFF2A3933))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("Профиль тренера хранится на устройстве и будет доступен после перезапуска игры.", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = onChange, modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Text("СОЗДАТЬ ДРУГОГО ТРЕНЕРА", color = Green)
        }
    }
}

@Composable
fun ProfileLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted, fontSize = 13.sp)
        Text(value, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Header(club: Club, week: Int, trainer: Trainer) {
    Row(Modifier.fillMaxWidth().background(
        Brush.horizontalGradient(listOf(Color(0xFF1C3A2C), Panel, Bg))
    ).padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).background(Color(0xFF2A4B37), RoundedCornerShape(15.dp)),
            contentAlignment = Alignment.Center) {
            Text(club.name.split(" ").take(2).mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase(),
                color = Green, fontWeight = FontWeight.Black, fontSize = 16.sp)
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text("WORLD FOOTBALL MANAGER", color = Green, fontSize = 8.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
            Text(club.name, fontSize = 18.sp, fontWeight = FontWeight.Black, maxLines = 1)
            Text("${trainer.firstName} ${trainer.lastName}  •  Тур $week", color = Muted, fontSize = 10.sp, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("2027", color = Color.White, fontWeight = FontWeight.Black, fontSize = 14.sp)
            Text("СЕЗОН", color = Muted, fontSize = 8.sp, letterSpacing = 1.sp)
        }
    }
}

@Composable
fun ClubPicker(onSelect: (Club) -> Unit) {
    var query by remember { mutableStateOf("") }
    var selectedLeague by remember { mutableStateOf("Все лиги") }
    var leagueExpanded by remember { mutableStateOf(false) }
    val leagues = remember(clubs) { listOf("Все лиги") + clubs.map { it.league }.filter { it.isNotBlank() }.distinct().sorted() }
    val filtered = remember(query, selectedLeague, clubs) {
        clubs.filter { c -> (selectedLeague == "Все лиги" || c.league == selectedLeague) &&
            (query.isBlank() || c.name.contains(query, true) || c.country.contains(query, true) || c.league.contains(query, true)) }
    }
    Column(Modifier.fillMaxSize().background(Bg)) {
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF183B2D), Color(0xFF101A17), Bg)))
            .padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 22.dp)) {
            Text("WFM  /  НОВАЯ КАРЬЕРА", color = Green, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
            Spacer(Modifier.height(12.dp))
            Text("Выбери свою\nфутбольную лигу.", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black, lineHeight = 34.sp)
            Spacer(Modifier.height(8.dp))
            Text("Начни путь с любого уровня — от мировых грандов до небольших клубов.", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniInfo("ЛИГИ", (leagues.size - 1).toString()); MiniInfo("КЛУБЫ", clubs.size.toString()); MiniInfo("МИР", "2027")
            }
        }
        Column(Modifier.padding(horizontal = 16.dp).weight(1f)) {
            Spacer(Modifier.height(12.dp))
            Text("1. ВЫБЕРИ ЛИГУ", color = Green, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.4.sp)
            Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().clickable { leagueExpanded = true }) {
                    Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.EmojiEvents, null, tint = Green); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(selectedLeague, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(if (selectedLeague == "Все лиги") "Показать весь футбольный мир" else "${filtered.size} клубов в выбранной лиге", color = Muted, fontSize = 10.sp)
                        }
                        Icon(Icons.Default.ExpandMore, null, tint = Green)
                    }
                }
                DropdownMenu(expanded = leagueExpanded, onDismissRequest = { leagueExpanded = false },
                    modifier = Modifier.heightIn(max = 360.dp).background(Panel)) {
                    leagues.forEach { league -> DropdownMenuItem(text = { Text(league, color = if (league == selectedLeague) Green else Color.White) },
                        onClick = { selectedLeague = league; leagueExpanded = false }) }
                }
            }
            Spacer(Modifier.height(15.dp))
            Text("2. ВЫБЕРИ КЛУБ", color = Green, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.4.sp)
            OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                placeholder = { Text("Поиск клуба или страны") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true, shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Green, unfocusedBorderColor = Color(0xFF314139),
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Green))
            Spacer(Modifier.height(10.dp))
            Text("${filtered.size} ДОСТУПНЫХ КЛУБОВ", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
                items(filtered, key = { it.id }) { club ->
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(15.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onSelect(club) }) {
                        Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).background(Color(0xFF233B30), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                                Text(club.name.split(" ").take(2).mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase(),
                                    color = Green, fontWeight = FontWeight.Black, fontSize = 14.sp)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(club.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                                Text("${club.country}  •  ${club.league}", color = Muted, fontSize = 10.sp, maxLines = 1)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(club.rating.toString(), color = Green, fontWeight = FontWeight.Black, fontSize = 18.sp)
                                Text("СИЛА", color = Muted, fontSize = 8.sp, letterSpacing = 1.sp)
                            }
                            Spacer(Modifier.width(5.dp)); Icon(Icons.Default.ChevronRight, null, tint = Muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniInfo(label: String, value: String) {
    Column(Modifier.background(Color(0x332D7755), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black)
        Text(label, color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}

@Composable
fun SectionTitle(title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).height(17.dp).background(Green, RoundedCornerShape(3.dp)))
        Spacer(Modifier.width(9.dp))
        Text(title, color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp, letterSpacing = 1.1.sp)
    }
}

@Composable
fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Color(0xFF17221E)),
        shape = RoundedCornerShape(15.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF293B31))) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 13.dp)) {
            Text(value, fontSize = 21.sp, fontWeight = FontWeight.Black, color = Green, maxLines = 1)
            Spacer(Modifier.height(3.dp))
            Text(label.uppercase(), color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
        }
    }
}

@Composable
fun ClubHome(
    club: Club, points: Int, wins: Int, draws: Int, losses: Int, result: String, morale: Int,
    matchEvents: List<String>, trainerName: String, week: Int, season: Int, onPlay: () -> Unit
) {
    val opponent = LeagueEngine.opponentFor(club, week)
    val fixture = LeagueEngine.fixtureFor(club, week)
    val isHome = fixture?.home == club.name
    val totalMatches = (ClubDatabase.clubs.count { it.league == club.league } - 1).coerceAtLeast(1) * 2
    val played = wins + draws + losses
    Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(15.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("WORLD FOOTBALL MANAGER  /  CAREER", color = Green, fontSize = 8.sp,
                    fontWeight = FontWeight.Black, letterSpacing = 1.4.sp)
                Text("Панель клуба", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
            }
            Box(Modifier.size(42.dp).background(Color(0xFF20392B), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Default.EmojiEvents, null, tint = Green, modifier = Modifier.size(23.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().background(
                Brush.linearGradient(listOf(Color(0xFF294832), Color(0xFF17251F), Color(0xFF101A17)))
            ).padding(17.dp)) {
                Column {
                    Text("СЕЗОН $season  •  ТУР ${week.coerceAtMost(totalMatches)} / $totalMatches",
                        color = Color(0xFFD4F0C0), fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 1.1.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(club.name, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black, maxLines = 2)
                    Text("${club.country}  •  ${club.league}", color = Color(0xFFC5D5C9), fontSize = 11.sp)
                    if (club.stadiumName.isNotBlank()) {
                        Spacer(Modifier.height(5.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.LocationOn, null, tint = Green, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(club.stadiumName, color = Color(0xFFC5D5C9), fontSize = 9.sp)
                            if (club.stadiumCapacity > 0) Text(" • ${club.stadiumCapacity} мест", color = Color(0xFFC5D5C9), fontSize = 9.sp)
                        }
                    }
                    Spacer(Modifier.height(15.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatCard("Очки", points.toString(), Modifier.weight(1f))
                        StatCard("Мораль", "$morale%", Modifier.weight(1f))
                        StatCard("Бюджет", "€${club.budget}м", Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(Modifier.height(15.dp))
        SectionTitle("СЛЕДУЮЩИЙ МАТЧ")
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(17.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isHome) "ДОМА" else "В ГОСТЯХ", color = Green, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 1.1.sp)
                    Spacer(Modifier.weight(1f))
                    Text("ТУР $week", color = Muted, fontSize = 9.sp)
                }
                Spacer(Modifier.height(9.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(club.name, color = Green, fontWeight = FontWeight.Black, fontSize = 14.sp, maxLines = 2)
                        Text(if (isHome) "Хозяева поля" else "Гости", color = Muted, fontSize = 9.sp)
                    }
                    Box(Modifier.padding(horizontal = 10.dp).background(Color(0xFF263B31), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 7.dp)) {
                        Text("VS", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text(opponent, color = Color.White, fontWeight = FontWeight.Black, fontSize = 14.sp, maxLines = 2, textAlign = TextAlign.End)
                        Text(if (isHome) "Гости" else "Хозяева поля", color = Muted, fontSize = 9.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(15.dp))
        SectionTitle("РЕЗУЛЬТАТЫ СЕЗОНА")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Победы", wins.toString(), Modifier.weight(1f))
            StatCard("Ничьи", draws.toString(), Modifier.weight(1f))
            StatCard("Поражения", losses.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(13.dp)) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Прогресс чемпионата", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("$played / $totalMatches матчей", color = Muted, fontSize = 9.sp)
                }
                Spacer(Modifier.height(7.dp))
                LinearProgressIndicator(
                    progress = { (played.toFloat() / totalMatches.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp), color = Green, trackColor = Color(0xFF34413B)
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        SectionTitle("ПОСЛЕДНИЙ РЕЗУЛЬТАТ")
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(13.dp), modifier = Modifier.fillMaxWidth()) {
            Text(result, Modifier.padding(14.dp), color = Color.White, fontSize = 11.sp)
        }
        if (matchEvents.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SectionTitle("ХРОНОЛОГИЯ ПОСЛЕДНЕГО МАТЧА")
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    matchEvents.take(30).forEach { event ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(event.substringBefore(" •"), color = Green, fontWeight = FontWeight.Bold, fontSize = 10.sp, modifier = Modifier.width(38.dp))
                            Text(event.substringAfter(" •", event), color = Color.White, fontSize = 10.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(13.dp))
        Button(onClick = onPlay, modifier = Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg), shape = RoundedCornerShape(15.dp)) {
            Icon(Icons.Default.SportsSoccer, null)
            Spacer(Modifier.width(8.dp))
            Text("ПРОВЕСТИ СЛЕДУЮЩИЙ МАТЧ", fontWeight = FontWeight.Black, fontSize = 11.sp)
        }
        Text("Результаты и статистика рассчитываются игровым симулятором WFM.", color = Muted, fontSize = 9.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
    }
}

@Composable
fun SquadScreen(
    players: List<CareerPlayer>,
    selectedIds: Set<String>,
    onToggleStarting: (CareerPlayer) -> Unit,
    onRenew: (CareerPlayer) -> Boolean
) {
    var contractMessage by remember { mutableStateOf("") }
    val injured = players.count { it.injuryWeeks > 0 }
    val unavailable = players.count { it.injuryWeeks > 0 || it.suspensionWeeks > 0 }
    val ordered = players.sortedWith(compareBy<CareerPlayer> {
        when (it.position) {
            "ВР" -> 0
            "ЦЗ", "ЛЗ", "ПЗ" -> 1
            "ОП", "ЦП", "АП" -> 2
            "ЛВ", "ПВ", "НП" -> 3
            else -> 4
        }
    }.thenByDescending { it.rating })

    Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 15.dp, vertical = 13.dp)) {
        Text("WFM  /  FIRST TEAM", color = Green, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 1.8.sp)
        Text("Первая команда", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
        Text("Управляй составом, формой и контрактами футболистов.", color = Muted, fontSize = 10.sp)
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17251F)), shape = RoundedCornerShape(17.dp), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("СОСТАВ", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    Text("${players.size}/30", color = Green, fontSize = 20.sp, fontWeight = FontWeight.Black)
                }
                Column(Modifier.weight(1f)) {
                    Text("СТАРТОВЫЙ XI", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    Text("${selectedIds.size}/11", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
                }
                Column(Modifier.weight(1f)) {
                    Text("НЕДОСТУПНЫ", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    Text(unavailable.toString(), color = if (unavailable > 0) Color(0xFFFFA59C) else Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
                }
            }
        }
        if (contractMessage.isNotBlank()) Text(contractMessage, color = Green, fontSize = 10.sp, modifier = Modifier.padding(vertical = 7.dp))
        Spacer(Modifier.height(9.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("ЗАЯВКА КОМАНДЫ")
            Spacer(Modifier.weight(1f))
            Text("${players.size - injured} доступны", color = Muted, fontSize = 9.sp)
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(ordered, key = { it.id }) { player ->
                val isUnavailable = player.injuryWeeks > 0 || player.suspensionWeeks > 0
                val isStarter = player.id in selectedIds
                Card(colors = CardDefaults.cardColors(containerColor = if (isStarter) Color(0xFF1C2C24) else Panel),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (isStarter) Color(0xFF456B42) else Color(0xFF26333E))) {
                    Column(Modifier.fillMaxWidth().padding(11.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(42.dp).background(Color(0xFF263B31), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                Text(player.position, color = Green, fontWeight = FontWeight.Black, fontSize = 11.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(player.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                                Text("${player.age} лет • Контракт: ${player.contractYears} г. • €${player.wageK}к/нед.", color = Muted, fontSize = 9.sp, maxLines = 1)
                                if (isUnavailable) Text(if (player.injuryWeeks > 0) "Травма: ещё ${player.injuryWeeks} тур." else "Дисквалификация: ${player.suspensionWeeks} матч.",
                                    color = Color(0xFFFFA59C), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(player.rating.toString(), color = Green, fontSize = 20.sp, fontWeight = FontWeight.Black)
                                Text("РЕЙТИНГ", color = Muted, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("ФОРМА", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(8.dp))
                            LinearProgressIndicator(progress = { (player.fitness / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.weight(1f).height(5.dp),
                                color = if (player.fitness < 60) Color(0xFFFFA59C) else Green, trackColor = Color(0xFF34413B))
                            Spacer(Modifier.width(7.dp))
                            Text("${player.fitness}%", color = Color.White, fontSize = 9.sp)
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("€${player.valueM}м", color = Green, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.weight(1f))
                            if (player.contractYears <= 2 && player.contractYears >= 0) {
                                TextButton(onClick = {
                                    contractMessage = if (onRenew(player)) "${player.name}: контракт продлён на 3 года."
                                    else "Недостаточно места в зарплатном бюджете."
                                }) { Text("ПРОДЛИТЬ", color = Green, fontSize = 9.sp, fontWeight = FontWeight.Bold) }
                            }
                            Button(onClick = { onToggleStarting(player) },
                                enabled = !isUnavailable && (isStarter || selectedIds.size < 11),
                                shape = RoundedCornerShape(9.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isStarter) Color(0xFF334B35) else Green,
                                    contentColor = if (isStarter) Green else Bg,
                                    disabledContainerColor = Color(0xFF303A36), disabledContentColor = Muted
                                )) {
                                Text(if (isStarter) "В ОСНОВЕ ✓" else "В ОСНОВУ", fontSize = 9.sp, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                }
            }
        }
        Text("Состав и развитие игроков сохраняются автоматически после игровых действий.", color = Muted,
            fontSize = 9.sp, modifier = Modifier.padding(top = 7.dp))
    }
}

@Composable
fun HistoryScreen(history: List<String>, currentSeason: Int, clubName: String) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        SectionTitle("ИСТОРИЯ КАРЬЕРЫ")
        Text("$clubName • Текущий сезон $currentSeason", color = Muted, fontSize = 11.sp)
        Spacer(Modifier.height(10.dp))
        if (history.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                Text("Первый сезон ещё продолжается. Итоги и достижения будут появляться здесь после завершения каждого чемпионата.",
                    color = Muted, modifier = Modifier.padding(16.dp), fontSize = 12.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(history.asReversed()) { entry ->
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(12.dp)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.EmojiEvents, null, tint = Green)
                            Spacer(Modifier.width(10.dp))
                            Text(entry, color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        Text("Сохраняются последние 30 завершённых сезонов этой карьеры.", color = Muted, fontSize = 10.sp)
    }
}

@Composable
fun CalendarScreen(club: Club, week: Int, season: Int, seasonRounds: Int, cups: List<CupState>) {
    val currentRound = week.coerceIn(1, seasonRounds.coerceAtLeast(1))
    val day = SeasonCalendarEngine.matchday(club, currentRound, seasonRounds, cups)
    val userFixture = day.fixtures.firstOrNull { it.home == club.name || it.away == club.name }
    Column(Modifier.fillMaxSize().background(Bg).padding(16.dp)) {
        Text("WFM  /  SEASON PLANNER", color = Green, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 1.8.sp)
        Text("Календарь сезона", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
        Text("Сезон $season • Тур $currentRound из $seasonRounds", color = Muted, fontSize = 11.sp)
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17251F)),
            shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Text("СЛЕДУЮЩИЙ МАТЧ", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                if (userFixture != null) {
                    Row(Modifier.fillMaxWidth().padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(userFixture.home, color = if (userFixture.home == club.name) Green else Color.White,
                                fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                            Text("Хозяева", color = Muted, fontSize = 9.sp)
                        }
                        Text("VS", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Black)
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text(userFixture.away, color = if (userFixture.away == club.name) Green else Color.White,
                                fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                            Text("Гости", color = Muted, fontSize = 9.sp)
                        }
                    }
                } else {
                    Text("Матчей не найдено для этого тура", color = Muted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(10.dp))
                Text("Все матчи тура • ${day.fixtures.size}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(12.dp))
        SectionTitle("МАТЧИ ЧЕМПИОНАТА")
        Spacer(Modifier.height(7.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(day.fixtures) { fixture ->
                val isUser = fixture.home == club.name || fixture.away == club.name
                Card(colors = CardDefaults.cardColors(containerColor = if (isUser) Color(0xFF20372B) else Panel),
                    shape = RoundedCornerShape(11.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(fixture.home, color = if (fixture.home == club.name) Green else Color.White,
                            fontSize = 10.sp, fontWeight = if (isUser) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.weight(1f), maxLines = 2)
                        Text("—", color = Muted, fontSize = 11.sp)
                        Text(fixture.away, color = if (fixture.away == club.name) Green else Color.White,
                            fontSize = 10.sp, fontWeight = if (isUser) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.weight(1f), maxLines = 2, textAlign = TextAlign.End)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        SectionTitle("КУБКОВЫЙ КАЛЕНДАРЬ")
        cups.forEach { cup ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(cup.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(SeasonCalendarEngine.nextCupRoundLabel(cup), color = Muted, fontSize = 9.sp)
                }
                Text(if (cup.champion.isNotBlank()) "ЗАВЕРШЁН" else "ТУР ${cup.round}", color = Green,
                    fontSize = 9.sp, fontWeight = FontWeight.Black)
            }
        }
        Text("Кубковые раунды автоматически продвигаются по календарю карьеры. Результаты симулируются игровым движком.",
            color = Muted, fontSize = 9.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
fun CupScreen(cups: List<CupState>, season: Int, onPlayRound: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        SectionTitle("КУБКИ И МЕЖДУНАРОДНЫЕ ТУРНИРЫ")
        Text("Сезон $season • Турниры с олимпийской системой", color = Muted, fontSize = 11.sp)
        Spacer(Modifier.height(10.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(cups, key = { it.id }) { cup ->
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(cup.name, color = Green, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        if (cup.champion.isNotBlank()) {
                            Text("ПОБЕДИТЕЛЬ: ${cup.champion}", color = Green, fontWeight = FontWeight.Bold)
                        } else {
                            val stage = when (cup.teams.size) {
                                in 33..64 -> "1/32 финала"
                                in 17..32 -> "1/16 финала"
                                in 9..16 -> "1/8 финала"
                                in 5..8 -> "1/4 финала"
                                in 3..4 -> "1/2 финала"
                                else -> "Финал"
                            }
                            Text("$stage • Осталось команд: ${cup.teams.size}", color = Muted, fontSize = 11.sp)
                            Text("Следующие пары:", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            cup.teams.chunked(2).take(8).forEach { pair ->
                                if (pair.size == 2) Text("${pair[0]} — ${pair[1]}", color = Muted, fontSize = 11.sp)
                            }
                            if (cup.teams.size > 16) {
                                Text("И ещё ${cup.teams.size / 2 - 8} пар в этом раунде", color = Muted, fontSize = 10.sp)
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(Modifier.fillMaxWidth().background(Color(0xFF20372B), RoundedCornerShape(10.dp)).padding(11.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.EventAvailable, null, tint = Green, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Раунд будет автоматически сыгран в назначенный игровой тур.",
                                    color = Color(0xFFD8F6C1), fontSize = 10.sp, modifier = Modifier.weight(1f))
                            }
                        }
                        if (cup.history.isNotEmpty()) {
                            Divider(Modifier.padding(vertical = 8.dp), color = Color(0xFF2A3933))
                            Text("ИСТОРИЯ ТУРНИРА", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            cup.history.takeLast(3).reversed().forEach { result ->
                                Text(result, color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
            }
        }
        Text("Сетка и результаты — игровая симуляция, а не официальный календарь или результаты реальных соревнований.", color = Muted, fontSize = 10.sp)
    }
}

@Composable
fun AcademyScreen(
    players: List<AcademyPlayer>,
    firstTeamSize: Int,
    message: String,
    onTrain: (AcademyPlayer) -> Unit,
    onPromote: (AcademyPlayer) -> Unit
) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        SectionTitle("МОЛОДЁЖНАЯ АКАДЕМИЯ")
        Text("Юношеский состав • ${players.size} игроков", color = Muted, fontSize = 12.sp)
        Text("Реальные игроки 15–18 лет из встроенной базы клубных заявок. Потенциал — игровая оценка WFM.", color = Muted, fontSize = 10.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Игроков академии", players.size.toString(), Modifier.weight(1f))
            StatCard("Первая команда", "$firstTeamSize/30", Modifier.weight(1f))
        }
        if (message.isNotBlank()) {
            Text(message, color = Green, fontSize = 11.sp, modifier = Modifier.padding(vertical = 7.dp))
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(players, key = { it.id }) { player ->
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(13.dp)) {
                    Column(Modifier.fillMaxWidth().padding(13.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(38.dp).background(Color(0xFF263B31), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                Text(player.position, color = Green, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(player.name, fontWeight = FontWeight.SemiBold)
                                Text("${player.age} лет • Оценочный потенциал ${player.potential}", color = Muted, fontSize = 10.sp)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(player.rating.toString(), color = Green, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                Text("Рейтинг", color = Muted, fontSize = 9.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { (player.trainingPoints / 3f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(5.dp),
                            color = Green, trackColor = Color(0xFF2A3933)
                        )
                        Text("Прогресс тренировки: ${player.trainingPoints}/3", color = Muted, fontSize = 10.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { onTrain(player) }, modifier = Modifier.weight(1f)) {
                                Text("ТРЕНИРОВАТЬ", color = Green, fontSize = 10.sp)
                            }
                            Button(
                                onClick = { onPromote(player) },
                                enabled = firstTeamSize < 30,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg)
                            ) {
                                Text("В ОСНОВУ", fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TacticsScreen(
    formation: String,
    squad: List<CareerPlayer>,
    assignments: Map<String, String>,
    onAssignment: (Map<String, String>) -> Unit,
    mentality: String,
    pressing: String,
    tempo: String,
    onFormation: (String) -> Unit,
    onMentality: (String) -> Unit,
    onPressing: (String) -> Unit,
    onTempo: (String) -> Unit
) {
    val slots = FormationEngine.slots(formation)
    val byId = squad.associateBy { it.id }
    val fit = FormationEngine.positionalFit(squad, assignments, formation)
    val goalkeeper = slots.filter { it.key == "GK" }
    val defenders = slots.filter { it.key in setOf("LB", "CB1", "CB2", "CB3", "RB") }
    val attackers = slots.filter { it.key in setOf("LW", "RW", "ST1", "ST2") }
    val midfield = slots.filter { it !in goalkeeper && it !in defenders && it !in attackers }
    val rows = listOf(goalkeeper, defenders, midfield, attackers).filter { it.isNotEmpty() }

    Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(15.dp)) {
        Text("WFM  /  TACTICAL LAB", color = Green, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 1.8.sp)
        Text("Тактический центр", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
        Text("Схема, стартовый состав и стиль игры.", color = Muted, fontSize = 10.sp)
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17251F)), shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Text("ВЫБОР ФОРМАЦИИ", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Black, letterSpacing = 1.1.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("4-3-3", "4-2-3-1", "4-4-2").forEach { shape ->
                        FilterChip(selected = formation == shape, onClick = { onFormation(shape) },
                            label = { Text(shape, fontSize = 10.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF314A34), selectedLabelColor = Green))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("3-5-2", "5-3-2").forEach { shape ->
                        FilterChip(selected = formation == shape, onClick = { onFormation(shape) },
                            label = { Text(shape, fontSize = 10.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF314A34), selectedLabelColor = Green))
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("СТАРТОВЫЕ 11")
            Spacer(Modifier.weight(1f))
            Text("${assignments.size}/11 • Fit ${if (fit > 0) "+$fit" else fit}",
                color = if (fit >= 0) Green else Color(0xFFFFB28B), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF163A2B)),
            shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 13.dp, horizontal = 7.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("ПОЛЕ • ${formation}", color = Color(0xFFCBE6D0), fontSize = 8.sp,
                    fontWeight = FontWeight.Black, letterSpacing = 1.3.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally))
                rows.forEachIndexed { rowIndex, row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically) {
                        row.forEach { slot ->
                            var expanded by remember(slot.key, formation) { mutableStateOf(false) }
                            val chosen = byId[assignments[slot.key]]
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(42.dp).background(
                                        if (chosen != null) Color(0xFFB7F36B) else Color(0xFF244C39),
                                        RoundedCornerShape(50)).clickable { expanded = true },
                                        contentAlignment = Alignment.Center) {
                                        Text(chosen?.name?.take(1)?.uppercase() ?: "+",
                                            color = if (chosen != null) Color(0xFF122016) else Green,
                                            fontSize = 17.sp, fontWeight = FontWeight.Black)
                                    }
                                    Text(chosen?.name?.substringBefore(" ") ?: slot.label,
                                        color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold,
                                        maxLines = 1)
                                    Text(chosen?.rating?.toString() ?: slot.key,
                                        color = Color(0xFFB8D1BF), fontSize = 8.sp)
                                }
                                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                    squad.filter { it.injuryWeeks == 0 && it.suspensionWeeks == 0 &&
                                        (it.id !in assignments.values || it.id == assignments[slot.key]) }
                                        .sortedWith(compareByDescending<CareerPlayer> { it.position in slot.accepted }
                                            .thenByDescending { it.rating })
                                        .forEach { player ->
                                            DropdownMenuItem(
                                                text = { Text("${player.name} • ${player.position} • ${player.rating}") },
                                                onClick = { onAssignment(assignments + (slot.key to player.id)); expanded = false }
                                            )
                                        }
                                }
                            }
                        }
                    }
                    if (rowIndex < rows.lastIndex) {
                        Divider(color = Color(0xFF47745A).copy(alpha = 0.55f), modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
                Text("Нажми на игрока на поле, чтобы заменить его. Недоступные футболисты не отображаются.",
                    color = Color(0xFFCBE6D0), fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
        Spacer(Modifier.height(13.dp))
        SectionTitle("ПЛАН НА МАТЧ")
        TacticalChoice("МЕНТАЛИТЕТ", mentality, listOf("Оборонительный", "Сбалансированная", "Атакующий"), onMentality)
        TacticalChoice("ИНТЕНСИВНОСТЬ ПРЕССИНГА", pressing, listOf("Низкий", "Средний", "Высокий"), onPressing)
        TacticalChoice("ТЕМП ИГРЫ", tempo, listOf("Медленный", "Стандартный", "Высокий"), onTempo)
        Spacer(Modifier.height(10.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17251F)), shape = RoundedCornerShape(13.dp)) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Info, null, tint = Green, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(9.dp))
                Text("Высокий прессинг и темп усиливают давление, но быстрее расходуют физическую форму. Тактика влияет на владение, удары и ожидаемую результативность.",
                    color = Muted, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun TacticalChoice(title: String, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Text(title, color = Green, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            options.forEach { option ->
                FilterChip(
                    selected = selected == option,
                    onClick = { onSelect(option) },
                    label = { Text(option, fontSize = 10.sp) },
                    modifier = Modifier.weight(1f),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF263B31),
                        selectedLabelColor = Green
                    )
                )
            }
        }
    }
}

@Composable
fun FinanceScreen(club: Club, budgetM: Int, wageBillK: Int, wageLimitK: Int, squadSize: Int) {
    val usage = (wageBillK.toFloat() / wageLimitK.coerceAtLeast(1)).coerceIn(0f, 1f)
    val percentage = wageBillK * 100 / wageLimitK.coerceAtLeast(1)
    Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(15.dp)) {
        Text("WFM  /  CLUB FINANCE", color = Green, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 1.8.sp)
        Text("Финансовый центр", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
        Text("${club.name} • бюджет и зарплатная ведомость", color = Muted, fontSize = 10.sp)
        Spacer(Modifier.height(13.dp))
        Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().background(
                Brush.linearGradient(listOf(Color(0xFF294832), Color(0xFF17251F), Color(0xFF101A17)))
            ).padding(17.dp)) {
                Column {
                    Text("ДОСТУПНЫЙ ТРАНСФЕРНЫЙ ФОНД", color = Color(0xFFD4F0C0), fontSize = 9.sp,
                        fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
                    Spacer(Modifier.height(5.dp))
                    Text("€$budgetM млн", color = Green, fontSize = 31.sp, fontWeight = FontWeight.Black)
                    Text("Деньги доступны для трансферов и формирования состава.", color = Color(0xFFC5D5C9), fontSize = 10.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Зарплаты / нед.", "€${wageBillK}к", Modifier.weight(1f))
            StatCard("Игроки", squadSize.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("Лимит / нед.", "€${wageLimitK}к", Modifier.weight(1f))
            StatCard("Свободный лимит", "€${(wageLimitK - wageBillK).coerceAtLeast(0)}к", Modifier.weight(1f))
        }
        Spacer(Modifier.height(15.dp))
        SectionTitle("ЗАРПЛАТНАЯ ВЕДОМОСТЬ")
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Использование лимита", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text("Текущие расходы клуба", color = Muted, fontSize = 9.sp)
                    }
                    Text("$percentage%", color = if (percentage > 100) Color(0xFFFF8B80) else Green,
                        fontSize = 22.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(progress = { usage }, modifier = Modifier.fillMaxWidth().height(9.dp),
                    color = if (percentage > 100) Color(0xFFFF8B80) else Green, trackColor = Color(0xFF34413B))
                Spacer(Modifier.height(9.dp))
                Text(if (percentage > 100) "Превышен лимит зарплат. Продай игроков или сократи расходы."
                    else "Зарплатный бюджет находится под контролем.",
                    color = if (percentage > 100) Color(0xFFFFA59C) else Muted, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(13.dp))
        SectionTitle("ФИНАНСОВАЯ СТРАТЕГИЯ")
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AccountBalanceWallet, null, tint = Green, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Следи за зарплатами перед подписанием новых контрактов.", color = Color.White, fontSize = 10.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Groups, null, tint = Green, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Размер первой команды ограничен 30 футболистами.", color = Color.White, fontSize = 10.sp)
                }
            }
        }
        Text("Бюджет, стоимость игроков и зарплаты — игровые балансные значения WFM, а не реальные финансовые данные клубов.",
            color = Muted, fontSize = 9.sp, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
fun LeagueScreen(club: Club, standings: List<StandingRow>, week: Int) {
    val teams = ClubDatabase.clubs.filter { it.league == club.league }.map { it.name }
    val nextOpponent = LeagueEngine.opponentFor(club, week)
    val table = standings.ifEmpty { LeagueEngine.initial(teams) }
    val userPosition = table.indexOfFirst { it.team == club.name }.let { if (it >= 0) it + 1 else 0 }
    val userRow = table.firstOrNull { it.team == club.name }
    val totalRounds = (teams.size - 1).coerceAtLeast(1) * 2
    Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 15.dp, vertical = 13.dp)) {
        Text("WFM  /  COMPETITION CENTER", color = Green, fontSize = 9.sp,
            fontWeight = FontWeight.Black, letterSpacing = 1.8.sp)
        Text("Турнирная таблица", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
        Text("${club.country} • ${club.league}", color = Muted, fontSize = 10.sp)
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17251F)),
            shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(13.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("ТЕКУЩИЙ ТУР", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                        Text("${(week - 1).coerceAtLeast(0)} / $totalRounds", color = Green, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("ВАША ПОЗИЦИЯ", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                        Text(if (userPosition > 0) "#$userPosition" else "—", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    }
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { ((week - 1).toFloat() / totalRounds.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(5.dp), color = Green, trackColor = Color(0xFF34413B))
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SportsSoccer, null, tint = Green, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Следующий соперник: $nextOpponent", color = Color.White, fontSize = 11.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("#", Modifier.width(28.dp), color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text("КЛУБ", Modifier.weight(1f), color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text("И", Modifier.width(21.dp), color = Muted, fontSize = 9.sp)
            Text("В", Modifier.width(21.dp), color = Muted, fontSize = 9.sp)
            Text("Н", Modifier.width(21.dp), color = Muted, fontSize = 9.sp)
            Text("П", Modifier.width(21.dp), color = Muted, fontSize = 9.sp)
            Text("РМ", Modifier.width(29.dp), color = Muted, fontSize = 9.sp)
            Text("О", Modifier.width(25.dp), color = Green, fontSize = 9.sp, fontWeight = FontWeight.Black)
        }
        Divider(color = Color(0xFF34413B))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(table, key = { it.team }) { row ->
                val position = table.indexOf(row) + 1
                val isUser = row.team == club.name
                Row(Modifier.fillMaxWidth()
                    .background(if (isUser) Color(0xFF20392B) else Panel, RoundedCornerShape(9.dp))
                    .padding(horizontal = 8.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(position.toString(), Modifier.width(28.dp),
                        color = if (isUser) Green else Muted, fontSize = 10.sp, fontWeight = FontWeight.Black)
                    Text(row.team, Modifier.weight(1f), color = if (isUser) Green else Color.White,
                        fontSize = 10.sp, fontWeight = if (isUser) FontWeight.Black else FontWeight.Medium, maxLines = 1)
                    Text(row.played.toString(), Modifier.width(21.dp), color = Color.White, fontSize = 10.sp)
                    Text(row.wins.toString(), Modifier.width(21.dp), color = Color.White, fontSize = 10.sp)
                    Text(row.draws.toString(), Modifier.width(21.dp), color = Color.White, fontSize = 10.sp)
                    Text(row.losses.toString(), Modifier.width(21.dp), color = Color.White, fontSize = 10.sp)
                    Text(if (row.played == 0) "0" else "${if (row.goalDifference > 0) "+" else ""}${row.goalDifference}",
                        Modifier.width(29.dp), color = Muted, fontSize = 10.sp)
                    Text(row.points.toString(), Modifier.width(25.dp), color = if (isUser) Green else Color.White,
                        fontWeight = FontWeight.Black, fontSize = 11.sp)
                }
            }
        }
        if (userRow != null) {
            Spacer(Modifier.height(7.dp))
            Text("Ваш клуб: ${userRow.points} очков • ${userRow.wins} побед • ${userRow.goalDifference} разница мячей.",
                color = Green, fontSize = 9.sp)
        }
        Text("Таблица и результаты рассчитываются игровым симулятором WFM, а не являются официальной статистикой соревнований.",
            color = Muted, fontSize = 9.sp, modifier = Modifier.padding(top = 5.dp))
    }
}

@Composable
fun TransferScreen(
    squad: List<CareerPlayer>, market: List<CareerPlayer>, budgetM: Int, wageBillK: Int, wageLimitK: Int,
    week: Int, seasonRounds: Int,
    onBuy: (CareerPlayer, Int) -> Boolean, onSell: (CareerPlayer) -> Unit,
    scoutPlayers: List<ScoutPlayer>, onScoutSearch: (String) -> Unit,
    watchlist: Set<String>, onWatch: (ScoutPlayer) -> Unit
) {
    var selected by remember { mutableStateOf("Рынок") }
    var message by remember { mutableStateOf("") }
    var scoutQuery by remember { mutableStateOf("") }
    var negotiatingPlayer by remember { mutableStateOf<CareerPlayer?>(null) }
    var offerFee by remember(negotiatingPlayer?.id) { mutableIntStateOf(negotiatingPlayer?.valueM ?: 0) }
    var offerWage by remember(negotiatingPlayer?.id) { mutableIntStateOf(negotiatingPlayer?.wageK ?: 0) }
    var contractYears by remember(negotiatingPlayer?.id) { mutableIntStateOf(4) }
    val windowOpen = TransferEngine.isTransferWindowOpen(week, seasonRounds)

    Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("WFM  /  TRANSFER HUB", color = Green, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 1.8.sp)
                Text("Трансферный центр", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
                Text("Собирай состав. Веди переговоры. Строй команду.", color = Muted, fontSize = 11.sp)
            }
            Box(Modifier.size(42.dp).background(Color(0xFF20392B), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.SwapHoriz, null, tint = Green, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.height(13.dp))
        Card(colors = CardDefaults.cardColors(containerColor = if (windowOpen) Color(0xFF20392B) else Color(0xFF332923)),
            shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (windowOpen) Icons.Default.LockOpen else Icons.Default.Lock, null,
                    tint = if (windowOpen) Green else Color(0xFFFFB28B), modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(if (windowOpen) "ТРАНСФЕРНОЕ ОКНО ОТКРЫТО" else "ТРАНСФЕРНОЕ ОКНО ЗАКРЫТО",
                        color = if (windowOpen) Green else Color(0xFFFFB28B), fontSize = 9.sp, fontWeight = FontWeight.Black)
                    Text("Тур $week • Летнее окно: 1–4 • Зимнее: середина сезона",
                        color = Color.White.copy(alpha = 0.78f), fontSize = 9.sp)
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17251F)),
            shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("ТРАНСФЕРНЫЙ ФОНД", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text("€$budgetM млн", color = Green, fontSize = 20.sp, fontWeight = FontWeight.Black)
                }
                Column(Modifier.weight(1f)) {
                    Text("ИГРОКИ", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text("${squad.size}/30", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
                }
                Column(Modifier.weight(1f)) {
                    Text("ЗАРПЛАТЫ", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text("€${wageBillK}к", color = if (wageBillK > wageLimitK) Color(0xFFFF8B80) else Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("Рынок", "Состав").forEach { tab ->
                    FilterChip(selected == tab, { selected = tab }, label = { Text(if (tab == "Рынок") "Рынок • ${market.size}" else "Мой состав • ${squad.size}") })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("Скаутинг", "Наблюдение").forEach { tab ->
                    FilterChip(selected == tab, { selected = tab }, label = { Text(if (tab == "Наблюдение") "Список • ${watchlist.size}" else tab) })
                }
            }
        }
        if (message.isNotBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF20392B)), shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(message, color = Color(0xFFD8F6C1), fontSize = 11.sp, modifier = Modifier.padding(10.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        when (selected) {
            "Скаутинг", "Наблюдение" -> {
                OutlinedTextField(
                    value = scoutQuery, onValueChange = { scoutQuery = it; onScoutSearch(it) },
                    modifier = Modifier.fillMaxWidth(), placeholder = { Text("Имя, страна или позиция") },
                    leadingIcon = { Icon(Icons.Default.Search, null, tint = Muted) }, singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Green, unfocusedBorderColor = Color(0xFF34433B),
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Green)
                )
                val source = if (selected == "Наблюдение") scoutPlayers.filter { it.id in watchlist } else scoutPlayers
                val filtered = source.filter { scoutQuery.isBlank() || it.name.contains(scoutQuery, true) ||
                    it.country.contains(scoutQuery, true) || it.position.contains(scoutQuery, true) }.take(700)
                Text("Найдено: ${filtered.size} • База: ${scoutPlayers.size}", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(vertical = 5.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(filtered, key = { it.id }) { player ->
                        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(13.dp)) {
                            Row(Modifier.fillMaxWidth().padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(38.dp).background(Color(0xFF263B31), RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                                    Text(player.position, color = Green, fontSize = 10.sp, fontWeight = FontWeight.Black)
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(player.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text("${player.country} • ${player.ageIn(2027)} лет • ${player.teamName.ifBlank { player.birthDate }}", color = Muted, fontSize = 9.sp)
                                    if (player.rating > 0) Text("Оценка WFM: ${player.rating}", color = Green, fontSize = 10.sp)
                                }
                                TextButton(onClick = { onWatch(player) }) { Text(if (player.id in watchlist) "★" else "☆", color = Green, fontSize = 20.sp) }
                            }
                        }
                    }
                }
            }
            "Рынок" -> {
                Text("ДОСТУПНЫЕ ФУТБОЛИСТЫ", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 1.3.sp)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(market, key = { it.id }) { player ->
                        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(15.dp),
                            modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(42.dp).background(Color(0xFF263B31), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                        Text(player.position, color = Green, fontSize = 11.sp, fontWeight = FontWeight.Black)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(player.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Text(player.sourceClubName.ifBlank { "Свободный агент" }, color = Muted, fontSize = 10.sp)
                                        Text("${player.age} лет  •  Рейтинг ${player.rating}", color = Muted, fontSize = 9.sp)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(if (player.sourceClubId.isBlank() && player.sourceClubName.isBlank()) "БЕЗ КОМИССИИ" else "€${player.valueM}м",
                                            color = Green, fontSize = if (player.sourceClubId.isBlank() && player.sourceClubName.isBlank()) 9.sp else 16.sp,
                                            fontWeight = FontWeight.Black)
                                        Text("€${player.wageK}к/нед.", color = Muted, fontSize = 9.sp)
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                val allowed = windowOpen && squad.size < 30 && wageBillK < wageLimitK && budgetM > 0
                                Button(onClick = {
                                    negotiatingPlayer = player
                                    offerFee = if (player.sourceClubId.isBlank() && player.sourceClubName.isBlank()) 0 else player.valueM
                                    offerWage = player.wageK
                                    contractYears = 4
                                }, enabled = allowed, modifier = Modifier.fillMaxWidth().height(43.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg, disabledContainerColor = Color(0xFF34413B))) {
                                    Icon(Icons.Default.SwapHoriz, null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Text(if (windowOpen) "НАЧАТЬ ПЕРЕГОВОРЫ" else "ОКНО ЗАКРЫТО", fontWeight = FontWeight.Black, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                Text("ФУТБОЛИСТЫ ПЕРВОЙ КОМАНДЫ", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 1.3.sp)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(squad, key = { it.id }) { player ->
                        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(38.dp).background(Color(0xFF263B31), RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                                    Text(player.position, color = Green, fontSize = 10.sp, fontWeight = FontWeight.Black)
                                }
                                Spacer(Modifier.width(9.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(player.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text("${player.position} • ${player.age} лет • Рейтинг ${player.rating}", color = Muted, fontSize = 9.sp)
                                    Text("Контракт: ${player.contractYears} г. • €${player.wageK}к/нед.", color = Muted, fontSize = 9.sp)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("€${(player.valueM * 0.7).toInt()}м", color = Green, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    TextButton(onClick = { onSell(player); message = "${player.name} продан за €${(player.valueM * 0.7).toInt()} млн." }, enabled = windowOpen) {
                                        Text("ПРОДАТЬ", color = Color(0xFFFFA59C), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    negotiatingPlayer?.let { player ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { negotiatingPlayer = null }) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF17231E)),
                shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ПЕРЕГОВОРЫ", color = Green, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                    Text(player.name, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Black)
                    Text("${player.sourceClubName.ifBlank { "Свободный агент" }} • ${player.position} • ${player.age} лет", color = Muted, fontSize = 10.sp)
                    Divider(color = Color(0xFF34443B))
                    if (player.sourceClubId.isBlank() && player.sourceClubName.isBlank()) {
                        Text("Свободный агент • трансферная сумма не требуется", color = Green, fontSize = 10.sp)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Трансферная сумма", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text("€$offerFee млн", color = Green, fontWeight = FontWeight.Black)
                        }
                        Slider(value = offerFee.toFloat(), onValueChange = { offerFee = it.toInt() },
                            valueRange = 0f..(player.valueM * 1.5f).coerceAtLeast(1f))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Зарплата в неделю", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text("€$offerWage тыс.", color = Green, fontWeight = FontWeight.Black)
                    }
                    Slider(value = offerWage.toFloat(), onValueChange = { offerWage = it.toInt() },
                        valueRange = 1f..(player.wageK * 1.5f).coerceAtLeast(2f))
                    Text("Срок контракта", color = Color.White, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (2..5).forEach { years ->
                            FilterChip(selected = contractYears == years, onClick = { contractYears = years }, label = { Text("$years года") })
                        }
                    }
                    Text("Бюджет после сделки: €${budgetM - offerFee} млн", color = if (offerFee <= budgetM) Muted else Color(0xFFFF8B80), fontSize = 10.sp)
                    Button(onClick = {
                        val result = TransferEngine.negotiate(player, offerFee, offerWage, contractYears)
                        when (result.status) {
                            "ACCEPTED" -> {
                                val signed = onBuy(player.copy(wageK = offerWage, contractYears = contractYears), offerFee)
                                if (signed) {
                                    message = "${player.name} согласился! Контракт подписан на $contractYears года."
                                    negotiatingPlayer = null
                                } else message = "Клуб не может завершить сделку: проверь бюджет, лимит зарплат и размер состава."
                            }
                            "COUNTER" -> {
                                offerFee = result.counterFeeM
                                offerWage = result.counterWageK
                                message = result.message
                            }
                            else -> {
                                message = result.message
                                negotiatingPlayer = null
                            }
                        }
                    }, enabled = offerFee <= budgetM && squad.size < 30 && wageBillK + offerWage <= wageLimitK,
                        modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg)) {
                        Text("ОТПРАВИТЬ ПРЕДЛОЖЕНИЕ", fontWeight = FontWeight.Black, fontSize = 11.sp)
                    }
                    TextButton(onClick = { negotiatingPlayer = null }, modifier = Modifier.fillMaxWidth()) {
                        Text("Отказаться от переговоров", color = Muted)
                    }
                }
            }
        }
    }
}

@Composable
fun PlayerSeasonStatsScreen(stats: List<PlayerSeasonStat>, season: Int) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        SectionTitle("СТАТИСТИКА ФУТБОЛИСТОВ")
        Text("Сезон $season • Матчи первой команды", color = Muted, fontSize = 11.sp)
        Spacer(Modifier.height(10.dp))
        if (stats.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                Text("Статистика появится после первого сыгранного матча.", color = Muted, modifier = Modifier.padding(16.dp))
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("ИГРОК", color = Muted, fontSize = 9.sp, modifier = Modifier.weight(1f))
                Text("М", color = Muted, fontSize = 9.sp)
                Text("Г", color = Muted, fontSize = 9.sp)
                Text("П", color = Muted, fontSize = 9.sp)
                Text("СР.ОЦ.", color = Muted, fontSize = 9.sp)
            }
            Spacer(Modifier.height(5.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(stats, key = { it.playerId }) { player ->
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(10.dp)) {
                        Column(Modifier.fillMaxWidth().padding(11.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(player.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                    Text(player.position, color = Muted, fontSize = 9.sp)
                                }
                                Text(player.appearances.toString(), color = Color.White, modifier = Modifier.width(28.dp), fontSize = 11.sp)
                                Text(player.goals.toString(), color = Green, modifier = Modifier.width(24.dp), fontSize = 11.sp)
                                Text(player.assists.toString(), color = Green, modifier = Modifier.width(24.dp), fontSize = 11.sp)
                                Text(if (player.appearances == 0) "—" else String.format(java.util.Locale.US, "%.1f", player.averageRating), color = Green, fontWeight = FontWeight.Bold, modifier = Modifier.width(42.dp), fontSize = 11.sp)
                            }
                            Text("Удары: ${player.shots} • Ключевые передачи: ${player.keyPasses}", color = Muted, fontSize = 9.sp)
                        }
                    }
                }
            }
        }
    }
}


@Composable
fun ClubOperationsScreen(
    state: ClubOperationsState,
    onStateChange: (ClubOperationsState) -> Unit,
    onHire: (String) -> Unit,
    onDismiss: (String) -> Unit,
    onUpgrade: () -> Unit
) {
    val roles = listOf("Ассистент", "Скаут", "Тренер", "Физиотерапевт", "Тренер вратарей")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("УПРАВЛЕНИЕ КЛУБОМ")
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Text("ФИНАНСОВЫЙ РЕЗЕРВ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("€${state.cashM} млн", color = Green, fontSize = 27.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column { Text("Доход / тур", color = Muted, fontSize = 10.sp); Text("+€${state.weeklyIncomeM}м", color = Green, fontWeight = FontWeight.Bold) }
                    Column { Text("Расход / тур", color = Muted, fontSize = 10.sp); Text("−€${state.weeklyCostsM}м", color = Color(0xFFFF9B80), fontWeight = FontWeight.Bold) }
                    Column { Text("Доверие совета", color = Muted, fontSize = 10.sp); Text("${state.boardConfidence}%", color = Color.White, fontWeight = FontWeight.Bold) }
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { (state.boardConfidence / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(7.dp), color = if (state.boardConfidence >= 50) Green else Color(0xFFFF9B80), trackColor = Color(0xFF2A3933))
            }
        }
        SectionTitle("ТРЕНИРОВОЧНЫЙ ПРОЦЕСС")
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Text("Направление подготовки", color = Muted, fontSize = 11.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Баланс", "Атака", "Оборона").forEach { focus -> FilterChip(selected = state.trainingFocus == focus, onClick = { onStateChange(state.copy(trainingFocus = focus)) }, label = { Text(focus, fontSize = 10.sp) }) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Контроль мяча", "Физика", "Восстановление").forEach { focus -> FilterChip(selected = state.trainingFocus == focus, onClick = { onStateChange(state.copy(trainingFocus = focus)) }, label = { Text(focus, fontSize = 9.sp) }) }
                }
                Spacer(Modifier.height(7.dp))
                Text("Интенсивность", color = Muted, fontSize = 11.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("Низкая", "Средняя", "Высокая").forEach { level -> FilterChip(selected = state.trainingIntensity == level, onClick = { onStateChange(state.copy(trainingIntensity = level)) }, label = { Text(level, fontSize = 10.sp) }) }
                }
                Text("План влияет на развитие молодых игроков и физическую готовность состава после каждого тура.", color = Muted, fontSize = 10.sp)
            }
        }
        SectionTitle("ТРЕНЕРСКИЙ ШТАБ • ${state.staff.size}/8")
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                state.staff.forEach { member ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(member.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text("${member.role} • Качество ${member.quality} • €${member.wageK}к/нед.", color = Muted, fontSize = 10.sp)
                        }
                        TextButton(onClick = { onDismiss(member.id) }) { Text("Уволить", color = Color(0xFFFF9B80), fontSize = 10.sp) }
                    }
                    Divider(color = Color(0xFF293541))
                }
                Text("Нанять специалиста", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    roles.take(3).forEach { role -> TextButton(onClick = { onHire(role) }, enabled = state.staff.size < 8 && state.cashM >= 2) { Text("+ $role", color = Green, fontSize = 9.sp) } }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    roles.drop(3).forEach { role -> TextButton(onClick = { onHire(role) }, enabled = state.staff.size < 8 && state.cashM >= 2) { Text("+ $role", color = Green, fontSize = 9.sp) } }
                }
            }
        }
        SectionTitle("ИНФРАСТРУКТУРА • УРОВЕНЬ ${state.facilityLevel}/5")
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Тренировочная база", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("Стоимость улучшения: €${15 * state.facilityLevel} млн.", color = Muted, fontSize = 10.sp)
                }
                Button(onClick = onUpgrade, enabled = state.facilityLevel < 5 && state.cashM >= 15 * state.facilityLevel, colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg)) { Text("УЛУЧШИТЬ", fontSize = 9.sp) }
            }
        }
        SectionTitle("ЦЕЛИ СОВЕТА ДИРЕКТОРОВ")
        state.objectives.forEach { objective ->
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(objective.title, color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text(if (objective.progress >= objective.target) "ВЫПОЛНЕНО" else "+€${objective.rewardM}м", color = Green, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { (objective.progress.toFloat() / objective.target.coerceAtLeast(1)).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(6.dp), color = Green, trackColor = Color(0xFF2A3933))
                    Text("${objective.progress} / ${objective.target}", color = Muted, fontSize = 9.sp)
                }
            }
        }
        SectionTitle("ПОСЛЕДНИЕ СОБЫТИЯ")
        state.news.forEach { item -> Text("• $item", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(start = 4.dp)) }
    }
}
