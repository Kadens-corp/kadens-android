package fr.antoninpamart.kadens.plan.model

import kotlin.math.ceil
import kotlin.math.floor

/** Une valeur réglable d'un exercice : ce que porte une case du tableau, et ce que règle le clavier. */
enum class Field(val label: String, val short: String) {
    SETS("séries", "séries"),
    REPS("répétitions", "reps"),
    WEIGHT("charge", "kg"),
    SECONDS("durée", "durée"),
    METERS("distance", "distance"),
    PACE("allure", "allure"),
    ZONE("zone", "zone"),
    TARGET_REPS("répétitions visées", "reps"),
    CAP("temps limite", "limite"),
    REST("repos", "repos"),
}

/** Les séries de travail, ou `null` si l'exercice n'est pas détaillé. */
private val Planned.work: List<SetLine>? get() = detailed.filter { it.type.isWork }.ifEmpty { null }

/** La valeur d'un champ. Avec des séries détaillées, la plus haute des séries de travail. */
operator fun Planned.get(field: Field): Double? = when (field) {
    Field.SETS -> workingSets.toDouble()
    Field.REPS -> work?.let { sets -> sets.mapNotNull { it.reps }.maxOrNull() } ?: reps.takeIf { work == null }
    Field.WEIGHT -> if (work == null) weightKg else work!!.mapNotNull { it.weightKg }.maxOrNull()
    Field.SECONDS -> if (work == null || !type.inSets) seconds else work!!.mapNotNull { it.seconds }.maxOrNull()
    Field.METERS -> meters
    Field.PACE -> pace
    Field.ZONE -> zone
    Field.TARGET_REPS -> targetReps
    Field.CAP -> capSeconds
    Field.REST -> restSeconds
}?.toDouble()

/** Les séries hors échauffement. */
val Planned.workingSets: Int get() = if (detailed.isEmpty()) sets ?: 0 else detailed.count { it.type.isWork }

/**
 * Règle un champ. Sur des séries détaillées, toutes les séries de travail se
 * décalent du même écart : une pyramide 60, 70, 80 menée à 82,5 devient 62,5,
 * 72,5, 82,5. L'échauffement ne bouge pas.
 */
fun Planned.with(field: Field, value: Double?): Planned = when (field) {
    Field.SETS -> withSets(value?.toInt() ?: 1)
    Field.REPS -> shift(Field.REPS, value).copy(reps = value?.toInt())
    Field.WEIGHT -> shift(Field.WEIGHT, value).copy(weightKg = value)
    Field.SECONDS -> shift(Field.SECONDS, value).copy(seconds = value?.toInt())
    Field.METERS -> copy(meters = value?.toInt())
    Field.PACE -> copy(pace = value?.toInt())
    Field.ZONE -> copy(zone = value?.toInt())
    Field.TARGET_REPS -> copy(targetReps = value?.toInt())
    Field.CAP -> copy(capSeconds = value?.toInt())
    Field.REST -> copy(restSeconds = value?.toInt())
}

private operator fun SetLine.get(field: Field): Double? = when (field) {
    Field.REPS -> reps?.toDouble()
    Field.WEIGHT -> weightKg
    else -> seconds?.toDouble()
}

private fun SetLine.with(field: Field, value: Double?): SetLine = when (field) {
    Field.REPS -> copy(reps = value?.toInt())
    Field.WEIGHT -> copy(weightKg = value)
    else -> copy(seconds = value?.toInt())
}

private fun Planned.shift(field: Field, value: Double?): Planned {
    if (detailed.isEmpty()) return this
    val top = this[field]
    val floor = if (field == Field.WEIGHT) 0.0 else 1.0

    return copy(
        detailed = detailed.map { line ->
            val now = line[field]
            when {
                !line.type.isWork -> line
                value == null -> line.with(field, null)
                // Personne n'avait de valeur : tout le monde reçoit la même.
                top == null -> line.with(field, value)
                now == null -> line
                else -> line.with(field, (now + value - top).coerceAtLeast(floor))
            }
        },
    )
}

/** Ajoute des copies de la dernière série, ou retire par la fin. L'échauffement reste. */
private fun Planned.withSets(count: Int): Planned {
    val wanted = count.coerceIn(1, MAX_SETS)
    if (detailed.isEmpty()) return copy(sets = wanted)

    var lines = detailed
    while (lines.count { it.type.isWork } > wanted) {
        val last = lines.indexOfLast { it.type.isWork }
        lines = lines.filterIndexed { i, _ -> i != last }
    }
    while (lines.count { it.type.isWork } < wanted) {
        lines = lines + (lines.lastOrNull { it.type.isWork } ?: SetLine(reps = reps, weightKg = weightKg, seconds = seconds)).copy(type = SetType.NORMAL)
    }

    return copy(sets = wanted, detailed = lines)
}

const val MAX_SETS = 50

/** Une ligne par série, à partir des valeurs communes. */
fun Planned.withDetailedSets(): Planned =
    if (detailed.isNotEmpty()) this else copy(detailed = List((sets ?: 1).coerceAtLeast(1)) { SetLine(reps = reps, weightKg = weightKg, seconds = seconds.takeIf { type == EffortType.SETS_TIME }) })

