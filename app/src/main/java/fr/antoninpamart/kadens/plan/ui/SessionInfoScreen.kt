package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.PlanViewModel
import fr.antoninpamart.kadens.plan.data.Athlete
import fr.antoninpamart.kadens.plan.model.*
import java.time.LocalDate

/** Ce qui entoure la séance : son nom, ses notes, où elle va. `week` est `null` pour une séance de la bibliothèque. */
@Composable
fun SessionInfoScreen(session: Session, plan: Plan?, week: Int?, saved: SavedSession?, catalog: Catalog, connected: Boolean, model: PlanViewModel) {
    val edit = { change: (Session) -> Session -> model.changeSession(session.id, change = change) }
    val mine = (plan?.athlete ?: saved?.athlete) == null
    var sheet by remember { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf(false) }

    ScrollScreen(sessionTitle(session, catalog.library), model::back) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
            TextBox(session.title, { text -> edit { it.copy(title = text.take(255)) } }, "Nom de la séance", placeholder = sessionTitle(session.copy(title = ""), catalog.library))
            TextBox(session.description, { text -> edit { it.copy(description = text.take(5000)) } }, "Description", lines = 2)
            if (plan != null) TextBox(session.note, { text -> edit { it.copy(note = text.take(2000)) } }, "Consigne pour ce jour-là", lines = 2)
            if (mine) TextBox(session.notes, { text -> edit { it.copy(notes = text.take(5000)) } }, "Notes privées", placeholder = "Ton coach et tes athlètes ne les voient pas", lines = 2)
            session.calendar?.let {
                Hint(when (it.status) { SessionStatus.DONE -> "Faite le ${sayDate(it.date)}."; SessionStatus.MISSED -> "Manquée le ${sayDate(it.date)}."; else -> "Au calendrier le ${sayDate(it.date)}." }, color = Kadens.Ink)
            }
        }
        if (plan != null && week != null) {
            ListRow("Déplacer", "Un autre jour, une autre semaine") { sheet = "move" }
            ListRow("Refaire ailleurs", "Plusieurs jours et plusieurs semaines d'un coup") { sheet = "copy" }
            ListRow("Ranger dans mes séances", "Pour la reprendre dans un autre plan") { model.saveToLibrary(session) }
        } else {
            ListRow("Dupliquer") { model.duplicateSaved(session.id) }
            if (connected) ListRow("Mettre au calendrier", if (mine) "À une date, sans plan" else "Dans l'agenda de l'athlète, sans plan") { sheet = "schedule" }
            if (connected && mine) ListRow(if (saved?.shareUrl == null) "Partager par un lien" else "Renvoyer le lien", "Lisible sans compte Kadens") { model.shareSession(session.id) }
            if (saved?.shareUrl != null && mine) ListRow("Couper le lien") { model.unshareSession(session.id) }
            if (connected) ListRow("Exporter en tableur") { model.exportSession(session.id) }
            if (connected && mine && catalog.planning?.athletes.orEmpty().isNotEmpty()) ListRow("Copier chez un athlète") { sheet = "give" }
        }
        ListRow(if (plan != null) "Retirer du plan" else "Supprimer la séance") { if (plan != null) model.deleteSession(session.id) else confirming = true }
        Spacer(Modifier.height(24.dp))
    }

    when (sheet) {
        "move" -> PlacePicker("Déplacer la séance", plan!!, setOf(week!!), setOf(plan.weeks[week].dayOf(session.id)), single = true, { sheet = null }) { weeks, days ->
            model.changePlan("Séance déplacée en S${weeks.first() + 1}, ${DAY_NAMES[days.first()]}") { it.moveSession(session.id, weeks.first(), days.first()) }
            model.openWeek(weeks.first())
        }
        "copy" -> PlacePicker("Refaire la séance", plan!!, emptySet(), setOf(plan.weeks[week!!].dayOf(session.id)), single = false, { sheet = null }) { weeks, days ->
            model.changePlan("Séance ajoutée ${weeks.size * days.size} fois") { it.copySession(session.id, weeks, days) }
        }
        "schedule" -> DateSheet("Mettre au calendrier", LocalDate.now(), logs = mine, { sheet = null }) { date ->
            // Le coach programme, il ne note pas à la place de l'athlète.
            val past = mine && date.isBefore(LocalDate.now())
            model.scheduleSession(session.id, date.toString(), done = past, if (past) "Séance notée faite le ${sayDate(date.toString())}" else "Séance prévue le ${sayDate(date.toString())}")
        }
        "give" -> AthleteSheet("Copier chez", catalog.planning?.athletes.orEmpty(), { sheet = null }) { model.giveSession(session.id, it.id, it.name) }
    }
    if (confirming) Confirm("Supprimer cette séance ?", "Les plans qui l'utilisent gardent leur copie.", "Supprimer", { confirming = false }) { model.deleteSession(session.id) }
}

/** Choisir des semaines et des jours. */
@Composable
private fun PlacePicker(title: String, plan: Plan, startWeeks: Set<Int>, startDays: Set<Int>, single: Boolean, onDismiss: () -> Unit, onPick: (List<Int>, List<Int>) -> Unit) = Sheet(onDismiss) {
    var weeks by remember { mutableStateOf(startWeeks) }
    var days by remember { mutableStateOf(startDays) }
    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(14.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        if (single) ChoiceGrid(DAY_NAMES.indices.toList(), 7) { i, cell -> Choice(DAY_LETTERS[i], i in days, cell, name = DAY_NAMES[i]) { days = setOf(i) } } else DayPicker(days) { days = it }
        ChoiceGrid(plan.weeks.indices.toList(), 6) { i, cell ->
            Choice("S${i + 1}", i in weeks, cell, role = if (single) Role.RadioButton else Role.Checkbox) { weeks = if (single) setOf(i) else if (i in weeks) weeks - i else weeks + i }
        }
        if (!single) TextAction(if (weeks.size == plan.weeks.size) "Aucune semaine" else "Toutes les semaines", Modifier.offset(x = (-12).dp)) { weeks = if (weeks.size == plan.weeks.size) emptySet() else plan.weeks.indices.toSet() }
        PrimaryButton(if (single) "Déplacer" else if (weeks.isEmpty()) "Choisis une semaine" else "Ajouter ${weeks.size * days.size} fois", enabled = weeks.isNotEmpty()) { onDismiss(); onPick(weeks.sorted(), days.sorted()) }
    }
}

@Composable
fun AthleteSheet(title: String, athletes: List<Athlete>, onDismiss: () -> Unit, onPick: (Athlete) -> Unit) = Sheet(onDismiss) {
    Text(title, Modifier.padding(start = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
    athletes.forEach { ListRow(it.name) { onDismiss(); onPick(it) } }
}
