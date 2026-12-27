package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.PlanViewModel
import fr.antoninpamart.kadens.plan.R
import fr.antoninpamart.kadens.plan.Route
import fr.antoninpamart.kadens.plan.data.OffProgram
import fr.antoninpamart.kadens.plan.model.*
import kotlin.math.abs

/** La case que règle le clavier. Sans `planned`, c'est le nombre de tours du bloc. */
private data class Spot(val block: String, val planned: String?, val field: Field)

private data class Slot(val block: String, val index: Int)

/**
 * La saisie d'une séance, quelle que soit l'activité : un tableau d'exercices et
 * un clavier fixe. `week` est `null` pour une séance de la bibliothèque.
 */
@Composable
fun SessionScreen(session: Session, plan: Plan?, week: Int?, catalog: Catalog, model: PlanViewModel) {
    val library = catalog.library
    val focus = LocalFocusManager.current
    var picked by remember(session.id) { mutableStateOf<Spot?>(null) }
    var openBlock by remember { mutableStateOf<String?>(null) }
    var addingBlock by remember { mutableStateOf(false) }
    val spots = session.spots()
    val spot = spots.firstOrNull { it == picked } ?: spots.firstOrNull { it.planned != null && it.planned == picked?.planned } ?: session.firstSpot()
    val change = { edit: (Session) -> Session -> model.changeSession(session.id, change = edit) }
    val pick = { next: Spot -> focus.clearFocus(); picked = next }
    // Au retour du choix d'exercices, le clavier est déjà sur le premier ajouté.
    val ids = session.exercises.map { it.id }
    var seen by rememberSaveable { mutableStateOf(ids) }
    LaunchedEffect(ids) {
        ids.firstOrNull { it !in seen }?.let { added -> session.placeOf(added)?.let { (block, _) -> picked = Spot(block.id, added, session.exercises.first { it.id == added }.type.cells.first()) } }
        seen = ids
    }
    val add = { block: String? -> model.open(Route.PickExercise(session.id, block)) }

    session.blocks.firstOrNull { it.id == openBlock }?.let { block -> BlockSheet(session, block, { openBlock = null }, { openBlock = null; add(block.id) }, change) }
    if (addingBlock) AddBlockSheet({ addingBlock = false }) { role -> addingBlock = false; change { it.addBlock(role) } }

    Column(Modifier.fillMaxSize()) {
        BackHeader(sessionTitle(session, library), model::back, { model.open(Route.SessionInfo(session.id)) }) {
            IconAction(R.drawable.ic_more, "Renommer, copier, supprimer") { model.open(Route.SessionInfo(session.id)) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SessionHead(session, catalog) { planned -> session.placeOf(planned)?.let { (block, _) -> pick(Spot(block.id, planned, session.exercises.first { it.id == planned }.type.cells.first())) } }
            PastHead(session, library)
            val back = if (plan == null || week == null || session.isDone || session.isMissed) null else plan.adoptDone(week, session, library).takeIf { new -> new.exercises.zip(session.exercises).count { (a, b) -> a != b } > 1 }
            if (back != null) TextAction("Reprendre tout le réalisé", Modifier.padding(horizontal = 4.dp)) { model.changeSession(session.id, "Séance alignée sur ce qui a été fait") { plan!!.adoptDone(week!!, it, library) } }
            if (session.note.isNotBlank()) Hint(session.note, Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp), Kadens.Ink)
            val board = rememberDragBoard()
            session.blocks.forEach { block ->
                BlockHead(block, block.exercises.any { library.activityOf(it).isEndurance } || block.rounds > 1, spot?.takeIf { it.block == block.id && it.planned == null } != null, { openBlock = block.id }) { pick(Spot(block.id, null, Field.SETS)) }
                block.exercises.forEachIndexed { i, planned ->
                    val linkedNext = block.exercises.getOrNull(i + 1)?.linked == true
                    ExerciseRow(
                        planned, library, before(plan, week, session, planned, library),
                        linked = planned.linked || linkedNext, first = !planned.linked, last = !linkedNext,
                        chosen = spot?.takeIf { it.planned == planned.id }?.field,
                        Modifier.dropTarget(board, Slot(block.id, i)).background(if (board.over == Slot(block.id, i)) Kadens.Track else Color.Transparent).alpha(if (board.item == planned.id) .4f else 1f),
                        Modifier.liftable(board, planned.id) { target -> if (target is Slot) change { it.moveExercise(planned.id, target.block, target.index) } },
                        { model.open(Route.EditExercise(session.id, planned.id)) },
                        { done -> change { it.updateExercise(planned.id) { line -> line.adopt(done) } } },
                    ) { pick(Spot(block.id, planned.id, it)) }
                }
                if (block.exercises.isEmpty()) TextAction("Ajouter un exercice à ce bloc", Modifier.dropTarget(board, Slot(block.id, 0)).padding(horizontal = 4.dp)) { add(block.id) }
            }
            AddRow(session, library, spot?.block, { add(spot?.block) }, { addingBlock = true }, change)
            OffProgramRows(session, catalog.offProgram[session.lineage].orEmpty(), library, change)
            Spacer(Modifier.height(24.dp))
        }
        if (spot != null) SessionDock(session, spot, spots, plan, week, library, change, { pick(it) }) { model.open(Route.EditExercise(session.id, it)) }
    }
}

