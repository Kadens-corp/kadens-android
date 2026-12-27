package fr.antoninpamart.kadens.plan.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.R

val DAY_LETTERS = listOf("L", "M", "M", "J", "V", "S", "D")
val DAY_NAMES = listOf("Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi", "Dimanche")

@Composable
fun IconAction(
    @DrawableRes icon: Int,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = Kadens.Ink,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = modifier, enabled = enabled) {
        Icon(
            painterResource(icon),
            contentDescription = label,
            tint = if (enabled) tint else Kadens.BorderStrong,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** Une pastille qu'on choisit parmi d'autres, ou qu'on coche avec `role = Role.Checkbox`. */
@Composable
fun Choice(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    padding: Dp = 14.dp,
    role: Role = Role.RadioButton,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Surface(
        modifier = modifier.clip(shape).selectable(selected, role = role, onClick = onClick),
        shape = shape,
        color = if (selected) Kadens.Ink else Kadens.Surface,
        contentColor = if (selected) Color.White else Kadens.Ink,
        border = BorderStroke(1.dp, if (selected) Kadens.Ink else Kadens.BorderStrong),
    ) {
        Box(Modifier.heightIn(min = 40.dp).padding(horizontal = padding), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
    }
}

/** Deux réglages tiennent côte à côte sur un petit écran. */
private val NARROW = Modifier.size(width = 40.dp, height = 48.dp)

/** « − 3 séries + ». Avec `onType`, toucher la valeur permet de l'écrire. */
@Composable
fun Stepper(
    text: String,
    name: String,
    canDecrease: Boolean,
    onDecrease: () -> Unit,
    modifier: Modifier = Modifier,
    onType: (() -> Unit)? = null,
    onIncrease: () -> Unit,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconAction(R.drawable.ic_minus, "Moins de $name", NARROW, enabled = canDecrease, onClick = onDecrease)
        Box(
            Modifier.widthIn(min = 62.dp).heightIn(min = 40.dp).clip(RoundedCornerShape(8.dp))
                .then(if (onType == null) Modifier else Modifier.background(Kadens.Fill).clickable(onClickLabel = "Écrire la valeur", onClick = onType))
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
        IconAction(R.drawable.ic_plus, "Plus de $name", NARROW, onClick = onIncrease)
    }
}

/** Le nom de la séance. Vide, l'app garde celui qu'elle propose. */
@Composable
fun TitleField(title: String, automatic: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = title,
        onValueChange = onChange,
        label = { Text("Nom de la séance") },
        placeholder = { Text(automatic) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Le jour de la séance ouverte, et les deux gestes qui en partent. */
@Composable
fun DayLine(day: Int, onMove: (Int) -> Unit, onCopy: (List<Int>) -> Unit) {
    var moving by rememberSaveable { mutableStateOf(false) }
    var copying by rememberSaveable { mutableStateOf(false) }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(DAY_NAMES[day], style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        TextButton({ moving = true }) { Text("Déplacer") }
        TextButton({ copying = true }) { Text("Refaire un autre jour") }
    }
    if (moving) {
        AlertDialog(
            onDismissRequest = { moving = false },
            title = { Text("Déplacer la séance", style = MaterialTheme.typography.titleLarge) },
            text = { DayChoices { i -> Choice(DAY_NAMES[i], i == day) { moving = false; onMove(i) } } },
            confirmButton = { TextButton({ moving = false }) { Text("Fermer") } },
        )
    }
    if (copying) {
        var days by remember { mutableStateOf(emptySet<Int>()) }
        AlertDialog(
            onDismissRequest = { copying = false },
            title = { Text("Refaire cette séance", style = MaterialTheme.typography.titleLarge) },
            text = {
                DayChoices { i ->
                    if (i != day) {
                        Choice(DAY_NAMES[i], i in days, role = Role.Checkbox) { days = if (i in days) days - i else days + i }
                    }
                }
            },
            confirmButton = {
                TextButton({ copying = false; onCopy(days.sorted()) }, enabled = days.isNotEmpty()) { Text("Ajouter") }
            },
            dismissButton = { TextButton({ copying = false }) { Text("Annuler") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayChoices(choice: @Composable (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DAY_NAMES.indices.forEach { choice(it) }
    }
}

/** Écrire une valeur au clavier. `onValue(null)` : champ vidé. */
@Composable
fun NumberDialog(title: String, initial: String, onDismiss: () -> Unit, onValue: (Double?) -> Unit) {
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val value = field.text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..2000.0 }
    val valid = field.text.isBlank() || value != null
    val confirm = { if (valid) onValue(value) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                isError = !valid,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { confirm() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(confirm, enabled = valid) { Text("Valider") } },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}
