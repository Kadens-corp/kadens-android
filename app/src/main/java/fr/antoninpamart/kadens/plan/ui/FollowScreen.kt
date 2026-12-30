package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.PlanViewModel
import fr.antoninpamart.kadens.plan.R
import fr.antoninpamart.kadens.plan.Route
import fr.antoninpamart.kadens.plan.model.*
import java.time.LocalDate

/*
 * Le Suivi : ce qui s'est passé, en lecture seule. Plein : fait. Contour : pas fait
 * encore. Le Plan, lui, n'en porte aucune trace.
 */

private val FollowState.back: Color? get() = if (this == FollowState.MISSED) Kadens.Track else null

/** La semaine en sept colonnes, comme dans le Plan : on compare les deux d'un geste. */
@Composable
fun FollowWeekScreen(plan: Plan, index: Int, today: LocalDate, catalog: Catalog, model: PlanViewModel) = Column(Modifier.fillMaxSize()) {
    val library = catalog.library
    val now = plan.weekAt(today)
    WeekBars(plan, index, now, library, rememberDragBoard(), follow = true, onOpen = model::openWeek)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        SideBySide(index, plan.weeks[index]) { shown, week ->
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 10.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(3.dp)) {
                    week.days.forEachIndexed { day, sessions ->
                        val isToday = shown == now && day == today.dayOfWeek.ordinal
                        Column(Modifier.weight(1f).fillMaxHeight().heightIn(min = 226.dp).background(Kadens.Surface).border(1.dp, if (isToday) Kadens.Ink else Kadens.Border)) {
                            Text(
                                DAY_LETTERS[day],
                                Modifier.fillMaxWidth().background(if (isToday) Kadens.Ink else Color.Transparent).padding(vertical = 5.dp)
                                    .semantics { contentDescription = DAY_NAMES[day] + if (isToday) ", aujourd'hui" else "" },
                                style = MaterialTheme.typography.labelMedium, color = if (isToday) Color.White else Kadens.InkMuted, textAlign = TextAlign.Center,
                            )
                            Column(Modifier.padding(2.dp), Arrangement.spacedBy(3.dp)) {
                                sessions.forEach { FollowTile(it, today, library) { model.open(Route.FollowSession(it.id)) } }
                            }
                        }
                    }
                }
                FollowLoad(week, catalog)
            }
        }
    }
}

@Composable
private fun FollowTile(session: Session, today: LocalDate, library: Library, onClick: () -> Unit) {
    val state = session.followState(today)
    val title = sessionTitle(session, library)
    val color = Kadens.of(mainActivity(session, library))
    val text = when (state) { FollowState.DONE -> Color.White; FollowState.MISSED -> Kadens.InkMuted; else -> Kadens.Ink }
    // « 14/16 sér. » : le fait sur le prévu. Sans détail noté, on ne prétend pas que tout est passé.
    val size = when (state) {
        FollowState.DONE -> when {
            !session.hasDetail -> state.label
            else -> session.shortfall(library) ?: (sessionSize(session, library) + if (session.isLighter(library)) " allégée" else "")
        }
        FollowState.COMING -> sessionSize(session, library)
        else -> state.label
    }
    Column(
        Modifier.fillMaxWidth().heightIn(min = 78.dp).background(if (state == FollowState.DONE) color else state.back ?: Color.Transparent)
            .border(1.dp, if (state == FollowState.MISSED) Kadens.BorderStrong else color).clickable(onClickLabel = "Voir la séance", onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 5.dp).semantics(mergeDescendants = true) { contentDescription = listOf(title, state.label, size).distinct().joinToString(", ") },
        Arrangement.SpaceBetween,
    ) {
        TileTitle(title, text)
        Text(size, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = if (state == FollowState.UNLOGGED) Kadens.AccentDark else text, maxLines = 2)
    }
}

