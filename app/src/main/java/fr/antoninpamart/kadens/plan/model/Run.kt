package fr.antoninpamart.kadens.plan.model

/** Une allure ne change pas de sens d'une seconde à l'autre : on la règle par cinq. */
const val PACE_STEP = 5

/** La distance d'une étape, dite ou déduite de sa durée et de son allure. */
fun RunStep.km(): Double? = when {
    meters != null -> meters / 1000.0
    seconds != null && pace != null -> seconds.toDouble() / pace
    else -> null
}

fun RunStep.duration(): Int? = when {
    seconds != null -> seconds
    meters != null && pace != null -> Math.round(meters / 1000.0 * pace).toInt()
    else -> null
}

private fun Iterable<Session>.runSteps(): List<Pair<Int, RunStep>> =
    filterIsInstance<RunSession>().flatMap { it.blocks }.flatMap { block -> block.steps.map { block.rounds to it } }

fun runKm(sessions: Iterable<Session>): Double = sessions.runSteps().sumOf { (rounds, step) -> rounds * (step.km() ?: 0.0) }

/** Le temps de course donné sans allure : il manque au total des kilomètres. */
fun runSecondsWithoutKm(sessions: Iterable<Session>): Int =
    sessions.runSteps().sumOf { (rounds, step) -> if (step.km() == null) rounds * (step.seconds ?: 0) else 0 }

/** « 8 km », « 6 km + 12 min », « 45 min ». */
fun runVolume(sessions: Iterable<Session>): String {
    val km = runKm(sessions)
    val rest = runSecondsWithoutKm(sessions)

    return when {
        rest == 0 -> "${formatNumber(km)} km"
        km == 0.0 -> formatDuration(rest)
        else -> "${formatNumber(km)} km + ${formatDuration(rest)}"
    }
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

/** 330 → « 5:30 ». */
fun formatPace(secondsPerKm: Int): String = "%d:%02d".format(secondsPerKm / 60, secondsPerKm % 60)

fun formatMeters(meters: Int): String = if (meters < 1000) "$meters m" else "${formatKg(meters / 1000.0)} km"

/** « 3 min à 5:20 », « 10 km Z2 ». */
fun describe(step: RunStep): String = listOfNotNull(
    step.meters?.let(::formatMeters) ?: step.seconds?.let(::formatDuration),
    step.pace?.let { "à ${formatPace(it)}" },
    step.zone?.let { "Z$it" },
).joinToString(" ")

/** « 6 min Z1, 2 × (5 min à 5:20 Z3 + 2 min Z1), 6 min Z1 » */
fun describe(session: RunSession): String = session.blocks.joinToString(", ") { block ->
    val steps = block.steps.joinToString(" + ", transform = ::describe)
    when {
        block.rounds == 1 -> steps
        block.steps.size == 1 -> "${block.rounds} × $steps"
        else -> "${block.rounds} × ($steps)"
    }
}
