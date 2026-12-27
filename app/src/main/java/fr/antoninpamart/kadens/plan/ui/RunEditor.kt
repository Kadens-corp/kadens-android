package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.R
import fr.antoninpamart.kadens.plan.model.BlockRole
import fr.antoninpamart.kadens.plan.model.PACE_STEP
import fr.antoninpamart.kadens.plan.model.Plan
import fr.antoninpamart.kadens.plan.model.RunBlock
import fr.antoninpamart.kadens.plan.model.RunSession
import fr.antoninpamart.kadens.plan.model.RunStep
import fr.antoninpamart.kadens.plan.model.dayOf
import fr.antoninpamart.kadens.plan.model.duration
import fr.antoninpamart.kadens.plan.model.formatDuration
import fr.antoninpamart.kadens.plan.model.formatKg
import fr.antoninpamart.kadens.plan.model.formatMeters
import fr.antoninpamart.kadens.plan.model.formatPace
import fr.antoninpamart.kadens.plan.model.runVolume

/** Une séance de course : des étapes, seules ou répétées. */
@Composable
fun RunEditor(session: RunSession, plan: Plan, weekIndex: Int, actions: EditorActions, modifier: Modifier = Modifier) {
    fun save(blocks: List<RunBlock>) = actions.replace(session.copy(blocks = blocks))

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        EditorBar(session.title.ifBlank { "Course" }, actions.close, actions.delete)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TitleField(session.title, "Course") { actions.replace(session.copy(title = it)) }
            DayLine(plan.weeks[weekIndex].dayOf(session.id), actions.move, actions.copyTo)
            session.blocks.forEachIndexed { i, block ->
                BlockCard(
                    block,
                    onChange = { new -> save(session.blocks.mapIndexed { j, old -> if (j == i) new else old }) },
                    onRemove = if (session.blocks.size == 1) null else ({ save(session.blocks.filterIndexed { j, _ -> j != i }) }),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AddBlock("Étape", Modifier.weight(1f)) { save(session.blocks + RunBlock(listOf(RunStep(seconds = 600)))) }
                AddBlock("Fractionné", Modifier.weight(1f)) {
                    save(session.blocks + RunBlock(listOf(RunStep(meters = 400), RunStep(seconds = 60)), rounds = 6))
                }
            }
            HorizontalDivider(color = Kadens.Border)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Cette séance", style = MaterialTheme.typography.labelMedium, color = Kadens.InkMuted)
                    Text(runVolume(listOf(session)), style = MaterialTheme.typography.titleLarge)
                }
                Column(Modifier.weight(1f)) { RunTotal(plan, weekIndex, "Ta semaine") }
            }
        }
    }
}

@Composable
private fun AddBlock(label: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), border = BorderStroke(1.dp, Kadens.BorderStrong)) {
        Text("+ $label", color = Kadens.Ink)
    }
}

@Composable
private fun BlockCard(block: RunBlock, onChange: (RunBlock) -> Unit, onRemove: (() -> Unit)?) {
    Surface(shape = RoundedCornerShape(10.dp), color = Kadens.Surface, border = BorderStroke(1.dp, Kadens.Border)) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp, bottom = 8.dp)) {
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (block.role) {
                        BlockRole.WARMUP -> "Échauffement"
                        BlockRole.COOLDOWN -> "Retour au calme"
                        BlockRole.MAIN -> if (block.rounds > 1) "Fractionné" else "Course"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (block.rounds > 1 || block.steps.size > 1) {
                    Stepper("${block.rounds} fois", "répétitions", block.rounds > 1, { onChange(block.copy(rounds = block.rounds - 1)) }) {
                        onChange(block.copy(rounds = block.rounds + 1))
                    }
                }
                if (onRemove != null) IconAction(R.drawable.ic_close, "Retirer ce bloc", tint = Kadens.InkMuted, onClick = onRemove)
            }
            block.steps.forEachIndexed { i, step ->
                if (i > 0) HorizontalDivider(Modifier.padding(end = 12.dp, top = 6.dp, bottom = 6.dp), color = Kadens.Border)
                if (block.rounds > 1 && block.steps.size == 2) {
                    Text(if (i == 0) "Effort" else "Récupération", style = MaterialTheme.typography.labelMedium, color = Kadens.InkMuted)
                }
                StepFields(step) { new -> onChange(block.copy(steps = block.steps.mapIndexed { j, old -> if (j == i) new else old })) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepFields(step: RunStep, onChange: (RunStep) -> Unit) {
    var typing by rememberSaveable { mutableStateOf(false) }
    val meters = step.meters
    val seconds = step.seconds ?: 0

    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.Center) {
        if (meters != null) {
            val by = if (meters < 1000) 100 else 500
            Stepper(formatMeters(meters), "distance", meters > 100, { onChange(step.copy(meters = (meters - by).coerceAtLeast(100))) }, onType = { typing = true }) {
                onChange(step.copy(meters = meters + by))
            }
        } else {
            val by = if (seconds < 120) 10 else if (seconds < 600) 30 else 300
            Stepper(formatDuration(seconds), "durée", seconds > 10, { onChange(step.copy(seconds = (seconds - by).coerceAtLeast(10))) }, onType = { typing = true }) {
                onChange(step.copy(seconds = seconds + by))
            }
        }
        val zone = step.zone
        Stepper(
            text = if (zone == null) "Zone libre" else "Zone $zone",
            name = "zone",
            canDecrease = zone != null,
            onDecrease = { onChange(step.copy(zone = zone?.minus(1)?.takeIf { it > 0 })) },
        ) { onChange(step.copy(zone = ((zone ?: 0) + 1).coerceAtMost(5))) }
        val pace = step.pace
        Stepper(
            text = if (pace == null) "Allure libre" else "${formatPace(pace)} /km",
            name = "secondes au kilomètre",
            canDecrease = pace == null || pace > 120,
            onDecrease = { onChange(step.copy(pace = pace?.minus(PACE_STEP) ?: DEFAULT_PACE)) },
        ) { onChange(step.copy(pace = pace?.plus(PACE_STEP) ?: DEFAULT_PACE)) }
        // Passer de l'un à l'autre garde l'étape équivalente dès que l'allure est connue.
        TextButton({
            onChange(
                if (meters != null) {
                    step.copy(meters = null, seconds = step.duration() ?: 1800)
                } else {
                    step.copy(meters = step.pace?.let { Math.round(seconds * 1000.0 / it / 100).toInt() * 100 }?.coerceAtLeast(100) ?: 5000, seconds = null)
                },
            )
        }) { Text(if (meters != null) "En min" else "En km") }
        if (pace != null) TextButton({ onChange(step.copy(pace = null)) }) { Text("Libre") }
    }
    if (typing) {
        val current = if (meters != null) formatKg(meters / 1000.0) else formatKg(seconds / 60.0)
        NumberDialog(if (meters != null) "Distance en km" else "Durée en minutes", current, { typing = false }) { value ->
            typing = false
            if (value != null && value > 0) {
                onChange(if (meters != null) step.copy(meters = Math.round(value * 1000).toInt()) else step.copy(seconds = Math.round(value * 60).toInt()))
            }
        }
    }
}

private const val DEFAULT_PACE = 330
