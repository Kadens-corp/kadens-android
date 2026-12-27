package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.AccountState
import fr.antoninpamart.kadens.plan.BuildConfig
import fr.antoninpamart.kadens.plan.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class AccountActions(
    val close: () -> Unit,
    val connect: (server: String, email: String, password: String) -> Unit,
    val refresh: () -> Unit,
    val disconnect: () -> Unit,
)

private val MOMENT = DateTimeFormatter.ofPattern("d MMMM 'à' HH:mm", Locale.FRENCH)

@Composable
fun AccountScreen(account: AccountState, actions: AccountActions, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        IconAction(R.drawable.ic_arrow_left, "Retour", onClick = actions.close)
        Text("Compte Kadens", style = MaterialTheme.typography.headlineMedium)
        if (account.syncedAt != null) {
            Text(
                "Exercices, charges et séances relus le ${Instant.ofEpochMilli(account.syncedAt).atZone(ZoneId.systemDefault()).format(MOMENT)}.",
                color = Kadens.InkMuted,
            )
        }
        if (account.error != null) Text(account.error, color = Kadens.AccentDark)
        if (account.email == null) LoginForm(account.busy, actions.connect) else Connected(account, actions)
    }
}

@Composable
private fun Connected(account: AccountState, actions: AccountActions) {
    Text("Connecté : ${account.email}", style = MaterialTheme.typography.titleSmall)
    Button(actions.refresh, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !account.busy) {
        Text(if (account.busy) "Mise à jour…" else "Mettre à jour")
    }
    TextButton(actions.disconnect) { Text("Se déconnecter") }
}

@Composable
private fun LoginForm(busy: Boolean, onConnect: (String, String, String) -> Unit) {
    var server by rememberSaveable { mutableStateOf(BuildConfig.SERVER) }
    var email by rememberSaveable { mutableStateOf("") }
    // Pas `rememberSaveable` : un mot de passe n'a rien à faire dans l'état sauvegardé.
    var password by remember { mutableStateOf("") }
    val ready = !busy && email.isNotBlank() && password.isNotEmpty()
    val connect = { if (ready) onConnect(server, email, password) }

    Text("Pour retrouver tes exercices les plus faits, tes dernières charges et tes séances.")
    OutlinedTextField(
        email, { email = it },
        label = { Text("Adresse e-mail") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username + ContentType.EmailAddress },
    )
    OutlinedTextField(
        password, { password = it },
        label = { Text("Mot de passe") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { connect() }),
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
    )
    if (BuildConfig.DEBUG) {
        OutlinedTextField(
            server, { server = it },
            label = { Text("Serveur (version de test)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Button(connect, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = ready) {
        Text(if (busy) "Connexion…" else "Se connecter")
    }
}
