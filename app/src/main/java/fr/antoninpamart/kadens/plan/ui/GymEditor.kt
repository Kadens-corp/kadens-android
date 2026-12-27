package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.R
import fr.antoninpamart.kadens.plan.model.Exercise
import fr.antoninpamart.kadens.plan.model.GymSession
import fr.antoninpamart.kadens.plan.model.LastTime
import fr.antoninpamart.kadens.plan.model.Plan
import fr.antoninpamart.kadens.plan.model.PlannedExercise
import fr.antoninpamart.kadens.plan.model.Session
import fr.antoninpamart.kadens.plan.model.TargetArea
import fr.antoninpamart.kadens.plan.model.change
import fr.antoninpamart.kadens.plan.model.dayOf
import fr.antoninpamart.kadens.plan.model.describe
import fr.antoninpamart.kadens.plan.model.formatDuration
import fr.antoninpamart.kadens.plan.model.formatKg
import fr.antoninpamart.kadens.plan.model.formatNumber
import fr.antoninpamart.kadens.plan.model.gymSetCount
import fr.antoninpamart.kadens.plan.model.gymTitle
import fr.antoninpamart.kadens.plan.model.liftBefore
import fr.antoninpamart.kadens.plan.model.like
import fr.antoninpamart.kadens.plan.model.muscleSets
import fr.antoninpamart.kadens.plan.model.searchExercises
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class EditorActions(
    val close: () -> Unit,
    val replace: (Session) -> Unit,
    val move: (Int) -> Unit,
    val copyTo: (List<Int>) -> Unit,
    val delete: () -> Unit,
    val plannedLike: (String) -> PlannedExercise,
)

@Composable
fun EditorBar(title: String, onClose: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(R.drawable.ic_arrow_left, "Retour à la semaine", onClick = onClose)
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconAction(R.drawable.ic_trash, "Supprimer la séance", tint = Kadens.InkMuted, onClick = onDelete)
    }
}

/**
 * Une séance de muscu. Le bonhomme de la **semaine** reste en haut pendant qu'on
 * ajoute : c'est lui qui dit ce qui manque encore. Toucher un muscle montre ses
 * exercices.
 *
 * Ajouter et régler sont deux vues séparées : sur une seule, chaque ajout
 * s'insérait au-dessus de la liste et la décalait sous le doigt.
 */
