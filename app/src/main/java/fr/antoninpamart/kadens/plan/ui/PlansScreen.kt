package fr.antoninpamart.kadens.plan.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.AccountState
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.PlanViewModel
import fr.antoninpamart.kadens.plan.Route
import fr.antoninpamart.kadens.plan.UiState
import fr.antoninpamart.kadens.plan.data.Conflict
import fr.antoninpamart.kadens.plan.model.*

private enum class Order(val label: String) { RECENT("Récents"), NAME("Nom"), LONG("Durée") }

/** Mes plans, ceux de mes athlètes, et tout ce qui n'est pas un plan. */
@Composable
fun PlansScreen(state: UiState, account: AccountState, catalog: Catalog, model: PlanViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf(Order.RECENT) }
    var whose by rememberSaveable { mutableStateOf<Int?>(null) }
    val athletes = catalog.planning?.athletes.orEmpty()
    val shown = state.book.plans.asReversed().filter { it.athlete == whose && normalize(query) in normalize(it.name) }.let { plans ->
        when (order) {
            Order.RECENT -> plans.sortedByDescending { it.id == state.plan?.id }
            Order.NAME -> plans.sortedBy { normalize(it.name) }
            Order.LONG -> plans.sortedByDescending { it.weeks.size }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackHeader("Mes plans", model::back) { TextAction("Nouveau", onClick = { model.open(Route.NewPlan) }) }
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                account.conflicts.forEach { ConflictCard(it, state, model) }
                if (athletes.isNotEmpty()) OwnerRow(whose, catalog) { whose = it }
                if (state.book.plans.size > 5) {
                    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
                        SearchBox(query, { query = it }, "Chercher un plan")
                        ChoiceGrid(Order.entries, 3) { it, cell -> Choice(it.label, it == order, cell, height = 40.dp) { order = it } }
                    }
                }
            }
            items(shown, key = { it.id }) { plan ->
                val filled = plan.sessions.size
                ListRow(
                    plan.name,
                    listOfNotNull(
                        plural(plan.weeks.size, "semaine"), plural(filled, "séance"),
                        plan.server?.startsOn?.let { "au calendrier depuis le ${sayDate(it)}" },
                        "pas encore envoyé".takeIf { account.email != null && plan.changed },
                    ).joinToString(", "),
                    end = if (plan.id == state.plan?.id) "ouvert" else null,
                ) { model.openPlan(plan.id) }
            }
            item {
                if (shown.isEmpty()) Hint(if (whose == null) "Aucun plan." else "Aucun plan pour cet athlète.", Modifier.padding(16.dp))
                SectionTitle("Et aussi", Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp))
                ListRow("Mes séances", state.book.sessions.count { it.athlete == null }.let { if (it == 0) "Pour les reprendre dans tes plans" else "${plural(it, "séance")} à reprendre dans tes plans" }) { model.open(Route.Library) }
                ListRow("Compte Kadens", account.email ?: "Pas connecté : tes plans restent sur ce téléphone") { model.open(Route.Account) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** Pour qui : soi, ou un athlète suivi. */
@Composable
fun OwnerRow(whose: Int?, catalog: Catalog, onPick: (Int?) -> Unit) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 12.dp), Arrangement.spacedBy(4.dp),
) {
    Choice("Moi", whose == null, Modifier.widthIn(min = 64.dp)) { onPick(null) }
    catalog.planning?.athletes.orEmpty().forEach { Choice(it.name, whose == it.id, Modifier.widthIn(min = 64.dp)) { onPick(it.id) } }
}

@Composable
private fun ConflictCard(conflict: Conflict, state: UiState, model: PlanViewModel) = Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 20.dp), Arrangement.spacedBy(8.dp)) {
    val mine = state.book.plans.firstOrNull { it.id == conflict.planId } ?: return@Column
    Text("« ${mine.name} » a changé ici et sur le site", style = MaterialTheme.typography.titleSmall, color = Kadens.AccentDark)
    Hint("Ici : ${plural(mine.sessions.size, "séance")} sur ${plural(mine.weeks.size, "semaine")}. Sur le site : ${plural(conflict.site.sessions.size, "séance")} sur ${plural(conflict.site.weeks.size, "semaine")}.")
    SecondaryButton("Garder les deux", Modifier.fillMaxWidth()) { model.solve(conflict, keepMine = true, keepSite = true) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SecondaryButton("Celui du téléphone", Modifier.weight(1f)) { model.solve(conflict, keepMine = true, keepSite = false) }
        SecondaryButton("Celui du site", Modifier.weight(1f)) { model.solve(conflict, keepMine = false, keepSite = true) }
    }
}

