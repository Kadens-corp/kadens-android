package fr.antoninpamart.kadens.plan.model

import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Les types de série du site (`App\Enum\SetType`). Un échauffement ne compte pas dans le volume. */
@Serializable
enum class SetType(val label: String) {
    @SerialName("warmup") WARMUP("Échauffement"),
    @SerialName("normal") NORMAL("Normale"),
    @SerialName("degressive") DEGRESSIVE("Dégressive"),
    @SerialName("to_failure") TO_FAILURE("À l'échec"),
    @SerialName("drop_set") DROP_SET("Drop set");

    val isWork: Boolean get() = this != WARMUP
}

@Serializable
data class SetLine(
    val type: SetType = SetType.NORMAL,
    val reps: Int? = null,
    val weightKg: Double? = null,
    @SerialName("durationSeconds") val seconds: Int? = null,
)

/**
 * Un exercice prescrit. Seuls les champs de son `type` comptent.
 *
 * `linked` : enchaîné avec l'exercice du dessus, sans repos entre les deux. Le
 * superset tient donc à l'ordre, il ne peut pas avoir de trou.
 *
 * `detailed` : les séries une à une. Vide, toutes les séries sont pareilles.
 */
@Serializable
data class Planned(
    @SerialName("exercise") val exerciseKey: String,
    val type: EffortType = EffortType.SETS_REPS,
    val sets: Int? = null,
    val reps: Int? = null,
    val weightKg: Double? = null,
    @SerialName("durationSeconds") val seconds: Int? = null,
    @SerialName("distanceMeters") val meters: Int? = null,
    /** En secondes par kilomètre, quelle que soit l'activité. */
    @SerialName("paceSecondsPerKm") val pace: Int? = null,
    val targetReps: Int? = null,
    val capSeconds: Int? = null,
    /** De 1 à 5. */
    val zone: Int? = null,
    val rpe: Int? = null,
    val restSeconds: Int? = null,
    val notes: String = "",
    val linked: Boolean = false,
    val detailed: List<SetLine> = emptyList(),
    val id: String = newId(),
)

@Serializable
enum class BlockRole(val label: String) {
    @SerialName("warmup") WARMUP("Échauffement"),
    @SerialName("main") MAIN("Entraînement"),
    @SerialName("cooldown") COOLDOWN("Retour au calme"),
}

/** Des exercices joués `rounds` fois : un fractionné est un bloc à plusieurs tours. */
@Serializable
data class Block(
    val exercises: List<Planned> = emptyList(),
    val role: BlockRole = BlockRole.MAIN,
    val rounds: Int = 1,
    val label: String = "",
    val id: String = newId(),
) {
    val title: String get() = label.ifBlank { role.label }
}

@Serializable
enum class SessionStatus {
    @SerialName("planned") PLANNED,
    @SerialName("done") DONE,
    @SerialName("missed") MISSED,
}

/** Ce que le calendrier du site sait d'une séance posée. L'app le lit, elle ne l'écrit jamais. */
@Serializable
data class OnCalendar(val date: String, val status: SessionStatus, val done: List<DoneExercise> = emptyList())

/**
 * Le réalisé d'un exercice : ses séries de travail une à une (`lines`), et les
 * valeurs les plus répétées. Une sortie importée n'a que sa distance et sa durée.
 *
 * `rank` : la combientième fois que l'exercice est prévu dans la séance, `null` s'il
 * a été fait en plus.
 */
@Serializable
data class DoneExercise(
    val exercise: String,
    val sets: Int = 0,
    val reps: Int? = null,
    val weightKg: Double? = null,
    @SerialName("durationSeconds") val seconds: Int? = null,
    @SerialName("distanceMeters") val meters: Int? = null,
    val rank: Int? = null,
    val lines: List<SetLine> = emptyList(),
)

@Serializable
data class Session(
    val id: String = newId(),
    /** Vide : l'app en donne un (`sessionTitle`). */
    val title: String = "",
    val description: String = "",
    /** Jamais montrées à un autre que leur propriétaire. */
    val notes: String = "",
    /** La consigne de ce jour-là, pour l'athlète. */
    val note: String = "",
    val blocks: List<Block> = emptyList(),
    /**
     * La séance de bibliothèque dont celle-ci est une copie. Les copies d'une même
     * séance se reconnaissent d'une semaine à l'autre, même renommées.
     */
    val lineage: String = id,
    val calendar: OnCalendar? = null,
) {
    val exercises: List<Planned> get() = blocks.flatMap { it.exercises }
    val isEmpty: Boolean get() = blocks.all { it.exercises.isEmpty() }

    /** Ouverte et pas encore remplie : elle disparaît si on la quitte ainsi. */
    val isDraft: Boolean get() = isEmpty && title.isBlank()
    val isDone: Boolean get() = calendar?.status == SessionStatus.DONE
    val isMissed: Boolean get() = calendar?.status == SessionStatus.MISSED
}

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

