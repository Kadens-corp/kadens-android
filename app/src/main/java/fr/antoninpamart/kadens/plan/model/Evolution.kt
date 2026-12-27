package fr.antoninpamart.kadens.plan.model

/** « 4 × 8 à 80 kg », « 3 × 45 s ». */
fun describe(planned: PlannedExercise): String = lift(planned.sets, planned.reps, planned.weightKg, planned.seconds)

fun describe(last: LastTime): String = lift(last.sets, last.reps, last.weightKg, last.seconds)

private fun lift(sets: Int, reps: Int?, weightKg: Double?, seconds: Int?): String = buildString {
    append(sets)
    val each = seconds?.let(::formatDuration) ?: reps?.toString()
    if (each != null) append(" × $each")
    if (weightKg != null) append(" à ${formatKg(weightKg)} kg")
}

/** L'exercice tel que la semaine le prévoit. Prévu plusieurs jours, c'est le plus lourd qui compte. */
fun Week.lift(key: String): PlannedExercise? =
    sessions.filterIsInstance<GymSession>().flatMap { it.exercises }
        .filter { it.exerciseKey == key }
        .maxWithOrNull(compareBy({ it.weightKg ?: 0.0 }, { it.seconds ?: it.reps }))

/** La dernière semaine avant `week` où l'exercice est prévu. */
fun Plan.liftBefore(week: Int, key: String): Pair<Int, PlannedExercise>? =
    (week - 1 downTo 0).firstNotNullOfOrNull { i -> weeks[i].lift(key)?.let { i to it } }

/**
 * Ce qui change d'une fois à l'autre : la charge d'abord, sinon les répétitions
 * ou la durée, sinon les séries. `null` si rien ne bouge.
 */
fun change(before: PlannedExercise, now: PlannedExercise): String? {
    val kg = (now.weightKg ?: 0.0) - (before.weightKg ?: 0.0)
    val seconds = (now.seconds ?: 0) - (before.seconds ?: 0)
    val reps = now.reps - before.reps
    val sets = now.sets - before.sets

    return when {
        kg != 0.0 -> "${signed(kg, ::formatKg)} kg"
        now.seconds != null && before.seconds != null && seconds != 0 -> "${signed(seconds.toDouble(), ::formatNumber)} s"
        now.seconds == null && before.seconds == null && reps != 0 -> "${signed(reps.toDouble(), ::formatNumber)} reps"
        sets != 0 -> "${signed(sets.toDouble(), ::formatNumber)} ${if (sets in -1..1) "série" else "séries"}"
        else -> null
    }
}

fun signed(value: Double, format: (Double) -> String): String =
    (if (value < 0) "−" else "+") + format(Math.abs(value))

/** Une case du tableau d'évolution : la valeur de la semaine, et l'écart avec la fois d'avant. */
data class TrendCell(val value: String, val change: String?)

/** Une ligne : une case par semaine du plan, `null` quand il n'y a rien. */
data class Trend(val label: String, val cells: List<TrendCell?>)

private fun Plan.numberTrend(label: String, unit: String = "", value: (Week) -> Double): Trend {
    var before: Double? = null

    return Trend(
        label,
        weeks.map { week ->
            val now = value(week)
            if (now == 0.0) return@map null
            val gap = before?.let { now - it }?.takeIf { Math.round(it * 10) != 0L }
            before = now
            TrendCell(formatNumber(now) + unit, gap?.let { signed(it, ::formatNumber) })
        },
    )
}

private fun Trend.isEmpty(): Boolean = cells.all { it == null }

fun Plan.volumeTrends(): List<Trend> = listOf(
    numberTrend("Course (km)") { runKm(it.sessions) },
    numberTrend("Séries") { gymSetCount(it.sessions).toDouble() },
    numberTrend("Tonnage (t)") { tonnage(it.sessions) / 1000 },
).filterNot { it.isEmpty() }

/** Les exercices du plan, les plus présents d'abord. */
fun Plan.exerciseTrends(library: Library): List<Trend> {
    val keys = weeks.flatMap { week ->
        week.sessions.filterIsInstance<GymSession>().flatMap { it.exercises }.map { it.exerciseKey }.distinct()
    }.groupingBy { it }.eachCount()

    return keys.entries.sortedByDescending { it.value }.map { (key, _) ->
        var before: PlannedExercise? = null
        Trend(
            library[key]?.name ?: "Exercice retiré",
            weeks.map { week ->
                val now = week.lift(key) ?: return@map null
                val gap = before?.let { change(it, now) }
                before = now
                val each = now.seconds?.let(::formatDuration) ?: "${now.reps}"
                TrendCell(now.weightKg?.let { "${formatKg(it)} kg" } ?: "${now.sets} × $each", gap)
            },
        )
    }
}

fun Plan.muscleTrends(library: Library): List<Trend> {
    val byWeek = weeks.associateWith { muscleSets(it.sessions, library) }

    return TargetArea.entries
        .map { area -> numberTrend(area.label) { byWeek.getValue(it)[area] ?: 0.0 } }
        .filterNot { it.isEmpty() }
}
