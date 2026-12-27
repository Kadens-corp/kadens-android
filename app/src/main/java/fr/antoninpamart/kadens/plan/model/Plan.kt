package fr.antoninpamart.kadens.plan.model

import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Un exercice de la bibliothèque. `primary` est un sous-ensemble de `areas`,
 * jamais vide si `areas` ne l'est pas.
 *
 * `timesDone` et `last` viennent du compte Kadens.
 */
@Serializable
data class Exercise(
    val key: String,
    val name: String,
    val nameEn: String? = null,
    val areas: List<TargetArea>,
    val primary: List<TargetArea>,
    val timesDone: Int = 0,
    val last: LastTime? = null,
)

/** Ce qui a été fait la dernière fois, ramené aux séries les plus nombreuses. */
@Serializable
data class LastTime(val date: String, val sets: Int, val reps: Int?, val weightKg: Double?, val seconds: Int?)

/** `seconds` : un exercice tenu, compté en durée et non en répétitions. */
@Serializable
data class PlannedExercise(
    val exerciseKey: String,
    val sets: Int = 3,
    val reps: Int = 10,
    val weightKg: Double? = null,
    val seconds: Int? = null,
)

/** Les mêmes séries, répétitions et charge que la dernière fois. */
fun PlannedExercise.like(last: LastTime): PlannedExercise = copy(
    sets = last.sets.coerceAtLeast(1),
    reps = last.reps ?: reps,
    weightKg = last.weightKg,
    seconds = last.seconds.takeIf { last.reps == null },
)

@Serializable
sealed interface Session {
    val id: String

    /** Vide : l'app en donne un (`sessionTitle`). */
    val title: String
}

@Serializable
@SerialName("gym")
data class GymSession(
    override val id: String = newId(),
    override val title: String = "",
    val exercises: List<PlannedExercise> = emptyList(),
) : Session

/** Sans valeur par défaut pour `blocks` : c'est son absence qui signale un ancien fichier (`PlanStore`). */
@Serializable
@SerialName("run")
data class RunSession(
    override val id: String = newId(),
    override val title: String = "",
    val blocks: List<RunBlock>,
) : Session

/** Des étapes jouées `rounds` fois : un fractionné est un bloc à plusieurs tours. */
@Serializable
data class RunBlock(val steps: List<RunStep>, val rounds: Int = 1, val role: BlockRole = BlockRole.MAIN)

@Serializable
enum class BlockRole {
    @SerialName("warmup") WARMUP,
    @SerialName("main") MAIN,
    @SerialName("cooldown") COOLDOWN,
}

/** Une étape se donne en distance ou en durée. `pace` est en secondes par kilomètre, `zone` de 1 à 5. */
@Serializable
data class RunStep(val meters: Int? = null, val seconds: Int? = null, val pace: Int? = null, val zone: Int? = null)

fun simpleRun(meters: Int = 8000) = RunSession(blocks = listOf(RunBlock(listOf(RunStep(meters = meters)))))

/** Sept jours, lundi d'abord. */
@Serializable
data class Week(val days: List<List<Session>> = List(DAYS) { emptyList() }) {
    init {
        require(days.size == DAYS) { "Une semaine a $DAYS jours, pas ${days.size}." }
    }

    val sessions: List<Session> get() = days.flatten()
    val isEmpty: Boolean get() = days.all { it.isEmpty() }

    companion object {
        const val DAYS = 7
    }
}

@Serializable
data class Plan(val id: String = newId(), val name: String, val weeks: List<Week>)

/** Tout ce que l'app retient. */
@Serializable
data class PlanBook(val plans: List<Plan> = emptyList(), val currentId: String? = null) {
    val current: Plan? get() = plans.firstOrNull { it.id == currentId } ?: plans.firstOrNull()
}

fun newId(): String = UUID.randomUUID().toString()

/** La même séance, indépendante : corriger l'une ne touche pas l'autre. */
fun Session.duplicate(): Session = when (this) {
    is GymSession -> copy(id = newId())
    is RunSession -> copy(id = newId())
}

fun Plan.updateWeek(index: Int, change: (Week) -> Week): Plan =
    copy(weeks = weeks.mapIndexed { i, week -> if (i == index) change(week) else week })

fun Week.addSession(day: Int, session: Session): Week =
    copy(days = days.mapIndexed { i, sessions -> if (i == day) sessions + session else sessions })

fun Week.removeSession(id: String): Week =
    copy(days = days.map { sessions -> sessions.filterNot { it.id == id } })

fun Week.replaceSession(session: Session): Week =
    copy(days = days.map { sessions -> sessions.map { if (it.id == session.id) session else it } })

fun Week.dayOf(id: String): Int = days.indexOfFirst { sessions -> sessions.any { it.id == id } }

fun Week.findSession(id: String): Session? = sessions.firstOrNull { it.id == id }

/** Déposée sur son propre jour, la séance ne bouge pas (elle ne passe pas en dernier). */
fun Week.moveSession(id: String, toDay: Int): Week {
    val session = findSession(id) ?: return this

    return if (dayOf(id) == toDay) this else removeSession(id).addSession(toDay, session)
}

fun Week.copySession(id: String, toDays: Collection<Int>): Week {
    val session = findSession(id) ?: return this

    return toDays.fold(this) { week, day -> week.addSession(day, session.duplicate()) }
}

/** Recopie la semaine `from` sur les `count` suivantes, en écrasant ce qu'elles portaient. */
fun Plan.repeatWeek(from: Int, count: Int): Plan {
    val source = weeks[from]

    return copy(
        weeks = weeks.mapIndexed { i, week ->
            if (i in from + 1..from + count) Week(source.days.map { day -> day.map { it.duplicate() } }) else week
        },
    )
}