private fun Session.spots(): List<Spot> = blocks.flatMap { block ->
    listOf(Spot(block.id, null, Field.SETS)) + block.exercises.flatMap { planned -> planned.type.cells.map { Spot(block.id, planned.id, it) } }
}

/** On arrive sur ce qui change le plus souvent : la charge, ou la distance. */
private fun Session.firstSpot(): Spot? = blocks.firstOrNull { it.exercises.isNotEmpty() && it.role == BlockRole.MAIN }.let { it ?: blocks.firstOrNull { block -> block.exercises.isNotEmpty() } }?.let { block ->
    val planned = block.exercises.first()
    Spot(block.id, planned.id, if (planned.type == EffortType.SETS_REPS) Field.WEIGHT else planned.type.cells.first())
}

/** Ce que demandait la semaine d'avant, sinon ce qui a été fait la dernière fois. */
/** Ce qui s'écrit sous le nom d'un exercice. `value` : à quoi se compare la case réglée, `done` : ce qu'on peut reprendre. */
private class Before(val label: String, val text: String, val gap: String?, val value: Planned?, val more: String? = null, val done: Planned? = null)

private const val NO_BREAK = '\u00A0'

/** Dans une séance passée, ce qui a été fait ce jour-là ; sinon, la dernière fois. */
private fun before(plan: Plan?, week: Int?, session: Session, planned: Planned, library: Library): Before? {
    val activity = library.activityOf(planned)
    if (session.isDone) when (val outcome = session.outcomeOf(planned, library)) {
        Outcome.Skipped -> return Before("Pas fait", "", null, null)
        is Outcome.Done -> return Before("Fait", describeDone(outcome.planned, activity), changeAround(planned, outcome.planned, activity) ?: if (outcome.held) "comme prévu" else "− que prévu", null)
        Outcome.Unknown -> Unit
    }
    val last = if (plan == null || week == null) null else plan.reference(week, session, planned, library)
    if (last != null) {
        val name = "S${last.week + 1}"
        val skipped = last.skipped?.let { if (plan!!.weeks[it].sessions.any { s -> s.lineage == session.lineage && s.isMissed }) "S${it + 1} ratée" else "Pas fait en S${it + 1}" }
        val done = last.done ?: return Before("$name prévu", describe(last.planned, activity), change(last.planned, planned, activity), last.planned, skipped)
        val was = describe(last.planned, activity)
        val text = describeDone(done, activity)

        return Before("$name fait", text, changeAround(done, planned, activity), done, listOfNotNull("prévu $was".takeIf { was != text && !(last.held && planned.type.inSets && last.planned[Field.WEIGHT] == done[Field.WEIGHT]) }, skipped).joinToString(". ").ifEmpty { null }, done)
    }
    val once = library[planned.exerciseKey]?.last?.takeIf { planned.type.inSets } ?: return null
    val value = planned.like(once)

    return Before("Fait le ${sayDate(once.date)}", describe(once), changeAround(value, planned, activity), value, done = value)
}

// --- L'en-tête ---------------------------------------------------------------

@Composable
private fun SessionHead(session: Session, catalog: Catalog, onStep: (String) -> Unit) {
    val library = catalog.library
    if (session.isEmpty) return
    if (mainActivity(session, library).isEndurance) EnduranceHead(session, library, onStep) else MuscleHead(session, catalog)
}