/** Le plan tel que le serveur l'a donné la dernière fois. */
@Serializable
data class OnServer(
    val revision: String,
    /** Change quand une séance posée est faite, manquée ou déplacée, sans que le plan ait bougé. */
    val calendarStamp: String = "",
    val shareUrl: String? = null,
    /** Le lundi de la première semaine posée au calendrier. */
    val startsOn: String? = null,
)

@Serializable
data class Plan(
    val name: String,
    val weeks: List<Week>,
    val description: String = "",
    /** Jamais montrées à un autre que leur propriétaire. */
    val notes: String = "",
    val goals: List<Int> = emptyList(),
    /** L'athlète à qui appartient le plan, `null` pour soi. */
    val athlete: Int? = null,
    val server: OnServer? = null,
    /** Modifié depuis le dernier envoi. */
    val changed: Boolean = true,
    val id: String = newId(),
) {
    val sessions: List<Session> get() = weeks.flatMap { it.sessions }

    companion object {
        const val MAX_WEEKS = 52
    }
}

/** Une séance de la bibliothèque, hors de tout plan. */
@Serializable
data class SavedSession(
    val session: Session,
    val timesDone: Int = 0,
    val athlete: Int? = null,
    /** Vide : le serveur ne la connaît pas encore. */
    val revision: String = "",
    val shareUrl: String? = null,
    val changed: Boolean = true,
) {
    val id: String get() = session.id
}

/**
 * Tout ce que l'app retient. `exercises` : ceux créés ou corrigés ici et pas encore
 * envoyés. Les listes `deleted…` : ce que le serveur ne sait pas encore supprimé.
 */
@Serializable
data class PlanBook(
    val plans: List<Plan> = emptyList(),
    val currentId: String? = null,
    val sessions: List<SavedSession> = emptyList(),
    val exercises: List<Exercise> = emptyList(),
    val deletedPlans: List<String> = emptyList(),
    val deletedSessions: List<String> = emptyList(),
) {
    val current: Plan? get() = plans.firstOrNull { it.id == currentId } ?: plans.firstOrNull()

    /** Déjà connue du site, elle y sera supprimée au prochain envoi. */
    fun withoutSession(id: String): PlanBook {
        val known = sessions.any { it.id == id && it.revision.isNotEmpty() }

        return copy(sessions = sessions.filterNot { it.id == id }, deletedSessions = if (known) deletedSessions + id else deletedSessions)
    }
}

fun newId(): String = UUID.randomUUID().toString()

/** La même séance, indépendante : corriger l'une ne touche pas l'autre. Son calendrier ne la suit pas. */
fun Session.duplicate(): Session = copy(id = newId(), calendar = null)

/** Ce que la séance demande, sans ce qui distingue deux copies. */
private fun Session.content() = Triple(title, note, blocks.map { block -> block.copy(id = "", exercises = block.exercises.map { it.copy(id = "") }) })

fun Session.sameContentAs(other: Session): Boolean = content() == other.content()

fun Week.sameContentAs(other: Week): Boolean =
    days.map { day -> day.map { it.content() } } == other.days.map { day -> day.map { it.content() } }

/** La première semaine d'avant dont celle-ci est la copie exacte. */
fun Plan.sameAs(week: Int): Int? =
    if (weeks[week].isEmpty) null else (0 until week).firstOrNull { weeks[it].sameContentAs(weeks[week]) }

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

fun Plan.weekOf(id: String): Int = weeks.indexOfFirst { it.dayOf(id) >= 0 }

fun Plan.findSession(id: String): Session? = weeks.firstNotNullOfOrNull { it.findSession(id) }

/** Déposée sur son propre jour, la séance ne bouge pas (elle ne passe pas en dernier). */
fun Plan.moveSession(id: String, toWeek: Int, toDay: Int): Plan {
    val from = weekOf(id)
    val session = findSession(id) ?: return this
    if (from == toWeek && weeks[from].dayOf(id) == toDay) return this

    return updateWeek(from) { it.removeSession(id) }.updateWeek(toWeek) { it.addSession(toDay, session) }
}

fun Plan.copySession(id: String, toWeeks: Collection<Int>, toDays: Collection<Int>): Plan {
    val session = findSession(id) ?: return this

    return toWeeks.fold(this) { plan, week ->
        plan.updateWeek(week) { toDays.fold(it) { days, day -> days.addSession(day, session.duplicate()) } }
    }
}

/** Recopie la semaine `from` sur d'autres, en écrasant ce qu'elles portaient, sauf les séances déjà faites. */
fun Plan.copyWeek(from: Int, to: Collection<Int>): Plan {
    val source = weeks[from]

    return copy(
        weeks = weeks.mapIndexed { i, week ->
            if (i == from || i !in to) return@mapIndexed week
            Week(source.days.mapIndexed { day, sessions ->
                week.days[day].filter { it.isDone } + sessions.map { it.duplicate() }
            })
        },
    )
}

