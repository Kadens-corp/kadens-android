package fr.antoninpamart.kadens.plan

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.antoninpamart.kadens.plan.model.Plan
import fr.antoninpamart.kadens.plan.model.weekOf
import fr.antoninpamart.kadens.plan.ui.*
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val model: PlanViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Le thème est clair quel que soit celui du téléphone : icônes système sombres.
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.light(clear, clear), SystemBarStyle.light(clear, clear))
        setContent { KadensTheme { App(model) } }
    }

    override fun onStart() {
        super.onStart()
        model.wake()
    }
}

@Composable
private fun App(model: PlanViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val catalog by model.catalog.collectAsStateWithLifecycle()
    val account by model.account.collectAsStateWithLifecycle()
    val toast by model.toast.collectAsStateWithLifecycle()
    val outgoing by model.outgoing.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(outgoing) { outgoing?.let { model.sent(); context.send(it) } }

    Surface(Modifier.fillMaxSize(), color = Kadens.Paper, contentColor = Kadens.Ink) {
        val ui = state ?: return@Surface
        val data = catalog ?: return@Surface
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            BackHandler(ui.routes.isNotEmpty(), model::back)
            BackHandler(ui.routes.isEmpty() && ui.tab != Tab.WEEK) { model.openTab(Tab.WEEK) }
            Screens(ui, data, account, model)
            toast?.let { shown -> key(shown) { ToastBar(shown, Modifier.align(Alignment.BottomCenter).padding(start = 8.dp, end = 8.dp, bottom = if (ui.routes.lastOrNull() is Route.EditSession) DOCK_HEIGHT else 68.dp), model) } }
        }
    }
}

/** Le pavé de saisie d'une séance : un message ne le recouvre pas. */
private val DOCK_HEIGHT = 226.dp

/** Où l'on est : l'écran du dessus et sa profondeur. Les onglets sont en dessous de tout, un jeu par plan. */
private data class Place(val depth: Int, val route: Route?, val plan: String?) {
    val key: String get() = "$depth ${route ?: plan}"
}

private val UiState.place: Place get() = routes.lastOrNull()?.let { Place(routes.size, it, null) } ?: Place(0, null, plan?.id)

@Composable
private fun Screens(ui: UiState, data: Catalog, account: AccountState, model: PlanViewModel) {
    val holder = rememberSaveableStateHolder()
    // Un écran quitté oublie ce qu'on y tapait. Sinon il se rouvre sur un autre plan avec l'ancien nom.
    val known = remember { mutableSetOf<String>() }
    val open = ui.routes.mapIndexed { i, route -> Place(i + 1, route, null).key } + Place(0, null, ui.plan?.id).key

    Stack(ui.place, ui, { it.depth }, onSettled = {
        (known - open.toSet()).forEach(holder::removeState)
        known.clear()
        known += open
    }) { place, seen ->
        holder.SaveableStateProvider(place.key) { Screen(place.route, seen, data, account, model) }
    }
}

@Composable
private fun Screen(route: Route?, ui: UiState, data: Catalog, account: AccountState, model: PlanViewModel) {
    val connected = account.email != null
    val plan = ui.plan
    // Une séance se lit dans le plan ouvert, ou dans la bibliothèque.
    fun placeOf(id: String): Pair<Plan?, Int?> = if (plan == null || ui.isSaved(id)) null to null else plan to plan.weekOf(id)

    when (route) {
        null -> if (plan == null) NewPlanScreen(data, first = true, model) else PlanTabs(ui, plan, data, account, model)
        Route.Account -> AccountScreen(account, ui.book.waiting, data, model)
        Route.Plans -> PlansScreen(ui, account, data, model)
        Route.NewPlan -> NewPlanScreen(data, first = false, model)
        Route.Library -> LibraryScreen(ui, data, model)
        Route.PlanInfo -> plan?.let { PlanInfoScreen(it, data, connected, model) }
        Route.Schedule -> plan?.let { ScheduleScreen(it, data, model) }
        is Route.EditSession -> ui.session(route.id)?.let { session ->
            val (within, week) = placeOf(route.id)
            SessionScreen(session, within, week, data, model)
        }
        is Route.SessionInfo -> ui.session(route.id)?.let { session ->
            val (within, week) = placeOf(route.id)
            SessionInfoScreen(session, within, week, ui.book.sessions.firstOrNull { it.id == route.id }, data, connected, model)
        }
        is Route.FollowSession -> ui.session(route.id)?.let { session -> plan?.let { FollowSessionScreen(session, it, ui.today, data, model) } }
        is Route.EditExercise -> ui.session(route.session)?.exercises?.firstOrNull { it.id == route.planned }?.let { ExerciseScreen(route.session, it, data, model) }
        is Route.PickExercise -> ui.session(route.session)?.let { ExercisePicker(route, it, data, model) }
        is Route.ExerciseForm -> ExerciseFormScreen(route, data, model, connected)
    }
}

