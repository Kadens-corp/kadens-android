package fr.antoninpamart.kadens.plan

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.antoninpamart.kadens.plan.model.GymSession
import fr.antoninpamart.kadens.plan.model.RunSession
import fr.antoninpamart.kadens.plan.model.findSession
import fr.antoninpamart.kadens.plan.ui.AccountActions
import fr.antoninpamart.kadens.plan.ui.AccountScreen
import fr.antoninpamart.kadens.plan.ui.EditorActions
import fr.antoninpamart.kadens.plan.ui.GymEditor
import fr.antoninpamart.kadens.plan.ui.KadensTheme
import fr.antoninpamart.kadens.plan.ui.NewPlanScreen
import fr.antoninpamart.kadens.plan.ui.RunEditor
import fr.antoninpamart.kadens.plan.ui.WeekActions
import fr.antoninpamart.kadens.plan.ui.PlanScreen

class MainActivity : ComponentActivity() {
    private val model: PlanViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Le thème est clair quel que soit celui du téléphone : icônes système sombres.
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.light(clear, clear), SystemBarStyle.light(clear, clear))
        setContent { KadensTheme { App(model) } }
    }
}

@Composable
private fun App(model: PlanViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val catalog by model.catalog.collectAsStateWithLifecycle()
    val account by model.account.collectAsStateWithLifecycle()
    val undo by model.undo.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var creating by rememberSaveable { mutableStateOf(false) }
    var inAccount by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(undo) {
        val shown = undo ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(shown.message, "Annuler", duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) model.undoLast() else model.undoShown(shown)
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { insets ->
        val ui = state ?: return@Scaffold
        val data = catalog ?: return@Scaffold
        val plan = ui.book.current
        val inside = Modifier.padding(insets).consumeWindowInsets(insets).imePadding()

        if (inAccount) {
            BackHandler { inAccount = false }
            AccountScreen(account, AccountActions({ inAccount = false }, model::connect, model::refresh, model::disconnect), inside)

            return@Scaffold
        }

        if (plan == null || creating) {
            BackHandler(enabled = plan != null) { creating = false }
            NewPlanScreen(onCancel = if (plan == null) null else ({ creating = false })) { name, weeks ->
                model.createPlan(name, weeks)
                creating = false
            }

            return@Scaffold
        }

        val session = ui.editing?.let { plan.weeks[ui.week].findSession(it) }
        if (session == null) {
            PlanScreen(
                ui, plan, data, connected = account.syncedAt != null,
                WeekActions(
                    model::openPlan, { creating = true }, model::openWeek, model::openDay, model::addSession, model::edit, model::repeatWeek,
                    openAccount = { inAccount = true },
                ),
                inside,
            )

            return@Scaffold
        }

        BackHandler(onBack = model::closeEditor)
        val actions = EditorActions(
            close = model::closeEditor,
            replace = model::replace,
            move = { day -> model.move(session.id, day) },
            copyTo = { days -> model.copyTo(session.id, days) },
            delete = { model.delete(session.id) },
            plannedLike = model::plannedLike,
        )
        when (session) {
            is GymSession -> GymEditor(session, plan, ui.week, data, actions, inside)
            is RunSession -> RunEditor(session, plan, ui.week, actions, inside)
        }
    }
}
