package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.PlanViewModel
import fr.antoninpamart.kadens.plan.R
import fr.antoninpamart.kadens.plan.Route
import fr.antoninpamart.kadens.plan.data.HeartZone
import fr.antoninpamart.kadens.plan.model.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMMM", Locale.FRENCH)
private val DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH)

/** « 21 décembre », avec l'année si ce n'est pas la même. */
fun sayDate(iso: String): String = runCatching { LocalDate.parse(iso.take(10)) }.getOrNull()?.let { it.format(if (it.year == LocalDate.now().year) DAY_MONTH else DAY_MONTH_YEAR).replace(Regex("^1 "), "1er ") } ?: iso

private val ZONES = listOf("Récupération", "Endurance", "Tempo", "Seuil", "VO2max")
private val EFFORT_WORDS = listOf("", "Très facile", "Très facile", "Facile", "Facile", "Modéré", "Modéré", "Difficile", "Difficile", "Très difficile", "Maximal")

/** Tout ce qu'un exercice peut porter, au-delà des trois cases du tableau. */
@Composable
fun ExerciseScreen(sessionId: String, planned: Planned, catalog: Catalog, model: PlanViewModel) {
    val exercise = catalog.library[planned.exerciseKey]
    val activity = catalog.library.activityOf(planned)
    val edit = { change: (Planned) -> Planned -> model.changeExercise(sessionId, planned.id, change) }

    ScrollScreen(exercise?.name ?: "Exercice retiré", model::back, planned.exerciseKey) {
        exercise?.let { History(it) }
        ChoiceGrid(EffortType.entries, 3, Modifier.padding(horizontal = 16.dp)) { type, cell -> Choice(type.label, planned.type == type, cell) { edit { it.withType(type) } } }
        if (planned.type.inSets) Sets(planned, edit) else Values(planned, activity, edit)
        if (planned.type == EffortType.DISTANCE || planned.type == EffortType.DURATION) Zones(planned.zone, catalog.planning?.heartRateZones.orEmpty()) { zone -> edit { it.copy(zone = zone) } }

        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(14.dp)) {
            if (planned.type.hasRest) {
                SettingRow("Repos") {
                    val step = { up: Boolean -> nextValue(Field.REST, planned.restSeconds?.toDouble(), up, activity, planned.type) }
                    Stepper(
                        planned.restSeconds?.let { formatField(Field.REST, it.toDouble(), activity) } ?: "3 min", "repos",
                        onLess = { edit { it.copy(restSeconds = if (it.restSeconds == null) 150 else step(false)?.toInt()) } },
                        onMore = { edit { it.copy(restSeconds = if (it.restSeconds == null) 210 else step(true)?.toInt()) } },
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    SectionTitle("Effort visé")
                    Hint(planned.rpe?.let { EFFORT_WORDS[it] } ?: "Libre")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    (1..10).forEach { n ->
                        val on = planned.rpe == n
                        Box(
                            Modifier.weight(1f).height(44.dp).background(if (on) if (n >= 9) Kadens.Accent else Kadens.Ink else Kadens.Track)
                                .selectable(on, role = Role.RadioButton) { edit { it.copy(rpe = if (on) null else n) } }.semantics { contentDescription = "Effort $n sur 10" },
                            contentAlignment = Alignment.Center,
                        ) { Text("$n", style = MaterialTheme.typography.titleMedium, color = if (on) Color.White else Kadens.Ink) }
                    }
                }
            }
            TextBox(planned.notes, { text -> edit { it.copy(notes = text.take(2000)) } }, "Consigne", placeholder = "Tempo, amplitude, ressenti à chercher", lines = 2)
        }
        exercise?.let { About(it, model) }
        Column(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 32.dp), Arrangement.spacedBy(6.dp)) {
            SecondaryButton("Remplacer par un autre exercice", Modifier.fillMaxWidth()) { model.open(Route.PickExercise(sessionId, null, replace = planned.id)) }
            SecondaryButton("Retirer de la séance", Modifier.fillMaxWidth()) { model.back(); model.removeExercise(sessionId, planned) }
        }
    }
}