/** Une séance passée dit d'abord si elle a eu lieu, et ce qui a changé. */
@Composable
private fun PastHead(session: Session, library: Library) {
    val on = session.calendar ?: return
    if (!session.isDone && !session.isMissed) return
    val text = when {
        session.isMissed -> "Ratée le ${sayDate(on.date)}."
        on.done.isEmpty() -> "Faite le ${sayDate(on.date)}, sans détail."
        else -> "Faite le ${sayDate(on.date)}" + (session.shortfall(library)?.let { " : ${it.replace("/", " sur ").replace(" sér.", " séries")}." } ?: if (session.isLighter(library)) ", plus légère que prévu." else ", tout est passé.")
    }
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge)
        session.extras.forEach { Hint("En plus : ${library[it.exercise]?.name ?: "un exercice"}, ${describeDone(it)}") }
    }
}

@Composable
private fun MuscleHead(session: Session, catalog: Catalog) {
    val sets = muscleSets(listOf(session), catalog.library)
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 2.dp, bottom = 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        BodyMap(catalog.body, sets, Modifier.height(144.dp))
        Column(Modifier.weight(1f)) {
            val count = gymSets(listOf(session), catalog.library)
            val time = session.estimatedMinutes()
            if (count > 0) Text(plural(count, "série"), style = Digits.Big)
            Hint(listOfNotNull("environ ${formatDuration(time * 60)}".takeIf { time > 0 }, enduranceVolume(session, catalog.library)).joinToString(", "), Modifier.padding(bottom = 8.dp))
            sets.entries.sortedByDescending { it.value }.take(4).forEach { (area, value) ->
                Row(Modifier.height(19.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Hint(area.short, Modifier.width(62.dp), Kadens.Ink)
                    Box(Modifier.weight(1f).height(6.dp).background(Kadens.Track)) { Box(Modifier.fillMaxWidth(loadIntensity(value)).fillMaxHeight().background(Kadens.BodyFull)) }
                    Text(formatNumber(value), Modifier.width(26.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
                }
            }
        }
    }
}

private fun enduranceVolume(session: Session, library: Library): String? =
    activities(session, library).filter { it.isEndurance }.map { volume(listOf(session), library, it) }.filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { null }

/** Une barre par effort, tours compris : sa largeur dit sa durée, sa hauteur sa zone. */
@Composable
private fun EnduranceHead(session: Session, library: Library, onStep: (String) -> Unit) {
    val time = session.estimatedMinutes()
    Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp)) {
        Text(enduranceVolume(session, library).orEmpty(), style = Digits.Hero)
        if (time > 0) Text(formatDuration(time * 60), style = Digits.Hero, color = Kadens.InkMuted)
    }
    val steps = session.blocks.flatMap { block -> List(block.rounds.coerceIn(1, 40)) { block.exercises }.flatten() }
    if (steps.none { it.zone != null }) {
        Spacer(Modifier.height(14.dp))
        return
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp).height(128.dp)) {
        Column(Modifier.width(24.dp).fillMaxHeight(), Arrangement.Bottom) { (5 downTo 1).forEach { Hint("Z$it", Modifier.height(24.dp)) } }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.weight(1f).fillMaxWidth(), Arrangement.spacedBy(if (steps.size > 30) 1.dp else 2.dp), Alignment.Bottom) {
                steps.forEach { step ->
                    val weight = step.drawnSeconds(library.activityOf(step))
                    Box(
                        Modifier.weight(weight.coerceAtLeast(20).toFloat()).fillMaxHeight().clickable(onClickLabel = "Régler") { onStep(step.id) }.semantics { contentDescription = describe(step, library.activityOf(step)) },
                        contentAlignment = Alignment.BottomCenter,
                    ) { Box(Modifier.fillMaxWidth().height((24 * (step.zone ?: 1)).dp).background(if ((step.zone ?: 0) >= 4) Kadens.Accent else if (step.zone == null) Kadens.BorderStrong else Kadens.of(library.activityOf(step)))) }
                }
            }
            HorizontalDivider(color = Kadens.Ink)
        }
    }
}

// --- Le tableau --------------------------------------------------------------

private fun widthOf(field: Field, type: EffortType): Dp = when {
    field == Field.ZONE -> 52.dp
    type.inSets && field == Field.WEIGHT -> 62.dp
    type == EffortType.SETS_REPS -> 46.dp
    type == EffortType.SETS_TIME && field == Field.SETS -> 46.dp
    type == EffortType.SETS_TIME -> 60.dp
    else -> 82.dp
}

