package com.leyer.wfm

data class SeasonMovement(
    val clubs: List<Club>,
    val userClub: Club,
    val changedClubs: List<Club>,
    val message: String
)

object PromotionEngine {
    private val divisionOrders = mapOf(
        "EN" to listOf("premierLeague", "championship", "inglaterra3", "inglaterra4", "inglaterra5", "inglaterra6"),
        "DE" to listOf("bundesliga", "bundesliga2", "alemanha3", "alemanha4"),
        "ES" to listOf("laLiga", "laLiga2", "primeraFederacion", "espanha4", "espanha5"),
        "IT" to listOf("serieA", "serieB", "italia3"),
        "FR" to listOf("ligue1", "ligue2", "franca3", "franca4", "franca5"),
        "NL" to listOf("eredivisie", "eersteDivisie", "tweedeDivisie"),
        "PT" to listOf("ligaPortugal", "ligaPortugal2", "portugal3", "portugal4", "portugal5"),
        "BE" to listOf("proLeague", "challengerProLeague"),
        "BR" to listOf("brSerieA", "brSerieB", "brSerieC", "brSerieD"),
        "AR" to listOf("ligaProfesional", "primeraNacional", "argentina3"),
        "RU" to listOf("russianPremierLeague", "firstLeagueRu", "secondLeagueARu"),
        "UA" to listOf("ukrainianPremierLeague", "pershaLigaUa")
    )

    fun resolve(
        userClub: Club,
        finalTable: List<StandingRow>,
        allClubs: List<Club>
    ): SeasonMovement? {
        val order = divisionOrders[userClub.countryCode] ?: return null
        val currentTier = order.indexOf(userClub.divisionId)
        if (currentTier < 0 || finalTable.isEmpty()) return null
        val rank = finalTable.indexOfFirst { it.team == userClub.name } + 1
        if (rank <= 0) return null
        val teamCount = finalTable.size
        val targetTier = when {
            rank <= 2 && currentTier > 0 -> currentTier - 1
            rank > teamCount - 3 && currentTier < order.lastIndex -> currentTier + 1
            else -> return null
        }
        val targetDivision = order[targetTier]
        val targetClubs = allClubs.filter {
            it.countryCode == userClub.countryCode && it.divisionId == targetDivision && it.id != userClub.id
        }
        if (targetClubs.isEmpty()) return null

        val isPromotion = targetTier < currentTier
        val replacement = if (isPromotion) targetClubs.minByOrNull { it.rating }
            else targetClubs.maxByOrNull { it.rating }
            ?: return null
        val userNew = userClub.copy(league = replacement.league, divisionId = targetDivision)
        val replacementNew = replacement.copy(league = userClub.league, divisionId = userClub.divisionId)
        val updated = allClubs.map { club ->
            when (club.id) {
                userClub.id -> userNew
                replacement.id -> replacementNew
                else -> club
            }
        }
        val message = if (isPromotion) {
            "ПОВЫШЕНИЕ! ${userClub.name} выходит в ${userNew.league.substringAfter(" • ", userNew.league)}. " +
                "${replacement.name} отправляется в нижний дивизион."
        } else {
            "ВЫЛЕТ. ${userClub.name} опускается в ${userNew.league.substringAfter(" • ", userNew.league)}. " +
                "${replacement.name} занимает место в высшем дивизионе."
        }
        return SeasonMovement(updated, userNew, listOf(userNew, replacementNew), message)
    }
}
