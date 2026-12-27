package fr.antoninpamart.kadens.plan.model

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.roundToInt

/** 80.0 → « 80 », 41.25 → « 41,25 ». */
fun formatKg(value: Double): String =
    BigDecimal(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',')

/** 6.0 → « 6 », 6.5 → « 6,5 ». */
fun formatNumber(value: Double): String {
    val tenths = Math.round(value * 10)

    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10},${abs(tenths % 10)}"
}

/** 45 → « 45 s », 90 → « 1 min 30 », 4500 → « 1 h 15 ». */
fun formatDuration(seconds: Int): String {
    val minutes = seconds / 60
    val rest = seconds % 60

    return when {
        seconds < 60 -> "$seconds s"
        minutes >= 60 -> if (minutes % 60 == 0) "${minutes / 60} h" else "${minutes / 60} h %02d".format(minutes % 60)
        rest == 0 -> "$minutes min"
        else -> "$minutes min %02d".format(rest)
    }
}

/** Comme `formatDuration`, assez court pour une case : « 45 s », « 1:30 », « 20 min », « 1 h 15 ». */
fun formatShortDuration(seconds: Int): String =
    if (seconds in 60..3599 && seconds % 60 != 0) "%d:%02d".format(seconds / 60, seconds % 60) else formatDuration(seconds)

fun formatMeters(meters: Int): String = if (meters < 1000) "$meters m" else "${formatKg(meters / 1000.0)} km"

fun signed(value: Double, format: (Double) -> String): String =
    (if (value < 0) "−" else "+") + format(abs(value))

fun plural(count: Int, one: String, many: String = one + "s"): String = "$count ${if (count > 1) many else one}"

/** L'unité d'allure de chaque sport (`App\Enum\PaceUnit`). On enregistre toujours des secondes par kilomètre. */
enum class PaceUnit(val label: String, private val meters: Int) {
    PER_KM("min/km", 1000),
    KMH("km/h", 0),
    PER_100M("min/100 m", 100),
    PER_500M("min/500 m", 500);

    fun format(secondsPerKm: Int): String {
        if (this == KMH) return if (secondsPerKm <= 0) "0" else formatNumber(3600.0 / secondsPerKm)
        val seconds = (secondsPerKm * meters / 1000.0).roundToInt()

        return "%d:%02d".format(seconds / 60, seconds % 60)
    }

    fun parse(text: String): Int? {
        if (this == KMH) return number(text)?.takeIf { it > 0 }?.let { (3600 / it).roundToInt() }

        // « 530 » : personne ne court à 530 min/km.
        val clean = text.trim().replace(Regex("^(\\d{1,2})(\\d\\d)$"), "$1:$2").let { if (text.trim().length < 3) text else it }

        return clock(clean, 60.0)?.takeIf { it > 0 }?.let { (it * 1000.0 / meters).roundToInt() }
    }

    /** « Plus vite » n'est pas « plus haut » : le bouton + monte le chiffre affiché. */
    fun step(secondsPerKm: Int, up: Boolean): Int = when (this) {
        KMH -> {
            val kmh = Math.round(3600.0 / secondsPerKm * 2) / 2.0
            (3600 / (kmh + if (up) 0.5 else -0.5).coerceIn(1.0, 100.0)).roundToInt()
        }
        PER_KM -> (secondsPerKm + if (up) 5 else -5).coerceIn(90, 1800)
        PER_100M -> (secondsPerKm + if (up) 10 else -10).coerceIn(400, 6000)
        PER_500M -> (secondsPerKm + if (up) 2 else -2).coerceIn(120, 1200)
    }

    companion object {
        fun of(activity: Activity): PaceUnit = when (activity) {
            Activity.CYCLING -> KMH
            Activity.SWIMMING -> PER_100M
            Activity.OTHER -> PER_500M
            else -> PER_KM
        }
    }
}

private fun number(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 && it.isFinite() }

/**
 * « 1:30 », « 1:05:00 », ou un nombre seul dans l'unité donnée en secondes.
 *
 * Le clavier à chiffres d'Android n'a pas de deux-points : « 5,30 » se lit 5:30.
 */
private fun clock(text: String, unit: Double): Int? {
    val clean = text.trim().replace(Regex("^(\\d+)[.,](\\d\\d)$"), "$1:$2")
    if (':' !in clean) return number(clean)?.let { (it * unit).roundToInt() }
    val parts = clean.split(':').map { it.toIntOrNull()?.takeIf { part -> part >= 0 } ?: return null }

    return if (parts.size > 3 || parts.drop(1).any { it > 59 }) null else parts.fold(0) { total, part -> total * 60 + part }
}

/** La valeur d'une case. */
fun formatField(field: Field, value: Double?, activity: Activity): String = when {
    value == null -> "–"
    field == Field.WEIGHT -> formatKg(value)
    field == Field.SECONDS || field == Field.CAP -> formatShortDuration(value.toInt())
    field == Field.REST -> if (value == 0.0) "aucun" else formatShortDuration(value.toInt())
    field == Field.METERS -> formatMeters(value.toInt())
    field == Field.PACE -> PaceUnit.of(activity).format(value.toInt())
    field == Field.ZONE -> "Z${value.toInt()}"
    else -> "${value.toInt()}"
}

/** La même, avec son unité quand elle manque : pour le clavier et les phrases. */
fun formatFieldWithUnit(field: Field, value: Double?, activity: Activity): String = when {
    value == null && field == Field.WEIGHT -> "poids du corps"
    value == null -> "–"
    field == Field.WEIGHT -> "${formatKg(value)} kg"
    field == Field.PACE -> "${formatField(field, value, activity)} ${PaceUnit.of(activity).label.removePrefix("min")}".trim()
    else -> formatField(field, value, activity)
}

