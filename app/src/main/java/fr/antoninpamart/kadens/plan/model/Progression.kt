package fr.antoninpamart.kadens.plan.model

import kotlin.math.roundToInt

/** Ce qui peut monter de semaine en semaine. */
enum class Growth(val label: String, val field: Field?) {
    WEIGHT("Charge", Field.WEIGHT),
    REPS("Répétitions", Field.REPS),
    SECONDS("Durée", Field.SECONDS),
    METERS("Distance", Field.METERS),
    ROUNDS("Tours", null);

    /** Une décharge coupe l'effort lui-même, et non les séries, quand il n'y a pas de séries. */
    val cutsItself: Boolean get() = this == METERS || this == ROUNDS || this == SECONDS

    fun format(value: Double): String = when (this) {
        WEIGHT -> "${formatKg(value)} kg"
        REPS -> "${value.toInt()} reps"
        SECONDS -> formatShortDuration(value.toInt())
        METERS -> formatMeters(value.toInt())
        ROUNDS -> plural(value.toInt(), "tour")
    }
}

/**
 * Un exercice d'une séance, suivi de semaine en semaine. La portée est celle du
 * site (`PlanProgression`) : le même exercice dans une autre séance a sa propre progression.
 */
data class Target(
    val lineage: String,
    val exerciseKey: String,
    val sessionTitle: String,
    val exerciseName: String,
    val activity: Activity,
    val options: List<Growth>,
    val default: Growth,
    val firstWeek: Int,
    val lastWeek: Int,
    /** Hors échauffement et retour au calme. */
    val main: Boolean = true,
)

/**
 * Une rampe, pas un cumul : chaque semaine vise `start + k × step`, donc l'appliquer
 * deux fois donne le même plan. Les semaines de décharge gardent la valeur atteinte,
 * font moins de séries (ou moins loin), et ne comptent pas dans la montée.
 */
data class Ramp(
    val target: Target,
    val growth: Growth,
    val start: Double,
    val step: Double,
    val from: Int,
    val to: Int,
    val easy: Set<Int> = emptySet(),
    /** Ce qu'une décharge enlève, en pourcentage. */
    val cut: Int = if (growth.cutsItself) DEFAULT_DISTANCE_CUT else DEFAULT_SETS_CUT,
)

const val DEFAULT_SETS_CUT = 40
const val DEFAULT_DISTANCE_CUT = 35

enum class RampStatus { CHANGE, SAME, ABSENT, DONE }

/** Une semaine de l'aperçu. `sets` : les séries de l'exercice après la rampe, 0 s'il n'en a pas. */
data class RampWeek(
    val week: Int,
    val before: Double?,
    val after: Double?,
    val sets: Int,
    val easy: Boolean,
    val status: RampStatus,
    /** Ce qui a vraiment été fait, une fois la séance passée. */
    val done: Double? = null,
)

fun Plan.targets(library: Library): List<Target> {
    val found = linkedMapOf<Pair<String, String>, Target>()
    weeks.forEachIndexed { i, week ->
        for (session in week.sessions) for (block in session.blocks) for (planned in block.exercises) {
            val key = session.lineage to planned.exerciseKey
            val known = found[key]
            if (known != null) {
                found[key] = known.copy(lastWeek = i)
                continue
            }
            val options = buildList {
                when (planned.type) {
                    EffortType.SETS_REPS -> { add(Growth.WEIGHT); add(Growth.REPS) }
                    EffortType.SETS_TIME -> { add(Growth.SECONDS); add(Growth.WEIGHT) }
                    EffortType.DISTANCE -> add(Growth.METERS)
                    EffortType.DURATION, EffortType.AMRAP -> add(Growth.SECONDS)
                    EffortType.FOR_TIME -> Unit
                }
                if (block.rounds > 1) add(Growth.ROUNDS)
            }
            if (options.isEmpty()) continue
            val default = when {
                planned.type == EffortType.SETS_REPS && planned[Field.WEIGHT] == null -> Growth.REPS
                block.rounds > 1 -> Growth.ROUNDS
                else -> options.first()
            }
            found[key] = Target(
                session.lineage, planned.exerciseKey, sessionTitle(session, library),
                library[planned.exerciseKey]?.name ?: "Exercice retiré", library.activityOf(planned),
                options, default, i, i, block.role == BlockRole.MAIN,
            )
        }
    }

    // Un exercice d'une seule semaine n'a rien à faire progresser.
    return found.values.filter { it.lastWeek > it.firstWeek }
}

