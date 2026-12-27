package fr.antoninpamart.kadens.plan.model

import kotlin.math.ceil
import kotlin.math.roundToInt

/** Ce que vaut une série pour un muscle secondaire ; elle vaut 1 pour un principal. */
const val SECONDARY_SHARE = 0.5

typealias Library = Map<String, Exercise>

fun Library.activityOf(planned: Planned): Activity = this[planned.exerciseKey]?.activity ?: when (planned.type) {
    EffortType.DISTANCE, EffortType.DURATION -> Activity.RUNNING
    else -> Activity.GYM
}

/** Chaque exercice avec le nombre de tours de son bloc. */
private fun Iterable<Session>.rows(): List<Pair<Int, Planned>> =
    flatMap { it.blocks }.flatMap { block -> block.exercises.map { block.rounds.coerceAtLeast(1) to it } }

/**
 * Séries par muscle : 1 pour chaque principal, 0,5 pour chaque secondaire. Comme
 * sur le site, seule la muscu compte : dix kilomètres ne sont pas des séries de mollets.
 */
fun muscleSets(sessions: Iterable<Session>, library: Library): Map<TargetArea, Double> {
    val total = mutableMapOf<TargetArea, Double>()
    for ((rounds, planned) in sessions.rows()) {
        val exercise = library[planned.exerciseKey]?.takeIf { it.activity == Activity.GYM } ?: continue
        val sets = planned.workingSets * rounds
        if (sets == 0) continue
        for (area in exercise.areas) {
            total[area] = (total[area] ?: 0.0) + sets * if (area in exercise.primary) 1.0 else SECONDARY_SHARE
        }
    }

    return total
}

/** Les séries de muscu, sans l'échauffement. */
fun gymSets(sessions: Iterable<Session>, library: Library): Int =
    sessions.rows().filter { (_, planned) -> library.activityOf(planned) == Activity.GYM }.sumOf { (rounds, planned) -> rounds * planned.workingSets }

/** Le poids total soulevé : séries × répétitions × charge. */
fun tonnage(sessions: Iterable<Session>, library: Library): Double = sessions.rows()
    .filter { (_, planned) -> planned.type == EffortType.SETS_REPS && library.activityOf(planned) == Activity.GYM }
    .sumOf { (rounds, planned) ->
        val each = if (planned.detailed.isEmpty()) {
            planned.workingSets * (planned.reps ?: 0) * (planned.weightKg ?: 0.0)
        } else {
            planned.detailed.filter { it.type.isWork }.sumOf { (it.reps ?: 0) * (it.weightKg ?: 0.0) }
        }
        rounds * each
    }

/** La distance d'un effort, dite ou déduite de sa durée et de son allure. */
fun Planned.km(): Double? = when {
    type == EffortType.DISTANCE -> meters?.let { it / 1000.0 }
    type == EffortType.DURATION && seconds != null && (pace ?: 0) > 0 -> seconds.toDouble() / pace!!
    else -> null
}

fun km(sessions: Iterable<Session>, library: Library, activity: Activity): Double = sessions.rows()
    .filter { (_, planned) -> library.activityOf(planned) == activity }
    .sumOf { (rounds, planned) -> rounds * (planned.km() ?: 0.0) }

/** Le temps d'endurance donné sans allure : il manque au total des kilomètres. */
fun secondsWithoutKm(sessions: Iterable<Session>, library: Library, activity: Activity): Int = sessions.rows()
    .filter { (_, planned) -> library.activityOf(planned) == activity && planned.km() == null }
    .sumOf { (rounds, planned) ->
        rounds * when (planned.type) {
            EffortType.DURATION -> planned.seconds ?: 0
            // « 10 × 30 s » de côtes, écrit en séries.
            EffortType.SETS_TIME -> planned.workingSets * (planned.seconds ?: 0)
            else -> 0
        }
    }

/** « 8 km », « 6 km + 12 min », « 45 min », « 1 200 m » : le volume d'une activité d'endurance, vide s'il n'est pas chiffré. */
fun volume(sessions: Iterable<Session>, library: Library, activity: Activity): String {
    val km = km(sessions, library, activity)
    val rest = secondsWithoutKm(sessions, library, activity)
    val distance = if (activity == Activity.SWIMMING || km < 1) "${(km * 1000).roundToInt()} m" else "${formatNumber(km)} km"

    return when {
        km == 0.0 && rest == 0 -> ""
        rest == 0 -> distance
        km == 0.0 -> formatDuration(rest)
        else -> "$distance + ${formatDuration(rest)}"
    }
}

private const val SECONDS_PER_REP = 6
private const val DEFAULT_REST = 180

/**
 * La durée d'un effort, récupérations comprises. Le calcul du site
 * (`WorkoutEstimator`), à l'identique : 6 s par répétition, 3 min de repos par défaut.
 *
 * `chained` : suivi d'un exercice enchaîné, donc sans repos.
 */
fun Planned.estimatedSeconds(chained: Boolean): Int {
    val rest = if (chained) 0 else restSeconds ?: DEFAULT_REST

    return when (type) {
        EffortType.SETS_REPS ->
            if (detailed.isEmpty()) (sets ?: 1).coerceAtLeast(1) * ((reps ?: 10) * SECONDS_PER_REP + rest)
            else detailed.sumOf { (it.reps ?: 10) * SECONDS_PER_REP + rest }
        EffortType.SETS_TIME ->
            if (detailed.isEmpty()) (sets ?: 1).coerceAtLeast(1) * ((seconds ?: 0) + rest)
            else detailed.sumOf { (it.seconds ?: 0) + rest }
        EffortType.AMRAP, EffortType.DURATION -> seconds ?: 0
        EffortType.FOR_TIME -> capSeconds ?: ((targetReps ?: 0) * SECONDS_PER_REP)
        EffortType.DISTANCE -> ((meters ?: 0) / 1000.0 * (pace ?: 0)).roundToInt()
    }
}

