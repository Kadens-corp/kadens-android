package fr.antoninpamart.kadens.plan.model

/** Le plus lourd l'emporte ; à charge égale, le plus long. */
val byLoad: Comparator<Planned> = compareBy({ it[Field.WEIGHT] ?: 0.0 }, { it[Field.SECONDS] ?: it[Field.REPS] ?: it[Field.METERS] ?: 0.0 })

/** L'exercice tel que la semaine le prévoit. Prévu plusieurs jours, c'est le plus lourd qui compte. */
fun Week.lift(key: String): Planned? = sessions.flatMap { it.exercises }.filter { it.exerciseKey == key }.maxWithOrNull(byLoad)

/**
 * Ce qui change d'une fois à l'autre : la charge d'abord, sinon les répétitions,
 * la durée ou la distance, sinon les séries, sinon l'allure. `null` si rien ne bouge.
 */
fun change(before: Planned, now: Planned, activity: Activity = Activity.GYM): String? {
    if (before.type != now.type) return "autre effort"
    fun gap(field: Field): Double? {
        val from = before[field]
        val to = now[field]

        return if (from == null && field != Field.WEIGHT || to == null && field != Field.WEIGHT) null
        else ((to ?: 0.0) - (from ?: 0.0)).takeIf { it != 0.0 }
    }

    return if (now.type.inSets) {
        gap(Field.WEIGHT)?.let { "${signed(it, ::formatKg)} kg" }
            ?: gap(if (now.type == EffortType.SETS_TIME) Field.SECONDS else Field.REPS)?.let {
                if (now.type == EffortType.SETS_TIME) signed(it) { s -> formatShortDuration(s.toInt()) } else "${signed(it, ::formatNumber)} rep."
            }
            ?: gap(Field.SETS)?.let { "${signed(it, ::formatNumber)} sér." }
            // « 8, 8, 6, 5 » contre 4 × 8 : la meilleure série est la même, pas le total.
            ?: (now.totalReps() - before.totalReps()).takeIf { it != 0 }?.let { "${signed(it.toDouble(), ::formatNumber)} rep. au total" }
    } else {
        gap(Field.METERS)?.let { signed(it) { m -> formatMeters(m.toInt()) } }
            ?: gap(Field.SECONDS)?.let { signed(it) { s -> formatShortDuration(s.toInt()) } }
            ?: gap(Field.TARGET_REPS)?.let { "${signed(it, ::formatNumber)} rep." }
            ?: gap(Field.PACE)?.let { "à ${formatField(Field.PACE, now[Field.PACE], activity)}" }
            ?: gap(Field.ZONE)?.let { "Z${now.zone}" }
    }
}

private fun Planned.totalReps(): Int = if (detailed.isEmpty()) workingSets * (reps ?: 0) else detailed.filter { it.type.isWork }.sumOf { it.reps ?: 0 }

/** Les mêmes séries, répétitions et charge que la dernière fois. */
fun Planned.like(last: LastTime): Planned = copy(
    type = if (last.reps == null && last.seconds != null) EffortType.SETS_TIME else EffortType.SETS_REPS,
    sets = last.sets.coerceAtLeast(1),
    reps = last.reps,
    weightKg = last.weightKg,
    seconds = last.seconds.takeIf { last.reps == null },
    detailed = emptyList(),
).filled()

/**
 * La séance avec les charges de la dernière réalisation, exercice par exercice.
 * Seule la muscu en séries est reprise : une distance prévue n'est pas à corriger
 * d'après la dernière sortie.
 */
fun Session.fromLastTime(library: Library): Session = copy(
    blocks = blocks.map { block ->
        block.copy(
            exercises = block.exercises.map { planned ->
                val last = library[planned.exerciseKey]?.last
                if (last == null || !planned.type.inSets) return@map planned
                val value = last.weightKg
                val reps = last.reps
                planned
                    .let { if (value != null) it.with(Field.WEIGHT, value) else it }
                    .let { if (reps != null && it.type == EffortType.SETS_REPS) it.with(Field.REPS, reps.toDouble()) else it }
            },
        )
    },
)

/**
 * Une case d'un tableau semaine par semaine : la valeur, et l'écart avec la fois
 * d'avant. `planned` : ce que la semaine prévoyait, quand le réalisé en diffère.
 */
data class TrendCell(val value: String, val change: String?, val planned: String? = null)

/** Une ligne : une case par semaine du plan, `null` quand il n'y a rien. */
data class Trend(val label: String, val cells: List<TrendCell?>)

/** Compte le réalisé des semaines commencées, le prévu des autres. */
private fun Plan.numberTrend(label: String, actual: Plan, value: (Week) -> Double): Trend {
    var before: Double? = null

    return Trend(
        label,
        weeks.indices.map { i ->
            val now = value(actual.weeks[i])
            val planned = value(weeks[i]).takeIf { Math.round(it * 10) != Math.round(now * 10) }?.let(::formatNumber)
            if (now == 0.0) return@map planned?.let { TrendCell("0", null, it) }
            val gap = before?.let { now - it }?.takeIf { Math.round(it * 10) != 0L }
            before = now
            TrendCell(formatNumber(now), gap?.let { signed(it, ::formatNumber) }, planned)
        },
    )
}

private fun List<Trend>.withoutEmpty(): List<Trend> = filterNot { trend -> trend.cells.all { it == null } }

fun Plan.volumeTrends(library: Library, actual: Plan = actual(library)): List<Trend> = buildList {
    add(numberTrend("Durée (h)", actual) { minutes(it.sessions) / 60.0 })
    add(numberTrend("Séries", actual) { gymSets(it.sessions, library).toDouble() })
    add(numberTrend("Tonnage (t)", actual) { tonnage(it.sessions, library) / 1000 })
    for (activity in Activity.entries.filter { it.isEndurance }) {
        add(numberTrend("${activity.label} (km)", actual) { km(it.sessions, library, activity) })
    }
}.withoutEmpty()

/** Les exercices du plan, les plus présents d'abord. */
fun Plan.exerciseTrends(library: Library, actual: Plan = actual(library)): List<Trend> {
    val keys = weeks.flatMap { week -> week.sessions.flatMap { it.exercises }.map { it.exerciseKey }.distinct() }.groupingBy { it }.eachCount()

    return keys.entries.sortedByDescending { it.value }.map { (key, _) ->
        var before: Pair<Planned, Boolean>? = null
        Trend(
            library[key]?.name ?: "Exercice retiré",
            weeks.indices.map { i ->
                val planned = weeks[i].lift(key)
                val now = actual.weeks[i].lift(key) ?: return@map planned?.let { TrendCell("–", null, it.top(library)) }
                val activity = library.activityOf(now)
                val real = weeks[i].isStarted
                val gap = before?.let { (last, wasReal) -> if (real || wasReal) changeAround(last, now, activity) else change(last, now, activity) }
                before = now to real
                TrendCell(now.top(library), gap, planned?.top(library)?.takeIf { it != now.top(library) })
            },
        )
    }
}

private fun Planned.top(library: Library): String =
    this[Field.WEIGHT]?.takeIf { type.inSets }?.let { "${formatKg(it)} kg" } ?: describe(this, library.activityOf(this)).substringBefore(" à ")

fun Plan.muscleTrends(library: Library, actual: Plan = actual(library)): List<Trend> {
    val sets = (weeks + actual.weeks).distinct().associateWith { muscleSets(it.sessions, library) }

    return TargetArea.entries.map { area -> numberTrend(area.label, actual) { sets.getValue(it)[area] ?: 0.0 } }.withoutEmpty()
}