fun Plan.addWeeks(count: Int): Plan =
    copy(weeks = weeks + List(count.coerceAtMost(Plan.MAX_WEEKS - weeks.size)) { Week() })

/** Les semaines suivantes remontent. Un plan garde toujours une semaine. */
fun Plan.removeWeeks(which: Set<Int>): Plan =
    copy(weeks = weeks.filterIndexed { i, _ -> i !in which }.ifEmpty { listOf(Week()) })

/** Un plan neuf, au même contenu : rien ne le relie au calendrier ni au lien de partage du premier. */
fun Plan.duplicate(name: String): Plan = copy(
    id = newId(),
    name = name,
    server = null,
    changed = true,
    weeks = weeks.map { week -> Week(week.days.map { day -> day.map { it.duplicate() } }) },
)

fun Session.updateExercise(id: String, change: (Planned) -> Planned): Session =
    copy(blocks = blocks.map { block -> block.copy(exercises = block.exercises.map { if (it.id == id) change(it) else it }) })

fun Session.updateBlock(id: String, change: (Block) -> Block): Session =
    copy(blocks = blocks.map { if (it.id == id) change(it) else it })

/** Le premier exercice d'un bloc n'a personne à qui s'enchaîner. */
private fun List<Planned>.tidy(): List<Planned> = mapIndexed { i, it -> if (i == 0 && it.linked) it.copy(linked = false) else it }

fun Session.removeExercise(id: String): Session = copy(
    blocks = blocks.map { block ->
        val at = block.exercises.indexOfFirst { it.id == id }
        if (at < 0) return@map block
        val left = block.exercises.toMutableList()
        val removed = left.removeAt(at)
        // Le premier d'un superset s'en va : le suivant prend sa place, sans se lier à celui d'avant.
        if (!removed.linked && at < left.size) left[at] = left[at].copy(linked = false)
        block.copy(exercises = left.tidy())
    },
)

/** Ajoute à la fin d'un bloc, ou dans un bloc neuf si la séance est vide. */
fun Session.addExercises(added: List<Planned>, blockId: String? = null): Session {
    val target = blocks.firstOrNull { it.id == blockId }
        ?: blocks.lastOrNull { it.role == BlockRole.MAIN }
        ?: return copy(blocks = blocks.filterNot { it.exercises.isEmpty() } + Block(added))

    return updateBlock(target.id) { it.copy(exercises = it.exercises + added) }
}

/**
 * Déplace un exercice à la place `index` d'un bloc, comptée sans lui. Posé
 * strictement à l'intérieur d'un superset, il le rejoint ; ailleurs, il en sort.
 */
fun Session.moveExercise(id: String, toBlock: String, index: Int): Session {
    val moved = exercises.firstOrNull { it.id == id } ?: return this
    val without = removeExercise(id)

    return without.updateBlock(toBlock) { block ->
        val at = index.coerceIn(0, block.exercises.size)
        val joins = block.exercises.getOrNull(at)?.linked == true
        block.copy(exercises = (block.exercises.take(at) + moved.copy(linked = joins) + block.exercises.drop(at)).tidy())
    }
}

/** Le bloc et la place d'un exercice. */
fun Session.placeOf(id: String): Pair<Block, Int>? =
    blocks.firstNotNullOfOrNull { block -> block.exercises.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { block to it } }

/** Enchaîne avec le suivant, ou détache. */
fun Session.toggleLinkAfter(id: String): Session {
    val (block, at) = placeOf(id) ?: return this
    val next = block.exercises.getOrNull(at + 1) ?: return this

    return updateExercise(next.id) { it.copy(linked = !it.linked) }
}

fun Session.isLinkedToNext(id: String): Boolean =
    placeOf(id)?.let { (block, at) -> block.exercises.getOrNull(at + 1)?.linked } == true

/** L'échauffement passe en tête, le retour au calme à la fin. */
fun Session.addBlock(role: BlockRole): Session {
    val block = Block(role = role)

    return when (role) {
        BlockRole.WARMUP -> copy(blocks = listOf(block) + blocks)
        BlockRole.COOLDOWN -> copy(blocks = blocks + block)
        BlockRole.MAIN -> {
            val at = blocks.indexOfLast { it.role != BlockRole.COOLDOWN } + 1
            copy(blocks = blocks.take(at) + block + blocks.drop(at))
        }
    }
}

fun Session.moveBlock(id: String, by: Int): Session {
    val from = blocks.indexOfFirst { it.id == id }
    val to = from + by
    if (from < 0 || to !in blocks.indices) return this

    return copy(blocks = blocks.toMutableList().apply { add(to, removeAt(from)) })
}

/** Les blocs vides ne servent qu'à la saisie. */
fun Session.withoutEmptyBlocks(): Session = copy(blocks = blocks.filterNot { it.exercises.isEmpty() })
