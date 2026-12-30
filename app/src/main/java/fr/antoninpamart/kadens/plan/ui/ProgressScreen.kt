package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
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
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.PlanViewModel
import fr.antoninpamart.kadens.plan.model.*
import fr.antoninpamart.kadens.plan.model.Target

/** Lire le plan semaine par semaine, ou le faire monter. */
@Composable
fun ProgressScreen(plan: Plan, week: Int, catalog: Catalog, model: PlanViewModel) {
    var table by rememberSaveable { mutableStateOf(true) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp), Arrangement.spacedBy(4.dp)) {
            Choice("Semaine par semaine", table, Modifier.weight(1f)) { table = true }
            Choice("Faire progresser", !table, Modifier.weight(1f)) { table = false }
        }
        SideBySide(!table, plan, Modifier.weight(1f)) { ramp, seen -> if (ramp) RampEditor(seen, catalog, model) else TrendTable(seen, week, catalog.library, model::openWeek) }
    }
}

@Composable
private fun RampEditor(plan: Plan, catalog: Catalog, model: PlanViewModel) {
    val targets = remember(plan, catalog.library) { plan.targets(catalog.library) }
    var chosen by rememberSaveable(plan.id) { mutableStateOf("") }
    var choosing by remember { mutableStateOf(false) }
    val target = targets.firstOrNull { it.id == chosen } ?: targets.firstOrNull { it.main } ?: targets.firstOrNull()
    if (target == null) {
        Column { Empty("Rien à faire progresser pour l'instant", "Il faut un exercice présent au moins deux semaines. Remplis une semaine, puis recopie-la depuis « Plan entier ».") }
        return
    }
    var ramp by remember(target.id, plan.id) { mutableStateOf(plan.defaultRamp(target)) }
    // La cible a pu bouger avec le plan (semaine retirée) : la rampe ne vise que ce qui existe.
    val safe = ramp.copy(target = target, from = ramp.from.coerceIn(0, plan.weeks.lastIndex), to = ramp.to.coerceIn(0, plan.weeks.lastIndex))
    val rows = plan.past(safe, catalog.library) + plan.preview(safe, catalog.library)
    val restart = plan.restart(target, safe.growth, safe.step, catalog.library)?.takeIf { it.ramp.start != safe.start || it.ramp.from != safe.from }
    val changes = rows.count { it.status == RampStatus.CHANGE }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().border(1.dp, Kadens.Ink)) {
                ListRow(target.exerciseName, "${target.sessionTitle}, S${target.firstWeek + 1} à S${target.lastWeek + 1}", "Changer", Kadens.of(target.activity)) { choosing = true }
            }
            if (target.options.size > 1) {
                ChoiceGrid(target.options, target.options.size, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) { growth, cell -> Choice(growth.label, growth == ramp.growth, cell) { ramp = plan.defaultRamp(target, growth) } }
            }
            if (restart != null) RestartOffer(restart) { ramp = restart.ramp }
            RampBars(rows, safe) { i -> ramp = safe.copy(easy = if (i in safe.easy) safe.easy - i else safe.easy + i) }
            Hint("Touche une semaine pour en faire une décharge. La progression reprend ensuite où elle s'était arrêtée.", Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            RampSettings(safe, plan) { ramp = it }
        }
        PrimaryButton(if (changes == 0) "Le plan suit déjà cette progression" else "Appliquer à ${plural(changes, "semaine")}", Modifier.padding(16.dp), changes > 0) {
            model.changePlan("${target.exerciseName} : progression appliquée") { it.apply(safe, catalog.library) }
        }
    }
    if (choosing) Sheet({ choosing = false }) {
        Text("Faire progresser", Modifier.padding(start = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
        targets.groupBy { it.lineage }.values.forEach { group ->
            SectionTitle(group.first().sessionTitle, Modifier.padding(start = 16.dp, top = 12.dp, bottom = 6.dp))
            group.forEach { ListRow(it.exerciseName, "S${it.firstWeek + 1} à S${it.lastWeek + 1}", if (it.id == target.id) "choisi" else null, Kadens.of(it.activity)) { chosen = it.id; choosing = false } }
        }
    }
}

private val Target.id: String get() = "$lineage/$exerciseKey"

/** Le plan ne se recale pas tout seul : une mauvaise nuit ne doit pas le faire baisser. */
@Composable
private fun RestartOffer(restart: Restart, onAccept: () -> Unit) = Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).fillMaxWidth().background(Kadens.Track).padding(12.dp), Arrangement.spacedBy(8.dp)) {
    val format = restart.ramp.growth::format
    Hint(
        "En S${restart.week + 1}, " + when {
            restart.done != restart.planned -> "${format(restart.done)} faits au lieu de ${format(restart.planned)}."
            !restart.held -> "${format(restart.done)}, mais pas toutes les séries ou répétitions prévues."
            else -> "${format(restart.done)} faits, puis une séance ratée."
        },
        color = Kadens.Ink,
    )
    SecondaryButton("Repartir de ${format(restart.ramp.start)} en S${restart.ramp.from + 1}", onClick = onAccept)
}

