package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.AccountState
import fr.antoninpamart.kadens.plan.BuildConfig
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.PlanViewModel
import fr.antoninpamart.kadens.plan.model.plural
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MOMENT = DateTimeFormatter.ofPattern("d MMMM 'à' HH:mm", Locale.FRENCH)

@Composable
fun AccountScreen(account: AccountState, waiting: Int, catalog: Catalog, model: PlanViewModel) = ScrollScreen("Compte Kadens", model::back) {
    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(14.dp)) {
        if (account.email == null) {
            LoginForm(account, model)
            return@Column
        }
        Text("Connecté : ${account.email}", style = MaterialTheme.typography.titleSmall)
        if (account.syncedAt != null) Hint("Mis à jour le ${Instant.ofEpochMilli(account.syncedAt).atZone(ZoneId.systemDefault()).format(MOMENT)}.")
        if (account.conflicts.isEmpty()) Hint(if (waiting == 0) "Tout est envoyé." else "$waiting à envoyer. L'envoi part tout seul dès qu'il y a du réseau.")
        else Hint("${plural(account.conflicts.size, "plan modifié", "plans modifiés")} ici et sur le site. Choisis la version à garder dans « Mes plans ».", color = Kadens.AccentDark)
        if (account.error != null) Hint(account.error, color = Kadens.AccentDark)
        PrimaryButton(if (account.busy) "Mise à jour…" else "Mettre à jour maintenant", enabled = !account.busy, onClick = { model.refresh() })
    }
    if (account.email == null) return@ScrollScreen
    Spacer(Modifier.height(20.dp))
    ListRow("M'abonner depuis un agenda", "Google Agenda ou Apple Calendrier affichent tes séances") { model.openFeed() }
    if (catalog.planning?.feedUrl != null) ListRow("Changer le lien d'abonnement", "L'ancien ne marchera plus") { model.renewFeed() }
    ListRow("Se déconnecter", "Tes plans restent sur ce téléphone") { model.disconnect() }
}

@Composable
private fun LoginForm(account: AccountState, model: PlanViewModel) {
    var server by rememberSaveable { mutableStateOf(BuildConfig.SERVER) }
    var email by rememberSaveable { mutableStateOf("") }
    // Pas `rememberSaveable` : un mot de passe n'a rien à faire dans l'état sauvegardé.
    var password by remember { mutableStateOf("") }
    val ready = !account.busy && email.isNotBlank() && password.isNotEmpty()
    val connect = { if (ready) model.connect(server, email, password) }

    Text("Tes plans partent sur le site et dans Kadens Live. Tes exercices les plus faits et tes dernières charges arrivent ici.")
    OutlinedTextField(
        email, { email = it }, Modifier.fillMaxWidth().semantics { contentType = ContentType.Username + ContentType.EmailAddress },
        label = { Text("Adresse e-mail") }, singleLine = true, shape = RectangleShape,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
    )
    OutlinedTextField(
        password, { password = it }, Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
        label = { Text("Mot de passe") }, singleLine = true, shape = RectangleShape,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { connect() }),
    )
    if (BuildConfig.DEBUG) TextBox(server, { server = it }, "Serveur (version de test)", type = KeyboardType.Uri)
    if (account.error != null) Hint(account.error, color = Kadens.AccentDark)
    PrimaryButton(if (account.busy) "Connexion…" else "Se connecter", enabled = ready, onClick = connect)
}