@Composable
private fun BlockHead(block: Block, hasRounds: Boolean, roundsChosen: Boolean, onOpen: () -> Unit, onRounds: () -> Unit) {
    HorizontalDivider(color = Kadens.BorderStrong)
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(end = 16.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        SectionTitle(block.title, Modifier.weight(1f).clickable(onClickLabel = "Régler le bloc", onClick = onOpen).padding(start = 16.dp, top = 11.dp, bottom = 11.dp))
        if (hasRounds) NumberCell(plural(block.rounds, "tour"), "${block.title}, ${plural(block.rounds, "tour")}", roundsChosen, Modifier.padding(vertical = 4.dp).height(36.dp).widthIn(min = 76.dp), onClick = onRounds)
        // Une seule sorte d'effort dans le bloc : les colonnes ont un titre.
        val type = block.exercises.map { it.type }.distinct().singleOrNull()
        if (type != null && !hasRounds) type.cells.forEach { Hint(it.short, Modifier.width(widthOf(it, type)).wrapContentWidth(Alignment.CenterHorizontally)) }
    }
}

@Composable
private fun NumberCell(text: String, label: String, chosen: Boolean, modifier: Modifier, empty: Boolean = false, onClick: () -> Unit) = Box(
    modifier.background(if (chosen) Kadens.Ink else Kadens.Surface).border(1.dp, if (chosen) Kadens.Ink else Kadens.BorderStrong)
        .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label; selected = chosen },
    contentAlignment = Alignment.Center,
) {
    val hint = empty && text.length > 1
    Text(text, style = if (hint) MaterialTheme.typography.bodySmall else if (text.length > 6) Digits.Small else Digits.Cell, color = if (chosen) Color.White else if (hint) Kadens.InkMuted else Kadens.Ink, maxLines = 1)
}

@Composable
private fun ExerciseRow(
    planned: Planned, library: Library, before: Before?, linked: Boolean, first: Boolean, last: Boolean, chosen: Field?,
    modifier: Modifier, handle: Modifier, onOpen: () -> Unit, onAdopt: (Planned) -> Unit, onPick: (Field) -> Unit,
) {
    val exercise = library[planned.exerciseKey]
    val activity = library.activityOf(planned)
    val name = exercise?.name ?: "Exercice retiré"
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(chosen != null) { if (chosen != null) view.bringIntoView() }
    Box(modifier.bringIntoViewRequester(view).height(IntrinsicSize.Min)) {
        if (first) HorizontalDivider(color = Kadens.Border)
        if (linked) Box(Modifier.padding(start = 6.dp).fillMaxHeight()) { Rail(first, last) }
        Row(Modifier.fillMaxWidth().heightIn(min = 59.dp).padding(end = 16.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f).then(handle).clickable(onClickLabel = "Détails", onClick = onOpen).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall.copy(lineHeight = MaterialTheme.typography.bodySmall.lineHeight), maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (before != null) {
                    Text(
                        buildAnnotatedString {
                            append(if (before.text.isEmpty()) before.label else "${before.label} : ${before.text}")
                            if (before.gap != null) withStyle(SpanStyle(if (before.gap.startsWith("−")) Kadens.InkMuted else Kadens.Up, fontWeight = FontWeight.SemiBold)) { append("  ${before.gap.replace(' ', NO_BREAK)}") }
                        },
                        style = MaterialTheme.typography.bodySmall, color = Kadens.InkMuted,
                    )
                    if (before.more != null) Hint(before.more)
                }
                val more = listOfNotNull(
                    "séries détaillées".takeIf { planned.detailed.isNotEmpty() },
                    planned.restSeconds?.takeIf { planned.type.hasRest && last }?.let { if (it == 0) "sans repos" else "repos ${formatShortDuration(it)}" },
                    planned.rpe?.let { "effort $it/10" },
                    planned.notes.takeIf { it.isNotBlank() },
                )
                if (more.isNotEmpty()) Hint(more.joinToString(", "))
                // Seulement sur la ligne qu'on règle : une par exercice noierait le tableau.
                if (chosen != null && before?.done != null && planned.adopt(before.done) != planned) TextAction("Reprendre", Modifier.offset(x = (-12).dp)) { onAdopt(before.done) }
                if (planned.suspiciousDistance(activity)) Hint("Vérifie l'unité : ${formatMeters(planned.meters ?: 0)}, c'est beaucoup.", color = Kadens.AccentDark)
            }
            planned.type.cells.forEach { field ->
                val value = planned[field]
                val text = formatField(field, value, activity)
                // Une case vide dit ce qu'elle attend : un tiret seul ne s'explique pas.
                NumberCell(if (value == null && !planned.type.inSets) field.short else text, "$name, ${field.label} $text", chosen == field, Modifier.size(widthOf(field, planned.type), 46.dp), empty = value == null) { onPick(field) }
            }
        }
    }
}