@Composable
private fun History(exercise: Exercise) {
    val lines = listOfNotNull(
        exercise.last?.let { "Dernière fois, le ${sayDate(it.date)} : ${describe(it)}." },
        exercise.best?.let { "Record : ${describe(it)}, le ${sayDate(it.date)}." },
    )
    if (lines.isNotEmpty()) Hint(lines.joinToString("\n"), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
}

@Composable
private fun About(exercise: Exercise, model: PlanViewModel) {
    val links = LocalUriHandler.current
    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        SectionTitle("L'exercice")
        if (exercise.imageUrl != null) RemoteImage(exercise.imageUrl, exercise.name, Modifier.fillMaxWidth())
        val main = exercise.primary.joinToString(", ") { it.label.lowercase() }
        val also = (exercise.areas - exercise.primary.toSet()).joinToString(", ") { it.label.lowercase() }
        if (main.isNotEmpty()) Hint("Travaille : $main" + if (also.isEmpty()) "." else ", et un peu : $also.", color = Kadens.Ink)
        if (exercise.description.isNotBlank()) Hint(exercise.description)
    }
    Row(Modifier.padding(horizontal = 4.dp)) {
        if (exercise.videoUrl != null) TextAction("Voir la vidéo") { runCatching { links.openUri(exercise.videoUrl) } }
        if (exercise.mine) TextAction("Modifier l'exercice", color = Kadens.Ink) { model.open(Route.ExerciseForm(exercise.key)) }
    }
}

// --- Les séries --------------------------------------------------------------

@Composable
private fun Sets(planned: Planned, edit: ((Planned) -> Planned) -> Unit) {
    val holds = planned.type == EffortType.SETS_TIME
    val lines = planned.withDetailedSets().detailed
    Column(Modifier.padding(top = 18.dp)) {
        SectionTitle("Séries", Modifier.padding(start = 16.dp, bottom = 6.dp))
        lines.forEachIndexed { i, line ->
            val write = { next: SetLine -> edit { it.withLines(lines.toMutableList().apply { set(i, next) }) } }
            HorizontalDivider(color = Kadens.Border)
            Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 16.dp, end = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                SetKind(line.type, i, lines.size, Modifier.width(104.dp), { to -> edit { it.withLines(lines.toMutableList().apply { add(to, removeAt(i)) }) } }) { write(line.copy(type = it)) }
                if (holds) SmallNumber(line.seconds?.let { "$it" }.orEmpty(), "Secondes", "s", Modifier.weight(1f)) { write(line.copy(seconds = it?.toInt())) }
                else SmallNumber(line.reps?.let { "$it" }.orEmpty(), "Répétitions", "reps", Modifier.weight(1f)) { write(line.copy(reps = it?.toInt())) }
                SmallNumber(line.weightKg?.let(::formatKg).orEmpty(), "Charge", "kg", Modifier.weight(1f)) { write(line.copy(weightKg = it?.takeIf { kg -> kg > 0 })) }
                IconAction(R.drawable.ic_close, "Retirer la série ${i + 1}", Modifier.size(44.dp), Kadens.InkMuted, lines.size > 1 && (!line.type.isWork || lines.count { it.type.isWork } > 1)) {
                    edit { it.withLines(lines.filterIndexed { j, _ -> j != i }) }
                }
            }
        }
        HorizontalDivider(color = Kadens.Border)
        Row(Modifier.padding(horizontal = 4.dp)) {
            TextAction("Ajouter une série") { edit { it.withLines(lines + lines.last().copy(type = if (lines.last().type.isWork) lines.last().type else SetType.NORMAL)) } }
            if (planned.detailed.isNotEmpty()) TextAction("Toutes pareilles", color = Kadens.Ink) { edit { it.withoutDetailedSets() } }
        }
        HorizontalDivider(color = Kadens.Border)
    }
}

