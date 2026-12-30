package fr.antoninpamart.kadens.plan.model

import kotlin.math.roundToInt

/**
 * Le réalisé à côté du plan. Le plan ne change jamais tout seul : ces fonctions
 * disent ce qui a été fait, et servent de référence à la suite.
 */
sealed interface Outcome {
    /** Pas encore faite, ou faite sans dire quoi : le prévu reste la seule référence. */
    data object Unknown : Outcome

    /** La séance a été faite, ou ratée, sans cet exercice. */
    data object Skipped : Outcome

    /** `held` : toutes les séries prévues sont passées, à la charge et aux répétitions prévues. */
    data class Done(val planned: Planned, val held: Boolean) : Outcome
}

private val Session.done: List<DoneExercise> get() = calendar?.done.orEmpty().takeIf { isDone }.orEmpty()

/** Ce qu'un exercice prévu dans cette séance est devenu. */
fun Session.outcomeOf(planned: Planned, library: Library): Outcome {
    if (isMissed) return Outcome.Skipped
    val block = placeOf(planned.id)?.first ?: return Outcome.Unknown
    val rounds = block.rounds.coerceAtLeast(1)
    if (!planned.type.inSets && library.activityOf(planned).isEndurance) {
        // Une sortie importée est un total : il ne se répartit pas entre plusieurs étapes.
        val steps = exercises.count { !it.type.inSets && library.activityOf(it) == library.activityOf(planned) }
        val total = done.firstOrNull { it.lines.isEmpty() && library[it.exercise]?.activity == library.activityOf(planned) }

        return if (total == null || steps > 1 || rounds > 1) Outcome.Unknown else total.outing(planned)?.let { Outcome.Done(it.rounded(), it.covers(planned)) } ?: Outcome.Unknown
    }
    val same = done.filter { it.exercise == planned.exerciseKey }
    val rank = exercises.filter { it.exerciseKey == planned.exerciseKey }.indexOfFirst { it.id == planned.id }
    val found = same.firstOrNull { it.rank == rank && it.lines.isNotEmpty() }
    if (found == null) return if (planned.type.inSets && done.any { it.lines.isNotEmpty() }) Outcome.Skipped else Outcome.Unknown
    if (!planned.type.inSets) return Outcome.Unknown

    return Outcome.Done(found.like(planned, rounds), held(planned, rounds, found.lines))
}

/** Le réalisé écrit comme une ligne de plan. En plusieurs tours, chaque tour vaut la série la plus courante. */
private fun DoneExercise.like(planned: Planned, rounds: Int): Planned {
    val timed = lines.none { it.reps != null } && lines.any { it.seconds != null }
    val bare = planned.copy(type = if (timed) EffortType.SETS_TIME else EffortType.SETS_REPS, detailed = emptyList())

    return if (rounds > 1) bare.copy(sets = planned.workingSets, reps = reps, weightKg = weightKg, seconds = seconds) else bare.withLines(lines).let { if (lines.distinct().size == 1) it.withoutDetailedSets() else it }
}

/** Une sortie, dite comme le plan la demande : en distance ou en durée. */
private fun DoneExercise.outing(planned: Planned): Planned? {
    if (meters == null && seconds == null) return null

    return planned.copy(
        type = if (meters == null || planned.type == EffortType.DURATION && seconds != null) EffortType.DURATION else EffortType.DISTANCE,
        meters = meters, seconds = seconds, zone = null,
        pace = if (meters != null && meters > 0 && seconds != null) (seconds * 1000.0 / meters).roundToInt() else null,
    )
}

/** 10 043 m se lit 10 km, et ne fait pas un écart de 43 m avec la semaine d'après. */
private fun Planned.rounded(): Planned = copy(
    meters = meters?.let { if (it >= 1000) (it / 100.0).roundToInt() * 100 else it },
    seconds = seconds?.let { if (it >= 600) (it / 60.0).roundToInt() * 60 else it },
)

/** À 5 % près : une montre n'arrête pas une sortie de 10 km à 10 000 m. */
private fun Planned.covers(planned: Planned): Boolean {
    val field = if (planned.type == EffortType.DISTANCE) Field.METERS else Field.SECONDS
    val goal = planned[field] ?: return true

    return (this[field] ?: return true) >= goal * .95
}

