package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.R
import fr.antoninpamart.kadens.plan.UiState
import fr.antoninpamart.kadens.plan.model.GymSession
import fr.antoninpamart.kadens.plan.model.Library
import fr.antoninpamart.kadens.plan.model.Plan
import fr.antoninpamart.kadens.plan.model.RunSession
import fr.antoninpamart.kadens.plan.model.Session
import fr.antoninpamart.kadens.plan.model.TargetArea
import fr.antoninpamart.kadens.plan.model.Week
import fr.antoninpamart.kadens.plan.model.daysTraining
import fr.antoninpamart.kadens.plan.model.formatDuration
import fr.antoninpamart.kadens.plan.model.formatNumber
import fr.antoninpamart.kadens.plan.model.gymSetCount
import fr.antoninpamart.kadens.plan.model.mainAreas
import fr.antoninpamart.kadens.plan.model.muscleSets
import fr.antoninpamart.kadens.plan.model.runKm
import fr.antoninpamart.kadens.plan.model.runSecondsWithoutKm
import fr.antoninpamart.kadens.plan.model.sessionTitle
import fr.antoninpamart.kadens.plan.model.signed
import fr.antoninpamart.kadens.plan.model.tonnage

class WeekActions(
    val openPlan: (String) -> Unit,
    val newPlan: () -> Unit,
    val openWeek: (Int) -> Unit,
    val openDay: (Int) -> Unit,
    val addSession: (Session) -> Unit,
    val edit: (String) -> Unit,
    val repeatWeek: (Int) -> Unit,
    val openAccount: () -> Unit,
)

/** Le plan ouvert, vu semaine par semaine ou d'un bout à l'autre. */
@Composable
fun PlanScreen(state: UiState, plan: Plan, catalog: Catalog, connected: Boolean, actions: WeekActions, modifier: Modifier = Modifier) {
    var evolution by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxSize()) {
        PlanTitle(state, plan, actions)
        Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Choice("Semaine", !evolution, Modifier.weight(1f)) { evolution = false }
            Choice("Évolution", evolution, Modifier.weight(1f)) { evolution = true }
        }
        if (evolution) {
            EvolutionScreen(plan, state.week, catalog.library) { actions.openWeek(it); evolution = false }
        } else {
            WeekView(state, plan, catalog, connected, actions)
        }
    }
}

@Composable
private fun WeekView(state: UiState, plan: Plan, catalog: Catalog, connected: Boolean, actions: WeekActions) {
    val week = plan.weeks[state.week]
    val library = catalog.library
    var muscle by rememberSaveable { mutableStateOf<TargetArea?>(null) }
    val sets = remember(week, library) { muscleSets(week.sessions, library) }
    var picking by rememberSaveable { mutableStateOf<Sport?>(null) }

    picking?.let { sport ->
        SessionPicker(sport, plan, catalog, { picking = null }, if (connected) null else actions.openAccount) {
            picking = null
            actions.addSession(it)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        WeekStrip(plan, state.week, actions.openWeek)
        Spacer(Modifier.height(12.dp))
        DayColumns(week, state.day, library, muscle?.let { week.daysTraining(it, library) }.orEmpty(), actions.openDay)
        DayPanel(state.day, week, library, actions.edit) { picking = it }
        HorizontalDivider(Modifier.padding(vertical = 16.dp), color = Kadens.Border)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            BodyMap(
                catalog.body,
                sets,
                Modifier.height(210.dp),
                selected = muscle,
                onTap = { muscle = if (it == muscle) null else it },
            )
            Totals(plan, state.week, sets, muscle, library, Modifier.weight(1f))
        }
        if (state.week < plan.weeks.lastIndex && !week.isEmpty) RepeatWeek(state.week, plan, actions.repeatWeek)
    }
}

@Composable
private fun PlanTitle(state: UiState, plan: Plan, actions: WeekActions) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 8.dp)) {
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Changer de plan") { open = true }.padding(8.dp).heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                plan.name,
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.padding(start = 6.dp).size(20.dp), tint = Kadens.InkMuted)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            state.book.plans.forEach {
                DropdownMenuItem(
                    text = { Text(it.name, fontWeight = if (it.id == plan.id) FontWeight.SemiBold else FontWeight.Normal) },
                    onClick = { open = false; actions.openPlan(it.id) },
                )
            }
            HorizontalDivider(color = Kadens.Border)
            DropdownMenuItem(text = { Text("Nouveau plan") }, onClick = { open = false; actions.newPlan() })
            DropdownMenuItem(text = { Text("Compte Kadens") }, onClick = { open = false; actions.openAccount() })
        }
    }
}