@Composable
private fun SetKind(type: SetType, at: Int, count: Int, modifier: Modifier, onMove: (Int) -> Unit, onPick: (SetType) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(
        modifier.height(38.dp).background(if (type == SetType.NORMAL) Kadens.Surface else if (type == SetType.WARMUP) Kadens.Track else Kadens.AccentTint)
            .border(1.dp, Kadens.BorderStrong).clickable(onClickLabel = "Changer le type de série") { open = true }.padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) { Text(type.label, style = MaterialTheme.typography.labelMedium, color = if (type.isWork && type != SetType.NORMAL) Kadens.AccentDark else Kadens.Ink) }
    if (open) {
        Sheet({ open = false }) {
            Text("Série ${at + 1}", Modifier.padding(start = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
            SetType.entries.forEach { kind -> ListRow(kind.label, if (kind.isWork) null else "Ne compte pas dans le volume", if (kind == type) "Choisi" else null) { open = false; onPick(kind) } }
            if (count > 1) Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(6.dp)) {
                SecondaryButton("Monter", Modifier.weight(1f), at > 0) { open = false; onMove(at - 1) }
                SecondaryButton("Descendre", Modifier.weight(1f), at < count - 1) { open = false; onMove(at + 1) }
            }
        }
    }
}

/** Un nombre qu'on écrit directement dans la ligne. */
@Composable
private fun SmallNumber(value: String, label: String, unit: String, modifier: Modifier, onChange: (Double?) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(TextFieldValue(value)) }
    // Réglé ailleurs (« toutes pareilles ») : le champ suit, sauf pendant qu'on y écrit.
    if (!focused && field.text != value) field = TextFieldValue(value)
    Row(modifier, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
        BasicTextField(
            field,
            { next ->
                val typed = next.text != field.text
                field = next
                val number = next.text.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..3600.0 }
                if (typed && (number != null || next.text.isBlank())) onChange(number)
            },
            Modifier.width(54.dp).height(40.dp).background(Kadens.Surface).border(1.dp, if (focused) Kadens.Ink else Kadens.BorderStrong)
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) field = field.copy(selection = TextRange(0, field.text.length)) }
                .wrapContentHeight(Alignment.CenterVertically).semantics { contentDescription = label },
            textStyle = Digits.Cell.copy(textAlign = TextAlign.Center, color = Kadens.Ink),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        )
        Text(unit, style = MaterialTheme.typography.bodySmall, color = Kadens.InkMuted, maxLines = 1, softWrap = false)
    }
}

// --- Les autres efforts ------------------------------------------------------

@Composable
private fun Values(planned: Planned, activity: Activity, edit: ((Planned) -> Planned) -> Unit) = Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp), Arrangement.spacedBy(10.dp)) {
    planned.type.cells.filter { it != Field.ZONE }.forEach { field ->
        val now = planned[field]
        val less = nextValue(field, now, false, activity, planned.type)
        val more = nextValue(field, now, true, activity, planned.type)
        SettingRow(field.label.replaceFirstChar { it.uppercase() } + if (field == Field.PACE) " (${PaceUnit.of(activity).label})" else "") {
            Stepper(
                if (now == null) "libre" else formatField(field, now, activity), field.label,
                onLess = if (now == null || less == now) null else ({ edit { it.with(field, less) } }),
                onMore = if (more == now) null else ({ edit { it.with(field, more) } }),
            )
        }
    }
    val time = planned.estimatedSeconds(true)
    val km = planned.km()
    val derived = when {
        planned.type == EffortType.DISTANCE && time > 0 -> "Environ ${formatDuration(time)}."
        planned.type == EffortType.DURATION && km != null -> "Environ ${formatMeters((km * 1000).toInt() / 10 * 10)}."
        planned.type == EffortType.DISTANCE || planned.type == EffortType.DURATION -> "Donne une allure pour connaître ${if (planned.type == EffortType.DISTANCE) "la durée" else "la distance"}."
        else -> null
    }
    if (derived != null) Hint(derived)
    if (planned.suspiciousDistance(activity)) Hint("Vérifie l'unité : ${formatMeters(planned.meters ?: 0)}, c'est beaucoup.", color = Kadens.AccentDark)
}

@Composable
private fun Zones(zone: Int?, hearts: List<HeartZone>, onPick: (Int?) -> Unit) = Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp), Arrangement.spacedBy(6.dp)) {
    val heart = hearts.firstOrNull { it.zone == zone }?.takeIf { it.max != null }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        SectionTitle("Zone")
        Hint(if (zone == null) "Libre" else ZONES[zone - 1] + (heart?.let { ", ${it.min} à ${it.max} bpm" } ?: ""))
    }
    ChoiceGrid((1..5).toList(), 5) { n, cell -> Choice("Z$n", zone == n, cell, name = "Z$n, ${ZONES[n - 1]}") { onPick(if (zone == n) null else n) } }
}