@Composable
fun NewPlanScreen(catalog: Catalog, first: Boolean, model: PlanViewModel) {
    var name by rememberSaveable { mutableStateOf("") }
    var weeks by rememberSaveable { mutableIntStateOf(8) }
    var whose by rememberSaveable { mutableStateOf<Int?>(null) }
    val create = { if (name.isNotBlank()) model.createPlan(name, weeks, whose) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (first) Text("Ton premier plan", Modifier.padding(16.dp), style = MaterialTheme.typography.headlineMedium) else BackHeader("Nouveau plan", model::back)
        if (catalog.planning?.athletes.orEmpty().isNotEmpty()) OwnerRow(whose, catalog) { whose = it }
        Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(18.dp)) {
            TextBox(name, { name = it.take(255) }, "Nom du plan", onDone = create)
            SettingRow("Durée") {
                Stepper(
                    plural(weeks, "semaine"), "semaines", width = 124.dp,
                    onLess = if (weeks > 1) ({ weeks-- }) else null, onMore = if (weeks < Plan.MAX_WEEKS) ({ weeks++ }) else null,
                )
            }
            PrimaryButton("Créer et remplir la semaine 1", enabled = name.isNotBlank(), onClick = create)
            if (first) TextAction("J'ai déjà un compte Kadens", Modifier.offset(x = (-12).dp)) { model.open(Route.Account) }
        }
    }
}

/** Le plan lui-même : son nom, ses notes, et ce qu'on peut en faire. */
@Composable
fun PlanInfoScreen(plan: Plan, catalog: Catalog, connected: Boolean, model: PlanViewModel) {
    val mine = plan.athlete == null
    val goals = catalog.planning?.goals.orEmpty()
    val athletes = catalog.planning?.athletes.orEmpty()
    var giving by remember { mutableStateOf<Boolean?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }

    ScrollScreen("Le plan", model::back) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
            // Un plan a toujours un nom : le champ peut se vider pendant qu'on écrit, pas le plan.
            var name by rememberSaveable(plan.id) { mutableStateOf(plan.name) }
            TextBox(name, { text -> name = text.take(255); if (text.isNotBlank()) model.changePlan { it.copy(name = name.trim()) } }, "Nom du plan")
            TextBox(plan.description, { text -> model.changePlan { it.copy(description = text.take(5000)) } }, "Description", lines = 2)
            if (mine) TextBox(plan.notes, { text -> model.changePlan { it.copy(notes = text.take(5000)) } }, "Notes privées", placeholder = "Ton coach et tes athlètes ne les voient pas", lines = 2)
            if (!mine) Hint("Plan de ${athletes.firstOrNull { it.id == plan.athlete }?.name ?: "ton athlète"}.", color = Kadens.Ink)
            if (goals.isNotEmpty()) {
                SectionTitle("Objectifs visés")
                goals.forEach { goal ->
                    Choice("${goal.title}, le ${sayDate(goal.date)}", goal.id in plan.goals, Modifier.fillMaxWidth(), role = Role.Checkbox) {
                        model.changePlan { it.copy(goals = if (goal.id in it.goals) it.goals - goal.id else it.goals + goal.id) }
                    }
                }
            }
        }
        // Le coach place le plan dans l'agenda de son athlète. Le retirer effacerait
        // ce que l'athlète a noté : ça, lui seul le décide.
        if (connected) ListRow("Placer au calendrier", plan.server?.startsOn?.let { "Placé depuis le ${sayDate(it)}" } ?: "Choisir le lundi de départ, ou finir le jour J") { model.open(Route.Schedule) }
        if (connected && mine) {
            if (plan.server?.startsOn != null) ListRow("Retirer du calendrier") { clearing = true }
            ListRow(if (plan.server?.shareUrl == null) "Partager par un lien" else "Renvoyer le lien", "Tout le plan ou quelques semaines, sans compte Kadens") { sharing = true }
            if (plan.server?.shareUrl != null) ListRow("Couper le lien") { model.unsharePlan() }
        }
        if (connected) ListRow("Exporter en tableur", "Un fichier Excel, une feuille par semaine") { model.exportPlan() }
        if (connected && mine && athletes.isNotEmpty()) {
            ListRow("Copier chez un athlète", "Tu gardes le tien") { giving = true }
            if (plan.server?.startsOn == null) ListRow("Donner à un athlète", "Il devient le sien, tu le suis avec lui") { giving = false }
        }
        ListRow("Dupliquer") { model.duplicatePlan() }
        ListRow("Supprimer le plan") { model.deletePlan() }
        if (!connected) Hint("Connecte ton compte Kadens pour placer ce plan au calendrier, le partager ou l'exporter.", Modifier.padding(16.dp))
        Spacer(Modifier.height(24.dp))
    }
    giving?.let { keep -> AthleteSheet(if (keep) "Copier chez" else "Donner à", athletes, { giving = null }) { model.givePlan(it.id, it.name, keep) } }
    if (sharing) ShareSheet(plan, { sharing = false }) { model.sharePlan(it) }
    if (clearing) Confirm(
        "Retirer « ${plan.name} » du calendrier ?",
        "Toutes ses séances datées sont supprimées, avec ce que tu as noté sur celles déjà faites. Le plan, lui, reste.", "Retirer", { clearing = false },
    ) { model.clearCalendar() }
}

