package fr.antoninpamart.kadens.plan.ui

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.PlanViewModel
import fr.antoninpamart.kadens.plan.R
import fr.antoninpamart.kadens.plan.Route
import fr.antoninpamart.kadens.plan.model.*
import java.time.LocalDate
import kotlin.math.roundToInt

private data class OnDay(val week: Int, val day: Int)
private data class OnWeek(val week: Int)

/** La semaine telle qu'on la demande, en sept colonnes, et ce qu'elle fait au corps. Le réalisé est dans le Suivi. */
@Composable
fun WeekScreen(plan: Plan, index: Int, today: LocalDate, catalog: Catalog, model: PlanViewModel) {
    val library = catalog.library
    val week = plan.weeks[index]
    val now = plan.weekAt(today)
    val board = rememberDragBoard()
    var adding by rememberSaveable { mutableStateOf<Int?>(null) }
    var muscle by rememberSaveable { mutableStateOf<TargetArea?>(null) }
    val lit = muscle?.let { week.daysTraining(it, library) }.orEmpty()

    adding?.let { day -> AddSessionSheet(plan, index, day, catalog, model) { adding = null } }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            WeekBars(plan, index, now, library, board, onOpen = model::openWeek)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                // La semaine suivante est à droite, la précédente à gauche.
                SideBySide(index, plan) { shown, seen ->
                    Column {
                        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 10.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            seen.weeks[shown].days.forEachIndexed { day, sessions ->
                                Column(
                                    Modifier.weight(1f).fillMaxHeight().heightIn(min = 270.dp).dropTarget(board, OnDay(shown, day))
                                        .background(if (board.over == OnDay(shown, day)) Kadens.Track else Kadens.Surface)
                                        .border(1.dp, if (board.over == OnDay(shown, day) || day in lit) Kadens.Ink else Kadens.Border),
                                ) {
                                    Text(
                                        DAY_LETTERS[day], Modifier.fillMaxWidth().padding(vertical = 5.dp).semantics { contentDescription = DAY_NAMES[day] },
                                        style = MaterialTheme.typography.labelMedium, color = Kadens.InkMuted, textAlign = TextAlign.Center,
                                    )
                                    Column(Modifier.weight(1f).padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        sessions.forEach { session ->
                                            SessionTile(
                                                session, library,
                                                Modifier.alpha(if (board.item == session.id || muscle != null && muscle !in muscleSets(listOf(session), library)) .3f else 1f)
                                                    .liftable(board, session.id) { target ->
                                                        when (target) {
                                                            is OnDay -> if (target.day != day) model.changePlan("Séance déplacée au ${DAY_NAMES[target.day]}") { it.moveSession(session.id, shown, target.day) }
                                                            is OnWeek -> if (target.week != shown) model.changePlan("Séance déplacée en semaine ${target.week + 1}") { it.moveSession(session.id, target.week, day) }
                                                        }
                                                    },
                                            ) { model.open(Route.EditSession(session.id)) }
                                        }
                                    }
                                    Box(
                                        Modifier.fillMaxWidth().height(44.dp).clickable(onClickLabel = "Ajouter une séance ${DAY_NAMES[day]}") { adding = day },
                                        contentAlignment = Alignment.Center,
                                    ) { Icon(painterResource(R.drawable.ic_plus), "Ajouter une séance ${DAY_NAMES[day]}", Modifier.size(18.dp), tint = Kadens.InkMuted) }
                                }
                            }
                        }
                        WeekLoad(seen, shown, catalog, muscle) { muscle = if (it == muscle) null else it }
                    }
                }
            }
        }
        Lifted(board, plan, library)
    }
}

/** L'ombre de la séance soulevée, sous le doigt. */
@Composable
private fun BoxScope.Lifted(board: DragBoard, plan: Plan, library: Library) {
    val session = (board.item as? String)?.let(plan::findSession) ?: return
    val density = LocalDensity.current
    var top by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.matchParentSize().onGloballyPositioned { top = it.boundsInRoot().topLeft }) {
        val x = board.finger.x - top.x - with(density) { 30.dp.toPx() }
        val y = board.finger.y - top.y - with(density) { 70.dp.toPx() }
        SessionTile(session, library, Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }.width(60.dp)) {}
    }
}