/** Le plan entier d'un coup d'œil : une case par semaine, avec son volume. */
@Composable
private fun WeekStrip(plan: Plan, current: Int, onOpen: (Int) -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(plan.id, current) { list.animateScrollToItem((current - 1).coerceAtLeast(0)) }

    LazyRow(
        state = list,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(plan.weeks) { i, week ->
            val selected = i == current
            val km = runKm(week.sessions)
            val gym = gymSetCount(week.sessions)
            Surface(
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onOpen(i) }.semantics { this.selected = selected },
                shape = RoundedCornerShape(8.dp),
                color = if (selected) Kadens.Ink else Kadens.Surface,
                contentColor = if (selected) Color.White else Kadens.Ink,
                border = BorderStroke(1.dp, if (selected) Kadens.Ink else Kadens.Border),
            ) {
                Column(Modifier.widthIn(min = 64.dp).padding(horizontal = 10.dp, vertical = 7.dp)) {
                    Text("Sem. ${i + 1}", style = MaterialTheme.typography.labelMedium)
                    val muted = if (selected) Color.White.copy(alpha = .75f) else Kadens.InkMuted
                    Text(if (km > 0) "${formatNumber(km)} km" else "–", style = MaterialTheme.typography.labelSmall, color = muted)
                    Text(if (gym > 0) "$gym séries" else "–", style = MaterialTheme.typography.labelSmall, color = muted)
                }
            }
        }
    }
}

@Composable
private fun DayColumns(week: Week, current: Int, library: Library, lit: List<Int>, onOpen: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        week.days.forEachIndexed { day, sessions -> DayColumn(day, sessions, day == current, day in lit, library) { onOpen(day) } }
    }
}

@Composable
private fun RowScope.DayColumn(day: Int, sessions: List<Session>, selected: Boolean, lit: Boolean, library: Library, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val titles = sessions.joinToString(", ") { sessionTitle(it, library) }.ifEmpty { "rien" }
    Surface(
        modifier = Modifier.weight(1f).height(136.dp).clip(shape).clickable(onClick = onOpen).semantics {
            this.selected = selected
            contentDescription = "${DAY_NAMES[day]} : $titles"
        },
        shape = shape,
        color = if (lit) Kadens.AccentTint else Kadens.Surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Kadens.Ink else Kadens.Border),
    ) {
        Column(Modifier.padding(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                DAY_LETTERS[day],
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) Kadens.Ink else Kadens.InkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            )
            sessions.take(2).forEach { MiniSession(it, library) }
            if (sessions.size > 2) {
                Text(
                    "+${sessions.size - 2}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Kadens.InkMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun MiniSession(session: Session, library: Library) {
    val (tint, ink) = colorsOf(session)
    Text(
        when (session) {
            is GymSession -> session.title.ifBlank { mainAreas(session, library).joinToString("\n") { it.short }.ifEmpty { "Muscu" } }
            // La couleur dit déjà la course, et un nom entier ne tient pas dans une colonne.
            is RunSession -> runKm(listOf(session)).let { km ->
                if (km > 0) "${formatNumber(km)} km" else formatDuration(runSecondsWithoutKm(listOf(session)))
            }
        },
        style = MaterialTheme.typography.titleMedium.copy(
            fontSize = MaterialTheme.typography.labelSmall.fontSize * 1.1f,
            lineHeight = MaterialTheme.typography.labelSmall.lineHeight,
        ),
        color = ink,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(tint).padding(horizontal = 4.dp, vertical = 5.dp),
    )
}

fun colorsOf(session: Session): Pair<Color, Color> = when (session) {
    is GymSession -> Kadens.GymTint to Kadens.Gym
    is RunSession -> Kadens.RunTint to Kadens.Run
}

@Composable
private fun DayPanel(day: Int, week: Week, library: Library, onEdit: (String) -> Unit, onAdd: (Sport) -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(DAY_NAMES[day], style = MaterialTheme.typography.titleLarge)
        week.days[day].forEach { session ->
            val (_, ink) = colorsOf(session)
            Surface(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onEdit(session.id) },
                shape = RoundedCornerShape(10.dp),
                color = Kadens.Surface,
                border = BorderStroke(1.dp, Kadens.Border),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(width = 4.dp, height = 34.dp).background(ink, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(sessionTitle(session, library), style = MaterialTheme.typography.titleSmall)
                        Text(detailOf(session), style = MaterialTheme.typography.bodySmall, color = Kadens.InkMuted)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AddButton("Muscu", Modifier.weight(1f)) { onAdd(Sport.GYM) }
            AddButton("Course", Modifier.weight(1f)) { onAdd(Sport.RUN) }
        }
    }
}

fun plural(count: Int, word: String): String = "$count $word${if (count > 1) "s" else ""}"

@Composable
private fun AddButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), border = BorderStroke(1.dp, Kadens.BorderStrong)) {
        Icon(painterResource(R.drawable.ic_plus), null, Modifier.size(18.dp), tint = Kadens.Ink)
        Text(label, Modifier.padding(start = 6.dp), color = Kadens.Ink)
    }
}

