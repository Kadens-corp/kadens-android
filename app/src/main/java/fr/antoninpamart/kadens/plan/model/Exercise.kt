package fr.antoninpamart.kadens.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Les activités du site (`App\Enum\ActivityType`), dans le même ordre : il départage une séance mixte. */
@Serializable
enum class Activity(val label: String) {
    @SerialName("gym") GYM("Muscu"),
    @SerialName("running") RUNNING("Course"),
    @SerialName("swimming") SWIMMING("Natation"),
    @SerialName("cycling") CYCLING("Vélo"),
    @SerialName("mobility") MOBILITY("Mobilité"),
    @SerialName("other") OTHER("Autre");

    /** Se compte en distance et en temps, pas en séries. */
    val isEndurance: Boolean get() = this == RUNNING || this == SWIMMING || this == CYCLING
}

/** Les six types d'effort du site (`App\Enum\PrescriptionType`). `cells` : ce qui se règle, dans l'ordre. */
@Serializable
enum class EffortType(val label: String, val cells: List<Field>) {
    @SerialName("sets_reps") SETS_REPS("Répétitions", listOf(Field.SETS, Field.REPS, Field.WEIGHT)),
    @SerialName("sets_time") SETS_TIME("Tenir", listOf(Field.SETS, Field.SECONDS, Field.WEIGHT)),
    @SerialName("amrap") AMRAP("Max de reps", listOf(Field.SECONDS, Field.TARGET_REPS)),
    @SerialName("for_time") FOR_TIME("Contre la montre", listOf(Field.TARGET_REPS, Field.CAP)),
    @SerialName("distance_pace") DISTANCE("Distance", listOf(Field.METERS, Field.PACE, Field.ZONE)),
    @SerialName("duration") DURATION("Durée", listOf(Field.SECONDS, Field.PACE, Field.ZONE));

    /** Se fait en séries, qu'on peut détailler une à une. */
    val inSets: Boolean get() = this == SETS_REPS || this == SETS_TIME

    val hasRest: Boolean get() = this != DISTANCE && this != DURATION
}

fun Activity.defaultEffort(): EffortType = when (this) {
    Activity.GYM -> EffortType.SETS_REPS
    Activity.MOBILITY -> EffortType.SETS_TIME
    Activity.OTHER -> EffortType.DURATION
    else -> EffortType.DISTANCE
}

/**
 * Un exercice de la bibliothèque. `primary` est un sous-ensemble de `areas`,
 * jamais vide si `areas` ne l'est pas.
 *
 * `timesDone`, `last` et `best` viennent du compte Kadens.
 */
@Serializable
data class Exercise(
    val key: String,
    val name: String,
    val nameEn: String? = null,
    val activity: Activity = Activity.GYM,
    val areas: List<TargetArea> = emptyList(),
    val primary: List<TargetArea> = areas,
    val description: String = "",
    val videoUrl: String? = null,
    val imageUrl: String? = null,
    val timesDone: Int = 0,
    val last: LastTime? = null,
    val best: Best? = null,
    /** Créé par l'utilisateur : il peut le corriger. */
    val mine: Boolean = false,
)

/** Ce qui a été fait la dernière fois, ramené aux séries les plus nombreuses. */
@Serializable
data class LastTime(val date: String, val sets: Int, val reps: Int?, val weightKg: Double?, val seconds: Int?)

/** Le record : la série la plus lourde, ou le plus de répétitions au poids du corps. */
@Serializable
data class Best(val date: String, val reps: Int? = null, val weightKg: Double? = null, @SerialName("durationSeconds") val seconds: Int? = null)