/** Un mot un peu trop long rapetisse au lieu d'être coupé (« Cours-e ») ; un mot vraiment long se coupe. */
@Composable
fun TileTitle(title: String, color: Color) {
    val base = Digits.Small.copy(lineHeight = Digits.Small.fontSize, hyphens = Hyphens.Auto, localeList = LocaleList("fr"))
    val measurer = rememberTextMeasurer()
    var room by remember { mutableIntStateOf(0) }
    val size = remember(title, room) {
        if (room == 0) return@remember base.fontSize
        val longest = title.split(" ").maxOf { measurer.measure(it, base, softWrap = false).size.width }
        base.fontSize * (room / (longest + 1f)).coerceIn(TILE_SHRINK, 1f)
    }
    Text(title, Modifier.fillMaxWidth().onSizeChanged { room = it.width }, style = base.copy(fontSize = size, lineHeight = size), color = color, maxLines = 4, overflow = TextOverflow.Ellipsis)
}

private const val TILE_SHRINK = .8f

@Composable
private fun SessionTile(session: Session, library: Library, modifier: Modifier, onClick: () -> Unit) {
    val title = sessionTitle(session, library)
    val size = sessionSize(session, library)
    Column(
        modifier.fillMaxWidth().heightIn(min = 78.dp).background(Kadens.of(mainActivity(session, library))).clickable(onClickLabel = "Modifier", onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 5.dp).semantics(mergeDescendants = true) { contentDescription = "$title, $size" },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        TileTitle(title, Color.White)
        Text(size, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1)
    }
}

/** Le plan entier d'un coup d'œil : deux barres par semaine, muscu et endurance. `follow` : la part faite en plein, le reste teinté. */
@Composable
fun WeekBars(plan: Plan, current: Int, now: Int?, library: Library, board: DragBoard, follow: Boolean = false, onOpen: (Int) -> Unit) {
    val list = rememberLazyListState((current - 3).coerceAtLeast(0))
    val loads = remember(plan.weeks, library) {
        plan.weeks.map { week ->
            gymSets(week.sessions, library).toFloat() to week.drawnEndurance(library).toFloat()
        }
    }
    val done = remember(plan.weeks, library, follow) {
        if (follow) plan.weeks.map { it.done(library) }.map { gymSets(it.sessions, library).toFloat() to it.drawnEndurance(library).toFloat() } else null
    }
    val mostSets = (loads + done.orEmpty()).maxOf { it.first }.coerceAtLeast(1f)
    val mostEndurance = (loads + done.orEmpty()).maxOf { it.second }.coerceAtLeast(1f)
    LaunchedEffect(plan.id, current) { list.animateScrollToItem((current - 3).coerceAtLeast(0)) }

    BoxWithConstraints {
        // Huit semaines tiennent sans défiler ; au-delà, un bord coupé dit qu'il y en a d'autres.
        val each = ((maxWidth - 16.dp) / minOf(plan.weeks.size, 8).coerceAtLeast(4)) - 3.dp
        LazyRow(Modifier.padding(top = 4.dp), list, PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            itemsIndexed(plan.weeks) { i, week ->
                val on = i == current
                val (sets, endurance) = loads[i]
                Column(
                    Modifier.width(if (plan.weeks.size > 8) each - 2.dp else each).height(66.dp).dropTarget(board, OnWeek(i))
                        .background(if (on) Kadens.Ink else if (board.over == OnWeek(i)) Kadens.Track else Color.Transparent).clickable { onOpen(i) }
                        .semantics(mergeDescendants = true) {
                            selected = on
                            contentDescription = "Semaine ${i + 1}, ${plural(sets.toInt(), "série")}, ${minutes(week.sessions)} minutes" + if (i == now) ", en cours" else ""
                        }.padding(bottom = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.Bottom),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(Modifier.height(36.dp), Arrangement.spacedBy(3.dp), Alignment.Bottom) {
                        Bar(sets / mostSets, if (on) Color.White else Kadens.Gym, done?.let { it[i].first / mostSets })
                        Bar(endurance / mostEndurance, if (on) Color.White.copy(alpha = .6f) else Kadens.Run, done?.let { it[i].second / mostEndurance })
                    }
                    Text("S${i + 1}", style = Digits.Small, color = if (on) Color.White else if (i == now) Kadens.Accent else Kadens.InkMuted)
                }
            }
        }
    }
}