private fun Session.value(target: Target, growth: Growth): Double? = when (growth) {
    Growth.ROUNDS -> blocks.filter { block -> block.exercises.any { it.exerciseKey == target.exerciseKey } }.maxOfOrNull { it.rounds }?.toDouble()
    else -> exercises.filter { it.exerciseKey == target.exerciseKey }.mapNotNull { it[growth.field!!] }.maxOrNull()
}

private fun Session.setsOf(target: Target): Int = exercises.filter { it.exerciseKey == target.exerciseKey && it.type.inSets }.sumOf { it.workingSets }

private fun Week.sessionsOf(target: Target): List<Session> =
    sessions.filter { session -> session.lineage == target.lineage && session.exercises.any { it.exerciseKey == target.exerciseKey } }

/** Une semaine dont les séries sont nettement sous les autres est déjà une décharge. */
fun Plan.easyWeeks(target: Target): Set<Int> {
    val sets = weeks.map { week -> week.sessionsOf(target).maxOfOrNull { it.setsOf(target) } ?: 0 }
    val full = sets.maxOrNull() ?: 0

    return if (full < 2) emptySet() else sets.indices.filter { sets[it] in 1..(full * 3 / 4) }.toSet()
}

/** La rampe proposée : elle part de ce que la première semaine prévoit déjà. */
fun Plan.defaultRamp(target: Target, growth: Growth = target.default): Ramp {
    val first = weeks[target.firstWeek].sessionsOf(target).firstOrNull()?.value(target, growth)

    return Ramp(
        target, growth,
        start = first ?: when (growth) { Growth.WEIGHT -> 20.0; Growth.REPS -> 8.0; Growth.SECONDS -> 30.0; Growth.METERS -> 5000.0; Growth.ROUNDS -> 3.0 },
        step = when (growth) {
            Growth.WEIGHT -> 2.5
            Growth.REPS, Growth.ROUNDS -> 1.0
            Growth.SECONDS -> if ((first ?: 0.0) >= 600) 300.0 else 5.0
            Growth.METERS -> if (target.activity == Activity.SWIMMING || (first ?: 0.0) < 1000) 100.0 else 1000.0
        },
        from = target.firstWeek,
        to = target.lastWeek,
        easy = if (growth.cutsItself) emptySet() else easyWeeks(target),
    )
}

private fun Growth.clean(value: Double): Double = when (this) {
    Growth.WEIGHT -> (Math.round(value * 100) / 100.0).coerceAtLeast(0.0)
    Growth.METERS -> (if (value >= 3000) Math.round(value / 500) * 500.0 else Math.round(value / 50) * 50.0).coerceAtLeast(50.0)
    Growth.SECONDS -> (if (value >= 600) Math.round(value / 60) * 60.0 else Math.round(value / 5) * 5.0).coerceAtLeast(5.0)
    else -> value.roundToInt().toDouble().coerceAtLeast(1.0)
}

/** Ce que l'exercice viserait chaque semaine de la rampe, sans rien écrire. */
fun Plan.preview(ramp: Ramp): List<RampWeek> {
    val base = (ramp.from..ramp.to).filter { it !in easyWeeks(ramp.target) }
        .firstNotNullOfOrNull { i -> weeks[i].sessionsOf(ramp.target).maxOfOrNull { it.setsOf(ramp.target) }?.takeIf { it > 0 } } ?: 0
    var steps = -1

    return (ramp.from..ramp.to).map { i ->
        val easy = i in ramp.easy
        val sessions = weeks[i].sessionsOf(ramp.target)
        // Une décharge ne fait pas avancer la montée : la suivante reprend où on en était.
        if (!easy) steps++
        val reached = ramp.start + steps.coerceAtLeast(0) * ramp.step
        val goal = ramp.growth.clean(if (easy && ramp.growth.cutsItself) reached * (100 - ramp.cut) / 100 else reached)
        val before = sessions.mapNotNull { it.value(ramp.target, ramp.growth) }.maxOrNull()
        val now = sessions.maxOfOrNull { it.setsOf(ramp.target) } ?: 0
        val sets = when {
            now == 0 || ramp.growth.cutsItself -> now
            easy -> (base * (100 - ramp.cut) / 100.0).roundToInt().coerceAtLeast(1)
            // Une ancienne décharge redevient une semaine normale.
            i in easyWeeks(ramp.target) -> base
            else -> now
        }
        val isDone = sessions.isNotEmpty() && sessions.all { it.isDone }
        RampWeek(
            week = i,
            before = before,
            after = if (sessions.isEmpty()) null else if (isDone) before else goal,
            sets = if (isDone) now else sets,
            easy = easy,
            status = when {
                sessions.isEmpty() -> RampStatus.ABSENT
                isDone -> RampStatus.DONE
                before == goal && sets == now -> RampStatus.SAME
                else -> RampStatus.CHANGE
            },
            done = sessions.mapNotNull { it.doneValue(ramp) }.maxOrNull(),
        )
    }
}

