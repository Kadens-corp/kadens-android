package fr.antoninpamart.kadens.plan.data

import fr.antoninpamart.kadens.plan.model.Activity
import fr.antoninpamart.kadens.plan.model.Best
import fr.antoninpamart.kadens.plan.model.Exercise
import fr.antoninpamart.kadens.plan.model.LastTime
import fr.antoninpamart.kadens.plan.model.Library
import fr.antoninpamart.kadens.plan.model.PlanBook
import fr.antoninpamart.kadens.plan.model.Session
import fr.antoninpamart.kadens.plan.model.TargetArea
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** La réponse de `GET /api/planning` (`docs/api-mobile.md` §6.14 du dépôt du site). */
@Serializable
data class Planning(
    val exerciseLanguage: String = "fr",
    val bodySilhouette: String = "male",
    val exercises: List<ApiExercise> = emptyList(),
    val sessions: List<ApiSession> = emptyList(),
    /** Les séances qui n'existent que dans un plan : on peut les reprendre, pas les modifier. */
    val planSessions: List<ApiSession> = emptyList(),
    val plans: List<ApiPlanRef> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val athletes: List<Athlete> = emptyList(),
    val heartRateZones: List<HeartZone> = emptyList(),
    val feedUrl: String? = null,
)

@Serializable
data class ApiExercise(
    val id: Int,
    val key: String,
    val name: String,
    val nameEn: String? = null,
    val activity: Activity,
    val targetAreas: List<TargetArea> = emptyList(),
    val primaryAreas: List<TargetArea> = emptyList(),
    val description: String? = null,
    val videoUrl: String? = null,
    val imageUrl: String? = null,
    val timesDone: Int = 0,
    val last: ApiLast? = null,
    val best: Best? = null,
    val bestReps: Best? = null,
    val mine: Boolean = false,
)

@Serializable
data class ApiLast(val date: String, val workingSets: Int, val sets: List<ApiSets>)

@Serializable
data class ApiSets(val count: Int, val reps: Int? = null, val weightKg: Double? = null, val durationSeconds: Int? = null)

/** `offProgram` : ce qui a été ajouté à la séance la dernière fois qu'elle a été faite. */
@Serializable
data class ApiSession(
    val session: Session,
    val timesDone: Int = 0,
    val athlete: Int? = null,
    val revision: String = "",
    val shareUrl: String? = null,
    val offProgram: List<OffProgram> = emptyList(),
)

@Serializable
data class OffProgram(val exercise: String, val sets: Int, val reps: Int? = null, val weightKg: Double? = null, val durationSeconds: Int? = null) {
    fun asLast() = LastTime("", sets, reps, weightKg, durationSeconds)
}

@Serializable
data class ApiPlanRef(val id: String, val name: String, val revision: String, val calendarStamp: String = "", val athlete: Int? = null)

@Serializable
data class Goal(val id: Int, val title: String, val date: String)

@Serializable
data class Athlete(val id: Int, val name: String)

@Serializable
data class HeartZone(val zone: Int, val min: Int? = null, val max: Int? = null)

private val json = Json { ignoreUnknownKeys = true }

fun parsePlanning(text: String): Planning = json.decodeFromString(text)

fun Planning.library(): Library = exercises.associate { row ->
    val english = row.nameEn.takeIf { exerciseLanguage == "en" }
    row.key to Exercise(
        key = row.key,
        name = english ?: row.name,
        // L'autre langue reste cherchable.
        nameEn = if (english == null) row.nameEn else row.name,
        activity = row.activity,
        areas = row.targetAreas,
        primary = row.primaryAreas,
        description = row.description.orEmpty(),
        videoUrl = row.videoUrl,
        imageUrl = row.imageUrl,
        timesDone = row.timesDone,
        last = row.last?.summary(),
        best = row.best ?: row.bestReps,
        mine = row.mine,
    )
}

/** Les séries identiques les plus nombreuses, et non la plus lourde : un essai isolé ne dit pas où on en est. */
private fun ApiLast.summary(): LastTime? {
    val usual = sets.maxWithOrNull(compareBy({ it.count }, { it.weightKg ?: 0.0 })) ?: return null

    return LastTime(date, workingSets, usual.reps, usual.weightKg, usual.durationSeconds)
}

/** La 0.2 désignait un exercice perso par son numéro. Il a maintenant une clé, la même partout. */
fun PlanBook.withStableKeys(planning: Planning): PlanBook {
    val keys = planning.exercises.associate { "id:${it.id}" to it.key }
    if (plans.none { plan -> plan.sessions.any { session -> session.exercises.any { it.exerciseKey in keys } } }) return this

    return copy(
        plans = plans.map { plan ->
            plan.copy(weeks = plan.weeks.map { week ->
                week.copy(days = week.days.map { day ->
                    day.map { session ->
                        session.copy(blocks = session.blocks.map { block ->
                            block.copy(exercises = block.exercises.map { it.copy(exerciseKey = keys[it.exerciseKey] ?: it.exerciseKey) })
                        })
                    }
                })
            })
        },
    )
}