/** La valeur telle qu'on la réécrit au clavier : relue par `parseField`, elle ne change pas. */
fun typedValue(field: Field, value: Double?, activity: Activity, type: EffortType): String = when {
    value == null -> ""
    field == Field.METERS -> if (activity == Activity.SWIMMING) "${value.toInt()}" else BigDecimal(value / 1000).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',')
    field == Field.SECONDS || field == Field.CAP || field == Field.REST -> {
        val total = value.toInt()
        val inSeconds = field == Field.REST || field == Field.SECONDS && type == EffortType.SETS_TIME
        if (inSeconds && total < 60) "$total" else if (!inSeconds && total % 60 == 0) "${total / 60}" else "%d:%02d".format(total / 60, total % 60)
    }
    field == Field.WEIGHT || field == Field.PACE -> formatField(field, value, activity)
    else -> "${value.toInt()}"
}

/** Ce qu'on écrit au clavier. Vide efface, `Result.failure` si le texte ne veut rien dire. */
fun parseField(field: Field, text: String, activity: Activity, type: EffortType): Result<Double?> {
    if (text.isBlank()) return Result.success(null)
    val value: Double? = when (field) {
        Field.WEIGHT -> number(text)?.takeIf { it <= 1000 }?.takeIf { it > 0 }
        Field.SECONDS -> clock(text, if (type == EffortType.SETS_TIME) 1.0 else 60.0)?.takeIf { it in 1..86_400 }?.toDouble()
        Field.CAP -> clock(text, 60.0)?.takeIf { it in 1..86_400 }?.toDouble()
        Field.REST -> clock(text, 1.0)?.takeIf { it <= 3600 }?.toDouble()
        Field.PACE -> PaceUnit.of(activity).parse(text)?.takeIf { it in 30..36_000 }?.toDouble()
        // En kilomètres, sauf en natation. Un « m » final force les mètres.
        Field.METERS -> {
            val clean = text.trim().lowercase()
            val inMeters = clean.endsWith("m") && !clean.endsWith("km") || activity == Activity.SWIMMING && !clean.endsWith("km")
            number(clean.removeSuffix("km").removeSuffix("m"))?.let { Math.round(if (inMeters) it else it * 1000).toDouble() }?.takeIf { it in 1.0..1_000_000.0 }
        }
        Field.ZONE -> number(text.trim().removePrefix("Z").removePrefix("z"))?.takeIf { it in 1.0..5.0 }?.let { it.toInt().toDouble() }
        Field.SETS -> number(text)?.takeIf { it in 1.0..MAX_SETS.toDouble() }?.let { it.toInt().toDouble() }
        else -> number(text)?.takeIf { it in 1.0..1000.0 }?.let { it.toInt().toDouble() }
    }

    return if (value == null) Result.failure(IllegalArgumentException(text)) else Result.success(value)
}

/** « 4 × 8 à 80 kg », « 3 × 45 s », « 8 km à 5:30 Z2 », « 10 min, max de reps ». */
fun describe(planned: Planned, activity: Activity = Activity.GYM): String = when (planned.type) {
    EffortType.SETS_REPS -> {
        val lines = planned.detailed.filter { it.type.isWork }
        val reps = lines.mapNotNull { it.reps }.distinct()
        if (reps.size > 1) lines.joinToString("/") { "${it.reps ?: "?"}" } + weight(planned[Field.WEIGHT])
        else lift(planned.workingSets, planned[Field.REPS]?.toInt()?.toString(), planned[Field.WEIGHT])
    }
    EffortType.SETS_TIME -> lift(planned.workingSets, planned[Field.SECONDS]?.toInt()?.let(::formatShortDuration), planned[Field.WEIGHT])
    EffortType.AMRAP -> "${formatDuration(planned.seconds ?: 0)}, ${planned.targetReps?.let { "viser $it reps" } ?: "max de reps"}"
    EffortType.FOR_TIME -> "${planned.targetReps ?: "?"} reps au plus vite" + (planned.capSeconds?.let { ", ${formatDuration(it)} max" } ?: "")
    EffortType.DISTANCE, EffortType.DURATION -> listOfNotNull(
        if (planned.type == EffortType.DISTANCE) planned.meters?.let(::formatMeters) else planned.seconds?.let(::formatDuration),
        planned.pace?.let { "à ${formatFieldWithUnit(Field.PACE, it.toDouble(), activity)}" },
        planned.zone?.let { "Z$it" },
    ).joinToString(" ")
}

fun describe(last: LastTime): String = lift(last.sets, (last.reps?.toString() ?: last.seconds?.let(::formatShortDuration)), last.weightKg)

fun describe(best: Best): String = when {
    best.weightKg != null && best.reps != null -> "${best.reps} × ${formatKg(best.weightKg)} kg"
    best.weightKg != null -> "${formatKg(best.weightKg)} kg"
    best.seconds != null -> formatDuration(best.seconds)
    else -> "${best.reps ?: 0} répétitions"
}

private fun lift(sets: Int, each: String?, kg: Double?): String = (if (each == null) "$sets" else "$sets × $each") + weight(kg)

private fun weight(kg: Double?): String = if (kg == null) "" else " à ${formatKg(kg)} kg"

/** Le lien d'un plan, réduit à quelques semaines. C'est un filtre : le lien entier s'en déduit. */
fun shareLink(url: String, weeks: IntRange?): String = when {
    weeks == null -> url
    weeks.first == weeks.last -> "$url/semaines/${weeks.first + 1}"
    else -> "$url/semaines/${weeks.first + 1}-${weeks.last + 1}"
}