@Composable
private fun Totals(plan: Plan, index: Int, sets: Map<TargetArea, Double>, muscle: TargetArea?, library: Library, modifier: Modifier) {
    val week = plan.weeks[index]
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RunTotal(plan, index)
        Column {
            Text("Muscu", style = MaterialTheme.typography.labelMedium, color = Kadens.InkMuted)
            Text(plural(gymSetCount(week.sessions), "série"), style = MaterialTheme.typography.titleLarge)
            GymChange(plan, index)
        }
        if (muscle == null) {
            Text(
                if (sets.isEmpty()) "Ajoute une séance pour voir les muscles travaillés." else "Touche un muscle pour voir ses jours.",
                style = MaterialTheme.typography.bodySmall,
                color = Kadens.InkMuted,
            )
        } else {
            val days = week.daysTraining(muscle, library)
            Column {
                Text(muscle.label, style = MaterialTheme.typography.titleSmall)
                Text(
                    if (days.isEmpty()) "Pas travaillé cette semaine" else "${formatNumber(sets[muscle] ?: 0.0)} séries, ${days.joinToString(", ") { DAY_NAMES[it].lowercase() }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kadens.InkMuted,
                )
            }
        }
    }
}

/** L'écart de séries et de tonnage avec la semaine précédente. */
@Composable
private fun GymChange(plan: Plan, index: Int) {
    val now = plan.weeks[index].sessions
    val before = plan.weeks.getOrNull(index - 1)?.sessions.orEmpty()
    val lifted = tonnage(now)
    val sets = gymSetCount(now) - gymSetCount(before)
    val lines = buildList {
        if (lifted > 0) add("${formatNumber(lifted / 1000)} t soulevées")
        if (gymSetCount(before) > 0 && gymSetCount(now) > 0) {
            add(if (sets == 0) "Autant de séries que la semaine $index" else "${signed(sets.toDouble(), ::formatNumber)} ${if (sets in -1..1) "série" else "séries"} sur la semaine $index")
        }
        if (lifted > 0 && tonnage(before) > 0) add("Tonnage : ${percent(tonnage(before), lifted)}")
    }
    lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = Kadens.InkMuted) }
}

private fun percent(before: Double, now: Double): String {
    val percent = Math.round((now - before) / before * 100)

    return if (percent == 0L) "stable" else "${signed(percent.toDouble(), ::formatNumber)} %"
}

/** Le volume de course de la semaine, et l'écart avec la précédente. */
@Composable
fun RunTotal(plan: Plan, index: Int, label: String = "Course") {
    val week = plan.weeks[index].sessions
    val km = runKm(week)
    val before = if (index > 0) runKm(plan.weeks[index - 1].sessions) else 0.0
    val rest = runSecondsWithoutKm(week)
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Kadens.InkMuted)
        Text("${formatNumber(km)} km", style = MaterialTheme.typography.titleLarge)
        if (rest > 0) Text("+ ${formatDuration(rest)} sans allure", style = MaterialTheme.typography.bodySmall, color = Kadens.InkMuted)
        if (before > 0 && km > 0) {
            Text(
                "${percent(before, km).replaceFirstChar { it.uppercase() }} sur la semaine $index",
                style = MaterialTheme.typography.bodySmall,
                color = Kadens.InkMuted,
            )
        }
    }
}

@Composable
private fun RepeatWeek(index: Int, plan: Plan, onRepeat: (Int) -> Unit) {
    var asking by remember { mutableStateOf(false) }
    val following = plan.weeks.lastIndex - index
    OutlinedButton(
        onClick = { asking = true },
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp).heightIn(min = 48.dp),
        border = BorderStroke(1.dp, Kadens.BorderStrong),
    ) { Text("Recopier cette semaine", color = Kadens.Ink) }

    if (asking) {
        val filled = plan.weeks.drop(index + 1).count { !it.isEmpty }
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Recopier la semaine ${index + 1}", style = MaterialTheme.typography.titleLarge) },
            text = if (filled == 0) null else ({ Text("Les semaines déjà remplies sont remplacées. Tu pourras annuler.") }),
            confirmButton = {
                TextButton({ asking = false; onRepeat(following) }) {
                    Text(if (following == 1) "Sur la semaine ${index + 2}" else "Sur les $following suivantes")
                }
            },
            dismissButton = if (following == 1) null else ({
                TextButton({ asking = false; onRepeat(1) }) { Text("Sur la semaine ${index + 2}") }
            }),
        )
    }
}
