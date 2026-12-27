package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.PlanViewModel
import fr.antoninpamart.kadens.plan.R
import fr.antoninpamart.kadens.plan.Route
import fr.antoninpamart.kadens.plan.model.*

/** Choisir un ou plusieurs exercices : par son nom, ou en touchant un muscle. */
@Composable
fun ExercisePicker(route: Route.PickExercise, session: Session, catalog: Catalog, model: PlanViewModel) {
    val library = catalog.library
    val replaced = session.exercises.firstOrNull { it.id == route.replace }
    var query by rememberSaveable { mutableStateOf("") }
    var activity by rememberSaveable { mutableStateOf(replaced?.let(library::activityOf) ?: mainActivity(session, library)) }
    var muscle by rememberSaveable { mutableStateOf<TargetArea?>(null) }
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    val found = remember(library, query, activity, muscle) {
        // Un nom écrit se cherche partout : on ne devine pas qu'un exercice est rangé en « Autre ».
        searchExercises(library.values, query, muscle, activity.takeIf { query.isBlank() })
    }
    val present = session.exercises.map { it.exerciseKey }.toSet()

    Column(Modifier.fillMaxSize()) {
        BackHeader(if (replaced == null) "Choisir des exercices" else "Remplacer ${library[replaced.exerciseKey]?.name ?: "l'exercice"}", model::back)
        SearchBox(query, { query = it }, "Chercher en français ou en anglais", Modifier.padding(horizontal = 16.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp)) {
            Activity.entries.forEach { Choice(it.label, it == activity && query.isBlank(), Modifier.widthIn(min = 76.dp)) { activity = it; query = ""; muscle = null } }
        }
        LazyColumn(Modifier.weight(1f)) {
            if (activity == Activity.GYM && query.isBlank()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, bottom = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                        BodyMap(catalog.body, muscleSets(listOf(session), library), Modifier.height(170.dp), muscle) { muscle = if (it == muscle) null else it }
                        Column(Modifier.weight(1f)) {
                            Text(muscle?.label ?: "Touche un muscle", style = MaterialTheme.typography.titleSmall)
                            Hint(if (muscle == null) "La liste ne garde que ses exercices." else plural(found.size, "exercice"))
                            if (muscle != null) TextAction("Tous les muscles", Modifier.offset(x = (-12).dp)) { muscle = null }
                        }
                    }
                }
            }
            items(found, key = { it.key }) { exercise ->
                val on = exercise.key in picked
                HorizontalDivider(color = Kadens.Border)
                Row(
                    Modifier.fillMaxWidth().clickable {
                        if (replaced != null) model.pickExercises(route, listOf(exercise.key)) else picked = if (on) picked - exercise.key else picked + exercise.key
                    }.semantics { selected = on }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(exercise.name, style = MaterialTheme.typography.titleSmall)
                        val about = exercise.last?.let { "Dernière fois : ${describe(it)}" } ?: exercise.primary.joinToString(", ") { it.label.lowercase() }
                        Hint(if (exercise.key in present && replaced == null) "Déjà dans la séance. $about" else about)
                    }
                    if (on) Icon(painterResource(R.drawable.ic_check), "Choisi", Modifier.size(22.dp), tint = Kadens.Accent)
                    else if (exercise.timesDone > 0) Hint("${exercise.timesDone} fois")
                }
            }
            item {
                HorizontalDivider(color = Kadens.Border)
                if (found.isEmpty()) Hint("Aucun exercice ne porte ce nom.", Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp))
                TextAction(if (query.isBlank()) "Créer un exercice" else "Créer « ${query.trim()} »", Modifier.padding(horizontal = 4.dp)) {
                    model.open(Route.ExerciseForm(name = query.trim().replaceFirstChar { it.uppercase() }, session = route.session, block = route.block))
                }
            }
        }
        if (picked.isNotEmpty()) {
            PrimaryButton("Ajouter ${plural(picked.size, "exercice")}", Modifier.padding(16.dp)) { model.pickExercises(route, picked) }
        }
    }
}