@Composable
fun GymEditor(session: GymSession, plan: Plan, weekIndex: Int, catalog: Catalog, actions: EditorActions, modifier: Modifier = Modifier) {
    val library = catalog.library
    val week = plan.weeks[weekIndex]
    var query by rememberSaveable(session.id) { mutableStateOf("") }
    var area by rememberSaveable(session.id) { mutableStateOf<TargetArea?>(null) }
    var adding by rememberSaveable(session.id) { mutableStateOf(session.exercises.isEmpty()) }
    val sets = remember(week) { muscleSets(week.sessions, library) }
    val found = remember(library, query, area) { searchExercises(library.values, query, area) }
    val chosen = session.exercises.map { it.exerciseKey }.toSet()

    fun save(exercises: List<PlannedExercise>) = actions.replace(session.copy(exercises = exercises))

    Column(modifier.fillMaxSize()) {
        EditorBar(gymTitle(session, library), actions.close, actions.delete)
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BodyMap(catalog.body, sets, Modifier.height(140.dp), selected = area, onTap = {
                area = if (it == area && adding) null else it
                if (it != null) adding = true
            })
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Ta semaine", style = MaterialTheme.typography.labelMedium, color = Kadens.InkMuted)
                val shown = area
                if (shown != null) {
                    Text(shown.label, style = MaterialTheme.typography.titleMedium)
                    Text("${formatNumber(sets[shown] ?: 0.0)} séries", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(plural(gymSetCount(week.sessions), "série"), style = MaterialTheme.typography.titleMedium)
                    Text("Touche un muscle pour voir ses exercices.", style = MaterialTheme.typography.bodySmall, color = Kadens.InkMuted)
                }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Choice("Ajouter", adding, Modifier.weight(1f)) { adding = true }
            Choice("Séance (${session.exercises.size})", !adding, Modifier.weight(1f)) { adding = false }
        }
        if (adding) {
            ExerciseSearch(query, { query = it }, area) { area = if (it == area) null else it }
            HorizontalDivider(color = Kadens.Border)
            // Une liste neuve à chaque filtre : elle repart d'en haut.
            key(query, area) {
                LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                    items(found, key = { it.key }) { exercise ->
                        ExerciseRow(exercise, exercise.key in chosen) { add ->
                            save(
                                if (add) {
                                    session.exercises + actions.plannedLike(exercise.key)
                                } else {
                                    session.exercises.filterNot { it.exerciseKey == exercise.key }
                                },
                            )
                        }
                    }
                    if (found.isEmpty()) {
                        item { Text("Aucun exercice ne correspond.", Modifier.padding(16.dp), color = Kadens.InkMuted) }
                    }
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                item(key = "head") {
                    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 6.dp)) {
                        TitleField(session.title, gymTitle(session.copy(title = ""), library)) { actions.replace(session.copy(title = it)) }
                        DayLine(week.dayOf(session.id), actions.move, actions.copyTo)
                    }
                }
                items(session.exercises, key = { it.exerciseKey }) { planned ->
                    PlannedRow(
                        planned,
                        library[planned.exerciseKey],
                        remember(plan, weekIndex) { plan.liftBefore(weekIndex, planned.exerciseKey) },
                        onChange = { new -> save(session.exercises.map { if (it.exerciseKey == new.exerciseKey) new else it }) },
                        onRemove = { save(session.exercises.filterNot { it.exerciseKey == planned.exerciseKey }) },
                    )
                }
                if (session.exercises.isEmpty()) {
                    item { Text("Aucun exercice pour l'instant.", Modifier.padding(horizontal = 16.dp), color = Kadens.InkMuted) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlannedRow(
    planned: PlannedExercise,
    exercise: Exercise?,
    before: Pair<Int, PlannedExercise>?,
    onChange: (PlannedExercise) -> Unit,
    onRemove: () -> Unit,
) {
    val name = exercise?.name ?: "Exercice retiré de la bibliothèque"
    var typing by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.background(Kadens.Surface).padding(start = 16.dp, top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                Reference(planned, before, exercise?.last, onChange)
            }
            IconAction(R.drawable.ic_close, "Retirer $name", tint = Kadens.InkMuted, onClick = onRemove)
        }
        FlowRow(Modifier.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Stepper(plural(planned.sets, "série"), "séries", planned.sets > 1, { onChange(planned.copy(sets = planned.sets - 1)) }) {
                onChange(planned.copy(sets = planned.sets + 1))
            }
            val seconds = planned.seconds
            if (seconds == null) {
                Stepper("${planned.reps} reps", "répétitions", planned.reps > 1, { onChange(planned.copy(reps = planned.reps - 1)) }) {
                    onChange(planned.copy(reps = planned.reps + 1))
                }
            } else {
                Stepper(formatDuration(seconds), "durée", seconds > 5, { onChange(planned.copy(seconds = seconds - 5)) }) {
                    onChange(planned.copy(seconds = seconds + 5))
                }
            }
            val kg = planned.weightKg
            Stepper(
                text = if (kg == null) "Sans charge" else "${formatKg(kg)} kg",
                name = "charge",
                canDecrease = kg != null,
                onDecrease = { onChange(planned.copy(weightKg = kg?.minus(KG_STEP)?.takeIf { it > 0 })) },
                onType = { typing = true },
            ) { onChange(planned.copy(weightKg = (kg ?: 0.0) + KG_STEP)) }
        }
        HorizontalDivider(color = Kadens.Border)
    }
    if (typing) {
        NumberDialog("Charge en kg", planned.weightKg?.let(::formatKg).orEmpty(), { typing = false }) { value ->
            typing = false
            onChange(planned.copy(weightKg = value?.takeIf { it > 0 }))
        }
    }
}

private const val KG_STEP = 2.5

/** À quoi comparer : la dernière semaine du plan où l'exercice est prévu, sinon la dernière fois qu'il a été fait. */
@Composable
private fun Reference(planned: PlannedExercise, before: Pair<Int, PlannedExercise>?, last: LastTime?, onChange: (PlannedExercise) -> Unit) {
    val text = when {
        before != null -> "Sem. ${before.first + 1} : ${describe(before.second)}"
        last != null -> "Fait le ${shortDate(last.date)} : ${describe(last)}"
        else -> return
    }
    val change = before?.let { change(it.second, planned) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = Kadens.InkMuted)
        if (change != null) Text(change, style = MaterialTheme.typography.labelMedium, color = Kadens.Ink)
    }
    val again = last?.let { planned.like(it) }
    if (before == null && again != null && again != planned) {
        Text(
            "Reprendre ces valeurs",
            style = MaterialTheme.typography.labelMedium,
            color = Kadens.Accent,
            modifier = Modifier.clickable { onChange(again) }.padding(vertical = 8.dp),
        )
    }
}

private val SHORT_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.FRENCH)

fun shortDate(iso: String): String = LocalDate.parse(iso).format(SHORT_DATE)

@Composable
private fun ExerciseSearch(query: String, onQuery: (String) -> Unit, area: TargetArea?, onArea: (TargetArea) -> Unit) {
    Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            placeholder = { Text("Chercher un exercice") },
            singleLine = true,
            trailingIcon = if (query.isEmpty()) null else ({ IconAction(R.drawable.ic_close, "Effacer la recherche") { onQuery("") } }),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TargetArea.entries.forEach { Choice(it.label, it == area) { onArea(it) } }
        }
    }
}

@Composable
private fun ExerciseRow(exercise: Exercise, chosen: Boolean, onToggle: (Boolean) -> Unit) {
    val secondary = exercise.areas - exercise.primary.toSet()
    Row(
        Modifier.fillMaxWidth().toggleable(chosen, role = Role.Checkbox, onValueChange = onToggle)
            .background(if (chosen) Kadens.AccentTint else Kadens.Paper)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(exercise.name, style = MaterialTheme.typography.bodyMedium)
            Text(
                buildString {
                    append(exercise.primary.joinToString(", ") { it.label })
                    if (secondary.isNotEmpty()) append(" · aussi ${secondary.joinToString(", ") { it.label.lowercase() }}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = Kadens.InkMuted,
            )
            exercise.last?.let {
                Text("Fait ${exercise.timesDone} fois · ${describe(it)}", style = MaterialTheme.typography.bodySmall, color = Kadens.InkMuted)
            }
        }
        Icon(
            painterResource(if (chosen) R.drawable.ic_check else R.drawable.ic_plus),
            contentDescription = null,
            tint = if (chosen) Kadens.AccentDark else Kadens.InkMuted,
            modifier = Modifier.padding(start = 12.dp).size(22.dp),
        )
    }
}
