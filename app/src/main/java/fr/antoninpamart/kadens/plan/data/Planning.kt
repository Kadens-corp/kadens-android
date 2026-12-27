package fr.antoninpamart.kadens.plan.data

import fr.antoninpamart.kadens.plan.model.BlockRole
import fr.antoninpamart.kadens.plan.model.Exercise
import fr.antoninpamart.kadens.plan.model.GymSession
import fr.antoninpamart.kadens.plan.model.LastTime
import fr.antoninpamart.kadens.plan.model.Library
import fr.antoninpamart.kadens.plan.model.PlannedExercise
import fr.antoninpamart.kadens.plan.model.RunBlock
import fr.antoninpamart.kadens.plan.model.RunSession
import fr.antoninpamart.kadens.plan.model.RunStep
import fr.antoninpamart.kadens.plan.model.Session
import fr.antoninpamart.kadens.plan.model.TargetArea
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** La réponse de `GET /api/planning` (`docs/api-mobile.md` §6.14 du dépôt du site). */
@Serializable
data class Planning(
    val exerciseLanguage: String,
    val bodySilhouette: String,
    val exercises: List<ApiExercise>,
    val workouts: List<ApiWorkout>,
)

@Serializable
data class ApiExercise(
    val id: Int,
    val key: String? = null,
    val name: String,
    val nameEn: String? = null,
    val activity: String,
    val targetAreas: List<TargetArea>,
    val primaryAreas: List<TargetArea>,
    val timesDone: Int,
    val last: ApiLast? = null,
)

@Serializable
data class ApiLast(val date: String, val workingSets: Int, val sets: List<ApiSets>)

@Serializable
data class ApiSets(val count: Int, val reps: Int? = null, val weightKg: Double? = null, val durationSeconds: Int? = null)

@Serializable
data class ApiWorkout(val id: Int, val title: String, val timesDone: Int, val blocks: List<ApiBlock>)

@Serializable
data class ApiBlock(val role: BlockRole? = null, val rounds: Int, val steps: List<ApiStep>)

@Serializable
data class ApiStep(
    val exerciseId: Int,
    val sets: Int,
    val reps: Int? = null,
    val weightKg: Double? = null,
    val durationSeconds: Int? = null,
    val distanceMeters: Int? = null,
    val paceSecondsPerKm: Int? = null,
    val intensityZone: String? = null,
)

private val json = Json { ignoreUnknownKeys = true }

fun parsePlanning(text: String): Planning = json.decodeFromString(text)

private const val RUNNING = "running"
private val ENDURANCE = setOf(RUNNING, "cycling", "swimming")

/** La clé d'import est la même que celle de la bibliothèque embarquée. Un exercice perso n'en a pas. */
private val ApiExercise.libraryKey: String get() = key ?: "id:$id"

fun Planning.library(): Library = exercises.filter { it.activity !in ENDURANCE }.associate { row ->
    val english = row.nameEn.takeIf { exerciseLanguage == "en" }
    row.libraryKey to Exercise(
        key = row.libraryKey,
        name = english ?: row.name,
        // L'autre langue reste cherchable.
        nameEn = if (english == null) row.nameEn else row.name,
        areas = row.targetAreas,
        primary = row.primaryAreas,
        timesDone = row.timesDone,
        last = row.last?.summary(),
    )
}

/** Les séries identiques les plus nombreuses, et non la plus lourde : un essai isolé ne dit pas où on en est. */
private fun ApiLast.summary(): LastTime? {
    val usual = sets.maxWithOrNull(compareBy({ it.count }, { it.weightKg ?: 0.0 })) ?: return null

    return LastTime(date, workingSets, usual.reps, usual.weightKg, usual.durationSeconds)
}

/** Une séance du compte, prête à poser. `leftOut` : les lignes de cardio qu'une séance de muscu ne sait pas porter. */
class SavedSession(val session: Session, val leftOut: Int)

/** Les séances de muscu et de course. Le vélo et la natation attendent leur éditeur. */
fun Planning.savedSessions(): List<SavedSession> {
    val byId = exercises.associateBy { it.id }

    return workouts.mapNotNull { workout ->
        val activities = workout.blocks.flatMap { it.steps }.mapNotNull { byId[it.exerciseId]?.activity }
        when {
            activities.isEmpty() -> null
            activities.all { it == RUNNING } -> SavedSession(workout.toRun(), 0)
            activities.all { it in ENDURANCE } -> null
            else -> SavedSession(workout.toGym(byId), activities.count { it in ENDURANCE })
        }
    }
}

private fun ApiWorkout.toRun() = RunSession(
    title = title,
    blocks = blocks.filter { it.steps.isNotEmpty() }.map { block ->
        RunBlock(
            steps = block.steps.map { step ->
                RunStep(
                    meters = step.distanceMeters,
                    seconds = step.durationSeconds.takeIf { step.distanceMeters == null },
                    pace = step.paceSecondsPerKm?.takeIf { it > 0 },
                    zone = step.intensityZone?.removePrefix("z")?.toIntOrNull(),
                )
            },
            rounds = block.rounds,
            role = block.role ?: BlockRole.MAIN,
        )
    },
)

/** Les tours multiplient les séries. Un exercice présent deux fois tient sur une ligne. */
private fun ApiWorkout.toGym(byId: Map<Int, ApiExercise>) = GymSession(
    title = title,
    exercises = blocks
        .flatMap { block -> block.steps.map { block.rounds to it } }
        .mapNotNull { (rounds, step) ->
            val exercise = byId[step.exerciseId]?.takeIf { it.activity !in ENDURANCE } ?: return@mapNotNull null
            PlannedExercise(
                exerciseKey = exercise.libraryKey,
                sets = (step.sets * rounds).coerceAtLeast(1),
                reps = step.reps ?: 10,
                weightKg = step.weightKg,
                seconds = step.durationSeconds.takeIf { step.reps == null },
            )
        }
        .groupBy { it.exerciseKey }
        .map { (_, lines) -> lines.first().copy(sets = lines.sumOf { it.sets }) },
)