@Composable
private fun PlanTabs(ui: UiState, plan: Plan, data: Catalog, account: AccountState, model: PlanViewModel) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = "Changer de plan") { model.open(Route.Plans) }.padding(horizontal = 8.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Text(plan.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(18.dp))
        }
        if (account.email != null) TextAction(if (plan.server?.startsOn == null) "Au calendrier" else "Calendrier") { model.open(Route.Schedule) }
        IconAction(R.drawable.ic_more, "Le plan : nom, notes, partage, suppression") { model.open(Route.PlanInfo) }
    }
    if (account.conflicts.isNotEmpty()) {
        Text(
            "Un plan a changé ici et sur le site. Choisis la version à garder.",
            Modifier.fillMaxWidth().background(Kadens.AccentTint).clickable { model.open(Route.Plans) }.padding(horizontal = 16.dp, vertical = 12.dp),
            style = MaterialTheme.typography.labelLarge, color = Kadens.AccentDark,
        )
    }
    val following = ui.following && ui.canFollow
    // Ce que je demande, ce qui s'est passé : deux questions, jamais mélangées dans la même grille.
    if (ui.canFollow && ui.tab != Tab.PROGRESS) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp), Arrangement.spacedBy(4.dp)) {
        Choice("Plan", !following, Modifier.weight(1f), height = 40.dp) { model.follow(false) }
        Choice("Suivi", following, Modifier.weight(1f), height = 40.dp) { model.follow(true) }
    }
    Box(Modifier.weight(1f)) {
        when (ui.tab) {
            Tab.WEEK -> SideBySide(following, ui) { follow, seen -> seen.plan?.let { if (follow) FollowWeekScreen(it, seen.week, seen.today, data, model) else WeekScreen(it, seen.week, seen.today, data, model) } }
            Tab.PLAN -> SideBySide(following, ui) { follow, seen -> seen.plan?.let { if (follow) FollowPlanScreen(it, seen.week, seen.today, data.library, model) else PlanScreen(it, seen.week, seen.today, data.library, model) } }
            Tab.PROGRESS -> ProgressScreen(plan, ui.week, data, model)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Kadens.BorderStrong))
    Row(Modifier.fillMaxWidth().height(60.dp).background(Kadens.Surface)) {
        Tab.entries.forEach { tab ->
            val on = tab == ui.tab
            Column(Modifier.weight(1f).fillMaxHeight().selectable(on, role = Role.Tab) { model.openTab(tab) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(3.dp).background(if (on) Kadens.Ink else Color.Transparent))
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(tab.label, style = MaterialTheme.typography.titleMedium, color = if (on) Kadens.Ink else Kadens.InkMuted) }
            }
        }
    }
}

@Composable
private fun ToastBar(toast: Toast, modifier: Modifier, model: PlanViewModel) {
    LaunchedEffect(toast) { delay(if (toast.before == null) 4_000 else 7_000); model.toastShown(toast) }
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).background(Kadens.Ink).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
        Text(toast.message, Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 10.dp), color = Color.White)
        if (toast.before != null) {
            Box(Modifier.heightIn(min = 52.dp).clickable(role = Role.Button) { model.undo(toast) }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Text("Annuler", style = MaterialTheme.typography.labelLarge, color = Color.White, textDecoration = TextDecoration.Underline)
            }
        }
    }
}

private fun Context.send(outgoing: Outgoing) {
    val intent = Intent(Intent.ACTION_SEND)
    when (outgoing) {
        is Outgoing.Link -> intent.setType("text/plain").putExtra(Intent.EXTRA_TEXT, outgoing.url).putExtra(Intent.EXTRA_SUBJECT, outgoing.title)
        is Outgoing.Sheet -> {
            val uri = FileProvider.getUriForFile(this, "$packageName.files", outgoing.file)
            intent.setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    startActivity(Intent.createChooser(intent, null))
}