/** Ce qui est fait, sur ce qui était prévu. */
@Composable
private fun FollowLoad(week: Week, catalog: Catalog) {
    val library = catalog.library
    val done = remember(week, library) { week.done(library).sessions }
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 16.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
        BodyMap(catalog.body, muscleSets(done, library), Modifier.height(190.dp))
        Column(Modifier.weight(1f), Arrangement.spacedBy(7.dp)) {
            if (week.isEmpty) {
                Hint("Rien de prévu cette semaine.")
                return@Column
            }
            Total("${done.size}/${week.sessions.size}", if (week.sessions.size > 1) "séances faites" else "séance faite")
            val sets = gymSets(week.sessions, library)
            val real = gymSets(done, library)
            if (sets > 0 || real > 0) Total(plural(real, "série"), "sur $sets prévues")
            for (activity in Activity.entries.filter { it.isEndurance }) {
                val planned = volume(week.sessions, library, activity)
                val made = volume(done, library, activity)
                if (planned.isNotEmpty() || made.isNotEmpty()) Total(made.ifEmpty { "0 km" }, "${activity.label}, ${planned.ifEmpty { "rien de" }} prévu", Kadens.of(activity))
            }
            Hint("Plein : fait. Contour : à venir.")
        }
    }
}

/** Toutes les semaines du suivi. Toucher un jour ouvre sa semaine. */
@Composable
fun FollowPlanScreen(plan: Plan, week: Int, today: LocalDate, library: Library, model: PlanViewModel) = Column(Modifier.fillMaxSize()) {
    val now = plan.weekAt(today)
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(26.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        Box(Modifier.width(44.dp))
        DAY_LETTERS.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Kadens.InkMuted, textAlign = TextAlign.Center) }
        Box(Modifier.width(58.dp))
    }
    LazyColumn(Modifier.weight(1f), rememberLazyListState((week - 2).coerceAtLeast(0)), PaddingValues(start = 8.dp, end = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        itemsIndexed(plan.weeks) { i, one -> FollowRow(i, one, i == now, today, library) { model.openWeek(i) } }
    }
}

@Composable
private fun FollowRow(i: Int, week: Week, isNow: Boolean, today: LocalDate, library: Library, onOpen: () -> Unit) = Row(Modifier.fillMaxWidth().height(55.dp).clickable(onClickLabel = "Ouvrir la semaine ${i + 1}", onClick = onOpen), Arrangement.spacedBy(2.dp)) {
    Box(Modifier.width(44.dp).fillMaxHeight().background(Kadens.Surface).border(1.dp, Kadens.Border), Alignment.Center) {
        Text("S${i + 1}", Modifier.semantics { contentDescription = "Semaine ${i + 1}" + if (isNow) ", en cours" else "" }, style = Digits.Cell, color = if (isNow) Kadens.Accent else Kadens.Ink)
    }
    week.days.forEachIndexed { day, sessions ->
        val isToday = isNow && day == today.dayOfWeek.ordinal
        Column(
            Modifier.weight(1f).fillMaxHeight().background(Kadens.Surface).then(if (isToday) Modifier.border(2.dp, Kadens.Ink).padding(3.dp) else Modifier)
                .semantics(mergeDescendants = true) { contentDescription = "${DAY_NAMES[day]} : ${sessions.joinToString(", ") { "${sessionTitle(it, library)} ${it.followState(today).label}" }.ifEmpty { "rien" }}" },
            Arrangement.spacedBy(1.dp),
        ) {
            sessions.take(3).forEach { session ->
                val state = session.followState(today)
                val color = Kadens.of(mainActivity(session, library))
                Box(
                    Modifier.weight(1f).fillMaxWidth().background(if (state == FollowState.DONE) color else state.back ?: Color.Transparent).border(1.dp, if (state == FollowState.MISSED) Kadens.BorderStrong else color),
                    Alignment.Center,
                ) {
                    if (state == FollowState.MISSED) Icon(painterResource(R.drawable.ic_close), null, Modifier.size(14.dp), tint = Kadens.InkMuted)
                    else Text(shortSize(if (state == FollowState.DONE) session.actual(library) else session, library), style = Digits.Small, color = if (state == FollowState.DONE) Color.White else Kadens.Ink, maxLines = 1, softWrap = false)
                }
            }
        }
    }
    Column(Modifier.width(58.dp).fillMaxHeight().padding(end = 4.dp), Arrangement.Center, Alignment.End) {
        val done = remember(week, library) { week.done(library).sessions }
        val sets = gymSets(week.sessions, library)
        fun km(of: List<Session>) = Activity.entries.filter { it.isEndurance }.sumOf { km(of, library, it) }
        val far = km(week.sessions)
        if (sets > 0) Hint(if (week.isStarted) "${gymSets(done, library)}/$sets sér." else "$sets sér.", color = Kadens.Ink)
        if (far > 0) Hint(if (week.isStarted) "${formatNumber(km(done))}/${formatNumber(far)} km" else "${formatNumber(far)} km", color = Kadens.Ink)
    }
}