fun Block.estimatedSeconds(): Int = rounds.coerceAtLeast(1) *
    exercises.withIndex().sumOf { (i, planned) -> planned.estimatedSeconds(chained = exercises.getOrNull(i + 1)?.linked == true) }

fun Session.estimatedSeconds(): Int = blocks.sumOf { it.estimatedSeconds() }

/** En minutes, arrondi au-dessus, 0 pour une séance vide. */
fun Session.estimatedMinutes(): Int = ceil(estimatedSeconds() / 60.0).toInt()

fun minutes(sessions: Iterable<Session>): Int = sessions.sumOf { it.estimatedMinutes() }

/** Une distance sans allure n'a pas de durée : le total affiché est alors un minimum. */
fun lacksPace(sessions: Iterable<Session>): Boolean =
    sessions.any { session -> session.exercises.any { it.type == EffortType.DISTANCE && it.pace == null && (it.meters ?: 0) > 0 } }

/** La place d'un effort sur un dessin, en secondes. Sans allure, une allure courante : jamais affiché en chiffres. */
fun Planned.drawnSeconds(activity: Activity): Int {
    if (type != EffortType.DISTANCE || pace != null) return estimatedSeconds(chained = true)
    val secondsPerKm = when (activity) {
        Activity.CYCLING -> 150
        Activity.SWIMMING -> 1200
        else -> 360
    }

    return ((meters ?: 0) / 1000.0 * secondsPerKm).roundToInt()
}

/** L'endurance d'une semaine, pour sa barre. */
fun Week.drawnEndurance(library: Library): Int = sessions.flatMap { it.blocks }.sumOf { block ->
    block.rounds.coerceAtLeast(1) * block.exercises.sumOf { planned -> library.activityOf(planned).let { if (it.isEndurance) planned.drawnSeconds(it) else 0 } }
}

/** Les jours (0 = lundi) où un muscle travaille, même en secondaire. */
fun Week.daysTraining(area: TargetArea, library: Library): List<Int> =
    days.indices.filter { day -> area in muscleSets(days[day], library) }

/** Le nombre de séries par semaine où la teinte d'un muscle est au plus foncé. Provisoire. */
const val FULL_LOAD = 12.0

/**
 * L'intensité de la teinte d'un muscle sur la semaine, de 0 (rien) à 1.
 *
 * Une échelle fixe et non relative au muscle le plus chargé : sinon, ajouter du
 * dos ferait pâlir les pectoraux.
 */
fun loadIntensity(sets: Double): Float = (sets / FULL_LOAD).coerceIn(0.0, 1.0).toFloat()

/** Les activités d'une séance, la plus présente d'abord. À égalité, l'ordre de `Activity`. */
fun activities(session: Session, library: Library): List<Activity> =
    session.exercises.groupingBy { library.activityOf(it) }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<Activity, Int>> { it.value }.thenBy { it.key })
        .map { it.key }

fun mainActivity(session: Session, library: Library): Activity = activities(session, library).firstOrNull() ?: Activity.GYM

/** Les deux muscles principaux les plus chargés d'une séance. */
private fun mainAreas(session: Session, library: Library): List<TargetArea> {
    val primary = session.exercises.flatMap { library[it.exerciseKey]?.primary.orEmpty() }.toSet()

    return muscleSets(listOf(session), library)
        .filterKeys { it in primary }
        .entries.sortedByDescending { it.value }
        .take(2)
        .map { it.key }
}

/** Le titre choisi, sinon ce que la séance contient : « Pectoraux, triceps », « Course ». */
fun sessionTitle(session: Session, library: Library): String {
    if (session.title.isNotBlank()) return session.title.trim()
    val activity = mainActivity(session, library)
    if (activity != Activity.GYM) return activity.label
    val top = mainAreas(session, library).map { it.label }

    return if (top.isEmpty()) "Muscu" else top.joinToString(", ").lowercase().replaceFirstChar { it.uppercase() }
}

/** La taille d'une séance, en un mot : « 18 sér. », « 12 km », « 45 min ». */
fun sessionSize(session: Session, library: Library): String {
    val activity = mainActivity(session, library)
    val sets = gymSets(listOf(session), library)

    return when {
        activity.isEndurance -> volume(listOf(session), library, activity).substringBefore(" + ").ifEmpty { "${session.estimatedMinutes()} min" }
        sets > 0 -> "$sets sér."
        else -> "${session.estimatedMinutes()} min"
    }
}

/** Une ligne de sous-titre : « 18 séries, 1 h 05 ». */
fun sessionSummary(session: Session, library: Library): String {
    val parts = mutableListOf<String>()
    for (activity in activities(session, library)) {
        when {
            activity == Activity.GYM -> parts += plural(gymSets(listOf(session), library), "série")
            activity.isEndurance -> parts += volume(listOf(session), library, activity)
        }
    }
    val time = session.estimatedSeconds()
    if (time > 0) parts += formatDuration(session.estimatedMinutes() * 60)

    return parts.filter { it.isNotEmpty() }.distinct().joinToString(", ").ifEmpty { "Séance vide" }
}