private fun Session.doneValue(ramp: Ramp): Double? = calendar?.done?.firstOrNull { it.exercise == ramp.target.exerciseKey }?.let {
    when (ramp.growth) {
        Growth.WEIGHT -> it.weightKg
        Growth.REPS -> it.reps?.toDouble()
        Growth.SECONDS -> it.seconds?.toDouble()
        Growth.METERS -> it.meters?.toDouble()
        Growth.ROUNDS -> null
    }
}

/** Écrit l'aperçu dans le plan. Les séances faites ne bougent pas. */
fun Plan.apply(ramp: Ramp): Plan = preview(ramp).filter { it.status == RampStatus.CHANGE }.fold(this) { plan, row ->
    plan.updateWeek(row.week) { week ->
        week.sessionsOf(ramp.target).filterNot { it.isDone }.fold(week) { days, session -> days.replaceSession(session.aimAt(ramp, row)) }
    }
}

private fun Session.aimAt(ramp: Ramp, row: RampWeek): Session {
    val key = ramp.target.exerciseKey
    val goal = row.after ?: return this
    if (ramp.growth == Growth.ROUNDS) {
        return copy(blocks = blocks.map { block -> if (block.exercises.any { it.exerciseKey == key }) block.copy(rounds = goal.toInt()) else block })
    }
    val gap = value(ramp.target, ramp.growth)?.let { goal - it }
    val now = setsOf(ramp.target)

    return copy(
        blocks = blocks.map { block ->
            block.copy(exercises = block.exercises.map { planned ->
                if (planned.exerciseKey != key) return@map planned
                val field = ramp.growth.field!!
                val current = planned[field]
                val moved = when {
                    gap == null -> planned.with(field, goal)
                    current == null -> planned
                    else -> planned.with(field, (current + gap).coerceAtLeast(if (field == Field.WEIGHT) 0.0 else 1.0))
                }
                // L'exercice présent deux fois dans la séance partage la baisse au prorata.
                if (now == 0 || row.sets == now || !moved.type.inSets) moved
                else moved.with(Field.SETS, (moved.workingSets * row.sets / now.toDouble()).coerceAtLeast(1.0).roundToInt().toDouble())
            })
        },
    )
}

/** Allège une séance entière : moins de séries en muscu, moins loin ou moins longtemps en endurance. */
fun Session.eased(library: Library, setsCut: Int = DEFAULT_SETS_CUT, distanceCut: Int = DEFAULT_DISTANCE_CUT): Session = if (isDone) this else copy(
    blocks = blocks.map { block ->
        block.copy(exercises = block.exercises.map { planned ->
            when {
                planned.type.inSets -> planned.with(Field.SETS, (planned.workingSets * (100 - setsCut) / 100.0).roundToInt().coerceAtLeast(1).toDouble())
                !library.activityOf(planned).isEndurance -> planned
                planned.type == EffortType.DISTANCE -> planned.meters?.let { planned.with(Field.METERS, Growth.METERS.clean(it * (100 - distanceCut) / 100.0)) } ?: planned
                planned.type == EffortType.DURATION -> planned.seconds?.let { planned.with(Field.SECONDS, Growth.SECONDS.clean(it * (100 - distanceCut) / 100.0)) } ?: planned
                else -> planned
            }
        })
    },
)

fun Plan.easeWeeks(which: Set<Int>, library: Library): Plan = copy(
    weeks = weeks.mapIndexed { i, week -> if (i in which) Week(week.days.map { day -> day.map { it.eased(library) } }) else week },
)