/** Une séance du suivi : le réalisé en gros, le prévu en petit. */
@Composable
fun FollowSessionScreen(session: Session, plan: Plan, today: LocalDate, catalog: Catalog, model: PlanViewModel) = Column(Modifier.fillMaxSize()) {
    val library = catalog.library
    val state = session.followState(today)
    val date = session.calendar?.date?.let(::sayDate)
    BackHeader(sessionTitle(session, library), model::back)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp), Arrangement.spacedBy(4.dp)) {
            Text(
                when {
                    date == null -> "Pas encore datée"
                    state == FollowState.DONE -> "Faite le $date"
                    state == FollowState.MISSED -> "Ratée le $date"
                    else -> "Prévue le $date"
                },
                style = MaterialTheme.typography.labelLarge,
            )
            when {
                date == null -> Hint("Elle prendra sa date au prochain envoi au compte Kadens.")
                state == FollowState.DONE && !session.hasDetail -> Hint("Rien d'autre n'a été noté. Voici ce qui était prévu.")
                state == FollowState.UNLOGGED -> Hint("Son jour est passé et rien n'est noté. Ça se note dans Kadens Live ou sur le site.")
            }
            session.totals(library).forEach {
                Text(it, Modifier.padding(top = 6.dp), style = Digits.Big)
                Hint("Le total de la sortie. Le détail par étape n'est pas connu.")
            }
            if (session.note.isNotBlank()) Hint(session.note, color = Kadens.Ink)
        }
        session.facts(library).forEach { FactRow(it, library) }
        HorizontalDivider(color = Kadens.Border)
        Spacer(Modifier.height(24.dp))
    }
    if (state == FollowState.DONE || state == FollowState.MISSED) {
        val next = plan.nextLike(session)
        if (next != null) PrimaryButton("Ajuster la prochaine, en S${next.first + 1}", Modifier.padding(16.dp)) { model.open(Route.EditSession(next.second.id)) }
    } else PrimaryButton("Modifier la séance", Modifier.padding(16.dp)) { model.open(Route.EditSession(session.id)) }
}

@Composable
private fun FactRow(fact: Fact, library: Library) {
    HorizontalDivider(color = Kadens.Border)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(2.dp)) {
        Text(library[fact.exercise]?.name ?: "Exercice retiré", style = MaterialTheme.typography.titleSmall)
        val done = if (fact.kind == FactKind.SKIPPED) "Pas fait" else fact.done
        if (done != null) Text(done, style = Digits.Cell, color = if (fact.kind == FactKind.SKIPPED) Kadens.InkMuted else Kadens.Ink)
        Hint(
            when (fact.kind) {
                FactKind.AS_PLANNED -> "comme prévu"
                FactKind.EXTRA -> "en plus du plan"
                else -> "prévu : ${fact.planned}"
            },
        )
    }
}