@Composable
private fun Bar(share: Float, color: Color, done: Float?) = Box(contentAlignment = Alignment.BottomCenter) {
    Box(Modifier.size(9.dp, (36 * share).coerceAtLeast(2f).dp).background(if (done == null) color else color.copy(alpha = color.alpha * .3f)))
    if (done != null && done > 0) Box(Modifier.size(9.dp, (36 * done).coerceAtLeast(2f).dp).background(color))
}

private val BIG_MUSCLES = listOf(
    TargetArea.CHEST, TargetArea.BACK, TargetArea.SHOULDERS, TargetArea.BICEPS, TargetArea.TRICEPS, TargetArea.ABS, TargetArea.LOWER_BACK,
    TargetArea.QUADRICEPS, TargetArea.HAMSTRINGS, TargetArea.GLUTES, TargetArea.CALVES,
)

@Composable
private fun WeekLoad(plan: Plan, index: Int, catalog: Catalog, muscle: TargetArea?, onMuscle: (TargetArea?) -> Unit) {
    val library = catalog.library
    val week = plan.weeks[index]
    val sets = remember(week, library) { muscleSets(week.sessions, library) }
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BodyMap(catalog.body, sets, Modifier.height(190.dp), muscle, onMuscle)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (week.isEmpty) {
                Hint("Touche un + pour poser ta première séance.")
                return@Column
            }
            val previous = plan.weeks.getOrNull(index - 1)?.actual(library)?.sessions?.takeIf { it.isNotEmpty() }
            fun gap(value: (List<Session>) -> Double, format: (Double) -> String): String? {
                val gap = value(week.sessions) - value(previous ?: return null)

                return if (kotlin.math.abs(gap) < .05) "comme S$index" else signed(gap, format)
            }
            val gym = gymSets(week.sessions, library)
            if (gym > 0) {
                val lifted = tonnage(week.sessions, library)
                Total(plural(gym, "série"), listOfNotNull(gap({ gymSets(it, library).toDouble() }, ::formatNumber), if (lifted > 0) "${formatNumber(lifted / 1000)} t" else null).joinToString(", "))
            }
            for (activity in Activity.entries.filter { it.isEndurance }) {
                val volume = volume(week.sessions, library, activity).ifEmpty { continue }
                Total(volume, gap({ km(it, library, activity) }) { if (activity == Activity.SWIMMING) "${(it * 1000).roundToInt()} m" else "${formatNumber(it)} km" }, Kadens.of(activity))
            }
            val time = minutes(week.sessions)
            if (time > 0) Total(formatDuration(time * 60), if (lacksPace(week.sessions)) "hors distances sans allure" else gap({ minutes(it).toDouble() }) { formatDuration(it.roundToInt() * 60) })
            if (muscle != null) {
                val days = week.daysTraining(muscle, library)
                Hint(if (days.isEmpty()) "${muscle.label} : rien cette semaine" else "${muscle.label} : ${formatNumber(sets[muscle] ?: 0.0)} séries, ${days.joinToString(", ") { DAY_NAMES[it] }}", color = Kadens.Ink)
            } else if (gym > 0) {
                val missing = BIG_MUSCLES.filter { it !in sets }
                Hint(if (missing.isEmpty()) "Tous les grands muscles sont travaillés." else "Pas travaillés : ${missing.joinToString(", ") { it.label.lowercase() }}.")
            }
            plan.sameAs(index)?.let { Hint("Identique à S${it + 1}") }
        }
    }
}

@Composable
fun Total(value: String, detail: String?, color: Color = Kadens.Ink) {
    Column {
        Text(value, style = if (value.length > 11) Digits.Cell else Digits.Big, color = color)
        if (!detail.isNullOrEmpty()) Text(detail, style = MaterialTheme.typography.labelMedium, color = Kadens.InkMuted)
    }
}
