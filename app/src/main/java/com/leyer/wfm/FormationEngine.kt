package com.leyer.wfm

data class FormationSlot(val key: String, val label: String, val accepted: Set<String>)

object FormationEngine {
    private val gk = FormationSlot("GK", "Вратарь", setOf("ВР"))
    private val lb = FormationSlot("LB", "Левый защитник", setOf("ЛЗ", "ПЗ", "ЦЗ"))
    private val rb = FormationSlot("RB", "Правый защитник", setOf("ПЗ", "ЛЗ", "ЦЗ"))
    private val cb1 = FormationSlot("CB1", "Центральный защитник", setOf("ЦЗ", "ОП"))
    private val cb2 = FormationSlot("CB2", "Центральный защитник", setOf("ЦЗ", "ОП"))
    private val dm1 = FormationSlot("DM1", "Опорный полузащитник", setOf("ОП", "ЦП", "ЦЗ"))
    private val dm2 = FormationSlot("DM2", "Опорный полузащитник", setOf("ОП", "ЦП"))
    private val cm1 = FormationSlot("CM1", "Центральный полузащитник", setOf("ЦП", "ОП", "АП"))
    private val cm2 = FormationSlot("CM2", "Центральный полузащитник", setOf("ЦП", "ОП", "АП"))
    private val lm = FormationSlot("LM", "Левый полузащитник", setOf("ЛВ", "ЛЗ", "ЦП"))
    private val rm = FormationSlot("RM", "Правый полузащитник", setOf("ПВ", "ПЗ", "ЦП"))
    private val lw = FormationSlot("LW", "Левый вингер", setOf("ЛВ", "ПВ", "АП"))
    private val rw = FormationSlot("RW", "Правый вингер", setOf("ПВ", "ЛВ", "АП"))
    private val am = FormationSlot("AM", "Атакующий полузащитник", setOf("АП", "ЦП", "ПВ", "ЛВ"))
    private val st1 = FormationSlot("ST1", "Нападающий", setOf("НП", "АП"))
    private val st2 = FormationSlot("ST2", "Второй нападающий", setOf("НП", "АП", "ЛВ", "ПВ"))
    private val cm3 = FormationSlot("CM3", "Центральный полузащитник", setOf("ЦП", "ОП", "АП"))

    fun slots(formation: String): List<FormationSlot> = when (formation) {
        "4-2-3-1" -> listOf(gk, lb, cb1, cb2, rb, dm1, dm2, lw, am, rw, st1)
        "4-4-2" -> listOf(gk, lb, cb1, cb2, rb, lm, cm1, cm2, rm, st1, st2)
        "3-5-2" -> listOf(gk, cb1, cb2, cb2.copy(key = "CB3"), lm, dm1, cm1, cm2, rm, st1, st2)
        "5-3-2" -> listOf(gk, lb, cb1, cb2, cb2.copy(key = "CB3"), rb, dm1, cm1, cm2, st1, st2)
        else -> listOf(gk, lb, cb1, cb2, rb, dm1, cm1, cm3, lw, rw, st1)
    }

    fun defaultAssignments(players: List<CareerPlayer>, formation: String): Map<String, String> {
        val remaining = players.filter { it.injuryWeeks == 0 && it.suspensionWeeks == 0 }.toMutableList()
        val result = linkedMapOf<String, String>()
        slots(formation).forEach { slot ->
            val best = remaining.firstOrNull { it.position in slot.accepted } ?: remaining.firstOrNull()
            if (best != null) { result[slot.key] = best.id; remaining.remove(best) }
        }
        return result
    }

    fun serialize(assignments: Map<String, String>): String =
        assignments.entries.joinToString(";") { "${it.key}~${it.value}" }

    fun deserialize(value: String?): Map<String, String> {
        if (value.isNullOrBlank()) return emptyMap()
        return value.split(";").mapNotNull { item ->
            val parts = item.split("~", limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) parts[0] to parts[1] else null
        }.toMap()
    }

    fun positionalFit(players: List<CareerPlayer>, assignments: Map<String, String>, formation: String): Int {
        val byId = players.associateBy { it.id }
        val matched = slots(formation).count { slot ->
            val player = byId[assignments[slot.key]]
            player != null && player.position in slot.accepted
        }
        return ((matched - 7) / 2).coerceIn(-3, 2)
    }
}
