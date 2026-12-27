package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.model.Library
import fr.antoninpamart.kadens.plan.model.Plan
import fr.antoninpamart.kadens.plan.model.Trend
import fr.antoninpamart.kadens.plan.model.actual
import fr.antoninpamart.kadens.plan.model.exerciseTrends
import fr.antoninpamart.kadens.plan.model.isOver
import fr.antoninpamart.kadens.plan.model.isStarted
import fr.antoninpamart.kadens.plan.model.muscleTrends
import fr.antoninpamart.kadens.plan.model.volumeTrends

private val LABEL_WIDTH = 124.dp
private val CELL_WIDTH = 74.dp

/**
 * Le plan en tableau : une colonne par semaine, et sous chaque valeur l'écart
 * avec la fois d'avant. Une semaine passée montre le réalisé, et le prévu s'il en
 * diffère. Toutes les lignes défilent ensemble.
 */
@Composable
fun TrendTable(plan: Plan, week: Int, library: Library, onOpenWeek: (Int) -> Unit) {
    val actual = remember(plan, library) { plan.actual(library) }
    val volume = remember(plan, library) { plan.volumeTrends(library, actual) }
    val exercises = remember(plan, library) { plan.exerciseTrends(library, actual) }
    val muscles = remember(plan, library) { plan.muscleTrends(library, actual) }

    if (volume.isEmpty()) {
        Hint("Remplis une semaine pour suivre son évolution.", Modifier.padding(16.dp))
        return
    }

    val scroll = rememberScrollState()
    val cell = with(LocalDensity.current) { CELL_WIDTH.roundToPx() }
    LaunchedEffect(plan.id, scroll.maxValue) { scroll.scrollTo((week - 1).coerceAtLeast(0) * cell) }

    Column(Modifier.fillMaxSize()) {
        Line("", scroll, Modifier.background(Kadens.Paper)) {
            plan.weeks.forEachIndexed { i, one ->
                Column(Modifier.width(CELL_WIDTH).clickable(onClickLabel = "Ouvrir la semaine ${i + 1}") { onOpenWeek(i) }.padding(8.dp, 8.dp)) {
                    Text("Sem. ${i + 1}", style = MaterialTheme.typography.labelLarge, color = if (i == week) Kadens.Accent else Kadens.Ink)
                    Text(if (one.isOver) "fait" else if (one.isStarted) "en cours" else "prévu", style = MaterialTheme.typography.labelMedium, color = Kadens.InkMuted)
                }
            }
        }
        HorizontalDivider(color = Kadens.BorderStrong)
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            section("Volume", volume, scroll)
            section("Exercices", exercises, scroll)
            section("Séries par muscle", muscles, scroll)
        }
    }
}

private fun LazyListScope.section(title: String, trends: List<Trend>, scroll: ScrollState) {
    if (trends.isEmpty()) return
    item {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 6.dp))
    }
    items(trends) { trend ->
        Line(trend.label, scroll, Modifier.background(Kadens.Surface)) {
            trend.cells.forEachIndexed { i, cell ->
                Column(
                    Modifier.width(CELL_WIDTH).padding(horizontal = 8.dp, vertical = 7.dp).semantics(mergeDescendants = true) {
                        contentDescription = "Semaine ${i + 1} : " + (cell?.let { listOfNotNull(it.value, it.change, it.planned?.let { planned -> "prévu $planned" }).joinToString(", ") } ?: "rien")
                    },
                ) {
                    Text(
                        cell?.value ?: "–",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (cell == null) Kadens.BorderStrong else Kadens.Ink,
                        maxLines = 1,
                    )
                    val change = cell?.change
                    if (change != null) {
                        Text(
                            change,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (change.startsWith("+")) Kadens.Up else Kadens.InkMuted,
                            maxLines = 1,
                        )
                    }
                    cell?.planned?.let { Text("prévu ${it.removeSuffix(" kg")}", style = MaterialTheme.typography.labelSmall, color = Kadens.InkMuted, maxLines = 1) }
                }
            }
        }
        HorizontalDivider(color = Kadens.Border)
    }
}

/** Le nom reste en place, les semaines défilent. */
@Composable
private fun Line(label: String, scroll: ScrollState, modifier: Modifier, cells: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(LABEL_WIDTH).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        )
        Row(
            Modifier.weight(1f).fillMaxHeight().horizontalScroll(scroll),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) { cells() }
    }
}