private fun held(planned: Planned, rounds: Int, lines: List<SetLine>): Boolean {
    val each = planned.withDetailedSets().detailed.filter { it.type.isWork }
    val goals = List(rounds) { each }.flatten()

    return lines.size >= goals.size && goals.zip(lines).all { (goal, set) ->
        (goal.weightKg == null || (set.weightKg ?: 0.0) >= goal.weightKg) &&
            (if (planned.type == EffortType.SETS_TIME) goal.seconds == null || (set.seconds ?: 0) >= goal.seconds else goal.reps == null || (set.reps ?: 0) >= goal.reps)
    }
}

/** L'écart entre un réalisé et un prévu. Une charge laissée libre ne se compare pas. */
fun changeAround(before: Planned, now: Planned, activity: Activity = Activity.GYM): String? {
    if (before.type != now.type) return null
    // L'allure d'une sortie n'est jamais celle du plan à la seconde près.
    if (!before.type.inSets) return change(before.copy(pace = null, zone = null), now.copy(pace = null, zone = null), activity)
    val free = (before[Field.WEIGHT] == null || now[Field.WEIGHT] == null)

    return if (free) change(before.with(Field.WEIGHT, null), now.with(Field.WEIGHT, null), activity) else change(before, now, activity)
}

/**
 * Les valeurs du réalisé dans la ligne à venir. Le repos, l'effort et la consigne
 * restent ceux du plan. Des répétitions irrégulières à la même charge (8, 8, 6, 5) sont
 * un essai pas encore réussi, pas un objectif : seule la charge est reprise.
 */
fun Planned.adopt(done: Planned): Planned = when {
    !type.inSets || done.type != type -> this
    done.detailed.isNotEmpty() && done.detailed.map { it.weightKg }.distinct().size == 1 -> with(Field.WEIGHT, done.weightKg)
    else -> copy(sets = done.sets, reps = done.reps, weightKg = done.weightKg, seconds = done.seconds, detailed = done.detailed)
}

/** Ce à quoi se compare une ligne : le réalisé s'il existe, sinon le prévu. */
data class Reference(
    val week: Int,
    /** Ce que la semaine `week` prévoyait. */
    val planned: Planned,
    val done: Planned? = null,
    val held: Boolean = false,
    /** Une semaine plus proche où l'exercice était prévu et n'a pas été fait. */
    val skipped: Int? = null,
) {
    val value: Planned get() = done ?: planned
}

/**
 * La dernière fois que l'exercice a compté avant `week` : la même séance d'abord, au
 * même rang, sinon n'importe où dans le plan. Une séance ratée ne dit rien de la
 * charge : on remonte à la fois d'avant.
 */
fun Plan.reference(week: Int, session: Session, planned: Planned, library: Library): Reference? {
    val rank = session.exercises.filter { it.exerciseKey == planned.exerciseKey }.indexOfFirst { it.id == planned.id }
    val same = (week - 1 downTo 0).flatMap { i ->
        weeks[i].sessions.filter { it.lineage == session.lineage }.asReversed()
            .mapNotNull { before -> before.exercises.filter { it.exerciseKey == planned.exerciseKey }.getOrNull(rank)?.let { Triple(i, before, it) } }
    }
    val elsewhere = if (!planned.type.inSets) emptyList() else (week - 1 downTo 0).flatMap { i ->
        weeks[i].sessions.filter { it.lineage != session.lineage }.flatMap { before -> before.exercises.filter { it.exerciseKey == planned.exerciseKey }.map { Triple(i, before, it) } }
            .sortedWith(compareByDescending(byLoad) { it.third })
    }
    var skipped: Int? = null
    for ((i, before, line) in same + elsewhere) {
        when (val outcome = before.outcomeOf(line, library)) {
            Outcome.Skipped -> skipped = skipped ?: i
            Outcome.Unknown -> return Reference(i, line, skipped = skipped)
            is Outcome.Done -> return Reference(i, line, outcome.planned, outcome.held, skipped)
        }
    }

    // Jamais fait : le prévu reste la seule indication.
    return (same + elsewhere).firstOrNull()?.let { (i, _, line) -> Reference(i, line, skipped = i) }
}