@Composable
private fun AddRow(session: Session, library: Library, block: String?, onAdd: () -> Unit, onAddBlock: () -> Unit, change: ((Session) -> Session) -> Unit) {
    HorizontalDivider(color = Kadens.BorderStrong)
    if (session.isEmpty) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Hint("Choisis les exercices : ils arrivent avec tes dernières charges.")
            PrimaryButton("Choisir les exercices", onClick = onAdd)
        }
        return
    }
    FlowRow(Modifier.padding(horizontal = 4.dp)) {
        val last = session.blocks.firstOrNull { it.id == block }?.exercises?.lastOrNull()
        if (last != null && library.activityOf(last).isEndurance) {
            TextAction("Ajouter une étape") { change { it.addExercises(listOf(last.copy(id = newId(), linked = false)), block) } }
        }
        TextAction("Ajouter un exercice", onClick = onAdd)
        TextAction("Ajouter un bloc", color = Kadens.Ink, onClick = onAddBlock)
    }
}

/** Ce qui a été ajouté en plus la dernière fois : signalé, jamais prescrit sans qu'on le veuille. */
@Composable
private fun OffProgramRows(session: Session, extras: List<OffProgram>, library: Library, change: ((Session) -> Session) -> Unit) {
    val present = session.exercises.map { it.exerciseKey }.toSet()
    val missing = extras.filter { it.exercise !in present && it.exercise in library }
    if (missing.isEmpty()) return
    SectionTitle("Fait en plus la dernière fois", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 6.dp))
    missing.forEach { extra ->
        ListRow(library.getValue(extra.exercise).name, describe(extra.asLast()), "Ajouter") { change { it.addExercises(listOf(Planned(extra.exercise).like(extra.asLast()))) } }
    }
}

// --- Le clavier --------------------------------------------------------------

@Composable
private fun SessionDock(
    session: Session, spot: Spot, spots: List<Spot>, plan: Plan?, week: Int?, library: Library,
    change: ((Session) -> Session) -> Unit, onPick: (Spot) -> Unit, onDetails: (String) -> Unit,
) {
    val block = session.blocks.first { it.id == spot.block }
    val next = { onPick(spots.filter { it.planned != null }.let { cells -> cells[(cells.indexOf(spot) + 1) % cells.size] }) }
    if (spot.planned == null) {
        val set = { rounds: Int -> change { it.updateBlock(block.id) { b -> b.copy(rounds = rounds) } } }
        Dock(
            DockValue(
                "${block.title}, tours", null, plural(block.rounds, "tour"), "${block.rounds}",
                if (block.rounds > 1) ({ set(block.rounds - 1) }) else null, if (block.rounds < 50) ({ set(block.rounds + 1) }) else null, "−1", "+1",
            ) { text -> text.trim().toIntOrNull()?.takeIf { it in 1..50 }?.let { set(it); true } == true },
            listOf(DockKey("Suivant", main = true, onClick = next)),
        )
        return
    }
    val planned = block.exercises.first { it.id == spot.planned }
    val activity = library.activityOf(planned)
    val now = planned[spot.field]
    val write = { value: Double? -> change { it.updateExercise(planned.id) { p -> p.with(spot.field, value) } } }
    val less = nextValue(spot.field, now, false, activity, planned.type)
    val more = nextValue(spot.field, now, true, activity, planned.type)
    val before = before(plan, week, session, planned, library)
    val optional = spot.field == Field.WEIGHT || spot.field == Field.PACE || spot.field == Field.ZONE || spot.field == Field.CAP || spot.field == Field.TARGET_REPS && planned.type == EffortType.AMRAP
    val following = block.exercises.getOrNull(block.exercises.indexOf(planned) + 1)

    Dock(
        DockValue(
            "${library[planned.exerciseKey]?.name ?: "Exercice"}, ${spot.field.label}",
            before?.value?.takeIf { it.type == planned.type }?.get(spot.field)?.let { "${before.label} : ${formatField(spot.field, it, activity)}" },
            formatFieldWithUnit(spot.field, now, activity),
            typedValue(spot.field, now, activity, planned.type),
            less = if (now != null && less != now && (less != null || optional)) ({ write(less) }) else null,
            more = if (more != null && more != now) ({ write(more) }) else null,
            lessLabel = stepLabel(spot.field, now, less, activity, "−"),
            moreLabel = stepLabel(spot.field, now, more, activity, "+"),
        ) { text -> parseField(spot.field, text, activity, planned.type).onSuccess { if (it != null || optional) write(it) }.isSuccess },
        listOfNotNull(
            if (planned.type.hasRest) DockKey(if (following?.linked == true) "Détacher" else "Enchaîner", enabled = following != null) { change { it.toggleLinkAfter(planned.id) } } else null,
            DockKey("Détails") { onDetails(planned.id) },
            DockKey("Suivant", main = true, onClick = next),
        ),
    )
}

