package fr.antoninpamart.kadens.plan.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.antoninpamart.kadens.plan.Catalog
import fr.antoninpamart.kadens.plan.data.SavedSession
import fr.antoninpamart.kadens.plan.model.GymSession
import fr.antoninpamart.kadens.plan.model.Library
import fr.antoninpamart.kadens.plan.model.Plan
import fr.antoninpamart.kadens.plan.model.RunSession
import fr.antoninpamart.kadens.plan.model.Session
import fr.antoninpamart.kadens.plan.model.describe
import fr.antoninpamart.kadens.plan.model.duplicate
import fr.antoninpamart.kadens.plan.model.gymSetCount
import fr.antoninpamart.kadens.plan.model.sessionTitle
import fr.antoninpamart.kadens.plan.model.simpleRun

enum class Sport { GYM, RUN }

private fun Session.isOf(sport: Sport) = (this is GymSession) == (sport == Sport.GYM)

/** Partir d'une séance vide, d'une séance du plan, ou d'une séance du compte Kadens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionPicker(sport: Sport, plan: Plan, catalog: Catalog, onDismiss: () -> Unit, onConnect: (() -> Unit)?, onPick: (Session) -> Unit) {
    val library = catalog.library
    val inPlan = remember(plan, sport) { plan.reusable(sport, library) }
    val saved = remember(catalog, sport, inPlan) {
        val known = inPlan.map { sessionTitle(it, library).lowercase() }.toSet()
        catalog.saved.filter { it.session.isOf(sport) && it.session.title.trim().lowercase() !in known }
    }

    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Kadens.Paper) {
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                PickRow(if (sport == Sport.GYM) "Séance vide" else "Course simple", if (sport == Sport.GYM) "Choisir les exercices un par un" else "Une distance, une allure") {
                    onPick(if (sport == Sport.GYM) GymSession() else simpleRun())
                }
            }
            section("Dans ce plan", inPlan) { PickRow(sessionTitle(it, library), detailOf(it)) { onPick(it.duplicate()) } }
            section("Tes séances Kadens", saved) { PickRow(it.session.title, it.detail()) { onPick(it.session.duplicate()) } }
            if (onConnect != null) {
                item { PickRow("Retrouver tes séances Kadens", "Connecter ton compte", onConnect) }
            }
        }
    }
}

private fun SavedSession.detail(): String =
    detailOf(session) + if (leftOut > 0) " · sans ${plural(leftOut, "effort")} de cardio" else ""

/** Les séances du plan, une par titre : la plus récente fait foi. */
private fun Plan.reusable(sport: Sport, library: Library): List<Session> =
    weeks.flatMap { it.sessions }.filter { it.isOf(sport) }.asReversed().distinctBy { sessionTitle(it, library).lowercase() }

private fun <T> LazyListScope.section(title: String, rows: List<T>, row: @Composable (T) -> Unit) {
    if (rows.isEmpty()) return
    item {
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            color = Kadens.InkMuted,
            modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp),
        )
    }
    items(rows) { row(it) }
}

@Composable
private fun PickRow(title: String, detail: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 9.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = Kadens.InkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    HorizontalDivider(color = Kadens.Border)
}

fun detailOf(session: Session): String = when (session) {
    is GymSession -> "${plural(session.exercises.size, "exercice")}, ${plural(gymSetCount(listOf(session)), "série")}"
    is RunSession -> describe(session)
}
