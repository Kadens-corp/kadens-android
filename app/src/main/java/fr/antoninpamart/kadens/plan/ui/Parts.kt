package fr.antoninpamart.kadens.plan.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.R

val DAY_LETTERS = listOf("L", "M", "M", "J", "V", "S", "D")
val DAY_NAMES = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche")

@Composable
fun IconAction(@DrawableRes icon: Int, label: String, modifier: Modifier = Modifier, tint: Color = Kadens.Ink, enabled: Boolean = true, onClick: () -> Unit) {
    Box(modifier.size(48.dp).clickable(enabled, onClickLabel = label, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, Modifier.size(22.dp), tint = if (enabled) tint else Kadens.BorderStrong)
    }
}

/** Un écran qui défile sous son titre. `about` : ce qu'il montre ; en changer le ramène en haut. */
@Composable
fun ScrollScreen(title: String, onBack: () -> Unit, about: Any? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize()) {
    BackHeader(title, onBack)
    key(about) { Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), content = content) }
}

/** Le haut d'un écran où l'on est entré : retour, titre, et ce qui s'y ajoute. */
@Composable
fun BackHeader(title: String, onBack: () -> Unit, onTitle: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(R.drawable.ic_arrow_left, "Retour", onClick = onBack)
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).then(if (onTitle == null) Modifier else Modifier.clickable(onClickLabel = "Renommer", onClick = onTitle)).padding(vertical = 10.dp),
        )
        actions()
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.titleMedium)

@Composable
fun Hint(text: String, modifier: Modifier = Modifier, color: Color = Kadens.InkMuted) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = color)

/** Une case à choisir parmi d'autres, ou à cocher (`role = Role.Checkbox`). */
@Composable
fun Choice(label: String, selected: Boolean, modifier: Modifier = Modifier, height: Dp = 44.dp, role: Role = Role.RadioButton, name: String = label, onClick: () -> Unit) {
    val pick = if (role == Role.Checkbox) Modifier.toggleable(selected, role = role) { onClick() } else Modifier.selectable(selected, role = role, onClick = onClick)
    Box(
        modifier.height(height).background(if (selected) Kadens.Ink else Kadens.Surface).border(1.dp, if (selected) Kadens.Ink else Kadens.BorderStrong)
            .then(pick).semantics { contentDescription = name }.padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) Color.White else Kadens.Ink, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** Des choix rangés en colonnes égales. */
@Composable
fun <T> ChoiceGrid(options: List<T>, columns: Int, modifier: Modifier = Modifier, cell: @Composable (T, Modifier) -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { cell(it, Modifier.weight(1f)) }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** L'action de l'écran. Il n'y en a qu'une. */
@Composable
fun PrimaryButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().heightIn(min = 52.dp).background(if (enabled) Kadens.Accent else Kadens.Track).clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Digits.Cell, color = if (enabled) Color.White else Kadens.InkSoft, textAlign = TextAlign.Center)
    }
}

@Composable
fun SecondaryButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 46.dp).background(Kadens.Surface).border(1.dp, if (enabled) Kadens.BorderStrong else Kadens.Border).clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (enabled) Kadens.Ink else Kadens.InkSoft, textAlign = TextAlign.Center)
    }
}

@Composable
fun TextAction(label: String, modifier: Modifier = Modifier, color: Color = Kadens.AccentDark, enabled: Boolean = true, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 48.dp).clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (enabled) color else Kadens.InkSoft)
    }
}

/** Une ligne qu'on touche : ce que c'est, ce qu'il y a dedans. */
@Composable
fun ListRow(title: String, detail: String? = null, end: String? = null, color: Color? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier) {
        HorizontalDivider(color = Kadens.Border)
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (color != null) Box(Modifier.size(8.dp, 32.dp).background(color))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (!detail.isNullOrEmpty()) Hint(detail)
            }
            if (end != null) Hint(end)
        }
    }
}

/** « − 3 séries + » sur fond clair. */
@Composable
fun Stepper(text: String, name: String, modifier: Modifier = Modifier, width: Dp = 100.dp, onLess: (() -> Unit)?, onMore: (() -> Unit)?) {
    Row(modifier.height(46.dp).background(Kadens.Surface).border(1.dp, Kadens.BorderStrong), verticalAlignment = Alignment.CenterVertically) {
        StepButton("−", "Moins de $name", onLess)
        Text(text, Modifier.width(width), style = Digits.Cell, textAlign = TextAlign.Center, maxLines = 1)
        StepButton("+", "Plus de $name", onMore)
    }
}

@Composable
private fun StepButton(sign: String, label: String, onClick: (() -> Unit)?) {
    Box(
        Modifier.size(48.dp, 46.dp).clickable(onClick != null, onClickLabel = label, role = Role.Button) { onClick?.invoke() }.semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Text(sign, style = Digits.Cell, color = if (onClick == null) Kadens.BorderStrong else Kadens.Ink) }
}

@Composable
fun SettingRow(name: String, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f), fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
        content()
    }
}

@Composable
fun TextBox(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    lines: Int = 1,
    type: KeyboardType = KeyboardType.Text,
    onDone: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value, onChange,
        modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = lines == 1,
        minLines = lines,
        shape = RectangleShape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Kadens.Ink, unfocusedBorderColor = Kadens.BorderStrong, focusedLabelColor = Kadens.Ink, unfocusedLabelColor = Kadens.InkMuted, cursorColor = Kadens.Ink,
            focusedContainerColor = Kadens.Surface, unfocusedContainerColor = Kadens.Surface,
        ),
        keyboardOptions = KeyboardOptions(
            capitalization = if (type == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            keyboardType = type,
            imeAction = if (lines == 1) ImeAction.Done else ImeAction.Default,
        ),
        keyboardActions = if (onDone == null) KeyboardActions.Default else KeyboardActions(onDone = { onDone() }),
    )
}

@Composable
fun SearchBox(query: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        query, onChange,
        modifier.fillMaxWidth(),
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(20.dp), tint = Kadens.InkMuted) },
        trailingIcon = if (query.isEmpty()) null else ({ IconAction(R.drawable.ic_close, "Effacer la recherche") { onChange("") } }),
        singleLine = true,
        shape = RectangleShape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Kadens.Ink, unfocusedBorderColor = Kadens.BorderStrong, cursorColor = Kadens.Ink,
            focusedContainerColor = Kadens.Surface, unfocusedContainerColor = Kadens.Surface,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    )
}

/** Une feuille posée en bas de l'écran. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = Kadens.Paper,
        contentColor = Kadens.Ink,
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        HorizontalDivider(color = Kadens.Ink)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(top = 18.dp, bottom = 16.dp), content = content)
    }
}

/** Avant un geste qu'on ne peut pas annuler. */
@Composable
fun Confirm(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Kadens.Paper,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(text) },
        confirmButton = { TextAction(action) { onDismiss(); onConfirm() } },
        dismissButton = { TextAction("Annuler", color = Kadens.Ink, onClick = onDismiss) },
    )
}

val HAIRLINE = BorderStroke(1.dp, Kadens.BorderStrong)

@Composable
fun ColumnScope.Empty(title: String, text: String) {
    Column(Modifier.padding(16.dp).align(Alignment.Start), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Hint(text)
    }
}

/** Le trait qui relie des exercices enchaînés. */
@Composable
fun Rail(first: Boolean, last: Boolean) = Box(
    Modifier.padding(top = if (first) 12.dp else 0.dp, bottom = if (last) 12.dp else 0.dp).width(3.dp).fillMaxHeight().background(Kadens.Ink),
)
