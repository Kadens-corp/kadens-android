package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.PlanViewModel
import fr.antoninpamart.kadens.plan.model.*
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Le lundi de départ pour que la dernière semaine contienne le jour J. Le calcul du site (`GoalController`). */
fun startFor(goal: LocalDate, weeks: Int): LocalDate = goal.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(weeks - 1L)

/** Donner des dates au plan, et voir où tombe chaque séance avant de valider. */
@Composable
fun ScheduleScreen(plan: Plan, catalog: Catalog, model: PlanViewModel) {
    val today = LocalDate.now()
    val placed = plan.server?.startsOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val goals = catalog.planning?.goals.orEmpty().filter { !LocalDate.parse(it.date).isBefore(today) }
    var goalId by rememberSaveable { mutableStateOf<Int?>(null) }
    var monday by rememberSaveable { mutableStateOf(placed ?: today.with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))) }
    val goal = goals.firstOrNull { it.id == goalId }
    val race = goal?.let { LocalDate.parse(it.date) }
    val start = race?.let { startFor(it, plan.weeks.size) } ?: monday
    val count = plan.sessions.size
    val end = start.plusWeeks(plan.weeks.size.toLong()).minusDays(1)

    Column(Modifier.fillMaxSize()) {
        BackHeader("Placer au calendrier", model::back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            Column {
                Mode("Commencer le ${say(if (goal == null) start else monday)}", if (goal == null) "Fin le ${say(end)}" else null, goal == null) { goalId = null }
                goals.forEach {
                    val date = LocalDate.parse(it.date)
                    Mode("Finir le jour J, ${it.title}", "Le ${say(date)}, départ le ${say(startFor(date, plan.weeks.size))}", it.id == goalId) { goalId = it.id }
                }
            }
            if (goal == null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SecondaryButton("Une semaine avant", Modifier.weight(1f)) { monday = monday.minusWeeks(1) }
                SecondaryButton("Une semaine après", Modifier.weight(1f)) { monday = monday.plusWeeks(1) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                plan.weeks.forEachIndexed { w, week ->
                    val first = start.plusWeeks(w.toLong())
                    Row(Modifier.fillMaxWidth().height(43.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
                        Hint(if (w == 0 || first.minusWeeks(1).month != first.month) first.month.getDisplayName(TextStyle.SHORT, Locale.FRENCH) else "", Modifier.width(46.dp))
                        week.days.forEachIndexed { d, sessions ->
                            val date = first.plusDays(d.toLong())
                            val color = when { date == race -> Kadens.Ink; sessions.isNotEmpty() -> Kadens.of(mainActivity(sessions.first(), catalog.library)); else -> Kadens.Surface }
                            Box(Modifier.weight(1f).fillMaxHeight().background(color), contentAlignment = Alignment.Center) {
                                Text("${date.dayOfMonth}", style = MaterialTheme.typography.titleMedium, color = if (color == Kadens.Surface) if (date.isBefore(today)) Kadens.BorderStrong else Kadens.InkMuted else Color.White)
                            }
                        }
                    }
                }
            }
            Hint(
                "${plural(count, "séance")}, du ${say(start)} au ${say(end)}. Tout se retrouve sur le site et dans Kadens Live. Si tu changes le plan, les séances à venir suivent ; celles déjà faites ne bougent pas.",
            )
            if (placed == null && start.isBefore(today)) Hint("Le départ est passé : les séances d'avant aujourd'hui compteront en retard.", color = Kadens.AccentDark)
            if (placed != null) Hint("Le plan est au calendrier depuis le ${say(placed)}. Pour changer de date, retire-le d'abord du calendrier.", color = Kadens.AccentDark)
        }
        PrimaryButton(if (placed == null) "Placer ${plural(count, "séance")}" else "Déjà au calendrier", Modifier.padding(16.dp), count > 0 && placed == null) {
            if (goal != null && goal.id !in plan.goals) model.changePlan { it.copy(goals = it.goals + goal.id) }
            model.schedule(start.toString(), "${plural(count, "séance placée", "séances placées")} à partir du ${say(start)}")
            model.back()
        }
    }
}

private fun say(date: LocalDate): String = (if (date.dayOfWeek == DayOfWeek.MONDAY) "lundi " else "") + sayDate(date.toString())

@Composable
private fun Mode(name: String, detail: String?, on: Boolean, onPick: () -> Unit) = Column(
    Modifier.fillMaxWidth().offset(y = 0.dp).background(if (on) Kadens.Ink else Kadens.Surface).border(1.dp, if (on) Kadens.Ink else Kadens.BorderStrong)
        .selectable(on, role = Role.RadioButton, onClick = onPick).heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 9.dp),
    Arrangement.Center,
) {
    Text(name, style = MaterialTheme.typography.titleSmall, color = if (on) Color.White else Kadens.Ink)
    if (detail != null) Hint(detail, color = if (on) Kadens.OnInkMuted else Kadens.InkMuted)
}

/** `logs` : une date passée veut dire « déjà faite ». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateSheet(title: String, start: LocalDate, logs: Boolean, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) = Sheet(onDismiss) {
    // En français même sur un téléphone réglé en anglais, comme le reste de l'app.
    val state = remember { DatePickerState(Locale.FRANCE, start.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()) }
    val date = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
    Text(title, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge)
    DatePicker(state, title = null, headline = null, showModeToggle = false, colors = DatePickerDefaults.colors(containerColor = Color.Transparent))
    PrimaryButton(date?.let { "Le ${say(it)}" + if (logs && it.isBefore(LocalDate.now())) ", déjà faite" else "" } ?: "Choisis une date", Modifier.padding(horizontal = 16.dp), date != null) { onDismiss(); onPick(date!!) }
}