/** L'exercice la dernière fois avant `week`, aux valeurs réalisées si on les connaît. */
fun Plan.latest(week: Int, key: String, library: Library): Planned? {
    val lines = (week - 1 downTo 0).flatMap { i -> weeks[i].sessions.flatMap { session -> session.exercises.filter { it.exerciseKey == key }.map { session to it } }.sortedWith(compareByDescending(byLoad) { it.second }) }

    return lines.firstNotNullOfOrNull { (session, line) ->
        when (val outcome = session.outcomeOf(line, library)) {
            Outcome.Skipped -> null
            Outcome.Unknown -> line
            is Outcome.Done -> line.adopt(outcome.planned)
        }
    } ?: lines.firstOrNull()?.second
}

/** Reprend le réalisé de chaque exercice qui en a un. */
fun Plan.adoptDone(week: Int, session: Session, library: Library): Session = session.exercises.fold(session) { now, planned ->
    val done = reference(week, session, planned, library)?.done ?: return@fold now
    now.updateExercise(planned.id) { it.adopt(done) }
}

/**
 * La séance telle qu'elle a eu lieu, exercices en plus compris. Ce que le site ne
 * sait pas dire (des étapes de course sans sortie importée) reste comme prévu.
 */
fun Session.actual(library: Library): Session {
    if (done.isEmpty()) return this
    val outings = done.filter { it.lines.isEmpty() && library[it.exercise]?.activity?.isEndurance == true }
    val measured = outings.mapNotNull { library[it.exercise]?.activity }.toSet()
    val kept = blocks.map { block ->
        block.copy(exercises = block.exercises.filter { planned ->
            when {
                planned.type.inSets -> outcomeOf(planned, library) == Outcome.Unknown
                library.activityOf(planned).isEndurance -> library.activityOf(planned) !in measured
                else -> done.none { it.exercise == planned.exerciseKey && it.lines.isNotEmpty() }
            }
        })
    }
    val facts = done.filter { it.lines.isNotEmpty() }.map { it.like(Planned(it.exercise), rounds = 1) } + outings.mapNotNull { it.outing(Planned(it.exercise)) }

    return copy(blocks = kept.filter { it.exercises.isNotEmpty() } + Block(facts))
}

/** La semaine telle qu'elle a eu lieu, sans les séances ratées. Pour compter, jamais pour écrire. */
fun Week.actual(library: Library): Week =
    if (!isStarted) this else Week(days.map { day -> day.filterNot { it.isMissed }.map { it.actual(library) } })

fun Plan.actual(library: Library): Plan = copy(weeks = weeks.map { it.actual(library) })

/** Fait sans être prévu ce jour-là. */
val Session.extras: List<DoneExercise> get() = done.filter { it.rank == null && it.lines.isNotEmpty() }

fun describeDone(extra: DoneExercise): String = describeDone(extra.like(Planned(extra.exercise), rounds = 1), Activity.GYM)

/** Au moins une séance faite ou ratée. */
val Week.isStarted: Boolean get() = sessions.any { it.isDone || it.isMissed }

/** Plus rien à venir. */
val Week.isOver: Boolean get() = !isEmpty && sessions.all { it.isDone || it.isMissed }

/** « 14/16 sér. », « 8/10 km » : le fait sur le prévu, `null` s'il n'y a pas d'écart ou rien à en dire. */
fun Session.shortfall(library: Library): String? {
    if (done.isEmpty()) return null
    val activity = mainActivity(this, library)
    if (activity.isEndurance) {
        val planned = km(listOf(this), library, activity)
        val real = km(listOf(actual(library)), library, activity)

        return if (planned == 0.0 || Math.round(planned * 10) == Math.round(real * 10)) null else "${formatNumber(real)}/${formatNumber(planned)} km"
    }
    val planned = gymSets(listOf(this), library)
    val extra = extras.filter { library.activityOf(Planned(it.exercise)) == Activity.GYM }.sumOf { it.lines.size }
    val real = gymSets(listOf(actual(library)), library) - extra

    return if (planned == real) null else "$real/$planned sér."
}

/** Une séance faite, mais en dessous de ce qui était prévu quelque part. */
fun Session.isLighter(library: Library): Boolean = isDone && exercises.any { planned ->
    when (val outcome = outcomeOf(planned, library)) {
        Outcome.Skipped -> true
        Outcome.Unknown -> false
        is Outcome.Done -> !outcome.held
    }
}