/** Écrit les séries détaillées et garde les valeurs communes d'accord avec elles. */
fun Planned.withLines(lines: List<SetLine>): Planned {
    if (lines.none { it.type.isWork }) return this
    val next = copy(detailed = lines)

    return next.copy(sets = next.workingSets, reps = next[Field.REPS]?.toInt(), weightKg = next[Field.WEIGHT], seconds = next[Field.SECONDS]?.toInt())
}

/** Revient à des séries toutes pareilles, sur la plus haute. */
fun Planned.withoutDetailedSets(): Planned = copy(
    sets = workingSets, reps = this[Field.REPS]?.toInt(), weightKg = this[Field.WEIGHT], seconds = this[Field.SECONDS]?.toInt(), detailed = emptyList(),
)

/** Change de type d'effort en gardant ce qui a encore un sens, et en remplissant ce qui manque. */
fun Planned.withType(next: EffortType): Planned {
    if (next == type) return this
    val simple = if (detailed.isEmpty()) this else withoutDetailedSets()

    return simple.copy(type = next).filled()
}

/** Un exercice neuf a des valeurs, jamais des cases vides à remplir une à une. */
fun Planned.filled(): Planned = when (type) {
    EffortType.SETS_REPS -> copy(sets = sets ?: 3, reps = reps ?: 10)
    EffortType.SETS_TIME -> copy(sets = sets ?: 3, seconds = seconds?.takeIf { it < 600 } ?: 45)
    EffortType.AMRAP -> copy(seconds = seconds ?: 600)
    EffortType.FOR_TIME -> copy(targetReps = targetReps ?: reps ?: 50)
    EffortType.DISTANCE -> copy(meters = meters ?: 5000)
    EffortType.DURATION -> copy(seconds = seconds?.takeIf { it >= 60 } ?: 1800)
}

/** La valeur d'un cran au-dessus ou en dessous. Vide et poussée vers le haut, une case reçoit une valeur courante. */
fun nextValue(field: Field, value: Double?, up: Boolean, activity: Activity, type: EffortType): Double? {
    if (value == null) return if (up) firstValue(field, activity) else null
    val sign = if (up) 1 else -1

    return when (field) {
        Field.SETS -> (value + sign).coerceIn(1.0, MAX_SETS.toDouble())
        Field.REPS, Field.TARGET_REPS -> (value + sign * (if (value > 30 || (value == 30.0 && up)) 5 else 1)).coerceIn(1.0, 1000.0)
        Field.WEIGHT -> (value + sign * 2.5).takeIf { it > 0 }
        Field.ZONE -> (value + sign).takeIf { it >= 1 }?.coerceAtMost(5.0)
        Field.REST -> (value + sign * (if (value > 180 || (value == 180.0 && up)) 30 else 15)).coerceIn(0.0, 1800.0)
        Field.PACE -> PaceUnit.of(activity).step(value.toInt(), up).toDouble()
        Field.SECONDS, Field.CAP -> snap(value, up, if (type == EffortType.SETS_TIME && value < 120) 5.0 else timeStep(value, up)).coerceAtLeast(5.0)
        Field.METERS -> snap(value, up, distanceStep(value, up, activity)).coerceAtLeast(25.0)
    }
}

private fun firstValue(field: Field, activity: Activity): Double = when (field) {
    Field.SETS -> 3.0
    Field.REPS -> 10.0
    Field.WEIGHT -> 20.0
    Field.SECONDS -> 45.0
    Field.METERS -> 5000.0
    Field.PACE -> when (activity) {
        Activity.CYCLING -> 144.0
        Activity.SWIMMING -> 1200.0
        Activity.OTHER -> 240.0
        else -> 330.0
    }
    Field.ZONE -> 2.0
    Field.TARGET_REPS -> 50.0
    Field.CAP -> 600.0
    Field.REST -> 90.0
}

/** Le multiple suivant du pas : 7 340 m passe à 7 500, puis 8 000. */
private fun snap(value: Double, up: Boolean, step: Double): Double =
    if (up) (floor(value / step) + 1) * step else (ceil(value / step) - 1) * step

private fun timeStep(value: Double, up: Boolean): Double {
    fun below(limit: Double) = if (up) value < limit else value <= limit

    return when {
        below(120.0) -> 15.0
        below(600.0) -> 30.0
        below(1800.0) -> 60.0
        else -> 300.0
    }
}

private fun distanceStep(value: Double, up: Boolean, activity: Activity): Double {
    fun below(limit: Double) = if (up) value < limit else value <= limit

    return when {
        activity == Activity.SWIMMING -> if (below(1000.0)) 50.0 else 100.0
        below(1000.0) -> 100.0
        activity == Activity.CYCLING -> if (below(20_000.0)) 1000.0 else 5000.0
        else -> 500.0
    }
}

/** Les plus longues distances plausibles d'un effort (`App\Service\DistancePlausibility`). Une alerte, jamais un refus. */
fun Planned.suspiciousDistance(activity: Activity): Boolean {
    val limit = when (activity) {
        Activity.RUNNING -> 100_000
        Activity.CYCLING -> 400_000
        Activity.SWIMMING -> 10_000
        else -> 50_000
    }

    return type == EffortType.DISTANCE && (meters ?: 0) > limit
}
