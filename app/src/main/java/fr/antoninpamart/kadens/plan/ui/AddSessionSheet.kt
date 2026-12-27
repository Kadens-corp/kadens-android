package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.PlanViewModel
import fr.antoninpamart.kadens.plan.Route
import fr.antoninpamart.kadens.plan.data.PLAIN_RUN
import fr.antoninpamart.kadens.plan.model.*

/** L'exercice d'une séance d'endurance neuve : le plus fait, sinon le plus simple. */
private fun starter(activity: Activity, library: Library): String? {
    val usual = library.values.filter { it.activity == activity }.maxByOrNull { it.timesDone }
    val plain = when (activity) {
        Activity.RUNNING -> PLAIN_RUN
        Activity.CYCLING -> "cyclisme-sur-route-endurance"
        Activity.SWIMMING -> "natation-crawl-complet"
        else -> null
    }

    return usual?.takeIf { it.timesDone > 0 }?.key ?: plain?.takeIf { it in library } ?: usual?.key
}

fun newSession(activity: Activity, library: Library): Session {
    val key = starter(activity, library).takeIf { activity.isEndurance } ?: return Session()
    val meters = when (activity) { Activity.CYCLING -> 30_000; Activity.SWIMMING -> 1000; else -> 8000 }

    return Session(blocks = listOf(Block(listOf(Planned(key, EffortType.DISTANCE, meters = meters)))))
}

/** Une séance qu'on peut reprendre. `detail` : d'où elle vient. */
private class Pickable(val session: Session, val detail: String, val copy: () -> Session)

@Composable
fun AddSessionSheet(plan: Plan, week: Int, day: Int, catalog: Catalog, model: PlanViewModel, onDismiss: () -> Unit) {
    val library = catalog.library
    var days by remember { mutableStateOf(setOf(day)) }
    var query by remember { mutableStateOf("") }
    val state by model.state.collectAsState()
    val add = { session: Session, open: Boolean -> onDismiss(); model.addSession(session, days.sorted(), open) }
    val choices = remember(plan, library, state?.book?.sessions, catalog.planSessions) { pickable(plan, state?.book?.sessions.orEmpty(), catalog) }
    val found = remember(choices, query) {
        val words = normalize(query).split(' ').filter { it.isNotBlank() }
        choices.filter { choice -> normalize(sessionTitle(choice.session, library)).let { title -> words.all { it in title } } }
    }

    Sheet(onDismiss) {
        Text("Ajouter ${days.sorted().joinToString(", ") { DAY_NAMES[it] }}", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge)
        DayPicker(days, Modifier.padding(16.dp)) { days = it }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(Activity.GYM, Activity.RUNNING, Activity.CYCLING, Activity.SWIMMING).forEach { activity ->
                Box(
                    Modifier.weight(1f).height(48.dp).background(Kadens.of(activity)).clickable(role = Role.Button) { add(newSession(activity, library), true) },
                    contentAlignment = Alignment.Center,
                ) { Text(activity.label, style = MaterialTheme.typography.labelLarge, color = Color.White) }
            }
        }
        if (choices.isNotEmpty()) {
            Text("Reprendre une séance", Modifier.padding(start = 16.dp, top = 18.dp, bottom = 8.dp), style = MaterialTheme.typography.labelLarge, color = Kadens.InkMuted)
            if (choices.size > 8) SearchBox(query, { query = it }, "Chercher une séance", Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
            found.take(if (query.isBlank()) 30 else 60).forEach { choice ->
                ListRow(sessionTitle(choice.session, library), sessionSummary(choice.session, library), choice.detail, Kadens.of(mainActivity(choice.session, library))) { add(choice.copy(), false) }
            }
            if (found.isEmpty()) Hint("Aucune séance ne porte ce nom.", Modifier.padding(16.dp))
        }
    }
}

/** Le plan d'abord, une séance par lignée, la plus récente ; puis la bibliothèque, les plus faites devant. */
private fun pickable(plan: Plan, saved: List<SavedSession>, catalog: Catalog): List<Pickable> {
    val library = catalog.library
    val inPlan = plan.weeks.flatMapIndexed { i, week -> week.sessions.map { i to it } }.asReversed().distinctBy { it.second.lineage }.filterNot { it.second.isEmpty }
        .map { (i, session) -> Pickable(session, "S${i + 1}") { session.duplicate().copy(note = "") } }
    val taken = inPlan.map { it.session.lineage }.toSet()
    val titles = inPlan.map { sessionTitle(it.session, library).lowercase() }.toSet()
    fun row(session: Session, times: Int, lineage: String) = Pickable(session.fromLastTime(library), if (times > 0) "faite $times fois" else "") {
        // La copie part des charges de la dernière fois, comme sur le site.
        session.fromLastTime(library).copy(id = newId(), lineage = lineage, note = "", calendar = null)
    }

    return inPlan +
        saved.filter { it.athlete == plan.athlete && it.id !in taken && !it.session.isEmpty }.sortedByDescending { it.timesDone }.map { row(it.session, it.timesDone, it.id) } +
        catalog.planSessions.filter { it.session.title.trim().lowercase() !in titles && it.session.lineage !in taken }.map { row(it.session, it.timesDone, it.session.lineage) }
}

/** Un ou plusieurs jours, toujours au moins un. */
@Composable
fun DayPicker(days: Set<Int>, modifier: Modifier = Modifier, onChange: (Set<Int>) -> Unit) {
    ChoiceGrid(DAY_NAMES.indices.toList(), 7, modifier) { i, cell ->
        Choice(DAY_LETTERS[i], i in days, cell, role = Role.Checkbox, name = DAY_NAMES[i]) {
            val next = if (i in days) days - i else days + i
            if (next.isNotEmpty()) onChange(next)
        }
    }
}