/** « 4 × 8 à 80 kg », « 8, 8, 6, 5 à 80 kg », « 2 × 8 à 80 kg, 6 à 75 kg ». */
fun describeDone(done: Planned, activity: Activity): String {
    if (!done.type.inSets || done.detailed.isEmpty()) return describe(done, activity)
    val groups = mutableListOf<MutableList<SetLine>>()
    for (line in done.detailed) if (groups.lastOrNull()?.first()?.weightKg == line.weightKg && groups.isNotEmpty()) groups.last() += line else groups += mutableListOf(line)

    return groups.joinToString(", ") { group ->
        val each = group.map { set -> set.reps?.toString() ?: set.seconds?.let(::formatShortDuration) ?: "?" }
        val effort = if (group.size > 1 && each.distinct().size == 1) "${group.size} × ${each.first()}" else each.joinToString(if (groups.size > 1) "/" else ", ")
        effort + (group.first().weightKg?.let { " à ${formatKg(it)} kg" } ?: "")
    }
}

// --- Le suivi ----------------------------------------------------------------

/** Le réalisé a été noté, pas seulement « faite ». */
val Session.hasDetail: Boolean get() = done.isNotEmpty()

/** Les séances faites de la semaine, telles qu'elles ont eu lieu. */
fun Week.done(library: Library): Week = Week(days.map { day -> day.filter { it.isDone }.map { it.actual(library) } })

enum class FactKind { AS_PLANNED, DIFFERENT, SKIPPED, EXTRA, UNTOLD }

/**
 * Un exercice d'une séance suivie : ce qui était demandé, ce qui a été fait.
 * `UNTOLD` : rien n'a été noté pour lui, on ne le remplace pas par une autre fois.
 */
data class Fact(val exercise: String, val kind: FactKind, val planned: String? = null, val done: String? = null)

/** La séance exercice par exercice, dans l'ordre du plan, puis ce qui a été fait en plus. */
fun Session.facts(library: Library): List<Fact> {
    val seen = mutableMapOf<String, Int>()

    return blocks.flatMap { block -> block.exercises.map { block.rounds.coerceAtLeast(1) to it } }.map { (rounds, planned) ->
        val key = planned.exerciseKey
        val rank = seen.getOrDefault(key, 0).also { seen[key] = it + 1 }
        val activity = library.activityOf(planned)
        val asked = (if (rounds > 1) "$rounds tours de " else "") + describe(planned, activity)
        val outcome = if (hasDetail) outcomeOf(planned, library) else Outcome.Unknown
        val sets = done.firstOrNull { it.exercise == key && it.rank == rank && it.lines.isNotEmpty() }
        val asPlanned = outcome is Outcome.Done && outcome.held && changeAround(planned, outcome.planned, activity) == null && (planned.type.inSets || planned.pace == null)
        val kind = if (asPlanned) FactKind.AS_PLANNED else FactKind.DIFFERENT
        when {
            sets != null -> Fact(key, kind, asked, sets.say())
            outcome is Outcome.Done -> Fact(key, kind, asked, describeDone(outcome.planned, activity))
            outcome == Outcome.Skipped -> Fact(key, FactKind.SKIPPED, asked)
            else -> Fact(key, FactKind.UNTOLD, asked)
        }
    } + extras.map { Fact(it.exercise, FactKind.EXTRA, done = it.say()) }
}

/** Une série cochée sans valeur a quand même eu lieu. */
private fun DoneExercise.say(): String =
    if (lines.all { it.reps == null && it.seconds == null }) plural(lines.size, "série") + (weightKg?.let { " à ${formatKg(it)} kg" } ?: "") else describeDone(this)

/** Les sorties importées qu'on ne peut pas rendre à une étape précise : un fractionné n'a que son total. */
fun Session.totals(library: Library): List<String> {
    val told = exercises.filter { !it.type.inSets && outcomeOf(it, library) is Outcome.Done }.map { library.activityOf(it) }.toSet()

    return done.filter { it.lines.isEmpty() }.mapNotNull { total ->
        val activity = library[total.exercise]?.activity?.takeIf { it.isEndurance && it !in told } ?: return@mapNotNull null
        total.outing(Planned(total.exercise))?.rounded()?.let { describe(it, activity) }
    }
}
