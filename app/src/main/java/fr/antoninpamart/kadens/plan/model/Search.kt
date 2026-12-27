package fr.antoninpamart.kadens.plan.model

import java.text.Normalizer

private val MARKS = Regex("\\p{Mn}+")

fun normalize(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(MARKS, "")

/**
 * Les exercices qui répondent à la recherche, au muscle et à l'activité choisis. Chaque mot doit
 * se trouver dans le nom français ou anglais, dans n'importe quel ordre.
 *
 * Les plus souvent faits d'abord. Avec un muscle, ceux qui le travaillent en
 * principal passent devant.
 */
fun searchExercises(library: Collection<Exercise>, query: String, area: TargetArea? = null, activity: Activity? = null): List<Exercise> {
    val words = normalize(query).split(' ').filter { it.isNotBlank() }

    return library
        .filter { area == null || area in it.areas }
        .filter { activity == null || it.activity == activity }
        .filter { exercise ->
            val text = normalize("${exercise.name} ${exercise.nameEn.orEmpty()}")
            words.all { it in text }
        }
        .sortedWith(compareByDescending<Exercise> { area != null && area in it.primary }.thenByDescending { it.timesDone }.thenBy { normalize(it.name) })
}
