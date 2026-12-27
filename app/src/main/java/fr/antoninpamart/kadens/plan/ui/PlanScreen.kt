package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.PlanViewModel
import fr.antoninpamart.kadens.plan.model.*

private data class Cell(val week: Int, val day: Int)

/** Toutes les semaines d'un coup. Toucher un numéro choisit la semaine, toucher un jour l'ouvre. */
@Composable
fun PlanScreen(plan: Plan, library: Library, model: PlanViewModel) {
    var picked by rememberSaveable(plan.id) { mutableStateOf(listOf<Int>()) }
    val chosen = picked.filter { it < plan.weeks.size }
    val board = rememberDragBoard()
    val list = rememberLazyListState()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(26.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
            Box(Modifier.width(44.dp))
            DAY_LETTERS.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Kadens.InkMuted, textAlign = TextAlign.Center) }
            Box(Modifier.width(58.dp))
        }
        LazyColumn(Modifier.weight(1f), list, PaddingValues(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            itemsIndexed(plan.weeks) { i, week ->
                WeekRow(plan, i, week, i in chosen, chosen.firstOrNull() == i, library, board, model) { picked = if (i in chosen) chosen - i else chosen + i }
            }
            item {
                TextAction("Ajouter une semaine", enabled = plan.weeks.size < Plan.MAX_WEEKS) { model.changePlan { it.addWeeks(1) } }
            }
        }
        WeekTools(plan, chosen, library, model) { picked = it }
    }
}

@Composable
private fun WeekRow(plan: Plan, i: Int, week: Week, on: Boolean, source: Boolean, library: Library, board: DragBoard, model: PlanViewModel, onPick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(55.dp).background(if (on) Kadens.Track else Color.Transparent), Arrangement.spacedBy(2.dp)) {
        Box(
            Modifier.width(44.dp).fillMaxHeight().background(if (source) Kadens.Ink else Kadens.Surface).border(1.dp, if (on) Kadens.Ink else Kadens.Border)
                .toggleable(on) { onPick() }.semantics { contentDescription = "Semaine ${i + 1}" },
            contentAlignment = Alignment.Center,
        ) { Text("S${i + 1}", style = Digits.Cell, color = if (source) Color.White else Kadens.Ink) }
        week.days.forEachIndexed { day, sessions ->
            val cell = Cell(i, day)
            Column(
                Modifier.weight(1f).fillMaxHeight().dropTarget(board, cell).background(if (board.over == cell) Kadens.BorderStrong else Kadens.Surface)
                    .clickable(onClickLabel = "Ouvrir") { model.openWeek(i) }
                    .semantics(mergeDescendants = true) { contentDescription = "Semaine ${i + 1}, ${DAY_NAMES[day]} : ${sessions.joinToString(", ") { sessionTitle(it, library) + if (it.isMissed) " ratée" else if (it.isDone) " faite" else "" }.ifEmpty { "rien" }}" },
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                sessions.take(3).forEach { session ->
                    Box(
                        Modifier.weight(1f).fillMaxWidth().background(Kadens.of(mainActivity(session, library)).copy(alpha = if (board.item == session.id) .3f else if (session.isMissed) .45f else 1f))
                            .liftable(board, session.id) { target ->
                                if (target is Cell && target != cell) model.changePlan("Séance déplacée en S${target.week + 1}, ${DAY_NAMES[target.day]}") { it.moveSession(session.id, target.week, target.day) }
                            },
                        contentAlignment = Alignment.Center,
                    ) { Text(shortSize(session, library), style = Digits.Small, color = Color.White, maxLines = 1, softWrap = false) }
                }
            }
        }
        val same = plan.sameAs(i)
        Column(Modifier.width(58.dp).fillMaxHeight().padding(end = 4.dp), Arrangement.Center, Alignment.End) {
            val sets = gymSets(week.sessions, library)
            val km = Activity.entries.filter { it.isEndurance }.sumOf { km(week.sessions, library, it) }
            // Une semaine finie dit ce qui a été fait ; le prévu n'est là que pour comparer.
            val done = if (week.isOver) gymSets(week.actual(library).sessions, library) else sets
            if (sets > 0) Hint(if (done == sets) "$sets sér." else "$done/$sets", color = Kadens.Ink)
            if (km > 0) Hint("${formatNumber(km)} km", color = Kadens.Ink)
            if (same != null) Hint("= S${same + 1}")
        }
    }
}

private fun shortSize(session: Session, library: Library): String = sessionSize(session, library).removeSuffix(" sér.").removeSuffix(" km").replace(" min", "′")

@Composable
private fun WeekTools(plan: Plan, chosen: List<Int>, library: Library, model: PlanViewModel, onPick: (List<Int>) -> Unit) {
    val source = chosen.firstOrNull()
    val targets = chosen.drop(1).sorted()
    val names = targets.joinToString(", ") { "S${it + 1}" }
    HorizontalDivider(color = Kadens.Ink)
    Column(Modifier.background(Kadens.Surface).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
        Hint(
            when {
                source == null -> "Touche une semaine pour la recopier, l'alléger ou la retirer. Appuie longtemps sur une séance pour la déplacer."
                targets.isEmpty() -> "S${source + 1} choisie. Touche maintenant celles qui doivent la recopier."
                targets.any { !plan.weeks[it].isEmpty } -> "S${source + 1} remplacera ce que portent $names. Les séances déjà faites restent."
                else -> "S${source + 1} sera recopiée sur $names."
            },
        )
        if (source == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SecondaryButton("Ajouter 4 semaines", Modifier.weight(1f), plan.weeks.size < Plan.MAX_WEEKS) { model.changePlan("4 semaines ajoutées") { it.addWeeks(4) } }
            }
            return@Column
        }
        PrimaryButton(if (targets.isEmpty()) "Recopier S${source + 1}" else "Recopier S${source + 1} sur $names", enabled = targets.isNotEmpty() && !plan.weeks[source].isEmpty) {
            model.changePlan("S${source + 1} recopiée sur $names") { it.copyWeek(source, targets) }
            onPick(emptyList())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SecondaryButton("Suivantes", Modifier.weight(1f), source < plan.weeks.lastIndex) { onPick(listOf(source) + (source + 1..plan.weeks.lastIndex)) }
            SecondaryButton("Alléger", Modifier.weight(1f)) {
                model.changePlan("Allégée : 40 % de séries ou 35 % de distance en moins") { it.easeWeeks(chosen.toSet(), library) }
                onPick(emptyList())
            }
            SecondaryButton("Retirer", Modifier.weight(1f), plan.weeks.size > chosen.size) {
                model.changePlan(if (chosen.size == 1) "S${source + 1} retirée" else "${chosen.size} semaines retirées") { it.removeWeeks(chosen.toSet()) }
                onPick(emptyList())
            }
        }
    }
}
