package fr.antoninpamart.kadens.plan.model

/** L'exercice tel que la semaine le prévoit. Prévu plusieurs jours, c'est le plus lourd qui compte. */
fun Week.lift(key: String): Planned? =
    sessions.flatMap { it.exercises }
        .filter { it.exerciseKey == key }
        .maxWithOrNull(compareBy({ it[Field.WEIGHT] ?: 0.0 }, { it[Field.SECONDS] ?: it[Field.REPS] ?: it[Field.METERS] ?: 0.0 }))

/** La dernière semaine avant `week` où l'exercice est prévu. */
fun Plan.liftBefore(week: Int, key: String): Pair<Int, Planned>? =
    (week - 1 downTo 0).firstNotNullOfOrNull { i -> weeks[i].lift(key)?.let { i to it } }

/** La même séance, la dernière fois qu'une semaine d'avant la prévoit. */
fun Plan.sessionBefore(week: Int, session: Session): Pair<Int, Session>? =
    (week - 1 downTo 0).firstNotNullOfOrNull { i -> weeks[i].sessions.lastOrNull { it.lineage == session.lineage }?.let { i to it } }

/**
 * Ce que le même exercice demandait avant : dans la même séance si elle existait
 * déjà, au même rang s'il y revient plusieurs fois ; sinon n'importe où dans le plan.
 */
fun Plan.before(week: Int, session: Session, planned: Planned): Pair<Int, Planned>? {
    val rank = session.exercises.filter { it.exerciseKey == planned.exerciseKey }.indexOfFirst { it.id == planned.id }
    val same = sessionBefore(week, session)?.let { (i, before) ->
        before.exercises.filter { it.exerciseKey == planned.exerciseKey }.getOrNull(rank)?.let { i to it }
    }

    return same ?: liftBefore(week, planned.exerciseKey).takeIf { planned.type.inSets }
}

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
    } else {
        gap(Field.METERS)?.let { signed(it) { m -> formatMeters(m.toInt()) } }
            ?: gap(Field.SECONDS)?.let { signed(it) { s -> formatShortDuration(s.toInt()) } }
            ?: gap(Field.TARGET_REPS)?.let { "${signed(it, ::formatNumber)} rep." }
            ?: gap(Field.PACE)?.let { "à ${formatField(Field.PACE, now[Field.PACE], activity)}" }
            ?: gap(Field.ZONE)?.let { "Z${now.zone}" }
    }
}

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

/** Une case d'un tableau semaine par semaine : la valeur, et l'écart avec la fois d'avant. */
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

private fun List<Trend>.withoutEmpty(): List<Trend> = filterNot { trend -> trend.cells.all { it == null } }

fun Plan.volumeTrends(library: Library): List<Trend> = buildList {
    add(numberTrend("Durée (h)") { minutes(it.sessions) / 60.0 })
    add(numberTrend("Séries") { gymSets(it.sessions, library).toDouble() })
    add(numberTrend("Tonnage (t)") { tonnage(it.sessions, library) / 1000 })
    for (activity in Activity.entries.filter { it.isEndurance }) {
        add(numberTrend("${activity.label} (km)") { km(it.sessions, library, activity) })
    }
}.withoutEmpty()

/** Les exercices du plan, les plus présents d'abord. */
fun Plan.exerciseTrends(library: Library): List<Trend> {
    val keys = weeks.flatMap { week -> week.sessions.flatMap { it.exercises }.map { it.exerciseKey }.distinct() }.groupingBy { it }.eachCount()

    return keys.entries.sortedByDescending { it.value }.map { (key, _) ->
        var before: Planned? = null
        Trend(
            library[key]?.name ?: "Exercice retiré",
            weeks.map { week ->
                val now = week.lift(key) ?: return@map null
                val activity = library.activityOf(now)
                val gap = before?.let { change(it, now, activity) }
                before = now
                TrendCell(now[Field.WEIGHT]?.takeIf { now.type.inSets }?.let { "${formatKg(it)} kg" } ?: describe(now, activity).substringBefore(" à "), gap)
            },
        )
    }
}

fun Plan.muscleTrends(library: Library): List<Trend> {
    val byWeek = weeks.map { muscleSets(it.sessions, library) }

    return TargetArea.entries.map { area ->
        var i = 0
        numberTrend(area.label) { byWeek[i++][area] ?: 0.0 }
    }.withoutEmpty()
}