private fun stepLabel(field: Field, now: Double?, next: Double?, activity: Activity, sign: String): String {
    if (now == null || next == null) return sign
    val gap = abs(next - now)

    return sign + when (field) {
        Field.WEIGHT -> formatKg(gap)
        Field.SECONDS, Field.CAP, Field.REST -> formatShortDuration(gap.toInt())
        Field.METERS -> formatMeters(gap.toInt())
        Field.PACE -> if (PaceUnit.of(activity) == PaceUnit.KMH) "0,5" else "${(gap * when (PaceUnit.of(activity)) { PaceUnit.PER_100M -> .1; PaceUnit.PER_500M -> .5; else -> 1.0 }).toInt()} s"
        else -> "${gap.toInt()}"
    }
}

// --- Les blocs ---------------------------------------------------------------

@Composable
private fun BlockSheet(session: Session, block: Block, onDismiss: () -> Unit, onAdd: () -> Unit, change: ((Session) -> Session) -> Unit) = Sheet(onDismiss) {
    val at = session.blocks.indexOf(block)
    val edit = { next: (Block) -> Block -> change { it.updateBlock(block.id, next) } }
    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(14.dp)) {
        Text(block.title, style = MaterialTheme.typography.titleLarge)
        ChoiceGrid(BlockRole.entries, 3) { role, cell -> Choice(role.label, role == block.role, cell) { edit { it.copy(role = role) } } }
        TextBox(block.label, { text -> edit { it.copy(label = text.take(100)) } }, "Nom du bloc", placeholder = block.role.label)
        SettingRow("Tours") {
            Stepper(
                "${block.rounds}", "tours", onLess = if (block.rounds > 1) ({ edit { it.copy(rounds = it.rounds - 1) } }) else null,
                onMore = if (block.rounds < 50) ({ edit { it.copy(rounds = it.rounds + 1) } }) else null,
            )
        }
        Hint(if (block.estimatedSeconds() > 0) "Environ ${formatDuration(block.estimatedSeconds() / 60 * 60)}, ${plural(block.exercises.size, "exercice")}." else plural(block.exercises.size, "exercice") + ".")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SecondaryButton("Monter", Modifier.weight(1f), at > 0) { change { it.moveBlock(block.id, -1) } }
            SecondaryButton("Descendre", Modifier.weight(1f), at < session.blocks.lastIndex) { change { it.moveBlock(block.id, 1) } }
        }
        SecondaryButton("Ajouter un exercice à ce bloc", Modifier.fillMaxWidth(), onClick = onAdd)
        SecondaryButton("Retirer le bloc", Modifier.fillMaxWidth()) { onDismiss(); change { it.copy(blocks = it.blocks.filterNot { b -> b.id == block.id }) } }
    }
}

@Composable
private fun AddBlockSheet(onDismiss: () -> Unit, onPick: (BlockRole) -> Unit) = Sheet(onDismiss) {
    Text("Ajouter un bloc", Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
    ListRow("Échauffement", "Au début de la séance") { onPick(BlockRole.WARMUP) }
    ListRow("Entraînement", "Pour un circuit, un fractionné, ou une partie à part") { onPick(BlockRole.MAIN) }
    ListRow("Retour au calme", "À la fin") { onPick(BlockRole.COOLDOWN) }
}