@Composable
private fun RampBars(rows: List<RampWeek>, ramp: Ramp, onToggle: (Int) -> Unit) = BoxWithConstraints(Modifier.padding(top = 16.dp)) {
    val values = rows.mapNotNull { it.after } + rows.mapNotNull { it.done }
    // Partir de zéro écraserait un écart de 2,5 kg : l'échelle commence un peu sous la plus petite valeur.
    val top = values.maxOrNull() ?: 1.0
    val bottom = (values.minOrNull() ?: 0.0).let { it - (top - it).coerceAtLeast(top * .1) }
    val each = ((maxWidth - 16.dp) / minOf(rows.size, 8)) - 3.dp
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp).height(230.dp), Arrangement.spacedBy(3.dp), Alignment.Bottom) {
        rows.forEach { row ->
            val value = row.after
            val color = Kadens.of(ramp.target.activity)
            Column(
                Modifier.width(each.coerceAtLeast(38.dp)).fillMaxHeight().toggleable(row.easy, enabled = value != null && row.week >= ramp.from && row.status != RampStatus.DONE && row.status != RampStatus.MISSED) { onToggle(row.week) }
                    .semantics(mergeDescendants = true) { contentDescription = "Semaine ${row.week + 1}, ${row.done?.let { "${ramp.growth.format(it)} faits, " } ?: ""}${value?.let { "${ramp.growth.format(it)} prévus" } ?: "absent"}${if (row.status == RampStatus.MISSED) ", ratée" else ""}${if (row.easy) ", décharge" else ""}" },
                Arrangement.Bottom, Alignment.CenterHorizontally,
            ) {
                Text((row.done ?: value)?.let { short(ramp.growth, it) } ?: "–", style = Digits.Small.copy(fontSize = Digits.Small.fontSize * 1.15f), maxLines = 1)
                fun height(of: Double) = (140 * ((of - bottom) / (top - bottom)).toFloat().coerceIn(.04f, 1f)).dp
                // Plein : fait. Teinté : prévu. Vide : prévu en décharge, ou passé sans qu'on sache ce qui a été fait.
                val past = row.status == RampStatus.DONE || row.status == RampStatus.MISSED
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    if (row.done != null) Box(Modifier.fillMaxWidth().height(height(row.done)).background(color))
                    if (value != null) Box(
                        Modifier.fillMaxWidth().height(height(value)).background(if (past || row.easy) Color.Transparent else color.copy(alpha = .28f))
                            .border(1.dp, if (row.done != null) Kadens.Ink else if (past) Kadens.BorderStrong else color),
                    )
                }
                Hint(if (row.sets > 0) "${row.sets} sér." else if (row.easy) "allégé" else " ", Modifier.padding(top = 3.dp))
                Text("S${row.week + 1}", style = Digits.Small)
                Text(
                    when { row.status == RampStatus.MISSED -> "ratée"; row.done != null && row.done != value && value != null -> "prévu ${short(ramp.growth, value)}"; row.done != null -> if (row.held) "fait" else "incomplet"; row.status == RampStatus.DONE -> "faite"; row.status == RampStatus.CHANGE && row.before != null && row.before != row.after -> "au lieu de ${short(ramp.growth, row.before)}"; else -> " " },
                    style = MaterialTheme.typography.labelSmall, color = Kadens.InkMuted, textAlign = TextAlign.Center, minLines = 2, maxLines = 2,
                )
            }
        }
    }
}

private fun short(growth: Growth, value: Double): String = growth.format(value).removeSuffix(" kg").removeSuffix(" reps").removeSuffix(" tours").removeSuffix(" tour")

@Composable
private fun RampSettings(ramp: Ramp, plan: Plan, onChange: (Ramp) -> Unit) = Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
    val unit = when (ramp.growth) {
        Growth.WEIGHT -> 1.25
        Growth.REPS, Growth.ROUNDS -> 1.0
        Growth.SECONDS -> if (ramp.start >= 600) 60.0 else 5.0
        Growth.METERS -> if (ramp.start < 3000) 50.0 else 500.0
    }
    val big = if (ramp.growth == Growth.WEIGHT) 2.5 else unit
    SettingRow("Départ en S${ramp.from + 1}") {
        Stepper(ramp.growth.format(ramp.start), "départ", onLess = if (ramp.start - big > 0) ({ onChange(ramp.copy(start = ramp.start - big)) }) else null, onMore = { onChange(ramp.copy(start = ramp.start + big)) })
    }
    SettingRow("Chaque semaine") {
        Stepper(if (ramp.step == 0.0) "pareil" else signed(ramp.step) { ramp.growth.format(it) }, "progression", onLess = { onChange(ramp.copy(step = ramp.step - unit)) }, onMore = { onChange(ramp.copy(step = ramp.step + unit)) })
    }
    if (ramp.easy.isNotEmpty()) SettingRow(if (ramp.growth.cutsItself) "En décharge" else "Séries en décharge") {
        Stepper("−${ramp.cut} %", "allègement", onLess = if (ramp.cut > 10) ({ onChange(ramp.copy(cut = ramp.cut - 5)) }) else null, onMore = if (ramp.cut < 80) ({ onChange(ramp.copy(cut = ramp.cut + 5)) }) else null)
    }
    SettingRow("De") {
        Stepper("S${ramp.from + 1}", "première semaine", onLess = if (ramp.from > 0) ({ onChange(ramp.copy(from = ramp.from - 1)) }) else null, onMore = if (ramp.from < ramp.to) ({ onChange(ramp.copy(from = ramp.from + 1)) }) else null)
    }
    SettingRow("À") {
        Stepper("S${ramp.to + 1}", "dernière semaine", onLess = if (ramp.to > ramp.from) ({ onChange(ramp.copy(to = ramp.to - 1)) }) else null, onMore = if (ramp.to < plan.weeks.lastIndex) ({ onChange(ramp.copy(to = ramp.to + 1)) }) else null)
    }
}