/** Une semaine touchée, puis une autre : la plage entre les deux. */
@Composable
private fun ShareSheet(plan: Plan, onDismiss: () -> Unit, onShare: (IntRange?) -> Unit) = Sheet(onDismiss) {
    var weeks by remember { mutableStateOf<IntRange?>(null) }
    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(14.dp)) {
        Text("Partager par un lien", style = MaterialTheme.typography.titleLarge)
        Hint(if (weeks == null) "Touche des semaines pour ne montrer qu'elles." else "Le lien s'ouvre sur ces semaines. Il ne cache pas le reste du plan à qui le chercherait.")
        ChoiceGrid(plan.weeks.indices.toList(), 6) { i, cell ->
            Choice("S${i + 1}", weeks?.contains(i) == true, cell, role = Role.Checkbox) {
                val now = weeks
                weeks = when {
                    now == null || now.first != now.last -> i..i
                    now.first == i -> null
                    else -> minOf(now.first, i)..maxOf(now.first, i)
                }
            }
        }
        val name = weeks?.let { if (it.first == it.last) "S${it.first + 1}" else "S${it.first + 1} à S${it.last + 1}" } ?: "tout le plan"
        PrimaryButton("Partager $name") { onDismiss(); onShare(weeks) }
    }
}

/** Les séances hors de tout plan. */
@Composable
fun LibraryScreen(state: UiState, catalog: Catalog, model: PlanViewModel) {
    val library = catalog.library
    var query by rememberSaveable { mutableStateOf("") }
    var activity by rememberSaveable { mutableStateOf<Activity?>(null) }
    var byName by rememberSaveable { mutableStateOf(false) }
    var whose by rememberSaveable { mutableStateOf<Int?>(null) }
    val mine = state.book.sessions.filter { it.athlete == whose }
    val kinds = mine.map { mainActivity(it.session, library) }.distinct().sorted()
    val shown = mine.filter { normalize(query) in normalize(sessionTitle(it.session, library)) && (activity == null || mainActivity(it.session, library) == activity) }
        .let { rows -> if (byName) rows.sortedBy { normalize(sessionTitle(it.session, library)) } else rows.sortedByDescending { it.timesDone } }

    Column(Modifier.fillMaxSize()) {
        BackHeader("Mes séances", model::back) { TextAction("Nouvelle", onClick = { model.createSaved(athlete = whose) }) }
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                if (catalog.planning?.athletes.orEmpty().isNotEmpty()) OwnerRow(whose, catalog) { whose = it }
                if (mine.size > 5) {
                    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                        SearchBox(query, { query = it }, "Chercher une séance")
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Choice("Les plus faites", !byName, Modifier.weight(1f), height = 40.dp) { byName = false }
                            Choice("Nom", byName, Modifier.weight(1f), height = 40.dp) { byName = true }
                        }
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(4.dp)) {
                        if (kinds.size > 1) kinds.forEach { Choice(it.label, it == activity, Modifier.widthIn(min = 72.dp), height = 40.dp) { activity = if (activity == it) null else it } }
                    }
                }
            }
            items(shown, key = { it.id }) { saved ->
                ListRow(
                    sessionTitle(saved.session, library), sessionSummary(saved.session, library),
                    if (saved.timesDone > 0) "faite ${saved.timesDone} fois" else null, Kadens.of(mainActivity(saved.session, library)),
                ) { model.open(Route.EditSession(saved.id)) }
            }
            if (shown.isEmpty()) item { Hint(if (mine.isEmpty()) "Les séances rangées ici se reprennent dans n'importe quel plan." else "Aucune séance ne correspond.", Modifier.padding(16.dp)) }
        }
    }
}
