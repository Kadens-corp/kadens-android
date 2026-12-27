package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Ce que règle le clavier fixe. `read` renvoie `false` si le texte ne veut rien dire. */
class DockValue(
    val what: String,
    val before: String?,
    val value: String,
    val typed: String,
    val less: (() -> Unit)?,
    val more: (() -> Unit)?,
    val lessLabel: String,
    val moreLabel: String,
    val read: (String) -> Boolean,
)

/** Un bouton du clavier. */
class DockKey(val label: String, val main: Boolean = false, val enabled: Boolean = true, val onClick: () -> Unit)

/**
 * Le clavier fixe du bas : − et + pour ajuster, toucher la valeur pour l'écrire.
 * Il reste au même endroit d'une case à l'autre, le pouce ne bouge pas.
 */
@Composable
fun Dock(value: DockValue, keys: List<DockKey>) {
    var typing by remember(value.what) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(Kadens.Ink).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(value.what, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (value.before != null) Text(value.before, style = MaterialTheme.typography.labelMedium, color = Kadens.OnInkMuted, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth().height(60.dp).border(1.dp, Kadens.OnInkBorder)) {
            DockStep(value.lessLabel, "Moins", value.less)
            Box(Modifier.width(1.dp).fillMaxHeight().background(Kadens.OnInkBorder))
            Box(Modifier.weight(1f).fillMaxHeight().clickable(onClickLabel = "Écrire la valeur") { typing = true }, contentAlignment = Alignment.Center) {
                if (typing) DockField(value) { typing = false } else Text(value.value, style = if (value.value.length > 9) Digits.Cell else Digits.Hero, color = Color.White, maxLines = 1)
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(Kadens.OnInkBorder))
            DockStep(value.moreLabel, "Plus", value.more)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            keys.forEach { key ->
                Box(
                    Modifier.weight(1f).height(46.dp).then(if (key.main) Modifier.background(Color.White) else Modifier.border(1.dp, Kadens.OnInkBorder)).clickable(key.enabled, role = Role.Button, onClick = key.onClick),
                    contentAlignment = Alignment.Center,
                ) { Text(key.label, style = MaterialTheme.typography.labelLarge, color = if (key.main) Kadens.Ink else if (key.enabled) Color.White else Kadens.OnInkBorder, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun DockStep(label: String, name: String, onClick: (() -> Unit)?) = Box(
    Modifier.width(76.dp).fillMaxHeight().clickable(onClick != null, role = Role.Button) { onClick?.invoke() }.semantics { contentDescription = "$name, $label" },
    contentAlignment = Alignment.Center,
) { Text(label, style = Digits.Cell, color = if (onClick == null) Kadens.OnInkBorder else Color.White) }

@Composable
private fun DockField(value: DockValue, onDone: () -> Unit) {
    var field by remember { mutableStateOf(TextFieldValue(value.typed, TextRange(0, value.typed.length))) }
    var wrong by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val finish = { if (value.read(field.text)) onDone() else wrong = true }
    LaunchedEffect(Unit) { focus.requestFocus() }

    BasicTextField(
        field, { field = it; wrong = false },
        // Toucher une autre case valide ce qui est écrit, comme dans un tableur.
        Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { if (it.isFocused) entered = true else if (entered) { value.read(field.text); onDone() } },
        textStyle = Digits.Hero.copy(color = if (wrong) Color(0xFFFF9A94) else Color.White, textAlign = TextAlign.Center),
        singleLine = true,
        cursorBrush = SolidColor(Color.White),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { finish() }),
    )
}
