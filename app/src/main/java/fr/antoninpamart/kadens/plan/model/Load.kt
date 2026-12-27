package fr.antoninpamart.kadens.plan.model

import java.math.BigDecimal
import java.math.RoundingMode

/** Ce que vaut une série pour un muscle secondaire ; elle vaut 1 pour un principal. */
const val SECONDARY_SHARE = 0.5

typealias Library = Map<String, Exercise>

/** Séries par muscle : 1 pour chaque principal, 0,5 pour chaque secondaire. */
fun muscleSets(sessions: Iterable<Session>, library: Library): Map<TargetArea, Double> {
    val total = mutableMapOf<TargetArea, Double>()
    for (planned in sessions.filterIsInstance<GymSession>().flatMap { it.exercises }) {
        val exercise = library[planned.exerciseKey] ?: continue
        for (area in exercise.areas) {
            val share = if (area in exercise.primary) 1.0 else SECONDARY_SHARE
            total[area] = (total[area] ?: 0.0) + planned.sets * share
        }
    }

    return total
}

/** Le poids total soulevé : séries × répétitions × charge. */
fun tonnage(sessions: Iterable<Session>): Double =
    sessions.filterIsInstance<GymSession>().flatMap { it.exercises }
        .sumOf { if (it.seconds == null) it.sets * it.reps * (it.weightKg ?: 0.0) else 0.0 }

fun gymSetCount(sessions: Iterable<Session>): Int =
    sessions.filterIsInstance<GymSession>().sumOf { session -> session.exercises.sumOf { it.sets } }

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

/** Les deux muscles principaux les plus chargés d'une séance. */
fun mainAreas(session: GymSession, library: Library): List<TargetArea> {
    val primary = session.exercises.flatMap { library[it.exerciseKey]?.primary.orEmpty() }.toSet()

    return muscleSets(listOf(session), library)
        .filterKeys { it in primary }
        .entries.sortedByDescending { it.value }
        .take(2)
        .map { it.key }
}

/** « Pectoraux, triceps », sauf titre choisi. */
fun gymTitle(session: GymSession, library: Library): String {
    if (session.title.isNotBlank()) return session.title.trim()

    val top = mainAreas(session, library).map { it.label }

    return if (top.isEmpty()) "Muscu" else top.joinToString(", ").lowercase().replaceFirstChar { it.uppercase() }
}

fun sessionTitle(session: Session, library: Library): String = when (session) {
    is GymSession -> gymTitle(session, library)
    is RunSession -> session.title.trim().ifEmpty { "Course" }
}

/** 80.0 → « 80 », 41.25 → « 41,25 ». */
fun formatKg(value: Double): String =
    BigDecimal(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',')

/** 6.0 → « 6 », 6.5 → « 6,5 ». */
fun formatNumber(value: Double): String {
    val tenths = Math.round(value * 10)

    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10},${Math.abs(tenths % 10)}"
}
